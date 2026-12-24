package com.tuapp.chords.ui

import com.tuapp.chords.parser.*
import kotlin.math.roundToInt

enum class EditorTabMode { CHORDS, RHYTHM, TEXT }

data class EditorCursor(val measureIndex: Int, val beatSlot: Int)

val ChordTensionOptions = listOf(
    "Δ", "-7", "ø7", "o7", "7",
    "-", "o", "+", "6", "6/9",
    "9", "7alt", "7b9", "7#9", "7sus4",
    "Δ7#11", "Δ7b5", "Δ7#5", "Δ7#9",
    "Δ9", "Δ9#11", "Δ13", "Δ13#11",
    "-9", "-6", "-6/9", "-7b6", "-9b6",
    "-11", "-13", "-b6", "-#5", "ø9",
    "-Δ", "-Δ9", "-Δ11", "-Δ13", "oΔ",
    "sus2", "sus4", "add2", "add4", "5",
    "-add2", "-add4", "7sus2",
    "7b9sus4", "7b9b13sus4", "7add3sus4", "9sus4", "13sus4",
    "7#11", "7b5", "7#5", "7b13", "7#9#11",
    "7#9b5", "7#9#5", "7b9#11", "7b9b5", "7b9#9",
    "7b9b13", "7b9#5", "7add13",
    "9#11", "9b5", "9#5",
    "13", "13#11", "13#9", "13b9"
)

object ChartEditorOps {

    private val bareSusRegex = Regex("sus(?![24])")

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
        return q.replace("h", "ø").replace(bareSusRegex, "sus4")
    }

    fun slotsForMeasure(song: ParsedSong, measureIndex: Int): Int {
        val m = song.measures.getOrNull(measureIndex)
        if (m?.customCellCount != null) return m.customCellCount.coerceIn(1, 16)
        if (song.barsPerLine >= 8) return 2
        val (beats, beatType) = timeSigAt(song, measureIndex)
        return defaultBeatsPerMeasure(beats, beatType)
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
        return withChordAt(song, cursor, existing.copy(qualityText = quality.replace(bareSusRegex, "sus4")))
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

    fun insertSpaceAndShiftRight(song: ParsedSong, cursor: EditorCursor): Pair<ParsedSong, EditorCursor> {
        if (song.measures.isEmpty()) return song to cursor
        val barsPerLine = if (song.barsPerLine >= 8) 8 else 4
        val slotCounts = song.measures.indices.map { slotsForMeasure(song, it) }.toMutableList()
        val offsets = IntArray(slotCounts.size)
        var total = 0
        for (i in slotCounts.indices) {
            offsets[i] = total
            total += slotCounts[i]
        }

        val mIdx = cursor.measureIndex.coerceIn(0, song.measures.lastIndex)
        val g = (offsets[mIdx] + cursor.beatSlot).coerceIn(0, (total - 1).coerceAtLeast(0))

        val flatChords = MutableList<ChordSymbol?>(total) { null }
        song.measures.forEachIndexed { idx, m ->
            val cnt = slotCounts[idx]
            for (s in 0 until cnt) {
                flatChords[offsets[idx] + s] = chordAt(m, s)?.chord
            }
        }

        flatChords.add(g, null)
        val overflow = flatChords.removeAt(flatChords.lastIndex)

        val measures = song.measures.toMutableList()
        if (overflow != null) {
            val lastOldIdx = measures.lastIndex
            val hadFinal = measures[lastOldIdx].finalBarEnd
            if (hadFinal) measures[lastOldIdx] = measures[lastOldIdx].copy(finalBarEnd = false)
            val newSlots = defaultBeatsPerMeasure(song.beatsPerMeasure, song.beatType).let {
                if (song.barsPerLine >= 8) 2 else it
            }
            for (k in 0 until barsPerLine) {
                measures.add(
                    ParsedMeasure(
                        number = measures.size + 1,
                        chords = emptyList(),
                        startsNewLine = (k == 0),
                        finalBarEnd = (hadFinal && k == barsPerLine - 1)
                    )
                )
                slotCounts.add(newSlots)
                flatChords.add(if (k == 0) overflow else null)
                repeat(newSlots - 1) { flatChords.add(null) }
            }
        }

        var cursorPos = 0
        val updatedMeasures = measures.mapIndexed { idx, m ->
            val cnt = slotCounts[idx]
            val newChords = mutableListOf<TimedChord>()
            for (s in 0 until cnt) {
                flatChords.getOrNull(cursorPos + s)?.let { ch ->
                    newChords.add(TimedChord(s + 1f, ch))
                }
            }
            cursorPos += cnt
            m.copy(
                number = idx + 1,
                chords = newChords,
                repeatMode = if (newChords.isNotEmpty() && m.repeatMode != MeasureRepeatMode.NONE) MeasureRepeatMode.NONE else m.repeatMode
            )
        }

        val updatedSong = song.copy(measures = updatedMeasures)
        val nextCursor = moveCursor(updatedSong, EditorCursor(mIdx, cursor.beatSlot), 1)
        return updatedSong to nextCursor
    }

    fun deleteCellAndShiftLeft(song: ParsedSong, cursor: EditorCursor): Pair<ParsedSong, EditorCursor> {
        if (song.measures.isEmpty()) return song to cursor
        val slotCounts = song.measures.indices.map { slotsForMeasure(song, it) }
        val offsets = IntArray(slotCounts.size)
        var total = 0
        for (i in slotCounts.indices) {
            offsets[i] = total
            total += slotCounts[i]
        }
        if (total <= 1) return song to cursor

        val mIdx = cursor.measureIndex.coerceIn(0, song.measures.lastIndex)
        val g = (offsets[mIdx] + cursor.beatSlot).coerceIn(0, total - 1)

        val flatChords = MutableList<ChordSymbol?>(total) { null }
        song.measures.forEachIndexed { idx, m ->
            val cnt = slotCounts[idx]
            for (s in 0 until cnt) {
                flatChords[offsets[idx] + s] = chordAt(m, s)?.chord
            }
        }

        flatChords.removeAt(g)
        flatChords.add(null)

        var cursorPos = 0
        val updatedMeasures = song.measures.mapIndexed { idx, m ->
            val cnt = slotCounts[idx]
            val newChords = mutableListOf<TimedChord>()
            for (s in 0 until cnt) {
                flatChords.getOrNull(cursorPos + s)?.let { ch ->
                    newChords.add(TimedChord(s + 1f, ch))
                }
            }
            cursorPos += cnt
            m.copy(
                number = idx + 1,
                chords = newChords,
                repeatMode = if (newChords.isNotEmpty() && m.repeatMode != MeasureRepeatMode.NONE) MeasureRepeatMode.NONE else m.repeatMode
            )
        }

        val updatedSong = song.copy(measures = updatedMeasures)
        return updatedSong to EditorCursor(mIdx, cursor.beatSlot.coerceIn(0, slotCounts[mIdx] - 1))
    }

    fun addMeasureBefore(song: ParsedSong, beforeIndex: Int): Pair<ParsedSong, EditorCursor> {
        val barsPerLine = if (song.barsPerLine >= 8) 8 else 4
        val list = song.measures.toMutableList()
        val insertIdx = beforeIndex.coerceIn(0, list.size)
        val refTime = if (insertIdx == 0) song.measures.firstOrNull()?.timeSignatureChange else null
        list.add(insertIdx, ParsedMeasure(number = insertIdx + 1, chords = emptyList(), timeSignatureChange = refTime))
        if (insertIdx == 0 && list.size > 1) list[1] = list[1].copy(timeSignatureChange = null)
        val renumbered = list.mapIndexed { idx, m ->
            m.copy(
                number = idx + 1,
                startsNewLine = idx > 0 && idx % barsPerLine == 0
            )
        }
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
