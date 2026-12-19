package com.tuapp.chords.ui

import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlin.math.abs

val BravuraFontFamily = FontFamily(Font(R.font.bravura_text))

val ModernChordFont = FontFamily(
    Font(R.font.barlow_condensed_regular, FontWeight.Normal),
    Font(R.font.barlow_condensed_regular, FontWeight.Medium),
    Font(R.font.barlow_condensed_bold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold)
)

val HandwrittenChordFont = FontFamily(Font(R.font.petaluma_script))

data class KeyChoice(val label: String, val semitoneFromC: Int, val fifths: Int)

private val MajorKeys = listOf(
    KeyChoice("C", 0, 0),   KeyChoice("Db", 1, -5), KeyChoice("D", 2, 2),   KeyChoice("Eb", 3, -3),
    KeyChoice("E", 4, 4),   KeyChoice("F", 5, -1),  KeyChoice("F#", 6, 6),  KeyChoice("Gb", 6, -6),
    KeyChoice("G", 7, 1),   KeyChoice("Ab", 8, -4), KeyChoice("A", 9, 3),   KeyChoice("Bb", 10, -2),
    KeyChoice("B", 11, 5)
)

private val MinorKeys = listOf(
    KeyChoice("Cm", 0, -3), KeyChoice("C#m", 1, 4), KeyChoice("Dm", 2, -1), KeyChoice("Ebm", 3, -6),
    KeyChoice("Em", 4, 1),  KeyChoice("Fm", 5, -4), KeyChoice("F#m", 6, 3), KeyChoice("Gm", 7, -2),
    KeyChoice("G#m", 8, 5), KeyChoice("Am", 9, 0),  KeyChoice("Bbm", 10, -5), KeyChoice("Bm", 11, 2)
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
    onChangeMeasureSlots: (measureNumber: Int, slotCount: Int) -> Unit,
    onExportPdf: (semitones: Int, targetFifths: Int) -> Unit = { _, _ -> },
    onExportXml: (semitones: Int, targetFifths: Int) -> Unit = { _, _ -> }
) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val context = LocalContext.current
    val chordTypeface = remember(settings.fontStyle) {
        val resId = if (settings.fontStyle == ChartFontStyle.HANDWRITTEN) {
            R.font.petaluma_script
        } else {
            R.font.barlow_condensed_bold
        }
        ResourcesCompat.getFont(context, resId) ?: Typeface.DEFAULT_BOLD
    }
    val bravuraTypeface = remember {
        ResourcesCompat.getFont(context, R.font.bravura_text) ?: Typeface.DEFAULT
    }

    var transposeSemitones by remember(song.title, initialTransposeSemitones) { mutableIntStateOf(initialTransposeSemitones) }
    var activeFifths by remember(song.title, initialTargetFifths) { mutableIntStateOf(initialTargetFifths ?: song.originalFifths) }

    var showControlsBar by remember { mutableStateOf(false) }
    var showTransposeSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var isEditMode by remember { mutableStateOf(false) }
    var editingSlot by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val activeChordFont = if (settings.fontStyle == ChartFontStyle.HANDWRITTEN) HandwrittenChordFont else ModernChordFont
    val isDark = settings.theme == ReadingTheme.DARK_STAGE
    val chartBg = if (isDark) Color(0xFF000000) else Color(0xFFF6F1E7)
    val chartInk = if (isDark) Color(0xFFF3F3F5) else Color(0xFF23201B)
    val chartMuted = if (isDark) Color(0xFFA8A8B2) else Color(0xFF6B655B)
    val signColor = if (isDark) Color(0xFFFFD54F) else Color(0xFFC62828)
    val toolBarOrange = Color(0xFFE66000)

    val keyList = if (song.isMinor) MinorKeys else MajorKeys
    val originalKey = remember(song) { keyList.minByOrNull { abs(it.fifths - song.originalFifths) } ?: keyList.first() }
    val currentKeyLabel = remember(activeFifths, transposeSemitones, song.isMinor) {
        val targetSemi = ((originalKey.semitoneFromC + transposeSemitones) % 12 + 12) % 12
        keyList.firstOrNull { it.semitoneFromC == targetSemi && it.fifths == activeFifths }?.label
            ?: keyList.firstOrNull { it.semitoneFromC == targetSemi }?.label
            ?: originalKey.label
    }

    val annotationsByMeasure = remember(annotations) { annotations.groupBy { it.measureNumber } }
    val gridsByMeasure = remember(measureGrids) { measureGrids.associate { it.measureNumber to it.slotCount } }
    val measureRows = remember(song.measures) { buildMeasureRows(song.measures) }
    val defaultSlots = song.beatsPerMeasure.coerceIn(2, 12)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(chartBg)
            .pointerInput(isEditMode) {
                detectTapGestures(
                    onTap = {
                        if (!isEditMode) showControlsBar = !showControlsBar
                    }
                )
            }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 3.dp, vertical = 2.dp)
        ) {
            val rowCount = measureRows.size.coerceAtLeast(1)
            val hasMetaRow = song.style.isNotBlank() || song.tempo != null || setlistPositionLabel != null || song.composer.isNotBlank()
            val headerEstDp = if (hasMetaRow) 44.dp else 26.dp

            val rowHasTopList = measureRows.map { row ->
                row.any { it.rehearsalMark != null || it.hasSegno || it.hasCoda || !it.staffText.isNullOrBlank() }
            }
            val rowHasAnnList = measureRows.map { row ->
                isEditMode || row.any { annotationsByMeasure[it.number].orEmpty().isNotEmpty() }
            }
            val rowHasBotList = measureRows.map { row ->
                row.any { !it.repeatCountText.isNullOrBlank() || !it.bottomText.isNullOrBlank() }
            }

            val topCount = rowHasTopList.count { it }
            val annCount = rowHasAnnList.count { it }
            val botCount = rowHasBotList.count { it }

            val compactFixedDp = headerEstDp +
                (topCount * 21 + (rowCount - topCount) * 4).dp +
                (annCount * 21).dp +
                (botCount * 17 + (rowCount - botCount) * 2).dp +
                ((rowCount - 1) * 2).dp + 8.dp

            val compactBarH = (maxHeight - compactFixedDp) / rowCount
            val useRoomy = compactBarH > 54.dp

            val topStripDp = if (useRoomy) 22.dp else 19.dp
            val topGapDp = 2.dp
            val plainTopDp = if (useRoomy) 7.dp else 4.dp
            val annHeightDp = if (useRoomy) 25.dp else 21.dp
            val bottomBandDp = if (useRoomy) 20.dp else 17.dp
            val plainBottomDp = if (useRoomy) 3.dp else 2.dp
            val rowGapDp = if (useRoomy) 6.dp else 2.dp

            val finalFixedDp = headerEstDp +
                (topStripDp + topGapDp) * topCount + plainTopDp * (rowCount - topCount) +
                annHeightDp * annCount +
                bottomBandDp * botCount + plainBottomDp * (rowCount - botCount) +
                rowGapDp * (rowCount - 1) + 8.dp

            val barHeightDp = ((maxHeight - finalFixedDp) / rowCount).coerceIn(30.dp, 62.dp)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(rowGapDp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(headerEstDp)
                            .padding(horizontal = 6.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = song.title,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            color = chartInk,
                            fontFamily = activeChordFont,
                            fontSize = 20.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hasMetaRow) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    drawIntoCanvas { canvas ->
                                        val stylePlusSetlist = buildString {
                                            if (song.style.isNotBlank()) append(song.style)
                                            if (setlistPositionLabel != null) {
                                                if (isNotEmpty()) append("  •  ")
                                                append(setlistPositionLabel)
                                            }
                                        }
                                        ChordRenderer.drawTempoMark(
                                            canvas = canvas.nativeCanvas,
                                            styleText = stylePlusSetlist,
                                            tempo = song.tempo,
                                            beatUnit = song.tempoBeatUnit,
                                            beatDot = song.tempoBeatDot,
                                            startX = 0f,
                                            baselineY = size.height * 0.78f,
                                            textSize = 13.5.sp.toPx(),
                                            chordTypeface = chordTypeface,
                                            bravuraTypeface = bravuraTypeface,
                                            color = chartMuted.toArgb()
                                        )
                                    }
                                }
                                if (song.composer.isNotBlank()) {
                                    Text(
                                        song.composer,
                                        color = chartMuted,
                                        fontFamily = activeChordFont,
                                        fontSize = 14.sp,
                                        lineHeight = 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                itemsIndexed(measureRows) { rowIndex, rowMeasures ->
                    val rowHasTop = rowHasTopList[rowIndex]
                    val rowHasAnnotations = rowHasAnnList[rowIndex]
                    val rowHasBottom = rowHasBotList[rowIndex]
                    val firstMeasure = rowMeasures.firstOrNull()
                    val gutterTimeSig = firstMeasure?.timeSignatureChange
                        ?: if (rowIndex == 0) (song.beatsPerMeasure to song.beatType) else null
                    val colsInRow = maxOf(4, rowMeasures.size)

                    val topHeaderDp = if (rowHasTop) topStripDp + topGapDp else plainTopDp
                    val topBarOffsetDp = topHeaderDp + (if (rowHasAnnotations) annHeightDp else 0.dp)
                    val bottomPadDp = if (rowHasBottom) bottomBandDp else plainBottomDp
                    val rowTotalHeightDp = topBarOffsetDp + barHeightDp + bottomPadDp

                    Row(modifier = Modifier.fillMaxWidth().height(rowTotalHeightDp)) {
                        Canvas(modifier = Modifier.width(20.dp).fillMaxHeight()) {
                            if (gutterTimeSig != null) {
                                val barTop = topBarOffsetDp.toPx()
                                val barBot = size.height - bottomPadDp.toPx()
                                drawIntoCanvas { canvas ->
                                    ChordRenderer.drawTimeSignature(
                                        canvas = canvas.nativeCanvas,
                                        beats = gutterTimeSig.first,
                                        beatType = gutterTimeSig.second,
                                        centerX = (size.width - 2.dp.toPx()) / 2f,
                                        barTop = barTop,
                                        barBot = barBot,
                                        chordTypeface = chordTypeface,
                                        color = chartInk.toArgb(),
                                        maxWidth = size.width - 4.dp.toPx()
                                    )
                                }
                            }
                        }

                        for (col in 0 until colsInRow) {
                            val measure = rowMeasures.getOrNull(col)
                            if (measure != null) {
                                val prevM = rowMeasures.getOrNull(col - 1)
                                val nextM = rowMeasures.getOrNull(col + 1)
                                val nextHasLeftBar = nextM != null && (nextM.repeatStart || nextM.doubleBarStart)
                                val slots = gridsByMeasure[measure.number] ?: defaultSlots
                                MeasureCell(
                                    measure = measure,
                                    isFirstColumn = (col == 0),
                                    isLastColumn = (col == rowMeasures.lastIndex),
                                    prevHasRepeatEnd = (prevM?.repeatEnd == true),
                                    hideTimeSigInside = (col == 0),
                                    nextHasLeftBar = nextHasLeftBar,
                                    slotCount = slots,
                                    reserveTopSpace = rowHasTop,
                                    reserveAnnSpace = rowHasAnnotations,
                                    reserveBottomSpace = rowHasBottom,
                                    barHeightDp = barHeightDp,
                                    topStripDp = topStripDp,
                                    topGapDp = topGapDp,
                                    plainTopDp = plainTopDp,
                                    annHeightDp = annHeightDp,
                                    bottomBandDp = bottomBandDp,
                                    plainBottomDp = plainBottomDp,
                                    transposeSemitones = transposeSemitones,
                                    targetFifths = activeFifths,
                                    annotations = annotationsByMeasure[measure.number].orEmpty(),
                                    isEditMode = isEditMode,
                                    chordFont = activeChordFont,
                                    chordTypeface = chordTypeface,
                                    bravuraTypeface = bravuraTypeface,
                                    chartBg = chartBg,
                                    chartInk = chartInk,
                                    chartMuted = chartMuted,
                                    accentColor = signColor,
                                    onSlotClick = { slotIdx -> if (isEditMode) editingSlot = measure.number to slotIdx },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (isEditMode) {
                    item { Spacer(Modifier.height(48.dp)) }
                }
            }
        }

        AnimatedVisibility(
            visible = showControlsBar && !isEditMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Surface(
                color = toolBarOrange,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
                    }
                    Text(
                        text = song.title,
                        modifier = Modifier.weight(1f),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = { showTransposeSheet = true },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                    ) {
                        Text(
                            text = "\uE260\uE262",
                            fontFamily = BravuraFontFamily,
                            fontSize = 18.sp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(currentKeyLabel, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    IconButton(onClick = {
                        showControlsBar = false
                        isEditMode = true
                    }) {
                        Icon(Icons.Default.Edit, contentDescription = "Modo edición", tint = Color.White)
                    }
                    IconButton(onClick = { showExportSheet = true }) {
                        Icon(Icons.Default.Share, contentDescription = "Exportar", tint = Color.White)
                    }
                }
            }
        }

        if (isEditMode) {
            Surface(
                color = toolBarOrange,
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Modo Edición: toca arriba de un compás", color = Color.White, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    IconButton(onClick = { isEditMode = false }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
                    }
                }
            }
        }
    }

    if (showTransposeSheet) {
        TransposeBottomSheet(
            keys = keyList,
            originalKey = originalKey,
            activeKeyLabel = currentKeyLabel,
            onSelectKey = { chosen ->
                val shift = ((chosen.semitoneFromC - originalKey.semitoneFromC) % 12 + 12) % 12
                transposeSemitones = shift; activeFifths = chosen.fifths
                onSaveTranspose(shift, chosen.fifths); showTransposeSheet = false
            },
            onResetOriginal = {
                transposeSemitones = 0; activeFifths = song.originalFifths
                onSaveTranspose(0, song.originalFifths); showTransposeSheet = false
            },
            onDismiss = { showTransposeSheet = false }
        )
    }

    if (showExportSheet) {
        ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("Exportar ${song.title} ($currentKeyLabel)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(
                    headlineContent = { Text("Exportar como PDF") },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showExportSheet = false
                        onExportPdf(transposeSemitones, activeFifths)
                    }
                )
                ListItem(
                    headlineContent = { Text("Exportar como MusicXML (.musicxml)") },
                    leadingContent = { Icon(Icons.Default.Code, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showExportSheet = false
                        onExportXml(transposeSemitones, activeFifths)
                    }
                )
            }
        }
    }

    editingSlot?.let { (measureNum, slotIdx) ->
        val currentSlots = gridsByMeasure[measureNum] ?: defaultSlots
        val measureAnns = annotationsByMeasure[measureNum].orEmpty()
        AnnotationPickerSheet(
            measureNumber = measureNum,
            initialSlotIndex = slotIdx,
            currentSlotCount = currentSlots,
            annotationsInMeasure = measureAnns,
            onChangeSlotCount = { newCount -> onChangeMeasureSlots(measureNum, newCount) },
            onConfirm = { targetSlot, symbol, hasDot, hasTie ->
                onSaveAnnotation(measureNum, targetSlot, symbol, hasDot, hasTie)
                editingSlot = null
            },
            onDelete = { targetSlot ->
                onDeleteAnnotation(measureNum, targetSlot)
                editingSlot = null
            },
            onDismiss = { editingSlot = null }
        )
    }
}

private fun buildMeasureRows(measures: List<ParsedMeasure>): List<List<ParsedMeasure>> {
    val rows = mutableListOf<List<ParsedMeasure>>()
    var current = mutableListOf<ParsedMeasure>()
    for (m in measures) {
        if (m.startsNewLine && current.isNotEmpty()) { rows.add(current); current = mutableListOf() }
        current.add(m)
        if (current.size == 4) { rows.add(current); current = mutableListOf() }
    }
    if (current.isNotEmpty()) rows.add(current)
    return rows
}
