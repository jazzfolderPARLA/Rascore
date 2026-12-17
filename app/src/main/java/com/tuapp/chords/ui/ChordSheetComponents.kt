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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.MeasureRepeatMode
import com.tuapp.chords.parser.ParsedMeasure

@Composable
fun MeasureCell(
    measure: ParsedMeasure,
    isFirstColumn: Boolean,
    isFirstMeasureOverall: Boolean,
    defaultBeats: Int,
    defaultBeatType: Int,
    slotCount: Int,
    reserveAnnSpace: Boolean,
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
    val isTwoDigitTs = (shownTimeSig?.first ?: 0) >= 10 || (shownTimeSig?.second ?: 0) >= 10

    val cellModifier = if (measure.repeatMode == MeasureRepeatMode.TWO_BAR_SECOND) {
        modifier.zIndex(1f)
    } else modifier

    Box(modifier = cellModifier.defaultMinSize(minHeight = if (reserveAnnSpace) 110.dp else 82.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topY = if (reserveAnnSpace) 46.dp.toPx() else 18.dp.toPx()
            val bottomY = size.height - 4.dp.toPx()
            val midY = (topY + bottomY) / 2f
            val barColor = chartInk.copy(alpha = 0.92f)
            val thickW = 3.0.dp.toPx()
            val thinW = 1.3.dp.toPx()
            val dotR = 2.4.dp.toPx()
            val dotDY = 6.0.dp.toPx()

            val repeatStartX = when {
                shownTimeSig != null && isTwoDigitTs -> 24.dp.toPx()
                shownTimeSig != null -> 19.dp.toPx()
                else -> 2.dp.toPx()
            }
            when {
                measure.repeatStart -> {
                    drawLine(barColor, Offset(repeatStartX, topY), Offset(repeatStartX, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(repeatStartX + 4.5.dp.toPx(), topY), Offset(repeatStartX + 4.5.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(repeatStartX + 9.5.dp.toPx(), midY - dotDY))
                    drawCircle(barColor, radius = dotR, center = Offset(repeatStartX + 9.5.dp.toPx(), midY + dotDY))
                }
                measure.doubleBarStart -> {
                    drawLine(barColor, Offset(repeatStartX, topY), Offset(repeatStartX, bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(repeatStartX + 3.8.dp.toPx(), topY), Offset(repeatStartX + 3.8.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                isFirstColumn -> {
                    drawLine(barColor, Offset(1.5.dp.toPx(), topY), Offset(1.5.dp.toPx(), bottomY), strokeWidth = thinW)
                }
            }

            val rx = size.width - 1.8.dp.toPx()
            when {
                measure.repeatEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(rx - 4.5.dp.toPx(), topY), Offset(rx - 4.5.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(rx - 9.5.dp.toPx(), midY - dotDY))
                    drawCircle(barColor, radius = dotR, center = Offset(rx - 9.5.dp.toPx(), midY + dotDY))
                }
                measure.finalBarEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(rx - 4.5.dp.toPx(), topY), Offset(rx - 4.5.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                measure.doubleBarEnd -> {
                    drawLine(barColor, Offset(rx - 3.8.dp.toPx(), topY), Offset(rx - 3.8.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thinW)
                }
                else -> drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thinW)
            }

            if (measure.endingNumber != null) {
                drawLine(barColor, Offset(1.5.dp.toPx(), topY - 3.dp.toPx()), Offset(1.5.dp.toPx(), topY + 6.dp.toPx()), strokeWidth = thinW)
                drawLine(barColor, Offset(1.5.dp.toPx(), topY - 3.dp.toPx()), Offset(size.width * 0.7f, topY - 3.dp.toPx()), strokeWidth = thinW)
            }

            val slashW = 2.2.dp.toPx()
            when (measure.repeatMode) {
                MeasureRepeatMode.ONE_BAR -> {
                    val cx = size.width / 2f
                    drawLine(barColor, Offset(cx - 5.5.dp.toPx(), midY + 7.dp.toPx()), Offset(cx + 5.5.dp.toPx(), midY - 7.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawCircle(barColor, radius = 2.1.dp.toPx(), center = Offset(cx - 5.5.dp.toPx(), midY - 3.5.dp.toPx()))
                    drawCircle(barColor, radius = 2.1.dp.toPx(), center = Offset(cx + 5.5.dp.toPx(), midY + 3.5.dp.toPx()))
                }
                MeasureRepeatMode.TWO_BAR_SECOND -> {
                    val cx = if (isFirstColumn) size.width * 0.5f else 0f
                    drawLine(barColor, Offset(cx - 7.dp.toPx(), midY + 8.dp.toPx()), Offset(cx + 1.dp.toPx(), midY - 8.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawLine(barColor, Offset(cx - 1.dp.toPx(), midY + 8.dp.toPx()), Offset(cx + 7.dp.toPx(), midY - 8.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawCircle(barColor, radius = 2.1.dp.toPx(), center = Offset(cx - 7.5.dp.toPx(), midY - 3.dp.toPx()))
                    drawCircle(barColor, radius = 2.1.dp.toPx(), center = Offset(cx + 7.5.dp.toPx(), midY + 3.dp.toPx()))
                }
                else -> {}
            }
        }

        val leftPad = when {
            shownTimeSig != null -> 4.dp
            measure.repeatStart -> 17.dp
            measure.doubleBarStart -> 10.dp
            else -> 6.dp
        }
        val rightPad = if (measure.repeatEnd) 15.dp else 6.dp

        Column(
            modifier = Modifier.fillMaxSize().padding(start = leftPad, end = rightPad, bottom = 4.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth().height(16.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    if (measure.staffText.contains("𝄋")) {
                        Text("\uE047", color = chartInk, fontFamily = BravuraFontFamily, fontSize = 14.sp, lineHeight = 14.sp)
                        val cleanExtra = measure.staffText.replace("𝄋", "").trim()
                        if (cleanExtra.isNotEmpty()) {
                            Spacer(Modifier.width(3.dp))
                            Text(cleanExtra, color = accentColor, fontFamily = chordFont, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Text(measure.staffText, color = accentColor, fontFamily = chordFont, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, lineHeight = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (reserveAnnSpace) {
                val safeSlots = slotCount.coerceIn(2, 12)
                val symSize = when { safeSlots >= 9 -> 15.sp; safeSlots >= 6 -> 18.sp; else -> 21.sp }
                Box(modifier = Modifier.fillMaxWidth().height(28.dp)) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        for (slot in 0 until safeSlots) {
                            val ann = annotations.find { it.slotIndex == slot }
                            Box(
                                modifier = Modifier.weight(1f).fillMaxHeight().then(
                                    if (isEditMode) Modifier.padding(0.5.dp).background(accentColor.copy(alpha = 0.16f), RoundedCornerShape(3.dp)).clickable { onSlotClick(slot) } else Modifier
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
                            val path = Path().apply { moveTo(startX, y); quadraticTo((startX + endX) / 2f, y + 8.dp.toPx(), endX, y) }
                            drawPath(path = path, color = accentColor, style = Stroke(width = 1.6.dp.toPx()))
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (shownTimeSig != null) {
                    val tsRightPad = when { measure.repeatStart -> 22.dp; measure.doubleBarStart -> 13.dp; else -> 6.dp }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = tsRightPad)) {
                        Text("${shownTimeSig.first}", color = chartInk, fontFamily = chordFont, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 14.sp)
                        Text("${shownTimeSig.second}", color = chartInk, fontFamily = chordFont, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 14.sp)
                    }
                }

                if (measure.repeatMode == MeasureRepeatMode.NONE) {
                    if (transposedChords.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("N.C.", fontFamily = chordFont, fontSize = 19.sp, color = chartMuted, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        val count = transposedChords.size
                        val totalChars = transposedChords.sumOf { it.length } + (if (shownTimeSig != null) 3 else 0)
                        val rootSize = when {
                            count >= 4 -> 18.sp
                            count == 3 || totalChars >= 12 -> 21.sp
                            count == 2 && totalChars >= 8 -> 25.sp
                            count == 2 -> 29.sp
                            shownTimeSig != null && measure.repeatStart -> 34.sp
                            else -> 38.sp
                        }
                        val qualSize = when {
                            count >= 4 -> 12.sp
                            count == 3 || totalChars >= 12 -> 14.sp
                            count == 2 && totalChars >= 8 -> 16.sp
                            count == 2 -> 18.sp
                            else -> 22.sp
                        }
                        val bassSize = when {
                            count >= 4 -> 11.sp
                            count == 3 || totalChars >= 12 -> 12.sp
                            count == 2 -> 14.sp
                            else -> 17.sp
                        }
                        val stretch = TextGeometricTransform(scaleX = 0.72f)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = when { count == 1 -> Arrangement.Start; count >= 4 -> Arrangement.spacedBy(2.dp); else -> Arrangement.spacedBy(4.dp) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            transposedChords.forEach { chordText ->
                                val (root, qual, bass) = splitChordParts(chordText)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(SpanStyle(fontFamily = chordFont, fontSize = rootSize, fontWeight = FontWeight.Bold, color = chartInk, textGeometricTransform = stretch)) { append(root) }
                                            if (qual.isNotEmpty()) {
                                                withStyle(SpanStyle(fontFamily = chordFont, fontSize = qualSize, fontWeight = FontWeight.Normal, color = chartInk, baselineShift = BaselineShift(-0.04f), textGeometricTransform = stretch)) { append(qual) }
                                            }
                                        },
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (bass != null) {
                                        Text(
                                            text = buildAnnotatedString {
                                                withStyle(SpanStyle(fontFamily = chordFont, fontSize = bassSize, color = chartInk, textGeometricTransform = stretch)) { append("/$bass") }
                                            },
                                            lineHeight = bassSize
                                        )
                                    }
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
