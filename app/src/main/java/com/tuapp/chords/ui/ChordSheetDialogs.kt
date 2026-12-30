package com.tuapp.chords.ui

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.tuapp.chords.R
import com.tuapp.chords.data.LocalIsSpanish
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.data.displayLabel
import com.tuapp.chords.data.tr
import com.tuapp.chords.parser.MusicXmlTagReaders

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
                    Text(tr("Transportar a tonalidad", "Transpose to key"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${tr("Original", "Original")}: ${originalKey.label}  •  ${tr("Actual", "Current")}: $activeKeyLabel", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onResetOriginal) { Text(tr("Original", "Original")) }
            }
            keys.chunked(4).forEach { rowKeys ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowKeys.forEach { key ->
                        val isSelected = key.label == activeKeyLabel
                        val isOriginal = key.label == originalKey.label
                        OutlinedButton(
                            onClick = { onSelectKey(key) },
                            modifier = Modifier.weight(1f),
                            colors = if (isSelected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors(),
                            border = when {
                                isOriginal -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                isSelected -> null
                                else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            }
                        ) { Text(key.label, fontWeight = FontWeight.Bold) }
                    }
                    repeat(4 - rowKeys.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

private data class DraftSlot(val symbol: MusicSymbolType, val hasDot: Boolean = false, val hasTie: Boolean = false)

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
    val isEs = LocalIsSpanish.current
    var slotCount by remember { mutableIntStateOf(currentSlotCount) }
    var selectedSlot by remember { mutableIntStateOf(initialSlotIndex.coerceIn(0, slotCount - 1)) }
    val draftSlots = remember {
        mutableStateMapOf<Int, DraftSlot>().apply {
            annotationsInMeasure.forEach { ann -> put(ann.slotIndex, DraftSlot(ann.symbolType, ann.hasDot, ann.hasTieToNext)) }
        }
    }
    val currentDraft = draftSlots[selectedSlot]
    val activeSymbol = currentDraft?.symbol
    val hasDot = currentDraft?.hasDot ?: false
    val hasTie = currentDraft?.hasTie ?: false
    val subdivisionOptions = listOf(2, 3, 4, 6, 8, 9, 12)
    val orange = Color(0xFFE66000)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${tr("Compás", "Bar")} $measureNumber • ${tr("Casilla", "Slot")} ${selectedSlot + 1}/$slotCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = { draftSlots.remove(selectedSlot) }, enabled = currentDraft != null) {
                    Icon(Icons.Default.Delete, tr("Borrar casilla", "Clear slot"), tint = if (currentDraft != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
                }
            }
            Text(tr("Subdivisión del compás:", "Bar subdivision:"), style = MaterialTheme.typography.labelLarge)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                subdivisionOptions.forEach { count ->
                    val active = slotCount == count
                    FilledTonalButton(
                        onClick = { slotCount = count; if (selectedSlot >= count) selectedSlot = count - 1 },
                        modifier = Modifier.weight(1f).height(34.dp), contentPadding = PaddingValues(0.dp),
                        colors = if (active) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                    ) { Text("$count", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                }
            }
            Text(tr("Casillas del compás:", "Slots in bar:"), style = MaterialTheme.typography.labelLarge)
            (0 until slotCount).toList().chunked(6).forEach { rowSlots ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowSlots.forEach { s ->
                        val slotDraft = draftSlots[s]
                        val isSel = s == selectedSlot
                        OutlinedButton(
                            onClick = { selectedSlot = s },
                            modifier = Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(horizontal = 2.dp),
                            border = if (isSel) BorderStroke(2.dp, orange) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            colors = when {
                                isSel -> ButtonDefaults.outlinedButtonColors(containerColor = orange.copy(alpha = 0.22f))
                                slotDraft != null -> ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                else -> ButtonDefaults.outlinedButtonColors()
                            }
                        ) {
                            if (slotDraft != null) {
                                RhythmGlyph(slotDraft.symbol, MaterialTheme.colorScheme.primary, 16.sp, slotDraft.hasDot, Modifier.size(22.dp))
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
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Column(modifier = Modifier.padding(vertical = 7.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                RhythmGlyph(sym, MaterialTheme.colorScheme.onSurface, 22.sp, false, Modifier.size(28.dp))
                                Text(sym.displayLabel(isEs), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    repeat(5 - rowSymbols.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilterChip(
                    selected = hasDot,
                    onClick = { val base = draftSlots[selectedSlot]?.symbol ?: MusicSymbolType.QUARTER_NOTE; draftSlots[selectedSlot] = DraftSlot(base, !hasDot, hasTie) },
                    label = { Text(tr("Con puntillo", "Dotted")) }, leadingIcon = { Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = hasTie,
                    onClick = { val base = draftSlots[selectedSlot]?.symbol ?: MusicSymbolType.QUARTER_NOTE; draftSlots[selectedSlot] = DraftSlot(base, hasDot, !hasTie) },
                    label = { Text(tr("Con ligadura", "Tied")) }, modifier = Modifier.weight(1f)
                )
            }
            Button(
                onClick = {
                    val result = draftSlots.entries.filter { it.key in 0 until slotCount }.sortedBy { it.key }.map { (slotIdx, d) ->
                        MeasureAnnotationEntity(songId = 0L, measureNumber = measureNumber, slotIndex = slotIdx, symbolType = d.symbol, hasDot = d.hasDot, hasTieToNext = d.hasTie)
                    }
                    onSaveAll(slotCount, result)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(tr("Guardar", "Save"), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun TempoNoteGlyph(
    beatUnit: String,
    withDot: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bravuraTf = remember {
        ResourcesCompat.getFont(context, R.font.bravura_text) ?: Typeface.DEFAULT
    }
    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            val glyph = MusicXmlTagReaders.tempoSymbolSmufl(beatUnit)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = bravuraTf
                textSize = 64f
                this.color = color.toArgb()
            }
            val bounds = Rect()
            paint.getTextBounds(glyph, 0, glyph.length, bounds)
            val targetH = size.height * 0.80f
            paint.textSize = 64f * (targetH / bounds.height().toFloat().coerceAtLeast(1f))
            paint.getTextBounds(glyph, 0, glyph.length, bounds)

            val dotExtra = if (withDot) size.height * 0.24f else 0f
            val maxGlyphW = (size.width - dotExtra).coerceAtLeast(4f)
            if (bounds.width() > maxGlyphW && bounds.width() > 1) {
                paint.textSize *= (maxGlyphW / bounds.width().toFloat())
                paint.getTextBounds(glyph, 0, glyph.length, bounds)
            }

            val totalW = bounds.width().toFloat() + dotExtra
            val startX = (size.width - totalW) / 2f
            val baselineY = size.height / 2f - (bounds.top + bounds.bottom) / 2f
            canvas.nativeCanvas.drawText(glyph, startX - bounds.left, baselineY, paint)

            if (withDot) {
                val dotR = (size.height * 0.085f).coerceIn(1.5f, 3.2f)
                canvas.nativeCanvas.drawCircle(
                    startX + bounds.width() + dotR * 1.8f,
                    baselineY - dotR * 1.8f,
                    dotR,
                    paint
                )
            }
        }
    }
}

@Composable
fun SongMetadataDialog(
    initialTitle: String, initialComposer: String, initialStyle: String, initialTempo: Int?, initialBeatUnit: String, initialBeatDot: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, composer: String, style: String, bpm: Int?, beatUnit: String, beatDot: Boolean) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var composer by remember { mutableStateOf(initialComposer) }
    var style by remember { mutableStateOf(initialStyle) }
    var bpmText by remember { mutableStateOf(initialTempo?.toString().orEmpty()) }
    var beatUnit by remember { mutableStateOf(initialBeatUnit) }
    var beatDot by remember { mutableStateOf(initialBeatDot) }
    val units = listOf("quarter" to tr("Negra", "Quarter"), "half" to tr("Blanca", "Half"), "eighth" to tr("Corchea", "8th"))

    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(tr("Editar datos de la partitura", "Edit chart details")) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(tr("Título", "Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(composer, { composer = it }, label = { Text(tr("Autor / Compositor", "Composer")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(style, { style = it }, label = { Text(tr("Estilo", "Style")) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(bpmText, { bpmText = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.width(90.dp))
                }
                Text(tr("Figura del tempo", "Tempo note value"), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    units.forEach { (key, lbl) ->
                        val selected = beatUnit == key
                        val glyphColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                        FilterChip(
                            selected = selected,
                            onClick = { beatUnit = key },
                            modifier = Modifier.semantics { contentDescription = lbl },
                            label = {
                                TempoNoteGlyph(
                                    beatUnit = key,
                                    withDot = false,
                                    color = glyphColor,
                                    modifier = Modifier.size(width = 24.dp, height = 28.dp)
                                )
                            }
                        )
                    }
                }
                val dotColor = if (beatDot) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                FilterChip(
                    selected = beatDot,
                    onClick = { beatDot = !beatDot },
                    leadingIcon = {
                        TempoNoteGlyph(
                            beatUnit = beatUnit,
                            withDot = true,
                            color = dotColor,
                            modifier = Modifier.size(width = 24.dp, height = 22.dp)
                        )
                    },
                    label = { Text(tr("Con puntillo", "Dotted")) }
                )
            }
        },
        confirmButton = {
            Button(enabled = title.isNotBlank(), onClick = { onSave(title.trim(), composer.trim(), style.trim(), bpmText.toIntOrNull()?.takeIf { it in 30..320 }, beatUnit, beatDot) }) { Text(tr("Guardar", "Save")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancelar", "Cancel")) } }
    )
}
