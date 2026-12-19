package com.tuapp.chords.ui

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.TextUnit
import androidx.core.content.res.ResourcesCompat
import com.tuapp.chords.R
import com.tuapp.chords.data.MusicSymbolType

@Composable
fun RhythmGlyph(
    symbol: MusicSymbolType,
    color: Color,
    fontSize: TextUnit,
    hasDot: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bravuraTf = remember {
        ResourcesCompat.getFont(context, R.font.bravura_text) ?: Typeface.DEFAULT
    }

    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            ChordRenderer.drawRhythmSymbol(
                canvas = canvas.nativeCanvas,
                symbol = symbol,
                hasDot = hasDot,
                boxLeft = 0f,
                boxTop = 0f,
                boxWidth = size.width,
                boxHeight = size.height,
                bravuraTypeface = bravuraTf,
                color = color.toArgb()
            )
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
