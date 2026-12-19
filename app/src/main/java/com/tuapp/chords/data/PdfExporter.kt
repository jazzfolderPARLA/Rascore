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
        var y = drawHeader(canvas, song, chordTf)

        val rows = buildRows(song.measures)
        val annByMeasure = annotations.groupBy { it.measureNumber }
        val usableW = PAGE_W - 2f * MARGIN_X - GUTTER_W

        rows.forEachIndexed { rIdx, row ->
            val colsInRow = maxOf(4, row.size)
            val cellW = usableW / colsInRow
            val hasTopMarks = row.any { it.rehearsalMark != null || it.hasSegno || it.hasCoda || !it.staffText.isNullOrBlank() }
            val hasAnyAnn = row.any { annByMeasure[it.number].orEmpty().isNotEmpty() }
            val hasBottomSpace = row.any { !it.repeatCountText.isNullOrBlank() || !it.bottomText.isNullOrBlank() }

            val topStripH = if (hasTopMarks) 15f else 0f
            val annH = if (hasAnyAnn) 24f else 0f
            val topReserve = (if (hasTopMarks) 18f else 9f) + annH
            val barH = 44f
            val bottomReserve = if (hasBottomSpace) 14f else 3f
            val rowH = topReserve + barH + bottomReserve

            if (y + rowH > PAGE_H - MARGIN_BOT) {
                pdf.finishPage(page)
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
                canvas = page.canvas
                y = MARGIN_TOP
            }

            val gutterTs = row.firstOrNull()?.timeSignatureChange
                ?: if (rIdx == 0) (song.beatsPerMeasure to song.beatType) else null
            if (gutterTs != null) {
                val barTop = y + topReserve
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
                val nextHasLeftBar = nextM != null && nextM.timeSignatureChange == null && (nextM.repeatStart || nextM.doubleBarStart)
                drawMeasure(
                    canvas = canvas,
                    m = m,
                    x = MARGIN_X + GUTTER_W + col * cellW,
                    y = y,
                    w = cellW,
                    topStripH = topStripH,
                    topReserve = topReserve,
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
            y += rowH + 8f
        }

        pdf.finishPage(page)
        return pageNum
    }

    private fun drawHeader(canvas: Canvas, song: ParsedSong, tf: Typeface): Float {
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 20f; color = Color.BLACK; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
        val metaP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 11.5f; color = Color.DKGRAY }
        canvas.drawText(song.title, PAGE_W / 2f, MARGIN_TOP + 14f, titleP)
        val leftMeta = buildString {
            if (song.style.isNotBlank()) append("(${song.style})")
            if (song.tempo != null) { if (isNotEmpty()) append(" "); append("♩=${song.tempo}") }
        }
        val metaY = MARGIN_TOP + 30f
        if (leftMeta.isNotBlank()) canvas.drawText(leftMeta, MARGIN_X, metaY, metaP)
        if (song.composer.isNotBlank()) { metaP.textAlign = Paint.Align.RIGHT; canvas.drawText(song.composer, PAGE_W - MARGIN_X, metaY, metaP) }
        return metaY + 12f
    }

    private fun drawMeasure(
        canvas: Canvas,
        m: ParsedMeasure,
        x: Float,
        y: Float,
        w: Float,
        topStripH: Float,
        topReserve: Float,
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
        val barTop = y + topReserve
        val barBot = barTop + barH
        val midY = (barTop + barBot) / 2f
        val blue = Color.rgb(21, 101, 192)
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 1.2f; strokeCap = Paint.Cap.BUTT }
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
        val maskP = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }

        val thickW = 3.0f
        val thinGap = 2.4f
        val wingLen = 2.6f
        val dotR = 2.4f
        val dotY1 = barTop + barH * 0.38f
        val dotY2 = barTop + barH * 0.62f

        val timeSig = if (isFirstCol) null else m.timeSignatureChange
        val leftBarX = when {
            prevHasRepeatEnd -> x + 2.5f
            isFirstCol -> x + 0.8f
            else -> x + 0.5f
        }
        when {
            m.repeatStart -> {
                canvas.drawRect(leftBarX, barTop, leftBarX + thickW, barBot, fillP)
                canvas.drawRect(leftBarX, barTop, leftBarX + thickW + wingLen, barTop + 1.3f, fillP)
                canvas.drawRect(leftBarX, barBot - 1.3f, leftBarX + thickW + wingLen, barBot, fillP)
                val thinX = leftBarX + thickW + thinGap
                canvas.drawLine(thinX, barTop, thinX, barBot, lineP)
                canvas.drawCircle(thinX + 5.2f, dotY1, dotR, fillP)
                canvas.drawCircle(thinX + 5.2f, dotY2, dotR, fillP)
            }
            m.doubleBarStart -> {
                canvas.drawLine(leftBarX, barTop, leftBarX, barBot, lineP)
                canvas.drawLine(leftBarX + 3.5f, barTop, leftBarX + 3.5f, barBot, lineP)
            }
            isFirstCol -> canvas.drawLine(leftBarX, barTop, leftBarX, barBot, lineP)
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
                canvas.drawCircle(thinX - 5.2f, dotY1, dotR, fillP)
                canvas.drawCircle(thinX - 5.2f, dotY2, dotR, fillP)
            }
            m.finalBarEnd -> {
                canvas.drawRect(rightEdge - thickW, barTop, rightEdge, barBot, fillP)
                canvas.drawLine(rightEdge - thickW - 2.6f, barTop, rightEdge - thickW - 2.6f, barBot, lineP)
            }
            m.doubleBarEnd -> {
                canvas.drawLine(rightEdge - 3.5f, barTop, rightEdge - 3.5f, barBot, lineP)
                canvas.drawLine(rightEdge, barTop, rightEdge, barBot, lineP)
            }
            !nextHasLeftBar -> canvas.drawLine(rightEdge, barTop, rightEdge, barBot, lineP)
        }

        if (topStripH > 0f && (m.rehearsalMark != null || m.hasSegno || m.hasCoda || !m.staffText.isNullOrBlank())) {
            ChordRenderer.drawTopStrip(
                canvas = canvas,
                rehearsalMark = m.rehearsalMark,
                hasSegno = m.hasSegno,
                hasCoda = m.hasCoda,
                extraText = m.staffText,
                startX = x + 2.5f,
                maxRight = x + w - 2f,
                stripTop = y,
                stripBottom = y + topStripH,
                chordTypeface = chordTf,
                bravuraTypeface = bravuraTf,
                badgeBgColor = Color.BLACK,
                badgeTextColor = Color.WHITE,
                symbolColor = blue
            )
        }

        drawEndingBracket(canvas, m, x, w, barTop, isFirstCol, prevHasRepeatEnd, repeatEndOuterX, lineP, chordTf)

        if (anns.isNotEmpty()) {
            val annTop = y + topStripH + 2f
            val annBase = barTop - 4f
            val noteP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravuraTf; textSize = 14f; color = blue; textAlign = Paint.Align.CENTER }
            val beamP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; strokeWidth = 1.6f }
            val stemBlueP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; strokeWidth = 1.1f }
            val fillBlueP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; style = Paint.Style.FILL }
            val tieP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; style = Paint.Style.STROKE; strokeWidth = 1.2f }
            val innerL = x + 6f
            val slotW = (w - 12f) / slotCount.coerceAtLeast(1)
            anns.forEach { ann ->
                val cx = innerL + (ann.slotIndex + 0.5f) * slotW
                if (ann.symbolType == MusicSymbolType.TWO_EIGHTH_NOTES || ann.symbolType == MusicSymbolType.TWO_SIXTEENTH_NOTES) {
                    val x1 = cx - 4f; val x2 = cx + 3f
                    canvas.drawOval(x1 - 2.2f, annBase - 1.5f, x1 + 2.2f, annBase + 1.5f, fillBlueP)
                    canvas.drawOval(x2 - 2.2f, annBase - 1.5f, x2 + 2.2f, annBase + 1.5f, fillBlueP)
                    canvas.drawLine(x1 + 1.8f, annBase, x1 + 1.8f, annTop, stemBlueP)
                    canvas.drawLine(x2 + 1.8f, annBase, x2 + 1.8f, annTop, stemBlueP)
                    canvas.drawLine(x1 + 1.8f, annTop, x2 + 1.8f, annTop, beamP)
                    if (ann.symbolType == MusicSymbolType.TWO_SIXTEENTH_NOTES) canvas.drawLine(x1 + 1.8f, annTop + 3f, x2 + 1.8f, annTop + 3f, beamP)
                } else {
                    val dot = if (ann.hasDot) "\uE1E7" else ""
                    canvas.drawText("${ann.symbolType.smuflChar}$dot", cx, annBase, noteP)
                }
                if (ann.hasTieToNext) {
                    val path = Path().apply { moveTo(cx + 2f, annBase + 2f); quadTo(cx + slotW * 0.5f, annBase + 7f, (cx + slotW - 2f).coerceAtMost(x + w - 4f), annBase + 2f) }
                    canvas.drawPath(path, tieP)
                }
            }
        }

        val leftBarExtent = when {
            m.repeatStart -> (leftBarX - x) + thickW + thinGap + 9f
            m.doubleBarStart -> (leftBarX - x) + 6f
            else -> 2.5f
        }
        var tsReserveEnd = leftBarExtent
        if (timeSig != null) {
            val tsStartX = x + leftBarExtent + 2.5f
            val tsW = ChordRenderer.measureTimeSignatureWidth(timeSig.first, timeSig.second, barH, chordTf, 22f)
            ChordRenderer.drawTimeSignature(
                canvas = canvas,
                beats = timeSig.first,
                beatType = timeSig.second,
                centerX = tsStartX + tsW / 2f,
                barTop = barTop,
                barBot = barBot,
                chordTypeface = chordTf,
                color = Color.BLACK,
                maxWidth = 22f
            )
            tsReserveEnd = (tsStartX - x) + tsW + 3f
        }

        val slashP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 2.1f; strokeCap = Paint.Cap.ROUND }
        when (m.repeatMode) {
            MeasureRepeatMode.ONE_BAR -> {
                val cx = x + w / 2f
                canvas.drawLine(cx - 5.5f, midY + 6.5f, cx + 5.5f, midY - 6.5f, slashP)
                canvas.drawCircle(cx - 5.5f, midY - 3f, 2f, fillP)
                canvas.drawCircle(cx + 5.5f, midY + 3f, 2f, fillP)
            }
            MeasureRepeatMode.TWO_BAR_SECOND -> {
                val cx = if (isFirstCol) x + w / 2f else x
                if (!isFirstCol) {
                    canvas.drawRect(cx - 7f, midY - 9.5f, cx + 7f, midY + 9.5f, maskP)
                }
                canvas.drawLine(cx - 6.5f, midY + 7.5f, cx + 1f, midY - 7.5f, slashP)
                canvas.drawLine(cx - 1f, midY + 7.5f, cx + 6.5f, midY - 7.5f, slashP)
                canvas.drawCircle(cx - 7.2f, midY - 3f, 2f, fillP)
                canvas.drawCircle(cx + 7.2f, midY + 3f, 2f, fillP)
            }
            MeasureRepeatMode.TWO_BAR_FIRST -> {}
            MeasureRepeatMode.NONE -> {
                val chords = m.chords.map { ChordTransposer.transposeSymbol(it.chord, shift, targetFifths) }
                val leftPad = maxOf(tsReserveEnd, if (prevHasRepeatEnd) 6f else 4f) + 2f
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
                        color = Color.BLACK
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
            val textColor = if (!m.bottomText.isNullOrBlank()) blue else Color.BLACK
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
                typeface = chordTf; textSize = 9.5f; color = Color.BLACK; isFakeBoldText = true
            }
            canvas.drawText("$num.", startX + 3.5f, barTop + 9.5f, endP)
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
