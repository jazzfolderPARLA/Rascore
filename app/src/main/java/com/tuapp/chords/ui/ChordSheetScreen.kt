package com.tuapp.chords.ui

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.tuapp.chords.R
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.ParsedMeasure
import com.tuapp.chords.parser.ParsedSong
import com.tuapp.chords.parser.defaultBeatsPerMeasure
import kotlin.math.abs

val BravuraFontFamily = FontFamily(Font(R.font.bravura_text))
val HandwrittenChordFont = FontFamily(Font(R.font.petaluma_script))

data class KeyChoice(val label: String, val semitoneFromC: Int, val fifths: Int)

private data class EditorSnapshot(
    val song: ParsedSong,
    val annotations: List<MeasureAnnotationEntity>,
    val grids: List<MeasureGridEntity>
)

private fun ClipboardScope.displayLabel(isEs: Boolean): String = when (this) {
    ClipboardScope.ALL -> trS(isEs, "Todo", "All")
    ClipboardScope.CHORDS_ONLY -> trS(isEs, "Solo acordes", "Chords only")
    ClipboardScope.RHYTHM_ONLY -> trS(isEs, "Solo rítmica", "Rhythm only")
}

private val MajorKeys = listOf(
    KeyChoice("C", 0, 0),    KeyChoice("C#", 1, 7),   KeyChoice("Db", 1, -5), KeyChoice("D", 2, 2),
    KeyChoice("Eb", 3, -3),  KeyChoice("E", 4, 4),    KeyChoice("F", 5, -1),  KeyChoice("F#", 6, 6),
    KeyChoice("Gb", 6, -6),  KeyChoice("G", 7, 1),    KeyChoice("G#", 8, 8),  KeyChoice("Ab", 8, -4),
    KeyChoice("A", 9, 3),    KeyChoice("A#", 10, 10), KeyChoice("Bb", 10, -2), KeyChoice("B", 11, 5)
)

private val MinorKeys = listOf(
    KeyChoice("Cm", 0, -3),  KeyChoice("C#m", 1, 4),  KeyChoice("Dm", 2, -1), KeyChoice("D#m", 3, 6),
    KeyChoice("Ebm", 3, -6), KeyChoice("Em", 4, 1),   KeyChoice("Fm", 5, -4), KeyChoice("F#m", 6, 3),
    KeyChoice("Gm", 7, -2),  KeyChoice("G#m", 8, 5),  KeyChoice("Am", 9, 0),  KeyChoice("A#m", 10, 7),
    KeyChoice("Bbm", 10, -5),KeyChoice("Bm", 11, 2)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChordSheetScreen(
    song: ParsedSong,
    annotations: List<MeasureAnnotationEntity>,
    measureGrids: List<MeasureGridEntity>,
    settings: AppSettings,
    initialTransposeSemitones: Int,
    initialTargetFifths: Int?,
    setlistPositionLabel: String? = null,
    onBack: () -> Unit,
    onSaveTranspose: (semitones: Int, targetFifths: Int) -> Unit,
    onSaveAnnotation: (measureNumber: Int, slotIndex: Int, symbol: MusicSymbolType, hasDot: Boolean, hasTie: Boolean) -> Unit,
    onDeleteAnnotation: (measureNumber: Int, slotIndex: Int) -> Unit,
    onSaveMeasureAnnotations: (measureNumber: Int, slotCount: Int, items: List<MeasureAnnotationEntity>) -> Unit = { _, _, _ -> },
    onChangeMeasureSlots: (measureNumber: Int, slotCount: Int) -> Unit,
    onSaveMetadata: (title: String, composer: String, style: String, bpm: Int?, beatUnit: String, beatDot: Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onSaveFullSong: (ParsedSong) -> Unit = {},
    onSaveFullSongWithExtras: (ParsedSong, List<MeasureAnnotationEntity>, List<MeasureGridEntity>) -> Unit = { s, _, _ -> onSaveFullSong(s) },
    onExportPdf: (semitones: Int, targetFifths: Int) -> Unit = { _, _ -> },
    onExportXml: (semitones: Int, targetFifths: Int) -> Unit = { _, _ -> },
    onExportHtml: (semitones: Int, targetFifths: Int) -> Unit = { _, _ -> }
) {
    val isEs = LocalIsSpanish.current
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }

    val context = LocalContext.current
    val chordTypeface = remember { ResourcesCompat.getFont(context, R.font.petaluma_script) ?: Typeface.DEFAULT }
    val bravuraTypeface = remember { ResourcesCompat.getFont(context, R.font.bravura_text) ?: Typeface.DEFAULT }

    var editableSong by remember(song) { mutableStateOf(song) }
    var editableAnns by remember(song.title, annotations) { mutableStateOf(annotations) }
    var editableGrids by remember(song.title, measureGrids) { mutableStateOf(measureGrids) }
    var preEditSnapshot by remember(song.title) { mutableStateOf(EditorSnapshot(song, annotations, measureGrids)) }
    val undoStack = remember(song.title) { mutableStateListOf<EditorSnapshot>() }

    var transposeSemitones by remember(song.title, initialTransposeSemitones) { mutableIntStateOf(initialTransposeSemitones) }
    var activeFifths by remember(song.title, initialTargetFifths) { mutableIntStateOf(initialTargetFifths ?: song.originalFifths) }

    var showControlsBar by remember { mutableStateOf(false) }
    var showTransposeSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showMetronomeSheet by remember { mutableStateOf(false) }
    var showMetadataDialog by remember { mutableStateOf(false) }
    var isEditMode by rememberSaveable(song.title) { mutableStateOf(false) }
    var isHandwritingMode by rememberSaveable(song.title) { mutableStateOf(false) }

    var cursorMeasureIdx by rememberSaveable(song.title) { mutableIntStateOf(0) }
    var cursorBeatSlot by rememberSaveable(song.title) { mutableIntStateOf(0) }
    val safeCursorMeasure = cursorMeasureIdx.coerceIn(0, (editableSong.measures.size - 1).coerceAtLeast(0))
    val editorCursor = EditorCursor(safeCursorMeasure, cursorBeatSlot.coerceAtLeast(0))
    fun setCursor(c: EditorCursor) {
        cursorMeasureIdx = c.measureIndex.coerceIn(0, (editableSong.measures.size - 1).coerceAtLeast(0))
        cursorBeatSlot = c.beatSlot.coerceAtLeast(0)
    }

    var editorTabModeName by rememberSaveable(song.title) { mutableStateOf(EditorTabMode.CHORDS.name) }
    val editorTabMode = runCatching { EditorTabMode.valueOf(editorTabModeName) }.getOrDefault(EditorTabMode.CHORDS)
    fun setTabMode(mode: EditorTabMode) { editorTabModeName = mode.name }

    var awaitingBass by rememberSaveable(song.title) { mutableStateOf(false) }
    var editingBass by rememberSaveable(song.title) { mutableStateOf(false) }
    var rhythmSelectedSlot by rememberSaveable(song.title) { mutableIntStateOf(0) }

    val measureBounds = remember { mutableStateMapOf<Int, ComposeRect>() }
    var containerRootOffset by remember { mutableStateOf(Offset.Zero) }
    var selectionStart by remember { mutableStateOf<Int?>(null) }
    var selectionEnd by remember { mutableStateOf<Int?>(null) }
    var showSelectionSheet by remember { mutableStateOf(false) }
    var clipboard by remember { mutableStateOf<ChartClipboard?>(null) }
    var selectedScope by remember { mutableStateOf(ClipboardScope.ALL) }
    var pendingPasteTarget by remember { mutableStateOf<Int?>(null) }

    val selectedRange: IntRange? = remember(selectionStart, selectionEnd) {
        val s = selectionStart; val e = selectionEnd
        if (s != null && e != null) minOf(s, e)..maxOf(s, e) else null
    }

    LaunchedEffect(editableSong.measures.size) {
        measureBounds.keys.retainAll { it < editableSong.measures.size }
    }

    fun clearSelection() { selectionStart = null; selectionEnd = null; showSelectionSheet = false }
    fun findMeasureAtRoot(rootPt: Offset): Int? = measureBounds.entries.firstOrNull { (_, rect) -> rect.contains(rootPt) }?.key

    fun enterEditMode() {
        preEditSnapshot = EditorSnapshot(editableSong, editableAnns, editableGrids)
        undoStack.clear(); clearSelection(); pendingPasteTarget = null
        showControlsBar = false; isHandwritingMode = false; awaitingBass = false; editingBass = false; isEditMode = true
    }

    fun discardAndExitEdit() {
        editableSong = preEditSnapshot.song; editableAnns = preEditSnapshot.annotations; editableGrids = preEditSnapshot.grids
        onSaveFullSongWithExtras(preEditSnapshot.song, preEditSnapshot.annotations, preEditSnapshot.grids)
        undoStack.clear(); clearSelection(); pendingPasteTarget = null
        awaitingBass = false; editingBass = false; isHandwritingMode = false; isEditMode = false
    }

    fun applySongEdit(nextSong: ParsedSong) {
        if (nextSong == editableSong) return
        if (undoStack.size >= 40) undoStack.removeAt(0)
        undoStack.add(EditorSnapshot(editableSong, editableAnns, editableGrids))
        editableSong = nextSong; onSaveFullSong(nextSong)
    }

    fun applyFullEdit(nextSong: ParsedSong, nextAnns: List<MeasureAnnotationEntity>, nextGrids: List<MeasureGridEntity>) {
        if (undoStack.size >= 40) undoStack.removeAt(0)
        undoStack.add(EditorSnapshot(editableSong, editableAnns, editableGrids))
        editableSong = nextSong; editableAnns = nextAnns; editableGrids = nextGrids
        onSaveFullSongWithExtras(nextSong, nextAnns, nextGrids)
    }

    fun updateActiveMeasure(transform: (ParsedMeasure) -> ParsedMeasure) {
        val l = editableSong.measures.toMutableList()
        if (l.isEmpty()) return
        val idx = editorCursor.measureIndex.coerceIn(0, l.lastIndex)
        l[idx] = transform(l[idx])
        applySongEdit(editableSong.copy(measures = l))
    }

    fun undoEdit() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.removeAt(undoStack.lastIndex)
        editableSong = prev.song; editableAnns = prev.annotations; editableGrids = prev.grids
        awaitingBass = false; editingBass = false
        onSaveFullSongWithExtras(prev.song, prev.annotations, prev.grids)
    }

    var metPlaying by remember { mutableStateOf(false) }
    val metBpmState = remember(song.title) { mutableIntStateOf((editableSong.tempo ?: 120).coerceIn(30, 280)) }
    val metBeatsState = remember(song.title) { mutableIntStateOf(defaultBeatsPerMeasure(editableSong.beatsPerMeasure, editableSong.beatType).coerceIn(1, 7)) }
    var metCurrentBeat by remember { mutableIntStateOf(0) }

    MetronomeAudioEffect(metPlaying, metBpmState, metBeatsState) { metCurrentBeat = it }

    val isDark = settings.theme == ReadingTheme.DARK_STAGE
    val chartBg = if (isDark) Color(0xFF000000) else Color(0xFFF6F1E7)
    val chartInk = if (isDark) Color(0xFFF3F3F5) else Color(0xFF23201B)
    val chartMuted = if (isDark) Color(0xFFA8A8B2) else Color(0xFF6B655B)
    val signColor = if (isDark) Color(0xFFFFD54F) else Color(0xFFC62828)
    val toolBarOrange = Color(0xFFE66000)

    val effectiveShift = transposeSemitones + settings.instrument.semitones
    val effectiveFifths = applyInstrumentFifths(activeFifths, settings.instrument)

    val keyList = if (editableSong.isMinor) MinorKeys else MajorKeys
    val originalKey = remember(editableSong.originalFifths, editableSong.isMinor) { keyList.minByOrNull { abs(it.fifths - editableSong.originalFifths) } ?: keyList.first() }
    val displayOriginalKey = remember(originalKey, settings.instrument, editableSong.isMinor) {
        val semi = ((originalKey.semitoneFromC + settings.instrument.semitones) % 12 + 12) % 12
        val f = applyInstrumentFifths(originalKey.fifths, settings.instrument)
        keyList.firstOrNull { it.semitoneFromC == semi && it.fifths == f } ?: keyList.firstOrNull { it.semitoneFromC == semi } ?: originalKey
    }
    val currentKeyLabel = remember(effectiveFifths, effectiveShift, editableSong.isMinor) {
        val targetSemi = ((originalKey.semitoneFromC + effectiveShift) % 12 + 12) % 12
        keyList.firstOrNull { it.semitoneFromC == targetSemi && it.fifths == effectiveFifths }?.label ?: keyList.firstOrNull { it.semitoneFromC == targetSemi }?.label ?: originalKey.label
    }

    val defBarCells = if (editableSong.barsPerLine >= 8) 2 else defaultBeatsPerMeasure(editableSong.beatsPerMeasure, editableSong.beatType)
    val annotationsByMeasure = remember(editableAnns) { editableAnns.groupBy { it.measureNumber } }
    val gridsByMeasure = remember(editableGrids) { editableGrids.associate { it.measureNumber to it.slotCount } }
    val measureRows = remember(editableSong.measures, editableSong.barsPerLine, defBarCells) { buildMeasureRowsIndexed(editableSong.measures, editableSong.barsPerLine, defBarCells) }
    val activeMeasureNum = editableSong.measures.getOrNull(editorCursor.measureIndex)?.number ?: 1
    val activeMeasureSlots = ChartEditorOps.slotsForMeasure(editableSong, editorCursor.measureIndex)
    val activeRhythmSlots = gridsByMeasure[activeMeasureNum] ?: activeMeasureSlots.coerceIn(1, 12)

    val orangeChipColors = FilterChipDefaults.filterChipColors(selectedContainerColor = toolBarOrange, selectedLabelColor = Color.White)

    Column(
        Modifier.fillMaxSize().background(chartBg)
            .pointerInput(isEditMode) {
                detectTapGestures(
                    onTap = { if (!isEditMode) showControlsBar = !showControlsBar },
                    onLongPress = { if (!isEditMode) showExportSheet = true }
                )
            }
    ) {
        if (isEditMode) {
            Surface(color = toolBarOrange, contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Edit, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isHandwritingMode) tr("Escritura manuscrita", "Handwriting") else tr("Editando (mantén pulsado para seleccionar)", "Editing (long-press to select)"),
                        fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton({ discardAndExitEdit() }, Modifier.size(34.dp)) { Icon(Icons.Default.Close, tr("Descartar cambios", "Discard changes"), tint = Color.White) }
                    Spacer(Modifier.width(4.dp))
                    IconButton({ clearSelection(); pendingPasteTarget = null; isEditMode = false; isHandwritingMode = false; awaitingBass = false; editingBass = false }, Modifier.size(34.dp)) {
                        Icon(Icons.Default.Check, tr("Guardar y salir", "Save and exit"), tint = Color(0xFFFFEE58))
                    }
                }
            }
            clipboard?.let { clip ->
                Surface(color = Color(0xFF2B2B36), contentColor = Color.White, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ContentCopy, null, tint = Color(0xFFFFD54F), modifier = Modifier.size(15.dp))
                        Text("${clip.items.size} ${tr("comp.", "bars")} (${clip.scope.displayLabel(isEs)})", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        FilledTonalButton(
                            { pendingPasteTarget = editorCursor.measureIndex },
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = toolBarOrange, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp), modifier = Modifier.height(28.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, null, Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
                            Text("${tr("Pegar en", "Paste at")} ${tr("C.", "B.")}${editorCursor.measureIndex + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton({ clipboard = null }, Modifier.size(26.dp)) { Icon(Icons.Default.Close, tr("Limpiar", "Clear"), tint = Color.White, modifier = Modifier.size(16.dp)) }
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            BoxWithConstraints(
                Modifier.fillMaxSize().then(if (isEditMode) Modifier else Modifier.statusBarsPadding().navigationBarsPadding())
                    .padding(horizontal = 3.dp, vertical = 2.dp)
                    .onGloballyPositioned { containerRootOffset = it.boundsInRoot().topLeft }
                    .pointerInput(isEditMode) {
                        if (!isEditMode) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = { localOffset ->
                                findMeasureAtRoot(containerRootOffset + localOffset)?.let { selectionStart = it; selectionEnd = it; showSelectionSheet = false }
                            },
                            onDrag = { change, _ -> change.consume(); findMeasureAtRoot(containerRootOffset + change.position)?.let { selectionEnd = it } },
                            onDragEnd = { if (selectionStart != null && selectionEnd != null) showSelectionSheet = true },
                            onDragCancel = { clearSelection() }
                        )
                    }
            ) {
                val isLandscape = maxWidth > maxHeight
                val rowCount = measureRows.size.coerceAtLeast(1)
                val targetVisibleRows = if (isLandscape && !isEditMode) ((rowCount + 1) / 2).coerceIn(3, 6) else rowCount
                val hasMetaRow = isEditMode || editableSong.style.isNotBlank() || editableSong.tempo != null || editableSong.composer.isNotBlank()
                val headerEstDp = if (hasMetaRow) 44.dp else 26.dp

                val rowHasTopList = measureRows.map { row -> row.any { (_, m) -> m.rehearsalMark != null || m.hasSegno || m.hasCoda || m.hasFermata || !m.staffText.isNullOrBlank() } }
                val rowHasAnnList = measureRows.map { row -> isEditMode || row.any { (_, m) -> annotationsByMeasure[m.number].orEmpty().isNotEmpty() } }
                val rowHasBotList = measureRows.map { row -> row.any { (_, m) -> !m.repeatCountText.isNullOrBlank() || !m.bottomText.isNullOrBlank() } }

                val marksCount = rowHasTopList.count { it }; val annCount = rowHasAnnList.count { it }
                val noneTopCount = measureRows.indices.count { !rowHasTopList[it] && !rowHasAnnList[it] }
                val botCount = rowHasBotList.count { it }

                val useRoomy = !isEditMode && isLandscape
                val marksBandDp = if (useRoomy) 19.dp else 16.dp; val topBandDp = if (useRoomy) 20.dp else 17.dp
                val plainTopDp = if (useRoomy) 6.dp else 4.dp; val bottomBandDp = if (useRoomy) 20.dp else 17.dp
                val plainBottomDp = if (useRoomy) 3.dp else 2.dp; val rowGapDp = if (useRoomy) 6.dp else 2.dp

                val barHeightDp = if (isLandscape && !isEditMode) {
                    val visRows = targetVisibleRows.coerceAtLeast(1)
                    val estFixed = headerEstDp + (topBandDp * minOf(annCount, visRows)) + (marksBandDp * minOf(marksCount, visRows)) + (rowGapDp * (visRows - 1)) + 8.dp
                    ((maxHeight - estFixed) / visRows).coerceIn(46.dp, 68.dp)
                } else {
                    val finalFixedDp = headerEstDp + marksBandDp * marksCount + topBandDp * annCount + plainTopDp * noneTopCount + bottomBandDp * botCount + plainBottomDp * (rowCount - botCount) + rowGapDp * (rowCount - 1) + 6.dp
                    ((maxHeight - finalFixedDp) / rowCount).coerceIn(32.dp, 62.dp)
                }
                val minColsPerRow = maxOf(4, editableSong.barsPerLine)
                val rowTargetUnits = minColsPerRow * defBarCells

                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(rowGapDp)) {
                    item {
                        val headerMod = if (isEditMode) {
                            Modifier.fillMaxWidth().height(headerEstDp).border(1.dp, toolBarOrange.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                .clickable { showMetadataDialog = true }.padding(horizontal = 6.dp)
                        } else Modifier.fillMaxWidth().height(headerEstDp).padding(horizontal = 6.dp)
                        Column(headerMod, verticalArrangement = Arrangement.Center) {
                            Text(editableSong.title, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = chartInk, fontFamily = HandwrittenChordFont, fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (hasMetaRow) {
                                Row(Modifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Canvas(Modifier.weight(1f).fillMaxHeight()) {
                                        drawIntoCanvas { canvas ->
                                            val lbl = editableSong.style.ifBlank { if (isEditMode) trS(isEs, "Estilo", "Style") else "" }
                                            ChordRenderer.drawTempoMark(canvas.nativeCanvas, lbl, editableSong.tempo, editableSong.tempoBeatUnit, editableSong.tempoBeatDot, 0f, size.height * 0.78f, 13.5.sp.toPx(), chordTypeface, bravuraTypeface, chartMuted.toArgb())
                                        }
                                    }
                                    if (editableSong.composer.isNotBlank() || isEditMode) {
                                        Text(editableSong.composer.ifBlank { tr("Autor", "Composer") }, color = chartMuted, fontFamily = HandwrittenChordFont, fontSize = 14.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(measureRows) { rowIndex, rowPairs ->
                        val rowHasTop = rowHasTopList[rowIndex]; val rowHasAnnotations = rowHasAnnList[rowIndex]; val rowHasBottom = rowHasBotList[rowIndex]
                        val gutterTimeSig = rowPairs.firstOrNull()?.second?.timeSignatureChange ?: if (rowIndex == 0) (editableSong.beatsPerMeasure to editableSong.beatType) else null
                        val hasCustomWeights = rowPairs.any { (_, m) -> m.customCellCount != null }
                        val rowUsedUnits = rowPairs.sumOf { (_, m) -> m.customCellCount ?: defBarCells }
                        val topBarOffsetDp = if (rowHasTop || rowHasAnnotations) (if (rowHasTop) marksBandDp else 0.dp) + (if (rowHasAnnotations) topBandDp else 0.dp) else plainTopDp
                        val bottomPadDp = if (rowHasBottom) bottomBandDp else plainBottomDp

                        Row(Modifier.fillMaxWidth().height(topBarOffsetDp + barHeightDp + bottomPadDp)) {
                            Canvas(Modifier.width(20.dp).fillMaxHeight()) {
                                if (gutterTimeSig != null) {
                                    drawIntoCanvas { canvas ->
                                        ChordRenderer.drawTimeSignature(canvas.nativeCanvas, gutterTimeSig.first, gutterTimeSig.second, (size.width - 2.dp.toPx()) / 2f, topBarOffsetDp.toPx(), size.height - bottomPadDp.toPx(), chordTypeface, chartInk.toArgb(), size.width - 4.dp.toPx())
                                    }
                                }
                            }
                            rowPairs.forEachIndexed { col, (globalIdx, measure) ->
                                val prevM = rowPairs.getOrNull(col - 1)?.second; val nextM = rowPairs.getOrNull(col + 1)?.second
                                val beatCount = ChartEditorOps.slotsForMeasure(editableSong, globalIdx)
                                val mTs = ChartEditorOps.timeSigAt(editableSong, globalIdx)
                                // Ajustar rejillas rítmicas al tamaño real del trozo de compás (no poner 4 sobre 1 rejilla!)
                                val mDefaultRhythmSlots = (measure.customCellCount ?: defaultBeatsPerMeasure(mTs.first, mTs.second)).coerceIn(1, 12)
                                val selSlot = if (isEditMode && editorCursor.measureIndex == globalIdx) editorCursor.beatSlot else null
                                val cellWeight = if (hasCustomWeights) (measure.customCellCount ?: defBarCells).toFloat().coerceAtLeast(1f) else 1f
                                MeasureCell(
                                    measure = measure, isFirstColumn = (col == 0), isLastColumn = (col == rowPairs.lastIndex),
                                    prevHasRepeatEnd = (prevM?.repeatEnd == true), hideTimeSigInside = true,
                                    nextHasLeftBar = nextM != null && (nextM.repeatStart || nextM.doubleBarStart), nextTimeSig = nextM?.timeSignatureChange,
                                    isSelectedForCopy = isEditMode && selectedRange?.contains(globalIdx) == true,
                                    slotCount = gridsByMeasure[measure.number] ?: mDefaultRhythmSlots, editBeatSlots = beatCount, selectedBeatSlot = selSlot,
                                    reserveTopSpace = rowHasTop, reserveAnnSpace = rowHasAnnotations, reserveBottomSpace = rowHasBottom,
                                    barHeightDp = barHeightDp, topBandDp = topBandDp, marksBandDp = marksBandDp, plainTopDp = plainTopDp, bottomBandDp = bottomBandDp, plainBottomDp = plainBottomDp,
                                    transposeSemitones = effectiveShift, targetFifths = effectiveFifths, sourceFifths = editableSong.originalFifths,
                                    annotations = annotationsByMeasure[measure.number].orEmpty(), isEditMode = isEditMode,
                                    chordFont = HandwrittenChordFont, chordTypeface = chordTypeface, bravuraTypeface = bravuraTypeface,
                                    chartBg = chartBg, chartInk = chartInk, chartMuted = chartMuted, accentColor = signColor,
                                    onSlotClick = { sIdx -> setCursor(EditorCursor(globalIdx, 0)); rhythmSelectedSlot = sIdx; setTabMode(EditorTabMode.RHYTHM); isHandwritingMode = false; awaitingBass = false; editingBass = false },
                                    onBeatCellClick = { bIdx -> setCursor(EditorCursor(globalIdx, bIdx)); awaitingBass = false; editingBass = false; setTabMode(EditorTabMode.CHORDS) },
                                    modifier = Modifier.weight(cellWeight).onGloballyPositioned { coords -> measureBounds[globalIdx] = coords.boundsInRoot() }
                                )
                            }
                            if (hasCustomWeights) {
                                val remUnits = (rowTargetUnits - rowUsedUnits).coerceAtLeast(0)
                                if (remUnits > 0) Spacer(Modifier.weight(remUnits.toFloat()))
                            } else repeat((minColsPerRow - rowPairs.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showControlsBar && !isEditMode, enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Surface(color = toolBarOrange, contentColor = Color.White, shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Volver", "Back"), tint = Color.White) }
                        Text(editableSong.title, Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton({ showTransposeSheet = true }) { TransposeSharpFlatIcon(bravuraTypeface, Color.White) }
                        IconButton({ showMetronomeSheet = true }) { MetronomeIcon(if (metPlaying) Color(0xFFFFEE58) else Color.White) }
                        IconButton({ enterEditMode() }) { Icon(Icons.Default.Edit, tr("Modo edición", "Edit mode"), tint = Color.White) }
                        IconButton({ showExportSheet = true }) { Icon(Icons.Default.Share, tr("Exportar", "Export"), tint = Color.White) }
                    }
                }
            }
        }

        if (isEditMode && isHandwritingMode) {
            HandwritingChordPad(
                cursor = editorCursor, canUndo = undoStack.isNotEmpty(), onExitHandwriting = { isHandwritingMode = false }, onUndo = { undoEdit() },
                onMoveCursor = { delta -> setCursor(ChartEditorOps.moveCursor(editableSong, editorCursor, delta)); awaitingBass = false; editingBass = false },
                onCommitChord = { sym -> applySongEdit(ChartEditorOps.withChordAt(editableSong, editorCursor, sym)); awaitingBass = false; editingBass = false },
                onSetTensionDirectly = { q -> applySongEdit(ChartEditorOps.setQuality(editableSong, editorCursor, q)) }, modifier = Modifier.fillMaxHeight(0.48f)
            )
        } else if (isEditMode) {
            EditorKeyboard(
                song = editableSong, cursor = editorCursor, tabMode = editorTabMode, awaitingBass = awaitingBass, canUndo = undoStack.isNotEmpty(), bravuraTypeface = bravuraTypeface,
                rhythmSlotCount = activeRhythmSlots, rhythmSelectedSlot = rhythmSelectedSlot.coerceIn(0, (activeRhythmSlots - 1).coerceAtLeast(0)),
                rhythmAnnotations = annotationsByMeasure[activeMeasureNum].orEmpty(),
                onChangeTabMode = { setTabMode(it) }, onOpenHandwriting = { isHandwritingMode = true },
                onSelectNote = { step -> val wasA = awaitingBass; val (u, st) = ChartEditorOps.inputNote(editableSong, editorCursor, step, awaitingBass); applySongEdit(u); awaitingBass = st; editingBass = wasA },
                onSetAccidental = { alter, toggle -> applySongEdit(ChartEditorOps.setAccidental(editableSong, editorCursor, alter, editingBass || awaitingBass, toggle)) },
                onToggleSimpleQuality = { tok -> applySongEdit(ChartEditorOps.toggleSimpleQuality(editableSong, editorCursor, tok)) },
                onSetQuality = { q -> applySongEdit(ChartEditorOps.setQuality(editableSong, editorCursor, q)) },
                onTypeChord = { raw -> applySongEdit(ChartEditorOps.withChordAt(editableSong, editorCursor, ChartEditorOps.parseTypedChord(raw))); awaitingBass = false; editingBass = false },
                onSlash = { val (u, na) = ChartEditorOps.handleSlashKey(editableSong, editorCursor, awaitingBass); applySongEdit(u); awaitingBass = na; editingBass = na },
                onClearChord = { applySongEdit(ChartEditorOps.withChordAt(editableSong, editorCursor, null)); awaitingBass = false; editingBass = false },
                onUndo = { undoEdit() },
                onDeleteAndShiftLeft = { val res = ChartEditorOps.deleteCellAndShiftLeftFull(editableSong, editorCursor, editableAnns, editableGrids); applyFullEdit(res.song, res.annotations, res.grids); setCursor(res.cursor); awaitingBass = false; editingBass = false },
                onInsertSpace = { val res = ChartEditorOps.insertSpaceAndShiftRightFull(editableSong, editorCursor, editableAnns, editableGrids); applyFullEdit(res.song, res.annotations, res.grids); setCursor(res.cursor); awaitingBass = false; editingBass = false },
                onMoveCursor = { delta -> setCursor(ChartEditorOps.moveCursor(editableSong, editorCursor, delta)); awaitingBass = false; editingBass = false },
                onSetRepeatMode = { mode -> applySongEdit(ChartEditorOps.setRepeatMode(editableSong, editorCursor.measureIndex, mode)) },
                onAddMeasure = { val res = ChartEditorOps.addMeasureBeforeFull(editableSong, editorCursor.measureIndex, editableAnns, editableGrids); applyFullEdit(res.song, res.annotations, res.grids); setCursor(res.cursor); awaitingBass = false; editingBass = false },
                onRemoveMeasure = { if (editableSong.measures.size > 1) { val res = ChartEditorOps.removeMeasureFull(editableSong, editorCursor.measureIndex, editableAnns, editableGrids); applyFullEdit(res.song, res.annotations, res.grids); setCursor(res.cursor); awaitingBass = false; editingBass = false } },
                onSetTimeSignature = { num, den -> applySongEdit(ChartEditorOps.setTimeSignature(editableSong, editorCursor.measureIndex, num, den)) },
                onToggleSegno = { updateActiveMeasure { it.copy(hasSegno = !it.hasSegno) } },
                onToggleCoda = { updateActiveMeasure { it.copy(hasCoda = !it.hasCoda) } },
                onToggleFermata = { updateActiveMeasure { it.copy(hasFermata = !it.hasFermata) } },
                onToggleFine = { updateActiveMeasure { m -> val nb = if (ChartEditorOps.beatTextAt(m.bottomText, editorCursor.beatSlot).equals("Fine", true)) ChartEditorOps.withBeatText(m.bottomText, editorCursor.beatSlot, null) else ChartEditorOps.withBeatText(m.bottomText, editorCursor.beatSlot, "Fine"); m.copy(bottomText = nb) } },
                onSetRehearsal = { sec -> updateActiveMeasure { it.copy(rehearsalMark = sec) } },
                onSetEnding = { num -> applySongEdit(ChartEditorOps.setEnding(editableSong, editorCursor.measureIndex, num)) },
                onSetLeftBar = { r, d -> updateActiveMeasure { it.copy(repeatStart = r, doubleBarStart = d) } },
                onSetRightBar = { r, d, f -> updateActiveMeasure { it.copy(repeatEnd = r, doubleBarEnd = d, finalBarEnd = f) } },
                onSetMeasureText = { isBot, txt -> updateActiveMeasure { m -> if (isBot) m.copy(bottomText = ChartEditorOps.withBeatText(m.bottomText, editorCursor.beatSlot, txt)) else m.copy(staffText = ChartEditorOps.withBeatText(m.staffText, editorCursor.beatSlot, txt)) } },
                onSelectRhythmSlot = { rhythmSelectedSlot = it },
                onMoveRhythmSlot = { delta ->
                    val measures = editableSong.measures
                    if (measures.isNotEmpty()) {
                        var mIdx = editorCursor.measureIndex.coerceIn(0, measures.lastIndex); var sIdx = rhythmSelectedSlot + delta
                        fun slotsIn(i: Int): Int {
                            val m = measures[i]; val ts = ChartEditorOps.timeSigAt(editableSong, i)
                            return gridsByMeasure[m.number] ?: (m.customCellCount ?: defaultBeatsPerMeasure(ts.first, ts.second)).coerceIn(1, 12)
                        }
                        while (sIdx < 0 && mIdx > 0) { mIdx--; sIdx += slotsIn(mIdx) }
                        while (sIdx >= slotsIn(mIdx) && mIdx < measures.lastIndex) { sIdx -= slotsIn(mIdx); mIdx++ }
                        setCursor(EditorCursor(mIdx, 0)); rhythmSelectedSlot = sIdx.coerceIn(0, (slotsIn(mIdx) - 1).coerceAtLeast(0))
                    }
                },
                onChangeRhythmSubdivision = { cnt -> onChangeMeasureSlots(activeMeasureNum, cnt); if (rhythmSelectedSlot >= cnt) rhythmSelectedSlot = cnt - 1 },
                onSetRhythmSymbol = { sIdx, sym, dot, tie -> onSaveAnnotation(activeMeasureNum, sIdx, sym, dot, tie) },
                onDeleteRhythmSlot = { sIdx -> onDeleteAnnotation(activeMeasureNum, sIdx) },
                onDone = { clearSelection(); pendingPasteTarget = null; isEditMode = false; awaitingBass = false; editingBass = false }
            )
        }
    }

    if (showSelectionSheet && selectedRange != null) {
        val range = selectedRange; val count = range.last - range.first + 1
        val title = if (count == 1) "${tr("Compás", "Bar")} ${range.first + 1}" else "${tr("Compases", "Bars")} ${range.first + 1} – ${range.last + 1} ($count)"
        ModalBottomSheet({ clearSelection() }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(tr("¿Qué quieres copiar o cortar?", "What do you want to copy or cut?"), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ClipboardScope.entries.forEach { sc -> FilterChip(selectedScope == sc, { selectedScope = sc }, { Text(sc.displayLabel(isEs), maxLines = 1, fontSize = 12.sp) }, colors = orangeChipColors) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ clipboard = ChartEditorOps.copySelection(editableSong, range.first, range.last, selectedScope, editableAnns, editableGrids); setCursor(EditorCursor(range.first, 0)); clearSelection() }, Modifier.weight(1f)) {
                        Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Copiar", "Copy"))
                    }
                    OutlinedButton({ val (clip, res) = ChartEditorOps.cutSelection(editableSong, range.first, range.last, selectedScope, editableAnns, editableGrids); clipboard = clip; applyFullEdit(res.song, res.annotations, res.grids); setCursor(res.cursor); clearSelection() }, Modifier.weight(1f)) {
                        Icon(Icons.Default.ContentCut, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Cortar", "Cut"))
                    }
                }
                clipboard?.let { clip ->
                    Button({ val t = range.first; clearSelection(); pendingPasteTarget = t },
                        colors = ButtonDefaults.buttonColors(containerColor = toolBarOrange, contentColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                        Text("${tr("Pegar aquí", "Paste here")} (${clip.items.size} ${tr("comp.", "bars")} • ${clip.scope.displayLabel(isEs)})")
                    }
                }
                TextButton({ clearSelection() }, Modifier.align(Alignment.End)) { Text(tr("Cancelar", "Cancel")) }
            }
        }
    }

    pendingPasteTarget?.let { targetIdx ->
        val clip = clipboard
        if (clip != null) {
            AlertDialog(
                onDismissRequest = { pendingPasteTarget = null },
                title = { Text(tr("Pegar ${clip.items.size} compás(es)", "Paste ${clip.items.size} bar(s)")) },
                text = { Text(tr("¿Quieres sobrescribir desde el compás ${targetIdx + 1} o añadirlos desplazando el resto?", "Overwrite starting at bar ${targetIdx + 1}, or insert and shift the rest?")) },
                confirmButton = {
                    Button({
                        pendingPasteTarget = null
                        val res = ChartEditorOps.pasteAt(editableSong, targetIdx, clip, editableAnns, editableGrids, PasteMode.INSERT)
                        applyFullEdit(res.song, res.annotations, res.grids); setCursor(res.cursor)
                    }, colors = ButtonDefaults.buttonColors(containerColor = toolBarOrange, contentColor = Color.White)) {
                        Text(tr("Añadir", "Insert"))
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton({ pendingPasteTarget = null }) { Text(tr("Cancelar", "Cancel")) }
                        OutlinedButton({
                            pendingPasteTarget = null
                            val res = ChartEditorOps.pasteAt(editableSong, targetIdx, clip, editableAnns, editableGrids, PasteMode.OVERWRITE)
                            applyFullEdit(res.song, res.annotations, res.grids); setCursor(res.cursor)
                        }) { Text(tr("Sobrescribir", "Overwrite")) }
                    }
                }
            )
        } else pendingPasteTarget = null
    }

    if (showMetronomeSheet) {
        MetronomeSheet(metPlaying, metBpmState.intValue, metBeatsState.intValue, metCurrentBeat, { metPlaying = !metPlaying }, { metBpmState.intValue = it }, { metBeatsState.intValue = it }, { showMetronomeSheet = false })
    }
    if (showMetadataDialog) {
        SongMetadataDialog(editableSong.title, editableSong.composer, editableSong.style, editableSong.tempo, editableSong.tempoBeatUnit, editableSong.tempoBeatDot, { showMetadataDialog = false }) { t, c, s, bpm, unit, dot ->
            showMetadataDialog = false; val updated = editableSong.copy(title = t, composer = c, style = s, tempo = bpm, tempoBeatUnit = unit, tempoBeatDot = dot); applySongEdit(updated); onSaveMetadata(t, c, s, bpm, unit, dot)
        }
    }
    if (showTransposeSheet) {
        TransposeBottomSheet(keyList, displayOriginalKey, currentKeyLabel, { chosen ->
            val targetConcertSemi = ((chosen.semitoneFromC - settings.instrument.semitones) % 12 + 12) % 12
            val shift = ((targetConcertSemi - originalKey.semitoneFromC) % 12 + 12) % 12
            val baseF = chosen.fifths - settings.instrument.fifthsShift
            transposeSemitones = shift; activeFifths = baseF; onSaveTranspose(shift, baseF); showTransposeSheet = false
        }, { transposeSemitones = 0; activeFifths = editableSong.originalFifths; onSaveTranspose(0, editableSong.originalFifths); showTransposeSheet = false }, { showTransposeSheet = false })
    }
    if (showExportSheet) {
        ModalBottomSheet({ showExportSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("${tr("Exportar", "Export")} ${editableSong.title} ($currentKeyLabel)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem({ Text(tr("Exportar como PDF", "Export as PDF")) }, leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { showExportSheet = false; onExportPdf(transposeSemitones, activeFifths) })
                ListItem({ Text(tr("Exportar como MusicXML (.musicxml)", "Export as MusicXML (.musicxml)")) }, leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { showExportSheet = false; onExportXml(transposeSemitones, activeFifths) })
                ListItem({ Text(tr("Exportar como HTML (.html)", "Export as HTML (.html)")) }, leadingContent = { Icon(Icons.Default.Language, null) }, modifier = Modifier.clickable { showExportSheet = false; onExportHtml(transposeSemitones, activeFifths) })
            }
        }
    }
}

@Composable
private fun TransposeSharpFlatIcon(bravuraTypeface: Typeface, color: Color) {
    Canvas(Modifier.size(30.dp, 36.dp)) {
        drawIntoCanvas { canvas ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravuraTypeface; textSize = 64f; this.color = color.toArgb() }
            val sb = Rect(); p.getTextBounds("\uE262", 0, 1, sb)
            p.textSize = 64f * ((size.height * 0.48f) / sb.height().toFloat().coerceAtLeast(1f)); p.getTextBounds("\uE262", 0, 1, sb)
            canvas.nativeCanvas.drawText("\uE262", size.width / 2f - (sb.left + sb.right) / 2f, size.height * 0.25f - (sb.top + sb.bottom) / 2f, p)
            p.textSize = 64f; val fb = Rect(); p.getTextBounds("\uE260", 0, 1, fb)
            p.textSize = 64f * ((size.height * 0.50f) / fb.height().toFloat().coerceAtLeast(1f)); p.getTextBounds("\uE260", 0, 1, fb)
            canvas.nativeCanvas.drawText("\uE260", size.width / 2f - (fb.left + fb.right) / 2f, size.height * 0.74f - (fb.top + fb.bottom) / 2f, p)
        }
    }
}

private fun buildMeasureRowsIndexed(measures: List<ParsedMeasure>, barsPerLine: Int, defBarCells: Int): List<List<Pair<Int, ParsedMeasure>>> {
    val maxCols = if (barsPerLine >= 8) 8 else 4; val rowTargetUnits = maxCols * defBarCells
    val rows = mutableListOf<List<Pair<Int, ParsedMeasure>>>(); var current = mutableListOf<Pair<Int, ParsedMeasure>>(); var curUnits = 0
    measures.forEachIndexed { idx, m ->
        val mUnits = m.customCellCount ?: defBarCells
        val hasCustom = m.customCellCount != null || current.any { it.second.customCellCount != null }
        if (current.isNotEmpty() && (m.startsNewLine || (!hasCustom && current.size >= maxCols) || (hasCustom && curUnits + mUnits > rowTargetUnits))) { rows.add(current); current = mutableListOf(); curUnits = 0 }
        current.add(idx to m); curUnits += mUnits
    }
    if (current.isNotEmpty()) rows.add(current); return rows
}
