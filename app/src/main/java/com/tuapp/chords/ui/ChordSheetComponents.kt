package com.tuapp.chords.ui

import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.EndingSpanRole
import com.tuapp.chords.parser.MeasureRepeatMode
import com.tuapp.chords.parser.ParsedMeasure

@Composable
fun MeasureCell(
    measure: ParsedMeasure,
    isFirstColumn: Boolean,
    isLastColumn: Boolean,
    prevHasRepeatEnd: Boolean,
    hideTimeSigInside: Boolean,
    nextHasLeftBar: Boolean,
    slotCount: Int,
    reserveAnnSpace: Boolean,
    reserveBottomSpace: Boolean,
    transposeSemitones: Int,
    targetFifths: Int,
    annotations: List<MeasureAnnotationEntity>,
    isEditMode: Boolean,
    chordFont: FontFamily,
    chordTypeface: Typeface,
    bravuraTypeface: Typeface,
    chartBg: Color,
    chartInk: Color,
    chartMuted: Color,
    accentColor: Color,
    onSlotClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val transposedChords = remember(measure.chords, transposeSemitones, targetFifths) {
        measure.chords.map { ChordTransposer.transposeSymbol(it.chord, transposeSemitones, targetFifths) }
    }
    val shownTimeSig = if (hideTimeSigInside) null else measure.timeSignatureChange
    val isTwoDigitTs = (shownTimeSig?.first ?: 0) >= 10 || (shownTimeSig?.second ?: 0) >= 10
    val cellModifier = if (measure.repeatMode == MeasureRepeatMode.TWO_BAR_SECOND) modifier.zIndex(1f) else modifier

    val baseH = if (reserveAnnSpace) 114.dp else 86.dp
    val minH = if (reserveBottomSpace) baseH + 14.dp else baseH

    Box(modifier = cellModifier.defaultMinSize(minHeight = minH)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topY = if (reserveAnnSpace) 48.dp.toPx() else 20.dp.toPx()
            val bottomPadPx = if (reserveBottomSpace) 16.dp.toPx() else 3.dp.toPx()
            val bottomY = size.height - bottomPadPx
            val barH = bottomY - topY
            val midY = (topY + bottomY) / 2f
            val barColor = chartInk.copy(alpha = 0.94f)
            val thickW = 3.5.dp.toPx()
            val thinW = 1.35.dp.toPx()
            val thinGap = 2.6.dp.toPx()
            val wingLen = 3.dp.toPx()
            val dotR = 2.9.dp.toPx()
            val dotY1 = topY + barH * 0.38f
            val dotY2 = topY + barH * 0.62f

            val repeatStartX = when {
                shownTimeSig != null && isTwoDigitTs -> 22.dp.toPx()
                shownTimeSig != null -> 17.dp.toPx()
                prevHasRepeatEnd -> 3.dp.toPx()
                else -> 1.dp.toPx()
            }
            when {
                measure.repeatStart -> {
                    drawRect(barColor, topLeft = Offset(repeatStartX, topY), size = Size(thickW, barH))
                    drawRect(barColor, topLeft = Offset(repeatStartX, topY), size = Size(thickW + wingLen, thinW))
                    drawRect(barColor, topLeft = Offset(repeatStartX, bottomY - thinW), size = Size(thickW + wingLen, thinW))
                    val thinX = repeatStartX + thickW + thinGap
                    drawLine(barColor, Offset(thinX, topY), Offset(thinX, bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(thinX + 6.dp.toPx(), dotY1))
                    drawCircle(barColor, radius = dotR, center = Offset(thinX + 6.dp.toPx(), dotY2))
                }
                measure.doubleBarStart -> {
                    drawLine(barColor, Offset(repeatStartX, topY), Offset(repeatStartX, bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(repeatStartX + 4.dp.toPx(), topY), Offset(repeatStartX + 4.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                isFirstColumn -> drawLine(barColor, Offset(1.dp.toPx(), topY), Offset(1.dp.toPx(), bottomY), strokeWidth = thinW)
            }

            val rightEdge = if (isLastColumn) size.width - 1.5.dp.toPx() else size.width
            val repeatEndOuterX = size.width - (if (isLastColumn) 1.5.dp.toPx() else 2.5.dp.toPx())
            when {
                measure.repeatEnd -> {
                    drawRect(barColor, topLeft = Offset(repeatEndOuterX - thickW, topY), size = Size(thickW, barH))
                    drawRect(barColor, topLeft = Offset(repeatEndOuterX - thickW - wingLen, topY), size = Size(thickW + wingLen, thinW))
                    drawRect(barColor, topLeft = Offset(repeatEndOuterX - thickW - wingLen, bottomY - thinW), size = Size(thickW + wingLen, thinW))
                    val thinX = repeatEndOuterX - thickW - thinGap
                    drawLine(barColor, Offset(thinX, topY), Offset(thinX, bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(thinX - 6.dp.toPx(), dotY1))
                    drawCircle(barColor, radius = dotR, center = Offset(thinX - 6.dp.toPx(), dotY2))
                }
                measure.finalBarEnd -> {
                    drawRect(barColor, topLeft = Offset(rightEdge - thickW, topY), size = Size(thickW, barH))
                    drawLine(barColor, Offset(rightEdge - thickW - 3.dp.toPx(), topY), Offset(rightEdge - thickW - 3.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                measure.doubleBarEnd -> {
                    drawLine(barColor, Offset(rightEdge - 4.dp.toPx(), topY), Offset(rightEdge - 4.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(rightEdge, topY), Offset(rightEdge, bottomY), strokeWidth = thinW)
                }
                !nextHasLeftBar -> drawLine(barColor, Offset(rightEdge, topY), Offset(rightEdge, bottomY), strokeWidth = thinW)
            }

            if (measure.endingRole != EndingSpanRole.NONE && !measure.endingNumber.isNullOrBlank()) {
                val bStartX = when {
                    measure.endingRole == EndingSpanRole.MIDDLE || measure.endingRole == EndingSpanRole.STOP -> 0f
                    prevHasRepeatEnd -> 4.dp.toPx()
                    isFirstColumn -> 1.dp.toPx()
                    else -> 2.dp.toPx()
                }
                val bEndX = when {
                    measure.endingRole == EndingSpanRole.START || measure.endingRole == EndingSpanRole.MIDDLE -> size.width
                    measure.repeatEnd -> repeatEndOuterX
                    else -> size.width - 2.dp.toPx()
                }
                drawLine(barColor, Offset(bStartX, topY), Offset(bEndX, topY), strokeWidth = thinW)
                if (measure.endingRole == EndingSpanRole.START || measure.endingRole == EndingSpanRole.SINGLE) {
                    drawLine(barColor, Offset(bStartX, topY), Offset(bStartX, topY + 9.dp.toPx()), strokeWidth = thinW)
                }
            }

            val slashW = 2.7.dp.toPx()
            val repDotR = 2.6.dp.toPx()
            when (measure.repeatMode) {
                MeasureRepeatMode.ONE_BAR -> {
                    val cx = size.width / 2f
                    drawLine(barColor, Offset(cx - 7.dp.toPx(), midY + 9.dp.toPx()), Offset(cx + 7.dp.toPx(), midY - 9.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawCircle(barColor, radius = repDotR, center = Offset(cx - 7.dp.toPx(), midY - 4.5.dp.toPx()))
                    drawCircle(barColor, radius = repDotR, center = Offset(cx + 7.dp.toPx(), midY + 4.5.dp.toPx()))
                }
                MeasureRepeatMode.TWO_BAR_SECOND -> {
                    val cx = if (isFirstColumn) size.width * 0.5f else 0f
                    if (!isFirstColumn) {
                        drawRect(
                            color = chartBg,
                            topLeft = Offset(cx - 8.dp.toPx(), midY - 11.5.dp.toPx()),
                            size = Size(16.dp.toPx(), 23.dp.toPx())
                        )
                    }
                    drawLine(barColor, Offset(cx - 8.5.dp.toPx(), midY + 9.5.dp.toPx()), Offset(cx + 1.2.dp.toPx(), midY - 9.5.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawLine(barColor, Offset(cx - 1.2.dp.toPx(), midY + 9.5.dp.toPx()), Offset(cx + 8.5.dp.toPx(), midY - 9.5.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawCircle(barColor, radius = repDotR, center = Offset(cx - 9.2.dp.toPx(), midY - 4.dp.toPx()))
                    drawCircle(barColor, radius = repDotR, center = Offset(cx + 9.2.dp.toPx(), midY + 4.dp.toPx()))
                }
                MeasureRepeatMode.TWO_BAR_FIRST -> {}
                MeasureRepeatMode.NONE -> {
                    val tsReserve = if (shownTimeSig != null) {
                        if (isTwoDigitTs) 22.dp.toPx() else 17.dp.toPx()
                    } else 0f
                    val barLeftReserve = when {
                        measure.repeatStart -> repeatStartX + 16.dp.toPx()
                        measure.doubleBarStart -> repeatStartX + 7.dp.toPx()
                        prevHasRepeatEnd -> 7.dp.toPx()
                        isFirstColumn -> 5.dp.toPx()
                        else -> 4.dp.toPx()
                    }
                    val innerLeft = maxOf(barLeftReserve, tsReserve) + 2.dp.toPx()
                    val rightReserve = when {
                        measure.repeatEnd -> 19.dp.toPx()
                        measure.finalBarEnd -> 10.dp.toPx()
                        measure.doubleBarEnd -> 9.dp.toPx()
                        else -> 5.dp.toPx()
                    }
                    val innerRight = size.width - rightReserve

                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        if (transposedChords.isEmpty()) {
                            val ncPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                typeface = chordTypeface
                                textSize = 18.sp.toPx()
                                color = chartMuted.toArgb()
                                textAlign = Paint.Align.CENTER
                            }
                            nc.drawText("N.C.", (innerLeft + innerRight) / 2f, midY + 6.dp.toPx(), ncPaint)
                        } else {
                            ChordRenderer.drawMeasureChords(
                                canvas = nc,
                                chords = transposedChords,
                                innerLeft = innerLeft,
                                innerRight = innerRight,
                                midY = midY,
                                barHeight = barH,
                                chordTypeface = chordTypeface,
                                bravuraTypeface = bravuraTypeface,
                                color = chartInk.toArgb()
                            )
                        }
                    }
                }
            }

            if (!measure.repeatCountText.isNullOrBlank()) {
                drawIntoCanvas { canvas ->
                    val repPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = chordTypeface
                        textSize = 11.5.sp.toPx()
                        color = chartInk.toArgb()
                        textAlign = Paint.Align.RIGHT
                    }
                    val labelX = if (measure.repeatEnd) repeatEndOuterX else rightEdge - 2.dp.toPx()
                    canvas.nativeCanvas.drawText(measure.repeatCountText, labelX, bottomY + 12.dp.toPx(), repPaint)
                }
            }
        }

        val leftPad = when {
            shownTimeSig != null -> 3.dp
            measure.repeatStart -> 20.dp
            measure.doubleBarStart -> 10.dp
            prevHasRepeatEnd -> 6.dp
            else -> 5.dp
        }
        val rightPad = if (measure.repeatEnd) 18.dp else 5.dp
        val bottomPad = if (reserveBottomSpace) 16.dp else 3.dp

        Column(modifier = Modifier.fillMaxSize().padding(start = leftPad, end = rightPad, bottom = bottomPad)) {
            Row(modifier = Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (measure.rehearsalMark != null) {
                    Box(modifier = Modifier.background(chartInk, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                        Text(measure.rehearsalMark, color = chartBg, fontFamily = chordFont, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                val legacyTop = buildString {
                    if (measure.hasSegno) append("𝄋 ")
                    if (measure.hasCoda) append("⊕ ")
                    if (!measure.bottomText.isNullOrBlank()) append("${measure.bottomText} ")
                    if (!measure.staffText.isNullOrBlank()) append(measure.staffText)
                }.trim()
                if (legacyTop.isNotEmpty()) {
                    val hasSegno = legacyTop.contains("𝄋")
                    val hasCoda = legacyTop.contains("⊕")
                    if (hasSegno) {
                        Text("\uE047", color = accentColor, fontFamily = BravuraFontFamily, fontSize = 19.sp, lineHeight = 19.sp)
                        Spacer(Modifier.width(3.dp))
                    }
                    if (hasCoda) {
                        Text("\uE048", color = accentColor, fontFamily = BravuraFontFamily, fontSize = 19.sp, lineHeight = 19.sp)
                        Spacer(Modifier.width(3.dp))
                    }
                    val cleanExtra = legacyTop.replace("𝄋", "").replace("⊕", "").trim()
                    if (cleanExtra.isNotEmpty()) {
                        Text(cleanExtra, color = accentColor, fontFamily = chordFont, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                if (ann != null) RhythmGlyph(ann.symbolType, accentColor, symSize, ann.hasDot, Modifier.fillMaxSize())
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

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if ((measure.endingRole == EndingSpanRole.START || measure.endingRole == EndingSpanRole.SINGLE) &&
                    !measure.endingNumber.isNullOrBlank()
                ) {
                    Text(
                        "${measure.endingNumber}.",
                        color = chartInk,
                        fontFamily = chordFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 12.sp,
                        modifier = Modifier.align(Alignment.TopStart).padding(top = 2.dp, start = 1.dp)
                    )
                }
                if (shownTimeSig != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Text("${shownTimeSig.first}", color = chartInk, fontFamily = chordFont, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
                        Text("${shownTimeSig.second}", color = chartInk, fontFamily = chordFont, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
                    }
                }
            }
        }
    }
}
