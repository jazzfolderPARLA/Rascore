package com.tuapp.chords.ui

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.EndingSpanRole
import com.tuapp.chords.parser.MeasureRepeatMode
import com.tuapp.chords.parser.ParsedMeasure
import kotlin.math.roundToInt

@Composable
fun MeasureCell(
    measure: ParsedMeasure, isFirstColumn: Boolean, isLastColumn: Boolean, prevHasRepeatEnd: Boolean,
    hideTimeSigInside: Boolean, nextHasLeftBar: Boolean, slotCount: Int,
    nextTimeSig: Pair<Int, Int>? = null,
    isSelectedForCopy: Boolean = false,
    editBeatSlots: Int = 4, selectedBeatSlot: Int? = null,
    reserveTopSpace: Boolean, reserveAnnSpace: Boolean, reserveBottomSpace: Boolean,
    barHeightDp: Dp = 56.dp, topBandDp: Dp = 18.dp, marksBandDp: Dp = 17.dp, plainTopDp: Dp = 4.dp,
    bottomBandDp: Dp = 17.dp, plainBottomDp: Dp = 2.dp,
    transposeSemitones: Int, targetFifths: Int, sourceFifths: Int? = null,
    annotations: List<MeasureAnnotationEntity>,
    isEditMode: Boolean, chordFont: FontFamily, chordTypeface: Typeface, bravuraTypeface: Typeface,
    chartBg: Color, chartInk: Color, chartMuted: Color, accentColor: Color,
    onSlotClick: (Int) -> Unit, onBeatCellClick: (Int) -> Unit = {}, modifier: Modifier = Modifier
) {
    val transposedChords = remember(measure.chords, transposeSemitones, targetFifths, sourceFifths) {
        measure.chords.map { ChordTransposer.transposeSymbol(it.chord, transposeSemitones, targetFifths, sourceFifths) }
    }
    val cellModifier = if (measure.repeatMode == MeasureRepeatMode.TWO_BAR_SECOND) modifier.zIndex(1f) else modifier

    val marksHeightDp = if (reserveTopSpace) marksBandDp else 0.dp
    val annHeightDp = if (reserveAnnSpace) topBandDp else 0.dp
    val topBarOffsetDp = if (reserveTopSpace || reserveAnnSpace) marksHeightDp + annHeightDp else plainTopDp
    val bottomPadDp = if (reserveBottomSpace) bottomBandDp else plainBottomDp
    val totalCellHeightDp = topBarOffsetDp + barHeightDp + bottomPadDp

    val staffTextEntries = remember(measure.staffText) { ChartEditorOps.parseBeatTexts(measure.staffText) }
    val legacyStaffText = remember(staffTextEntries) {
        staffTextEntries.filter { it.beatSlot == null }.joinToString(" ") { it.text }.ifBlank { null }
    }
    val anchoredStaffTexts = remember(staffTextEntries) { staffTextEntries.filter { it.beatSlot != null } }

    val bottomTextEntries = remember(measure.bottomText) { ChartEditorOps.parseBeatTexts(measure.bottomText) }
    val legacyBottomText = remember(bottomTextEntries) {
        bottomTextEntries.filter { it.beatSlot == null }.joinToString(" ") { it.text }.ifBlank { null }
    }
    val anchoredBottomTexts = remember(bottomTextEntries) { bottomTextEntries.filter { it.beatSlot != null } }

    val hasLeftTopMarks = measure.rehearsalMark != null || measure.hasSegno || measure.hasCoda || measure.hasFermata || legacyStaffText != null
    val hasEndingBracket = measure.endingRole != EndingSpanRole.NONE && measure.endingNumber != null
    val hasEndingLabel = (measure.endingRole == EndingSpanRole.START || measure.endingRole == EndingSpanRole.SINGLE) && !measure.endingNumber.isNullOrBlank()

    // Márgenes físicos SOLO por barras de compás (jamás desplazados por partes IN/A/B/C/V ni texto!)
    val leftPad = when {
        measure.repeatStart -> 20.dp
        measure.doubleBarStart -> 10.dp
        prevHasRepeatEnd -> 6.dp
        else -> 4.dp
    }
    val rightPad = when {
        measure.repeatEnd -> 18.dp
        nextTimeSig != null -> 24.dp
        else -> 5.dp
    }

    Box(
        modifier = cellModifier
            .height(totalCellHeightDp)
            .then(
                if (isSelectedForCopy) {
                    Modifier
                        .background(Color(0xFFE66000).copy(alpha = 0.28f), RoundedCornerShape(4.dp))
                        .border(1.8.dp, Color(0xFFE66000), RoundedCornerShape(4.dp))
                } else Modifier
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topY = topBarOffsetDp.toPx()
            val bottomY = size.height - bottomPadDp.toPx()
            val barH = (bottomY - topY).coerceAtLeast(16f)
            val midY = (topY + bottomY) / 2f
            val barColor = chartInk.copy(alpha = 0.94f)
            val thickW = 3.4.dp.toPx(); val thinW = 1.3.dp.toPx(); val thinGap = 2.5.dp.toPx(); val wingLen = 2.8.dp.toPx()
            val dotR = (barH * 0.048f).coerceIn(2.2.dp.toPx(), 3.3.dp.toPx())
            val dotY1 = topY + barH * 0.38f; val dotY2 = topY + barH * 0.62f

            val leftBarX = when { prevHasRepeatEnd -> 3.dp.toPx(); isFirstColumn -> 1.dp.toPx(); else -> 0.5.dp.toPx() }
            var leftBarEndX = 3.dp.toPx()
            when {
                measure.repeatStart -> {
                    drawRect(barColor, Offset(leftBarX, topY), Size(thickW, barH))
                    drawRect(barColor, Offset(leftBarX, topY), Size(thickW + wingLen, thinW))
                    drawRect(barColor, Offset(leftBarX, bottomY - thinW), Size(thickW + wingLen, thinW))
                    val thinX = leftBarX + thickW + thinGap
                    drawLine(barColor, Offset(thinX, topY), Offset(thinX, bottomY), strokeWidth = thinW)
                    drawCircle(barColor, dotR, Offset(thinX + 5.8.dp.toPx(), dotY1))
                    drawCircle(barColor, dotR, Offset(thinX + 5.8.dp.toPx(), dotY2))
                    leftBarEndX = thinX + 10.dp.toPx()
                }
                measure.doubleBarStart -> {
                    drawLine(barColor, Offset(leftBarX, topY), Offset(leftBarX, bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(leftBarX + 4.dp.toPx(), topY), Offset(leftBarX + 4.dp.toPx(), bottomY), strokeWidth = thinW)
                    leftBarEndX = leftBarX + 7.dp.toPx()
                }
                isFirstColumn -> {
                    drawLine(barColor, Offset(leftBarX, topY), Offset(leftBarX, bottomY), strokeWidth = thinW)
                    leftBarEndX = leftBarX + 3.dp.toPx()
                }
            }

            val rightEdge = if (isLastColumn) size.width - 1.5.dp.toPx() else size.width
            val repeatEndOuterX = size.width - (if (isLastColumn) 1.5.dp.toPx() else 2.5.dp.toPx())
            when {
                measure.repeatEnd -> {
                    drawRect(barColor, Offset(repeatEndOuterX - thickW, topY), Size(thickW, barH))
                    drawRect(barColor, Offset(repeatEndOuterX - thickW - wingLen, topY), Size(thickW + wingLen, thinW))
                    drawRect(barColor, Offset(repeatEndOuterX - thickW - wingLen, bottomY - thinW), Size(thickW + wingLen, thinW))
                    val thinX = repeatEndOuterX - thickW - thinGap
                    drawLine(barColor, Offset(thinX, topY), Offset(thinX, bottomY), strokeWidth = thinW)
                    drawCircle(barColor, dotR, Offset(thinX - 5.8.dp.toPx(), dotY1))
                    drawCircle(barColor, dotR, Offset(thinX - 5.8.dp.toPx(), dotY2))
                }
                measure.finalBarEnd -> {
                    drawRect(barColor, Offset(rightEdge - thickW, topY), Size(thickW, barH))
                    drawLine(barColor, Offset(rightEdge - thickW - 3.dp.toPx(), topY), Offset(rightEdge - thickW - 3.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                measure.doubleBarEnd -> if (!nextHasLeftBar) {
                    drawLine(barColor, Offset(rightEdge - 4.dp.toPx(), topY), Offset(rightEdge - 4.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(rightEdge, topY), Offset(rightEdge, bottomY), strokeWidth = thinW)
                }
                !nextHasLeftBar -> drawLine(barColor, Offset(rightEdge, topY), Offset(rightEdge, bottomY), strokeWidth = thinW)
            }

            var rightReserve = when { measure.repeatEnd -> 19.dp.toPx(); measure.finalBarEnd -> 10.dp.toPx(); measure.doubleBarEnd -> 9.dp.toPx(); else -> 5.dp.toPx() }
            if (nextTimeSig != null) {
                val maxTsW = 20.dp.toPx()
                val tsW = ChordRenderer.measureTimeSignatureWidth(nextTimeSig.first, nextTimeSig.second, barH, chordTypeface, maxTsW)
                val tsCenterX = size.width - rightReserve - tsW / 2f
                drawIntoCanvas { canvas ->
                    ChordRenderer.drawTimeSignature(
                        canvas.nativeCanvas, nextTimeSig.first, nextTimeSig.second,
                        tsCenterX, topY, bottomY, chordTypeface, chartInk.toArgb(), maxTsW
                    )
                }
                rightReserve += tsW + 4.dp.toPx()
            }

            // Franja SUPERIOR exclusiva para partes IN/A/B/C/V, signos y texto (encima de la rítmica!)
            val marksTopPx = 0f
            val marksBotPx = if (reserveTopSpace) marksHeightDp.toPx() - 1.dp.toPx() else topY - 1.dp.toPx()
            val innerL = leftPad.toPx()
            val innerR = (size.width - rightPad.toPx()).coerceAtLeast(innerL + 8f)
            val beatCellsCount = editBeatSlots.coerceAtLeast(1)
            val beatSlotW = (innerR - innerL) / beatCellsCount

            if (hasLeftTopMarks && reserveTopSpace) {
                drawIntoCanvas { canvas ->
                    ChordRenderer.drawTopStrip(
                        canvas.nativeCanvas, measure.rehearsalMark, measure.hasSegno, measure.hasCoda, legacyStaffText,
                        1.5.dp.toPx(), size.width - 2.dp.toPx(), marksTopPx, marksBotPx,
                        chordTypeface, bravuraTypeface, chartInk.toArgb(), chartBg.toArgb(), accentColor.toArgb(), measure.hasFermata
                    )
                }
            }

            // Textos superiores anclados a su rejilla exacta (@slot:texto)
            if (anchoredStaffTexts.isNotEmpty() && reserveTopSpace) {
                val stripH = (marksBotPx - marksTopPx).coerceAtLeast(10f)
                drawIntoCanvas { canvas ->
                    val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = chordTypeface
                        textSize = (stripH * 0.80f).coerceAtLeast(9.5f)
                        color = accentColor.toArgb()
                    }
                    anchoredStaffTexts.forEach { entry ->
                        val sIdx = (entry.beatSlot ?: 0).coerceIn(0, beatCellsCount - 1)
                        val startX = innerL + sIdx * beatSlotW + 1.dp.toPx()
                        val tb = Rect(); txtP.getTextBounds(entry.text, 0, entry.text.length, tb)
                        val baselineY = (marksTopPx + marksBotPx) / 2f - (tb.top + tb.bottom) / 2f
                        canvas.nativeCanvas.drawText(entry.text, startX, baselineY, txtP)
                    }
                }
            }

            if (hasEndingBracket) {
                val bStartX = when {
                    measure.endingRole == EndingSpanRole.MIDDLE || measure.endingRole == EndingSpanRole.STOP -> 0f
                    prevHasRepeatEnd -> 4.dp.toPx(); isFirstColumn -> 1.dp.toPx(); else -> 2.dp.toPx()
                }
                val bEndX = when {
                    measure.endingRole == EndingSpanRole.START || measure.endingRole == EndingSpanRole.MIDDLE -> size.width
                    measure.repeatEnd -> repeatEndOuterX; else -> size.width - 2.dp.toPx()
                }
                drawLine(barColor, Offset(bStartX, topY), Offset(bEndX, topY), strokeWidth = thinW)
                if (measure.endingRole == EndingSpanRole.START || measure.endingRole == EndingSpanRole.SINGLE) {
                    drawLine(barColor, Offset(bStartX, topY), Offset(bStartX, topY + 8.dp.toPx()), strokeWidth = thinW)
                }
            }

            val slashW = 2.7.dp.toPx(); val repDotR = 2.7.dp.toPx()
            val repReach = (barH * 0.16f).coerceIn(6.5.dp.toPx(), 10.5.dp.toPx())
            when (measure.repeatMode) {
                MeasureRepeatMode.ONE_BAR -> {
                    val cx = size.width / 2f
                    drawLine(barColor, Offset(cx - repReach * 0.8f, midY + repReach), Offset(cx + repReach * 0.8f, midY - repReach), slashW, StrokeCap.Round)
                    drawCircle(barColor, repDotR, Offset(cx - repReach * 0.8f, midY - repReach * 0.5f))
                    drawCircle(barColor, repDotR, Offset(cx + repReach * 0.8f, midY + repReach * 0.5f))
                }
                MeasureRepeatMode.TWO_BAR_SECOND -> {
                    val cx = if (isFirstColumn) size.width * 0.5f else 0f
                    if (!isFirstColumn) drawRect(chartBg, Offset(cx - repReach - 1.dp.toPx(), midY - repReach - 2.dp.toPx()), Size((repReach + 1.dp.toPx()) * 2f, (repReach + 2.dp.toPx()) * 2f))
                    drawLine(barColor, Offset(cx - repReach * 0.95f, midY + repReach), Offset(cx + 1.4.dp.toPx(), midY - repReach), slashW, StrokeCap.Round)
                    drawLine(barColor, Offset(cx - 1.4.dp.toPx(), midY + repReach), Offset(cx + repReach * 0.95f, midY - repReach), slashW, StrokeCap.Round)
                    drawCircle(barColor, repDotR, Offset(cx - repReach * 1.05f, midY - repReach * 0.42f))
                    drawCircle(barColor, repDotR, Offset(cx + repReach * 1.05f, midY + repReach * 0.42f))
                }
                MeasureRepeatMode.TWO_BAR_FIRST -> {}
                MeasureRepeatMode.NONE -> {
                    val innerLeft = maxOf(leftBarEndX, if (prevHasRepeatEnd) 7.dp.toPx() else 4.dp.toPx()) + 2.dp.toPx()
                    val innerRight = (size.width - rightReserve).coerceAtLeast(innerLeft + 8f)
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        if (isEditMode) {
                            val cellCount = editBeatSlots.coerceAtLeast(1)
                            val slotW = ((innerRight - innerLeft).coerceAtLeast(8f)) / cellCount
                            measure.chords.forEachIndexed { idx, tc ->
                                val sIdx = (tc.beatPosition - 1f).roundToInt().coerceIn(0, cellCount - 1)
                                val sym = transposedChords.getOrNull(idx) ?: return@forEachIndexed
                                val sl = innerLeft + sIdx * slotW
                                ChordRenderer.drawMeasureChords(
                                    nc, listOf(sym), sl + 1.dp.toPx(), sl + slotW - 1.dp.toPx(),
                                    midY, barH, chordTypeface, bravuraTypeface, chartInk.toArgb(), hasEndingLabel
                                )
                            }
                        } else if (transposedChords.isNotEmpty()) {
                            ChordRenderer.drawMeasureChords(
                                nc, transposedChords, innerLeft, innerRight, midY, barH,
                                chordTypeface, bravuraTypeface, chartInk.toArgb(), hasEndingLabel
                            )
                        }
                    }
                }
            }

            // Textos inferiores heredados (D.C. al Fine, 2x...)
            val bottomLegacyLabel = listOfNotNull(legacyBottomText, measure.repeatCountText?.takeIf { it.isNotBlank() }).joinToString(" ").ifBlank { null }
            if (bottomLegacyLabel != null) {
                drawIntoCanvas { canvas ->
                    val anchorX = if (measure.repeatEnd) repeatEndOuterX else rightEdge - 2.dp.toPx()
                    val textColor = if (legacyBottomText != null) accentColor.toArgb() else chartInk.toArgb()
                    ChordRenderer.drawBottomText(canvas.nativeCanvas, bottomLegacyLabel, 2.dp.toPx(), anchorX, bottomY + 1.dp.toPx(), size.height, chordTypeface, textColor)
                }
            }

            // Textos inferiores anclados a su rejilla exacta (@slot:texto)
            if (anchoredBottomTexts.isNotEmpty() && reserveBottomSpace) {
                val bandH = (size.height - (bottomY + 1.dp.toPx())).coerceAtLeast(10f)
                drawIntoCanvas { canvas ->
                    val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = chordTypeface
                        textSize = (bandH * 0.84f).coerceAtLeast(9.5f)
                        color = accentColor.toArgb()
                    }
                    anchoredBottomTexts.forEach { entry ->
                        val sIdx = (entry.beatSlot ?: 0).coerceIn(0, beatCellsCount - 1)
                        val startX = innerL + sIdx * beatSlotW + 1.dp.toPx()
                        val tb = Rect(); txtP.getTextBounds(entry.text, 0, entry.text.length, tb)
                        val baselineY = (bottomY + 1.dp.toPx() + size.height) / 2f - (tb.top + tb.bottom) / 2f
                        canvas.nativeCanvas.drawText(entry.text, startX, baselineY, txtP)
                    }
                }
            }
        }

        Column(Modifier.fillMaxSize().padding(start = leftPad, end = rightPad, bottom = bottomPadDp)) {
            if (reserveTopSpace || reserveAnnSpace) {
                if (reserveTopSpace) Spacer(Modifier.height(marksHeightDp))
                if (reserveAnnSpace) {
                    val safeSlots = slotCount.coerceIn(2, 12)
                    Box(Modifier.fillMaxWidth().height(annHeightDp)) {
                        Row(Modifier.fillMaxSize()) {
                            for (slot in 0 until safeSlots) {
                                val ann = annotations.find { it.slotIndex == slot }
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxHeight().then(
                                        if (isEditMode) Modifier.padding(0.5.dp).background(accentColor.copy(alpha = 0.22f), RoundedCornerShape(3.dp)).clickable { onSlotClick(slot) } else Modifier
                                    ),
                                    contentAlignment = Alignment.Center
                                ) { if (ann != null) RhythmGlyph(ann.symbolType, accentColor, 18.sp, ann.hasDot, Modifier.fillMaxSize()) }
                            }
                        }
                        Canvas(Modifier.fillMaxSize()) {
                            val slotWidth = size.width / safeSlots.toFloat()
                            annotations.filter { it.hasTieToNext && it.slotIndex < safeSlots }.forEach { ann ->
                                val sx = (ann.slotIndex + 0.55f) * slotWidth
                                val ex = ((ann.slotIndex + 1.45f) * slotWidth).coerceAtMost(size.width)
                                val y = size.height * 0.90f
                                val path = Path().apply { moveTo(sx, y); quadraticTo((sx + ex) / 2f, y + 4.dp.toPx(), ex, y) }
                                drawPath(path, accentColor, style = Stroke(1.4.dp.toPx()))
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(plainTopDp))
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (isEditMode) {
                    val cells = editBeatSlots.coerceAtLeast(1)
                    Row(Modifier.fillMaxSize().padding(vertical = 2.dp)) {
                        for (slot in 0 until cells) {
                            val isSel = selectedBeatSlot == slot
                            Box(
                                modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 0.5.dp)
                                    .background(if (isSel) Color(0xFFE66000).copy(alpha = 0.28f) else Color.Transparent, RoundedCornerShape(3.dp))
                                    .border(
                                        width = if (isSel) 1.5.dp else 0.5.dp,
                                        color = if (isSel) Color(0xFFE66000) else chartInk.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(3.dp)
                                    )
                                    .clickable { onBeatCellClick(slot) }
                            )
                        }
                    }
                }
                if (hasEndingLabel) {
                    Text(
                        "${measure.endingNumber}.", color = chartInk, fontFamily = chordFont,
                        fontSize = if (barHeightDp < 46.dp) 10.5.sp else 12.sp, fontWeight = FontWeight.Bold, lineHeight = 11.sp,
                        modifier = Modifier.align(Alignment.TopStart).padding(top = 1.dp, start = 1.dp)
                    )
                }
            }
        }
    }
}
