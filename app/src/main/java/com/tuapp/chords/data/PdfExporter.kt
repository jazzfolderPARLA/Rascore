package com.tuapp.chords.data

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.tuapp.chords.R
import com.tuapp.chords.parser.ChordTransposer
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
    private const val GUTTER_W = 14f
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
            val hasAnyAnn = row.any { annByMeasure[it.number].orEmpty().isNotEmpty() }
            val rowH = if (hasAnyAnn) 78f else 60f
            if (y + rowH > PAGE_H - MARGIN_BOT) {
                pdf.finishPage(page)
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
                canvas = page.canvas
                y = MARGIN_TOP
            }

            val gutterTs = row.firstOrNull()?.timeSignatureChange
                ?: if (rIdx == 0) (song.beatsPerMeasure to song.beatType) else null
            if (gutterTs != null) {
                val barTop = y + (if (hasAnyAnn) 30f else 14f)
                val midY = (barTop + y + rowH - 3f) / 2f
                val tsP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = chordTf; textSize = 12.5f; color = Color.BLACK; textAlign = Paint.Align.CENTER; isFakeBoldText = true
                }
                canvas.drawText("${gutterTs.first}", MARGIN_X + GUTTER_W / 2f - 1f, midY - 1f, tsP)
                canvas.drawText("${gutterTs.second}", MARGIN_X + GUTTER_W / 2f - 1f, midY + 10.5f, tsP)
            }

            for (col in 0 until row.size) {
                val m = row[col]
                val nextM = row.getOrNull(col + 1)
                val nextHasLeftBar = nextM != null && nextM.timeSignatureChange == null && (nextM.repeatStart || nextM.doubleBarStart)
                drawMeasure(
                    canvas, m, MARGIN_X + GUTTER_W + col * cellW, y, cellW, rowH,
                    col == 0, nextHasLeftBar, shift, targetFifths,
                    annByMeasure[m.number].orEmpty(), hasAnyAnn,
                    grids[m.number] ?: song.beatsPerMeasure.coerceIn(2, 12),
                    chordTf, bravuraTf
                )
            }
            y += rowH + 7f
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
        canvas: Canvas, m: ParsedMeasure, x: Float, y: Float, w: Float, h: Float,
        isFirstCol: Boolean, nextHasLeftBar: Boolean, shift: Int, targetFifths: Int,
        anns: List<MeasureAnnotationEntity>, reserveAnn: Boolean,
        slotCount: Int, chordTf: Typeface, bravuraTf: Typeface
    ) {
        val barTop = y + (if (reserveAnn) 30f else 14f)
        val barBot = y + h - 3f
        val midY = (barTop + barBot) / 2f
        val blue = Color.rgb(21, 101, 192)
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 1.2f; strokeCap = Paint.Cap.ROUND }
        val thickP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 3f }
        val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }

        val timeSig = if (isFirstCol) null else m.timeSignatureChange
        val twoDigit = (timeSig?.first ?: 0) >= 10 || (timeSig?.second ?: 0) >= 10
        val rStartX = if (timeSig != null) x + (if (twoDigit) 18f else 14f) else x + 1.5f
        when {
            m.repeatStart -> {
                canvas.drawLine(rStartX, barTop, rStartX, barBot, thickP)
                canvas.drawLine(rStartX, barTop, rStartX + 3f, barTop, lineP)
                canvas.drawLine(rStartX, barBot, rStartX + 3f, barBot, lineP)
                canvas.drawLine(rStartX + 4.5f, barTop, rStartX + 4.5f, barBot, lineP)
                canvas.drawCircle(rStartX + 9.5f, midY - 5f, 2.2f, dotP)
                canvas.drawCircle(rStartX + 9.5f, midY + 5f, 2.2f, dotP)
            }
            m.doubleBarStart -> {
                canvas.drawLine(rStartX, barTop, rStartX, barBot, lineP)
                canvas.drawLine(rStartX + 3.5f, barTop, rStartX + 3.5f, barBot, lineP)
            }
            isFirstCol -> canvas.drawLine(x + 1f, barTop, x + 1f, barBot, lineP)
        }

        val rx = x + w - 1f
        when {
            m.repeatEnd -> {
                canvas.drawLine(rx, barTop, rx, barBot, thickP)
                canvas.drawLine(rx, barTop, rx - 3f, barTop, lineP)
                canvas.drawLine(rx, barBot, rx - 3f, barBot, lineP)
                canvas.drawLine(rx - 4.5f, barTop, rx - 4.5f, barBot, lineP)
                canvas.drawCircle(rx - 9.5f, midY - 5f, 2.2f, dotP)
                canvas.drawCircle(rx - 9.5f, midY + 5f, 2.2f, dotP)
            }
            m.finalBarEnd -> { canvas.drawLine(rx, barTop, rx, barBot, thickP); canvas.drawLine(rx - 4f, barTop, rx - 4f, barBot, lineP) }
            m.doubleBarEnd -> { canvas.drawLine(rx - 3.5f, barTop, rx - 3.5f, barBot, lineP); canvas.drawLine(rx, barTop, rx, barBot, lineP) }
            !nextHasLeftBar -> canvas.drawLine(rx, barTop, rx, barBot, lineP)
        }

        val badgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = 11.5f; color = Color.BLACK; isFakeBoldText = true }
        var topCursorX = x + 3f
        if (m.rehearsalMark != null) {
            val tw = badgeP.measureText(m.rehearsalMark) + 7f
            canvas.drawRect(topCursorX, y, topCursorX + tw, y + 13f, dotP)
            badgeP.color = Color.WHITE; canvas.drawText(m.rehearsalMark, topCursorX + 3.5f, y + 10.5f, badgeP)
            badgeP.color = Color.BLACK; topCursorX += tw + 4f
        }
        val legacyTop = buildString {
            if (m.hasSegno) append("𝄋 ")
            if (m.hasCoda) append("⊕ ")
            if (!m.bottomText.isNullOrBlank()) append("${m.bottomText} ")
            if (!m.repeatCountText.isNullOrBlank()) append("${m.repeatCountText} ")
            if (!m.staffText.isNullOrBlank()) append(m.staffText)
        }.trim()
        if (legacyTop.isNotEmpty()) {
            val symP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravuraTf; textSize = 15f; color = blue }
            if (legacyTop.contains("𝄋")) { canvas.drawText("\uE047", topCursorX, y + 12f, symP); topCursorX += 12f }
            if (legacyTop.contains("⊕")) { canvas.drawText("\uE048", topCursorX, y + 12f, symP); topCursorX += 12f }
            val cleanTxt = legacyTop.replace("𝄋", "").replace("⊕", "").trim()
            if (cleanTxt.isNotEmpty()) { badgeP.color = blue; badgeP.textSize = 9.5f; canvas.drawText(cleanTxt, topCursorX, y + 10.5f, badgeP) }
        }

        if (m.endingNumber != null) {
            canvas.drawLine(x + 1f, barTop, x + 1f, barTop + 7f, lineP)
            canvas.drawLine(x + 1f, barTop, x + w * 0.78f, barTop, lineP)
            val endP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = 9.5f; color = Color.BLACK; isFakeBoldText = true }
            canvas.drawText("${m.endingNumber}.", x + 4.5f, barTop + 9.5f, endP)
        }

        if (anns.isNotEmpty()) {
            val noteP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravuraTf; textSize = 14f; color = blue; textAlign = Paint.Align.CENTER }
            val beamP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; strokeWidth = 1.6f }
            val stemBlueP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; strokeWidth = 1.1f }
            val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; style = Paint.Style.FILL }
            val tieP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; style = Paint.Style.STROKE; strokeWidth = 1.2f }
            val innerL = x + 6f
            val slotW = (w - 12f) / slotCount.coerceAtLeast(1)
            anns.forEach { ann ->
                val cx = innerL + (ann.slotIndex + 0.5f) * slotW
                if (ann.symbolType == MusicSymbolType.TWO_EIGHTH_NOTES || ann.symbolType == MusicSymbolType.TWO_SIXTEENTH_NOTES) {
                    val x1 = cx - 4f; val x2 = cx + 3f; val ny = y + 23f; val topY = y + 13f
                    canvas.drawOval(x1 - 2.2f, ny - 1.5f, x1 + 2.2f, ny + 1.5f, fillP)
                    canvas.drawOval(x2 - 2.2f, ny - 1.5f, x2 + 2.2f, ny + 1.5f, fillP)
                    canvas.drawLine(x1 + 1.8f, ny, x1 + 1.8f, topY, stemBlueP)
                    canvas.drawLine(x2 + 1.8f, ny, x2 + 1.8f, topY, stemBlueP)
                    canvas.drawLine(x1 + 1.8f, topY, x2 + 1.8f, topY, beamP)
                    if (ann.symbolType == MusicSymbolType.TWO_SIXTEENTH_NOTES) canvas.drawLine(x1 + 1.8f, topY + 3f, x2 + 1.8f, topY + 3f, beamP)
                } else {
                    val dot = if (ann.hasDot) "\uE1E7" else ""
                    canvas.drawText("${ann.symbolType.smuflChar}$dot", cx, y + 24f, noteP)
                }
                if (ann.hasTieToNext) {
                    val path = Path().apply { moveTo(cx + 2f, y + 26f); quadTo(cx + slotW * 0.5f, y + 32f, (cx + slotW - 2f).coerceAtMost(x + w - 4f), y + 26f) }
                    canvas.drawPath(path, tieP)
                }
            }
        }

        if (timeSig != null) {
            val tsP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = 11.5f; color = Color.BLACK; isFakeBoldText = true }
            canvas.drawText("${timeSig.first}", x + 3f, midY - 1f, tsP)
            canvas.drawText("${timeSig.second}", x + 3f, midY + 9.5f, tsP)
        }

        val slashP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 2.1f; strokeCap = Paint.Cap.ROUND }
        when (m.repeatMode) {
            MeasureRepeatMode.ONE_BAR -> {
                val cx = x + w / 2f
                canvas.drawLine(cx - 5.5f, midY + 6.5f, cx + 5.5f, midY - 6.5f, slashP)
                canvas.drawCircle(cx - 5.5f, midY - 3f, 2f, dotP); canvas.drawCircle(cx + 5.5f, midY + 3f, 2f, dotP)
            }
            MeasureRepeatMode.TWO_BAR_SECOND -> {
                val cx = if (isFirstCol) x + w / 2f else x
                canvas.drawLine(cx - 6.5f, midY + 7.5f, cx + 1f, midY - 7.5f, slashP)
                canvas.drawLine(cx - 1f, midY + 7.5f, cx + 6.5f, midY - 7.5f, slashP)
                canvas.drawCircle(cx - 7f, midY - 3f, 2f, dotP); canvas.drawCircle(cx + 7f, midY + 3f, 2f, dotP)
            }
            MeasureRepeatMode.TWO_BAR_FIRST -> {}
            MeasureRepeatMode.NONE -> {
                val chords = m.chords.map { ChordTransposer.transposeSymbol(it.chord, shift, targetFifths) }
                val leftPad = when {
                    timeSig != null && (m.repeatStart || m.doubleBarStart) -> if (twoDigit) 31f else 27f
                    timeSig != null -> if (twoDigit) 20f else 16f
                    m.repeatStart -> 16f
                    m.doubleBarStart -> 9f
                    else -> 5f
                }
                val rightPad = when {
                    m.repeatEnd -> 16f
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
                        barHeight = barBot - barTop,
                        chordTypeface = chordTf,
                        bravuraTypeface = bravuraTf,
                        color = Color.BLACK
                    )
                }
            }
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
