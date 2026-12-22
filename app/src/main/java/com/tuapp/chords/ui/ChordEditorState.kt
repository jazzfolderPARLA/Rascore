package com.tuapp.chords.ui

import com.tuapp.chords.parser.*
import kotlin.math.roundToInt

enum class EditorTabMode { CHORDS, RHYTHM, TEXT }

data class EditorCursor(val measureIndex: Int, val beatSlot: Int)

val IRealTensionOptions = listOf(
    "Δ7", "-7", "ø7", "o7", "7",
    "-", "o", "+", "6", "6/9",
    "9", "7alt", "7b9", "7#9", "7sus",
    "Δ7#11", "Δ7b5", "Δ7#5", "Δ7#9",
    "Δ9", "Δ9#11", "Δ13", "Δ13#11",
    "-9", "-6", "-6/9", "-7b6", "-9b6",
    "-11", "-13", "-b6", "-#5", "ø9",
    "-Δ7", "-Δ9", "-Δ11", "-Δ13", "oΔ7",
    "sus2", "sus4", "add2", "add4", "5",
    "-add2", "-add4",
    "7b9sus", "7b9b13sus", "7add3sus", "9sus", "13sus",
    "7#11", "7b5", "7#5", "7b13", "7#9#11",
    "7#9b5", "7#9#5", "7b9#11", "7b9b5", "7b9#9",
    "7b9b13", "7b9#5", "7add13",
    "9#11", "9b5", "9#5",
    "13", "13#11", "13#9", "13b9"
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
            q.startsWith("maj") -> "Δ" + q.removePrefix("maj")
            q.startsWith("Maj") -> "Δ" + q.removePrefix("Maj")
            q.startsWith("MAJ", true) -> "Δ" + q.substring(3)
            q.startsWith("M7") || q.startsWith("M9") || q.startsWith("M13") -> "Δ" + q.substring(1)
            q == "M" -> "Δ"
            q.equals("m7b5", true) || q.equals("m7-5", true) -> "ø7"
            q.equals("dim7", true) -> "o7"
            q.equals("dim", true) -> "o"
            q.startsWith("mmaj", true) -> "-Δ" + q.substring(4)
            q.startsWith("mM") -> "-Δ" + q.substring(2)
            q.startsWith("m") -> "-" + q.substring(1)
            else -> q
        }
        return q.replace("h", "ø")
    }

    fun slotsForMeasure(song: ParsedSong, measureIndex: Int): Int {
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

    fun insertSpaceAndShiftRight(song: ParsedSong, cursor: EditorCursor): ParsedSong {
        val measures = song.measures.toMutableList()
        if (cursor.measureIndex !in measures.indices) return song

        val flatChords = mutableListOf<Pair<Int, ChordSymbol>>()
        var baseOffset = 0
        val startOffsets = IntArray(measures.size)
        for (i in measures.indices) {
            startOffsets[i] = baseOffset
            val cnt = slotsForMeasure(song, i)
            measures[i].chords.forEach { tc ->
                val localSlot = (tc.beatPosition - 1f).roundToInt().coerceIn(0, cnt - 1)
                flatChords.add((baseOffset + localSlot) to tc.chord)
            }
            baseOffset += cnt
        }
        val cutGlobal = startOffsets[cursor.measureIndex] + cursor.beatSlot
        val shiftedChords = flatChords.map { (gIdx, ch) -> (if (gIdx >= cutGlobal) gIdx + 1 else gIdx) to ch }
        val maxGlobal = shiftedChords.maxOfOrNull { it.first } ?: 0
        while (baseOffset <= maxGlobal) {
            val newNum = measures.size + 1
            measures.add(ParsedMeasure(number = newNum, chords = emptyList(), startsNewLine = (newNum - 1) % song.barsPerLine == 0))
            baseOffset += if (song.barsPerLine >= 8) 2 else song.beatsPerMeasure.coerceIn(1, 12)
        }

        // También desplazar barras/signos de compás cuando el desplazamiento empieza en inicio de compás o empuja un compás lleno
        val barShifted = measures.toMutableList()
        val shouldShiftBars = cursor.beatSlot == 0 || run {
            val m = measures[cursor.measureIndex]
            val cnt = slotsForMeasure(song, cursor.measureIndex)
            chordAt(m, cnt - 1) != null
        }
        if (shouldShiftBars) {
            val fromIdx = if (cursor.beatSlot == 0) cursor.measureIndex else cursor.measureIndex + 1
            if (fromIdx in barShifted.indices) {
                for (i in barShifted.lastIndex downTo fromIdx + 1) {
                    val prev = barShifted[i - 1]
                    barShifted[i] = barShifted[i].copy(
                        rehearsalMark = prev.rehearsalMark, hasSegno = prev.hasSegno, hasCoda = prev.hasCoda,
                        hasFermata = prev.hasFermata, bottomText = prev.bottomText, repeatCountText = prev.repeatCountText,
                        staffText = prev.staffText, repeatMode = prev.repeatMode, repeatStart = prev.repeatStart,
                        repeatEnd = prev.repeatEnd, doubleBarStart = prev.doubleBarStart, doubleBarEnd = prev.doubleBarEnd,
                        finalBarEnd = prev.finalBarEnd, endingNumber = prev.endingNumber, endingRole = prev.endingRole
                    )
                }
                val cleared = barShifted[fromIdx]
                barShifted[fromIdx] = cleared.copy(
                    rehearsalMark = null, hasSegno = false, hasCoda = false, hasFermata = false,
                    bottomText = null, repeatCountText = null, staffText = null, repeatMode = MeasureRepeatMode.NONE,
                    repeatStart = false, repeatEnd = false, doubleBarStart = false, doubleBarEnd = false, finalBarEnd = false,
                    endingNumber = null, endingRole = EndingSpanRole.NONE
                )
            }
        }

        val rebuilt = barShifted.map { it.copy(chords = emptyList()) }.toMutableList()
        val updatedOffsets = IntArray(rebuilt.size)
        var acc = 0
        for (i in rebuilt.indices) { updatedOffsets[i] = acc; acc += slotsForMeasure(song.copy(measures = rebuilt), i) }
        for ((gIdx, ch) in shiftedChords) {
            var targetM = rebuilt.lastIndex
            for (i in rebuilt.indices) {
                val nextStart = if (i + 1 < rebuilt.size) updatedOffsets[i + 1] else Int.MAX_VALUE
                if (gIdx < nextStart) { targetM = i; break }
            }
            val localBeat = (gIdx - updatedOffsets[targetM]).coerceAtLeast(0) + 1f
            val curM = rebuilt[targetM]
            rebuilt[targetM] = curM.copy(chords = (curM.chords + TimedChord(localBeat, ch)).sortedBy { it.beatPosition })
        }
        return song.copy(measures = rebuilt)
    }

    fun deleteCellAndShiftLeft(song: ParsedSong, cursor: EditorCursor): ParsedSong {
        val measures = song.measures.toMutableList()
        if (cursor.measureIndex !in measures.indices) return song

        val curM = measures[cursor.measureIndex]
        val isMeasureEmpty = curM.chords.isEmpty() && curM.repeatMode == MeasureRepeatMode.NONE
        val flatChords = mutableListOf<Pair<Int, ChordSymbol>>()
        var baseOffset = 0
        val startOffsets = IntArray(measures.size)
        for (i in measures.indices) {
            startOffsets[i] = baseOffset
            val cnt = slotsForMeasure(song, i)
            measures[i].chords.forEach { tc ->
                val localSlot = (tc.beatPosition - 1f).roundToInt().coerceIn(0, cnt - 1)
                flatChords.add((baseOffset + localSlot) to tc.chord)
            }
            baseOffset += cnt
        }

        val cutGlobal = startOffsets[cursor.measureIndex] + cursor.beatSlot
        val shiftAmount = if (isMeasureEmpty && cursor.beatSlot == 0 && measures.size > 1) {
            slotsForMeasure(song, cursor.measureIndex)
        } else 1

        val shiftedChords = flatChords
            .filterNot { (gIdx, _) -> gIdx in cutGlobal until (cutGlobal + shiftAmount) }
            .map { (gIdx, ch) -> (if (gIdx >= cutGlobal + shiftAmount) gIdx - shiftAmount else gIdx) to ch }

        val barShifted = measures.toMutableList()
        if (cursor.beatSlot == 0) {
            for (i in cursor.measureIndex until barShifted.lastIndex) {
                val next = barShifted[i + 1]
                barShifted[i] = barShifted[i].copy(
                    rehearsalMark = next.rehearsalMark, hasSegno = next.hasSegno, hasCoda = next.hasCoda,
                    hasFermata = next.hasFermata, bottomText = next.bottomText, repeatCountText = next.repeatCountText,
                    staffText = next.staffText, repeatMode = next.repeatMode, repeatStart = next.repeatStart,
                    repeatEnd = next.repeatEnd, doubleBarStart = next.doubleBarStart, doubleBarEnd = next.doubleBarEnd,
                    finalBarEnd = next.finalBarEnd, endingNumber = next.endingNumber, endingRole = next.endingRole
                )
            }
            val lastIdx = barShifted.lastIndex
            barShifted[lastIdx] = barShifted[lastIdx].copy(
                rehearsalMark = null, hasSegno = false, hasCoda = false, hasFermata = false,
                bottomText = null, repeatCountText = null, staffText = null, repeatMode = MeasureRepeatMode.NONE,
                repeatStart = false, repeatEnd = false, doubleBarStart = false, doubleBarEnd = false, finalBarEnd = false,
                endingNumber = null, endingRole = EndingSpanRole.NONE
            )
        }

        val rebuilt = barShifted.map { it.copy(chords = emptyList()) }.toMutableList()
        val updatedOffsets = IntArray(rebuilt.size)
        var acc = 0
        for (i in rebuilt.indices) { updatedOffsets[i] = acc; acc += slotsForMeasure(song.copy(measures = rebuilt), i) }
        for ((gIdx, ch) in shiftedChords) {
            var targetM = rebuilt.lastIndex
            for (i in rebuilt.indices) {
                val nextStart = if (i + 1 < rebuilt.size) updatedOffsets[i + 1] else Int.MAX_VALUE
                if (gIdx < nextStart) { targetM = i; break }
            }
            val localBeat = (gIdx - updatedOffsets[targetM]).coerceAtLeast(0) + 1f
            val m = rebuilt[targetM]
            rebuilt[targetM] = m.copy(chords = (m.chords + TimedChord(localBeat, ch)).sortedBy { it.beatPosition })
        }
        return song.copy(measures = rebuilt)
    }

    fun addMeasureBefore(song: ParsedSong, beforeIndex: Int): Pair<ParsedSong, EditorCursor> {
        val list = song.measures.toMutableList()
        val insertIdx = beforeIndex.coerceIn(0, list.size)
        list.add(insertIdx, ParsedMeasure(number = insertIdx + 1, chords = emptyList()))
        val renumbered = list.mapIndexed { idx, m -> m.copy(number = idx + 1, startsNewLine = if (idx == 0) false else m.startsNewLine) }
        return song.copy(measures = renumbered) to EditorCursor(insertIdx, 0)
    }

    fun setTimeSignature(song: ParsedSong, measureIndex: Int, beats: Int, beatType: Int): ParsedSong {
        val list = song.measures.toMutableList()
        val m = list.getOrNull(measureIndex) ?: return song
        list[measureIndex] = m.copy(timeSignatureChange = beats to beatType)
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
