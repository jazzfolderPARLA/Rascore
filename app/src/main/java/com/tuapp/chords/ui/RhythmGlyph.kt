package com.tuapp.chords.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.tuapp.chords.data.MusicSymbolType

@Composable
fun RhythmGlyph(
    symbol: MusicSymbolType,
    color: Color,
    fontSize: TextUnit,
    hasDot: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (symbol == MusicSymbolType.TWO_EIGHTH_NOTES || symbol == MusicSymbolType.TWO_SIXTEENTH_NOTES) {
        val isSixteenth = symbol == MusicSymbolType.TWO_SIXTEENTH_NOTES
        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            val cx1 = w * 0.28f
            val cx2 = w * 0.68f
            val cy = h * 0.74f
            val rx = (w * 0.14f).coerceIn(2.2.dp.toPx(), 4.5.dp.toPx())
            val ry = (h * 0.12f).coerceIn(1.7.dp.toPx(), 3.2.dp.toPx())
            val stemX1 = cx1 + rx * 0.85f
            val stemX2 = cx2 + rx * 0.85f
            val topY = h * 0.16f
            val stemW = 1.2.dp.toPx()
            val beamW = 2.4.dp.toPx()

            rotate(-18f, pivot = Offset(cx1, cy)) { drawOval(color, Offset(cx1 - rx, cy - ry), Size(rx * 2, ry * 2)) }
            rotate(-18f, pivot = Offset(cx2, cy)) { drawOval(color, Offset(cx2 - rx, cy - ry), Size(rx * 2, ry * 2)) }
            drawLine(color, Offset(stemX1, cy), Offset(stemX1, topY), strokeWidth = stemW)
            drawLine(color, Offset(stemX2, cy), Offset(stemX2, topY), strokeWidth = stemW)
            drawLine(color, Offset(stemX1 - stemW / 2, topY + beamW / 2), Offset(stemX2 + stemW / 2, topY + beamW / 2), strokeWidth = beamW)
            if (isSixteenth) {
                val beam2Y = topY + beamW * 1.95f
                drawLine(color, Offset(stemX1 - stemW / 2, beam2Y), Offset(stemX2 + stemW / 2, beam2Y), strokeWidth = beamW)
            }
            if (hasDot) drawCircle(color, radius = 1.5.dp.toPx(), center = Offset(cx2 + rx + 3.dp.toPx(), cy))
        }
    } else {
        val dot = if (hasDot) "\uE1E7" else ""
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("${symbol.smuflChar}$dot", fontFamily = BravuraFontFamily, fontSize = fontSize, color = color, maxLines = 1)
        }
    }
}

fun splitChordParts(chordText: String): Triple<String, String, String?> {
    val slashParts = chordText.split("/", limit = 2)
    val mainPart = slashParts[0]
    val bassPart = slashParts.getOrNull(1)
    val match = Regex("^([A-G][#b]?)(.*)$").find(mainPart)
    return if (match != null) Triple(match.groupValues[1], match.groupValues[2], bassPart) else Triple(mainPart, "", bassPart)
}
