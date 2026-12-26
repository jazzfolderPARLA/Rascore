package com.tuapp.chords.data

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.tuapp.chords.R
import com.tuapp.chords.parser.*
import com.tuapp.chords.ui.ChartEditorOps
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
        context: Context, database: AppDatabase, entries: List<PdfSongInput>,
        instrument: InstrumentTransposition = InstrumentTransposition.C, outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val chordTypeface = ResourcesCompat.getFont(context, R.font.petaluma_script) ?: Typeface.DEFAULT
            val bravuraTypeface = ResourcesCompat.getFont(context, R.font.bravura_text) ?: Typeface.DEFAULT
            val pdf = PdfDocument()
            var pageNum = 1
            try {
                for (entry in entries) {
                    val file = File(entry.song.localXmlPath)
                    if (!file.exists()) continue
                    val parsed = MusicXmlParser.parseFromBytes(file.readBytes(), file.name).first
                    val annotations = database.annotationDao().getAnnotationsForSongOnce(entry.song.id)
                    val grids = database.measureGridDao().getGridsForSongOnce(entry.song.id).associate { it.measureNumber to it.slotCount }
                    val effectiveShift = entry.transposeSemitones + instrument.semitones
                    val effectiveFifths = applyInstrumentFifths(entry.targetFifths ?: parsed.originalFifths, instrument)
                    pageNum = drawSongPages(pdf, pageNum, parsed, annotations, grids, effectiveShift, effectiveFifths, chordTypeface, bravuraTypeface)
                }
                context.contentResolver.openOutputStream(outputUri)?.use { pdf.writeTo(it) }
                    ?: throw IllegalStateException("No se pudo guardar el PDF")
            } finally { pdf.close() }
        }
    }

    suspend fun exportSetlistIndexPdf(
        context: Context, setlistName: String, items: List<SetlistSongDetail>,
        instrument: InstrumentTransposition = InstrumentTransposition.C, outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tf = ResourcesCompat.getFont(context, R.font.petaluma_script) ?: Typeface.DEFAULT
            val pdf = PdfDocument(); var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
            var canvas = page.canvas

            val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 22f; color = Color.BLACK; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val subP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 12f; color = Color.DKGRAY; textAlign = Paint.Align.CENTER }
            val numP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 15f; color = Color.rgb(230, 96, 0); isFakeBoldText = true }
            val rowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 15f; color = Color.BLACK; isFakeBoldText = true }
            val infoP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = 12f; color = Color.DKGRAY; textAlign = Paint.Align.RIGHT }
            val lineP = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.7f }

            fun drawTopHeader(): Float {
                canvas.drawText(setlistName, PAGE_W / 2f, MARGIN_TOP + 16f, titleP)
                canvas.drawText("${items.size} canciones  •  RaScore", PAGE_W / 2f, MARGIN_TOP + 34f, subP)
                return MARGIN_TOP + 58f
            }

            var y = drawTopHeader()
            val fifthsMap = mapOf(0 to "C", 1 to "G", 2 to "D", 3 to "A", 4 to "E", 5 to "B", 6 to "F#", 7 to "C#", 8 to "G#", 10 to "A#", -1 to "F", -2 to "Bb", -3 to "Eb", -4 to "Ab", -5 to "Db", -6 to "Gb")
            val minorMap = mapOf(0 to "Am", 1 to "Em", 2 to "Bm", 3 to "F#m", 4 to "C#m", 5 to "G#m", 6 to "D#m", 7 to "A#m", -1 to "Dm", -2 to "Gm", -3 to "Cm", -4 to "Fm", -5 to "Bbm", -6 to "Ebm")

            try {
                items.forEachIndexed { idx, detail ->
                    if (y + 28f > PAGE_H - MARGIN_BOT) {
                        pdf.finishPage(page)
                        page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
                        canvas = page.canvas; y = drawTopHeader()
                    }
                    canvas.drawText("${idx + 1}.", MARGIN_X + 6f, y, numP)
                    canvas.drawText(detail.song.title, MARGIN_X + 38f, y, rowP)
                    val effFifths = applyInstrumentFifths(detail.item.targetFifths ?: detail.song.originalFifths, instrument)
                    val keyLbl = if (detail.song.isMinor) minorMap[effFifths] else fifthsMap[effFifths]
                    val rightInfo = listOfNotNull(detail.song.composer.takeIf { it.isNotBlank() }, keyLbl).joinToString("  •  ")
                    if (rightInfo.isNotBlank()) canvas.drawText(rightInfo, PAGE_W - MARGIN_X - 4f, y, infoP)
                    canvas.drawLine(MARGIN_X, y + 7f, PAGE_W - MARGIN_X, y + 7f, lineP)
                    y += 26f
                }
                pdf.finishPage(page)
                context.contentResolver.openOutputStream(outputUri)?.use { pdf.writeTo(it) }
                    ?: throw IllegalStateException("No se pudo guardar el PDF")
            } finally { pdf.close() }
        }
    }

    private fun drawSongPages(
        pdf: PdfDocument, startPageNum: Int, song: ParsedSong,
        annotations: List<MeasureAnnotationEntity>, grids: Map<Int, Int>,
        shift: Int, targetFifths: Int, chordTf: Typeface, bravuraTf: Typeface
    ): Int {
        var pageNum = startPageNum
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
        var canvas = page.canvas
        var y = drawHeader(canvas, song, chordTf, bravuraTf)

        val defBarCells = if (song.barsPerLine >= 8) 2 else defaultBeatsPerMeasure(song.beatsPerMeasure, song.beatType)
        val minCols = maxOf(4, song.barsPerLine)
        val rowTargetUnits = minCols * defBarCells
        val rows = buildRows(song.measures, song.barsPerLine, defBarCells)
        val annByMeasure = annotations.groupBy { it.measureNumber }
        val usableW = PAGE_W - 2f * MARGIN_X - GUTTER_W
        var runningTs = song.beatsPerMeasure to song.beatType

        rows.forEachIndexed { rIdx, row ->
            val hasCustom = row.any { it.customCellCount != null }
            val sumUnits = row.sumOf { (it.customCellCount ?: defBarCells) }
            val totalUnits = if (hasCustom) maxOf(rowTargetUnits, sumUnits).coerceAtLeast(1) else maxOf(minCols, row.size)
            val hasTopMarks = row.any { it.rehearsalMark != null || it.hasSegno || it.hasCoda || it.hasFermata || !it.staffText.isNullOrBlank() }
            val hasAnyAnn = row.any { annByMeasure[it.number].orEmpty().isNotEmpty() }
            val hasBottomSpace = row.any { !it.repeatCountText.isNullOrBlank() || !it.bottomText.isNullOrBlank() }

            val marksBand = if (hasTopMarks) 16f else 0f
            val annBand = if (hasAnyAnn) 18f else 0f
            val topReserve = if (hasTopMarks || hasAnyAnn) marksBand + annBand else 8f
            val barH = if (minCols >= 8) 38f else 44f
            val bottomReserve = if (hasBottomSpace) 19f else 3f
            val rowH = topReserve + barH + bottomReserve

            if (y + rowH > PAGE_H - MARGIN_BOT) {
                pdf.finishPage(page)
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum++).create())
                canvas = page.canvas; y = MARGIN_TOP
            }

            val gutterTs = row.firstOrNull()?.timeSignatureChange ?: if (rIdx == 0) (song.beatsPerMeasure to song.beatType) else null
            if (gutterTs != null) {
                val barTop = y + topReserve
                ChordRenderer.drawTimeSignature(canvas, gutterTs.first, gutterTs.second, MARGIN_X + (GUTTER_W - 2f) / 2f, barTop, barTop + barH, chordTf, Color.BLACK, GUTTER_W - 3f)
            }

            var curX = MARGIN_X + GUTTER_W
            for (col in 0 until row.size) {
                val m = row[col]; val prevM = row.getOrNull(col - 1); val nextM = row.getOrNull(col + 1)
                m.timeSignatureChange?.let { runningTs = it }
                val mDefaultSlots = defaultBeatsPerMeasure(runningTs.first, runningTs.second).coerceIn(2, 12)
                val units = if (hasCustom) (m.customCellCount ?: defBarCells) else 1
                val cellW = usableW * (units.toFloat() / totalUnits.toFloat())
                val nextHasLeftBar = nextM != null && (nextM.repeatStart || nextM.doubleBarStart)
                drawMeasure(
                    canvas, m, curX, y, cellW, marksBand, annBand, topReserve, barH, bottomReserve,
                    col == 0, col == row.lastIndex, prevM?.repeatEnd == true, nextHasLeftBar, nextM?.timeSignatureChange,
                    shift, targetFifths, song.originalFifths, annByMeasure[m.number].orEmpty(), grids[m.number] ?: mDefaultSlots, mDefaultSlots,
                    chordTf, bravuraTf
                )
                curX += cellW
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
            ChordRenderer.drawTempoMark(canvas, song.style, song.tempo, song.tempoBeatUnit, song.tempoBeatDot, MARGIN_X, metaY, 11.5f, tf, bravuraTf, Color.DKGRAY)
        }
        if (song.composer.isNotBlank()) { metaP.textAlign = Paint.Align.RIGHT; canvas.drawText(song.composer, PAGE_W - MARGIN_X, metaY, metaP) }
        return metaY + 12f
    }

    private fun drawMeasure(
        canvas: Canvas, m: ParsedMeasure, x: Float, y: Float, w: Float,
        marksBand: Float, annBand: Float, topReserve: Float, barH: Float, bottomReserve: Float,
        isFirstCol: Boolean, isLastCol: Boolean, prevHasRepeatEnd: Boolean, nextHasLeftBar: Boolean,
        nextTimeSig: Pair<Int, Int>?,
        shift: Int, targetFifths: Int, sourceFifths: Int, anns: List<MeasureAnnotationEntity>, slotCount: Int, beatCount: Int,
        chordTf: Typeface, bravuraTf: Typeface
    ) {
        val barTop = y + topReserve; val barBot = barTop + barH; val midY = (barTop + barBot) / 2f
        val crimson = Color.rgb(198, 40, 40)
        val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 1.2f; strokeCap = Paint.Cap.BUTT }
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
        val maskP = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
        val thickW = 3.2f; val thinGap = 2.5f; val wingLen = 2.8f; val dotR = 2.7f
        val dotY1 = barTop + barH * 0.38f; val dotY2 = barTop + barH * 0.62f

        val leftBarX = when { prevHasRepeatEnd -> x + 2.5f; isFirstCol -> x + 0.8f; else -> x + 0.5f }
        var leftBarExtent = 2.5f
        when {
            m.repeatStart -> {
                canvas.drawRect(leftBarX, barTop, leftBarX + thickW, barBot, fillP)
                canvas.drawRect(leftBarX, barTop, leftBarX + thickW + wingLen, barTop + 1.3f, fillP)
                canvas.drawRect(leftBarX, barBot - 1.3f, leftBarX + thickW + wingLen, barBot, fillP)
                val thinX = leftBarX + thickW + thinGap
                canvas.drawLine(thinX, barTop, thinX, barBot, lineP)
                canvas.drawCircle(thinX + 5.4f, dotY1, dotR, fillP); canvas.drawCircle(thinX + 5.4f, dotY2, dotR, fillP)
                leftBarExtent = (thinX - x) + 9f
            }
            m.doubleBarStart -> {
                canvas.drawLine(leftBarX, barTop, leftBarX, barBot, lineP); canvas.drawLine(leftBarX + 3.5f, barTop, leftBarX + 3.5f, barBot, lineP)
                leftBarExtent = (leftBarX - x) + 6f
            }
            isFirstCol -> { canvas.drawLine(leftBarX, barTop, leftBarX, barBot, lineP); leftBarExtent = (leftBarX - x) + 2.5f }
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
                canvas.drawCircle(thinX - 5.4f, dotY1, dotR, fillP); canvas.drawCircle(thinX - 5.4f, dotY2, dotR, fillP)
            }
            m.finalBarEnd -> { canvas.drawRect(rightEdge - thickW, barTop, rightEdge, barBot, fillP); canvas.drawLine(rightEdge - thickW - 2.6f, barTop, rightEdge - thickW - 2.6f, barBot, lineP) }
            m.doubleBarEnd -> if (!nextHasLeftBar) { canvas.drawLine(rightEdge - 3.5f, barTop, rightEdge - 3.5f, barBot, lineP); canvas.drawLine(rightEdge, barTop, rightEdge, barBot, lineP) }
            !nextHasLeftBar -> canvas.drawLine(rightEdge, barTop, rightEdge, barBot, lineP)
        }

        var rightPad = when { m.repeatEnd -> 17f; m.finalBarEnd -> 9f; m.doubleBarEnd -> 8f; else -> 5f }
        if (nextTimeSig != null) {
            val maxTsW = 18f
            val tsW = ChordRenderer.measureTimeSignatureWidth(nextTimeSig.first, nextTimeSig.second, barH, chordTf, maxTsW)
            ChordRenderer.drawTimeSignature(canvas, nextTimeSig.first, nextTimeSig.second, (x + w) - rightPad - tsW / 2f, barTop, barBot, chordTf, Color.BLACK, maxTsW)
            rightPad += tsW + 3.5f
        }

        val staffEntries = ChartEditorOps.parseBeatTexts(m.staffText)
        val legacyStaff = staffEntries.filter { it.beatSlot == null }.joinToString(" ") { it.text }.ifBlank { null }
        val anchoredStaff = staffEntries.filter { it.beatSlot != null }

        val botEntries = ChartEditorOps.parseBeatTexts(m.bottomText)
        val legacyBot = botEntries.filter { it.beatSlot == null }.joinToString(" ") { it.text }.ifBlank { null }
        val anchoredBot = botEntries.filter { it.beatSlot != null }

        val gridLeft = x + maxOf(leftBarExtent, if (prevHasRepeatEnd) 6f else 4f)
        val gridRight = (x + w - rightPad).coerceAtLeast(gridLeft + 10f)
        val safeBeats = beatCount.coerceAtLeast(1)
        val beatSlotW = (gridRight - gridLeft) / safeBeats

        val hasLeftMarks = m.rehearsalMark != null || m.hasSegno || m.hasCoda || m.hasFermata || legacyStaff != null
        if (marksBand > 0f) {
            if (hasLeftMarks) {
                ChordRenderer.drawTopStrip(canvas, m.rehearsalMark, m.hasSegno, m.hasCoda, legacyStaff, x + 1.5f, x + w - 2f, y, y + marksBand - 1.5f, chordTf, bravuraTf, Color.BLACK, Color.WHITE, crimson, m.hasFermata)
            }
            if (anchoredStaff.isNotEmpty()) {
                val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = (marksBand * 0.78f).coerceAtLeast(8.5f); color = crimson }
                anchoredStaff.forEach { entry ->
                    val sIdx = (entry.beatSlot ?: 0).coerceIn(0, safeBeats - 1)
                    val tb = Rect(); txtP.getTextBounds(entry.text, 0, entry.text.length, tb)
                    canvas.drawText(entry.text, gridLeft + sIdx * beatSlotW + 1f, y + marksBand / 2f - (tb.top + tb.bottom) / 2f, txtP)
                }
            }
        }

        val hasEndingLabel = (m.endingRole == EndingSpanRole.START || m.endingRole == EndingSpanRole.SINGLE) && !m.endingNumber.isNullOrBlank()
        drawEndingBracket(canvas, m, x, w, barTop, isFirstCol, prevHasRepeatEnd, repeatEndOuterX, lineP, chordTf)

        if (anns.isNotEmpty() && annBand > 0f) {
            val annTop = y + marksBand
            val annBoxH = (annBand - 1.5f).coerceAtLeast(10f)
            val tieP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = crimson; style = Paint.Style.STROKE; strokeWidth = 1.2f }
            val slotW = (gridRight - gridLeft).coerceAtLeast(12f) / slotCount.coerceAtLeast(1)
            anns.forEach { ann ->
                val slotLeft = gridLeft + ann.slotIndex * slotW
                ChordRenderer.drawRhythmSymbol(canvas, ann.symbolType, ann.hasDot, slotLeft, annTop, slotW, annBoxH, bravuraTf, crimson)
                if (ann.hasTieToNext) {
                    val cx = slotLeft + slotW / 2f; val tieY = annTop + annBoxH * 0.90f
                    val path = Path().apply { moveTo(cx + 2f, tieY); quadTo(cx + slotW * 0.5f, tieY + 3.5f, (cx + slotW - 2f).coerceAtMost(x + w - 4f), tieY) }
                    canvas.drawPath(path, tieP)
                }
            }
        }

        val slashP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 2.3f; strokeCap = Paint.Cap.ROUND }
        when (m.repeatMode) {
            MeasureRepeatMode.ONE_BAR -> {
                val cx = x + w / 2f
                canvas.drawLine(cx - 6.5f, midY + 7.5f, cx + 6.5f, midY - 7.5f, slashP)
                canvas.drawCircle(cx - 6.5f, midY - 3.5f, 2.3f, fillP); canvas.drawCircle(cx + 6.5f, midY + 3.5f, 2.3f, fillP)
            }
            MeasureRepeatMode.TWO_BAR_SECOND -> {
                val cx = if (isFirstCol) x + w / 2f else x
                if (!isFirstCol) canvas.drawRect(cx - 8f, midY - 10.5f, cx + 8f, midY + 10.5f, maskP)
                canvas.drawLine(cx - 7.5f, midY + 8.5f, cx + 1f, midY - 8.5f, slashP); canvas.drawLine(cx - 1f, midY + 8.5f, cx + 7.5f, midY - 8.5f, slashP)
                canvas.drawCircle(cx - 8.2f, midY - 3.5f, 2.3f, fillP); canvas.drawCircle(cx + 8.2f, midY + 3.5f, 2.3f, fillP)
            }
            MeasureRepeatMode.TWO_BAR_FIRST -> {}
            MeasureRepeatMode.NONE -> {
                val chords = m.chords.map { ChordTransposer.transposeSymbol(it.chord, shift, targetFifths, sourceFifths) }
                if (chords.isNotEmpty()) {
                    ChordRenderer.drawMeasureChords(canvas, chords, gridLeft + 2f, gridRight, midY, barH, chordTf, bravuraTf, Color.BLACK, hasEndingLabel)
                }
            }
        }

        val bottomLegacyLabel = listOfNotNull(legacyBot, m.repeatCountText?.takeIf { it.isNotBlank() }).joinToString(" ").ifBlank { null }
        if (bottomLegacyLabel != null) {
            val anchorX = if (m.repeatEnd) repeatEndOuterX else rightEdge - 2f
            ChordRenderer.drawBottomText(canvas, bottomLegacyLabel, x + 2f, anchorX, barBot + 1.5f, barBot + bottomReserve, chordTf, if (legacyBot != null) crimson else Color.BLACK)
        }
        if (anchoredBot.isNotEmpty()) {
            val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = (bottomReserve * 0.72f).coerceAtLeast(8.5f); color = crimson }
            anchoredBot.forEach { entry ->
                val sIdx = (entry.beatSlot ?: 0).coerceIn(0, safeBeats - 1)
                val tb = Rect(); txtP.getTextBounds(entry.text, 0, entry.text.length, tb)
                canvas.drawText(entry.text, gridLeft + sIdx * beatSlotW + 1f, barBot + 1.5f + bottomReserve / 2f - (tb.top + tb.bottom) / 2f, txtP)
            }
        }
    }

    private fun drawEndingBracket(
        canvas: Canvas, m: ParsedMeasure, x: Float, w: Float, barTop: Float,
        isFirstCol: Boolean, prevHasRepeatEnd: Boolean, repeatEndOuterX: Float, lineP: Paint, chordTf: Typeface
    ) {
        val role = m.endingRole; val num = m.endingNumber
        if (role == EndingSpanRole.NONE || num == null) return
        val bracketP = Paint(lineP).apply { strokeWidth = 1.15f }
        val startX = when { role == EndingSpanRole.MIDDLE || role == EndingSpanRole.STOP -> x; prevHasRepeatEnd -> x + 3.5f; isFirstCol -> x + 0.8f; else -> x + 1.5f }
        val endX = when { role == EndingSpanRole.START || role == EndingSpanRole.MIDDLE -> x + w; m.repeatEnd -> repeatEndOuterX; else -> x + w - 2f }
        canvas.drawLine(startX, barTop, endX, barTop, bracketP)
        if (role == EndingSpanRole.START || role == EndingSpanRole.SINGLE) {
            canvas.drawLine(startX, barTop, startX, barTop + 8f, bracketP)
            if (num.isNotBlank()) {
                val endP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = chordTf; textSize = 10.5f; color = Color.BLACK; isFakeBoldText = true }
                canvas.drawText("$num.", startX + 3.5f, barTop + 10f, endP)
            }
        }
    }

    private fun buildRows(measures: List<ParsedMeasure>, barsPerLine: Int, defBarCells: Int): List<List<ParsedMeasure>> {
        val maxCols = if (barsPerLine >= 8) 8 else 4
        val rowTargetUnits = maxCols * defBarCells
        val rows = mutableListOf<List<ParsedMeasure>>()
        var current = mutableListOf<ParsedMeasure>()
        var curUnits = 0
        for (m in measures) {
            val mUnits = m.customCellCount ?: defBarCells
            val hasCustom = m.customCellCount != null || current.any { it.customCellCount != null }
            if (current.isNotEmpty() && (m.startsNewLine || (!hasCustom && current.size >= maxCols) || (hasCustom && curUnits + mUnits > rowTargetUnits))) {
                rows.add(current); current = mutableListOf(); curUnits = 0
            }
            current.add(m); curUnits += mUnits
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }
}
