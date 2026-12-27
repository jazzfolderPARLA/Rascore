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
import com.tuapp.chords.data.LocalIsSpanish
import com.tuapp.chords.data.tr
import com.tuapp.chords.data.trS
import com.tuapp.chords.parser.ChordSymbol
import com.tuapp.chords.parser.ChordTransposer
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.hypot

private data class TimedPoint(val offset: Offset, val timeMs: Long)
private typealias TimedStroke = List<TimedPoint>

private enum class InkPadZone { ROOT, BASS, TENSION, QUALITY }

private data class ParsedNotePart(
    val isNoChord: Boolean = false,
    val step: String = "",
    val alter: Int = 0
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
    val latestIsEs by rememberUpdatedState(LocalIsSpanish.current)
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
    var modelStatus by remember { mutableStateOf("") }
    var modelError by remember { mutableStateOf(false) }
    var downloadRetry by remember { mutableIntStateOf(0) }

    LaunchedEffect(model, downloadRetry) {
        val es = latestIsEs
        val m = model ?: run {
            modelError = true
            modelStatus = trS(es, "Modelo de escritura no disponible", "Handwriting model unavailable")
            return@LaunchedEffect
        }
        modelError = false
        modelStatus = trS(es, "Comprobando modelo...", "Checking model...")
        runCatching {
            val mgr = RemoteModelManager.getInstance()
            mgr.isModelDownloaded(m)
                .addOnSuccessListener { downloaded ->
                    if (isDisposed) return@addOnSuccessListener
                    if (downloaded) {
                        modelReady = true; modelStatus = ""; modelError = false
                    } else {
                        modelStatus = trS(latestIsEs, "Descargando modelo escritura (solo 1ª vez)...", "Downloading handwriting model (1st time only)...")
                        mgr.download(m, DownloadConditions.Builder().build())
                            .addOnSuccessListener { if (!isDisposed) { modelReady = true; modelStatus = ""; modelError = false } }
                            .addOnFailureListener { if (!isDisposed) { modelError = true; modelStatus = trS(latestIsEs, "Sin conexión para descargar modelo", "No connection to download model") } }
                    }
                }
                .addOnFailureListener { if (!isDisposed) { modelError = true; modelStatus = trS(latestIsEs, "Error al comprobar modelo", "Error checking model") } }
        }.onFailure { if (!isDisposed) { modelError = true; modelStatus = trS(latestIsEs, "Error al iniciar ML Kit", "Error starting ML Kit") } }
    }

    val rootStrokes = remember { mutableStateListOf<TimedStroke>() }
    val bassStrokes = remember { mutableStateListOf<TimedStroke>() }
    val tensionStrokes = remember { mutableStateListOf<TimedStroke>() }
    val qualityStrokes = remember { mutableStateListOf<TimedStroke>() }
    val activePoints = remember { mutableStateListOf<TimedPoint>() }
    var activeZone by remember { mutableStateOf(InkPadZone.ROOT) }
    var strokeRev by remember { mutableIntStateOf(0) }
    var candidates by remember { mutableStateOf<List<PadCandidate>>(emptyList()) }
    var selectedCandidate by remember { mutableStateOf<PadCandidate?>(null) }
    var zoneHint by remember { mutableStateOf("") }
    var showTensionSheet by remember { mutableStateOf(false) }
    var canvasW by remember { mutableIntStateOf(0) }
    var canvasH by remember { mutableIntStateOf(0) }

    fun clearAllInk() {
        rootStrokes.clear(); bassStrokes.clear(); tensionStrokes.clear(); qualityStrokes.clear()
        activePoints.clear(); candidates = emptyList(); selectedCandidate = null; zoneHint = ""; strokeRev++
    }

    fun clearZone(zone: InkPadZone) {
        when (zone) {
            InkPadZone.ROOT -> rootStrokes.clear()
            InkPadZone.BASS -> bassStrokes.clear()
            InkPadZone.TENSION -> tensionStrokes.clear()
            InkPadZone.QUALITY -> qualityStrokes.clear()
        }
        strokeRev++
    }

    LaunchedEffect(cursor) { clearAllInk() }

    LaunchedEffect(strokeRev, modelReady, canvasW, canvasH) {
        val rec = recognizer ?: return@LaunchedEffect
        if (!modelReady || isDisposed || canvasW < 20 || canvasH < 20) return@LaunchedEffect
        val rSnap = rootStrokes.toList().filter { it.isNotEmpty() }
        val bSnap = bassStrokes.toList().filter { it.isNotEmpty() }
        val tSnap = tensionStrokes.toList().filter { it.isNotEmpty() }
        val qSnap = qualityStrokes.toList().filter { it.isNotEmpty() }
        if (rSnap.isEmpty() && bSnap.isEmpty() && tSnap.isEmpty() && qSnap.isEmpty()) {
            candidates = emptyList(); selectedCandidate = null; zoneHint = ""; return@LaunchedEffect
        }
        delay(240L)
        if (isDisposed) return@LaunchedEffect

        val midX = canvasW * 0.50f
        val leftSplitY = canvasH * 0.67f
        val rightSplitY = canvasH * 0.50f

        val rootRaw = if (rSnap.isNotEmpty()) recognizeZone(rec, rSnap, midX, leftSplitY) else emptyList()
        val bassRaw = if (bSnap.isNotEmpty()) recognizeZone(rec, bSnap, midX, canvasH - leftSplitY) else emptyList()
        val tensRaw = if (tSnap.isNotEmpty()) recognizeZone(rec, tSnap, canvasW - midX, rightSplitY) else emptyList()
        // Para tipo de acorde, comprobar geometría directa de ø, o, +, - ANTES de ML Kit
        val qualGeo = PadZoneWhitelist.detectQualityGeometry(qSnap)
        val qualRaw = if (qSnap.isNotEmpty() && qualGeo.isEmpty()) recognizeZone(rec, qSnap, canvasW - midX, canvasH - rightSplitY) else emptyList()
        if (isDisposed) return@LaunchedEffect

        val rootMatches = PadZoneWhitelist.parseNoteCandidates(rootRaw, allowNoChord = true, stripLeadingSlash = false)
        val bassMatches = PadZoneWhitelist.parseNoteCandidates(bassRaw, allowNoChord = false, stripLeadingSlash = true)
        val qualMatch = qualGeo.ifEmpty { PadZoneWhitelist.parseQualityFromMlKit(qualRaw) }
        val tensMatches = PadZoneWhitelist.parseTensionCandidates(tensRaw, tSnap)

        val es = latestIsEs
        zoneHint = buildString {
            if (rootRaw.isNotEmpty() && rootMatches.isEmpty()) append("${trS(es, "Raíz", "Root")}:${rootRaw.first()} ")
            if (bassRaw.isNotEmpty() && bassMatches.isEmpty()) append("${trS(es, "Bajo", "Bass")}:${bassRaw.first()} ")
            if (qualRaw.isNotEmpty() && qualMatch.isEmpty()) append("${trS(es, "Tipo", "Type")}:${qualRaw.first()} ")
            if (tensRaw.isNotEmpty() && tensMatches.isEmpty()) append("${trS(es, "Tens", "Tens")}:${tensRaw.first()}")
        }.trim()

        val combined = mutableListOf<PadCandidate>()
        val seen = mutableSetOf<String>()

        if (rootMatches.any { it.isNoChord }) {
            combined.add(PadCandidate.NoChord); seen.add("N.C.")
        }

        val roots = rootMatches.filterNot { it.isNoChord }
        val bassFirst = bassMatches.firstOrNull()
        val tensList = if (tensMatches.isEmpty()) listOf("") else tensMatches.take(3)
        for (r in roots.take(3)) {
            for (t in tensList) {
                val mergedQ = PadZoneWhitelist.mergeQualityAndTension(qualMatch, t)
                val cand = PadCandidate.Chord(
                    ChordSymbol(r.step, r.alter, mergedQ, bassFirst?.step, bassFirst?.alter ?: 0)
                )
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
        q == "7" -> ""; q == "" -> "7"
        q == "-" -> "-7"; q == "-7" -> "-"
        q == "+" -> "+7"; q == "+7" -> "+"
        q == "o" -> "o7"; q == "o7" -> "o"
        q == "ø" -> "ø7"; q == "ø7" -> "ø"
        q == "sus4" -> "7sus4"; q == "7sus4" -> "sus4"
        q == "sus2" -> "7sus2"; q == "7sus2" -> "sus2"
        q.endsWith("7") -> q.removeSuffix("7")
        else -> "${q}7"
    }

    Surface(color = panelBg, contentColor = Color.White, shadowElevation = 14.dp, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxSize().navigationBarsPadding().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.width(72.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                PadSideButton(tr("Salir", "Exit"), Icons.Default.Close, Color(0xFF4A2525), Modifier.weight(1f)) { onExitHandwriting() }
                PadSideButton(tr("Desh.", "Undo"), Icons.AutoMirrored.Filled.Undo, if (canUndo) btnBg else btnBg.copy(alpha = 0.4f), Modifier.weight(1f), canUndo) { onUndo() }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearAllInk(); onMoveCursor(-1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Anterior", "Prev"), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearAllInk(); onMoveCursor(1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, tr("Siguiente", "Next"), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { showTensionSheet = true }, contentAlignment = Alignment.Center) {
                    C7b9ChordLabel(Color.White)
                }
                PadSideButton(tr("Todo", "All"), Icons.Default.Delete, btnBg, Modifier.weight(1f)) { clearAllInk() }
                PadSideButton(tr("Poner", "Set"), Icons.Default.Check, orange, Modifier.weight(1.1f), enabled = selectedCandidate != null) {
                    when (val c = selectedCandidate) {
                        PadCandidate.NoChord -> { onCommitChord(null); clearAllInk(); onMoveCursor(1) }
                        is PadCandidate.Chord -> { onCommitChord(c.symbol); clearAllInk(); onMoveCursor(1) }
                        null -> {}
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(color = zoneBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val preview = selectedCandidate?.label() ?: if (zoneHint.isNotBlank()) "${tr("No válido", "Invalid")} ($zoneHint)" else tr("Dibuja en las zonas", "Write in the zones")
                        Text("${tr("C.", "B.")}${cursor.measureIndex + 1}·${tr("P.", "Bt.")}${cursor.beatSlot + 1} → $preview", fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                            color = if (selectedCandidate != null) Color(0xFFFFD54F) else Color(0xFFA8A8B2),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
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
                                    val midX = canvasW * 0.50f
                                    activeZone = when {
                                        offset.x < midX && offset.y < canvasH * 0.67f -> InkPadZone.ROOT
                                        offset.x < midX -> InkPadZone.BASS
                                        offset.y < canvasH * 0.50f -> InkPadZone.TENSION
                                        else -> InkPadZone.QUALITY
                                    }
                                    activePoints.clear()
                                    activePoints.add(TimedPoint(offset, System.currentTimeMillis()))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activePoints.add(TimedPoint(change.position, System.currentTimeMillis()))
                                },
                                onDragEnd = {
                                    if (activePoints.isNotEmpty()) {
                                        val s = activePoints.toList()
                                        when (activeZone) {
                                            InkPadZone.ROOT -> rootStrokes.add(s)
                                            InkPadZone.BASS -> bassStrokes.add(s)
                                            InkPadZone.TENSION -> tensionStrokes.add(s)
                                            InkPadZone.QUALITY -> qualityStrokes.add(s)
                                        }
                                        activePoints.clear()
                                        strokeRev++
                                    }
                                },
                                onDragCancel = { activePoints.clear() }
                            )
                        }
                ) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            ZoneHeaderOverlay(tr("Raíz (A–G, # b ♮, x)", "Root (A–G, # b ♮, x)"), Color(0xFF808095), rootStrokes.isNotEmpty(), Modifier.weight(0.67f).fillMaxWidth()) { clearZone(InkPadZone.ROOT) }
                            ZoneHeaderOverlay(tr("Bajo (opc.)", "Bass (opt.)"), Color(0xFF9C7B7B), bassStrokes.isNotEmpty(), Modifier.weight(0.33f).fillMaxWidth()) { clearZone(InkPadZone.BASS) }
                        }
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            ZoneHeaderOverlay(tr("Tensiones (7, Δ, b9...)", "Tensions (7, Δ, b9...)"), Color(0xFF7B9AB8), tensionStrokes.isNotEmpty(), Modifier.weight(0.50f).fillMaxWidth()) { clearZone(InkPadZone.TENSION) }
                            ZoneHeaderOverlay(tr("Tipo (- + ° ø sus2/4)", "Type (- + ° ø sus2/4)"), Color(0xFFB5A068), qualityStrokes.isNotEmpty(), Modifier.weight(0.50f).fillMaxWidth()) { clearZone(InkPadZone.QUALITY) }
                        }
                    }

                    if (modelStatus.isNotBlank()) {
                        Surface(color = Color(0xCC16161D), shape = RoundedCornerShape(8.dp), modifier = Modifier.align(Alignment.Center)) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(modelStatus, fontSize = 11.5.sp, color = Color(0xFFFFD54F), fontWeight = FontWeight.Medium)
                                if (modelError) TextButton({ downloadRetry++ }) { Text(tr("Reintentar", "Retry"), color = orange, fontSize = 11.5.sp) }
                            }
                        }
                    }

                    Canvas(Modifier.fillMaxSize()) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        val guideColor = Color(0xFF6A6A7C).copy(alpha = 0.72f)
                        drawLine(guideColor, Offset(size.width * 0.50f, 0f), Offset(size.width * 0.50f, size.height), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)
                        drawLine(guideColor, Offset(0f, size.height * 0.67f), Offset(size.width * 0.50f, size.height * 0.67f), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)
                        drawLine(guideColor, Offset(size.width * 0.50f, size.height * 0.50f), Offset(size.width, size.height * 0.50f), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)

                        val inkStyle = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        fun drawStroke(pts: List<TimedPoint>) {
                            if (pts.size < 2) { pts.firstOrNull()?.let { drawCircle(Color.White, 2.5.dp.toPx(), it.offset) }; return }
                            val path = Path().apply { moveTo(pts.first().offset.x, pts.first().offset.y); for (i in 1 until pts.size) lineTo(pts[i].offset.x, pts[i].offset.y) }
                            drawPath(path, Color.White, style = inkStyle)
                        }
                        rootStrokes.forEach { drawStroke(it) }
                        bassStrokes.forEach { drawStroke(it) }
                        tensionStrokes.forEach { drawStroke(it) }
                        qualityStrokes.forEach { drawStroke(it) }
                        if (activePoints.isNotEmpty()) drawStroke(activePoints)
                    }
                }

                Row(Modifier.height(27.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf("♯" to 1, "♭" to -1, "♮" to 0, "𝄪" to 2, "𝄫" to -2).forEach { (sym, alt) ->
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(btnBg)
                            .clickable {
                                modifyCurrentChord {
                                    if (it.bassStep != null) it.copy(bassAlter = if (it.bassAlter == alt) 0 else alt)
                                    else it.copy(rootAlter = if (it.rootAlter == alt) 0 else alt)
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
                Text(tr("Elegir tensión / calidad", "Choose tension / quality"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ChordTensionOptions.chunked(5).forEach { rowT ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowT.forEach { q ->
                            OutlinedButton({
                                val base = (selectedCandidate as? PadCandidate.Chord)?.symbol
                                if (base != null) { onCommitChord(base.copy(qualityText = q)); clearAllInk() }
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
private fun ZoneHeaderOverlay(
    label: String, labelColor: Color, hasStrokes: Boolean, modifier: Modifier = Modifier, onClearZone: () -> Unit
) {
    Box(modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
        Text(label, fontSize = 9.sp, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.TopStart).padding(end = 22.dp))
        if (hasStrokes) {
            Box(Modifier.align(Alignment.TopEnd).size(20.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xCC4A2525)).clickable { onClearZone() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, tr("Borrar casilla", "Clear zone"), tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

private suspend fun recognizeZone(
    recognizer: DigitalInkRecognizer, zoneStrokes: List<TimedStroke>, areaW: Float, areaH: Float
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
        val ctx = RecognitionContext.builder().setPreContext("").setWritingArea(WritingArea(areaW.coerceAtLeast(10f), areaH.coerceAtLeast(10f))).build()
        recognizer.recognize(inkBuilder.build(), ctx)
            .addOnSuccessListener { res -> if (cont.isActive) cont.resume(res.candidates.map { it.text.trim() }.filter { it.isNotEmpty() }) }
            .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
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

private object PadZoneWhitelist {
    private val noteRegex = Regex("^([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭♮]?)$")
    private val validTensions = setOf(
        "7", "Δ", "Δ7", "Δ9", "Δ13", "Δ7#11", "Δ7b5", "Δ7#5", "Δ7#9", "Δ9#11", "Δ13#11",
        "6", "6/9", "5", "9", "11", "13",
        "add2", "add4", "add9", "b5", "#5", "b6", "b9", "#9", "#11", "b13",
        "alt", "7alt", "7b9", "7#9", "7#11", "7b5", "7#5", "7b13", "7add13",
        "7#9#11", "7#9b5", "7#9#5", "7b9#11", "7b9b5", "7b9#9", "7b9b13", "7b9#5",
        "9#11", "9b5", "9#5", "13#11", "13#9", "13b9",
        "7sus2", "7sus4", "9sus4", "13sus4", "7b9sus4", "7b9b13sus4", "7add3sus4"
    )

    fun parseNoteCandidates(raws: List<String>, allowNoChord: Boolean, stripLeadingSlash: Boolean): List<ParsedNotePart> {
        val out = mutableListOf<ParsedNotePart>(); val seen = mutableSetOf<String>()
        for (raw in raws) {
            var t = raw.replace(" ", "").replace("♯", "#").replace("♭", "b").trim()
            if (stripLeadingSlash) t = t.removePrefix("/")
            if (t.isEmpty()) continue
            if (allowNoChord && (t.equals("x", true) || t.equals("nc", true) || t.equals("n.c.", true))) {
                if (seen.add("NC")) out.add(ParsedNotePart(isNoChord = true))
                continue
            }
            val cleaned = if (t == "6") "G" else t
            val m = noteRegex.find(cleaned) ?: continue
            val step = m.groupValues[1].uppercase(); val alt = parseAlter(m.groupValues[2])
            if (seen.add("$step$alt")) out.add(ParsedNotePart(false, step, alt))
        }
        return out
    }

    /**
     * Detección geométrica prioritaria para -, +, ø (semidisminuido: círculo + barra en cualquier orden) y o.
     */
    fun detectQualityGeometry(strokes: List<TimedStroke>): String {
        if (strokes.isEmpty()) return ""
        if (strokes.size == 2) {
            val s0 = strokes[0]; val s1 = strokes[1]
            // 1. Semidisminuido ø: un lazo/círculo + una barra recta que lo cruza (en cualquier orden)
            if (isHalfDimPair(s0, s1) || isHalfDimPair(s1, s0)) return "ø"
            // 2. Aumentado +: dos barras rectas ortogonales
            val w0 = s0.maxOf { it.offset.x } - s0.minOf { it.offset.x }; val h0 = s0.maxOf { it.offset.y } - s0.minOf { it.offset.y }
            val w1 = s1.maxOf { it.offset.x } - s1.minOf { it.offset.x }; val h1 = s1.maxOf { it.offset.y } - s1.minOf { it.offset.y }
            if ((w0 > h0 * 1.35f && h1 > w1 * 1.35f) || (h0 > w0 * 1.35f && w1 > h1 * 1.35f)) return "+"
        }
        if (strokes.size == 1) {
            val s = strokes[0]
            val w = (s.maxOf { it.offset.x } - s.minOf { it.offset.x }).coerceAtLeast(1f)
            val h = (s.maxOf { it.offset.y } - s.minOf { it.offset.y }).coerceAtLeast(1f)
            if (w > h * 2.0f) return "-"
            if (isClosedLoop(s)) return "o"
        }
        return ""
    }

    private fun isClosedLoop(s: TimedStroke): Boolean {
        if (s.size < 5) return false
        val w = (s.maxOf { it.offset.x } - s.minOf { it.offset.x }).coerceAtLeast(1f)
        val h = (s.maxOf { it.offset.y } - s.minOf { it.offset.y }).coerceAtLeast(1f)
        val maxD = maxOf(w, h)
        if (minOf(w, h) < maxD * 0.30f) return false
        val gap = hypot(s.first().offset.x - s.last().offset.x, s.first().offset.y - s.last().offset.y)
        return gap < maxD * 0.65f
    }

    private fun isStraightSlash(s: TimedStroke, minLen: Float): Boolean {
        if (s.size < 2) return false
        val endDist = hypot(s.last().offset.x - s.first().offset.x, s.last().offset.y - s.first().offset.y)
        if (endDist < minLen * 0.55f) return false
        var arcLen = 0f
        for (i in 1 until s.size) arcLen += hypot(s[i].offset.x - s[i - 1].offset.x, s[i].offset.y - s[i - 1].offset.y)
        return arcLen > 0f && (endDist / arcLen) > 0.72f
    }

    private fun isHalfDimPair(loop: TimedStroke, slash: TimedStroke): Boolean {
        if (!isClosedLoop(loop)) return false
        val lMinX = loop.minOf { it.offset.x }; val lMaxX = loop.maxOf { it.offset.x }
        val lMinY = loop.minOf { it.offset.y }; val lMaxY = loop.maxOf { it.offset.y }
        val lMaxD = maxOf(lMaxX - lMinX, lMaxY - lMinY).coerceAtLeast(1f)
        if (!isStraightSlash(slash, lMaxD)) return false
        val lCx = (lMinX + lMaxX) / 2f; val lCy = (lMinY + lMaxY) / 2f
        val sCx = (slash.minOf { it.offset.x } + slash.maxOf { it.offset.x }) / 2f
        val sCy = (slash.minOf { it.offset.y } + slash.maxOf { it.offset.y }) / 2f
        return hypot(lCx - sCx, lCy - sCy) < lMaxD * 0.85f
    }

    fun parseQualityFromMlKit(raws: List<String>): String {
        for (raw in raws) {
            val t = raw.replace(" ", "").replace("−", "-").replace("–", "-").lowercase()
            when (t) {
                "ø", "φ", "θ", "%", "&", "q", "h", "h7", "m7b5", "0/", "o/", "o-", "/o", "0-" -> return "ø"
                "-", "m", "min", "_" -> return "-"
                "+", "aug", "t" -> return "+"
                "o", "0", "°", "º", "dim" -> return "o"
                "sus2", "s2", "2" -> return "sus2"
                "sus4", "sus", "s4", "s", "4" -> return "sus4"
            }
        }
        return ""
    }

    fun parseTensionCandidates(raws: List<String>, strokes: List<TimedStroke>): List<String> {
        if (strokes.isEmpty()) return emptyList()
        val out = mutableListOf<String>(); val seen = mutableSetOf<String>()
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
            if (t in validTensions && seen.add(t)) out.add(t)
        }
        if (out.isEmpty() && looksLikeSeven(strokes)) out.add("7")
        return out
    }

    private fun looksLikeSeven(strokes: List<TimedStroke>): Boolean {
        val pts = strokes.flatten(); if (pts.size < 3) return false
        val minX = pts.minOf { it.offset.x }; val maxX = pts.maxOf { it.offset.x }
        val minY = pts.minOf { it.offset.y }; val maxY = pts.maxOf { it.offset.y }
        val w = (maxX - minX).coerceAtLeast(1f); val h = (maxY - minY).coerceAtLeast(1f)
        val topBand = pts.filter { it.offset.y < minY + h * 0.28f }
        if (topBand.isEmpty()) return false
        return ((topBand.maxOf { it.offset.x } - topBand.minOf { it.offset.x }) / w) > 0.42f && h > w * 0.55f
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
