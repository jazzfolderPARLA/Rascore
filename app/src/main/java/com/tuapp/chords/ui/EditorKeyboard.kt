package com.tuapp.chords.ui

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.data.tr
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.MeasureRepeatMode
import com.tuapp.chords.parser.ParsedSong

private enum class EditorPopup { NONE, TENSIONS, ACCIDENTALS, TYPE_CHORD, REPEATS, MEASURE_TS, SIGNS, SECTIONS, ENDINGS, BARLINES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorKeyboard(
    song: ParsedSong, cursor: EditorCursor, tabMode: EditorTabMode, awaitingBass: Boolean, canUndo: Boolean,
    bravuraTypeface: Typeface, rhythmSlotCount: Int, rhythmSelectedSlot: Int, rhythmAnnotations: List<MeasureAnnotationEntity>,
    onChangeTabMode: (EditorTabMode) -> Unit, onOpenHandwriting: () -> Unit, onSelectNote: (String) -> Unit,
    onSetAccidental: (alter: Int, toggleIfSame: Boolean) -> Unit, onToggleSimpleQuality: (String) -> Unit,
    onSetQuality: (String) -> Unit, onTypeChord: (String) -> Unit = {}, onSlash: () -> Unit, onClearChord: () -> Unit,
    onUndo: () -> Unit, onDeleteAndShiftLeft: () -> Unit, onInsertSpace: () -> Unit, onMoveCursor: (Int) -> Unit,
    onSetRepeatMode: (MeasureRepeatMode) -> Unit, onAddMeasure: () -> Unit, onRemoveMeasure: () -> Unit,
    onSetTimeSignature: (Int, Int) -> Unit, onToggleSegno: () -> Unit, onToggleCoda: () -> Unit,
    onToggleFermata: () -> Unit, onToggleFine: () -> Unit, onSetRehearsal: (String?) -> Unit,
    onSetEnding: (String?) -> Unit,
    onSetLeftBar: (repeatStart: Boolean, doubleBarStart: Boolean) -> Unit,
    onSetRightBar: (repeatEnd: Boolean, doubleBarEnd: Boolean, finalBarEnd: Boolean) -> Unit,
    onSetMeasureText: (isBottom: Boolean, text: String?) -> Unit,
    onSelectRhythmSlot: (Int) -> Unit, onMoveRhythmSlot: (Int) -> Unit = {},
    onChangeRhythmSubdivision: (Int) -> Unit,
    onSetRhythmSymbol: (slotIndex: Int, symbol: MusicSymbolType, hasDot: Boolean, hasTie: Boolean) -> Unit,
    onDeleteRhythmSlot: (Int) -> Unit, onDone: () -> Unit
) {
    val orange = Color(0xFFE66000); val panelBg = Color(0xFF1A1A22)
    val keyBg = Color(0xFF2B2B36); val keyAltBg = Color(0xFF363644)
    var activePopup by remember { mutableStateOf(EditorPopup.NONE) }

    val measure = song.measures.getOrNull(cursor.measureIndex)
    val curChord = measure?.let { ChartEditorOps.chordAt(it, cursor.beatSlot)?.chord }
    val chordPreview = curChord?.let {
        val txt = ChordTransposer.formatChordText(it, unicodeAccidentals = true)
        if (awaitingBass && it.bassStep == null) "$txt/" else txt
    } ?: "—"

    val orangeChipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = orange,
        selectedLabelColor = Color.White,
        labelColor = Color.White
    )

    Surface(color = panelBg, contentColor = Color.White, shadowElevation = 12.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(color = keyBg, shape = RoundedCornerShape(7.dp), modifier = Modifier.weight(1f).clickable { activePopup = EditorPopup.TYPE_CHORD }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)) {
                        Text("${tr("C.", "B.")}${cursor.measureIndex + 1}·${tr("P.", "Bt.")}${cursor.beatSlot + 1} $chordPreview", fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                            color = if (awaitingBass) Color(0xFFFFD54F) else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.Edit, tr("Escribir", "Type"), tint = Color(0xFFFFD54F), modifier = Modifier.size(14.dp))
                    }
                }
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { onOpenHandwriting() }, contentAlignment = Alignment.Center) {
                    FountainPenIcon(Color(0xFFFFD54F))
                }
                listOf(
                    EditorTabMode.CHORDS to tr("Acordes", "Chords"),
                    EditorTabMode.RHYTHM to tr("Rítmica", "Rhythm"),
                    EditorTabMode.TEXT to tr("Texto", "Text")
                ).forEach { (mode, label) ->
                    Box(Modifier.clip(RoundedCornerShape(7.dp)).background(if (tabMode == mode) orange else keyBg).clickable { onChangeTabMode(mode) }.padding(horizontal = 7.dp, vertical = 5.dp)) {
                        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(orange).clickable { onDone() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, "OK", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            when (tabMode) {
                EditorTabMode.CHORDS -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Column(Modifier.weight(0.95f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("A", "B", "C").forEach { n -> EdKey(n, keyBg, Modifier.weight(1f), 19.sp) { onSelectNote(n) } } }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf("D", "E", "F").forEach { n -> EdKey(n, keyBg, Modifier.weight(1f), 19.sp) { onSelectNote(n) } } }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                EdKey("G", keyBg, Modifier.weight(1f), 19.sp) { onSelectNote("G") }
                                EdKey("/", if (awaitingBass) orange else keyAltBg, Modifier.weight(1f), 20.sp) { onSlash() }
                                Box(Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { onClearChord() }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, tr("Borrar", "Clear"), tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Column(Modifier.weight(1.45f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.weight(0.75f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { onSetAccidental(1, true) }, contentAlignment = Alignment.Center) { BravuraCenteredGlyph("\uE262", bravuraTypeface, Color.White, 0.72f) }
                                Box(Modifier.weight(0.75f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { onSetAccidental(-1, true) }, contentAlignment = Alignment.Center) { BravuraCenteredGlyph("\uE260", bravuraTypeface, Color.White, 0.76f) }
                                Box(Modifier.weight(0.85f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { activePopup = EditorPopup.ACCIDENTALS }, contentAlignment = Alignment.Center) { BravuraCenteredGlyph("\uE261\uE263", bravuraTypeface, Color.White, 0.62f) }
                                Box(Modifier.weight(1.25f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(orange.copy(alpha = 0.92f)).clickable { activePopup = EditorPopup.TENSIONS }, contentAlignment = Alignment.Center) {
                                    C7b9ChordLabel(Color.White)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                EdKey("-", keyAltBg, Modifier.weight(1f), 22.sp) { onToggleSimpleQuality("-") }
                                EdKey("+", keyAltBg, Modifier.weight(1f), 21.sp) { onToggleSimpleQuality("+") }
                                EdKey("o", keyAltBg, Modifier.weight(1f), 20.sp) { onToggleSimpleQuality("o") }
                                EdKey("ø", keyAltBg, Modifier.weight(1f), 20.sp) { onToggleSimpleQuality("ø") }
                                EdKey("7", keyAltBg, Modifier.weight(1f), 19.sp) { onToggleSimpleQuality("7") }
                                EdKey("Δ", keyAltBg, Modifier.weight(1f), 19.sp) { onToggleSimpleQuality("Δ") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.weight(0.8f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(if (canUndo) keyAltBg else keyBg.copy(alpha = 0.45f)).clickable(enabled = canUndo) { onUndo() }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, tr("Deshacer", "Undo"), tint = if (canUndo) Color.White else Color.Gray, modifier = Modifier.size(18.dp))
                                }
                                Box(Modifier.weight(0.9f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { onDeleteAndShiftLeft() }, contentAlignment = Alignment.Center) { FatArrowIcon(false, Color.White) }
                                Box(Modifier.weight(0.9f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { onInsertSpace() }, contentAlignment = Alignment.Center) { FatArrowIcon(true, Color.White) }
                                EdKey(tr("Escribir", "Type"), orange.copy(alpha = 0.85f), Modifier.weight(1.1f), 11.sp) { activePopup = EditorPopup.TYPE_CHORD }
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { activePopup = EditorPopup.REPEATS }, contentAlignment = Alignment.Center) { RepeatMeasureIcon(false, Color.White) }
                        Box(Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { activePopup = EditorPopup.MEASURE_TS }, contentAlignment = Alignment.Center) { TimeSigToolbarIcon(Color.White) }
                        Box(Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { activePopup = EditorPopup.SIGNS }, contentAlignment = Alignment.Center) { BravuraCenteredGlyph("\uE047", bravuraTypeface, Color.White, 0.78f) }
                        Box(Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { activePopup = EditorPopup.SECTIONS }, contentAlignment = Alignment.Center) {
                            Box(Modifier.border(1.4.dp, Color.White, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                                Text("A", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                        Box(Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { activePopup = EditorPopup.ENDINGS }, contentAlignment = Alignment.Center) { FirstEndingIcon(Color.White) }
                        Box(Modifier.weight(1f).height(33.dp).clip(RoundedCornerShape(7.dp)).background(keyAltBg).clickable { activePopup = EditorPopup.BARLINES }, contentAlignment = Alignment.Center) { BarlinePreviewIcon(BarIconType.DOUBLE, Color.White) }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        NavArrowButton(tr("Anterior", "Prev"), true, keyBg, Modifier.weight(1f)) { onMoveCursor(-1) }
                        NavArrowButton(tr("Siguiente", "Next"), false, orange, Modifier.weight(1f)) { onMoveCursor(1) }
                    }
                }

                EditorTabMode.TEXT -> {
                    var isBottom by remember(cursor.measureIndex) { mutableStateOf(true) }
                    val rawField = if (isBottom) measure?.bottomText else measure?.staffText
                    val existingTxt = ChartEditorOps.beatTextAt(rawField, cursor.beatSlot)
                    var txtInput by remember(cursor.measureIndex, cursor.beatSlot, isBottom, existingTxt) { mutableStateOf(existingTxt) }
                    val presets = listOf("to coda", "D.S. al Coda", "D.C. al Fine", "Fine", "7x", "2x", "3x", "Solo")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(isBottom, { isBottom = true }, { Text(tr("Debajo del sistema", "Below system")) }, colors = orangeChipColors)
                        FilterChip(!isBottom, { isBottom = false }, { Text(tr("Encima del compás", "Above bar")) }, colors = orangeChipColors)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) { presets.take(4).forEach { p -> EdKey(p, keyAltBg, Modifier.weight(1f), 10.5.sp) { txtInput = p; onSetMeasureText(isBottom, p) } } }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) { presets.drop(4).forEach { p -> EdKey(p, keyAltBg, Modifier.weight(1f), 10.5.sp) { txtInput = p; onSetMeasureText(isBottom, p) } } }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            txtInput, { txtInput = it }, placeholder = { Text(tr("Texto en pulso ${cursor.beatSlot + 1}...", "Text at beat ${cursor.beatSlot + 1}...")) }, singleLine = true, modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                                focusedBorderColor = orange, unfocusedBorderColor = Color(0xFF555566), cursorColor = orange
                            )
                        )
                        Button(
                            { onSetMeasureText(isBottom, txtInput.trim().ifBlank { null }) },
                            colors = ButtonDefaults.buttonColors(containerColor = orange, contentColor = Color.White)
                        ) { Text("OK", fontWeight = FontWeight.Bold) }
                        IconButton({ txtInput = ""; onSetMeasureText(isBottom, null) }) { Icon(Icons.Default.Delete, tr("Borrar", "Clear"), tint = Color(0xFFFF8A80)) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NavArrowButton(tr("Anterior", "Prev"), true, keyBg, Modifier.weight(1f)) { onMoveCursor(-1) }
                        NavArrowButton(tr("Siguiente", "Next"), false, orange, Modifier.weight(1f)) { onMoveCursor(1) }
                    }
                }

                EditorTabMode.RHYTHM -> {
                    val curAnn = rhythmAnnotations.find { it.slotIndex == rhythmSelectedSlot }
                    val curDot = curAnn?.hasDot ?: false; val curTie = curAnn?.hasTieToNext ?: false
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(38.dp, 30.dp).clip(RoundedCornerShape(7.dp)).background(keyBg).clickable { onMoveRhythmSlot(-1) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Casilla anterior", "Previous slot"), tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            Box(Modifier.size(38.dp, 30.dp).clip(RoundedCornerShape(7.dp)).background(orange).clickable { onMoveRhythmSlot(1) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, tr("Casilla siguiente", "Next slot"), tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            listOf(2, 3, 4, 6, 8, 9, 12).forEach { c ->
                                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(if (rhythmSlotCount == c) orange else keyBg).clickable { onChangeRhythmSubdivision(c) }.padding(horizontal = 6.dp, vertical = 4.dp)) {
                                    Text("$c", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
                            IconButton({ onDeleteRhythmSlot(rhythmSelectedSlot) }, enabled = curAnn != null, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Delete, tr("Borrar", "Clear"), tint = if (curAnn != null) Color(0xFFFF8A80) else Color.Gray, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (s in 0 until rhythmSlotCount) {
                            val ann = rhythmAnnotations.find { it.slotIndex == s }; val sel = s == rhythmSelectedSlot
                            Box(Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(6.dp))
                                .background(when { sel -> orange.copy(alpha = 0.28f); ann != null -> keyAltBg; else -> keyBg })
                                .border(if (sel) 2.dp else 0.dp, if (sel) orange else Color.Transparent, RoundedCornerShape(6.dp))
                                .clickable { onSelectRhythmSlot(s) }, contentAlignment = Alignment.Center) {
                                if (ann != null) RhythmGlyph(ann.symbolType, Color.White, 14.sp, ann.hasDot, Modifier.size(20.dp))
                                else Text("${s + 1}", fontSize = 10.sp, color = Color.White, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                    MusicSymbolType.entries.chunked(5).forEach { rowSyms ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowSyms.forEach { sym ->
                                Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(7.dp)).background(if (curAnn?.symbolType == sym) orange else keyBg).clickable { onSetRhythmSymbol(rhythmSelectedSlot, sym, curDot, curTie) }, contentAlignment = Alignment.Center) {
                                    RhythmGlyph(sym, Color.White, 16.sp, false, Modifier.size(24.dp))
                                }
                            }
                            repeat(5 - rowSyms.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(curDot, { onSetRhythmSymbol(rhythmSelectedSlot, curAnn?.symbolType ?: MusicSymbolType.QUARTER_NOTE, !curDot, curTie) }, { Text(tr("Puntillo", "Dotted")) }, colors = orangeChipColors, modifier = Modifier.weight(1f))
                        FilterChip(curTie, { onSetRhythmSymbol(rhythmSelectedSlot, curAnn?.symbolType ?: MusicSymbolType.QUARTER_NOTE, curDot, !curTie) }, { Text(tr("Ligadura", "Tied")) }, colors = orangeChipColors, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (activePopup == EditorPopup.ACCIDENTALS) {
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Row(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ onSetAccidental(0, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(56.dp)) { Text("\uE261", fontFamily = BravuraFontFamily, fontSize = 30.sp) }
                OutlinedButton({ onSetAccidental(2, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(56.dp)) { Text("\uE263", fontFamily = BravuraFontFamily, fontSize = 30.sp) }
                OutlinedButton({ onSetAccidental(-2, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(56.dp)) { Text("\uE264", fontFamily = BravuraFontFamily, fontSize = 30.sp) }
            }
        }
    }

    if (activePopup == EditorPopup.TYPE_CHORD) {
        var typed by remember(cursor) { mutableStateOf(curChord?.let { ChordTransposer.formatChordText(it, false) }.orEmpty()) }
        val previewParsed = remember(typed) { ChartEditorOps.parseTypedChord(typed) }
        AlertDialog(
            onDismissRequest = { activePopup = EditorPopup.NONE }, title = { Text(tr("Escribir acorde", "Type chord")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(typed, { typed = it }, label = { Text(tr("Ej: F#m7b5, BbΔ, G/B, Csus2, Bbsus4", "e.g. F#m7b5, BbΔ, G/B, Csus2, Bbsus4")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text(
                        if (typed.isBlank() || typed.equals("x", true)) tr("Vacío, x o N.C. borra la casilla", "Empty, x or N.C. clears the beat")
                        else previewParsed?.let { "${tr("Resultado", "Result")}: ${ChordTransposer.formatChordText(it, true)}" } ?: tr("Formato no reconocido", "Unrecognized format"),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                        color = if (previewParsed != null || typed.isBlank() || typed.equals("x", true)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = { Button({ onTypeChord(typed); activePopup = EditorPopup.NONE }) { Text("OK") } },
            dismissButton = { TextButton({ activePopup = EditorPopup.NONE }) { Text(tr("Cancelar", "Cancel")) } }
        )
    }

    if (activePopup == EditorPopup.TENSIONS) {
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Tensiones y calidades", "Tensions & qualities"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton({ onSetQuality(""); activePopup = EditorPopup.NONE }) { Text(tr("Mayor (limpio)", "Major (plain)")) }
                }
                ChordTensionOptions.chunked(5).forEach { rowT ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowT.forEach { q ->
                            OutlinedButton({ onSetQuality(q); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(40.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                                Text(q, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        repeat(5 - rowT.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    if (activePopup == EditorPopup.SECTIONS) {
        var customSec by remember { mutableStateOf("") }
        val activeSectionLabel = measure?.rehearsalMark?.takeIf { it.isNotBlank() }
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Tipo de parte / sección", "Section mark"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("IN", "A", "B", "C", "D", "V").forEach { sec ->
                        val isCur = activeSectionLabel == sec
                        FilledTonalButton({ onSetRehearsal(sec); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(46.dp), contentPadding = PaddingValues(0.dp),
                            colors = if (isCur) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()) {
                            Text(sec, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(customSec, { customSec = it.take(6) }, label = { Text(tr("Personalizado (ej. E, OUT)", "Custom (e.g. E, OUT)")) }, singleLine = true, modifier = Modifier.weight(1f))
                    Button({ if (customSec.isNotBlank()) onSetRehearsal(customSec.trim().uppercase()); activePopup = EditorPopup.NONE }, enabled = customSec.isNotBlank()) { Text("OK") }
                }
                OutlinedButton({ onSetRehearsal(null); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text(tr("Quitar parte", "Clear section")) }
            }
        }
    }

    if (activePopup == EditorPopup.REPEATS) {
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ onSetRepeatMode(MeasureRepeatMode.ONE_BAR); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth().height(48.dp)) { RepeatMeasureIcon(false, Color.White) }
                Button({ onSetRepeatMode(MeasureRepeatMode.TWO_BAR_FIRST); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth().height(48.dp)) { RepeatMeasureIcon(true, Color.White) }
                OutlinedButton({ onSetRepeatMode(MeasureRepeatMode.NONE); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text(tr("Quitar", "Clear")) }
            }
        }
    }

    if (activePopup == EditorPopup.MEASURE_TS) {
        val curTs = ChartEditorOps.timeSigAt(song, cursor.measureIndex)
        var num by remember { mutableIntStateOf(curTs.first) }
        var den by remember { mutableIntStateOf(curTs.second.let { if (it in listOf(1, 2, 4, 8, 16)) it else 4 }) }
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ onAddMeasure(); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(44.dp)) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Añadir compás", "Add bar"), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton({ onRemoveMeasure(); activePopup = EditorPopup.NONE }, Modifier.width(60.dp).height(44.dp), contentPadding = PaddingValues(0.dp), enabled = song.measures.size > 1) {
                        Icon(Icons.Default.Delete, tr("Borrar compás", "Delete bar"))
                    }
                }
                HorizontalDivider()
                Text(tr("Numerador (2..12):", "Numerator (2..12):"), style = MaterialTheme.typography.labelLarge)
                (2..12).toList().chunked(6).forEach { rowN ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowN.forEach { n ->
                            FilledTonalButton({ num = n }, Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(0.dp),
                                colors = if (num == n) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()) { Text("$n", fontWeight = FontWeight.Bold) }
                        }
                        repeat(6 - rowN.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Text(tr("Denominador (1, 2, 4, 8, 16):", "Denominator (1, 2, 4, 8, 16):"), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(1, 2, 4, 8, 16).forEach { d ->
                        FilledTonalButton({ den = d }, Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(0.dp),
                            colors = if (den == d) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()) { Text("$d", fontWeight = FontWeight.Bold) }
                    }
                }
                Button({ onSetTimeSignature(num, den); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text("$num/$den", fontWeight = FontWeight.Bold) }
            }
        }
    }

    if (activePopup == EditorPopup.SIGNS) {
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Signos de navegación", "Navigation signs"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ onToggleSegno(); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(54.dp)) { Text("\uE047", fontFamily = BravuraFontFamily, fontSize = 28.sp) }
                    OutlinedButton({ onToggleCoda(); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(54.dp)) { Text("\uE048", fontFamily = BravuraFontFamily, fontSize = 28.sp) }
                    OutlinedButton({ onToggleFermata(); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(54.dp)) { Text("\uE4C0", fontFamily = BravuraFontFamily, fontSize = 28.sp) }
                    OutlinedButton({ onToggleFine(); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(54.dp)) { Text("FINE", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                }
            }
        }
    }

    if (activePopup == EditorPopup.ENDINGS) {
        var customMode by remember { mutableStateOf(false) }; var customText by remember { mutableStateOf("") }
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Casillas", "Endings"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("1", "2", "3").forEach { n -> Button({ onSetEnding(n); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text(n, fontWeight = FontWeight.Bold) } }
                    FilledTonalButton({ customMode = !customMode }, Modifier.weight(1.4f)) { Text(tr("Usuario", "Custom")) }
                }
                if (customMode) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(customText, { customText = it }, label = { Text(tr("Número o vacío", "Number or empty")) }, singleLine = true, modifier = Modifier.weight(1f))
                        Button({ onSetEnding(customText.trim()); activePopup = EditorPopup.NONE }) { Text("OK") }
                    }
                }
                OutlinedButton({ onSetEnding(null); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text(tr("Quitar", "Clear")) }
            }
        }
    }

    if (activePopup == EditorPopup.BARLINES) {
        val barColor = MaterialTheme.colorScheme.onSurface
        ModalBottomSheet({ activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Barra izquierda", "Left barline"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ onSetLeftBar(false, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(50.dp)) { BarlinePreviewIcon(BarIconType.SINGLE, barColor) }
                    OutlinedButton({ onSetLeftBar(false, true); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(50.dp)) { BarlinePreviewIcon(BarIconType.DOUBLE, barColor) }
                    OutlinedButton({ onSetLeftBar(true, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(50.dp)) { BarlinePreviewIcon(BarIconType.REPEAT_START, barColor) }
                }
                Text(tr("Barra derecha", "Right barline"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ onSetRightBar(false, false, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(50.dp)) { BarlinePreviewIcon(BarIconType.SINGLE, barColor) }
                    OutlinedButton({ onSetRightBar(false, true, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(50.dp)) { BarlinePreviewIcon(BarIconType.DOUBLE, barColor) }
                    OutlinedButton({ onSetRightBar(true, false, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(50.dp)) { BarlinePreviewIcon(BarIconType.REPEAT_END, barColor) }
                    OutlinedButton({ onSetRightBar(false, false, true); activePopup = EditorPopup.NONE }, Modifier.weight(1f).height(50.dp)) { BarlinePreviewIcon(BarIconType.FINAL, barColor) }
                }
            }
        }
    }
}

@Composable
internal fun C7b9ChordLabel(color: Color) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.Center) {
        Text("C", color = color, fontFamily = HandwrittenChordFont, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
        Text("7♭9", color = color, fontFamily = HandwrittenChordFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, lineHeight = 11.sp, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun TimeSigToolbarIcon(color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("4", color = color, fontFamily = HandwrittenChordFont, fontSize = 12.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold)
        Text("4", color = color, fontFamily = HandwrittenChordFont, fontSize = 12.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold)
    }
}

private enum class BarIconType { SINGLE, DOUBLE, REPEAT_START, REPEAT_END, FINAL }

@Composable
private fun BarlinePreviewIcon(type: BarIconType, color: Color) {
    Canvas(Modifier.size(28.dp)) {
        val w = size.width; val h = size.height; val top = h * 0.12f; val bot = h * 0.88f; val bh = bot - top
        val thin = 1.6.dp.toPx(); val thick = 3.6.dp.toPx(); val dotR = 2.2.dp.toPx()
        when (type) {
            BarIconType.SINGLE -> drawLine(color, Offset(w * 0.5f, top), Offset(w * 0.5f, bot), strokeWidth = thin)
            BarIconType.DOUBLE -> {
                drawLine(color, Offset(w * 0.40f, top), Offset(w * 0.40f, bot), strokeWidth = thin)
                drawLine(color, Offset(w * 0.60f, top), Offset(w * 0.60f, bot), strokeWidth = thin)
            }
            BarIconType.REPEAT_START -> {
                drawRect(color, Offset(w * 0.24f, top), Size(thick, bh))
                drawLine(color, Offset(w * 0.50f, top), Offset(w * 0.50f, bot), strokeWidth = thin)
                drawCircle(color, dotR, Offset(w * 0.72f, top + bh * 0.36f)); drawCircle(color, dotR, Offset(w * 0.72f, top + bh * 0.64f))
            }
            BarIconType.REPEAT_END -> {
                drawCircle(color, dotR, Offset(w * 0.28f, top + bh * 0.36f)); drawCircle(color, dotR, Offset(w * 0.28f, top + bh * 0.64f))
                drawLine(color, Offset(w * 0.50f, top), Offset(w * 0.50f, bot), strokeWidth = thin)
                drawRect(color, Offset(w * 0.76f - thick, top), Size(thick, bh))
            }
            BarIconType.FINAL -> {
                drawLine(color, Offset(w * 0.38f, top), Offset(w * 0.38f, bot), strokeWidth = thin)
                drawRect(color, Offset(w * 0.62f - thick * 0.5f, top), Size(thick, bh))
            }
        }
    }
}

@Composable
private fun BravuraCenteredGlyph(glyph: String, tf: Typeface, color: Color, heightRatio: Float) {
    Canvas(Modifier.fillMaxSize().padding(2.dp)) {
        drawIntoCanvas { canvas ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 64f; this.color = color.toArgb() }
            val b = Rect(); p.getTextBounds(glyph, 0, glyph.length, b)
            p.textSize = 64f * ((size.height * heightRatio) / b.height().toFloat().coerceAtLeast(1f))
            p.getTextBounds(glyph, 0, glyph.length, b)
            if (b.width() > size.width * 0.85f && b.width() > 1) { p.textSize *= ((size.width * 0.85f) / b.width()); p.getTextBounds(glyph, 0, glyph.length, b) }
            canvas.nativeCanvas.drawText(glyph, size.width / 2f - (b.left + b.right) / 2f, size.height / 2f - (b.top + b.bottom) / 2f, p)
        }
    }
}

@Composable
private fun FountainPenIcon(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width; val h = size.height; val sw = 1.4.dp.toPx()
        val nib = Path().apply {
            moveTo(w * 0.86f, h * 0.14f)
            lineTo(w * 0.34f, h * 0.38f)
            lineTo(w * 0.22f, h * 0.64f)
            lineTo(w * 0.36f, h * 0.78f)
            lineTo(w * 0.62f, h * 0.66f)
            close()
        }
        drawPath(nib, color = color, style = Stroke(width = sw))
        drawLine(color, Offset(w * 0.84f, h * 0.16f), Offset(w * 0.48f, h * 0.52f), strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(color, radius = 1.6.dp.toPx(), center = Offset(w * 0.45f, h * 0.55f))
        val collar = Path().apply {
            moveTo(w * 0.16f, h * 0.70f); lineTo(w * 0.30f, h * 0.84f)
            lineTo(w * 0.20f, h * 0.92f); lineTo(w * 0.08f, h * 0.80f); close()
        }
        drawPath(collar, color = color)
    }
}

@Composable
private fun FatArrowIcon(pointRight: Boolean, color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w = size.width; val h = size.height
        val path = Path().apply {
            if (pointRight) {
                moveTo(w * 0.10f, h * 0.34f); lineTo(w * 0.56f, h * 0.34f); lineTo(w * 0.56f, h * 0.14f)
                lineTo(w * 0.92f, h * 0.50f); lineTo(w * 0.56f, h * 0.86f); lineTo(w * 0.56f, h * 0.66f); lineTo(w * 0.10f, h * 0.66f); close()
            } else {
                moveTo(w * 0.90f, h * 0.34f); lineTo(w * 0.44f, h * 0.34f); lineTo(w * 0.44f, h * 0.14f)
                lineTo(w * 0.08f, h * 0.50f); lineTo(w * 0.44f, h * 0.86f); lineTo(w * 0.44f, h * 0.66f); lineTo(w * 0.90f, h * 0.66f); close()
            }
        }
        drawPath(path, color = color)
    }
}

@Composable
private fun RepeatMeasureIcon(doubleBar: Boolean, color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width; val h = size.height; val sw = 2.dp.toPx()
        if (!doubleBar) {
            drawLine(color, Offset(w * 0.25f, h * 0.80f), Offset(w * 0.75f, h * 0.20f), strokeWidth = sw, cap = StrokeCap.Round)
            drawCircle(color, 2.dp.toPx(), Offset(w * 0.26f, h * 0.32f)); drawCircle(color, 2.dp.toPx(), Offset(w * 0.74f, h * 0.68f))
        } else {
            drawLine(color, Offset(w * 0.20f, h * 0.80f), Offset(w * 0.55f, h * 0.20f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(w * 0.45f, h * 0.80f), Offset(w * 0.80f, h * 0.20f), strokeWidth = sw, cap = StrokeCap.Round)
            drawCircle(color, 1.9.dp.toPx(), Offset(w * 0.18f, h * 0.32f)); drawCircle(color, 1.9.dp.toPx(), Offset(w * 0.82f, h * 0.68f))
        }
    }
}

@Composable
private fun FirstEndingIcon(color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val w = size.width; val h = size.height; val sw = 1.6.dp.toPx()
        drawLine(color, Offset(w * 0.16f, h * 0.22f), Offset(w * 0.16f, h * 0.76f), strokeWidth = sw)
        drawLine(color, Offset(w * 0.16f, h * 0.22f), Offset(w * 0.88f, h * 0.22f), strokeWidth = sw)
        drawIntoCanvas { canvas ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb(); textSize = h * 0.54f; isFakeBoldText = true }
            canvas.nativeCanvas.drawText("1.", w * 0.28f, h * 0.78f, p)
        }
    }
}

@Composable
private fun EdKey(text: String, bg: Color, modifier: Modifier = Modifier, fontSize: androidx.compose.ui.unit.TextUnit = 16.sp, onClick: () -> Unit) {
    Box(modifier.height(33.dp).clip(RoundedCornerShape(7.dp)).background(bg).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NavArrowButton(label: String, isLeft: Boolean, bg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(32.dp).clip(RoundedCornerShape(7.dp)).background(bg).clickable { onClick() }, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (isLeft) Icon(Icons.AutoMirrored.Filled.ArrowBack, label, tint = Color.White, modifier = Modifier.size(15.dp))
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (!isLeft) Icon(Icons.AutoMirrored.Filled.ArrowForward, label, tint = Color.White, modifier = Modifier.size(15.dp))
        }
    }
}
