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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.MeasureRepeatMode
import com.tuapp.chords.parser.ParsedMeasure

@Composable
fun MeasureCell(
    measure: ParsedMeasure,
    isFirstColumn: Boolean,
    hideTimeSigInside: Boolean,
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
    val shownTimeSig = if (hideTimeSigInside) null else measure.timeSignatureChange
    val isTwoDigitTs = (shownTimeSig?.first ?: 0) >= 10 || (shownTimeSig?.second ?: 0) >= 10

    val cellModifier = if (measure.repeatMode == MeasureRepeatMode.TWO_BAR_SECOND) {
        modifier.zIndex(1f)
    } else modifier

    Box(modifier = cellModifier.defaultMinSize(minHeight = if (reserveAnnSpace) 114.dp else 86.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topY = if (reserveAnnSpace) 48.dp.toPx() else 20.dp.toPx()
            val bottomY = size.height - 3.dp.toPx()
            val midY = (topY + bottomY) / 2f
            val barColor = chartInk.copy(alpha = 0.94f)
            val thickW = 3.5.dp.toPx()
            val thinW = 1.4.dp.toPx()
            val dotR = 2.7.dp.toPx()
            val dotDY = 6.5.dp.toPx()
            val serif = 3.5.dp.toPx()

            val repeatStartX = when {
                shownTimeSig != null && isTwoDigitTs -> 22.dp.toPx()
                shownTimeSig != null -> 17.dp.toPx()
                else -> 2.dp.toPx()
            }
            when {
                measure.repeatStart -> {
                    drawLine(barColor, Offset(repeatStartX, topY), Offset(repeatStartX, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(repeatStartX, topY), Offset(repeatStartX + serif, topY), strokeWidth = thinW)
                    drawLine(barColor, Offset(repeatStartX, bottomY), Offset(repeatStartX + serif, bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(repeatStartX + 5.dp.toPx(), topY), Offset(repeatStartX + 5.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(repeatStartX + 11.dp.toPx(), midY - dotDY))
                    drawCircle(barColor, radius = dotR, center = Offset(repeatStartX + 11.dp.toPx(), midY + dotDY))
                }
                measure.doubleBarStart -> {
                    drawLine(barColor, Offset(repeatStartX, topY), Offset(repeatStartX, bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(repeatStartX + 4.dp.toPx(), topY), Offset(repeatStartX + 4.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                isFirstColumn -> {
                    drawLine(barColor, Offset(1.5.dp.toPx(), topY), Offset(1.5.dp.toPx(), bottomY), strokeWidth = thinW)
                }
            }

            val rx = size.width - 2.dp.toPx()
            when {
                measure.repeatEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(rx, topY), Offset(rx - serif, topY), strokeWidth = thinW)
                    drawLine(barColor, Offset(rx, bottomY), Offset(rx - serif, bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(rx - 5.dp.toPx(), topY), Offset(rx - 5.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawCircle(barColor, radius = dotR, center = Offset(rx - 11.dp.toPx(), midY - dotDY))
                    drawCircle(barColor, radius = dotR, center = Offset(rx - 11.dp.toPx(), midY + dotDY))
                }
                measure.finalBarEnd -> {
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thickW)
                    drawLine(barColor, Offset(rx - 4.5.dp.toPx(), topY), Offset(rx - 4.5.dp.toPx(), bottomY), strokeWidth = thinW)
                }
                measure.doubleBarEnd -> {
                    drawLine(barColor, Offset(rx - 4.dp.toPx(), topY), Offset(rx - 4.dp.toPx(), bottomY), strokeWidth = thinW)
                    drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thinW)
                }
                else -> drawLine(barColor, Offset(rx, topY), Offset(rx, bottomY), strokeWidth = thinW)
            }

            // Corchete de casilla (1., 2., 3.) arriba del compás
            if (measure.endingNumber != null) {
                drawLine(barColor, Offset(1.5.dp.toPx(), topY), Offset(1.5.dp.toPx(), topY + 8.dp.toPx()), strokeWidth = thinW)
                drawLine(barColor, Offset(1.5.dp.toPx(), topY), Offset(size.width * 0.78f, topY), strokeWidth = thinW)
            }

            // Signos de repetición de 1 compás (·/·) y 2 compases (·//·) bien grandes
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
                    drawLine(barColor, Offset(cx - 9.dp.toPx(), midY + 10.dp.toPx()), Offset(cx + 1.dp.toPx(), midY - 10.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawLine(barColor, Offset(cx - 1.dp.toPx(), midY + 10.dp.toPx()), Offset(cx + 9.dp.toPx(), midY - 10.dp.toPx()), strokeWidth = slashW, cap = StrokeCap.Round)
                    drawCircle(barColor, radius = repDotR, center = Offset(cx - 9.5.dp.toPx(), midY - 4.dp.toPx()))
                    drawCircle(barColor, radius = repDotR, center = Offset(cx + 9.5.dp.toPx(), midY + 4.dp.toPx()))
                }
                else -> {}
            }
        }

        val leftPad = when {
            shownTimeSig != null -> 3.dp
            measure.repeatStart -> 17.dp
            measure.doubleBarStart -> 9.dp
            else -> 4.dp
        }
        val rightPad = if (measure.repeatEnd) 16.dp else 4.dp

        Column(
            modifier = Modifier.fillMaxSize().padding(start = leftPad, end = rightPad, bottom = 3.dp)
        ) {
            // 1. Etiquetas grandes A, B, in, V, Segno, Coda
            Row(modifier = Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (measure.rehearsalMark != null) {
                    Box(modifier = Modifier.background(chartInk, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                        Text(measure.rehearsalMark, color = chartBg, fontFamily = chordFont, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                if (measure.staffText != null) {
                    if (measure.staffText.contains("𝄋")) {
                        Text("\uE047", color = chartInk, fontFamily = BravuraFontFamily, fontSize = 16.sp, lineHeight = 16.sp)
                        val cleanExtra = measure.staffText.replace("𝄋", "").trim()
                        if (cleanExtra.isNotEmpty()) {
                            Spacer(Modifier.width(3.dp))
                            Text(cleanExtra, color = accentColor, fontFamily = chordFont, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Text(measure.staffText, color = accentColor, fontFamily = chordFont, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // 2. Casillas rítmicas encima de los acordes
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
                                    RhythmGlyph(ann.symbolType, accentColor, symSize, ann.hasDot, Modifier.fillMaxSize())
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

            // 3. Zona del compás: número de casilla (1., 2., 3.) en esquina superior izquierda + acordes
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (measure.endingNumber != null) {
                    Text(
                        text = "${measure.endingNumber}.",
                        color = chartInk,
                        fontFamily = chordFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 12.sp,
                        modifier = Modifier.align(Alignment.TopStart).padding(top = 2.dp, start = 1.dp)
                    )
                }

                Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    if (shownTimeSig != null) {
                        val tsRightPad = when { measure.repeatStart -> 20.dp; measure.doubleBarStart -> 12.dp; else -> 5.dp }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = tsRightPad)) {
                            Text("${shownTimeSig.first}", color = chartInk, fontFamily = chordFont, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
                            Text("${shownTimeSig.second}", color = chartInk, fontFamily = chordFont, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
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
                            val topOffset = if (measure.endingNumber != null) 6.dp else 0.dp

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = topOffset),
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
}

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
            if (hasDot) {
                drawCircle(color, radius = 1.5.dp.toPx(), center = Offset(cx2 + rx + 3.dp.toPx(), cy))
            }
        }
    } else {
        val dot = if (hasDot) "\uE1E7" else ""
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text("${symbol.smuflChar}$dot", fontFamily = BravuraFontFamily, fontSize = fontSize, color = color, maxLines = 1)
        }
    }
}

private fun splitChordParts(chordText: String): Triple<String, String, String?> {
    val slashParts = chordText.split("/", lim
