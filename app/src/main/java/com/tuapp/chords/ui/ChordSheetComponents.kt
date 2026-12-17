package com.tuapp.chords.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.ParsedMeasure

@Composable
fun MeasureCell(
    measure: ParsedMeasure,
    beatsPerMeasure: Int,
    transposeSemitones: Int,
    targetFifths: Int,
    annotations: List<MeasureAnnotationEntity>,
    isEditMode: Boolean,
    onSlotClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val primaryColor = MaterialTheme.colorScheme.onSurface

    val transposedChords = remember(measure.chords, transposeSemitones, targetFifths) {
        measure.chords.map { timed ->
            ChordTransposer.transposeChord(
                chord = timed.chord,
                semitoneShift = transposeSemitones,
                targetFifths = targetFifths
            )
        }
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 82.dp)
            .border(0.5.dp, borderColor)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (measure.repeatStart) {
                drawLine(primaryColor, Offset(4f, 0f), Offset(4f, size.height), strokeWidth = 5f)
                drawLine(primaryColor, Offset(12f, 0f), Offset(12f, size.height), strokeWidth = 2f)
                drawCircle(primaryColor, radius = 3.5f, center = Offset(20f, size.height * 0.4f))
                drawCircle(primaryColor, radius = 3.5f, center = Offset(20f, size.height * 0.6f))
            }
            if (measure.repeatEnd) {
                drawLine(primaryColor, Offset(size.width - 4f, 0f), Offset(size.width - 4f, size.height), strokeWidth = 5f)
                drawLine(primaryColor, Offset(size.width - 12f, 0f), Offset(size.width - 12f, size.height), strokeWidth = 2f)
                drawCircle(primaryColor, radius = 3.5f, center = Offset(size.width - 20f, size.height * 0.4f))
                drawCircle(primaryColor, radius = 3.5f, center = Offset(size.width - 20f, size.height * 0.6f))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            if (transposedChords.isEmpty()) {
                Text(
                    text = "%",
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            } else {
                val chordFontSize = when {
                    transposedChords.size >= 3 -> 15.sp
                    transposedChords.size == 2 -> 18.sp
                    else -> 22.sp
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (transposedChords.size == 1) Arrangement.Start else Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    transposedChords.forEach { chordText ->
                        Text(
                            text = chordText,
                            fontSize = chordFontSize,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            if (annotations.isNotEmpty() || isEditMode) {
                val slotsCount = beatsPerMeasure.coerceIn(2, 6)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        for (slot in 0 until slotsCount) {
                            val ann = annotations.find { it.slotIndex == slot }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(
                                        if (isEditMode) {
                                            Modifier
                                                .padding(1.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                                    RoundedCornerShape(4.dp)
                                                )
                                                .clickable { onSlotClick(slot) }
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (ann != null) {
                                    val dot = if (ann.hasDot) "\uE1E7" else ""
                                    Text(
                                        text = "${ann.symbolType.smuflChar}$dot",
                                        fontFamily = BravuraFontFamily,
                                        fontSize = 23.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    val tieColor = MaterialTheme.colorScheme.primary
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val slotWidth = size.width / slotsCount.toFloat()
                        annotations.filter { it.hasTieToNext }.forEach { ann ->
                            val startX = (ann.slotIndex + 0.55f) * slotWidth
                            val endX = ((ann.slotIndex + 1.45f) * slotWidth).coerceAtMost(size.width)
                            val y = size.height * 0.84f
                            val path = Path().apply {
                                moveTo(startX, y)
                                quadraticTo((startX + endX) / 2f, y + 12f, endX, y)
                            }
                            drawPath(path = path, color = tieColor, style = Stroke(width = 2.5f))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransposeBottomSheet(
    keys: List<KeyChoice>,
    originalKey: KeyChoice,
    activeKeyLabel: String,
    onSelectKey: (KeyChoice) -> Unit,
    onResetOriginal: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Transportar a tonalidad", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Original: ${originalKey.label}  •  Actual: $activeKeyLabel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onResetOriginal) {
                    Text("Original")
                }
            }

            keys.chunked(4).forEach { rowKeys ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowKeys.forEach { key ->
                        val isSelected = key.label == activeKeyLabel
                        OutlinedButton(
                            onClick = { onSelectKey(key) },
                            modifier = Modifier.weight(1f),
                            colors = if (isSelected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                            border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(key.label, fontWeight = FontWeight.Bold)
                        }
                    }
                    repeat(4 - rowKeys.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationPickerSheet(
    measureNumber: Int,
    slotIndex: Int,
    existingAnnotation: MeasureAnnotationEntity?,
    onConfirm: (MusicSymbolType, Boolean, Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSymbol by remember { mutableStateOf(existingAnnotation?.symbolType ?: MusicSymbolType.QUARTER_NOTE) }
    var hasDot by remember { mutableStateOf(existingAnnotation?.hasDot ?: false) }
    var hasTie by remember { mutableStateOf(existingAnnotation?.hasTieToNext ?: false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Compás $measureNumber • Pulso ${slotIndex + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (existingAnnotation != null) {
                    TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Borrar")
                    }
                }
            }

            MusicSymbolType.entries.chunked(4).forEach { rowSymbols ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowSymbols.forEach { sym ->
                        val isSelected = sym == selectedSymbol
                        Surface(
                            onClick = { selectedSymbol = sym },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = sym.smuflChar,
                                    fontFamily = BravuraFontFamily,
                                    fontSize = 28.sp
                                )
                                Text(
                                    text = sym.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilterChip(
                    selected = hasDot,
                    onClick = { hasDot = !hasDot },
                    label = { Text("Con puntillo") },
                    leadingIcon = { Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = hasTie,
                    onClick = { hasTie = !hasTie },
                    label = { Text("Con ligadura") },
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = { onConfirm(selectedSymbol, hasDot, hasTie) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar en compás")
            }
        }
    }
}
