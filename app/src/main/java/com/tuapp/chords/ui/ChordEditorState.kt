package com.tuapp.chords.ui

import com.tuapp.chords.parser.*
import kotlin.math.roundToInt

enum class EditorTabMode { CHORDS, RHYTHM, TEXT }

data class EditorCursor(val measureIndex: Int, val beatSlot: Int)

val IRealTensionOptions = listOf(
    "Δ", "-7", "ø7", "o7", "7",
    "-", "o", "+", "6", "6/9",
    "9", "7alt", "7b9", "7#9", "7sus",
    "Δ7#11", "Δ7b5", "Δ7#5", "Δ7#9",
    "Δ9", "Δ9#11", "Δ13", "Δ13#11",
    "-9", "-6", "-6/9", "-7b6", "-9b6",
    "-11", "-13", "-b6", "-#5", "ø9",
    "-Δ", "-Δ9", "-Δ11", "-Δ13", "oΔ",
    "sus2", "sus4", "add2", "add4", "5",
    "-add2", "-add4",
    "7b9sus", "7b9b13sus", "7add3sus", "9sus", "13sus",
    "7#11", "7b5", "7#5", "7b13", "7#9#11",
    "7#9b5", "7#9#5", "7b9#11", "7b9b5", "7b9#9",
    "7b9b13", "7b9#5", "7add13",
    "9#11", "9b5", "9#5",
    "13", "13#11", "13#9", "13b9"
)

private data class FlatCell(
    val chord: ChordSymbol? = null,
    val barStart: Boolean = false,
    val repeatStart: Boolean = false,
    val doubleBarStart: Boolean = false,
    val rehearsalMark: String? = null,
    val hasSegno: Boolean = false,
    val hasCoda: Boolean = false,
    val hasFermata: Boolean = false,
    val endingNumber: String? = null,
    val endingRole: EndingSpanRole = EndingSpanRole.NONE,
    val staffText: String? = null,
    val timeSig: Pair<Int, Int>? = null,
    val repeatMode: MeasureRepeatMode = MeasureRepeatMode.NONE,
    val repeatEnd: Boolean = false,
    val doubleBarEnd: Boolean = false,
    val finalBarEnd: Boolean = false,
    val bottomText: String? = null,
    val repeatCountText: String? = null
)

object ChartEditorOps {

    fun parseTypedChord(rawInput: String): ChordSymbol? {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty() || cleaned.equals("N.C.", true) || cleaned.equals("NC", true)) return null
        if (cleaned == "/") return ChordSymbol("/", 0, "")

        val parts = cleaned.split("/", limit = 2)
        val main = parts[0].trim()
        val bassPart = parts.getOrNull(1)?.trim()

        val rm = Regex("^([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭]?)(.*)$").find(main) ?: return null
        val rootStep = rm.groupValues[1].uppercase()
        val rootAlter = when (rm.groupValues[2]) {
            "##", "𝄪" -> 2; "bb", "𝄫" -> -2; "#", "♯" -> 1; "b", "♭" -> -1; else -> 0
        }
        val qual = normalizeTypedQuality(rm.groupValues[3].trim())

        var bassStep: String? = null
        var bassAlter = 0
        if (!bassPart.isNullOrBlank()) {
            val bm = Regex("^([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭]?)$").find(bassPart)
            if (bm != null) {
                bassStep = bm.groupValues[1].uppercase()
                bassAlter = when (bm.groupValues[2]) {
                    "##", "𝄪" -> 2; "bb", "𝄫" -> -2; "#", "♯" -> 1; "b", "♭" -> -1; else -> 0
                }
            }
        }
        return ChordSymbol(rootStep, rootAlter, qual, bassStep, bassAlter)
    }

    private fun normalizeTypedQuality(raw: String): String {
        if (raw.isEmpty()) return ""
        var q = raw.replace("♯", "#").replace("♭", "b").replace("°", "o").replace("^", "Δ")
        q = when {
            q == "maj7" || q == "Maj7" || q == "M7" || q == "Δ7" -> "Δ"
            q.startsWith("maj") -> "Δ" + q.removePrefix("maj")
            q.startsWith("Maj") -> "Δ" + q.removePrefix("Maj")
            q.startsWith("MAJ", true) -> "Δ" + q.substring(3)
            q.startsWith("M9") || q.startsWith("M13") -> "Δ" + q.substring(1)
            q == "M" -> "Δ"
            q.equals("m7b5", true) || q.equals("m7-5", true) -> "ø7"
            q.equals("dim7", true) -> "o7"
            q.equals("dim", true) -> "o"
            q.equals("mmaj7", true) || q.equals("mM7", false) || q == "-Δ7" -> "-Δ"
            q.startsWith("mmaj", true) -> "-Δ" + q.substring(4)
            q.startsWith("mM") -> "-Δ" + q.substring(2)
            q.startsWith("m") -> "-" + q.substring(1)
            else -> q
        }
        return q.replace("h", "ø")
    }

    fun slotsForMeasure(song: ParsedSong, measureIndex: Int): Int {
        val m = song.measures.getOrNull(measureIndex)
        if (m?.customCellCount != null) return m.customCellCount.coerceIn(1, 16)
        if (song.barsPerLine >= 8) return 2
        var beats = song.beatsPerMeasure
        for (i in 0..measureIndex.coerceAtMost(song.measures.lastIndex)) {
            song.measures[i].timeSignatureChange?.let { beats = it.first }
        }
        return beats.coerceIn(1, 12)
    }

    fun timeSigAt(song: ParsedSong, measureIndex: Int): Pair<Int, Int> {
        var ts = song.beatsPerMeasure to song.beatType
        for (i in 0..measureIndex.coerceAtMost(song.measures.lastIndex)) {
            song.measures[i].timeSignatureChange?.let { ts = it }
        }
        return ts
    }

    fun chordAt(m: ParsedMeasure, beatSlot: Int): TimedChord? =
        m.chords.find { (it.beatPosition - 1f).roundToInt().coerceAtLeast(0) == beatSlot }

    fun withChordAt(song: ParsedSong, cursor: EditorCursor, newChord: ChordSymbol?): ParsedSong {
        val list = song.measures.toMutableList()
        val m = list.getOrNull(cursor.measureIndex) ?: return song
        val beatPos = cursor.beatSlot + 1f
        val filtered = m.chords.filterNot { (it.beatPosition - 1f).roundToInt().coerceAtLeast(0) == cursor.beatSlot }.toMutableList()
        if (newChord != null) filtered.add(TimedChord(beatPos, newChord))
        filtered.sortBy { it.beatPosition }
        list[cursor.measureIndex] = m.copy(chords = filtered, repeatMode = MeasureRepeatMode.NONE)
        return song.copy(measures = list)
    }

    fun inputNote(song: ParsedSong, cursor: EditorCursor, step: String, awaitingBass: Boolean): Pair<ParsedSong, Boolean> {
        val m = song.measures.getOrNull(cursor.measureIndex) ?: return song to false
        val existing = chordAt(m, cursor.beatSlot)?.chord
        if (awaitingBass && existing != null && existing.rootStep != "/") {
            return withChordAt(song, cursor, existing.copy(bassStep = step, bassAlter = 0)) to false
        }
        return withChordAt(song, cursor, ChordSymbol(rootStep = step, rootAlter = 0, qualityText = "")) to false
    }

    fun setAccidental(song: ParsedSong, cursor: EditorCursor, alter: Int, editingBass: Boolean, toggleIfSame: Boolean = true): ParsedSong {
        val m = song.measures.getOrNull(cursor.measureIndex) ?: return song
        val existing = chordAt(m, cursor.beatSlot)?.chord ?: return song
        val updated = if (editingBass && existing.bassStep != null) {
            val next = if (toggleIfSame && existing.bassAlter == alter) 0 else alter
            existing.copy(bassAlter = next)
        } else {
            val next = if (toggleIfSame && existing.rootAlter == alter) 0 else alter
            existing.copy(rootAlter = next)
        }
        return withChordAt(song, cursor, updated)
    }

    fun setQuality(song: ParsedSong, cursor: EditorCursor, quality: String): ParsedSong {
        val m = song.measures.getOrNull(cursor.measureIndex) ?: return song
        val existing = chordAt(m, cursor.beatSlot)?.chord ?: return song
        return withChordAt(song, cursor, existing.copy(qualityText = quality))
    }

    fun toggleSimpleQuality(song: ParsedSong, cursor: EditorCursor, token: String): ParsedSong {
        val m = song.measures.getOrNull(cursor.measureIndex) ?: return song
        val existing = chordAt(m, cursor.beatSlot)?.chord ?: return song
        val nextQ = if (existing.qualityText == token) "" else token
        return withChordAt(song, cursor, existing.copy(qualityText = nextQ))
    }

    fun handleSlashKey(song: ParsedSong, cursor: EditorCursor, awaitingBass: Boolean): Pair<ParsedSong, Boolean> {
        val m = song.measures.getOrNull(cursor.measureIndex) ?: return song to false
        val existing = chordAt(m, cursor.beatSlot)?.chord
        return when {
            existing == null -> withChordAt(song, cursor, ChordSymbol("/", 0, "")) to false
            existing.rootStep == "/" -> withChordAt(song, cursor, null) to false
            awaitingBass -> withChordAt(song, cursor, existing.copy(bassStep = null, bassAlter = 0)) to false
            else -> song to true
        }
    }

    private fun flattenCells(song: ParsedSong): Pair<MutableList<FlatCell>, IntArray> {
        val cells = mutableListOf<FlatCell>()
        val startOffsets = IntArray(song.measures.size)
        song.measures.forEachIndexed { idx, m ->
            startOffsets[idx] = cells.size
            val cnt = slotsForMeasure(song, idx)
            for (s in 0 until cnt) {
                val ch = chordAt(m, s)?.chord
                cells.add(
                    FlatCell(
                        chord = ch,
                        barStart = (s == 0 && idx > 0),
                        repeatStart = if (s == 0) m.repeatStart else false,
                        doubleBarStart = if (s == 0) m.doubleBarStart else false,
                        rehearsalMark = if (s == 0) m.rehearsalMark else null,
                        hasSegno = if (s == 0) m.hasSegno else false,
                        hasCoda = if (s == 0) m.hasCoda else false,
                        hasFermata = if (s == 0) m.hasFermata else false,
                        endingNumber = if (s == 0) m.endingNumber else null,
                        endingRole = if (s == 0) m.endingRole else EndingSpanRole.NONE,
                        staffText = if (s == 0) m.staffText else null,
                        timeSig = if (s == 0) m.timeSignatureChange else null,
                        repeatMode = if (s == 0) m.repeatMode else MeasureRepeatMode.NONE,
                        repeatEnd = if (s == cnt - 1) m.repeatEnd else false,
                        doubleBarEnd = if (s == cnt - 1) m.doubleBarEnd else false,
                        finalBarEnd = if (s == cnt - 1) m.finalBarEnd else false,
                        bottomText = if (s == cnt - 1) m.bottomText else null,
                        repeatCountText = if (s == cnt - 1) m.repeatCountText else null
                    )
                )
            }
        }
        return cells to startOffsets
    }

    private fun rebuildFromCells(song: ParsedSong, cells: List<FlatCell>, targetGlobal: Int): Pair<ParsedSong, EditorCursor> {
        if (cells.isEmpty()) return song to EditorCursor(0, 0)
        val rowTargetCells = (if (song.barsPerLine >= 8) 16 else song.beatsPerMeasure * 4).coerceAtLeast(4)
        val measures = mutableListOf<ParsedMeasure>()
        var curStart = 0
        var cursorMeasure = 0
        var cursorBeat = 0

        fun flushMeasure(fromIdx: Int, toIdxExclusive: Int) {
            val sub = cells.subList(fromIdx, toIdxExclusive)
            val first = sub.first()
            val last = sub.last()
            val chords = sub.mapIndexedNotNull { localIdx, cell ->
                cell.chord?.let { TimedChord(localIdx + 1f, it) }
            }
            val mIdx = measures.size
            val newSys = fromIdx > 0 && (fromIdx / rowTargetCells) != ((fromIdx - 1) / rowTargetCells)
            val defSlots = if (song.barsPerLine >= 8) 2 else song.beatsPerMeasure.coerceIn(1, 12)
            val cCount = if (sub.size == defSlots) null else sub.size

            if (targetGlobal in fromIdx until toIdxExclusive) {
                cursorMeasure = mIdx
                cursorBeat = targetGlobal - fromIdx
            }
            measures.add(
                ParsedMeasure(
                    number = mIdx + 1,
                    chords = chords,
                    rehearsalMark = first.rehearsalMark,
                    hasSegno = first.hasSegno,
                    hasCoda = first.hasCoda,
                    hasFermata = first.hasFermata,
                    bottomText = last.bottomText,
                    repeatCountText = last.repeatCountText,
                    staffText = first.staffText,
                    repeatMode = first.repeatMode,
                    startsNewLine = newSys,
                    repeatStart = first.repeatStart,
                    repeatEnd = last.repeatEnd,
                    doubleBarStart = first.doubleBarStart,
                    doubleBarEnd = last.doubleBarEnd,
                    finalBarEnd = last.finalBarEnd,
                    endingNumber = first.endingNumber,
                    endingRole = first.endingRole,
                    timeSignatureChange = first.timeSig,
                    customCellCount = cCount
                )
            )
        }

        for (i in 1 until cells.size) {
            val crossesRow = (i / rowTargetCells) != ((i - 1) / rowTargetCells)
            if (cells[i].barStart || crossesRow) {
                flushMeasure(curStart, i)
                curStart = i
            }
        }
        flushMeasure(curStart, cells.size)

        val allDefault = measures.all { it.customCellCount == null }
        val finalMeasures = if (allDefault) measures else measures
        return song.copy(measures = finalMeasures) to EditorCursor(cursorMeasure.coerceIn(0, finalMeasures.lastIndex), cursorBeat)
    }

    fun insertSpaceAndShiftRight(song: ParsedSong, cursor: EditorCursor): Pair<ParsedSong, EditorCursor> {
        val (cells, offsets) = flattenCells(song)
        if (cells.isEmpty() || cursor.measureIndex !in offsets.indices) return song to cursor
        val g = (offsets[cursor.measureIndex] + cursor.beatSlot).coerceIn(0, cells.size)
        val wasBarStart = cells.getOrNull(g)?.barStart == true
        if (wasBarStart && g > 0) {
            // La barra del compás actual también se desplaza a la derecha dejando celda en blanco
            cells.add(g, FlatCell(barStart = false))
        } else {
            cells.add(g, FlatCell(barStart = false))
        }
        return rebuildFromCells(song, cells, (g + 1).coerceAtMost(cells.lastIndex))
    }

    fun deleteCellAndShiftLeft(song: ParsedSong, cursor: EditorCursor): Pair<ParsedSong, EditorCursor> {
        val (cells, offsets) = flattenCells(song)
        if (cells.size <= 1 || cursor.measureIndex !in offsets.indices) return song to cursor
        val g = (offsets[cursor.measureIndex] + cursor.beatSlot).coerceIn(0, cells.lastIndex)
        val removed = cells.removeAt(g)
        if (removed.barStart && g < cells.size && g > 0) {
            // Si la celda borrada iniciaba un compás y el hueco es dentro de la partitura,
            // conservamos barStart solo si la anterior no era vacía única; si era un compás previo vacío, fusiona limpiamente
            val prevWasEmpty = cells[g - 1].chord == null && !cells[g - 1].barStart
            if (!prevWasEmpty && !cells[g].barStart) {
                cells[g] = cells[g].copy(barStart = true)
            }
        }
        val nextG = g.coerceIn(0, cells.lastIndex)
        return rebuildFromCells(song, cells, nextG)
    }

    fun addMeasureBefore(song: ParsedSong, beforeIndex: Int): Pair<ParsedSong, EditorCursor> {
        val list = song.measures.toMutableList()
        val insertIdx = beforeIndex.coerceIn(0, list.size)
        val refTime = if (insertIdx == 0) song.measures.firstOrNull()?.timeSignatureChange else null
        list.add(insertIdx, ParsedMeasure(number = insertIdx + 1, chords = emptyList(), timeSignatureChange = refTime))
        if (insertIdx == 0 && list.size > 1) {
            list[1] = list[1].copy(timeSignatureChange = null)
        }
        val renumbered = list.mapIndexed { idx, m -> m.copy(number = idx + 1, startsNewLine = if (idx == 0) false else m.startsNewLine) }
        return song.copy(measures = renumbered) to EditorCursor(insertIdx, 0)
    }

    fun setTimeSignature(song: ParsedSong, measureIndex: Int, beats: Int, beatType: Int): ParsedSong {
        val list = song.measures.toMutableList()
        val m = list.getOrNull(measureIndex) ?: return song
        list[measureIndex] = m.copy(timeSignatureChange = beats to beatType, customCellCount = null)
        return if (measureIndex == 0) song.copy(beatsPerMeasure = beats, beatType = beatType, measures = list) else song.copy(measures = list)
    }

    fun setRepeatMode(song: ParsedSong, measureIndex: Int, mode: MeasureRepeatMode): ParsedSong {
        val list = song.measures.toMutableList()
        val m = list.getOrNull(measureIndex) ?: return song
        when (mode) {
            MeasureRepeatMode.TWO_BAR_FIRST -> {
                list[measureIndex] = m.copy(repeatMode = MeasureRepeatMode.TWO_BAR_FIRST, chords = emptyList())
                if (measureIndex + 1 < list.size) list[measureIndex + 1] = list[measureIndex + 1].copy(repeatMode = MeasureRepeatMode.TWO_BAR_SECOND, chords = emptyList())
            }
            MeasureRepeatMode.ONE_BAR -> list[measureIndex] = m.copy(repeatMode = MeasureRepeatMode.ONE_BAR, chords = emptyList())
            else -> list[measureIndex] = m.copy(repeatMode = MeasureRepeatMode.NONE)
        }
        return song.copy(measures = list)
    }

    fun setEnding(song: ParsedSong, measureIndex: Int, endingNumber: String?): ParsedSong {
        val list = song.measures.toMutableList()
        val m = list.getOrNull(measureIndex) ?: return song
        list[measureIndex] = if (endingNumber == null) m.copy(endingNumber = null, endingRole = EndingSpanRole.NONE)
        else m.copy(endingNumber = endingNumber, endingRole = EndingSpanRole.SINGLE)
        return song.copy(measures = list)
    }

    fun moveCursor(song: ParsedSong, cursor: EditorCursor, delta: Int): EditorCursor {
        if (song.measures.isEmpty()) return EditorCursor(0, 0)
        var mIdx = cursor.measureIndex.coerceIn(0, song.measures.lastIndex)
        var slot = cursor.beatSlot + delta
        while (slot < 0 && mIdx > 0) { mIdx--; slot += slotsForMeasure(song, mIdx) }
        while (slot >= slotsForMeasure(song, mIdx) && mIdx < song.measures.lastIndex) { slot -= slotsForMeasure(song, mIdx); mIdx++ }
        return EditorCursor(mIdx, slot.coerceIn(0, slotsForMeasure(song, mIdx) - 1))
    }
}
