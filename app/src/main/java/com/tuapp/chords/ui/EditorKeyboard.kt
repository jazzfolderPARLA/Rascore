package com.tuapp.chords.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.MeasureRepeatMode
import com.tuapp.chords.parser.ParsedSong

private enum class EditorPopup { NONE, TENSIONS, REPEATS, MEASURE_TS, SIGNS, ENDINGS, BARLINES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorKeyboard(
    song: ParsedSong,
    cursor: EditorCursor,
    tabMode: EditorTabMode,
    awaitingBass: Boolean,
    canUndo: Boolean,
    rhythmSlotCount: Int,
    rhythmSelectedSlot: Int,
    rhythmAnnotations: List<MeasureAnnotationEntity>,
    onChangeTabMode: (EditorTabMode) -> Unit,
    onSelectNote: (String) -> Unit,
    onToggleAccidental: (Int) -> Unit,
    onToggleSimpleQuality: (String) -> Unit,
    onSetQuality: (String) -> Unit,
    onSlash: () -> Unit,
    onClearChord: () -> Unit,
    onUndo: () -> Unit,
    onInsertSpace: () -> Unit,
    onMoveCursor: (Int) -> Unit,
    onSetRepeatMode: (MeasureRepeatMode) -> Unit,
    onAddMeasure: () -> Unit,
    onRemoveMeasure: () -> Unit,
    onSetTimeSignature: (Int, Int) -> Unit,
    onToggleSegno: () -> Unit,
    onToggleCoda: () -> Unit,
    onToggleFermata: () -> Unit,
    onToggleFine: () -> Unit,
    onSetRehearsal: (String?) -> Unit,
    onSetEnding: (String?) -> Unit,
    onSetLeftBar: (repeatStart: Boolean, doubleBarStart: Boolean) -> Unit,
    onSetRightBar: (repeatEnd: Boolean, doubleBarEnd: Boolean, finalBarEnd: Boolean) -> Unit,
    onSetMeasureText: (isBottom: Boolean, text: String?) -> Unit,
    onSelectRhythmSlot: (Int) -> Unit,
    onChangeRhythmSubdivision: (Int) -> Unit,
    onSetRhythmSymbol: (slotIndex: Int, symbol: MusicSymbolType, hasDot: Boolean, hasTie: Boolean) -> Unit,
    onDeleteRhythmSlot: (Int) -> Unit,
    onDone: () -> Unit
) {
    val orange = Color(0xFFE66000)
    val panelBg = Color(0xFF1A1A22)
    val keyBg = Color(0xFF2B2B36)
    val keyAltBg = Color(0xFF363644)
    var activePopup by remember { mutableStateOf(EditorPopup.NONE) }

    val measure = song.measures.getOrNull(cursor.measureIndex)
    val curChord = measure?.let { ChartEditorOps.chordAt(it, cursor.beatSlot)?.chord }
    val chordPreview = curChord?.let {
        val txt = ChordTransposer.formatChordText(it, unicodeAccidentals = true)
        if (awaitingBass && it.bassStep == null) "$txt/" else txt
    } ?: "—"

    Surface(
        color = panelBg,
        contentColor = Color.White,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Barra superior: posición + conmutador Acordes / Rítmica / Texto + Listo
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = keyBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "C.${cursor.measureIndex + 1} • P.${cursor.beatSlot + 1}  $chordPreview",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (awaitingBass) Color(0xFFFFD54F) else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                listOf(
                    EditorTabMode.CHORDS to "Acordes",
                    EditorTabMode.RHYTHM to "Rítmica",
                    EditorTabMode.TEXT to "Texto"
                ).forEach { (mode, label) ->
                    val sel = tabMode == mode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) orange else keyBg)
                            .clickable { onChangeTabMode(mode) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                IconButton(onClick = onDone, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Check, contentDescription = "Listo", tint = Color(0xFFFFD54F))
                }
            }

            when (tabMode) {
                EditorTabMode.CHORDS -> {
                    // Bloque principal: 3 filas ABCDEFG a la izda + alteraciones/tensiones/acciones a la dcha
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Column(modifier = Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("A", "B", "C").forEach { n ->
                                    EdKey(n, keyBg, Modifier.weight(1f)) { onSelectNote(n) }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("D", "E", "F").forEach { n ->
                                    EdKey(n, keyBg, Modifier.weight(1f)) { onSelectNote(n) }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                EdKey("G", keyBg, Modifier.weight(1f)) { onSelectNote("G") }
                                EdKey("/", if (awaitingBass) orange else keyAltBg, Modifier.weight(1f)) { onSlash() }
                                Box(
                                    modifier = Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(8.dp)).background(keyAltBg).clickable { onClearChord() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Backspace, "Borrar", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                EdKey("♯", keyAltBg, Modifier.weight(0.8f)) { onToggleAccidental(1) }
                                EdKey("♭", keyAltBg, Modifier.weight(0.8f)) { onToggleAccidental(-1) }
                                EdKey("Tensiones ▾", orange.copy(alpha = 0.9f), Modifier.weight(1.6f), fontSize = 12.sp) {
                                    activePopup = EditorPopup.TENSIONS
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                EdKey("-", keyAltBg, Modifier.weight(1f)) { onToggleSimpleQuality("-") }
                                EdKey("+", keyAltBg, Modifier.weight(1f)) { onToggleSimpleQuality("+") }
                                EdKey("o", keyAltBg, Modifier.weight(1f)) { onToggleSimpleQuality("o") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(8.dp))
                                        .background(if (canUndo) keyAltBg else keyBg.copy(alpha = 0.45f))
                                        .clickable(enabled = canUndo) { onUndo() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer", tint = if (canUndo) Color.White else Color.Gray, modifier = Modifier.size(16.dp))
                                        Text("Desh.", fontSize = 11.sp, color = if (canUndo) Color.White else Color.Gray, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Box(
                                    modifier = Modifier.weight(1.3f).height(38.dp).clip(RoundedCornerShape(8.dp))
                                        .background(keyAltBg).clickable { onInsertSpace() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Icon(Icons.Default.SpaceBar, "Espacio", tint = Color.White, modifier = Modifier.size(16.dp))
                                        Text("+ Espacio", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // Fila estructural: Repetición %, Compás/Métrica, Signos, Casillas, Barras
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        EdKey("% / //%", keyAltBg, Modifier.weight(1f), fontSize = 11.sp) { activePopup = EditorPopup.REPEATS }
                        EdKey("+ Compás", keyAltBg, Modifier.weight(1.1f), fontSize = 11.sp) { activePopup = EditorPopup.MEASURE_TS }
                        EdKey("S  ⊕  𝄐", keyAltBg, Modifier.weight(1.05f), fontSize = 11.sp) { activePopup = EditorPopup.SIGNS }
                        EdKey("1. Casilla", keyAltBg, Modifier.weight(1f), fontSize = 11.sp) { activePopup = EditorPopup.ENDINGS }
                        EdKey("|  ||  {:", keyAltBg, Modifier.weight(1f), fontSize = 11.sp) { activePopup = EditorPopup.BARLINES }
                    }

                    // Flechas izda/dcha abajo
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NavArrowButton("Anterior", isLeft = true, bg = keyBg, modifier = Modifier.weight(1f)) { onMoveCursor(-1) }
                        NavArrowButton("Siguiente", isLeft = false, bg = orange, modifier = Modifier.weight(1f)) { onMoveCursor(1) }
                    }
                }

                EditorTabMode.TEXT -> {
                    var isBottom by remember(cursor.measureIndex) { mutableStateOf(true) }
                    val existingTxt = if (isBottom) measure?.bottomText.orEmpty() else measure?.staffText.orEmpty()
                    var txtInput by remember(cursor.measureIndex, isBottom) { mutableStateOf(existingTxt) }
                    val presets = listOf("to coda", "D.S. al Coda", "D.C. al Fine", "Fine", "7x", "2x", "3x", "Solo")

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = isBottom, onClick = { isBottom = true }, label = { Text("Debajo del sistema") })
                        FilterChip(selected = !isBottom, onClick = { isBottom = false }, label = { Text("Encima del compás") })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        presets.take(4).forEach { p ->
                            EdKey(p, keyAltBg, Modifier.weight(1f), fontSize = 10.5.sp) { txtInput = p; onSetMeasureText(isBottom, p) }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        presets.drop(4).forEach { p ->
                            EdKey(p, keyAltBg, Modifier.weight(1f), fontSize = 10.5.sp) { txtInput = p; onSetMeasureText(isBottom, p) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = txtInput, onValueChange = { txtInput = it },
                            placeholder = { Text("Texto libre...") }, singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                        )
                        Button(onClick = { onSetMeasureText(isBottom, txtInput.trim().ifBlank { null }) }, colors = ButtonDefaults.buttonColors(containerColor = orange)) {
                            Text("Poner")
                        }
                        IconButton(onClick = { txtInput = ""; onSetMeasureText(isBottom, null) }) {
                            Icon(Icons.Default.Delete, "Borrar texto", tint = Color(0xFFFF8A80))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NavArrowButton("Compás ant.", isLeft = true, bg = keyBg, modifier = Modifier.weight(1f)) { onMoveCursor(-ChartEditorOps.slotsForMeasure(song, cursor.measureIndex)) }
                        NavArrowButton("Compás sig.", isLeft = false, bg = orange, modifier = Modifier.weight(1f)) { onMoveCursor(ChartEditorOps.slotsForMeasure(song, cursor.measureIndex)) }
                    }
                }

                EditorTabMode.RHYTHM -> {
                    val curAnn = rhythmAnnotations.find { it.slotIndex == rhythmSelectedSlot }
                    val curDot = curAnn?.hasDot ?: false
                    val curTie = curAnn?.hasTieToNext ?: false
                    val subs = listOf(3, 4, 6, 8, 9, 12)

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Compás ${cursor.measureIndex + 1} • Casilla ${rhythmSelectedSlot + 1}/$rhythmSlotCount", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            subs.forEach { c ->
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (rhythmSlotCount == c) orange else keyBg)
                                        .clickable { onChangeRhythmSubdivision(c) }.padding(horizontal = 6.dp, vertical = 3.dp)
                                ) { Text("$c", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                            }
                            IconButton(onClick = { onDeleteRhythmSlot(rhythmSelectedSlot) }, enabled = curAnn != null, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, "Borrar", tint = if (curAnn != null) Color(0xFFFF8A80) else Color.Gray, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (s in 0 until rhythmSlotCount) {
                            val ann = rhythmAnnotations.find { it.slotIndex == s }
                            val sel = s == rhythmSelectedSlot
                            Box(
                                modifier = Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(6.dp))
                                    .background(when { sel -> orange; ann != null -> keyAltBg; else -> keyBg })
                                    .clickable { onSelectRhythmSlot(s) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (ann != null) RhythmGlyph(ann.symbolType, Color.White, 14.sp, ann.hasDot, Modifier.size(20.dp))
                                else Text("${s + 1}", fontSize = 10.sp, color = Color.White)
                            }
                        }
                    }

                    MusicSymbolType.entries.chunked(5).forEach { rowSyms ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowSyms.forEach { sym ->
                                val sel = curAnn?.symbolType == sym
                                Box(
                                    modifier = Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(7.dp))
                                        .background(if (sel) orange else keyBg)
                                        .clickable { onSetRhythmSymbol(rhythmSelectedSlot, sym, curDot, curTie) },
                                    contentAlignment = Alignment.Center
                                ) { RhythmGlyph(sym, Color.White, 16.sp, false, Modifier.size(24.dp)) }
                            }
                            repeat(5 - rowSyms.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = curDot,
                            onClick = { onSetRhythmSymbol(rhythmSelectedSlot, curAnn?.symbolType ?: MusicSymbolType.QUARTER_NOTE, !curDot, curTie) },
                            label = { Text("Puntillo") }, modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = curTie,
                            onClick = { onSetRhythmSymbol(rhythmSelectedSlot, curAnn?.symbolType ?: MusicSymbolType.QUARTER_NOTE, curDot, !curTie) },
                            label = { Text("Ligadura") }, modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (activePopup == EditorPopup.TENSIONS) {
        ModalBottomSheet(onDismissRequest = { activePopup = EditorPopup.NONE }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Tensiones y calidades", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { onSetQuality(""); activePopup = EditorPopup.NONE }) { Text("Mayor (limpio)") }
                }
                IRealTensionOptions.chunked(5).forEach { rowT ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowT.forEach { q ->
                            OutlinedButton(
                                onClick = { onSetQuality(q); activePopup = EditorPopup.NONE },
                                modifier = Modifier.weight(1f).height(40.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp)
                            ) { Text(q, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        repeat(5 - rowT.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    if (activePopup == EditorPopup.REPEATS) {
        ModalBottomSheet(onDismissRequest = { activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Repetición de compás", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(onClick = { onSetRepeatMode(MeasureRepeatMode.ONE_BAR); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text("%  (Repetir 1 compás)") }
                Button(onClick = { onSetRepeatMode(MeasureRepeatMode.TWO_BAR_FIRST); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text("//%  (Repetir 2 compases)") }
                OutlinedButton(onClick = { onSetRepeatMode(MeasureRepeatMode.NONE); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text("Quitar repetición") }
            }
        }
    }

    if (activePopup == EditorPopup.MEASURE_TS) {
        val curTs = ChartEditorOps.timeSigAt(song, cursor.measureIndex)
        var num by remember { mutableIntStateOf(curTs.first) }
        var den by remember { mutableIntStateOf(curTs.second) }
        ModalBottomSheet(onDismissRequest = { activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Compases y Métrica", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onAddMeasure(); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("+ Añadir compás") }
                    OutlinedButton(onClick = { onRemoveMeasure(); activePopup = EditorPopup.NONE }, Modifier.weight(1f), enabled = song.measures.size > 1) { Text("Borrar compás") }
                }
                HorizontalDivider()
                Text("Numerador (2..12):", style = MaterialTheme.typography.labelLarge)
                (2..12).toList().chunked(6).forEach { rowN ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowN.forEach { n ->
                            FilledTonalButton(
                                onClick = { num = n },
                                modifier = Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(0.dp),
                                colors = if (num == n) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                            ) { Text("$n", fontWeight = FontWeight.Bold) }
                        }
                        repeat(6 - rowN.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Text("Denominador (1..5 y 8):", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(1, 2, 3, 4, 5, 8).forEach { d ->
                        FilledTonalButton(
                            onClick = { den = d },
                            modifier = Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(0.dp),
                            colors = if (den == d) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
                        ) { Text("$d", fontWeight = FontWeight.Bold) }
                    }
                }
                Button(onClick = { onSetTimeSignature(num, den); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) {
                    Text("Aplicar métrica $num/$den en compás ${cursor.measureIndex + 1}")
                }
            }
        }
    }

    if (activePopup == EditorPopup.SIGNS) {
        ModalBottomSheet(onDismissRequest = { activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Signos de repetición y Secciones", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onToggleSegno(); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("𝄋 Segno", maxLines = 1) }
                    OutlinedButton(onClick = { onToggleCoda(); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("⊕ Coda", maxLines = 1) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onToggleFermata(); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("𝄐 Calderón", maxLines = 1) }
                    OutlinedButton(onClick = { onToggleFine(); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("FINE", maxLines = 1) }
                }
                Text("Marca de sección:", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("IN", "A", "B", "C", "D", "V").forEach { sec ->
                        FilledTonalButton(onClick = { onSetRehearsal(sec); activePopup = EditorPopup.NONE }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                            Text(sec, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(onClick = { onSetRehearsal(null); activePopup = EditorPopup.NONE }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text("—") }
                }
            }
        }
    }

    if (activePopup == EditorPopup.ENDINGS) {
        ModalBottomSheet(onDismissRequest = { activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Casillas de repetición", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onSetEnding("1"); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("1.") }
                    Button(onClick = { onSetEnding("2"); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("2.") }
                    Button(onClick = { onSetEnding("3"); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("3.") }
                    Button(onClick = { onSetEnding(""); activePopup = EditorPopup.NONE }, Modifier.weight(1.2f)) { Text("Sin nº") }
                }
                OutlinedButton(onClick = { onSetEnding(null); activePopup = EditorPopup.NONE }, Modifier.fillMaxWidth()) { Text("Quitar casilla") }
            }
        }
    }

    if (activePopup == EditorPopup.BARLINES) {
        ModalBottomSheet(onDismissRequest = { activePopup = EditorPopup.NONE }) {
            Column(Modifier.fillMaxWidth().padding(20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Barra izquierda del compás", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onSetLeftBar(false, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("Simple |") }
                    OutlinedButton(onClick = { onSetLeftBar(false, true); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("Doble ||") }
                    Button(onClick = { onSetLeftBar(true, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f)) { Text("Rep. {:") }
                }
                Text("Barra derecha del compás", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onSetRightBar(false, false, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("Simple |") }
                    OutlinedButton(onClick = { onSetRightBar(false, true, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("Doble ||") }
                    Button(onClick = { onSetRightBar(true, false, false); activePopup = EditorPopup.NONE }, Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("Rep. :}") }
                    Button(onClick = { onSetRightBar(false, false, true); activePopup = EditorPopup.NONE }, Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("Final ||") }
                }
            }
        }
    }
}

@Composable
private fun EdKey(text: String, bg: Color, modifier: Modifier = Modifier, fontSize: androidx.compose.ui.unit.TextUnit = 15.sp, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(38.dp).clip(RoundedCornerShape(8.dp)).background(bg).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NavArrowButton(label: String, isLeft: Boolean, bg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(38.dp).clip(RoundedCornerShape(8.dp)).background(bg).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (isLeft) Icon(Icons.AutoMirrored.Filled.ArrowBack, label, tint = Color.White, modifier = Modifier.size(16.dp))
            Text(label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            if (!isLeft) Icon(Icons.AutoMirrored.Filled.ArrowForward, label, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}
