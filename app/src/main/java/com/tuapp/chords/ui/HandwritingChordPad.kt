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
import androidx.compose.ui.graphics.PathEffect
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
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import com.tuapp.chords.parser.ChordSymbol
import com.tuapp.chords.parser.ChordTransposer
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private data class TimedPoint(val offset: Offset, val timeMs: Long)
private typealias TimedStroke = List<TimedPoint>

private data class ParsedLeftPart(
    val isNoChord: Boolean = false,
    val rootStep: String = "",
    val rootAlter: Int = 0,
    val bassStep: String? = null,
    val bassAlter: Int = 0
)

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
        val m = model ?: run { modelStatus = "Modelo de escritura no disponible"; return@LaunchedEffect }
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
                            .addOnSuccessListener { if (!isDisposed) { modelReady = true; modelStatus = "" } }
                            .addOnFailureListener { if (!isDisposed) modelStatus = "Sin conexión para descargar modelo" }
                    }
                }
                .addOnFailureListener { if (!isDisposed) modelStatus = "Error al comprobar modelo" }
        }.onFailure { if (!isDisposed) modelStatus = "Error al iniciar ML Kit" }
    }

    val strokes = remember { mutableStateListOf<TimedStroke>() }
    val activePoints = remember { mutableStateListOf<TimedPoint>() }
    var strokeRev by remember { mutableIntStateOf(0) }
    var candidates by remember { mutableStateOf<List<PadCandidate>>(emptyList()) }
    var selectedCandidate by remember { mutableStateOf<PadCandidate?>(null) }
    var zoneHint by remember { mutableStateOf("") }
    var showTensionSheet by remember { mutableStateOf(false) }
    var canvasW by remember { mutableIntStateOf(0) }
    var canvasH by remember { mutableIntStateOf(0) }

    fun clearInk() {
        strokes.clear(); activePoints.clear(); candidates = emptyList(); selectedCandidate = null; zoneHint = ""; strokeRev++
    }

    LaunchedEffect(cursor) { clearInk() }

    LaunchedEffect(strokeRev, modelReady, canvasW, canvasH) {
        val rec = recognizer ?: return@LaunchedEffect
        if (!modelReady || isDisposed || canvasW < 20 || canvasH < 20) return@LaunchedEffect
        val snap = strokes.toList().filter { it.isNotEmpty() }
        if (snap.isEmpty()) { candidates = emptyList(); selectedCandidate = null; zoneHint = ""; return@LaunchedEffect }
        delay(260L)
        if (isDisposed) return@LaunchedEffect

        val midX = canvasW * 0.50f
        val midY = canvasH * 0.50f

        val leftStrokes = mutableListOf<TimedStroke>()
        val tensionStrokes = mutableListOf<TimedStroke>()
        val qualityStrokes = mutableListOf<TimedStroke>()

        snap.forEach { s ->
            val cx = s.map { it.offset.x }.average().toFloat()
            val cy = s.map { it.offset.y }.average().toFloat()
            when {
                cx < midX -> leftStrokes.add(s)
                cy < midY -> tensionStrokes.add(s)
                else -> qualityStrokes.add(s)
            }
        }

        val leftRaw = if (leftStrokes.isNotEmpty()) recognizeZone(rec, leftStrokes, midX, canvasH.toFloat()) else emptyList()
        val tensRaw = if (tensionStrokes.isNotEmpty()) recognizeZone(rec, tensionStrokes, canvasW - midX, midY) else emptyList()
        val qualRaw = if (qualityStrokes.isNotEmpty()) recognizeZone(rec, qualityStrokes, canvasW - midX, canvasH - midY) else emptyList()
        if (isDisposed) return@LaunchedEffect

        val leftMatches = ZoneWhitelist.parseLeftCandidates(leftRaw)
        val qualMatch = ZoneWhitelist.parseQuality(qualRaw, qualityStrokes)
        val tensMatches = ZoneWhitelist.parseTensionCandidates(tensRaw, tensionStrokes)

        zoneHint = buildString {
            if (leftRaw.isNotEmpty() && leftMatches.isEmpty()) append("Izq:${leftRaw.first()} ")
            if (qualRaw.isNotEmpty() && qualMatch.isEmpty()) append("Tipo:${qualRaw.first()} ")
            if (tensRaw.isNotEmpty() && tensMatches.isEmpty()) append("Tens:${tensRaw.first()}")
        }.trim()

        val combined = mutableListOf<PadCandidate>()
        val seen = mutableSetOf<String>()

        if (leftMatches.any { it.isNoChord }) {
            combined.add(PadCandidate.NoChord); seen.add("N.C.")
        }

        val roots = leftMatches.filterNot { it.isNoChord }
        val tensList = if (tensMatches.isEmpty()) listOf("") else tensMatches.take(3)
        for (l in roots.take(3)) {
            for (t in tensList) {
                val mergedQ = ZoneWhitelist.mergeQualityAndTension(qualMatch, t)
                val cand = PadCandidate.Chord(ChordSymbol(l.rootStep, l.rootAlter, mergedQ, l.bassStep, l.bassAlter))
                if (seen.add(cand.label())) combined.add(cand)
                if (combined.size >= 5) break
            }
            if (combined.size >= 5) break
        }
        candidates = combined
        selectedCandidate = combined.firstOrNull()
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
                        val preview = selectedCandidate?.label() ?: if (zoneHint.isNotBlank()) "No válido ($zoneHint)" else "Dibuja en las 3 zonas"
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
                                .clickable { selectedCandidate = cand }.padding(horizontal = 10.dp, vertical = 3.dp)) {
                                Text(cand.label(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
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
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxHeight().padding(6.dp)) {
                            Text("Raíz · # b ♮ · /Bajo\nA–G · x = N.C.", fontSize = 9.5.sp, color = Color(0xFF6F6F80), lineHeight = 12.sp)
                        }
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Box(Modifier.weight(1f).fillMaxWidth().padding(6.dp)) {
                                Text("Tensiones\n7 · Δ · add9 · b9 · #11", fontSize = 9.5.sp, color = Color(0xFF6F8CA8), lineHeight = 12.sp)
                            }
                            Box(Modifier.weight(1f).fillMaxWidth().padding(6.dp)) {
                                Text("Tipo acorde\n- · + · ° · ø · sus2 · sus4", fontSize = 9.5.sp, color = Color(0xFFA8965E), lineHeight = 12.sp)
                            }
                        }
                    }

                    if (modelStatus.isNotBlank()) {
                        Surface(color = Color(0xCC16161D), shape = RoundedCornerShape(8.dp), modifier = Modifier.align(Alignment.Center)) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(modelStatus, fontSize = 11.5.sp, color = Color(0xFFFFD54F), fontWeight = FontWeight.Medium)
                                if (modelStatus.startsWith("Sin conexión") || modelStatus.startsWith("Error")) {
                                    TextButton({ downloadRetry++ }) { Text("Reintentar", color = orange, fontSize = 11.5.sp) }
                                }
                            }
                        }
                    }

                    Canvas(Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        val guideColor = Color(0xFF6A6A7C).copy(alpha = 0.70f)
                        drawLine(guideColor, Offset(size.width * 0.50f, 0f), Offset(size.width * 0.50f, size.height), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)
                        drawLine(guideColor, Offset(size.width * 0.50f, size.height * 0.50f), Offset(size.width, size.height * 0.50f), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)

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

                // Si el acorde tiene bajo (p.ej. C/E), la alteración se aplica al bajo (C/E#)
                Row(Modifier.height(27.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf("♯" to 1, "♭" to -1, "♮" to 0, "𝄪" to 2, "𝄫" to -2).forEach { (sym, alt) ->
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(btnBg)
                            .clickable {
                                modifyCurrentChord {
                                    if (it.bassStep != null) {
                                        it.copy(bassAlter = if (it.bassAlter == alt) 0 else alt)
                                    } else {
                                        it.copy(rootAlter = if (it.rootAlter == alt) 0 else alt)
                                    }
                                }
                            }, contentAlignment = Alignment.Center) {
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

private suspend fun recognizeZone(
    recognizer: DigitalInkRecognizer,
    zoneStrokes: List<TimedStroke>,
    areaW: Float,
    areaH: Float
): List<String> = suspendCancellableCoroutine { cont ->
    val result = runCatching {
        val minX = zoneStrokes.flatten().minOf { it.offset.x }
        val minY = zoneStrokes.flatten().minOf { it.offset.y }
        val inkBuilder = Ink.builder()
        var lastTime = 0L
        zoneStrokes.forEach { s ->
            val sb = Ink.Stroke.builder()
            s.forEach { pt ->
                if (pt.offset.x.isFinite() && pt.offset.y.isFinite()) {
                    val safeT = if (pt.timeMs >= lastTime) pt.timeMs else lastTime + 1L
                    lastTime = safeT
                    sb.addPoint(Ink.Point.create(pt.offset.x - minX, pt.offset.y - minY, safeT))
                }
            }
            inkBuilder.addStroke(sb.build())
        }
        val ctx = RecognitionContext.builder()
            .setPreContext("")
            .setWritingArea(WritingArea(areaW.coerceAtLeast(10f), areaH.coerceAtLeast(10f)))
            .build()
        recognizer.recognize(inkBuilder.build(), ctx)
            .addOnSuccessListener { res ->
                if (cont.isActive) cont.resume(res.candidates.map { it.text.trim() }.filter { it.isNotEmpty() })
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume(emptyList())
            }
    }
    if (result.isFailure && cont.isActive) cont.resume(emptyList())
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

private object ZoneWhitelist {
    private val leftRegex = Regex("^([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭♮]?)(?:/([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭]?))?$")
    private val validTensions = setOf(
        "7", "Δ", "Δ7", "Δ9", "Δ13", "Δ7#11", "Δ7b5", "Δ7#5", "Δ7#9", "Δ9#11", "Δ13#11",
        "6", "6/9", "5", "9", "11", "13",
        "add2", "add4", "add9", "b5", "#5", "b6", "b9", "#9", "#11", "b13",
        "alt", "7alt", "7b9", "7#9", "7#11", "7b5", "7#5", "7b13", "7add13",
        "7#9#11", "7#9b5", "7#9#5", "7b9#11", "7b9b5", "7b9#9", "7b9b13", "7b9#5",
        "9#11", "9b5", "9#5", "13#11", "13#9", "13b9",
        "7sus2", "7sus4", "9sus4", "13sus4", "7b9sus4", "7b9b13sus4", "7add3sus4"
    )

    fun parseLeftCandidates(raws: List<String>): List<ParsedLeftPart> {
        val out = mutableListOf<ParsedLeftPart>()
        val seen = mutableSetOf<String>()
        for (raw in raws) {
            val t = raw.replace(" ", "").replace("♯", "#").replace("♭", "b").trim()
            if (t.isEmpty()) continue
            if (t.equals("x", true) || t.equals("nc", true) || t.equals("n.c.", true)) {
                if (seen.add("NC")) out.add(ParsedLeftPart(isNoChord = true))
                continue
            }
            val cleaned = if (t == "6") "G" else t
            val m = leftRegex.find(cleaned) ?: continue
            val root = m.groupValues[1].uppercase()
            val rAlt = parseAlter(m.groupValues[2])
            val bass = m.groupValues[3].takeIf { it.isNotEmpty() }?.uppercase()
            val bAlt = if (bass != null) parseAlter(m.groupValues[4]) else 0
            val key = "$root$rAlt/$bass$bAlt"
            if (seen.add(key)) out.add(ParsedLeftPart(false, root, rAlt, bass, bAlt))
        }
        return out
    }

    fun parseQuality(raws: List<String>, strokes: List<TimedStroke>): String {
        if (strokes.isEmpty()) return ""
        if (strokes.size == 1) {
            val pts = strokes[0]
            val w = (pts.maxOf { it.offset.x } - pts.minOf { it.offset.x }).coerceAtLeast(1f)
            val h = (pts.maxOf { it.offset.y } - pts.minOf { it.offset.y }).coerceAtLeast(1f)
            if (w > h * 2.2f) return "-"
        }
        if (strokes.size == 2) {
            val s0 = strokes[0]; val s1 = strokes[1]
            val w0 = s0.maxOf { it.offset.x } - s0.minOf { it.offset.x }
            val h0 = s0.maxOf { it.offset.y } - s0.minOf { it.offset.y }
            val w1 = s1.maxOf { it.offset.x } - s1.minOf { it.offset.x }
            val h1 = s1.maxOf { it.offset.y } - s1.minOf { it.offset.y }
            if ((w0 > h0 * 1.4f && h1 > w1 * 1.4f) || (h0 > w0 * 1.4f && w1 > h1 * 1.4f)) return "+"
        }
        for (raw in raws) {
            val t = raw.replace(" ", "").replace("−", "-").replace("–", "-").lowercase()
            when (t) {
                "-", "m", "min", "_" -> return "-"
                "+", "aug", "t" -> return "+"
                "o", "0", "°", "º", "dim" -> return "o"
                "ø", "h", "0/", "o/", "o-", "%" -> return "ø"
                "sus2", "s2", "2" -> return "sus2"
                "sus4", "sus", "s4", "s", "4" -> return "sus4"
            }
        }
        return ""
    }

    fun parseTensionCandidates(raws: List<String>, strokes: List<TimedStroke>): List<String> {
        if (strokes.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        for (raw in raws) {
            var t = raw.replace(" ", "").replace("♯", "#").replace("♭", "b").replace("−", "-").replace("–", "-")
            if (t.isEmpty()) continue
            if (t in setOf("1", "I", "l", "T", "z", "Z", "?", "/")) {
                if (looksLikeSeven(strokes) && seen.add("7")) out.add("7")
                continue
            }
            t = when (t) {
                "A", "^", "△", "Δ7" -> "Δ"
                "a9", "A9", "addg" -> "add9"
                "69" -> "6/9"
                else -> t.replace("^", "Δ").replace("△", "Δ")
            }
            if (t in validTensions && seen.add(t)) {
                out.add(t)
            }
        }
        if (out.isEmpty() && looksLikeSeven(strokes)) out.add("7")
        return out
    }

    private fun looksLikeSeven(strokes: List<TimedStroke>): Boolean {
        val pts = strokes.flatten()
        if (pts.size < 3) return false
        val minX = pts.minOf { it.offset.x }; val maxX = pts.maxOf { it.offset.x }
        val minY = pts.minOf { it.offset.y }; val maxY = pts.maxOf { it.offset.y }
        val w = (maxX - minX).coerceAtLeast(1f)
        val h = (maxY - minY).coerceAtLeast(1f)
        val topBand = pts.filter { it.offset.y < minY + h * 0.28f }
        if (topBand.isEmpty()) return false
        val topSpan = (topBand.maxOf { it.offset.x } - topBand.minOf { it.offset.x }) / w
        return topSpan > 0.42f && h > w * 0.55f
    }

    fun mergeQualityAndTension(quality: String, tension: String): String {
        if (tension.isEmpty()) return quality
        if (quality.isEmpty()) return tension
        return when {
            quality == "sus4" && tension == "7" -> "7sus4"
            quality == "sus2" && tension == "7" -> "7sus2"
            quality == "sus4" && tension == "9" -> "9sus4"
            quality == "sus4" && tension == "13" -> "13sus4"
            else -> quality + tension
        }
    }

    private fun parseAlter(s: String): Int = when (s) {
        "##", "𝄪" -> 2; "bb", "𝄫" -> -2; "#" -> 1; "b" -> -1; "♮" -> 0; else -> 0
    }
}
