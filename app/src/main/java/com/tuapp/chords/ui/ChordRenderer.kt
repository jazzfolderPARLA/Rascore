package com.tuapp.chords.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.tuapp.chords.data.MusicSymbolType
import com.tuapp.chords.parser.ChordSymbol

object ChordRenderer {

    private sealed interface QualityToken {
        data class Text(val text: String) : QualityToken
        data class DimSymbol(val symbol: String) : QualityToken
        data class Accidental(val alter: Int) : QualityToken
    }

    private data class ChordMetrics(
        val symbol: ChordSymbol,
        val baseSize: Float,
        val scaleX: Float,
        val rootCapH: Float,
        val rootWidth: Float,
        val rootAccWidth: Float,
        val qualityTokens: List<QualityToken>,
        val qualityWidth: Float,
        val endsWithDim: Boolean,
        val bassLeadGap: Float,
        val bassPrefixWidth: Float,
        val bassAccWidth: Float,
        val totalWidth: Float
    )

    fun drawTopStrip(
        canvas: Canvas,
        rehearsalMark: String?,
        hasSegno: Boolean,
        hasCoda: Boolean,
        extraText: String?,
        startX: Float,
        maxRight: Float,
        stripTop: Float,
        stripBottom: Float,
        chordTypeface: Typeface,
        bravuraTypeface: Typeface,
        badgeBgColor: Int,
        badgeTextColor: Int,
        symbolColor: Int
    ) {
        val stripH = (stripBottom - stripTop).coerceAtLeast(8f)
        val midY = (stripTop + stripBottom) / 2f
        var cx = startX

        if (!rehearsalMark.isNullOrBlank()) {
            val badgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = chordTypeface
                textSize = stripH * 0.80f
                color = badgeTextColor
            }
            val tb = Rect()
            badgeP.getTextBounds(rehearsalMark, 0, rehearsalMark.length, tb)
            val padX = stripH * 0.28f
            val boxW = badgeP.measureText(rehearsalMark) + padX * 2f
            val boxRect = RectF(cx, stripTop + stripH * 0.04f, cx + boxW, stripBottom - stripH * 0.04f)
            val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = badgeBgColor; style = Paint.Style.FILL }
            val radius = stripH * 0.18f
            canvas.drawRoundRect(boxRect, radius, radius, bgP)
            val textY = midY - (tb.top + tb.bottom) / 2f
            canvas.drawText(rehearsalMark, cx + padX, textY, badgeP)
            cx += boxW + stripH * 0.36f
        }

        if (hasSegno) {
            cx += drawScaledBravuraSymbol(
                canvas = canvas,
                glyph = "\uE047",
                x = cx,
                midY = midY,
                targetHeight = stripH * 0.92f,
                bravuraTypeface = bravuraTypeface,
                color = symbolColor
            ) + stripH * 0.30f
        }

        if (hasCoda) {
            cx += drawScaledBravuraSymbol(
                canvas = canvas,
                glyph = "\uE048",
                x = cx,
                midY = midY,
                targetHeight = stripH * 0.92f,
                bravuraTypeface = bravuraTypeface,
                color = symbolColor
            ) + stripH * 0.30f
        }

        if (!extraText.isNullOrBlank() && cx < maxRight - 6f) {
            val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = chordTypeface
                textSize = stripH * 0.72f
                color = symbolColor
            }
            val avail = (maxRight - cx).coerceAtLeast(6f)
            val w = txtP.measureText(extraText)
            if (w > avail) txtP.textScaleX = (avail / w).coerceAtLeast(0.55f)
            val tb = Rect()
            txtP.getTextBounds(extraText, 0, extraText.length, tb)
            canvas.drawText(extraText, cx, midY - (tb.top + tb.bottom) / 2f, txtP)
        }
    }

    fun measureTimeSignatureWidth(
        beats: Int,
        beatType: Int,
        barHeight: Float,
        chordTypeface: Typeface,
        maxWidth: Float
    ): Float {
        val numStr = beats.toString()
        val denStr = beatType.toString()
        val tsSize = (barHeight * 0.38f).coerceAtLeast(8f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = chordTypeface
            textSize = tsSize
            textScaleX = 0.90f
        }
        val rawW = maxOf(p.measureText(numStr), p.measureText(denStr))
        return rawW.coerceAtMost(maxWidth)
    }

    fun drawTimeSignature(
        canvas: Canvas,
        beats: Int,
        beatType: Int,
        centerX: Float,
        barTop: Float,
        barBot: Float,
        chordTypeface: Typeface,
        color: Int,
        maxWidth: Float
    ) {
        val barH = (barBot - barTop).coerceAtLeast(16f)
        val midY = (barTop + barBot) / 2f
        val numStr = beats.toString()
        val denStr = beatType.toString()
        val tsSize = (barH * 0.38f).coerceAtLeast(8f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = chordTypeface
            textSize = tsSize
            this.color = color
            textAlign = Paint.Align.CENTER
            textScaleX = 0.90f
        }
        val rawW = maxOf(p.measureText(numStr), p.measureText(denStr))
        if (rawW > maxWidth && maxWidth > 4f) {
            p.textScaleX = (0.90f * (maxWidth / rawW)).coerceAtLeast(0.55f)
        }

        val numB = Rect()
        val denB = Rect()
        p.getTextBounds(numStr, 0, numStr.length, numB)
        p.getTextBounds(denStr, 0, denStr.length, denB)

        val gap = (barH * 0.045f).coerceAtLeast(1.5f)
        val numY = (midY - gap) - numB.bottom
        val denY = (midY + gap) - denB.top

        canvas.drawText(numStr, centerX, numY, p)
        canvas.drawText(denStr, centerX, denY, p)
    }

    fun drawBottomText(
        canvas: Canvas,
        text: String,
        leftLimit: Float,
        rightAnchor: Float,
        bandTop: Float,
        bandBottom: Float,
        chordTypeface: Typeface,
        color: Int
    ) {
        val bandH = (bandBottom - bandTop).coerceAtLeast(8f)
        val avail = (rightAnchor - leftLimit).coerceAtLeast(10f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = chordTypeface
            textSize = (bandH * 0.86f).coerceAtLeast(8.5f)
            this.color = color
            textAlign = Paint.Align.RIGHT
        }
        val w = p.measureText(text)
        if (w > avail) {
            p.textScaleX = (avail / w).coerceAtLeast(0.55f)
        }
        val b = Rect()
        p.getTextBounds(text, 0, text.length, b)
        val midY = (bandTop + bandBottom) / 2f
        canvas.drawText(text, rightAnchor, midY - (b.top + b.bottom) / 2f, p)
    }

    fun drawRhythmSymbol(
        canvas: Canvas,
        symbol: MusicSymbolType,
        hasDot: Boolean,
        boxLeft: Float,
        boxTop: Float,
        boxWidth: Float,
        boxHeight: Float,
        bravuraTypeface: Typeface,
        color: Int
    ) {
        val cx = boxLeft + boxWidth / 2f
        val topY = boxTop + boxHeight * 0.12f
        val botY = boxTop + boxHeight * 0.84f
        val targetStemH = (botY - topY).coerceAtLeast(6f)
        val ry = (boxHeight * 0.115f).coerceAtLeast(1.5f)
        val rx = ry * 1.42f

        var dotAnchorX = cx + rx * 1.4f
        var dotAnchorY = botY - ry

        if (symbol == MusicSymbolType.TWO_EIGHTH_NOTES || symbol == MusicSymbolType.TWO_SIXTEENTH_NOTES) {
            val isSixteenth = symbol == MusicSymbolType.TWO_SIXTEENTH_NOTES
            val maxSpread = (boxWidth * 0.24f).coerceAtMost(rx * 1.65f)
            val cx1 = cx - maxSpread
            val cx2 = cx + maxSpread
            val cy = botY - ry
            val stemW = (boxHeight * 0.048f).coerceIn(1f, 3f)
            val beamW = (boxHeight * 0.095f).coerceIn(1.6f, 6f)

            val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
            val stemP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = stemW; strokeCap = Paint.Cap.BUTT }
            val beamP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = beamW; strokeCap = Paint.Cap.BUTT }

            canvas.save()
            canvas.rotate(-18f, cx1, cy)
            canvas.drawOval(cx1 - rx, cy - ry, cx1 + rx, cy + ry, fillP)
            canvas.restore()

            canvas.save()
            canvas.rotate(-18f, cx2, cy)
            canvas.drawOval(cx2 - rx, cy - ry, cx2 + rx, cy + ry, fillP)
            canvas.restore()

            val stemX1 = cx1 + rx * 0.85f
            val stemX2 = cx2 + rx * 0.85f
            canvas.drawLine(stemX1, cy, stemX1, topY, stemP)
            canvas.drawLine(stemX2, cy, stemX2, topY, stemP)
            canvas.drawLine(stemX1 - stemW / 2f, topY + beamW / 2f, stemX2 + stemW / 2f, topY + beamW / 2f, beamP)
            if (isSixteenth) {
                val beam2Y = topY + beamW * 1.85f
                canvas.drawLine(stemX1 - stemW / 2f, beam2Y, stemX2 + stemW / 2f, beam2Y, beamP)
            }
            dotAnchorX = cx2 + rx + boxHeight * 0.09f
            dotAnchorY = cy
        } else {
            val glyph = symbol.smuflChar
            val probeSize = 64f
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = bravuraTypeface
                textSize = probeSize
                this.color = color
            }
            val b = Rect()
            p.getTextBounds(glyph, 0, glyph.length, b)
            val measuredH = b.height().toFloat().coerceAtLeast(1f)

            val desiredH = when (symbol) {
                MusicSymbolType.WHOLE_NOTE -> boxHeight * 0.28f
                MusicSymbolType.WHOLE_REST, MusicSymbolType.HALF_REST -> boxHeight * 0.30f
                MusicSymbolType.QUARTER_REST, MusicSymbolType.EIGHTH_REST, MusicSymbolType.SIXTEENTH_REST -> boxHeight * 0.62f
                else -> targetStemH
            }
            p.textSize = probeSize * (desiredH / measuredH)
            p.getTextBounds(glyph, 0, glyph.length, b)
            val maxGlyphW = boxWidth * 0.82f
            if (b.width() > maxGlyphW && b.width() > 1) {
                p.textSize *= (maxGlyphW / b.width())
                p.getTextBounds(glyph, 0, glyph.length, b)
            }

            val drawX = cx - (b.left + b.right) / 2f
            val drawY = when (symbol) {
                MusicSymbolType.HALF_NOTE, MusicSymbolType.QUARTER_NOTE,
                MusicSymbolType.EIGHTH_NOTE, MusicSymbolType.SIXTEENTH_NOTE -> botY - b.bottom
                MusicSymbolType.WHOLE_NOTE -> (botY - ry) - (b.top + b.bottom) / 2f
                else -> (boxTop + boxHeight * 0.50f) - (b.top + b.bottom) / 2f
            }
            canvas.drawText(glyph, drawX, drawY, p)

            dotAnchorX = cx + b.width() / 2f + boxHeight * 0.09f
            dotAnchorY = when (symbol) {
                MusicSymbolType.HALF_NOTE, MusicSymbolType.QUARTER_NOTE,
                MusicSymbolType.EIGHTH_NOTE, MusicSymbolType.SIXTEENTH_NOTE -> botY - ry
                else -> boxTop + boxHeight * 0.50f
            }
        }

        if (hasDot) {
            val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
            val dotR = (boxHeight * 0.065f).coerceIn(1.2f, 3.2f)
            canvas.drawCircle(dotAnchorX.coerceAtMost(boxLeft + boxWidth - dotR - 1f), dotAnchorY, dotR, dotP)
        }
    }

    private fun drawScaledBravuraSymbol(
        canvas: Canvas,
        glyph: String,
        x: Float,
        midY: Float,
        targetHeight: Float,
        bravuraTypeface: Typeface,
        color: Int
    ): Float {
        val probeSize = 64f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bravuraTypeface
            textSize = probeSize
            this.color = color
        }
        val b = Rect()
        p.getTextBounds(glyph, 0, glyph.length, b)
        val measuredH = b.height().toFloat().coerceAtLeast(1f)
        p.textSize = probeSize * (targetHeight / measuredH)
        p.getTextBounds(glyph, 0, glyph.length, b)
        val drawX = x - b.left
        val drawY = midY - (b.top + b.bottom) / 2f
        canvas.drawText(glyph, drawX, drawY, p)
        return b.width().toFloat()
    }

    fun drawMeasureChords(
        canvas: Canvas,
        chords: List<ChordSymbol>,
        innerLeft: Float,
        innerRight: Float,
        midY: Float,
        barHeight: Float,
        chordTypeface: Typeface,
        bravuraTypeface: Typeface,
        color: Int
    ) {
        if (chords.isEmpty()) return
        val availW = (innerRight - innerLeft).coerceAtLeast(10f)
        val n = chords.size

        var baseSize = when {
            n >= 4 -> barHeight * 0.42f
            n == 3 -> barHeight * 0.45f
            n == 2 -> barHeight * 0.49f
            else -> barHeight * 0.53f
        }.coerceAtLeast(8f)

        var scaleX = 0.86f
        val minGap = (baseSize * 0.20f).coerceAtLeast(2.5f)
        val minReadableScaleX = 0.44f

        var measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) }
        var sumChordsW = measured.sumOf { it.totalWidth.toDouble() }.toFloat()
        var totalGapsW = minGap * (n - 1)

        if (sumChordsW + totalGapsW > availW) {
            val targetChordsW = (availW - totalGapsW).coerceAtLeast(availW * 0.72f)
            val neededScaleX = scaleX * (targetChordsW / sumChordsW.coerceAtLeast(1f))
            if (neededScaleX >= minReadableScaleX) {
                scaleX = neededScaleX
                measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) }
            } else {
                scaleX = minReadableScaleX
                measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) }
                sumChordsW = measured.sumOf { it.totalWidth.toDouble() }.toFloat()
                val compressedGap = (minGap * 0.6f).coerceAtLeast(1.8f) * (n - 1)
                val targetW = (availW - compressedGap).coerceAtLeast(availW * 0.68f)
                val sizeFactor = (targetW / sumChordsW.coerceAtLeast(1f)).coerceIn(0.45f, 1f)
                baseSize *= sizeFactor
                measured = chords.map { measureChord(it, baseSize, scaleX, chordTypeface, bravuraTypeface) }
            }
        }

        val finalSumW = measured.sumOf { it.totalWidth.toDouble() }.toFloat()
        val hasAnyBass = chords.any { it.bassStep != null }
        val extraSpace = (availW - finalSumW).coerceAtLeast(0f)
        val stepGap = if (n > 1) extraSpace / n else 0f

        var cursorX = innerLeft
        measured.forEachIndexed { idx, m ->
            val baselineY = if (hasAnyBass) {
                midY + m.rootCapH * 0.24f
            } else {
                midY + m.rootCapH * 0.46f
            }
            drawSingleChord(canvas, m, cursorX, baselineY, chordTypeface, bravuraTypeface, color)
            cursorX += m.totalWidth + if (idx < n - 1) stepGap else 0f
        }
    }

    private fun measureChord(
        chord: ChordSymbol,
        baseSize: Float,
        scaleX: Float,
        chordTf: Typeface,
        bravuraTf: Typeface
    ): ChordMetrics {
        val rootPaint = makePaint(chordTf, baseSize, scaleX, 0)
        val capBounds = Rect()
        rootPaint.getTextBounds("A", 0, 1, capBounds)
        val rootCapH = capBounds.height().toFloat().coerceAtLeast(baseSize * 0.68f)

        val rootWidth = rootPaint.measureText(chord.rootStep)
        val rootAccGap = if (chord.rootAlter != 0) baseSize * 0.03f else 0f
        val rootAccWidth = if (chord.rootAlter != 0) {
            measureAccidentalWidth(chord.rootAlter, rootCapH, chordTf, bravuraTf, scaleX) + rootAccGap
        } else 0f

        val tokens = tokenizeQuality(chord.qualityText)
        val qualSize = baseSize * 0.63f
        val qualPaint = makePaint(chordTf, qualSize, scaleX, 0)
        val dimPaint = makePaint(chordTf, qualSize * 0.72f, scaleX, 0)

        var qualW = 0f
        tokens.forEachIndexed { i, tok ->
            val prevPad = if (i > 0 && tok is QualityToken.DimSymbol) baseSize * 0.02f else 0f
            qualW += prevPad + when (tok) {
                is QualityToken.Text -> qualPaint.measureText(tok.text)
                is QualityToken.DimSymbol -> {
                    val b = Rect()
                    dimPaint.getTextBounds(tok.symbol, 0, tok.symbol.length, b)
                    b.width().toFloat() + baseSize * 0.04f
                }
                is QualityToken.Accidental -> {
                    measureAccidentalWidth(tok.alter, rootCapH * 0.72f, chordTf, bravuraTf, scaleX) + baseSize * 0.02f
                }
            }
        }

        val endsWithDim = tokens.lastOrNull() is QualityToken.DimSymbol
        val hasBass = chord.bassStep != null
        val bassLeadGap = if (hasBass) {
            when {
                endsWithDim -> -minOf(qualW * 0.45f, baseSize * 0.14f)
                tokens.isEmpty() && chord.rootAlter == 0 -> -baseSize * 0.02f
                else -> -baseSize * 0.01f
            }
        } else 0f

        val bassSize = baseSize * 0.54f
        val bassPaint = makePaint(chordTf, bassSize, scaleX, 0)
        val bassPrefixWidth = if (hasBass) bassPaint.measureText("/${chord.bassStep}") else 0f
        val bassAccWidth = if (hasBass && chord.bassAlter != 0) {
            val bBounds = Rect()
            bassPaint.getTextBounds("A", 0, 1, bBounds)
            val bassCapH = bBounds.height().toFloat().coerceAtLeast(bassSize * 0.68f)
            baseSize * 0.015f + measureAccidentalWidth(chord.bassAlter, bassCapH, chordTf, bravuraTf, scaleX)
        } else 0f

        val mainEnd = rootWidth + rootAccWidth + qualW
        val bassEnd = mainEnd + bassLeadGap + bassPrefixWidth + bassAccWidth
        val totalWidth = maxOf(mainEnd, bassEnd)

        return ChordMetrics(
            symbol = chord,
            baseSize = baseSize,
            scaleX = scaleX,
            rootCapH = rootCapH,
            rootWidth = rootWidth,
            rootAccWidth = rootAccWidth,
            qualityTokens = tokens,
            qualityWidth = qualW,
            endsWithDim = endsWithDim,
            bassLeadGap = bassLeadGap,
            bassPrefixWidth = bassPrefixWidth,
            bassAccWidth = bassAccWidth,
            totalWidth = totalWidth
        )
    }

    private fun drawSingleChord(
        canvas: Canvas,
        m: ChordMetrics,
        startX: Float,
        baselineY: Float,
        chordTf: Typeface,
        bravuraTf: Typeface,
        color: Int
    ) {
        var cx = startX

        val rootPaint = makePaint(chordTf, m.baseSize, m.scaleX, color)
        canvas.drawText(m.symbol.rootStep, cx, baselineY, rootPaint)
        cx += m.rootWidth

        if (m.symbol.rootAlter != 0) {
            cx += m.baseSize * 0.03f
            val accBottomY = baselineY - m.rootCapH * 0.30f
            cx += drawAccidental(canvas, m.symbol.rootAlter, cx, accBottomY, m.rootCapH, chordTf, bravuraTf, m.scaleX, color)
        }

        val qualSize = m.baseSize * 0.63f
        val qualPaint = makePaint(chordTf, qualSize, m.scaleX, color)
        val dimPaint = makePaint(chordTf, qualSize * 0.72f, m.scaleX, color)

        m.qualityTokens.forEachIndexed { i, tok ->
            if (i > 0 && tok is QualityToken.DimSymbol) cx += m.baseSize * 0.02f
            when (tok) {
                is QualityToken.Text -> {
                    canvas.drawText(tok.text, cx, baselineY, qualPaint)
                    cx += qualPaint.measureText(tok.text)
                }
                is QualityToken.DimSymbol -> {
                    val b = Rect()
                    dimPaint.getTextBounds(tok.symbol, 0, tok.symbol.length, b)
                    val drawX = cx - b.left + m.baseSize * 0.01f
                    val drawY = if (tok.symbol == "ø") {
                        val centerY = baselineY - m.rootCapH * 0.56f
                        centerY - (b.top + b.bottom) / 2f
                    } else {
                        val bottomY = baselineY - m.rootCapH * 0.34f
                        bottomY - b.bottom
                    }
                    canvas.drawText(tok.symbol, drawX, drawY, dimPaint)
                    cx += b.width().toFloat() + m.baseSize * 0.04f
                }
                is QualityToken.Accidental -> {
                    val accBottomY = baselineY - m.rootCapH * 0.24f
                    cx += drawAccidental(canvas, tok.alter, cx, accBottomY, m.rootCapH * 0.72f, chordTf, bravuraTf, m.scaleX, color)
                    cx += m.baseSize * 0.02f
                }
            }
        }

        val bassStep = m.symbol.bassStep
        if (bassStep != null) {
            cx += m.bassLeadGap
            val bassSize = m.baseSize * 0.54f
            val bassPaint = makePaint(chordTf, bassSize, m.scaleX, color)
            val bassBaselineY = baselineY + m.rootCapH * 0.36f
            val bassText = "/$bassStep"
            canvas.drawText(bassText, cx, bassBaselineY, bassPaint)
            cx += m.bassPrefixWidth

            if (m.symbol.bassAlter != 0) {
                cx += m.baseSize * 0.015f
                val bBounds = Rect()
                bassPaint.getTextBounds("A", 0, 1, bBounds)
                val bassCapH = bBounds.height().toFloat().coerceAtLeast(bassSize * 0.68f)
                val bassAccBottomY = bassBaselineY - bassCapH * 0.30f
                drawAccidental(canvas, m.symbol.bassAlter, cx, bassAccBottomY, bassCapH, chordTf, bravuraTf, m.scaleX, color)
            }
        }
    }

    private fun resolveAccidentalGlyph(
        alter: Int,
        chordTf: Typeface,
        bravuraTf: Typeface
    ): Pair<Typeface, String> {
        val uni = if (alter > 0) "\u266F" else "\u266D"
        val probe = Paint().apply { typeface = chordTf }
        return if (probe.hasGlyph(uni)) {
            chordTf to uni
        } else {
            bravuraTf to (if (alter > 0) "\uE262" else "\uE260")
        }
    }

    private fun computeAccidentalPaint(
        alter: Int,
        refCapH: Float,
        chordTf: Typeface,
        bravuraTf: Typeface,
        scaleX: Float,
        color: Int
    ): Triple<Paint, String, Rect> {
        val (tf, glyph) = resolveAccidentalGlyph(alter, chordTf, bravuraTf)
        val targetH = if (alter < 0) refCapH * 0.68f else refCapH * 0.56f
        val probeSize = 64f
        val paint = makePaint(tf, probeSize, scaleX, color)
        val bounds = Rect()
        paint.getTextBounds(glyph, 0, glyph.length, bounds)
        val measuredH = bounds.height().toFloat().coerceAtLeast(1f)
        paint.textSize = probeSize * (targetH / measuredH)
        paint.getTextBounds(glyph, 0, glyph.length, bounds)
        return Triple(paint, glyph, bounds)
    }

    private fun measureAccidentalWidth(
        alter: Int,
        refCapH: Float,
        chordTf: Typeface,
        bravuraTf: Typeface,
        scaleX: Float
    ): Float {
        val (_, _, bounds) = computeAccidentalPaint(alter, refCapH, chordTf, bravuraTf, scaleX, 0)
        return bounds.width().toFloat()
    }

    private fun drawAccidental(
        canvas: Canvas,
        alter: Int,
        x: Float,
        bottomY: Float,
        refCapH: Float,
        chordTf: Typeface,
        bravuraTf: Typeface,
        scaleX: Float,
        color: Int
    ): Float {
        val (paint, glyph, bounds) = computeAccidentalPaint(alter, refCapH, chordTf, bravuraTf, scaleX, color)
        canvas.drawText(glyph, x - bounds.left, bottomY - bounds.bottom, paint)
        return bounds.width().toFloat()
    }

    private fun tokenizeQuality(quality: String): List<QualityToken> {
        if (quality.isEmpty()) return emptyList()
        val out = mutableListOf<QualityToken>()
        val buf = StringBuilder()

        fun flushBuf() {
            if (buf.isNotEmpty()) {
                out.add(QualityToken.Text(buf.toString()))
                buf.clear()
            }
        }

        var i = 0
        while (i < quality.length) {
            val ch = quality[i]
            val prev = if (i > 0) quality[i - 1] else null
            val next = if (i + 1 < quality.length) quality[i + 1] else null
            when {
                ch == 'ø' -> {
                    flushBuf()
                    out.add(QualityToken.DimSymbol("ø"))
                }
                ch == '°' -> {
                    flushBuf()
                    out.add(QualityToken.DimSymbol("o"))
                }
                ch == 'o' && (prev == null || !prev.isLetter()) -> {
                    flushBuf()
                    out.add(QualityToken.DimSymbol("o"))
                }
                ch == '#' -> {
                    flushBuf()
                    out.add(QualityToken.Accidental(1))
                }
                ch == 'b' && (next != null && next.isDigit()) -> {
                    flushBuf()
                    out.add(QualityToken.Accidental(-1))
                }
                else -> buf.append(ch)
            }
            i++
        }
        flushBuf()
        return out
    }

    private fun makePaint(tf: Typeface, size: Float, sx: Float, color: Int): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = size
            textScaleX = sx
            this.color = color
        }
}
