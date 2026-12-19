package com.tuapp.chords.ui

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
    onChangeMeasureSlots: (measureNumber: Int, slotCount: Int) -> Unit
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

    var showTransposeSheet by remember { mutableStateOf(false) }
    var isEditMode by remember { mutableStateOf(false) }
    var editingSlot by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val activeChordFont = if (settings.fontStyle == ChartFontStyle.HANDWRITTEN) HandwrittenChordFont else ModernChordFont
    val isDark = settings.theme == ReadingTheme.DARK_STAGE
    val chartBg = if (isDark) Color(0xFF000000) else Color(0xFFF6F1E7)
    val chartInk = if (isDark) Color(0xFFF3F3F5) else Color(0xFF23201B)
    val chartMuted = if (isDark) Color(0xFFA8A8B2) else Color(0xFF6B655B)
    val accentColor = if (isDark) Color(0xFF64B5F6) else Color(0xFF1E5F9E)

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

    Scaffold(
        containerColor = chartBg,
        contentColor = chartInk,
        topBar = {
            Column(
                modifier = Modifier.fillMaxWidth().background(chartBg).statusBarsPadding().padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = chartMuted)
                    }
                    Text(
                        text = song.title,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        color = chartInk,
                        fontFamily = activeChordFont,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = { showTransposeSheet = true },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(currentKeyLabel, color = accentColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    IconButton(onClick = { isEditMode = !isEditMode }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Anotar", tint = if (isEditMode) accentColor else chartMuted, modifier = Modifier.size(18.dp))
                    }
                }

                val leftInfo = buildString {
                    if (song.style.isNotBlank()) append("(${song.style})")
                    if (song.tempo != null) { if (isNotEmpty()) append(" "); append("♩=${song.tempo}") }
                    if (setlistPositionLabel != null) { if (isNotEmpty()) append("  •  "); append(setlistPositionLabel) }
                }
                if (leftInfo.isNotBlank() || song.composer.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(leftInfo, color = chartMuted, fontFamily = activeChordFont, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (song.composer.isNotBlank()) {
                            Text(song.composer, color = chartMuted, fontFamily = activeChordFont, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (isEditMode) {
                Surface(color = accentColor.copy(alpha = 0.2f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Modo Anotación: toca arriba de un compás", color = chartInk, fontSize = 13.sp)
                        IconButton(onClick = { isEditMode = false }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = chartInk)
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(chartBg).padding(padding).padding(horizontal = 2.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(measureRows) { rowIndex, rowMeasures ->
                val rowHasTop = rowMeasures.any { it.rehearsalMark != null || it.hasSegno || it.hasCoda || !it.staffText.isNullOrBlank() }
                val rowHasAnnotations = isEditMode || rowMeasures.any { annotationsByMeasure[it.number].orEmpty().isNotEmpty() }
                val rowHasBottom = rowMeasures.any { !it.repeatCountText.isNullOrBlank() || !it.bottomText.isNullOrBlank() }
                val firstMeasure = rowMeasures.firstOrNull()
                val gutterTimeSig = firstMeasure?.timeSignatureChange
                    ?: if (rowIndex == 0) (song.beatsPerMeasure to song.beatType) else null
                val colsInRow = maxOf(4, rowMeasures.size)

                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Canvas(modifier = Modifier.width(21.dp).fillMaxHeight()) {
                        if (gutterTimeSig != null) {
                            val topBarOffset = (if (rowHasTop) 23.dp else 10.dp) + (if (rowHasAnnotations) 28.dp else 0.dp)
                            val bottomPad = if (rowHasBottom) 16.dp else 3.dp
                            val barTop = topBarOffset.toPx()
                            val barBot = size.height - bottomPad.toPx()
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
                            val nextHasLeftBar = nextM != null && nextM.timeSignatureChange == null && (nextM.repeatStart || nextM.doubleBarStart)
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
                                accentColor = accentColor,
                                onSlotClick = { slotIdx -> if (isEditMode) editingSlot = measure.number to slotIdx },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(28.dp)) }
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
