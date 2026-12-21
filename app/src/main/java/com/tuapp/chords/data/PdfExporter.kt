package com.tuapp.chords.data

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.tuapp.chords.R
import com.tuapp.chords.parser.ChordTransposer
import com.tuapp.chords.parser.EndingSpanRole
import com.tuapp.chords.parser.MeasureRepeatMode
import com.tuapp.chords.parser.MusicXmlParser
import com.tuapp.chords.parser.ParsedMeasure
import com.tuapp.chords.parser.ParsedSong
import com.tuapp.chords.ui.ChordRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PdfSongInput(
    val song: SongEntity,
    val transposeSemitones: Int = 0,
    val targetFifths: Int? = null
)

object PdfExporter {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN_X = 22f
    private const val GUTTER_W = 18f
    private const val MARGIN_TOP = 34f
    private const val MARGIN_BOT = 32f

    suspend fun exportToPdf(
        context: Context,
        database: AppDatabase,
        entries: List<PdfSongInput>,
        fontStyle: ChartFontStyle,
        outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val chordTypeface = if (fontStyle == ChartFontStyle.HANDWRITTEN) {
                ResourcesCompat.getFont(context, R.font.petaluma_script) ?: Typeface.DEFAULT
            } else {
                ResourcesCompat.getFont(context, R.font.barlow_condensed_bold) ?: Typeface.DEFAULT_BOLD
            }
            val bravuraTypeface = ResourcesCompat.getFont(context, R.font.bravura_text) ?: Typeface.DEFAULT

            val pdf = PdfDocument()
            var pageNum = 1
            try {
                for (entry in entries) {
                    val file = File(entry.song.localXmlPath)
                    if (!file.exists()) continue
                    val parsed = MusicXmlParser.parseFromBytes(file.readBytes(), file.name).first
                    val annotations = database.annotationDao().getAnnotationsForSongOnce(entry.song.id)
                    val grids = database.measureGridDao().getGridsForSongOnce(entry.song.id)
                        .associate { it.measureNumber to it.slotCount }

                    pageNum = drawSongPages(
                        pdf, pageNum, parsed, annotations, grids,
                        entry.transposeSemitones, entry.targetFifths ?: parsed.originalFifths,
                        chordTypeface, bravuraTypeface
                    )
                }
                context.contentResolver.openOutputStream(outputUri)?.use { pdf.writeTo(it) }
                    ?: throw IllegalStateException("No se pudo guardar el PDF")
            } finally {
                pdf.close()
            }
        }
    }

    private fun drawSongPages(
        pdf: PdfDocument,
        startPageNum: Int,
        song: ParsedSong,
        annotations: List<MeasureAnnotationEntity>,
        grids: Map<Int, Int>,
        shift: Int,
        targetFifths: Int,
        chordTf: Typeface,
        bravuraTf: Typeface
    ): Int {
        var pageNum = startPageNum
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
        var canvas = page.canvas
        var y = drawHeader(canvas, song, chordTf, bravuraTf)

        val rows = buildRows(song.measures)
        val annByMeasure = annotations.groupBy { it.measureNumber }
        val usableW = PAGE_W - 2f * MARGIN_X - GUTTER_W

        rows.forEachIndexed { rIdx, row ->
            val colsInRow = maxOf(4, row.size)
            val cellW = usableW / colsInRow
            val hasTopMarks = row.any { it.rehearsalMark != null || it.hasSegno || it.hasCoda || !it.staffText.isNullOrBlank() }
            val hasAnyAnn = row.any { annByMeasure[it.number].orEmpty().isNotEmpty() }
            val hasBottomSpace = row.any { !it.repeatCountText.isNullOrBlank() || !it.bottomText.isNullOrBlank() }

            val topBand = if (hasTopMarks || hasAnyAnn) 20f else 8f
            val barH = 44f
            val bottomReserve = if (hasBottomSpace) 19f else 3f
            val rowH = topBand + barH + bottomReserve

            if (y + rowH > PAGE_H - MARGIN_BOT) {
                pdf.finishPage(page)
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
                canvas = page.canvas
                y = MARGIN_TOP
            }

            val gutterTs = row.firstOrNull()?.timeSignatureChange
                ?: if (rIdx == 0) (song.beatsPerMeasure to song.beatType) else null
            if (gutterTs != null) {
                val barTop = y + topBand
                val barBot = barTop + barH
                ChordRenderer.drawTimeSignature(
                    canvas = canvas,
                    beats = gutterTs.first,
                    beatType = gutterTs.second,
                    centerX = MARGIN_X + (GUTTER_W - 2f) / 2f,
                    barTop = barTop,
                    barBot = barBot,
                    chordTypeface = chordTf,
                    color = Color.BLACK,
                    maxWidth = GUTTER_W - 3f
                )
            }

            for (col in 0 until row.size) {
                val m = row[col]
                val prevM = row.getOrNull(col - 1)
                val nextM = row.getOrNull(col + 1)
                val nextHasLeftBar = nextM != null && (nextM.repeatStart || nextM.doubleBarStart)
                drawMeasure(
                    canvas = canvas,
                    m = m,
                    x = MARGIN_X + GUTTER_W + col * cellW,
                    y = y,
                    w = cellW,
                    topBand = topBand,
                    barH = barH,
                    bottomReserve = bottomReserve,
                    isFirstCol = (col == 0),
                    isLastCol = (col == row.lastIndex),
                    prevHasRepeatEnd = (prevM?.repeatEnd == true),
                    nextHasLeftBar = nextHasLeftBar,
                    shift = shift,
                    targetFifths = targetFifths,
                    anns = annByMeasure[m.number].orEmpty(),
                    slotCount = grids[m.number] ?: song.beatsPerMeasure.coerceIn(2, 12),
                    chordTf = chordTf,
                    bravuraTf = bravuraTf
                )
            }
            y += rowH + 7f
        }

        pdf.finishPage(page)
        return pageNum
    }

    private fun drawHeader(canvas: Canvas, song: ParsedSong, tf: Typeface, bravuraTf: Typeface): Float {
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 20f; color = Color.BLACK; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
        val metaP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 11.5f; color = Color.DKGRAY }
        canvas.drawText(song.title, PAGE_W / 2f, MARGIN_TOP + 14f, titleP)
        val metaY = MARGIN_TOP + 30f
        if (song.style.isNotBlank() || song.tempo != null) {
            ChordRenderer.drawTempoMark(
                canvas = canvas,
                styleText = song.style,
                tempo = song.tempo,
                beatUnit = song.tempoBeatUnit,
                beatDot = song.tempoBeatDot,
                startX = MARGIN_X,
                baselineY = metaY,
                textSize = 11.5f,
                chordTypeface = tf,
                bravuraTypeface = bravuraTf,
                color = Color.DKGRAY
            )
        }
        if (song.composer.isNotBlank()) { metaP.textAlign = Paint.Align.RIGHT; canvas.drawText(song.composer, PAGE_W - MARGIN_X, metaY, metaP) }
        return metaY + 12f
    }

    private fun drawMeasure(
        canvas: Canvas,
        m: ParsedMeasure,
        x: Float,
        y: Float,
        w: Float,
        topBand: Float,
        barH: Float,
        bottomReserve: Float,
        isFirstCol: Boolean,
        isLastCol: Boolean,
        prevHasRepeatEnd: Boolean,
        nextHasLeftBar: Boolean,
        shift: Int,
        targetFifths: Int,
        anns: List<MeasureAnnotationEntity>,
        slotCount: Int,
        chordTf: Typeface,
        bravuraTf: Typeface
    ) {
        val barTop = y + topBand
        val barBot = barTop + barH
        val midY = (barTop + barBot) / 2f
        val crimson = Color.rgb(198, 40, 40)
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 1.2f; strokeCap = Paint.Cap.BUTT }
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
        val maskP = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }

        val thickW = 3.2f
        val thinGap = 2.5f
        val wingLen = 2.8f
        val dotR = 2.7f
        val dotY1 = barTop + barH * 0.38f
        val dotY2 = barTop + barH * 0.62f

        val timeSig = if (isFirstCol) null else m.timeSignatureChange
        var tsPreOffset = 0f
        if (timeSig != null) {
            val tsStartX = x + (if (prevHasRepeatEnd) 3.5f else 2f)
            val maxTsW = 20f
            val tsW = ChordRenderer.measureTimeSignatureWidth(timeSig.first, timeSig.second, barH, chordTf, maxTsW)
            ChordRenderer.drawTimeSignature(
                canvas = canvas,
                beats = timeSig.first,
                beatType = timeSig.second,
                centerX = tsStartX + tsW / 2f,
                barTop = barTop,
                barBot = barBot,
                chordTypeface = chordTf,
                color = Color.BLACK,
                maxWidth = maxTsW
            )
            tsPreOffset = (tsStartX - x) + tsW + 2.5f
        }

        val leftBarX = when {
            tsPreOffset > 0f -> x + tsPreOffset
            prevHasRepeatEnd -> x + 2.5f
            isFirstCol -> x + 0.8f
            else -> x + 0.5f
        }
        var leftBarExtent = if (tsPreOffset > 0f) tsPreOffset else 2.5f
        when {
            m.repeatStart -> {
                canvas.drawRect(leftBarX, barTop, leftBarX + thickW, barBot, fillP)
                canvas.drawRect(leftBarX, barTop, leftBarX + thickW + wingLen, barTop + 1.3f, fillP)
                canvas.drawRect(leftBarX, barBot - 1.3f, leftBarX + thickW + wingLen, barBot, fillP)
                val thinX = leftBarX + thickW + thinGap
                canvas.drawLine(thinX, barTop, thinX, barBot, lineP)
                canvas.drawCircle(thinX + 5.4f, dotY1, dotR, fillP)
                canvas.drawCircle(thinX + 5.4f, dotY2, dotR, fillP)
                leftBarExtent = (thinX - x) + 9f
            }
            m.doubleBarStart -> {
                canvas.drawLine(leftBarX, barTop, leftBarX, barBot, lineP)
                canvas.drawLine(leftBarX + 3.5f, barTop, leftBarX + 3.5f, barBot, lineP)
                leftBarExtent = (leftBarX - x) + 6f
            }
            isFirstCol -> {
                canvas.drawLine(leftBarX, barTop, leftBarX, barBot, lineP)
                leftBarExtent = (leftBarX - x) + 2.5f
            }
        }

        val rightEdge = if (isLastCol) x + w - 1f else x + w
        val repeatEndOuterX = x + w - (if (isLastCol) 1f else 2f)
        when {
            m.repeatEnd -> {
                canvas.drawRect(repeatEndOuterX - thickW, barTop, repeatEndOuterX, barBot, fillP)
                canvas.drawRect(repeatEndOuterX - thickW - wingLen, barTop, repeatEndOuterX, barTop + 1.3f, fillP)
                canvas.drawRect(repeatEndOuterX - thickW - wingLen, barBot - 1.3f, repeatEndOuterX, barBot, fillP)
                val thinX = repeatEndOuterX - thickW - thinGap
                canvas.drawLine(thinX, barTop, thinX, barBot, lineP)
                canvas.drawCircle(thinX - 5.4f, dotY1, dotR, fillP)
                canvas.drawCircle(thinX - 5.4f, dotY2, dotR, fillP)
            }
            m.finalBarEnd -> {
                canvas.drawRect(rightEdge - thickW, barTop, rightEdge, barBot, fillP)
                canvas.drawLine(rightEdge - thickW - 2.6f, barTop, rightEdge - thickW - 2.6f, barBot, lineP)
            }
            m.doubleBarEnd -> {
                if (!nextHasLeftBar) {
                    canvas.drawLine(rightEdge - 3.5f, barTop, rightEdge - 3.5f, barBot, lineP)
                    canvas.drawLine(rightEdge, barTop, rightEdge, barBot, lineP)
                }
            }
            !nextHasLeftBar -> canvas.drawLine(rightEdge, barTop, rightEdge, barBot, lineP)
        }

        val hasTopMarks = m.rehearsalMark != null || m.hasSegno || m.hasCoda || !m.staffText.isNullOrBlank()
        var topMarksWidth = 0f
        if (hasTopMarks) {
            topMarksWidth = ChordRenderer.drawTopStrip(
                canvas = canvas,
                rehearsalMark = m.rehearsalMark,
                hasSegno = m.hasSegno,
                hasCoda = m.hasCoda,
                extraText = m.staffText,
                startX = x + 1.5f,
                maxRight = x + w - 2f,
                stripTop = y,
                stripBottom = barTop - 1.5f,
                chordTypeface = chordTf,
                bravuraTypeface = bravuraTf,
                badgeBgColor = Color.BLACK,
                badgeTextColor = Color.WHITE,
                symbolColor = crimson
            )
        }

        val hasEndingLabel = (m.endingRole == EndingSpanRole.START || m.endingRole == EndingSpanRole.SINGLE) &&
            !m.endingNumber.isNullOrBlank()
        drawEndingBracket(canvas, m, x, w, barTop, isFirstCol, prevHasRepeatEnd, repeatEndOuterX, lineP, chordTf)

        if (anns.isNotEmpty()) {
            val annBoxTop = y
            val annBoxH = (barTop - 1.5f - annBoxTop).coerceAtLeast(10f)
            val tieP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = crimson; style = Paint.Style.STROKE; strokeWidth = 1.2f }
            val innerL = x + maxOf(6f, if (hasTopMarks) topMarksWidth + 4f else 0f)
            val slotW = ((x + w - 6f) - innerL).coerceAtLeast(12f) / slotCount.coerceAtLeast(1)
            anns.forEach { ann ->
                val slotLeft = innerL + ann.slotIndex * slotW
                ChordRenderer.drawRhythmSymbol(
                    canvas = canvas,
                    symbol = ann.symbolType,
                    hasDot = ann.hasDot,
                    boxLeft = slotLeft,
                    boxTop = annBoxTop,
                    boxWidth = slotW,
                    boxHeight = annBoxH,
                    bravuraTypeface = bravuraTf,
                    color = crimson
                )
                if (ann.hasTieToNext) {
                    val cx = slotLeft + slotW / 2f
                    val tieY = annBoxTop + annBoxH * 0.90f
                    val path = Path().apply {
                        moveTo(cx + 2f, tieY)
                        quadTo(cx + slotW * 0.5f, tieY + 3.5f, (cx + slotW - 2f).coerceAtMost(x + w - 4f), tieY)
                    }
                    canvas.drawPath(path, tieP)
                }
            }
        }

        val slashP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 2.3f; strokeCap = Paint.Cap.ROUND }
        when (m.repeatMode) {
            MeasureRepeatMode.ONE_BAR -> {
                val cx = x + w / 2f
                canvas.drawLine(cx - 6.5f, midY + 7.5f, cx + 6.5f, midY - 7.5f, slashP)
                canvas.drawCircle(cx - 6.5f, midY - 3.5f, 2.3f, fillP)
                canvas.drawCircle(cx + 6.5f, midY + 3.5f, 2.3f, fillP)
            }
            MeasureRepeatMode.TWO_BAR_SECOND -> {
                val cx = if (isFirstCol) x + w / 2f else x
                if (!isFirstCol) {
                    canvas.drawRect(cx - 8f, midY - 10.5f, cx + 8f, midY + 10.5f, maskP)
                }
                canvas.drawLine(cx - 7.5f, midY + 8.5f, cx + 1f, midY - 8.5f, slashP)
                canvas.drawLine(cx - 1f, midY + 8.5f, cx + 7.5f, midY - 8.5f, slashP)
                canvas.drawCircle(cx - 8.2f, midY - 3.5f, 2.3f, fillP)
                canvas.drawCircle(cx + 8.2f, midY + 3.5f, 2.3f, fillP)
            }
            MeasureRepeatMode.TWO_BAR_FIRST -> {}
            MeasureRepeatMode.NONE -> {
                val chords = m.chords.map { ChordTransposer.transposeSymbol(it.chord, shift, targetFifths) }
                val leftPad = maxOf(leftBarExtent, if (prevHasRepeatEnd) 6f else 4f) + 2f
                val rightPad = when {
                    m.repeatEnd -> 17f
                    m.finalBarEnd -> 9f
                    m.doubleBarEnd -> 8f
                    else -> 5f
                }
                val innerLeft = x + leftPad
                val innerRight = x + w - rightPad
                if (chords.isEmpty()) {
                    val ncP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = chordTf; textSize = 14f; color = Color.GRAY; textAlign = Paint.Align.CENTER; isFakeBoldText = true
                    }
                    canvas.drawText("N.C.", (innerLeft + innerRight) / 2f, midY + 5f, ncP)
                } else {
                    ChordRenderer.drawMeasureChords(
                        canvas = canvas,
                        chords = chords,
                        innerLeft = innerLeft,
                        innerRight = innerRight,
                        midY = midY,
                        barHeight = barH,
                        chordTypeface = chordTf,
                        bravuraTypeface = bravuraTf,
                        color = Color.BLACK,
                        hasEndingLabel = hasEndingLabel
                    )
                }
            }
        }

        val bottomLabel = listOfNotNull(
            m.bottomText?.takeIf { it.isNotBlank() },
            m.repeatCountText?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { null }

        if (bottomLabel != null) {
            val anchorX = if (m.repeatEnd) repeatEndOuterX else rightEdge - 2f
            val textColor = if (!m.bottomText.isNullOrBlank()) crimson else Color.BLACK
            ChordRenderer.drawBottomText(
                canvas = canvas,
                text = bottomLabel,
                leftLimit = x + 2f,
                rightAnchor = anchorX,
                bandTop = barBot + 1.5f,
                bandBottom = barBot + bottomReserve,
                chordTypeface = chordTf,
                color = textColor
            )
        }
    }

    private fun drawEndingBracket(
        canvas: Canvas,
        m: ParsedMeasure,
        x: Float,
        w: Float,
        barTop: Float,
        isFirstCol: Boolean,
        prevHasRepeatEnd: Boolean,
        repeatEndOuterX: Float,
        lineP: Paint,
        chordTf: Typeface
    ) {
        val role = m.endingRole
        val num = m.endingNumber
        if (role == EndingSpanRole.NONE || num.isNullOrBlank()) return

        val bracketP = Paint(lineP).apply { strokeWidth = 1.15f }
        val startX = when {
            role == EndingSpanRole.MIDDLE || role == EndingSpanRole.STOP -> x
            prevHasRepeatEnd -> x + 3.5f
            isFirstCol -> x + 0.8f
            else -> x + 1.5f
        }
        val endX = when {
            role == EndingSpanRole.START || role == EndingSpanRole.MIDDLE -> x + w
            m.repeatEnd -> repeatEndOuterX
            else -> x + w - 2f
        }

        canvas.drawLine(startX, barTop, endX, barTop, bracketP)
        if (role == EndingSpanRole.START || role == EndingSpanRole.SINGLE) {
            canvas.drawLine(startX, barTop, startX, barTop + 8f, bracketP)
            val endP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = chordTf; textSize = 10.5f; color = Color.BLACK; isFakeBoldText = true
            }
            canvas.drawText("$num.", startX + 3.5f, barTop + 10f, endP)
        }
    }

    private fun buildRows(measures: List<ParsedMeasure>): List<List<ParsedMeasure>> {
        val rows = mutableListOf<List<ParsedMeasure>>()
        var current = mutableListOf<ParsedMeasure>()
        for (m in measures) {
            if (m.startsNewLine && current.isNotEmpty()) { rows.add(current); current = mutableListOf() }
            current.add(m)
            if (current.size == 4) { rows.add(current); current = mutableListOf() }
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }
}
