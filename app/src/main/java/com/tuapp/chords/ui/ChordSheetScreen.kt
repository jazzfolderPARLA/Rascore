package com.tuapp.chords.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuapp.chords.R
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.parser.ParsedSong
import kotlin.math.abs

val BravuraFontFamily = FontFamily(Font(R.font.bravura_text))

data class KeyChoice(
    val label: String,
    val semitoneFromC: Int,
    val fifths: Int
)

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
    initialTransposeSemitones: Int,
    initialTargetFifths: Int?,
    setlistPositionLabel: String? = null,
    onBack: () -> Unit,
    onSaveTranspose: (semitones: Int, targetFifths: Int) -> Unit,
    onSaveAnnotation: (measureNumber: Int, slotIndex: Int, symbol: MusicSymbolType, hasDot: Boolean, hasTie: Boolean) -> Unit,
    onDeleteAnnotation: (measureNumber: Int, slotIndex: Int) -> Unit
) {
    var transposeSemitones by remember(song.title, initialTransposeSemitones) {
        mutableIntStateOf(initialTransposeSemitones)
    }
    var activeFifths by remember(song.title, initialTargetFifths) {
        mutableIntStateOf(initialTargetFifths ?: song.originalFifths)
    }

    var showTransposeSheet by remember { mutableStateOf(false) }
    var isEditMode by remember { mutableStateOf(false) }
    var editingSlot by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val keyList = if (song.isMinor) MinorKeys else MajorKeys
    val originalKey = remember(song) {
        keyList.minByOrNull { abs(it.fifths - song.originalFifths) } ?: keyList.first()
    }
    val currentKeyLabel = remember(activeFifths, transposeSemitones, song.isMinor) {
        val targetSemi = ((originalKey.semitoneFromC + transposeSemitones) % 12 + 12) % 12
        keyList.firstOrNull { it.semitoneFromC == targetSemi && it.fifths == activeFifths }?.label
            ?: keyList.firstOrNull { it.semitoneFromC == targetSemi }?.label
            ?: originalKey.label
    }

    val annotationsByMeasure = remember(annotations) {
        annotations.groupBy { it.measureNumber }
    }
    val measureRows = remember(song.measures) {
        song.measures.chunked(4)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = song.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Bold
                        )
                        val subtitle = buildString {
                            if (song.composer.isNotBlank()) append("${song.composer} • ")
                            append("${song.beatsPerMeasure}/${song.beatType}")
                            if (setlistPositionLabel != null) append(" • $setlistPositionLabel")
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = { showTransposeSheet = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(text = currentKeyLabel, fontWeight = FontWeight.Bold)
                    }

                    IconToggleButton(
                        checked = isEditMode,
                        onCheckedChange = { isEditMode = it }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Anotaciones musicales",
                            tint = if (isEditMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (isEditMode) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Modo Anotación: pulsa cualquier pulso en un compás",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        IconButton(onClick = { isEditMode = false }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar modo edición")
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(measureRows) { rowMeasures ->
                val sectionMarks = rowMeasures.mapNotNull { it.rehearsalMark }.distinct()
                if (sectionMarks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sectionMarks.forEach { mark ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = mark,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    for (col in 0 until 4) {
                        val measure = rowMeasures.getOrNull(col)
                        if (measure != null) {
                            MeasureCell(
                                measure = measure,
                                beatsPerMeasure = song.beatsPerMeasure,
                                transposeSemitones = transposeSemitones,
                                targetFifths = activeFifths,
                                annotations = annotationsByMeasure[measure.number].orEmpty(),
                                isEditMode = isEditMode,
                                onSlotClick = { slotIdx ->
                                    if (isEditMode) {
                                        editingSlot = measure.number to slotIdx
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (showTransposeSheet) {
        TransposeBottomSheet(
            keys = keyList,
            originalKey = originalKey,
            activeKeyLabel = currentKeyLabel,
            onSelectKey = { chosen ->
                val shift = ((chosen.semitoneFromC - originalKey.semitoneFromC) % 12 + 12) % 12
                transposeSemitones = shift
                activeFifths = chosen.fifths
                onSaveTranspose(shift, chosen.fifths)
                showTransposeSheet = false
            },
            onResetOriginal = {
                transposeSemitones = 0
                activeFifths = song.originalFifths
                onSaveTranspose(0, song.originalFifths)
                showTransposeSheet = false
            },
            onDismiss = { showTransposeSheet = false }
        )
    }

    editingSlot?.let { (measureNum, slotIdx) ->
        val existing = annotationsByMeasure[measureNum]?.find { it.slotIndex == slotIdx }
        AnnotationPickerSheet(
            measureNumber = measureNum,
            slotIndex = slotIdx,
            existingAnnotation = existing,
            onConfirm = { symbol, hasDot, hasTie ->
                onSaveAnnotation(measureNum, slotIdx, symbol, hasDot, hasTie)
                editingSlot = null
            },
            onDelete = {
                onDeleteAnnotation(measureNum, slotIdx)
                editingSlot = null
            },
            onDismiss = { editingSlot = null }
        )
    }
}
