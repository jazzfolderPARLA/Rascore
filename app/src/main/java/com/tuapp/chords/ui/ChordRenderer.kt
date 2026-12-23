package com.tuapp.chords.ui

import android.graphics.*
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.parser.ChordSymbol
import com.tuapp.chords.parser.MusicXmlTagReaders

object ChordRenderer {

    private sealed interface QualityToken {
        data class Text(val text: String) : QualityToken
        data object MinorDash : QualityToken
        data class DimSymbol(val symbol: String) : QualityToken
        data class Accidental(val alter: Int) : QualityToken
    }

    private data class ChordMetrics(
        val symbol: ChordSymbol, val baseSize: Float, val scaleX: Float, val rootCapH: Float,
        val capTop: Float, val capBottom: Float, val rootWidth: Float, val rootAccWidth: Float,
        val qualityTokens: List<QualityToken>, val bassLeadGap: Float, val bassPrefixWidth: Float, val totalWidth: Float
    )

    fun drawTempoMark(
        canvas: Canvas, styleText: String, tempo: Int?, beatUnit: String, beatDot: Boolean,
        startX: Float, baselineY: Float, textSize: Float, chordTypeface: Typeface, bravuraTypeface: Typeface, color: Int
    ) {
        val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTypeface; this.textSize = textSize; this.color = color }
        var cx = startX
        if (styleText.isNotBlank()) { canvas.drawText(styleText, cx, baselineY, txtP); cx += txtP.measureText(styleText) }
        if (tempo != null) {
            if (styleText.isNotBlank()) cx += textSize * 0.7f
            val capB = Rect(); txtP.getTextBounds("A", 0, 1, capB)
            val targetH = capB.height().toFloat().coerceAtLeast(textSize * 0.7f) * 1.15f
            val glyph = MusicXmlTagReaders.tempoSymbolSmufl(beatUnit)
            val symP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravuraTypeface; this.textSize = 64f; this.color = color }
            val sb = Rect(); symP.getTextBounds(glyph, 0, glyph.length, sb)
            symP.textSize = 64f * (targetH / sb.height().toFloat().coerceAtLeast(1f))
            symP.getTextBounds(glyph, 0, glyph.length, sb)
            canvas.drawText(glyph, cx - sb.left, baselineY - sb.bottom, symP)
            cx += sb.width().toFloat() + textSize * 0.14f
            if (beatDot) {
                val dotR = (textSize * 0.085f).coerceAtLeast(1.1f)
                canvas.drawCircle(cx + dotR, baselineY - dotR * 1.5f, dotR, txtP); cx += dotR * 2.5f
            }
            canvas.drawText("= $tempo", cx + textSize * 0.12f, baselineY, txtP)
        }
    }

    fun drawTopStrip(
        canvas: Canvas, rehearsalMark: String?, hasSegno: Boolean, hasCoda: Boolean, extraText: String?,
        startX: Float, maxRight: Float, stripTop: Float, stripBottom: Float,
        chordTypeface: Typeface, bravuraTypeface: Typeface, badgeBgColor: Int, badgeTextColor: Int, symbolColor: Int,
        hasFermata: Boolean = false
    ): Float {
        val stripH = (stripBottom - stripTop).coerceAtLeast(8f)
        var cx = startX
        if (!rehearsalMark.isNullOrBlank()) {
            val badgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTypeface; textSize = stripH * 0.88f; color = badgeTextColor }
            val tb = Rect(); badgeP.getTextBounds(rehearsalMark, 0, rehearsalMark.length, tb)
            val padX = stripH * 0.28f; val boxW = badgeP.measureText(rehearsalMark) + padX * 2f
            val boxH = (stripH * 0.92f).coerceAtLeast(tb.height() + stripH * 0.18f).coerceAtMost(stripH)
            val boxRect = RectF(cx, stripBottom - boxH, cx + boxW, stripBottom)
            val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = badgeBgColor; style = Paint.Style.FILL }
            canvas.drawRoundRect(boxRect, stripH * 0.16f, stripH * 0.16f, bgP)
            canvas.drawText(rehearsalMark, cx + padX, (boxRect.top + boxRect.bottom) / 2f - (tb.top + tb.bottom) / 2f, badgeP)
            cx += boxW + stripH * 0.30f
        }
        val symMidY = stripBottom - stripH * 0.48f
        if (hasSegno) cx += drawScaledBravura(canvas, "\uE047", cx, symMidY, stripH * 0.94f, bravuraTypeface, symbolColor) + stripH * 0.26f
        if (hasCoda) cx += drawScaledBravura(canvas, "\uE048", cx, symMidY, stripH * 0.94f, bravuraTypeface, symbolColor) + stripH * 0.26f
        if (hasFermata) cx += drawScaledBravura(canvas, "\uE4C0", cx, symMidY, stripH * 0.88f, bravuraTypeface, symbolColor) + stripH * 0.24f
        if (!extraText.isNullOrBlank() && cx < maxRight - 6f) {
            val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTypeface; textSize = stripH * 0.78f; color = symbolColor }
            val avail = (maxRight - cx).coerceAtLeast(6f); val w = txtP.measureText(extraText)
            if (w > avail) txtP.textScaleX = (avail / w).coerceAtLeast(0.55f)
            val tb = Rect(); txtP.getTextBounds(extraText, 0, extraText.length, tb)
            canvas.drawText(extraText, cx, symMidY - (tb.top + tb.bottom) / 2f, txtP)
            cx += minOf(w, avail) + stripH * 0.2f
        }
        return (cx - startX).coerceAtLeast(0f)
    }

    fun measureTimeSignatureWidth(beats: Int, beatType: Int, barHeight: Float, chordTypeface: Typeface, maxWidth: Float): Float {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTypeface; textSize = (barHeight * 0.42f).coerceAtLeast(8f); textScaleX = 0.90f }
        return maxOf(p.measureText(beats.toString()), p.measureText(beatType.toString())).coerceAtMost(maxWidth)
    }

    fun drawTimeSignature(
        canvas: Canvas, beats: Int, beatType: Int, centerX: Float, barTop: Float, barBot: Float,
        chordTypeface: Typeface, color: Int, maxWidth: Float
    ) {
        val barH = (barBot - barTop).coerceAtLeast(16f); val midY = (barTop + barBot) / 2f
        val numStr = beats.toString(); val denStr = beatType.toString()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = chordTypeface; textSize = (barH * 0.42f).coerceAtLeast(8f); this.color = color; textAlign = Paint.Align.CENTER; textScaleX = 0.90f
        }
        val rawW = maxOf(p.measureText(numStr), p.measureText(denStr))
        if (rawW > maxWidth && maxWidth > 4f) p.textScaleX = (0.90f * (maxWidth / rawW)).coerceAtLeast(0.55f)
        val numB = Rect(); val denB = Rect()
        p.getTextBounds(numStr, 0, numStr.length, numB); p.getTextBounds(denStr, 0, denStr.length, denB)
        val gap = (barH * 0.045f).coerceAtLeast(1.5f)
        canvas.drawText(numStr, centerX, (midY - gap) - numB.bottom, p)
        canvas.drawText(denStr, centerX, (midY + gap) - denB.top, p)
    }

    fun drawBottomText(
        canvas: Canvas, text: String, leftLimit: Float, rightAnchor: Float,
        bandTop: Float, bandBottom: Float, chordTypeface: Typeface, color: Int
    ) {
        val bandH = (bandBottom - bandTop).coerceAtLeast(10f); val avail = (rightAnchor - leftLimit).coerceAtLeast(10f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = chordTypeface; textSize = (bandH * 0.88f).coerceAtLeast(10f); this.color = color; textAlign = Paint.Align.RIGHT
        }
        val w = p.measureText(text); if (w > avail) p.textScaleX = (avail / w).coerceAtLeast(0.55f)
        val b = Rect(); p.getTextBounds(text, 0, text.length, b)
        canvas.drawText(text, rightAnchor, (bandTop + bandBottom) / 2f - (b.top + b.bottom) / 2f, p)
    }

    fun drawRhythmSymbol(
        canvas: Canvas, symbol: MusicSymbolType, hasDot: Boolean,
        boxLeft: Float, boxTop: Float, boxWidth: Float, boxHeight: Float, bravuraTypeface: Typeface, color: Int
    ) {
        val cx = boxLeft + boxWidth / 2f
        val isRest = symbol == MusicSymbolType.WHOLE_REST || symbol == MusicSymbolType.HALF_REST ||
            symbol == MusicSymbolType.QUARTER_REST || symbol == MusicSymbolType.EIGHTH_REST || symbol == MusicSymbolType.SIXTEENTH_REST
        if (isRest) {
            val b = drawScaledRest(canvas, symbol.smuflChar, cx, boxTop + boxHeight * 0.52f,
                if (symbol == MusicSymbolType.WHOLE_REST || symbol == MusicSymbolType.HALF_REST) boxHeight * 0.30f else boxHeight * 0.64f,
                boxWidth * 0.78f, bravuraTypeface, color)
            if (hasDot) {
                val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
                val dotR = (boxHeight * 0.06f).coerceIn(1.2f, 2.8f)
                canvas.drawCircle((cx + b.width() / 2f + boxHeight * 0.09f).coerceAtMost(boxLeft + boxWidth - dotR - 1f), boxTop + boxHeight * 0.52f, dotR, dotP)
            }
            return
        }

        val stemTopY = boxTop + boxHeight * 0.12f; val slashTopY = boxTop + boxHeight * 0.50f; val slashBotY = boxTop + boxHeight * 0.86f
        val slashH = (slashBotY - slashTopY).coerceAtLeast(4f)
        val stemW = (boxHeight * 0.048f).coerceIn(1.0f, 2.2f); val beamW = (boxHeight * 0.10f).coerceIn(1.8f, 4.4f)
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
        val outlineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = (stemW * 1.25f).coerceAtLeast(1.2f) }
        val stemP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = stemW; strokeCap = Paint.Cap.BUTT }
        val beamP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = beamW; strokeCap = Paint.Cap.BUTT }
        val flagP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = (beamW * 0.85f).coerceAtLeast(1.4f); strokeCap = Paint.Cap.ROUND }

        fun drawSlash(centerX: Float, top: Float, bot: Float, dx: Float, thick: Float, filled: Boolean) {
            val lx = centerX - dx * 0.5f; val rx = centerX + dx * 0.5f
            val path = Path().apply { moveTo(lx, bot); lineTo(lx + thick, bot); lineTo(rx + thick, top); lineTo(rx, top); close() }
            canvas.drawPath(path, if (filled) fillP else outlineP)
        }

        var dotAnchorX = cx; var dotAnchorY = (slashTopY + slashBotY) * 0.5f
        when (symbol) {
            MusicSymbolType.WHOLE_NOTE -> {
                val dx = (slashH * 1.05f).coerceAtMost(boxWidth * 0.52f); val thick = (slashH * 0.48f).coerceIn(2.2f, 5.4f)
                val wTop = boxTop + boxHeight * 0.34f; val wBot = boxTop + boxHeight * 0.72f
                drawSlash(cx - thick * 0.35f, wTop, wBot, dx, thick, false)
                dotAnchorX = cx + dx * 0.5f + thick * 0.7f + boxHeight * 0.08f; dotAnchorY = (wTop + wBot) * 0.5f
            }
            MusicSymbolType.HALF_NOTE -> {
                val dx = (slashH * 1.00f).coerceAtMost(boxWidth * 0.50f); val thick = (slashH * 0.46f).coerceIn(2.0f, 5.0f)
                drawSlash(cx - thick * 0.35f, slashTopY, slashBotY, dx, thick, false)
                val sx = cx - thick * 0.35f + dx * 0.5f + thick - stemW * 0.5f
                canvas.drawLine(sx, slashTopY, sx, stemTopY, stemP); dotAnchorX = sx + boxHeight * 0.10f
            }
            MusicSymbolType.TWO_EIGHTH_NOTES, MusicSymbolType.TWO_SIXTEENTH_NOTES -> {
                val dx = (slashH * 0.68f).coerceAtMost(boxWidth * 0.24f); val thick = (slashH * 0.34f).coerceIn(1.5f, 3.8f)
                val halfSpan = ((boxWidth - dx - thick) * 0.34f).coerceIn(dx * 0.55f, dx * 0.95f)
                val cx1 = cx - halfSpan; val cx2 = cx + halfSpan
                drawSlash(cx1, slashTopY, slashBotY, dx, thick, true); drawSlash(cx2, slashTopY, slashBotY, dx, thick, true)
                val sx1 = cx1 + dx * 0.5f + thick - stemW * 0.5f; val sx2 = cx2 + dx * 0.5f + thick - stemW * 0.5f
                canvas.drawLine(sx1, slashTopY, sx1, stemTopY, stemP); canvas.drawLine(sx2, slashTopY, sx2, stemTopY, stemP)
                canvas.drawLine(sx1 - stemW * 0.5f, stemTopY + beamW * 0.5f, sx2 + stemW * 0.5f, stemTopY + beamW * 0.5f, beamP)
                if (symbol == MusicSymbolType.TWO_SIXTEENTH_NOTES) canvas.drawLine(sx1 - stemW * 0.5f, stemTopY + beamW * 1.9f, sx2 + stemW * 0.5f, stemTopY + beamW * 1.9f, beamP)
                dotAnchorX = sx2 + boxHeight * 0.08f
            }
            MusicSymbolType.EIGHTH_TRIPLET -> {
                val triTopY = boxTop + boxHeight * 0.28f; val dx = (slashH * 0.46f).coerceAtMost(boxWidth * 0.16f); val thick = (slashH * 0.28f).coerceIn(1.3f, 3.2f)
                val span = ((boxWidth - dx - thick) * 0.36f).coerceIn(dx * 0.65f, dx * 1.10f)
                val stems = listOf(cx - span, cx, cx + span).map { x0 ->
                    drawSlash(x0, slashTopY, slashBotY, dx, thick, true)
                    val sx = x0 + dx * 0.5f + thick - stemW * 0.5f; canvas.drawLine(sx, slashTopY, sx, triTopY, stemP); sx
                }
                canvas.drawLine(stems.first() - stemW * 0.5f, triTopY + beamW * 0.45f, stems.last() + stemW * 0.5f, triTopY + beamW * 0.45f, beamP)
                val numP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; textSize = (boxHeight * 0.24f).coerceAtLeast(6f); textAlign = Paint.Align.CENTER; isFakeBoldText = true }
                val nb = Rect(); numP.getTextBounds("3", 0, 1, nb)
                canvas.drawText("3", (stems.first() + stems.last()) / 2f, (triTopY - 1f).coerceAtLeast(boxTop + nb.height()), numP)
                dotAnchorX = stems.last() + boxHeight * 0.08f
            }
            MusicSymbolType.REST_AND_EIGHTH, MusicSymbolType.REST_AND_SIXTEENTH -> {
                val restGlyph = if (symbol == MusicSymbolType.REST_AND_EIGHTH) "\uE4E6" else "\uE4E7"
                drawScaledRest(canvas, restGlyph, boxLeft + boxWidth * 0.27f, boxTop + boxHeight * 0.56f, boxHeight * 0.54f, boxWidth * 0.38f, bravuraTypeface, color)
                val dx = (slashH * 0.56f).coerceAtMost(boxWidth * 0.24f); val thick = (slashH * 0.32f).coerceIn(1.4f, 3.4f)
                val rx = boxLeft + boxWidth * 0.68f; drawSlash(rx, slashTopY, slashBotY, dx, thick, true)
                val sx = rx + dx * 0.5f + thick - stemW * 0.5f; canvas.drawLine(sx, slashTopY, sx, stemTopY, stemP)
                val fdx = dx * 0.72f; val fdy = slashH * 0.50f; canvas.drawLine(sx, stemTopY, sx + fdx, stemTopY + fdy, flagP)
                if (symbol == MusicSymbolType.REST_AND_SIXTEENTH) canvas.drawLine(sx, stemTopY + beamW * 1.65f, sx + fdx, stemTopY + beamW * 1.65f + fdy, flagP)
                dotAnchorX = sx + boxHeight * 0.08f
            }
            else -> {
                val dx = (slashH * 0.72f).coerceAtMost(boxWidth * 0.42f); val thick = (slashH * 0.34f).coerceIn(1.6f, 4.0f)
                drawSlash(cx, slashTopY, slashBotY, dx, thick, true)
                val sx = cx + dx * 0.5f + thick - stemW * 0.5f; canvas.drawLine(sx, slashTopY, sx, stemTopY, stemP)
                if (symbol == MusicSymbolType.EIGHTH_NOTE || symbol == MusicSymbolType.SIXTEENTH_NOTE) {
                    val fdx = dx * 0.78f; val fdy = slashH * 0.55f; canvas.drawLine(sx, stemTopY, sx + fdx, stemTopY + fdy, flagP)
                    if (symbol == MusicSymbolType.SIXTEENTH_NOTE) canvas.drawLine(sx, stemTopY + beamW * 1.75f, sx + fdx, stemTopY + beamW * 1.75f + fdy, flagP)
                }
                dotAnchorX = sx + boxHeight * 0.08f
            }
        }
        if (hasDot) {
            val dotR = (boxHeight * 0.06f).coerceIn(1.2f, 2.8f)
            canvas.drawCircle(dotAnchorX.coerceAtMost(boxLeft + boxWidth - dotR - 1f), dotAnchorY, dotR, fillP)
        }
    }

    private fun drawScaledRest(canvas: Canvas, glyph: String, cx: Float, midY: Float, desiredH: Float, maxW: Float, tf: Typeface, color: Int): Rect {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 64f; this.color = color }
        val b = Rect(); p.getTextBounds(glyph, 0, glyph.length, b)
        p.textSize = 64f * (desiredH / b.height().toFloat().coerceAtLeast(1f)); p.getTextBounds(glyph, 0, glyph.length, b)
        if (b.width() > maxW && b.width() > 1) { p.textSize *= (maxW / b.width()); p.getTextBounds(glyph, 0, glyph.length, b) }
        canvas.drawText(glyph, cx - (b.left + b.right) / 2f, midY - (b.top + b.bottom) / 2f, p); return b
    }

    private fun drawScaledBravura(canvas: Canvas, glyph: String, x: Float, midY: Float, targetH: Float, tf: Typeface, color: Int): Float {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 64f; this.color = color }
        val b = Rect(); p.getTextBounds(glyph, 0, glyph.length, b)
        p.textSize = 64f * (targetH / b.height().toFloat().coerceAtLeast(1f)); p.getTextBounds(glyph, 0, glyph.length, b)
        canvas.drawText(glyph, x - b.left, midY - (b.top + b.bottom) / 2f, p); return b.width().toFloat()
    }

    fun drawMeasureChords(
        canvas: Canvas, chords: List<ChordSymbol>, innerLeft: Float, innerRight: Float,
        midY: Float, barHeight: Float, chordTypeface: Typeface, bravuraTypeface: Typeface,
        color: Int, hasEndingLabel: Boolean = false
    ) {
        if (chords.isEmpty()) return
        val availW = (innerRight - innerLeft).coerceAtLeast(10f); val n = chords.size
        val hasAnyBass = chords.any { it.bassStep != null }
        val capProbeB = Rect(); makePaint(chordTypeface, 100f, 1f, 0).getTextBounds("A", 0, 1, capProbeB)
        val capRatio = (capProbeB.height().toFloat() / 100f).coerceIn(0.50f, 0.90f)
        val targetCapFraction = when { hasEndingLabel && hasAnyBass -> 0.56f; hasEndingLabel -> 0.68f; hasAnyBass -> 0.62f; else -> 0.88f }
        var baseSize = ((barHeight * targetCapFraction) / capRatio).coerceAtLeast(9f)
        var scaleX = if (n >= 3) 0.64f else 0.72f
        val minGap = (baseSize * 0.14f).coerceAtLeast(2.2f); val minReadableScaleX = 0.36f
        var measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) }
        var sumChordsW = measured.sumOf { it.totalWidth.toDouble() }.toFloat()
        val totalGapsW = minGap * (n - 1)
        if (sumChordsW + totalGapsW > availW) {
            val neededScaleX = scaleX * ((availW - totalGapsW).coerceAtLeast(availW * 0.72f) / sumChordsW.coerceAtLeast(1f))
            if (neededScaleX >= minReadableScaleX) { scaleX = neededScaleX; measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) } }
            else {
                scaleX = minReadableScaleX; measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) }
                sumChordsW = measured.sumOf { it.totalWidth.toDouble() }.toFloat()
                val targetW = (availW - (minGap * 0.6f).coerceAtLeast(1.8f) * (n - 1)).coerceAtLeast(availW * 0.68f)
                baseSize *= (targetW / sumChordsW.coerceAtLeast(1f)).coerceIn(0.45f, 1f)
                measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) }
            }
        }
        val finalSumW = measured.sumOf { it.totalWidth.toDouble() }.toFloat()
        val stepGap = if (n > 1) (availW - finalSumW).coerceAtLeast(0f) / n else 0f
        val centerOffsetY = if (hasEndingLabel) barHeight * 0.10f else 0f
        var cursorX = innerLeft
        measured.forEachIndexed { idx, m ->
            val visualBot = if (hasAnyBass) m.capBottom + m.rootCapH * 0.44f else m.capBottom
            drawSingleChord(canvas, m, cursorX, (midY + centerOffsetY) - (m.capTop + visualBot) / 2f, chordTypeface, bravuraTypeface, color)
            cursorX += m.totalWidth + if (idx < n - 1) stepGap else 0f
        }
    }

    private fun measureChord(chord: ChordSymbol, baseSize: Float, scaleX: Float, chordTf: Typeface, bravuraTf: Typeface): ChordMetrics {
        if (chord.rootStep == "/") {
            val w = baseSize * 0.34f
            return ChordMetrics(chord, baseSize, scaleX, baseSize * 0.68f, -baseSize * 0.68f, 0f, w, 0f, emptyList(), 0f, 0f, w)
        }
        val rootPaint = makePaint(chordTf, baseSize, scaleX, 0)
        val capBounds = Rect(); rootPaint.getTextBounds("A", 0, 1, capBounds)
        val rootCapH = capBounds.height().toFloat().coerceAtLeast(baseSize * 0.68f)
        val rootWidth = rootPaint.measureText(chord.rootStep)
        val rootAccWidth = if (chord.rootAlter != 0) baseSize * 0.02f + measureAccidentalWidth(chord.rootAlter, rootCapH, chordTf, bravuraTf, scaleX) else 0f
        val cleanQual = normalizeTriangle7(chord.qualityText)
        val tokens = tokenizeQuality(cleanQual)
        val qualSize = baseSize * 0.48f
        val qualPaint = makePaint(chordTf, qualSize, scaleX, 0); val halfDimPaint = makePaint(chordTf, baseSize * 0.58f, scaleX, 0); val dimPaint = makePaint(chordTf, baseSize * 0.48f, scaleX, 0)
        var qualW = 0f
        tokens.forEachIndexed { i, tok ->
            if (i > 0 && tok is QualityToken.DimSymbol) qualW += baseSize * 0.02f
            qualW += when (tok) {
                is QualityToken.MinorDash -> baseSize * 0.26f * scaleX + baseSize * 0.04f
                is QualityToken.Text -> qualPaint.measureText(tok.text)
                is QualityToken.DimSymbol -> {
                    val p = if (tok.symbol == "ø") halfDimPaint else dimPaint
                    val b = Rect(); p.getTextBounds(tok.symbol, 0, tok.symbol.length, b); b.width().toFloat() + baseSize * 0.03f
                }
                is QualityToken.Accidental -> measureAccidentalWidth(tok.alter, rootCapH * 0.54f, chordTf, bravuraTf, scaleX) + baseSize * 0.015f
            }
        }
        val endsWithDim = tokens.lastOrNull() is QualityToken.DimSymbol
        val hasBass = chord.bassStep != null
        val bassLeadGap = if (hasBass) when {
            endsWithDim -> -minOf(qualW * 0.90f, baseSize * 0.28f)
            tokens.isEmpty() && chord.rootAlter == 0 -> -baseSize * 0.08f
            else -> -baseSize * 0.05f
        } else 0f
        val bassSize = baseSize * 0.48f; val bassPaint = makePaint(chordTf, bassSize, scaleX, 0)
        val bassPrefixWidth = if (hasBass) bassPaint.measureText("/${chord.bassStep}") else 0f
        val bassAccWidth = if (hasBass && chord.bassAlter != 0) {
            val bb = Rect(); bassPaint.getTextBounds("A", 0, 1, bb)
            baseSize * 0.015f + measureAccidentalWidth(chord.bassAlter, bb.height().toFloat().coerceAtLeast(bassSize * 0.68f), chordTf, bravuraTf, scaleX)
        } else 0f
        val mainEnd = rootWidth + rootAccWidth + qualW
        return ChordMetrics(chord, baseSize, scaleX, rootCapH, capBounds.top.toFloat(), capBounds.bottom.toFloat(), rootWidth, rootAccWidth, tokens, bassLeadGap, bassPrefixWidth, maxOf(mainEnd, mainEnd + bassLeadGap + bassPrefixWidth + bassAccWidth))
    }

    private fun drawSingleChord(canvas: Canvas, m: ChordMetrics, startX: Float, baselineY: Float, chordTf: Typeface, bravuraTf: Typeface, color: Int) {
        if (m.symbol.rootStep == "/") {
            // Barra oblicua / contenida estrictamente dentro de la celda
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = (m.rootCapH * 0.11f).coerceIn(1.5f, 3.5f); strokeCap = Paint.Cap.ROUND }
            val topY = baselineY - m.rootCapH * 0.78f
            val botY = baselineY - m.rootCapH * 0.12f
            canvas.drawLine(startX + m.rootWidth * 0.18f, botY, startX + m.rootWidth * 0.82f, topY, p)
            return
        }
        var cx = startX
        canvas.drawText(m.symbol.rootStep, cx, baselineY, makePaint(chordTf, m.baseSize, m.scaleX, color)); cx += m.rootWidth
        if (m.symbol.rootAlter != 0) {
            cx += m.baseSize * 0.02f
            cx += drawAccidental(canvas, m.symbol.rootAlter, cx, baselineY - m.rootCapH * 0.46f, m.rootCapH, chordTf, bravuraTf, m.scaleX, color)
        }
        // Todas las tensiones, números y signos en la mitad superior
        val qualSize = m.baseSize * 0.48f
        val qualPaint = makePaint(chordTf, qualSize, m.scaleX, color); val halfDimPaint = makePaint(chordTf, m.baseSize * 0.58f, m.scaleX, color); val dimPaint = makePaint(chordTf, m.baseSize * 0.48f, m.scaleX, color)
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = (m.rootCapH * 0.095f).coerceAtLeast(1.6f); strokeCap = Paint.Cap.ROUND }
        val upperBaselineY = baselineY - m.rootCapH * 0.44f

        m.qualityTokens.forEachIndexed { i, tok ->
            if (i > 0 && tok is QualityToken.DimSymbol) cx += m.baseSize * 0.02f
            when (tok) {
                is QualityToken.MinorDash -> {
                    val dashW = m.baseSize * 0.24f * m.scaleX; val dashY = baselineY - m.rootCapH * 0.52f
                    canvas.drawLine(cx + m.baseSize * 0.02f, dashY, cx + m.baseSize * 0.02f + dashW, dashY, dashPaint); cx += dashW + m.baseSize * 0.05f
                }
                is QualityToken.Text -> { canvas.drawText(tok.text, cx, upperBaselineY, qualPaint); cx += qualPaint.measureText(tok.text) }
                is QualityToken.DimSymbol -> {
                    val p = if (tok.symbol == "ø") halfDimPaint else dimPaint
                    val b = Rect(); p.getTextBounds(tok.symbol, 0, tok.symbol.length, b)
                    val dy = if (tok.symbol == "ø") (baselineY - m.rootCapH * 0.70f) - (b.top + b.bottom) / 2f else (baselineY - m.rootCapH * 0.56f) - b.bottom
                    canvas.drawText(tok.symbol, cx - b.left + m.baseSize * 0.01f, dy, p); cx += b.width().toFloat() + m.baseSize * 0.03f
                }
                is QualityToken.Accidental -> cx += drawAccidental(canvas, tok.alter, cx, baselineY - m.rootCapH * 0.46f, m.rootCapH * 0.72f, chordTf, bravuraTf, m.scaleX, color) + m.baseSize * 0.015f
            }
        }
        m.symbol.bassStep?.let { bs ->
            cx += m.bassLeadGap
            val bassSize = m.baseSize * 0.48f; val bassPaint = makePaint(chordTf, bassSize, m.scaleX, color)
            val bassBaselineY = baselineY + m.rootCapH * 0.44f
            canvas.drawText("/$bs", cx, bassBaselineY, bassPaint); cx += m.bassPrefixWidth
            if (m.symbol.bassAlter != 0) {
                cx += m.baseSize * 0.015f
                val bb = Rect(); bassPaint.getTextBounds("A", 0, 1, bb)
                val bCapH = bb.height().toFloat().coerceAtLeast(bassSize * 0.68f)
                drawAccidental(canvas, m.symbol.bassAlter, cx, bassBaselineY - bCapH * 0.42f, bCapH, chordTf, bravuraTf, m.scaleX, color)
            }
        }
    }

    private fun normalizeTriangle7(q: String): String = when (q) {
        "Δ7" -> "Δ"; "-Δ7" -> "-Δ"; "oΔ7" -> "oΔ"
        else -> if (q.startsWith("Δ7") && q.length > 2 && !q[2].isDigit()) "Δ" + q.substring(2) else q
    }

    private fun computeAccidentalPaint(alter: Int, refCapH: Float, chordTf: Typeface, bravuraTf: Typeface, scaleX: Float, color: Int): Triple<Paint, String, Rect> {
        val (tf, glyph) = when {
            alter >= 2 -> bravuraTf to "\uE263"
            alter <= -2 -> bravuraTf to "\uE264"
            else -> {
                val uni = if (alter > 0) "\u266F" else "\u266D"
                if (Paint().apply { typeface = chordTf }.hasGlyph(uni)) chordTf to uni
                else bravuraTf to (if (alter > 0) "\uE262" else "\uE260")
            }
        }
        val targetH = when {
            alter >= 2 -> refCapH * 0.36f; alter <= -2 -> refCapH * 0.54f
            alter < 0 -> refCapH * 0.54f; else -> refCapH * 0.46f
        }
        val paint = makePaint(tf, 64f, scaleX, color); val bounds = Rect(); paint.getTextBounds(glyph, 0, glyph.length, bounds)
        paint.textSize = 64f * (targetH / bounds.height().toFloat().coerceAtLeast(1f))
        paint.getTextBounds(glyph, 0, glyph.length, bounds)
        return Triple(paint, glyph, bounds)
    }

    private fun measureAccidentalWidth(alter: Int, refCapH: Float, chordTf: Typeface, bravuraTf: Typeface, scaleX: Float): Float =
        computeAccidentalPaint(alter, refCapH, chordTf, bravuraTf, scaleX, 0).third.width().toFloat()

    private fun drawAccidental(canvas: Canvas, alter: Int, x: Float, bottomY: Float, refCapH: Float, chordTf: Typeface, bravuraTf: Typeface, scaleX: Float, color: Int): Float {
        val (paint, glyph, bounds) = computeAccidentalPaint(alter, refCapH, chordTf, bravuraTf, scaleX, color)
        canvas.drawText(glyph, x - bounds.left, bottomY - bounds.bottom, paint); return bounds.width().toFloat()
    }

    private fun tokenizeQuality(quality: String): List<QualityToken> {
        if (quality.isEmpty()) return emptyList()
        val out = mutableListOf<QualityToken>(); val buf = StringBuilder()
        fun flush() { if (buf.isNotEmpty()) { out.add(QualityToken.Text(buf.toString())); buf.clear() } }
        for (i in quality.indices) {
            val ch = quality[i]; val prev = quality.getOrNull(i - 1); val next = quality.getOrNull(i + 1)
            when {
                ch == '-' && i == 0 -> { flush(); out.add(QualityToken.MinorDash) }
                ch == 'ø' -> { flush(); out.add(QualityToken.DimSymbol("ø")) }
                ch == '°' -> { flush(); out.add(QualityToken.DimSymbol("o")) }
                ch == 'o' && (prev == null || !prev.isLetter()) -> { flush(); out.add(QualityToken.DimSymbol("o")) }
                ch == '#' -> { flush(); out.add(QualityToken.Accidental(1)) }
                ch == 'b' && (next != null && next.isDigit()) -> { flush(); out.add(QualityToken.Accidental(-1)) }
                else -> buf.append(ch)
            }
        }
        flush(); return out
    }

    private fun makePaint(tf: Typeface, size: Float, sx: Float, color: Int): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = size; textScaleX = sx; this.color = color }
}
