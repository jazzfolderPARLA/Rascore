package com.tuapp.chords.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
    cursor: EditorCursor,
    canUndo: Boolean,
    onExitHandwriting: () -> Unit,
    onUndo: () -> Unit,
    onMoveCursor: (Int) -> Unit,
    onCommitChord: (ChordSymbol?) -> Unit,
    onSetTensionDirectly: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val orange = Color(0xFFE66000)
    val panelBg = Color(0xFF16161D)
    val zoneBg = Color(0xFF22222D)
    val btnBg = Color(0xFF2D2D3A)

    val rootStrokes = remember(cursor) { mutableStateListOf<InkStroke>() }
    val qualStrokes = remember(cursor) { mutableStateListOf<InkStroke>() }
    val tensStrokes = remember(cursor) { mutableStateListOf<InkStroke>() }

    var overrideTension by remember(cursor) { mutableStateOf<String?>(null) }
    var showTensionSheet by remember { mutableStateOf(false) }

    val recognizedRoot = remember(rootStrokes.size) { ChordStrokeRecognizer.recognizeRoot(rootStrokes) }
    val recognizedQual = remember(qualStrokes.size) { ChordStrokeRecognizer.recognizeQuality(qualStrokes) }
    val recognizedTens = remember(tensStrokes.size, overrideTension) {
        overrideTension ?: ChordStrokeRecognizer.recognizeTensions(tensStrokes)
    }

    val combinedChord = remember(recognizedRoot, recognizedQual, recognizedTens) {
        recognizedRoot?.let { (step, alter) ->
            val q = buildString {
                if (recognizedQual.isNotBlank()) append(recognizedQual)
                if (recognizedTens.isNotBlank()) append(recognizedTens)
            }
            ChordSymbol(step, alter, q)
        }
    }

    fun clearAllInk() {
        rootStrokes.clear(); qualStrokes.clear(); tensStrokes.clear(); overrideTension = null
    }

    Surface(
        color = panelBg,
        contentColor = Color.White,
        shadowElevation = 14.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Margen izquierdo: salir, deshacer, anterior, siguiente, tensiones, borrar, aceptar
            Column(
                modifier = Modifier.width(74.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                PadSideButton("Salir", Icons.Default.Close, Color(0xFF4A2525), Modifier.weight(1f)) { onExitHandwriting() }
                PadSideButton("Desh.", Icons.AutoMirrored.Filled.Undo, if (canUndo) btnBg else btnBg.copy(alpha = 0.4f), Modifier.weight(1f), enabled = canUndo) { onUndo() }
                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearAllInk(); onMoveCursor(-1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Anterior", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { clearAllInk(); onMoveCursor(1) }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Siguiente", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(btnBg).clickable { showTensionSheet = true },
                    contentAlignment = Alignment.Center
                ) { Text("Tens. ▾", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                PadSideButton("Borrar", Icons.Default.Delete, btnBg, Modifier.weight(1f)) { clearAllInk() }
                PadSideButton("Poner", Icons.Default.Check, orange, Modifier.weight(1.1f)) {
                    if (combinedChord != null) {
                        onCommitChord(combinedChord)
                        clearAllInk()
                        onMoveCursor(1)
                    }
                }
            }

            // Área derecha: vista previa + 3 zonas de escritura (Izquierda: Raíz | Abajo-Dcha: Tipo | Arriba-Dcha: Tensiones)
            Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Surface(color = zoneBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val previewText = combinedChord?.let { ChordTransposer.formatChordText(it, true) } ?: "Escribe acorde a mano..."
                    Text(
                        text = "C.${cursor.measureIndex + 1} • P.${cursor.beatSlot + 1}   →   $previewText",
                        fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (combinedChord != null) Color(0xFFFFD54F) else Color(0xFFA8A8B2),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    // Zona 1 (Izquierda): Raíz (C, Eb, D#)
                    InkZoneCanvas(
                        label = "Raíz (C, Eb, D#)",
                        recognizedHint = recognizedRoot?.let { "${it.first}${ChordTransposer.alterText(it.second, true)}" }.orEmpty(),
                        strokes = rootStrokes,
                        bgColor = zoneBg,
                        borderColor = orange.copy(alpha = 0.55f),
                        modifier = Modifier.weight(0.45f).fillMaxHeight()
                    )

                    // Columna Derecha dividida en Superior (Tensiones) e Inferior (Tipo)
                    Column(modifier = Modifier.weight(0.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        InkZoneCanvas(
                            label = "Tensiones (7, 9, #11)",
                            recognizedHint = recognizedTens,
                            strokes = tensStrokes,
                            bgColor = zoneBg,
                            borderColor = Color(0xFF64B5F6).copy(alpha = 0.45f),
                            modifier = Modifier.weight(0.48f).fillMaxWidth()
                        )
                        InkZoneCanvas(
                            label = "Tipo (M, -, o, ø, +, sus)",
                            recognizedHint = recognizedQual,
                            strokes = qualStrokes,
                            bgColor = zoneBg,
                            borderColor = Color(0xFFFFD54F).copy(alpha = 0.45f),
                            modifier = Modifier.weight(0.52f).fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showTensionSheet) {
        ModalBottomSheet(onDismissRequest = { showTensionSheet = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Elegir tensión / calidad", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IRealTensionOptions.chunked(5).forEach { rowT ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        rowT.forEach { q ->
                            OutlinedButton(
                                onClick = {
                                    if (combinedChord != null) {
                                        onCommitChord(combinedChord.copy(qualityText = q))
                                        clearAllInk()
                                    } else {
                                        overrideTension = q
                                        onSetTensionDirectly(q)
                                    }
                                    showTensionSheet = false
                                },
                                modifier = Modifier.weight(1f).height(40.dp), contentPadding = PaddingValues(horizontal = 2.dp)
                            ) { Text(q, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
    Box(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg).clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(15.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
private fun InkZoneCanvas(
    label: String,
    recognizedHint: String,
    strokes: MutableList<InkStroke>,
    bgColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    val activePoints = remember { mutableStateListOf<Offset>() }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.2.dp, borderColor, RoundedCornerShape(10.dp))
            .pointerInput(strokes) {
                detectDragGestures(
                    onDragStart = { offset -> activePoints.clear(); activePoints.add(offset) },
                    onDrag = { change, _ -> change.consume(); activePoints.add(change.position) },
                    onDragEnd = {
                        if (activePoints.isNotEmpty()) {
                            strokes.add(activePoints.toList())
                            activePoints.clear()
                        }
                    },
                    onDragCancel = { activePoints.clear() }
                )
            }
    ) {
        Text(label, fontSize = 9.5.sp, color = Color(0xFF9090A0), modifier = Modifier.align(Alignment.TopStart).padding(6.dp))
        if (recognizedHint.isNotBlank()) {
            Text(recognizedHint, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD54F), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Canvas(Modifier.fillMaxSize()) {
            val inkStyle = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun drawStroke(pts: List<Offset>) {
                if (pts.size < 2) {
                    pts.firstOrNull()?.let { drawCircle(Color.White, 2.5.dp.toPx(), it) }
                    return
                }
                val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                }
                drawPath(path, Color.White, style = inkStyle)
            }
            strokes.forEach { drawStroke(it) }
            if (activePoints.isNotEmpty()) drawStroke(activePoints)
        }
    }
}

private object ChordStrokeRecognizer {

    private data class Template(val label: String, val points: List<Offset>)

    private val rootTemplates: List<Template> by lazy { buildRootTemplates() }
    private val tensionTemplates: List<Template> by lazy { buildTensionTemplates() }

    fun recognizeRoot(strokes: List<InkStroke>): Pair<String, Int>? {
        if (strokes.isEmpty()) return null
        val groups = groupStrokesHorizontally(strokes)
        val mainLabel = matchBestTemplate(groups.first(), rootTemplates) ?: return null
        val step = mainLabel.firstOrNull()?.toString() ?: return null
        var alter = 0
        if (groups.size >= 2) {
            val accStrokes = groups[1]
            alter = recognizeAccidental(accStrokes)
        }
        return step to alter
    }

    fun recognizeQuality(strokes: List<InkStroke>): String {
        if (strokes.isEmpty()) return ""
        val allPts = strokes.flatten()
        if (allPts.isEmpty()) return ""
        val minX = allPts.minOf { it.x }; val maxX = allPts.maxOf { it.x }
        val minY = allPts.minOf { it.y }; val maxY = allPts.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(1f)
        val h = (maxY - minY).coerceAtLeast(1f)

        if (strokes.size == 1 && w / h > 2.2f) return "-"
        if (strokes.size == 2) {
            val s0 = strokes[0]; val s1 = strokes[1]
            val l0 = (s0.maxOf { it.x } - s0.minOf { it.x }) > (s0.maxOf { it.y } - s0.minOf { it.y }) * 1.5f
            val l1 = (s1.maxOf { it.y } - s1.minOf { it.y }) > (s1.maxOf { it.x } - s1.minOf { it.x }) * 1.5f
            val l0v = (s0.maxOf { it.y } - s0.minOf { it.y }) > (s0.maxOf { it.x } - s0.minOf { it.x }) * 1.5f
            val l1h = (s1.maxOf { it.x } - s1.minOf { it.x }) > (s1.maxOf { it.y } - s1.minOf { it.y }) * 1.5f
            if ((l0 && l1) || (l0v && l1h)) return "+"
            // ø = círculo + barra inclinada
            return "ø"
        }
        val first = strokes.first()
        val closed = first.size > 6 && hypot(first.first().x - first.last().x, first.first().y - first.last().y) < maxOf(w, h) * 0.45f
        if (closed) {
            // Distinguir triángulo Δ (fondo plano ancho) vs círculo o
            val bottomPts = first.filter { it.y > minY + h * 0.72f }
            val bottomSpan = if (bottomPts.isNotEmpty()) (bottomPts.maxOf { it.x } - bottomPts.minOf { it.x }) / w else 0f
            return if (bottomSpan > 0.65f) "Δ" else "o"
        }
        if (strokes.size >= 3) return "sus4"
        return "-"
    }

    fun recognizeTensions(strokes: List<InkStroke>): String {
        if (strokes.isEmpty()) return ""
        val groups = groupStrokesHorizontally(strokes)
        val out = StringBuilder()
        for (grp in groups) {
            val allPts = grp.flatten()
            val w = (allPts.maxOf { it.x } - allPts.minOf { it.x }).coerceAtLeast(1f)
            val h = (allPts.maxOf { it.y } - allPts.minOf { it.y }).coerceAtLeast(1f)
            if (grp.size == 1 && h / w > 2.8f) { out.append("1"); continue }
            if (grp.size >= 3) { out.append("#"); continue }
            val lbl = matchBestTemplate(grp, tensionTemplates)
            if (lbl != null) out.append(lbl)
        }
        return out.toString()
    }

    private fun recognizeAccidental(strokes: List<InkStroke>): Int {
        if (strokes.size >= 3) return 1 // '#'
        val pts = strokes.flatten()
        if (pts.isEmpty()) return 0
        val w = (pts.maxOf { it.x } - pts.minOf { it.x }).coerceAtLeast(1f)
        val h = (pts.maxOf { it.y } - pts.minOf { it.y }).coerceAtLeast(1f)
        return if (strokes.size >= 2 && w / h > 0.55f) 1 else -1
    }

    private fun groupStrokesHorizontally(strokes: List<InkStroke>): List<List<InkStroke>> {
        val sorted = strokes.sortedBy { s -> s.minOf { it.x } }
        val groups = mutableListOf<MutableList<InkStroke>>()
        var curMaxX = Float.NEGATIVE_INFINITY
        for (s in sorted) {
            val sMinX = s.minOf { it.x }; val sMaxX = s.maxOf { it.x }
            if (groups.isEmpty() || sMinX > curMaxX + 14f) {
                groups.add(mutableListOf(s))
                curMaxX = sMaxX
            } else {
                groups.last().add(s)
                curMaxX = maxOf(curMaxX, sMaxX)
            }
        }
        return groups
    }

    private fun matchBestTemplate(strokes: List<InkStroke>, templates: List<Template>): String? {
        val pts = normalizeCloud(strokes.flatten(), 32)
        if (pts.isEmpty()) return null
        var bestLabel: String? = null
        var bestDist = Float.MAX_VALUE
        for (t in templates) {
            val d = cloudDistance(pts, t.points)
            if (d < bestDist) { bestDist = d; bestLabel = t.label }
        }
        return bestLabel
    }

    private fun normalizeCloud(raw: List<Offset>, n: Int): List<Offset> {
        if (raw.size < 2) return emptyList()
        val resampled = resample(raw, n)
        val minX = resampled.minOf { it.x }; val maxX = resampled.maxOf { it.x }
        val minY = resampled.minOf { it.y }; val maxY = resampled.maxOf { it.y }
        val scale = maxOf(maxX - minX, maxY - minY).coerceAtLeast(1f)
        return resampled.map { Offset((it.x - minX) / scale, (it.y - minY) / scale) }
    }

    private fun resample(pts: List<Offset>, n: Int): List<Offset> {
        var totalLen = 0f
        for (i in 1 until pts.size) totalLen += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        if (totalLen < 1e-3f) return List(n) { pts.first() }
        val step = totalLen / (n - 1)
        val out = mutableListOf(pts.first())
        var acc = 0f
        var i = 1
        var prev = pts.first()
        while (i < pts.size && out.size < n) {
            val cur = pts[i]
            val d = hypot(cur.x - prev.x, cur.y - prev.y)
            if (acc + d >= step) {
                val t = (step - acc) / d.coerceAtLeast(1e-4f)
                val nx = prev.x + t * (cur.x - prev.x); val ny = prev.y + t * (cur.y - prev.y)
                val np = Offset(nx, ny); out.add(np); prev = np; acc = 0f
            } else {
                acc += d; prev = cur; i++
            }
        }
        while (out.size < n) out.add(pts.last())
        return out
    }

    private fun cloudDistance(a: List<Offset>, b: List<Offset>): Float {
        var sum = 0f
        val used = BooleanArray(b.size)
        for (p in a) {
            var minD = Float.MAX_VALUE; var bestIdx = 0
            for (j in b.indices) {
                if (!used[j]) {
                    val d = hypot(p.x - b[j].x, p.y - b[j].y)
                    if (d < minD) { minD = d; bestIdx = j }
                }
            }
            used[bestIdx] = true
            sum += minD
        }
        return sum / a.size
    }

    private fun makeTemplate(label: String, vararg segs: Pair<Float, Float>): Template {
        val raw = segs.map { Offset(it.first, it.second) }
        return Template(label, normalizeCloud(raw, 32))
    }

    private fun buildRootTemplates() = listOf(
        makeTemplate("A", 0.5f to 0f, 0f to 1f, 0.5f to 0f, 1f to 1f, 0.2f to 0.6f, 0.8f to 0.6f),
        makeTemplate("B", 0f to 0f, 0f to 1f, 0f to 0f, 0.8f to 0.1f, 0.8f to 0.4f, 0f to 0.5f, 0.85f to 0.65f, 0.85f to 0.9f, 0f to 1f),
        makeTemplate("C", 0.9f to 0.15f, 0.4f to 0f, 0f to 0.35f, 0f to 0.7f, 0.4f to 1f, 0.9f to 0.85f),
        makeTemplate("D", 0f to 0f, 0f to 1f, 0f to 0f, 0.8f to 0.2f, 0.9f to 0.5f, 0.8f to 0.8f, 0f to 1f),
        makeTemplate("E", 0.9f to 0f, 0f to 0f, 0f to 1f, 0.9f to 1f, 0f to 0.5f, 0.7f to 0.5f),
        makeTemplate("F", 0.9f to 0f, 0f to 0f, 0f to 1f, 0f to 0.5f, 0.7f to 0.5f),
        makeTemplate("G", 0.9f to 0.15f, 0.4f to 0f, 0f to 0.35f, 0f to 0.75f, 0.45f to 1f, 0.95f to 0.8f, 0.95f to 0.55f, 0.55f to 0.55f)
    )

    private fun buildTensionTemplates() = listOf(
        makeTemplate("2", 0.1f to 0.2f, 0.5f to 0f, 0.9f to 0.25f, 0.1f to 1f, 0.95f to 1f),
        makeTemplate("3", 0.1f to 0.1f, 0.85f to 0.15f, 0.45f to 0.5f, 0.9f to 0.75f, 0.5f to 1f, 0.1f to 0.85f),
        makeTemplate("4", 0.75f to 0f, 0.1f to 0.65f, 0.95f to 0.65f, 0.75f to 0f, 0.75f to 1f),
        makeTemplate("5", 0.9f to 0f, 0.1f to 0f, 0.1f to 0.45f, 0.85f to 0.55f, 0.85f to 0.9f, 0.1f to 0.95f),
        makeTemplate("6", 0.8f to 0.05f, 0.25f to 0.3f, 0.1f to 0.75f, 0.5f to 1f, 0.9f to 0.75f, 0.5f to 0.5f, 0.1f to 0.75f),
        makeTemplate("7", 0.05f to 0f, 0.95f to 0f, 0.35f to 1f),
        makeTemplate("9", 0.85f to 0.25f, 0.45f to 0f, 0.1f to 0.25f, 0.45f to 0.55f, 0.85f to 0.25f, 0.85f to 1f),
        makeTemplate("b", 0.2f to 0f, 0.2f to 1f, 0.8f to 0.75f, 0.5f to 0.5f, 0.2f to 0.75f)
    )
}
