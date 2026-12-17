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
    transposeSemitones: Int,
    targetFifths: Int,
    annotations: List<MeasureAnnotationEntity>,
    isEditMode: Boolean,
    chartBg: Color,
    chartInk: Color,
    chartMuted: Color,
    accentColor: Color,
    onSlotClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val transposedChords = remember(measure.chords, transposeSemitones, targetFifths) {
        measure.chords.map { timed ->
            ChordTransposer.transposeChord(
                chord = timed.chord,
                semitoneShift = transposeSemitones,
                targetFifths = targetFifths
            )
        }
    }

    val shownTimeSig = measure.timeSignatureChange
        ?: if (isFirstMeasureOverall) (defaultBeats to defaultBeatType) else null

    Box(
        modifier = modifier.defaultMinSize(minHeight = 68.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topY = 18.dp.toPx()
            val bottomY = size.height - 4.dp.toPx()
            val midY = (topY + bottomY) / 2f
            val barColor = chartInk.copy(alpha = 0.85f)

            when {
                measure.repeatStart -> {
                    drawLine(barColor, Offset(2f, topY), Offset(2f, bottomY), strokeWidth = 5f)
                    drawLine(barColor, Offset(10f, topY), Offset(10f, bottomY), strokeWidth = 2f)
                    drawCircle(barColor, radius = 3.2f, center = Offset(18f, midY - 10f))
                    drawCircle(barColor, radius = 3.2f, center = Offset(18f, midY + 10f))
                }
                measure.doubleBarStart -> {
                    drawLine(barColor, Offset(2f, topY), Offset(2f, bottomY), strokeWidth = 2f)
                    drawLine(barColor, Offset(7f, topY), Offset(7f, bottomY), strokeWidth = 2f)
                }
                isFirstColumn -> {
                    drawLine(barColor, Offset(2f, topY), Offset(2f, bottomY), strokeWidth = 2.2f)
                }
            }

            val rx = size.width - 2f
            when {
                measure.repeatEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = 5f)
                    drawLine(barColor, Offset(rx - 8f, topY), Offset(rx - 8f, bottomY), strokeWidth = 2f)
                    drawCircle(barColor, radius = 3.2f, center = Offset(rx - 16f, midY - 10f))
                    drawCircle(barColor, radius = 3.2f, center = Offset(rx - 16f, midY + 10f))
                }
                measure.finalBarEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = 5f)
                    drawLine(barColor, Offset(rx - 8f, topY), Offset(rx - 8f, bottomY), strokeWidth = 2f)
                }
                measure.doubleBarEnd -> {
                    drawLine(barColor, Offset(rx - 5f, topY), Offset(rx - 5f, bottomY), strokeWidth = 2f)
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = 2f)
                }
                else -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = 2.2f)
                }
            }

            if (measure.endingNumber != null) {
                drawLine(barColor, Offset(2f, topY - 4f), Offset(2f, topY + 8f), strokeWidth = 2f)
                drawLine(barColor, Offset(2f, topY - 4f), Offset(size.width * 0.7f, topY - 4f), strokeWidth = 2f)
            }
        }

        val leftPad = when {
            measure.repeatStart -> 13.dp
            measure.doubleBarStart -> 9.dp
            else -> 7.dp
        }
        val rightPad = if (measure.repeatEnd) 13.dp else 7.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = leftPad, end = rightPad, top = 0.dp, bottom = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (measure.rehearsalMark != null) {
                    Box(
                        modifier = Modifier
                            .background(chartInk, RoundedCornerShape(2.dp))
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = measure.rehearsalMark,
                            color = chartBg,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 12.sp
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                if (measure.endingNumber != null) {
                    Text(
                        text = "${measure.endingNumber}.",
                        color = chartInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 12.sp
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (measure.staffText != null) {
                    Text(
                        text = measure.staffText,
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (shownTimeSig != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(
                            text = "${shownTimeSig.first}",
                            color = chartInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 14.sp
                        )
                        Text(
                            text = "${shownTimeSig.second}",
                            color = chartInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 14.sp
                        )
                    }
                }

                if (measure.isMeasureRepeat || transposedChords.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("%", fontSize = 20.sp, color = chartMuted, fontWeight = FontWeight.Bold)
                    }
                } else {
                    val count = transposedChords.size
                    val rootSize = when {
                        count >= 3 -> 15.sp
                        count == 2 -> 19.sp
                        else -> 23.sp
                    }
                    val qualSize = when {
                        count >= 3 -> 10.sp
                        count == 2 -> 12.sp
                        else -> 14.sp
                    }
                    val bassSize = when {
                        count >= 3 -> 10.sp
                        count == 2 -> 11.sp
                        else -> 13.sp
                    }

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
                                        withStyle(SpanStyle(fontSize = rootSize, fontWeight = FontWeight.SemiBold, color = chartInk)) {
                                            append(root)
                                        }
                                        if (qual.isNotEmpty()) {
                                            withStyle(
                                                SpanStyle(
                                                    fontSize = qualSize,
                                                    fontWeight = FontWeight.Medium,
                                                    color = chartInk,
                                                    baselineShift = BaselineShift(-0.08f)
                                                )
                                            ) {
                                                append(qual)
                                            }
                                        }
                                    },
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (bass != null) {
                                    Text(
                                        text = "/$bass",
                                        fontSize = bassSize,
                                        color = chartInk,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = bassSize
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (annotations.isNotEmpty() || isEditMode) {
                val slotsCount = defaultBeats.coerceIn(2, 6)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        for (slot in 0 until slotsCount) {
                            val ann = annotations.find { it.slotIndex == slot }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(
                                        if (isEditMode) {
                                            Modifier
                                                .padding(1.dp)
                                                .background(
                                                    accentColor.copy(alpha = 0.16f),
                                                    RoundedCornerShape(4.dp)
                                                )
                                                .clickable { onSlotClick(slot) }
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (ann != null) {
                                    val dot = if (ann.hasDot) "\uE1E7" else ""
                                    Text(
                                        text = "${ann.symbolType.smuflChar}$dot",
                                        fontFamily = BravuraFontFamily,
                                        fontSize = 21.sp,
                                        color = accentColor
                                    )
                                }
                            }
                        }
                    }

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val slotWidth = size.width / slotsCount.toFloat()
                        annotations.filter { it.hasTieToNext }.forEach { ann ->
                            val startX = (ann.slotIndex + 0.55f) * slotWidth
                            val endX = ((ann.slotIndex + 1.45f) * slotWidth).coerceAtMost(size.width)
                            val y = size.height * 0.85f
                            val path = Path().apply {
                                moveTo(startX, y)
                                quadraticTo((startX + endX) / 2f, y + 10f, endX, y)
                            }
                            drawPath(path = path, color = accentColor, style = Stroke(width = 2.5f))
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
    return if (match != null) {
        Triple(match.groupValues[1], match.groupValues[2], bassPart)
    } else {
        Triple(mainPart, "", bassPart)
    }
}
