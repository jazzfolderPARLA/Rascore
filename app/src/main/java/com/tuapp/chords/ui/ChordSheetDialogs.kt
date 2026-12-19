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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationPickerSheet(
    measureNumber: Int,
    initialSlotIndex: Int,
    currentSlotCount: Int,
    annotationsInMeasure: List<MeasureAnnotationEntity>,
    onChangeSlotCount: (Int) -> Unit,
    onConfirm: (slotIndex: Int, MusicSymbolType, Boolean, Boolean) -> Unit,
    onDelete: (slotIndex: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var slotCount by remember { mutableIntStateOf(currentSlotCount) }
    var selectedSlot by remember { mutableIntStateOf(initialSlotIndex.coerceIn(0, slotCount - 1)) }
    val existing = annotationsInMeasure.find { it.slotIndex == selectedSlot }

    var selectedSymbol by remember(selectedSlot) { mutableStateOf(existing?.symbolType ?: MusicSymbolType.QUARTER_NOTE) }
    var hasDot by remember(selectedSlot) { mutableStateOf(existing?.hasDot ?: false) }
    var hasTie by remember(selectedSlot) { mutableStateOf(existing?.hasTieToNext ?: false) }

    val subdivisionOptions = listOf(3, 4, 6, 8, 9, 12)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Compás $measureNumber • Casilla ${selectedSlot + 1}/$slotCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (existing != null) {
                    TextButton(onClick = { onDelete(selectedSlot) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Borrar")
                    }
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
                            onChangeSlotCount(count)
                        },
                        modifier = Modifier.weight(1f).height(34.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = if (active) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                    ) { Text("$count", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                }
            }

            Text("Casilla del compás:", style = MaterialTheme.typography.labelLarge)
            (0 until slotCount).toList().chunked(6).forEach { rowSlots ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowSlots.forEach { s ->
                        val hasAnn = annotationsInMeasure.any { it.slotIndex == s }
                        val isSel = s == selectedSlot
                        OutlinedButton(
                            onClick = { selectedSlot = s },
                            modifier = Modifier.weight(1f).height(34.dp),
                            contentPadding = PaddingValues(0.dp),
                            colors = when {
                                isSel -> ButtonDefaults.buttonColors()
                                hasAnn -> ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                                else -> ButtonDefaults.outlinedButtonColors()
                            }
                        ) { Text("${s + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                    repeat(6 - rowSlots.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            MusicSymbolType.entries.chunked(5).forEach { rowSymbols ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowSymbols.forEach { sym ->
                        val isSelected = sym == selectedSymbol
                        Surface(
                            onClick = { selectedSymbol = sym },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                RhythmGlyph(
                                    symbol = sym,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 24.sp,
                                    hasDot = false,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text(sym.label, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                onClick = { onConfirm(selectedSlot, selectedSymbol, hasDot, hasTie) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar en casilla ${selectedSlot + 1}")
            }
        }
    }
}
