package com.tuapp.chords.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import com.tuapp.chords.parser.ChordSymbol
import com.tuapp.chords.parser.ChordTransposer
import kotlinx.coroutines.delay

private data class TimedPoint(val offset: Offset, val timeMs: Long)
private typealias TimedStroke = List<TimedPoint>

private sealed interface PadCandidate {
    data object NoChord : PadCandidate
    data class Chord(val symbol: ChordSymbol) : PadCandidate
    fun label(): String = when (this) {
        NoChord -> "N.C."
        is Chord -> ChordTransposer.formatChordText(symbol, true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandwritingChordPad(
    cursor: EditorCursor, canUndo: Boolean, onExitHandwriting: () -> Unit, onUndo: () -> Unit,
    onMoveCursor: (Int) -> Unit, onCommitChord: (ChordSymbol?) -> Unit,
    onSetTensionDirectly: (String) -> Unit, modifier: Modifier = Modifier
) {
    val orange = Color(0xFFE66000); val panelBg = Color(0xFF16161D)
    val zoneBg = Color(0xFF22222D); val btnBg = Color(0xFF2D2D3A)

    val model = remember {
        runCatching {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US")
                ?.let { DigitalInkRecognitionModel.builder(it).build() }
        }.getOrNull()
    }
    val recognizer = remember(model) {
        model?.let {
            runCatching {
                DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(it).build())
            }.getOrNull()
        }
    }
    var isDisposed by remember { mutableStateOf(false) }
    DisposableEffect(recognizer) {
        isDisposed = false
        onDispose {
            isDisposed = true
            runCatching { recognizer?.close() }
        }
    }

    var modelReady by remember { mutableStateOf(false) }
    var modelStatus by remember { mutableStateOf("Comprobando modelo...") }
    var downloadRetry by remember { mutableIntStateOf(0) }

    LaunchedEffect(model, downloadRetry) {
        val m = model
        if (m == null) {
            modelStatus = "Modelo de escritura no disponible"
            return@LaunchedEffect
        }
        runCatching {
            val mgr = RemoteModelManager.getInstance()
            mgr.isModelDownloaded(m)
                .addOnSuccessListener { downloaded ->
                    if (isDisposed) return@addOnSuccessListener
                    if (downloaded) {
                        modelReady = true; modelStatus = ""
                    } else {
                        modelStatus = "Descargando modelo escritura (solo 1ª vez)..."
                        mgr.download(m, DownloadConditions.Builder().build())
                            .addOnSuccessListener {
                                if (!isDisposed) { modelReady = true; modelStatus = "" }
                            }
                            .addOnFailureListener {
                                if (!isDisposed) modelStatus = "Sin conexión para descargar modelo"
                            }
                    }
                }
                .addOnFailureListener {
                    if (!isDisposed) modelStatus = "Error al comprobar modelo"
                }
        }.onFailure {
            if (!isDisposed) modelStatus = "Error al iniciar ML Kit"
        }
    }

    val strokes = remember { mutableStateListOf<TimedStroke>() }
    val activePoints = remember { mutableStateListOf<TimedPoint>() }
    var strokeRev by remember { mutableIntStateOf(0) }
    var candidates by remember { mutableStateOf<List<PadCandidate>>(emptyList()) }
    var selectedCandidate by remember { mutableStateOf<PadCandidate?>(null) }
    var rawHint by remember { mutableStateOf("") }
    var showTensionSheet by remember { mutableStateOf(false) }
    var canvasW by remember { mutableIntStateOf(0) }
    var canvasH by remember { mutableIntStateOf(0) }

    fun clearInk() {
        strokes.clear()
        activePoints.clear()
        candidates = emptyList()
        selectedCandidate = null
        rawHint = ""
        strokeRev++
    }

    LaunchedEffect(cursor) { clearInk() }

    LaunchedEffect(strokeRev, modelReady, canvasW, canvasH) {
        val rec = recognizer ?: return@LaunchedEffect
        if (!modelReady || isDisposed) return@LaunchedEffect
        val snap = strokes.toList().filter { it.isNotEmpty() }
        if (snap.isEmpty()) {
            candidates = emptyList(); selectedCandidate = null; rawHint = ""
            return@LaunchedEffect
        }
        delay(260L)
        if (isDisposed) return@LaunchedEffect

        runCatching {
            val inkBuilder = Ink.builder()
            var lastTime = 0L
            snap.forEach { s ->
                val sb = Ink.Stroke.builder()
                s.forEach { pt ->
                    if (pt.offset.x.isFinite() && pt.offset.y.isFinite()) {
                        val safeT = if (pt.timeMs >= lastTime) pt.timeMs else lastTime + 1L
                        lastTime = safeT
                        sb.addPoint(Ink.Point.create(pt.offset.x, pt.offset.y, safeT))
                    }
                }
                inkBuilder.addStroke(sb.build())
            }
            val ink = inkBuilder.build()
            val task = if (canvasW > 10 && canvasH > 10) {
                val ctx = RecognitionContext.builder()
                    .setPreContext("")
                    .setWritingArea(WritingArea(canvasW.toFloat(), canvasH.toFloat()))
                    .build()
                rec.recognize(ink, ctx)
            } else {
                rec.recognize(ink)
            }
            task.addOnSuccessListener { res ->
                if (isDisposed) return@addOnSuccessListener
                val rawTexts = res.candidates.map { it.text.trim() }.filter { it.isNotEmpty() }
                rawHint = rawTexts.firstOrNull().orEmpty()
                val parsed = mutableListOf<PadCandidate>()
                val seen = mutableSetOf<String>()
                for (txt in rawTexts) {
                    val c = ChordGrammarFilter.parse(txt) ?: continue
                    if (seen.add(c.label())) parsed.add(c)
                    if (parsed.size >= 5) break
                }
                candidates = parsed
                selectedCandidate = parsed.firstOrNull()
            }.addOnFailureListener {
                if (!isDisposed) rawHint = "Error reconocimiento"
            }
        }.onFailure {
            if (!isDisposed) rawHint = "No se pudo leer el trazo"
        }
    }

    fun modifyCurrentChord(transform: (ChordSymbol) -> ChordSymbol) {
        val base = (selectedCandidate as? PadCandidate.Chord)?.symbol ?: return
        selectedCandidate = PadCandidate.Chord(transform(base))
    }

    fun toggleSevenInQuality(q: String): String = when {
        q == "7" -> ""
        q == "" -> "7"
        q == "-" -> "-7"
        q == "-7" -> "-"
        q == "+" -> "+7"
        q == "+7" -> "+"
        q == "o" -> "o7"
        q == "o7" -> "o"
        q == "ø" -> "ø7"
        q == "ø7" -> "ø"
        q == "sus4" -> "7sus4"
        q == "7sus4" -> "sus4"
        q == "sus2" -> "7sus2"
        q == "7sus2" -> "sus2"
        q.endsWith("7") -> q.removeSuffix("7")
        else -> "${q}7"
    }

    Surface(color = panelBg, contentColor = Color.White, shadowElevation = 14.dp, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxSize().navigationBarsPadding().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.width(72.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                PadSideButton("Salir", Icons.Default.Close, Color(0xFF4A2525), Modifier.weight(1f)) { onExitHandwriting() }
                PadSideButton("Desh.", Icons.AutoMirrored.Filled.Undo, if (canUndo) btnBg else btnBg.copy(alpha = 0.4f), Modifier.weight(1f), canUndo) { onUndo() }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearInk(); onMoveCursor(-1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Anterior", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearInk(); onMoveCursor(1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Siguiente", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { showTensionSheet = true }, contentAlignment = Alignment.Center) {
                    C7b9ChordLabel(Color.White)
                }
                PadSideButton("Borrar", Icons.Default.Delete, btnBg, Modifier.weight(1f)) { clearInk() }
                PadSideButton("Poner", Icons.Default.Check, orange, Modifier.weight(1.1f), enabled = selectedCandidate != null) {
                    when (val c = selectedCandidate) {
                        PadCandidate.NoChord -> { onCommitChord(null); clearInk(); onMoveCursor(1) }
                        is PadCandidate.Chord -> { onCommitChord(c.symbol); clearInk(); onMoveCursor(1) }
                        null -> {}
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(color = zoneBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val preview = selectedCandidate?.label() ?: if (rawHint.isNotBlank()) "? ($rawHint)" else "Escribe el acorde (ej: G, C#m7, C/D, x)"
                        Text("C.${cursor.measureIndex + 1}·P.${cursor.beatSlot + 1} → $preview", fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                            color = if (selectedCandidate != null) Color(0xFFFFD54F) else Color(0xFFA8A8B2),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (strokes.isNotEmpty()) {
                            Text("↩", fontSize = 13.sp, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(btnBg)
                                .clickable { strokes.removeAt(strokes.lastIndex); strokeRev++ }.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                }

                if (candidates.size > 1) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        candidates.forEach { cand ->
                            val sel = cand == selectedCandidate
                            Box(Modifier.clip(RoundedCornerShape(7.dp)).background(if (sel) orange else btnBg)
                                .clickable { selectedCandidate = cand }.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Text(cand.label(), fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }

                Box(
                    Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(zoneBg)
                        .border(1.5.dp, orange.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .onSizeChanged { canvasW = it.width; canvasH = it.height }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activePoints.clear()
                                    activePoints.add(TimedPoint(offset, System.currentTimeMillis()))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activePoints.add(TimedPoint(change.position, System.currentTimeMillis()))
                                },
                                onDragEnd = {
                                    if (activePoints.isNotEmpty()) {
                                        strokes.add(activePoints.toList()); activePoints.clear(); strokeRev++
                                    }
                                },
                                onDragCancel = { activePoints.clear() }
                            )
                        }
                ) {
                    if (strokes.isEmpty() && activePoints.isEmpty()) {
                        Column(Modifier.align(Alignment.Center).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (modelStatus.isNotBlank()) {
                                Text(modelStatus, fontSize = 12.5.sp, color = Color(0xFFFFD54F), fontWeight = FontWeight.Medium)
                                if (modelStatus.startsWith("Sin conexión") || modelStatus.startsWith("Error")) {
                                    TextButton({ downloadRetry++ }) { Text("Reintentar", color = orange) }
                                }
                            } else {
                                Text("Escribe aquí el acorde completo", fontSize = 14.sp, color = Color(0xFF707082), fontWeight = FontWeight.Medium)
                                Text("A–G · x = N.C. · # b ♯ ♭ · + - o ø Δ · sus2 sus4 · /D", fontSize = 10.5.sp, color = Color(0xFF5A5A6A))
                            }
                        }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val inkStyle = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        fun drawStroke(pts: List<TimedPoint>) {
                            if (pts.size < 2) { pts.firstOrNull()?.let { drawCircle(Color.White, 2.5.dp.toPx(), it.offset) }; return }
                            val path = Path().apply { moveTo(pts.first().offset.x, pts.first().offset.y); for (i in 1 until pts.size) lineTo(pts[i].offset.x, pts[i].offset.y) }
                            drawPath(path, Color.White, style = inkStyle)
                        }
                        strokes.forEach { drawStroke(it) }
                        if (activePoints.isNotEmpty()) drawStroke(activePoints)
                    }
                }

                // Dos filas compactas para que el 7 y TODOS los símbolos estén siempre visibles sin scroll
                Row(Modifier.height(27.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf("♯" to 1, "♭" to -1, "♮" to 0, "𝄪" to 2, "𝄫" to -2).forEach { (sym, alt) ->
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(btnBg)
                            .clickable { modifyCurrentChord { it.copy(rootAlter = if (it.rootAlter == alt) 0 else alt) } }, contentAlignment = Alignment.Center) {
                            Text(sym, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                    Box(Modifier.weight(1.25f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(Color(0xFF4A2525))
                        .clickable { selectedCandidate = PadCandidate.NoChord }, contentAlignment = Alignment.Center) {
                        Text("N.C.", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
                Row(Modifier.height(28.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.weight(0.95f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(orange.copy(alpha = 0.85f))
                        .clickable { modifyCurrentChord { it.copy(qualityText = toggleSevenInQuality(it.qualityText)) } }, contentAlignment = Alignment.Center) {
                        Text("7", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    listOf("-", "+", "o", "ø", "Δ").forEach { q ->
                        Box(Modifier.weight(0.9f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(btnBg)
                            .clickable { modifyCurrentChord { it.copy(qualityText = if (it.qualityText == q) "" else q) } }, contentAlignment = Alignment.Center) {
                            Text(q, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                    listOf("sus2", "sus4").forEach { q ->
                        Box(Modifier.weight(1.2f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(btnBg)
                            .clickable { modifyCurrentChord { it.copy(qualityText = if (it.qualityText == q) "" else q) } }, contentAlignment = Alignment.Center) {
                            Text(q, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showTensionSheet) {
        ModalBottomSheet({ showTensionSheet = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Elegir tensión / calidad", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ChordTensionOptions.chunked(5).forEach { rowT ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowT.forEach { q ->
                            OutlinedButton({
                                val base = (selectedCandidate as? PadCandidate.Chord)?.symbol
                                if (base != null) { onCommitChord(base.copy(qualityText = q)); clearInk() }
                                else { onSetTensionDirectly(q) }
                                showTensionSheet = false
                            }, Modifier.weight(1f).height(40.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                                Text(q, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        repeat(5 - rowT.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PadSideButton(
    label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, bg: Color,
    modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit
) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg).clickable(enabled = enabled) { onClick() }, contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

private object ChordGrammarFilter {
    private val bareSus = Regex("sus(?![24])")
    private val chordRegex = Regex("^([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭♮]?)(.*?)(?:/([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭♮]?))?$")

    fun parse(raw: String): PadCandidate? {
        val t = raw.replace(" ", "").replace("−", "-").replace("–", "-").replace("°", "o").replace("º", "o").trim()
        if (t.isEmpty()) return null
        if (t.equals("x", true) || t.equals("nc", true) || t.equals("n.c.", true)) return PadCandidate.NoChord
        val norm = t.replace("Ø", "ø").replace("^", "Δ")
        val m = chordRegex.find(norm) ?: return null
        val rootStep = m.groupValues[1].uppercase()
        if (rootStep !in "ABCDEFG") return null
        val rootAlter = parseAlter(m.groupValues[2])
        val qRaw = m.groupValues[3]
            .replace("O", "o")
            .replace("l", "1")
            .replace("I", "1")
        if (!isValidQualityTail(qRaw)) return null
        val qual = normalizeQuality(qRaw)
        val bassStep = m.groupValues[4].takeIf { it.isNotEmpty() }?.uppercase()
        val bassAlter = if (bassStep != null) parseAlter(m.groupValues[5]) else 0
        return PadCandidate.Chord(ChordSymbol(rootStep, rootAlter, qual, bassStep, bassAlter))
    }

    private fun parseAlter(s: String): Int = when (s) {
        "##", "𝄪" -> 2; "bb", "𝄫" -> -2; "#", "♯" -> 1; "b", "♭" -> -1; "♮" -> 0; else -> 0
    }

    private fun isValidQualityTail(q: String): Boolean {
        if (q.isEmpty()) return true
        return Regex("^(?:[-+oøΔmM]|sus[24]?|add[24]|maj|dim|aug|alt|[#b♯♭]|\\d|/|h)+$").matches(q)
    }

    private fun normalizeQuality(raw: String): String {
        if (raw.isEmpty()) return ""
        var q = raw.replace("♯", "#").replace("♭", "b")
        q = when {
            q == "maj7" || q == "Maj7" || q == "M7" || q == "Δ7" -> "Δ"
            q.startsWith("maj", true) -> "Δ" + q.substring(3)
            q == "M" -> "Δ"
            q.equals("m7b5", true) || q.equals("m7-5", true) -> "ø7"
            q.equals("dim7", true) -> "o7"
            q.equals("dim", true) -> "o"
            q.equals("aug", true) -> "+"
            q.equals("mmaj7", true) || q == "mM7" || q == "-Δ7" -> "-Δ"
            q.startsWith("m") -> "-" + q.substring(1)
            else -> q
        }
        return q.replace("h", "ø").replace(bareSus, "sus4")
    }
}
