package com.tuapp.chords.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.ParsedMeasure

@Composable
fun MeasureCell(
    measure: ParsedMeasure,
    isFirstColumn: Boolean,
    isFirstMeasureOverall: Boolean,
    defaultBeats: Int,
    defaultBeatType: Int,
    slotCount: Int,
    transposeSemitones: Int,
    targetFifths: Int,
    annotations: List<MeasureAnnotationEntity>,
    isEditMode: Boolean,
    chordFont: FontFamily,
    chartBg: Color,
    chartInk: Color,
    chartMuted: Color,
    accentColor: Color,
    onSlotClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val transposedChords = remember(measure.chords, transposeSemitones, targetFifths) {
        measure.chords.map { timed ->
            ChordTransposer.transposeChord(timed.chord, transposeSemitones, targetFifths)
        }
    }
    val shownTimeSig = measure.timeSignatureChange
        ?: if (isFirstMeasureOverall) (defaultBeats to defaultBeatType) else null
    val showAnnStrip = annotations.isNotEmpty() || isEditMode

    Box(modifier = modifier.defaultMinSize(minHeight = if (showAnnStrip) 96.dp else 68.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topY = if (showAnnStrip) 46.dp.toPx() else 18.dp.toPx()
            val bottomY = size.height - 4.dp.toPx()
            val midY = (topY + bottomY) / 2f
            val barColor = chartInk.copy(alpha = 0.88f)
            val thickW = 2.8.dp.toPx()
            val thinW = 1.2.dp.toPx()
            val dotR = 2.0.dp.toPx()
            val dotDY = 5.2.dp.toPx()

            when {
                measure.repeatStart -> {
                    drawLine(barColor, Offset(2.dp.toPx(), topY), Offset(2.dp.toPx(), bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(6.dp.toPx(), topY), Offset(6.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(10.5.dp.toPx(), midY - dotDY))
                    drawCircle(barColor, radius = dotR, center = Offset(10.5.dp.toPx(), midY + dotDY))
                }
                measure.doubleBarStart -> {
                    drawLine(barColor, Offset(1.5.dp.toPx(), topY), Offset(1.5.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(5.dp.toPx(), topY), Offset(5.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                isFirstColumn -> {
                    drawLine(barColor, Offset(1.5.dp.toPx(), topY), Offset(1.5.dp.toPx(), bottomY), strokeWidth = thinW)
                }
            }

            val rx = size.width - 1.5.dp.toPx()
            when {
                measure.repeatEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(rx - 4.dp.toPx(), topY), Offset(rx - 4.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(rx - 8.5.dp.toPx(), midY - dotDY))
                    drawCircle(barColor, radius = dotR, center = Offset(rx - 8.5.dp.toPx(), midY + dotDY))
                }
                measure.finalBarEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(rx - 4.dp.toPx(), topY), Offset(rx - 4.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                measure.doubleBarEnd -> {
                    drawLine(barColor, Offset(rx - 3.5.dp.toPx(), topY), Offset(rx - 3.5.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thinW)
                }
                else -> drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thinW)
            }

            if (measure.endingNumber != null) {
                drawLine(barColor, Offset(1.5.dp.toPx(), topY - 3.dp.toPx()), Offset(1.5.dp.toPx(), topY + 6.dp.toPx()), strokeWidth = thinW)
                drawLine(barColor, Offset(1.5.dp.toPx(), topY - 3.dp.toPx()), Offset(size.width * 0.7f, topY - 3.dp.toPx()), strokeWidth = thinW)
            }
        }

        val leftPad = when {
            measure.repeatStart -> 15.dp
            measure.doubleBarStart -> 9.dp
            else -> 6.dp
        }
        val rightPad = if (measure.repeatEnd) 14.dp else 6.dp

        Column(
            modifier = Modifier.fillMaxSize().padding(start = leftPad, end = rightPad, bottom = 4.dp)
        ) {
            // 1. Etiquetas superiores ([A], 1., Segno, Coda...)
            Row(
                modifier = Modifier.fillMaxWidth().height(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (measure.rehearsalMark != null) {
                    Box(modifier = Modifier.background(chartInk, RoundedCornerShape(2.dp)).padding(horizontal = 4.dp)) {
                        Text(measure.rehearsalMark, color = chartBg, fontFamily = chordFont, fontSize = 11.sp, fontWeight = FontWeight.Bold, lineHeight = 12.sp)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                if (measure.endingNumber != null) {
                    Text("${measure.endingNumber}.", color = chartInk, fontFamily = chordFont, fontSize = 11.sp, fontWeight = FontWeight.Bold, lineHeight = 12.sp)
                    Spacer(Modifier.width(4.dp))
                }
                if (measure.staffText != null) {
                    Text(measure.staffText, color = accentColor, fontFamily = chordFont, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, lineHeight = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // 2. Anotaciones musicales ENCIMA de los acordes (3, 4, 6, 8, 9, 12...)
            if (showAnnStrip) {
                val safeSlots = slotCount.coerceIn(2, 12)
                val symSize = when {
                    safeSlots >= 9 -> 15.sp
                    safeSlots >= 6 -> 18.sp
                    else -> 21.sp
                }
                Box(modifier = Modifier.fillMaxWidth().height(28.dp)) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        for (slot in 0 until safeSlots) {
                            val ann = annotations.find { it.slotIndex == slot }
                            Box(
                                modifier = Modifier.weight(1f).fillMaxHeight().then(
                                    if (isEditMode) {
                                        Modifier.padding(0.5.dp).background(accentColor.copy(alpha = 0.16f), RoundedCornerShape(3.dp)).clickable { onSlotClick(slot) }
                                    } else Modifier
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (ann != null) {
                                    val dot = if (ann.hasDot) "\uE1E7" else ""
                                    Text("${ann.symbolType.smuflChar}$dot", fontFamily = BravuraFontFamily, fontSize = symSize, color = accentColor, maxLines = 1)
                                }
                            }
                        }
                    }

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val slotWidth = size.width / safeSlots.toFloat()
                        annotations.filter { it.hasTieToNext && it.slotIndex < safeSlots }.forEach { ann ->
                            val startX = (ann.slotIndex + 0.55f) * slotWidth
                            val endX = ((ann.slotIndex + 1.45f) * slotWidth).coerceAtMost(size.width)
                            val y = size.height * 0.85f
                            val path = Path().apply {
                                moveTo(startX, y)
                                quadraticTo((startX + endX) / 2f, y + 8.dp.toPx(), endX, y)
                            }
                            drawPath(path = path, color = accentColor, style = Stroke(width = 1.6.dp.toPx()))
                        }
                    }
                }
            }

            // 3. Compás + Acordes
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (shownTimeSig != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 6.dp)) {
                        Text("${shownTimeSig.first}", color = chartInk, fontFamily = chordFont, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 14.sp)
                        Text("${shownTimeSig.second}", color = chartInk, fontFamily = chordFont, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 14.sp)
                    }
                }

                if (measure.isMeasureRepeat || transposedChords.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("%", fontFamily = chordFont, fontSize = 20.sp, color = chartMuted, fontWeight = FontWeight.Bold)
                    }
                } else {
                    val count = transposedChords.size
                    val rootSize = when { count >= 3 -> 16.sp; count == 2 -> 20.sp; else -> 24.sp }
                    val qualSize = when { count >= 3 -> 11.sp; count == 2 -> 13.sp; else -> 15.sp }
                    val bassSize = when { count >= 3 -> 10.sp; count == 2 -> 12.sp; else -> 14.sp }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (count == 1) Arrangement.Start else Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        transposedChords.forEach { chordText ->
                            val (root, qual, bass) = splitChordParts(chordText)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(fontFamily = chordFont, fontSize = rootSize, fontWeight = FontWeight.Bold, color = chartInk)) { append(root) }
                                        if (qual.isNotEmpty()) {
                                            withStyle(SpanStyle(fontFamily = chordFont, fontSize = qualSize, fontWeight = FontWeight.Normal, color = chartInk, baselineShift = BaselineShift(-0.06f))) { append(qual) }
                                        }
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (bass != null) {
                                    Text("/$bass", fontFamily = chordFont, fontSize = bassSize, color = chartInk, fontWeight = FontWeight.Normal, lineHeight = bassSize)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun splitChordParts(chordText: String): Triple<String, String, String?> {
    val slashParts = chordText.split("/", limit = 2)
    val mainPart = slashParts[0]
    val bassPart = slashParts.getOrNull(1)
    val match = Regex("^([A-G][#b]?)(.*)$").find(mainPart)
    return if (match != null) Triple(match.groupValues[1], match.groupValues[2], bassPart) else Triple(mainPart, "", bassPart)
}
