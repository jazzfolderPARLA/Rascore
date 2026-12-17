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
    private const val MARGIN_X = 34f
    private const val MARGIN_TOP = 38f
    private const val MARGIN_BOT = 36f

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
        val cellW = (PAGE_W - 2f * MARGIN_X) / 4f

        rows.forEachIndexed { rIdx, row ->
            val hasAnyAnn = row.any { annByMeasure[it.number].orEmpty().isNotEmpty() }
            val rowH = if (hasAnyAnn) 74f else 54f
            if (y + rowH > PAGE_H - MARGIN_BOT) {
                pdf.finishPage(page)
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
                canvas = page.canvas
                y = MARGIN_TOP
            }

            for (col in 0 until 4) {
                val m = row.getOrNull(col) ?: continue
                drawMeasure(
                    canvas, m, MARGIN_X + col * cellW, y, cellW, rowH,
                    col == 0, rIdx == 0 && col == 0,
                    song.beatsPerMeasure, song.beatType, shift, targetFifths,
                    annByMeasure[m.number].orEmpty(), hasAnyAnn,
                    grids[m.number] ?: song.beatsPerMeasure.coerceIn(2, 12),
                    chordTf, bravuraTf
                )
            }
            y += rowH + 8f
        }

        pdf.finishPage(page)
        return pageNum
    }

    private fun drawHeader(canvas: Canvas, song: ParsedSong, tf: Typeface): Float {
        val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf; textSize = 19f; color = Color.BLACK; textAlign = Paint.Align.CENTER; isFakeBoldText = true
        }
        val metaP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 11f; color = Color.DKGRAY }
        canvas.drawText(song.title, PAGE_W / 2f, MARGIN_TOP + 14f, titleP)
        val leftMeta = buildString {
            if (song.style.isNotBlank()) append("(${song.style})")
            if (song.tempo != null) { if (isNotEmpty()) append(" "); append("♩=${song.tempo}") }
        }
        val metaY = MARGIN_TOP + 30f
        if (leftMeta.isNotBlank()) canvas.drawText(leftMeta, MARGIN_X, metaY, metaP)
        if (song.composer.isNotBlank()) {
            metaP.textAlign = Paint.Align.RIGHT
            canvas.drawText(song.composer, PAGE_W - MARGIN_X, metaY, metaP)
        }
        return metaY + 14f
    }

    private fun drawMeasure(
        canvas: Canvas, m: ParsedMeasure, x: Float, y: Float, w: Float, h: Float,
        isFirstCol: Boolean, isFirstOverall: Boolean, defaultBeats: Int, defaultBeatType: Int,
        shift: Int, targetFifths: Int, anns: List<MeasureAnnotationEntity>, reserveAnn: Boolean,
        slotCount: Int, chordTf: Typeface, bravuraTf: Typeface
    ) {
        val barTop = y + (if (reserveAnn) 28f else 12f)
        val barBot = y + h - 4f
        val midY = (barTop + barBot) / 2f
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 1.2f; strokeCap = Paint.Cap.ROUND }
        val thickP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 2.8f }
        val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }

        val timeSig = m.timeSignatureChange ?: if (isFirstOverall) (defaultBeats to defaultBeatType) else null
        val twoDigit = (timeSig?.first ?: 0) >= 10 || (timeSig?.second ?: 0) >= 10
        val rStartX = when {
            timeSig != null && twoDigit -> x + 19f
            timeSig != null -> x + 15f
            else -> x + 1.5f
        }
        when {
            m.repeatStart -> {
                canvas.drawLine(rStartX, barTop, rStartX, barBot, thickP)
                canvas.drawLine(rStartX + 4f, barTop, rStartX + 4f, barBot, lineP)
                canvas.drawCircle(rStartX + 8.5f, midY - 4f, 1.8f, dotP)
                canvas.drawCircle(rStartX + 8.5f, midY + 4f, 1.8f, dotP)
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
                canvas.drawLine(rx - 4f, barTop, rx - 4f, barBot, lineP)
                canvas.drawCircle(rx - 8.5f, midY - 4f, 1.8f, dotP)
                canvas.drawCircle(rx - 8.5f, midY + 4f, 1.8f, dotP)
            }
            m.finalBarEnd -> { canvas.drawLine(rx, barTop, rx, barBot, thickP); canvas.drawLine(rx - 4f, barTop, rx - 4f, barBot, lineP) }
            m.doubleBarEnd -> { canvas.drawLine(rx - 3.5f, barTop, rx - 3.5f, barBot, lineP); canvas.drawLine(rx, barTop, rx, barBot, lineP) }
            else -> canvas.drawLine(rx, barTop, rx, barBot, lineP)
        }

        val badgeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = 9.5f; color = Color.BLACK; isFakeBoldText = true }
        var topCursorX = x + 3f
        if (m.rehearsalMark != null) {
            val tw = badgeP.measureText(m.rehearsalMark) + 6f
            canvas.drawRect(topCursorX, y, topCursorX + tw, y + 11f, dotP)
            badgeP.color = Color.WHITE; canvas.drawText(m.rehearsalMark, topCursorX + 3f, y + 9f, badgeP)
            badgeP.color = Color.BLACK; topCursorX += tw + 4f
        }
        if (m.endingNumber != null) {
            canvas.drawLine(x + 1f, barTop - 3f, x + w * 0.65f, barTop - 3f, lineP)
            canvas.drawText("${m.endingNumber}.", topCursorX, y + 9f, badgeP); topCursorX += 14f
        }
        if (m.staffText != null) {
            if (m.staffText.contains("𝄋")) {
                val segP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravuraTf; textSize = 11f; color = Color.BLACK }
                canvas.drawText("\uE047", topCursorX, y + 10f, segP)
                topCursorX += 10f
            }
            val cleanTxt = m.staffText.replace("𝄋", "").trim()
            if (cleanTxt.isNotEmpty()) {
                badgeP.color = Color.DKGRAY
                canvas.drawText(cleanTxt, topCursorX, y + 9f, badgeP)
            }
        }

        if (anns.isNotEmpty()) {
            val noteP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bravuraTf; textSize = 14f; color = Color.rgb(21, 101, 192); textAlign = Paint.Align.CENTER }
            val tieP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(21, 101, 192); style = Paint.Style.STROKE; strokeWidth = 1.2f }
            val innerL = x + 10f
            val slotW = (w - 20f) / slotCount.coerceAtLeast(1)
            anns.forEach { ann ->
                val cx = innerL + (ann.slotIndex + 0.5f) * slotW
                val dot = if (ann.hasDot) "\uE1E7" else ""
                canvas.drawText("${ann.symbolType.smuflChar}$dot", cx, y + 23f, noteP)
                if (ann.hasTieToNext) {
                    val path = Path().apply {
                        moveTo(cx + 2f, y + 25f); quadTo(cx + slotW * 0.5f, y + 31f, (cx + slotW - 2f).coerceAtMost(x + w - 4f), y + 25f)
                    }
                    canvas.drawPath(path, tieP)
                }
            }
        }

        if (timeSig != null) {
            val tsP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = 11f; color = Color.BLACK; isFakeBoldText = true }
            canvas.drawText("${timeSig.first}", x + 3f, midY - 1f, tsP)
            canvas.drawText("${timeSig.second}", x + 3f, midY + 9f, tsP)
        }

        val slashP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 1.8f; strokeCap = Paint.Cap.ROUND }
        when (m.repeatMode) {
            MeasureRepeatMode.ONE_BAR -> {
                val cx = x + w / 2f
                canvas.drawLine(cx - 4.5f, midY + 5.5f, cx + 4.5f, midY - 5.5f, slashP)
                canvas.drawCircle(cx - 4.5f, midY - 2.5f, 1.6f, dotP)
                canvas.drawCircle(cx + 4.5f, midY + 2.5f, 1.6f, dotP)
            }
            MeasureRepeatMode.TWO_BAR_SECOND -> {
                val cx = if (isFirstCol) x + w / 2f else x
                canvas.drawLine(cx - 5.5f, midY + 6f, cx + 1f, midY - 6f, slashP)
                canvas.drawLine(cx - 1f, midY + 6f, cx + 5.5f, midY - 6f, slashP)
                canvas.drawCircle(cx - 6f, midY - 2.5f, 1.6f, dotP)
                canvas.drawCircle(cx + 6f, midY + 2.5f, 1.6f, dotP)
            }
            MeasureRepeatMode.TWO_BAR_FIRST -> {}
            MeasureRepeatMode.NONE -> {
                val chords = m.chords.map { ChordTransposer.transposeChord(it.chord, shift, targetFifths) }
                if (chords.isEmpty()) {
                    val ncP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = 13f; color = Color.GRAY; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
                    canvas.drawText("N.C.", x + w / 2f, midY + 4.5f, ncP)
                } else {
                    val leftPad = when {
                        timeSig != null && (m.repeatStart || m.doubleBarStart) -> if (twoDigit) 33f else 29f
                        timeSig != null -> if (twoDigit) 22f else 18f
                        m.repeatStart -> 15f
                        m.doubleBarStart -> 9f
                        else -> 6f
                    }
                    val rightPad = if (m.repeatEnd) 14f else 6f
                    val chP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = chordTf; color = Color.BLACK; isFakeBoldText = true
                        textSize = when { chords.size >= 4 -> 10.5f; chords.size == 3 -> 12f; chords.size == 2 -> 15f; else -> 19f }
                    }
                    val availW = (x + w - rightPad) - (x + leftPad)
                    val step = availW / chords.size
                    chords.forEachIndexed { idx, txt -> canvas.drawText(txt, x + leftPad + idx * step, midY + 5.5f, chP) }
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
