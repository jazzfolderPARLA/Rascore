package com.tuapp.chords.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MusicSymbolType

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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Transportar a tonalidad", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Original: ${originalKey.label}  •  Actual: $activeKeyLabel", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onResetOriginal) { Text("Original") }
            }
            keys.chunked(4).forEach { rowKeys ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowKeys.forEach { key ->
                        val isSelected = key.label == activeKeyLabel
                        OutlinedButton(
                            onClick = { onSelectKey(key) },
                            modifier = Modifier.weight(1f),
                            colors = if (isSelected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                            border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) { Text(key.label, fontWeight = FontWeight.Bold) }
                    }
                    repeat(4 - rowKeys.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

private data class DraftSlot(
    val symbol: MusicSymbolType,
    val hasDot: Boolean = false,
    val hasTie: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationPickerSheet(
    measureNumber: Int,
    initialSlotIndex: Int,
    currentSlotCount: Int,
    annotationsInMeasure: List<MeasureAnnotationEntity>,
    onSaveAll: (slotCount: Int, items: List<MeasureAnnotationEntity>) -> Unit,
    onDismiss: () -> Unit
) {
    var slotCount by remember { mutableIntStateOf(currentSlotCount) }
    var selectedSlot by remember { mutableIntStateOf(initialSlotIndex.coerceIn(0, slotCount - 1)) }
    val draftSlots = remember {
        mutableStateMapOf<Int, DraftSlot>().apply {
            annotationsInMeasure.forEach { ann ->
                put(ann.slotIndex, DraftSlot(ann.symbolType, ann.hasDot, ann.hasTieToNext))
            }
        }
    }
    val currentDraft = draftSlots[selectedSlot]
    val activeSymbol = currentDraft?.symbol
    val hasDot = currentDraft?.hasDot ?: false
    val hasTie = currentDraft?.hasTie ?: false
    val subdivisionOptions = listOf(3, 4, 6, 8, 9, 12)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Compás $measureNumber • Casilla ${selectedSlot + 1}/$slotCount",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = { draftSlots.remove(selectedSlot) },
                    enabled = currentDraft != null
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Borrar casilla",
                        tint = if (currentDraft != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    )
                }
            }

            Text("Subdivisión del compás:", style = MaterialTheme.typography.labelLarge)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                subdivisionOptions.forEach { count ->
                    val active = slotCount == count
                    FilledTonalButton(
                        onClick = {
                            slotCount = count
                            if (selectedSlot >= count) selectedSlot = count - 1
                        },
                        modifier = Modifier.weight(1f).height(34.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = if (active) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                    ) { Text("$count", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                }
            }

            Text("Casillas del compás (toca para editar varias):", style = MaterialTheme.typography.labelLarge)
            (0 until slotCount).toList().chunked(6).forEach { rowSlots ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowSlots.forEach { s ->
                        val slotDraft = draftSlots[s]
                        val isSel = s == selectedSlot
                        OutlinedButton(
                            onClick = { selectedSlot = s },
                            modifier = Modifier.weight(1f).height(36.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp),
                            colors = when {
                                isSel -> ButtonDefaults.buttonColors()
                                slotDraft != null -> ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                else -> ButtonDefaults.outlinedButtonColors()
                            }
                        ) {
                            if (slotDraft != null) {
                                RhythmGlyph(
                                    symbol = slotDraft.symbol,
                                    color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    fontSize = 16.sp,
                                    hasDot = slotDraft.hasDot,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Text("${s + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    repeat(6 - rowSlots.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            MusicSymbolType.entries.chunked(5).forEach { rowSymbols ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowSymbols.forEach { sym ->
                        val isSelected = sym == activeSymbol
                        Surface(
                            onClick = { draftSlots[selectedSlot] = DraftSlot(sym, hasDot, hasTie) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Column(modifier = Modifier.padding(vertical = 7.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                RhythmGlyph(sym, MaterialTheme.colorScheme.onSurface, 22.sp, false, Modifier.size(28.dp))
                                Text(sym.label, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    repeat(5 - rowSymbols.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(
                    selected = hasDot,
                    onClick = {
                        val base = draftSlots[selectedSlot]?.symbol ?: MusicSymbolType.QUARTER_NOTE
                        draftSlots[selectedSlot] = DraftSlot(base, !hasDot, hasTie)
                    },
                    label = { Text("Con puntillo") },
                    leadingIcon = { Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = hasTie,
                    onClick = {
                        val base = draftSlots[selectedSlot]?.symbol ?: MusicSymbolType.QUARTER_NOTE
                        draftSlots[selectedSlot] = DraftSlot(base, hasDot, !hasTie)
                    },
                    label = { Text("Con ligadura") },
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = {
                    val result = draftSlots.entries
                        .filter { it.key in 0 until slotCount }
                        .sortedBy { it.key }
                        .map { (slotIdx, d) ->
                            MeasureAnnotationEntity(
                                songId = 0,
                                measureNumber = measureNumber,
                                slotIndex = slotIdx,
                                symbolType = d.symbol,
                                hasDot = d.hasDot,
                                hasTieToNext = d.hasTie
                            )
                        }
                    onSaveAll(slotCount, result)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun SongMetadataDialog(
    initialTitle: String,
    initialComposer: String,
    initialStyle: String,
    initialTempo: Int?,
    initialBeatUnit: String,
    initialBeatDot: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, composer: String, style: String, bpm: Int?, beatUnit: String, beatDot: Boolean) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var composer by remember { mutableStateOf(initialComposer) }
    var style by remember { mutableStateOf(initialStyle) }
    var bpmText by remember { mutableStateOf(initialTempo?.toString().orEmpty()) }
    var beatUnit by remember { mutableStateOf(initialBeatUnit) }
    var beatDot by remember { mutableStateOf(initialBeatDot) }

    val units = listOf("quarter" to "Negra", "half" to "Blanca", "eighth" to "Corch.")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar datos de la partitura") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(composer, { composer = it }, label = { Text("Autor / Compositor") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(style, { style = it }, label = { Text("Estilo") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(bpmText, { bpmText = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.width(90.dp))
                }
                Text("Figura del tempo", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    units.forEach { (key, lbl) ->
                        FilterChip(selected = beatUnit == key, onClick = { beatUnit = key }, label = { Text(lbl) })
                    }
                }
                FilterChip(selected = beatDot, onClick = { beatDot = !beatDot }, label = { Text("Con puntillo") })
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = { onSave(title.trim(), composer.trim(), style.trim(), bpmText.toIntOrNull()?.takeIf { it in 30..320 }, beatUnit, beatDot) }
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } }
    )
}
