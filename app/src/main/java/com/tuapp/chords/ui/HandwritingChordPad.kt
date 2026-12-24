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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.parser.ChordSymbol
import com.tuapp.chords.parser.ChordTransposer
import kotlin.math.*

private typealias InkStroke = List<Offset>

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandwritingChordPad(
    cursor: EditorCursor, canUndo: Boolean, onExitHandwriting: () -> Unit, onUndo: () -> Unit,
    onMoveCursor: (Int) -> Unit, onCommitChord: (ChordSymbol?) -> Unit,
    onSetTensionDirectly: (String) -> Unit, modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val orange = Color(0xFFE66000); val panelBg = Color(0xFF16161D); val zoneBg = Color(0xFF22222D); val btnBg = Color(0xFF2D2D3A)

    val rootStrokes = remember(cursor) { mutableStateListOf<InkStroke>() }
    val accStrokes = remember(cursor) { mutableStateListOf<InkStroke>() }
    val qualStrokes = remember(cursor) { mutableStateListOf<InkStroke>() }
    val tensStrokes = remember(cursor) { mutableStateListOf<InkStroke>() }

    var rootRev by remember(cursor) { mutableIntStateOf(0) }
    var accRev by remember(cursor) { mutableIntStateOf(0) }
    var qualRev by remember(cursor) { mutableIntStateOf(0) }
    var tensRev by remember(cursor) { mutableIntStateOf(0) }

    var overrideRoot by remember(cursor) { mutableStateOf<String?>(null) }
    var overrideAlter by remember(cursor) { mutableStateOf<Int?>(null) }
    var overrideQual by remember(cursor) { mutableStateOf<String?>(null) }
    var overrideTens by remember(cursor) { mutableStateOf<String?>(null) }
    var showTensionSheet by remember { mutableStateOf(false) }

    val rootCandidates = remember(rootRev) { ChordStrokeRecognizer.rankRoots(rootStrokes.toList()) }
    val rawAlter = remember(accRev) { ChordStrokeRecognizer.recognizeAccidental(accStrokes.toList()) }
    val rawQual = remember(qualRev) { ChordStrokeRecognizer.recognizeQuality(qualStrokes.toList()) }
    val rawTens = remember(tensRev, density) { ChordStrokeRecognizer.recognizeTensions(tensStrokes.toList(), density) }

    val recognizedRoot = overrideRoot ?: rootCandidates.firstOrNull()
    val recognizedAlter = overrideAlter ?: rawAlter
    val recognizedQual = overrideQual ?: rawQual
    val recognizedTens = overrideTens ?: rawTens

    val combinedChord = remember(recognizedRoot, recognizedAlter, recognizedQual, recognizedTens) {
        recognizedRoot?.let { step ->
            val q = buildString {
                if (recognizedQual.isNotBlank()) append(recognizedQual)
                if (recognizedTens.isNotBlank()) append(recognizedTens)
            }.replace(Regex("sus(?![24])"), "sus4")
            ChordSymbol(step, recognizedAlter, q)
        }
    }

    fun clearAllInk() {
        rootStrokes.clear(); accStrokes.clear(); qualStrokes.clear(); tensStrokes.clear()
        rootRev++; accRev++; qualRev++; tensRev++
        overrideRoot = null; overrideAlter = null; overrideQual = null; overrideTens = null
    }

    Surface(color = panelBg, contentColor = Color.White, shadowElevation = 14.dp, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxSize().navigationBarsPadding().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.width(72.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                PadSideButton("Salir", Icons.Default.Close, Color(0xFF4A2525), Modifier.weight(1f)) { onExitHandwriting() }
                PadSideButton("Desh.", Icons.AutoMirrored.Filled.Undo, if (canUndo) btnBg else btnBg.copy(alpha = 0.4f), Modifier.weight(1f), canUndo) { onUndo() }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearAllInk(); onMoveCursor(-1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Anterior", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearAllInk(); onMoveCursor(1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Siguiente", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { showTensionSheet = true }, contentAlignment = Alignment.Center) {
                    Text("Tens. ▾", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                PadSideButton("Borrar", Icons.Default.Delete, btnBg, Modifier.weight(1f)) { clearAllInk() }
                PadSideButton("Poner", Icons.Default.Check, orange, Modifier.weight(1.1f)) {
                    if (combinedChord != null) { onCommitChord(combinedChord); clearAllInk(); onMoveCursor(1) }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(color = zoneBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val previewText = combinedChord?.let { ChordTransposer.formatChordText(it, true) } ?: "Dibuja en las cajas..."
                        Text("C.${cursor.measureIndex + 1}·P.${cursor.beatSlot + 1} → $previewText", fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                            color = if (combinedChord != null) Color(0xFFFFD54F) else Color(0xFFA8A8B2), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (rootCandidates.size > 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                rootCandidates.take(3).forEach { cand ->
                                    val sel = recognizedRoot == cand
                                    Box(Modifier.clip(RoundedCornerShape(5.dp)).background(if (sel) orange else btnBg).clickable { overrideRoot = cand }.padding(horizontal = 7.dp, vertical = 2.dp)) {
                                        Text(cand, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Column(Modifier.weight(0.48f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InkZoneCanvas(
                            label = "Raíz (A-G)", recognizedHint = recognizedRoot.orEmpty(),
                            strokes = rootStrokes, bgColor = zoneBg, borderColor = orange.copy(alpha = 0.65f),
                            onModified = { overrideRoot = null; rootRev++ }, modifier = Modifier.weight(0.68f).fillMaxWidth()
                        )
                        Row(Modifier.weight(0.32f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            InkZoneCanvas(
                                label = "Alt. (#/b)", recognizedHint = ChordTransposer.alterText(recognizedAlter, true),
                                strokes = accStrokes, bgColor = zoneBg, borderColor = orange.copy(alpha = 0.40f),
                                onModified = { overrideAlter = null; accRev++ }, modifier = Modifier.weight(0.62f).fillMaxHeight()
                            )
                            Column(Modifier.weight(0.38f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                listOf(1 to "♯", -1 to "♭", 0 to "♮").forEach { (alt, sym) ->
                                    Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (recognizedAlter == alt && alt != 0) orange else btnBg)
                                        .clickable { overrideAlter = if (recognizedAlter == alt) 0 else alt }, contentAlignment = Alignment.Center) {
                                        Text(sym, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                        }
                    }

                    Column(Modifier.weight(0.52f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InkZoneCanvas(
                            label = "Tensiones (7, 9, #, b)", recognizedHint = recognizedTens,
                            strokes = tensStrokes, bgColor = zoneBg, borderColor = Color(0xFF64B5F6).copy(alpha = 0.55f),
                            onModified = { overrideTens = null; tensRev++ }, modifier = Modifier.weight(0.50f).fillMaxWidth()
                        )
                        InkZoneCanvas(
                            label = "Tipo (-, Δ, o, ø, +)", recognizedHint = recognizedQual,
                            strokes = qualStrokes, bgColor = zoneBg, borderColor = Color(0xFFFFD54F).copy(alpha = 0.55f),
                            onModified = { overrideQual = null; qualRev++ }, modifier = Modifier.weight(0.36f).fillMaxWidth()
                        )
                        Row(Modifier.height(26.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            listOf("-", "Δ", "o", "ø", "+", "sus2", "sus4", "7").forEach { q ->
                                val sel = recognizedQual == q
                                Box(Modifier.fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(if (sel) orange else btnBg)
                                    .clickable { overrideQual = if (sel) "" else q }.padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(q, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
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
                                if (combinedChord != null) { onCommitChord(combinedChord.copy(qualityText = q)); clearAllInk() }
                                else { overrideTens = q; onSetTensionDirectly(q) }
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

@Composable
private fun InkZoneCanvas(
    label: String, recognizedHint: String, strokes: MutableList<InkStroke>,
    bgColor: Color, borderColor: Color, onModified: () -> Unit, modifier: Modifier = Modifier
) {
    val activePoints = remember { mutableStateListOf<Offset>() }
    Box(
        modifier.clip(RoundedCornerShape(9.dp)).background(bgColor).border(1.2.dp, borderColor, RoundedCornerShape(9.dp))
            .pointerInput(strokes) {
                detectDragGestures(
                    onDragStart = { offset -> activePoints.clear(); activePoints.add(offset) },
                    onDrag = { change, _ -> change.consume(); activePoints.add(change.position) },
                    onDragEnd = {
                        if (activePoints.isNotEmpty()) {
                            strokes.add(activePoints.toList()); activePoints.clear(); onModified()
                        }
                    },
                    onDragCancel = { activePoints.clear() }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inkStyle = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun drawStroke(pts: List<Offset>) {
                if (pts.size < 2) { pts.firstOrNull()?.let { drawCircle(Color.White, 2.5.dp.toPx(), it) }; return }
                val path = Path().apply { moveTo(pts.first().x, pts.first().y); for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y) }
                drawPath(path, Color.White, style = inkStyle)
            }
            strokes.forEach { drawStroke(it) }
            if (activePoints.isNotEmpty()) drawStroke(activePoints)
        }
        Text(label, fontSize = 9.sp, color = Color(0xFF9090A0), modifier = Modifier.align(Alignment.TopStart).padding(5.dp))
        Row(Modifier.align(Alignment.TopEnd).padding(3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (recognizedHint.isNotBlank()) Text(recognizedHint, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD54F))
            if (strokes.isNotEmpty()) {
                Text("↩", fontSize = 11.sp, color = Color(0xFFB0B0C0), modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF333344))
                    .clickable { strokes.removeAt(strokes.lastIndex); onModified() }.padding(horizontal = 4.dp, vertical = 1.dp))
                Text("✕", fontSize = 10.sp, color = Color(0xFFFF8A80), modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF3B2828))
                    .clickable { strokes.clear(); onModified() }.padding(horizontal = 4.dp, vertical = 1.dp))
            }
        }
    }
}

private object ChordStrokeRecognizer {
    private data class Template(val label: String, val points: List<Offset>)
    private val rootTemplates: List<Template> by lazy { buildRootTemplates() }
    private val tensionTemplates: List<Template> by lazy { buildTensionTemplates() }

    fun rankRoots(strokes: List<InkStroke>): List<String> {
        if (strokes.isEmpty()) return emptyList()
        val pts = normalizeMultiStroke(strokes, 48)
        if (pts.isEmpty()) return emptyList()
        val allRaw = strokes.flatten()
        val minX = allRaw.minOf { it.x }; val maxX = allRaw.maxOf { it.x }
        val minY = allRaw.minOf { it.y }; val maxY = allRaw.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(1f); val h = (maxY - minY).coerceAtLeast(1f)
        val norm = allRaw.map { Offset((it.x - minX) / w, (it.y - minY) / h) }
        val hasBottomRight = norm.any { it.y > 0.78f && it.x > 0.52f }
        val hasMidRight = norm.any { it.y in 0.35f..0.70f && it.x > 0.50f }
        val hasTopCenterPeak = norm.count { it.y < 0.22f && it.x in 0.25f..0.75f } >= 1
        val topSpan = spanAtY(norm, 0f, 0.22f); val botSpan = spanAtY(norm, 0.78f, 1f)
        val leftCount = norm.count { it.x < 0.22f }.toFloat() / norm.size.coerceAtLeast(1)

        val scores = mutableMapOf<String, Float>()
        for (t in rootTemplates) {
            var d = symmetricCloudDistance(pts, t.points)
            when (t.label) {
                "E" -> { if (!hasBottomRight) d += 0.22f; if (strokes.size >= 3) d -= 0.04f; if (leftCount > 0.20f) d -= 0.03f }
                "F" -> { if (hasBottomRight) d += 0.26f; if (strokes.size >= 2) d -= 0.03f }
                "C" -> { if (hasMidRight) d += 0.14f; if (strokes.size > 1) d += 0.16f }
                "G" -> { if (!hasMidRight) d += 0.18f }
                "A" -> { if (hasTopCenterPeak && botSpan > topSpan + 0.15f) d -= 0.09f; if (strokes.size in 2..3) d -= 0.03f }
                "B" -> { if (leftCount > 0.18f && hasMidRight && hasBottomRight) d -= 0.05f }
                "D" -> { if (leftCount > 0.18f && !hasMidRight) d -= 0.03f }
            }
            val prev = scores[t.label]
            if (prev == null || d < prev) scores[t.label] = d
        }
        return scores.entries.sortedBy { it.value }.map { it.key }
    }

    fun recognizeAccidental(strokes: List<InkStroke>): Int {
        if (strokes.isEmpty()) return 0
        if (isSharpGesture(strokes)) return 1
        val allPts = strokes.flatten()
        val w = (allPts.maxOf { it.x } - allPts.minOf { it.x }).coerceAtLeast(1f)
        val h = (allPts.maxOf { it.y } - allPts.minOf { it.y }).coerceAtLeast(1f)
        if (strokes.size >= 3 && w / h > 0.45f) return 1
        if (strokes.size <= 2 && h > w * 0.75f) return -1
        return if (strokes.size >= 2 && w > h * 0.70f) 1 else -1
    }

    fun recognizeQuality(strokes: List<InkStroke>): String {
        if (strokes.isEmpty()) return ""
        val allPts = strokes.flatten(); if (allPts.isEmpty()) return ""
        val minX = allPts.minOf { it.x }; val maxX = allPts.maxOf { it.x }
        val minY = allPts.minOf { it.y }; val maxY = allPts.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(1f); val h = (maxY - minY).coerceAtLeast(1f)
        val norm = allPts.map { Offset((it.x - minX) / w, (it.y - minY) / h) }

        if (strokes.size == 1 && w / h > 2.0f) return "-"
        if (strokes.size == 2) {
            val s0 = strokes[0]; val s1 = strokes[1]
            if (isPlusGesture(s0, s1)) return "+"
            val c0 = isClosedStroke(s0, maxOf(w, h)); val c1 = isClosedStroke(s1, maxOf(w, h))
            if (c0 || c1) return "ø"
            if (isDiagonalSlash(s0) != isDiagonalSlash(s1)) return "ø"
        }
        val topSpan = spanAtY(norm, 0f, 0.25f)
        val botSpan = spanAtY(norm, 0.75f, 1f)
        if (strokes.size == 3 && botSpan > 0.55f && topSpan < 0.45f) return "Δ"
        if (strokes.size == 1 && isClosedStroke(strokes[0], maxOf(w, h))) {
            return if (botSpan > 0.62f && topSpan < 0.42f) "Δ" else "o"
        }
        if (strokes.size >= 2 && botSpan > 0.60f && topSpan < 0.40f) return "Δ"
        val pts = normalizeMultiStroke(strokes, 32)
        val quick = listOf(
            "7" to buildSegs(0.05f to 0f, 0.95f to 0f, 0.35f to 1f),
            "6" to buildSegs(0.75f to 0.05f, 0.2f to 0.4f, 0.15f to 0.8f, 0.55f to 1f, 0.85f to 0.75f, 0.5f to 0.52f, 0.15f to 0.78f),
            "9" to buildSegs(0.8f to 0.25f, 0.45f to 0f, 0.15f to 0.28f, 0.5f to 0.52f, 0.8f to 0.28f, 0.78f to 1f),
            "sus4" to buildSegs(0.85f to 0.15f, 0.4f to 0f, 0.15f to 0.25f, 0.5f to 0.5f, 0.85f to 0.75f, 0.45f to 1f, 0.12f to 0.85f)
        ).minByOrNull { symmetricCloudDistance(pts, it.second) }
        return quick?.first ?: "-"
    }

    fun recognizeTensions(strokes: List<InkStroke>, density: Float): String {
        if (strokes.isEmpty()) return ""
        val groups = groupStrokesHorizontally(strokes, density)
        val out = StringBuilder()
        for (grp in groups) {
            if (isSharpGesture(grp)) { out.append("#"); continue }
            val allPts = grp.flatten(); if (allPts.isEmpty()) continue
            val minX = allPts.minOf { it.x }; val maxX = allPts.maxOf { it.x }
            val minY = allPts.minOf { it.y }; val maxY = allPts.maxOf { it.y }
            val w = (maxX - minX).coerceAtLeast(1f); val h = (maxY - minY).coerceAtLeast(1f)
            if (grp.size == 1 && h / w > 2.2f) { out.append("1"); continue }
            if (grp.size == 2 && isPlusGesture(grp[0], grp[1])) { out.append("+"); continue }
            val pts = normalizeMultiStroke(grp, 36)
            val best = tensionTemplates.minByOrNull { t ->
                var d = symmetricCloudDistance(pts, t.points)
                if (t.label == "7" && grp.size <= 2 && w / h > 0.35f) d -= 0.03f
                if (t.label == "b" && grp.size == 1 && h > w * 1.15f) d -= 0.03f
                d
            }
            best?.let { out.append(it.label) }
        }
        return out.toString()
    }

    private fun isSharpGesture(strokes: List<InkStroke>): Boolean {
        if (strokes.size !in 3..5) return false
        var horiz = 0; var vert = 0
        for (s in strokes) {
            val dx = abs(s.maxOf { it.x } - s.minOf { it.x })
            val dy = abs(s.maxOf { it.y } - s.minOf { it.y })
            when { dx > dy * 1.35f -> horiz++; dy > dx * 1.35f -> vert++ }
        }
        return horiz >= 2 && vert >= 2
    }

    private fun isPlusGesture(a: InkStroke, b: InkStroke): Boolean {
        val ax = a.maxOf { it.x } - a.minOf { it.x }; val ay = a.maxOf { it.y } - a.minOf { it.y }
        val bx = b.maxOf { it.x } - b.minOf { it.x }; val by = b.maxOf { it.y } - b.minOf { it.y }
        val aH = ax > ay * 1.4f; val aV = ay > ax * 1.4f
        val bH = bx > by * 1.4f; val bV = by > bx * 1.4f
        if (!((aH && bV) || (aV && bH))) return false
        val ac = Offset((a.minOf { it.x } + a.maxOf { it.x }) / 2f, (a.minOf { it.y } + a.maxOf { it.y }) / 2f)
        val bc = Offset((b.minOf { it.x } + b.maxOf { it.x }) / 2f, (b.minOf { it.y } + b.maxOf { it.y }) / 2f)
        val span = maxOf(ax, ay, bx, by).coerceAtLeast(1f)
        return hypot(ac.x - bc.x, ac.y - bc.y) < span * 0.45f
    }

    private fun isDiagonalSlash(s: InkStroke): Boolean {
        if (s.size < 2) return false
        val dx = abs(s.last().x - s.first().x); val dy = abs(s.last().y - s.first().y)
        return dx > 8f && dy > 8f && (dx / dy) in 0.35f..2.8f
    }

    private fun isClosedStroke(s: InkStroke, scale: Float): Boolean =
        s.size > 5 && hypot(s.first().x - s.last().x, s.first().y - s.last().y) < scale * 0.42f

    private fun spanAtY(norm: List<Offset>, y0: Float, y1: Float): Float {
        val band = norm.filter { it.y in y0..y1 }
        return if (band.isEmpty()) 0f else band.maxOf { it.x } - band.minOf { it.x }
    }

    private fun groupStrokesHorizontally(strokes: List<InkStroke>, density: Float): List<List<InkStroke>> {
        val sorted = strokes.sortedBy { s -> s.minOf { it.x } }
        val gapPx = 8f * density
        val groups = mutableListOf<MutableList<InkStroke>>()
        var curMaxX = Float.NEGATIVE_INFINITY
        for (s in sorted) {
            val sMinX = s.minOf { it.x }; val sMaxX = s.maxOf { it.x }
            if (groups.isEmpty() || sMinX > curMaxX + gapPx) {
                groups.add(mutableListOf(s)); curMaxX = sMaxX
            } else {
                groups.last().add(s); curMaxX = maxOf(curMaxX, sMaxX)
            }
        }
        return groups
    }

    private fun normalizeMultiStroke(strokes: List<InkStroke>, totalPoints: Int): List<Offset> {
        val valid = strokes.filter { it.size >= 2 }
        if (valid.isEmpty()) return emptyList()
        val lengths = valid.map { strokeLen(it) }
        val totalLen = lengths.sum().coerceAtLeast(1e-3f)
        val resampled = mutableListOf<Offset>()
        valid.forEachIndexed { idx, s ->
            val quota = ((lengths[idx] / totalLen) * totalPoints).roundToInt().coerceAtLeast(2)
            resampled.addAll(resample(s, quota))
        }
        val minX = resampled.minOf { it.x }; val maxX = resampled.maxOf { it.x }
        val minY = resampled.minOf { it.y }; val maxY = resampled.maxOf { it.y }
        val scale = maxOf(maxX - minX, maxY - minY).coerceAtLeast(1f)
        val cx = resampled.map { it.x }.average().toFloat()
        val cy = resampled.map { it.y }.average().toFloat()
        return resampled.map { Offset((it.x - cx) / scale, (it.y - cy) / scale) }
    }

    private fun strokeLen(pts: List<Offset>): Float {
        var len = 0f
        for (i in 1 until pts.size) len += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        return len
    }

    private fun resample(pts: List<Offset>, n: Int): List<Offset> {
        val totalLen = strokeLen(pts)
        if (totalLen < 1e-3f) return List(n) { pts.first() }
        val step = totalLen / (n - 1).coerceAtLeast(1)
        val out = mutableListOf(pts.first()); var acc = 0f; var i = 1; var prev = pts.first()
        while (i < pts.size && out.size < n) {
            val cur = pts[i]; val d = hypot(cur.x - prev.x, cur.y - prev.y)
            if (acc + d >= step) {
                val t = (step - acc) / d.coerceAtLeast(1e-4f)
                val np = Offset(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                out.add(np); prev = np; acc = 0f
            } else { acc += d; prev = cur; i++ }
        }
        while (out.size < n) out.add(pts.last()); return out
    }

    private fun symmetricCloudDistance(a: List<Offset>, b: List<Offset>): Float =
        (oneWayCloudDistance(a, b) + oneWayCloudDistance(b, a)) * 0.5f

    private fun oneWayCloudDistance(a: List<Offset>, b: List<Offset>): Float {
        if (a.isEmpty() || b.isEmpty()) return Float.MAX_VALUE
        var sum = 0f
        for (p in a) {
            var minD = Float.MAX_VALUE
            for (q in b) { val d = hypot(p.x - q.x, p.y - q.y); if (d < minD) minD = d }
            sum += minD
        }
        return sum / a.size
    }

    private fun buildSegs(vararg pts: Pair<Float, Float>): List<Offset> =
        normalizeMultiStroke(listOf(pts.map { Offset(it.first, it.second) }), 36)

    private fun makeMultiTemplate(label: String, vararg strokes: List<Pair<Float, Float>>): Template =
        Template(label, normalizeMultiStroke(strokes.map { s -> s.map { Offset(it.first, it.second) } }, 48))

    private fun buildRootTemplates() = listOf(
        makeMultiTemplate("A", listOf(0.5f to 0f, 0.05f to 1f), listOf(0.5f to 0f, 0.95f to 1f), listOf(0.2f to 0.62f, 0.8f to 0.62f)),
        makeMultiTemplate("A", listOf(0.05f to 1f, 0.5f to 0f, 0.95f to 1f), listOf(0.22f to 0.62f, 0.78f to 0.62f)),
        makeMultiTemplate("B", listOf(0.1f to 0f, 0.1f to 1f), listOf(0.1f to 0f, 0.72f to 0.08f, 0.78f to 0.28f, 0.65f to 0.48f, 0.1f to 0.5f, 0.78f to 0.55f, 0.88f to 0.78f, 0.75f to 0.96f, 0.1f to 1f)),
        makeMultiTemplate("B", listOf(0.1f to 0f, 0.1f to 1f, 0.75f to 0.95f, 0.85f to 0.72f, 0.68f to 0.5f, 0.1f to 0.5f, 0.7f to 0.45f, 0.76f to 0.2f, 0.68f to 0.03f, 0.1f to 0f)),
        makeMultiTemplate("C", listOf(0.88f to 0.18f, 0.52f to 0f, 0.15f to 0.22f, 0.08f to 0.52f, 0.18f to 0.82f, 0.55f to 1f, 0.90f to 0.82f)),
        makeMultiTemplate("D", listOf(0.12f to 0f, 0.12f to 1f), listOf(0.12f to 0f, 0.65f to 0.1f, 0.88f to 0.4f, 0.88f to 0.65f, 0.65f to 0.92f, 0.12f to 1f)),
        makeMultiTemplate("D", listOf(0.12f to 0f, 0.12f to 1f, 0.65f to 0.92f, 0.88f to 0.62f, 0.88f to 0.36f, 0.62f to 0.08f, 0.12f to 0f)),
        makeMultiTemplate("E", listOf(0.12f to 0f, 0.12f to 1f), listOf(0.12f to 0f, 0.88f to 0f), listOf(0.12f to 0.5f, 0.72f to 0.5f), listOf(0.12f to 1f, 0.88f to 1f)),
        makeMultiTemplate("E", listOf(0.88f to 0f, 0.12f to 0f, 0.12f to 1f, 0.88f to 1f), listOf(0.12f to 0.5f, 0.72f to 0.5f)),
        makeMultiTemplate("F", listOf(0.12f to 0f, 0.12f to 1f), listOf(0.12f to 0f, 0.88f to 0f), listOf(0.12f to 0.48f, 0.72f to 0.48f)),
        makeMultiTemplate("F", listOf(0.88f to 0f, 0.12f to 0f, 0.12f to 1f), listOf(0.12f to 0.48f, 0.72f to 0.48f)),
        makeMultiTemplate("G", listOf(0.85f to 0.16f, 0.50f to 0f, 0.15f to 0.22f, 0.08f to 0.52f, 0.18f to 0.82f, 0.55f to 1f, 0.88f to 0.82f, 0.88f to 0.54f, 0.52f to 0.54f)),
        makeMultiTemplate("G", listOf(0.85f to 0.18f, 0.48f to 0f, 0.12f to 0.28f, 0.12f to 0.78f, 0.52f to 1f, 0.88f to 0.78f, 0.88f to 0.52f), listOf(0.50f to 0.52f, 0.92f to 0.52f))
    )

    private fun buildTensionTemplates() = listOf(
        makeMultiTemplate("0", listOf(0.5f to 0f, 0.15f to 0.22f, 0.12f to 0.78f, 0.5f to 1f, 0.88f to 0.78f, 0.85f to 0.22f, 0.5f to 0f)),
        makeMultiTemplate("1", listOf(0.28f to 0.25f, 0.55f to 0f, 0.55f to 1f)),
        makeMultiTemplate("2", listOf(0.12f to 0.22f, 0.5f to 0f, 0.88f to 0.22f, 0.65f to 0.55f, 0.12f to 1f, 0.92f to 1f)),
        makeMultiTemplate("3", listOf(0.15f to 0.12f, 0.65f to 0f, 0.88f to 0.25f, 0.48f to 0.5f, 0.9f to 0.74f, 0.6f to 1f, 0.12f to 0.88f)),
        makeMultiTemplate("4", listOf(0.75f to 0f, 0.12f to 0.65f, 0.92f to 0.65f), listOf(0.75f to 0f, 0.75f to 1f)),
        makeMultiTemplate("4", listOf(0.18f to 0f, 0.18f to 0.55f, 0.90f to 0.55f), listOf(0.72f to 0f, 0.72f to 1f)),
        makeMultiTemplate("5", listOf(0.88f to 0f, 0.16f to 0f, 0.16f to 0.45f, 0.72f to 0.45f, 0.88f to 0.70f, 0.68f to 0.98f, 0.14f to 0.92f)),
        makeMultiTemplate("5", listOf(0.16f to 0f, 0.16f to 0.45f, 0.75f to 0.48f, 0.88f to 0.75f, 0.6f to 1f, 0.14f to 0.92f), listOf(0.16f to 0f, 0.88f to 0f)),
        makeMultiTemplate("6", listOf(0.75f to 0.04f, 0.25f to 0.35f, 0.14f to 0.78f, 0.50f to 1f, 0.86f to 0.78f, 0.58f to 0.50f, 0.16f to 0.68f)),
        makeMultiTemplate("7", listOf(0.1f to 0f, 0.92f to 0f, 0.32f to 1f)),
        makeMultiTemplate("7", listOf(0.1f to 0f, 0.92f to 0f, 0.32f to 1f), listOf(0.25f to 0.52f, 0.82f to 0.52f)),
        makeMultiTemplate("8", listOf(0.5f to 0f, 0.2f to 0.2f, 0.5f to 0.48f, 0.84f to 0.75f, 0.5f to 1f, 0.16f to 0.75f, 0.5f to 0.48f, 0.8f to 0.2f, 0.5f to 0f)),
        makeMultiTemplate("9", listOf(0.82f to 0.26f, 0.48f to 0f, 0.16f to 0.26f, 0.48f to 0.52f, 0.82f to 0.26f, 0.82f to 1f)),
        makeMultiTemplate("b", listOf(0.2f to 0f, 0.2f to 1f, 0.75f to 0.88f, 0.85f to 0.66f, 0.62f to 0.50f, 0.2f to 0.62f))
    )
}
