package com.tuapp.chords.ui

import com.tuapp.chords.data.MeasureAnnotationEntity
import com.tuapp.chords.data.MeasureGridEntity
import com.tuapp.chords.parser.*
import kotlin.math.floor
import kotlin.math.roundToInt

enum class EditorTabMode { CHORDS, RHYTHM, TEXT }

enum class ClipboardScope(val label: String) {
    ALL("Todo"),
    CHORDS_ONLY("Solo acordes"),
    RHYTHM_ONLY("Solo rítmica")
}

enum class PasteMode { OVERWRITE, INSERT }

data class CopiedMeasureData(
    val measure: ParsedMeasure,
    val annotations: List<MeasureAnnotationEntity>,
    val gridSlotCount: Int?
)

data class ChartClipboard(
    val scope: ClipboardScope,
    val items: List<CopiedMeasureData>
)

data class EditorCursor(val measureIndex: Int, val beatSlot: Int)

data class BeatTextEntry(val beatSlot: Int?, val text: String)

data class FullShiftResult(
    val song: ParsedSong,
    val cursor: EditorCursor,
    val annotations: List<MeasureAnnotationEntity>,
    val grids: List<MeasureGridEntity>
)

val ChordTensionOptions = listOf(
    "Δ", "-7", "ø7", "o7", "7",
    "-", "o", "+", "6", "6/9",
    "9", "7alt", "7b9", "7#9", "7sus4",
    "Δ7#11", "Δ7b5", "Δ7#5", "Δ7#9",
    "Δ9", "Δ9#11", "Δ13", "Δ13#11",
    "-9", "-6", "-6/9", "-7b6", "-9b6",
    "-11", "-13", "-b6", "-#5", "ø9",
    "-Δ", "-Δ9", "-Δ11", "-Δ13", "oΔ",
    "sus2", "sus4", "add2", "add4", "add9", "5",
    "-add2", "-add4", "7sus2",
    "7b9sus4", "7b9b13sus4", "7add3sus4", "9sus4", "13sus4",
    "7#11", "7b5", "7#5", "7b13", "7#9#11",
    "7#9b5", "7#9#5", "7b9#11", "7b9b5", "7b9#9",
    "7b9b13", "7b9#5", "7add13",
    "9#11", "9b5", "9#5",
    "13", "13#11", "13#9", "13b9"
)

private data class ShiftedRhythmItem(
    val subFrac: Float,
    val origGrid: Int,
    val ann: MeasureAnnotationEntity
)

private data class FlatContentSlot(
    val chord: ChordSymbol? = null,
    val rhythmItems: List<ShiftedRhythmItem> = emptyList(),
    val repeatMode: MeasureRepeatMode = MeasureRepeatMode.NONE
) {
    fun hasData(): Boolean =
        chord != null || rhythmItems.isNotEmpty() || repeatMode != MeasureRepeatMode.NONE
}

private data class FlatBeatCell(
    val chord: ChordSymbol? = null,
    val barStart: Boolean = false,
    val rhythmItems: List<ShiftedRhythmItem> = emptyList(),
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
) {
    fun hasAnyContent(): Boolean =
        chord != null || rhythmItems.isNotEmpty() || repeatStart || doubleBarStart ||
            rehearsalMark != null || hasSegno || hasCoda || hasFermata || endingNumber != null ||
            !staffText.isNullOrBlank() || timeSig != null || repeatMode != MeasureRepeatMode.NONE ||
            repeatEnd || doubleBarEnd || finalBarEnd || !bottomText.isNullOrBlank() || !repeatCountText.isNullOrBlank()
}

object ChartEditorOps {

    private val bareSusRegex = Regex("sus(?![24])")
    private val beatTextRegex = Regex("^@(\\d+):(.*)$")

    fun parseBeatTexts(raw: String?): List<BeatTextEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = mutableListOf<BeatTextEntry>()
        for (p in raw.split(";;")) {
            val trimmed = p.trim(); if (trimmed.isEmpty()) continue
            val m = beatTextRegex.find(trimmed)
            if (m != null) {
                val txt = m.groupValues[2].trim()
                if (txt.isNotEmpty()) out.add(BeatTextEntry(m.groupValues[1].toIntOrNull(), txt))
            } else out.add(BeatTextEntry(null, trimmed))
        }
        return out
    }

    fun beatTextAt(raw: String?, beatSlot: Int): String {
        val entries = parseBeatTexts(raw)
        return entries.firstOrNull { it.beatSlot == beatSlot }?.text
            ?: if (beatSlot == 0) entries.firstOrNull { it.beatSlot == null }?.text.orEmpty() else ""
    }

    fun withBeatText(raw: String?, beatSlot: Int, text: String?): String? {
        val clean = text?.trim().orEmpty()
        val existing = parseBeatTexts(raw).filterNot { it.beatSlot == beatSlot || (beatSlot == 0 && it.beatSlot == null) }.toMutableList()
        if (clean.isNotEmpty()) existing.add(BeatTextEntry(beatSlot.coerceAtLeast(0), clean))
        if (existing.isEmpty()) return null
        return existing.sortedBy { it.beatSlot ?: -1 }.joinToString(";;") { e ->
            if (e.beatSlot != null) "@${e.beatSlot}:${e.text}" else e.text
        }
    }

    fun stripBeatTextPrefixes(raw: String?): String =
        parseBeatTexts(raw).joinToString(" ") { it.text }

    fun parseTypedChord(rawInput: String): ChordSymbol? {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty() || cleaned.equals("N.C.", true) || cleaned.equals("NC", true) || cleaned.equals("x", true)) return null
        if (cleaned == "/") return ChordSymbol("/", 0, "")
        val parts = cleaned.split("/", limit = 2)
        val main = parts[0].trim(); val bassPart = parts.getOrNull(1)?.trim()
        val rm = Regex("^([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭]?)(.*)$").find(main) ?: return null
        val rootStep = rm.groupValues[1].uppercase()
        val rootAlter = when (rm.groupValues[2]) { "##", "𝄪" -> 2; "bb", "𝄫" -> -2; "#", "♯" -> 1; "b", "♭" -> -1; else -> 0 }
        val qual = normalizeTypedQuality(rm.groupValues[3].trim())
        var bassStep: String? = null; var bassAlter = 0
        if (!bassPart.isNullOrBlank()) {
            Regex("^([A-Ga-g])(##|bb|𝄪|𝄫|[#b♯♭]?)$").find(bassPart)?.let { bm ->
                bassStep = bm.groupValues[1].uppercase()
                bassAlter = when (bm.groupValues[2]) { "##", "𝄪" -> 2; "bb", "𝄫" -> -2; "#", "♯" -> 1; "b", "♭" -> -1; else -> 0 }
            }
        }
        return ChordSymbol(rootStep, rootAlter, qual, bassStep, bassAlter)
    }

    private fun normalizeTypedQuality(raw: String): String {
        if (raw.isEmpty()) return ""
        var q = raw.replace("♯", "#").replace("♭", "b").replace("°", "o").replace("º", "o").replace("^", "Δ")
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
        val safeIdx = cursor.measureIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        val m = list.getOrNull(safeIdx) ?: return song
        val beatPos = cursor.beatSlot.coerceAtLeast(0) + 1f
        val filtered = m.chords.filterNot { (it.beatPosition - 1f).roundToInt().coerceAtLeast(0) == cursor.beatSlot }.toMutableList()
        if (newChord != null) filtered.add(TimedChord(beatPos, newChord))
        filtered.sortBy { it.beatPosition }
        list[safeIdx] = m.copy(chords = filtered, repeatMode = MeasureRepeatMode.NONE)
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
        val targetBass = (editingBass || existing.bassStep != null) && existing.bassStep != null
        val updated = if (targetBass) {
            existing.copy(bassAlter = if (toggleIfSame && existing.bassAlter == alter) 0 else alter)
        } else {
            existing.copy(rootAlter = if (toggleIfSame && existing.rootAlter == alter) 0 else alter)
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
        return withChordAt(song, cursor, existing.copy(qualityText = if (existing.qualityText == token) "" else token))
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

    /**
     * Aplana únicamente el contenido (acordes, rítmica y repeticiones % / 𝄎)
     * dejando intacta la estructura de compases, barras, saltos de línea, armaduras y marcas.
     */
    private fun flattenContentOnly(
        song: ParsedSong,
        annotations: List<MeasureAnnotationEntity>,
        grids: List<MeasureGridEntity>
    ): Pair<MutableList<FlatContentSlot>, IntArray> {
        val annByM = annotations.groupBy { it.measureNumber }
        val gridByM = grids.associate { it.measureNumber to it.slotCount }
        val slots = mutableListOf<FlatContentSlot>()
        val offsets = IntArray(song.measures.size)

        song.measures.forEachIndexed { idx, m ->
            offsets[idx] = slots.size
            val cnt = slotsForMeasure(song, idx)
            val mTs = timeSigAt(song, idx)
            val mGrid = gridByM[m.number] ?: (m.customCellCount ?: defaultBeatsPerMeasure(mTs.first, mTs.second)).coerceIn(1, 12)
            val rhythmByCell = MutableList<MutableList<ShiftedRhythmItem>>(cnt) { mutableListOf() }

            annByM[m.number].orEmpty().forEach { ann ->
                val fracBeat = (ann.slotIndex.toFloat() / mGrid.coerceAtLeast(1)) * cnt
                val cellIdx = floor(fracBeat).toInt().coerceIn(0, cnt - 1)
                rhythmByCell[cellIdx].add(ShiftedRhythmItem((fracBeat - cellIdx).coerceIn(0f, 0.999f), mGrid, ann))
            }

            for (s in 0 until cnt) {
                slots.add(
                    FlatContentSlot(
                        chord = chordAt(m, s)?.chord,
                        rhythmItems = rhythmByCell[s],
                        repeatMode = if (s == 0) m.repeatMode else MeasureRepeatMode.NONE
                    )
                )
            }
        }
        return slots to offsets
    }

    private fun applyContentToMeasures(
        song: ParsedSong,
        content: List<FlatContentSlot>,
        targetGlobalCursor: Int
    ): FullShiftResult {
        if (song.measures.isEmpty()) return FullShiftResult(song, EditorCursor(0, 0), emptyList(), emptyList())

        val workingMeasures = song.measures.toMutableList()
        val barsPerLine = if (song.barsPerLine >= 8) 8 else 4
        var totalSlots = workingMeasures.indices.sumOf { slotsForMeasure(song, it) }
        val lastDataIdx = content.indexOfLast { it.hasData() }

        // Solo añadir compases al final si el contenido real se desborda más allá del último compás existente
        if (lastDataIdx >= totalSlots) {
            val lastTs = timeSigAt(song, workingMeasures.lastIndex)
            val newBarSlots = if (song.barsPerLine >= 8) 2 else defaultBeatsPerMeasure(lastTs.first, lastTs.second).coerceAtLeast(1)
            val lastLineStartIdx = workingMeasures.indexOfLast { it.startsNewLine }.coerceAtLeast(0)
            var barsInCurrentRow = workingMeasures.size - lastLineStartIdx
            var nextNum = (workingMeasures.maxOfOrNull { it.number } ?: workingMeasures.size) + 1

            while (totalSlots <= lastDataIdx) {
                val startsNewSys = barsInCurrentRow >= barsPerLine
                if (startsNewSys) barsInCurrentRow = 0
                workingMeasures.add(
                    ParsedMeasure(
                        number = nextNum++,
                        chords = emptyList(),
                        startsNewLine = startsNewSys
                    )
                )
                barsInCurrentRow++
                totalSlots += newBarSlots
            }
        }

        val workingSong = song.copy(measures = workingMeasures)
        val outMeasures = mutableListOf<ParsedMeasure>()
        val newAnnotations = mutableListOf<MeasureAnnotationEntity>()
        val newGrids = mutableListOf<MeasureGridEntity>()
        var cursorPos = 0
        var outMeasureIdx = 0
        var outBeatSlot = 0

        workingMeasures.forEachIndexed { idx, m ->
            val cnt = slotsForMeasure(workingSong, idx)
            if (targetGlobalCursor in cursorPos until (cursorPos + cnt)) {
                outMeasureIdx = idx
                outBeatSlot = targetGlobalCursor - cursorPos
            }

            val chords = mutableListOf<TimedChord>()
            val segRhythms = mutableListOf<Pair<Int, ShiftedRhythmItem>>()
            var repMode = MeasureRepeatMode.NONE

            for (s in 0 until cnt) {
                val slot = content.getOrNull(cursorPos + s) ?: continue
                slot.chord?.let { chords.add(TimedChord(s + 1f, it)) }
                slot.rhythmItems.forEach { segRhythms.add(s to it) }
                if (s == 0) repMode = slot.repeatMode
            }

            if (segRhythms.isNotEmpty()) {
                val maxOrigGrid = segRhythms.maxOf { it.second.origGrid }
                val targetGrid = if (m.noLeftBar || m.noRightBar) cnt.coerceIn(1, 12) else maxOf(cnt, maxOrigGrid).coerceIn(1, 12)
                val songId = segRhythms.first().second.ann.songId
                newGrids.add(MeasureGridEntity(songId = songId, measureNumber = m.number, slotCount = targetGrid))
                val usedSlots = mutableSetOf<Int>()
                segRhythms.forEach { (beatIdx, item) ->
                    val slotIdx = (((beatIdx + item.subFrac) / cnt.toFloat()) * targetGrid).roundToInt().coerceIn(0, targetGrid - 1)
                    if (usedSlots.add(slotIdx)) {
                        newAnnotations.add(item.ann.copy(id = 0, measureNumber = m.number, slotIndex = slotIdx))
                    }
                }
            }

            outMeasures.add(
                m.copy(
                    chords = chords,
                    repeatMode = if (chords.isNotEmpty()) MeasureRepeatMode.NONE else repMode
                )
            )
            cursorPos += cnt
        }

        val safeMIdx = outMeasureIdx.coerceIn(0, (outMeasures.size - 1).coerceAtLeast(0))
        val maxSlot = (slotsForMeasure(workingSong, safeMIdx) - 1).coerceAtLeast(0)
        return FullShiftResult(
            song = workingSong.copy(measures = outMeasures),
            cursor = EditorCursor(safeMIdx, outBeatSlot.coerceIn(0, maxSlot)),
            annotations = newAnnotations,
            grids = newGrids.distinctBy { it.measureNumber }
        )
    }

    private fun flattenFull(
        song: ParsedSong,
        annotations: List<MeasureAnnotationEntity>,
        grids: List<MeasureGridEntity>
    ): Pair<MutableList<FlatBeatCell>, IntArray> {
        val annByM = annotations.groupBy { it.measureNumber }
        val gridByM = grids.associate { it.measureNumber to it.slotCount }
        val cells = mutableListOf<FlatBeatCell>()
        val offsets = IntArray(song.measures.size)

        song.measures.forEachIndexed { idx, m ->
            offsets[idx] = cells.size
            val cnt = slotsForMeasure(song, idx)
            val mTs = timeSigAt(song, idx)
            val mGrid = gridByM[m.number] ?: (m.customCellCount ?: defaultBeatsPerMeasure(mTs.first, mTs.second)).coerceIn(1, 12)
            val rhythmByCell = MutableList<MutableList<ShiftedRhythmItem>>(cnt) { mutableListOf() }

            annByM[m.number].orEmpty().forEach { ann ->
                val fracBeat = (ann.slotIndex.toFloat() / mGrid.coerceAtLeast(1)) * cnt
                val cellIdx = floor(fracBeat).toInt().coerceIn(0, cnt - 1)
                rhythmByCell[cellIdx].add(ShiftedRhythmItem((fracBeat - cellIdx).coerceIn(0f, 0.999f), mGrid, ann))
            }

            val isRealMeasureStart = (idx > 0 && !m.noLeftBar)
            val isRealMeasureEnd = !m.noRightBar

            for (s in 0 until cnt) {
                cells.add(
                    FlatBeatCell(
                        chord = chordAt(m, s)?.chord,
                        barStart = (s == 0 && isRealMeasureStart),
                        rhythmItems = rhythmByCell[s],
                        repeatStart = if (s == 0 && !m.noLeftBar) m.repeatStart else false,
                        doubleBarStart = if (s == 0 && !m.noLeftBar) m.doubleBarStart else false,
                        rehearsalMark = if (s == 0 && !m.noLeftBar) m.rehearsalMark else null,
                        hasSegno = if (s == 0 && !m.noLeftBar) m.hasSegno else false,
                        hasCoda = if (s == 0 && !m.noLeftBar) m.hasCoda else false,
                        hasFermata = if (s == 0 && !m.noLeftBar) m.hasFermata else false,
                        endingNumber = if (s == 0 && !m.noLeftBar) m.endingNumber else null,
                        endingRole = if (s == 0 && !m.noLeftBar) m.endingRole else EndingSpanRole.NONE,
                        staffText = if (s == 0 && !m.noLeftBar) m.staffText else null,
                        timeSig = if (s == 0 && !m.noLeftBar) m.timeSignatureChange else null,
                        repeatMode = if (s == 0 && !m.noLeftBar) m.repeatMode else MeasureRepeatMode.NONE,
                        repeatEnd = if (s == cnt - 1 && isRealMeasureEnd) m.repeatEnd else false,
                        doubleBarEnd = if (s == cnt - 1 && isRealMeasureEnd) m.doubleBarEnd else false,
                        finalBarEnd = if (s == cnt - 1 && isRealMeasureEnd) m.finalBarEnd else false,
                        bottomText = if (s == cnt - 1 && isRealMeasureEnd) m.bottomText else null,
                        repeatCountText = if (s == cnt - 1 && isRealMeasureEnd) m.repeatCountText else null
                    )
                )
            }
        }
        return cells to offsets
    }

    /**
     * Reconstruye los compases respetando siempre los compases reales (`barStart`)
     * y agrupando las líneas por número de compases (`barsPerLine`), nunca por un
     * número fijo de cuadros (evita juntar secciones 2/4 en una sola línea y cortar compases).
     */
    private fun rebuildContinuous(
        song: ParsedSong,
        rawCells: MutableList<FlatBeatCell>,
        targetGlobalCursor: Int
    ): FullShiftResult {
        if (rawCells.isEmpty()) return FullShiftResult(song, EditorCursor(0, 0), emptyList(), emptyList())
        val barsPerLine = if (song.barsPerLine >= 8) 8 else 4

        val cells = rawCells.toMutableList()
        cells[0] = cells[0].copy(barStart = false)

        // Determinar compases por cada barStart (sin partir nunca un compás por la mitad)
        val barRanges = mutableListOf<IntRange>()
        var curStart = 0
        for (i in 1 until cells.size) {
            if (cells[i].barStart) {
                barRanges.add(curStart until i)
                curStart = i
            }
        }
        barRanges.add(curStart until cells.size)

        // Eliminar solo compases vacíos sobrantes al final si se crearon tras el último contenido
        var lastUsefulBar = barRanges.indexOfLast { range -> range.any { cells[it].hasAnyContent() } }.coerceAtLeast(0)
        val minBars = (((lastUsefulBar + 1) + barsPerLine - 1) / barsPerLine).coerceAtLeast(1) * barsPerLine

        val newMeasures = mutableListOf<ParsedMeasure>()
        val newAnnotations = mutableListOf<MeasureAnnotationEntity>()
        val newGrids = mutableListOf<MeasureGridEntity>()
        var runningTs = song.beatsPerMeasure to song.beatType
        var outMeasureIdx = 0
        var outBeatSlot = 0

        barRanges.forEachIndexed { idx, range ->
            val sub = cells.subList(range.first, range.last + 1)
            val cnt = sub.size
            val mIdx = newMeasures.size
            val mNum = mIdx + 1
            val startsNewSys = mIdx > 0 && (mIdx % barsPerLine == 0)

            if (targetGlobalCursor in range) {
                outMeasureIdx = mIdx
                outBeatSlot = targetGlobalCursor - range.first
            }

            val chords = mutableListOf<TimedChord>()
            var repStart = false; var dblStart = false; var rehearsal: String? = null
            var hasSegno = false; var hasCoda = false; var hasFermata = false
            var endingNum: String? = null; var endingRole = EndingSpanRole.NONE
            var staffTxt: String? = null; var foundTs: Pair<Int, Int>? = null
            var repMode = MeasureRepeatMode.NONE
            var repEnd = false; var dblEnd = false; var finEnd = false
            var botTxt: String? = null; var repCountTxt: String? = null
            val segRhythms = mutableListOf<Pair<Int, ShiftedRhythmItem>>()

            sub.forEachIndexed { s, cell ->
                cell.chord?.let { chords.add(TimedChord(s + 1f, it)) }
                cell.rhythmItems.forEach { segRhythms.add(s to it) }
                if (cell.repeatStart) repStart = true
                if (cell.doubleBarStart) dblStart = true
                if (rehearsal == null && cell.rehearsalMark != null) rehearsal = cell.rehearsalMark
                if (cell.hasSegno) hasSegno = true
                if (cell.hasCoda) hasCoda = true
                if (cell.hasFermata) hasFermata = true
                if (endingNum == null && cell.endingNumber != null) { endingNum = cell.endingNumber; endingRole = cell.endingRole }
                if (staffTxt == null && !cell.staffText.isNullOrBlank()) staffTxt = cell.staffText
                if (foundTs == null && cell.timeSig != null) foundTs = cell.timeSig
                if (repMode == MeasureRepeatMode.NONE && cell.repeatMode != MeasureRepeatMode.NONE) repMode = cell.repeatMode
                if (cell.repeatEnd) repEnd = true
                if (cell.doubleBarEnd) dblEnd = true
                if (cell.finalBarEnd) finEnd = true
                if (!cell.bottomText.isNullOrBlank()) botTxt = cell.bottomText
                if (!cell.repeatCountText.isNullOrBlank()) repCountTxt = cell.repeatCountText
            }

            val defSlotsForCurTs = if (song.barsPerLine >= 8) 2 else defaultBeatsPerMeasure(
                (foundTs ?: runningTs).first,
                (foundTs ?: runningTs).second
            )
            val realTs = if (foundTs != null && foundTs != runningTs) {
                runningTs = foundTs!!
                foundTs
            } else null

            if (segRhythms.isNotEmpty()) {
                val maxOrigGrid = segRhythms.maxOf { it.second.origGrid }
                val targetGrid = maxOf(cnt, maxOrigGrid).coerceIn(1, 12)
                val songId = segRhythms.first().second.ann.songId
                newGrids.add(MeasureGridEntity(songId = songId, measureNumber = mNum, slotCount = targetGrid))
                val usedSlots = mutableSetOf<Int>()
                segRhythms.forEach { (beatIdx, item) ->
                    val slotIdx = (((beatIdx + item.subFrac) / cnt.toFloat()) * targetGrid).roundToInt().coerceIn(0, targetGrid - 1)
                    if (usedSlots.add(slotIdx)) newAnnotations.add(item.ann.copy(id = 0, measureNumber = mNum, slotIndex = slotIdx))
                }
            }

            newMeasures.add(
                ParsedMeasure(
                    number = mNum, chords = chords, rehearsalMark = rehearsal,
                    hasSegno = hasSegno, hasCoda = hasCoda, hasFermata = hasFermata,
                    bottomText = botTxt, repeatCountText = repCountTxt, staffText = staffTxt,
                    repeatMode = if (chords.isNotEmpty() && repMode != MeasureRepeatMode.NONE) MeasureRepeatMode.NONE else repMode,
                    startsNewLine = startsNewSys,
                    repeatStart = repStart, repeatEnd = repEnd,
                    doubleBarStart = dblStart,
                    doubleBarEnd = dblEnd, finalBarEnd = finEnd,
                    noLeftBar = false, noRightBar = false,
                    endingNumber = endingNum, endingRole = endingRole,
                    timeSignatureChange = realTs,
                    customCellCount = if (cnt == defSlotsForCurTs) null else cnt
                )
            )
        }

        while (newMeasures.size < minBars) {
            val mIdx = newMeasures.size
            newMeasures.add(
                ParsedMeasure(
                    number = mIdx + 1,
                    chords = emptyList(),
                    startsNewLine = mIdx > 0 && (mIdx % barsPerLine == 0)
                )
            )
        }

        val safeMIdx = outMeasureIdx.coerceIn(0, (newMeasures.size - 1).coerceAtLeast(0))
        return FullShiftResult(
            song = song.copy(measures = newMeasures),
            cursor = EditorCursor(safeMIdx, outBeatSlot.coerceAtLeast(0)),
            annotations = newAnnotations,
            grids = newGrids.distinctBy { it.measureNumber }
        )
    }

    /**
     * Ambas flechas (→ añadir rejilla y ← quitar rejilla) desplazan únicamente el contenido
     * (acordes, rítmica y repeticiones %/𝄎) dejando intactas todas las barras, saltos de línea,
     * armaduras, casillas y marcas de cada compás.
     */
    fun insertSpaceAndShiftRightFull(
        song: ParsedSong, cursor: EditorCursor,
        annotations: List<MeasureAnnotationEntity>, grids: List<MeasureGridEntity>
    ): FullShiftResult {
        if (song.measures.isEmpty()) return FullShiftResult(song, cursor, annotations, grids)
        val (content, offsets) = flattenContentOnly(song, annotations, grids)
        val mIdx = cursor.measureIndex.coerceIn(0, song.measures.lastIndex)
        val g = (offsets[mIdx] + cursor.beatSlot).coerceIn(0, (content.size - 1).coerceAtLeast(0))
        content.add(g, FlatContentSlot())
        return applyContentToMeasures(song, content, g)
    }

    fun deleteCellAndShiftLeftFull(
        song: ParsedSong, cursor: EditorCursor,
        annotations: List<MeasureAnnotationEntity>, grids: List<MeasureGridEntity>
    ): FullShiftResult {
        if (song.measures.isEmpty()) return FullShiftResult(song, cursor, annotations, grids)
        val (content, offsets) = flattenContentOnly(song, annotations, grids)
        if (content.size <= 1) return FullShiftResult(song, cursor, annotations, grids)
        val mIdx = cursor.measureIndex.coerceIn(0, song.measures.lastIndex)
        val g = (offsets[mIdx] + cursor.beatSlot).coerceIn(0, content.lastIndex)
        content.removeAt(g)
        content.add(FlatContentSlot())
        return applyContentToMeasures(song, content, g.coerceIn(0, (content.size - 1).coerceAtLeast(0)))
    }

    fun addMeasureBeforeFull(
        song: ParsedSong, beforeIndex: Int,
        annotations: List<MeasureAnnotationEntity>, grids: List<MeasureGridEntity>
    ): FullShiftResult {
        if (song.measures.isEmpty()) return FullShiftResult(song, EditorCursor(0, 0), annotations, grids)
        val (cells, offsets) = flattenFull(song, annotations, grids)
        val insertIdx = beforeIndex.coerceIn(0, song.measures.size)
        val refIdx = insertIdx.coerceIn(0, song.measures.lastIndex)
        val refTs = timeSigAt(song, refIdx)
        val defSlots = if (song.barsPerLine >= 8) 2 else defaultBeatsPerMeasure(refTs.first, refTs.second)
        val insertPos = if (insertIdx < offsets.size) offsets[insertIdx] else cells.size
        val newBarCells = List(defSlots) { k -> FlatBeatCell(barStart = (k == 0 && insertPos > 0)) }
        cells.addAll(insertPos, newBarCells)
        return rebuildContinuous(song, cells, insertPos)
    }

    fun removeMeasureFull(
        song: ParsedSong, removeIndex: Int,
        annotations: List<MeasureAnnotationEntity>, grids: List<MeasureGridEntity>
    ): FullShiftResult {
        if (song.measures.size <= 1) return FullShiftResult(song, EditorCursor(0, 0), annotations, grids)
        val (cells, offsets) = flattenFull(song, annotations, grids)
        val idx = removeIndex.coerceIn(0, song.measures.lastIndex)
        val from = offsets[idx]
        val to = if (idx + 1 < offsets.size) offsets[idx + 1] else cells.size
        if (to - from >= cells.size) return FullShiftResult(song, EditorCursor(0, 0), annotations, grids)
        for (k in (to - 1) downTo from) cells.removeAt(k)
        if (from > 0 && from < cells.size) cells[from] = cells[from].copy(barStart = true)
        return rebuildContinuous(song, cells, from.coerceIn(0, (cells.size - 1).coerceAtLeast(0)))
    }

    fun copySelection(
        song: ParsedSong, startIdx: Int, endIdx: Int, scope: ClipboardScope,
        annotations: List<MeasureAnnotationEntity>, grids: List<MeasureGridEntity>
    ): ChartClipboard {
        if (song.measures.isEmpty()) return ChartClipboard(scope, emptyList())
        val lo = minOf(startIdx, endIdx).coerceIn(0, song.measures.lastIndex)
        val hi = maxOf(startIdx, endIdx).coerceIn(lo, song.measures.lastIndex)
        val annByM = annotations.groupBy { it.measureNumber }
        val gridByM = grids.associate { it.measureNumber to it.slotCount }
        val items = (lo..hi).map { i ->
            val m = song.measures[i]
            CopiedMeasureData(
                measure = m.copy(noLeftBar = false, noRightBar = false),
                annotations = if (scope == ClipboardScope.CHORDS_ONLY) emptyList() else annByM[m.number].orEmpty(),
                gridSlotCount = if (scope == ClipboardScope.CHORDS_ONLY) null else gridByM[m.number]
            )
        }
        return ChartClipboard(scope = scope, items = items)
    }

    fun cutSelection(
        song: ParsedSong, startIdx: Int, endIdx: Int, scope: ClipboardScope,
        annotations: List<MeasureAnnotationEntity>, grids: List<MeasureGridEntity>
    ): Pair<ChartClipboard, FullShiftResult> {
        val clip = copySelection(song, startIdx, endIdx, scope, annotations, grids)
        if (song.measures.isEmpty()) return clip to FullShiftResult(song, EditorCursor(0, 0), annotations, grids)
        val lo = minOf(startIdx, endIdx).coerceIn(0, song.measures.lastIndex)
        val hi = maxOf(startIdx, endIdx).coerceIn(lo, song.measures.lastIndex)
        val removedNums = (lo..hi).map { song.measures[it].number }.toSet()

        val updatedMeasures = song.measures.mapIndexed { idx, m ->
            if (idx !in lo..hi) m else when (scope) {
                ClipboardScope.ALL -> m.copy(
                    chords = emptyList(), rehearsalMark = null, hasSegno = false, hasCoda = false, hasFermata = false,
                    bottomText = null, repeatCountText = null, staffText = null, repeatMode = MeasureRepeatMode.NONE,
                    repeatStart = false, repeatEnd = false, doubleBarStart = false, doubleBarEnd = false,
                    finalBarEnd = false, noLeftBar = false, noRightBar = false,
                    endingNumber = null, endingRole = EndingSpanRole.NONE
                )
                ClipboardScope.CHORDS_ONLY -> m.copy(chords = emptyList(), repeatMode = MeasureRepeatMode.NONE)
                ClipboardScope.RHYTHM_ONLY -> m
            }
        }
        val updatedAnns = if (scope == ClipboardScope.CHORDS_ONLY) annotations else annotations.filterNot { it.measureNumber in removedNums }
        val updatedGrids = if (scope == ClipboardScope.CHORDS_ONLY) grids else grids.filterNot { it.measureNumber in removedNums }
        return clip to FullShiftResult(song.copy(measures = updatedMeasures), EditorCursor(lo, 0), updatedAnns, updatedGrids)
    }

    fun pasteAt(
        song: ParsedSong, targetMeasureIdx: Int, clipboard: ChartClipboard,
        annotations: List<MeasureAnnotationEntity>, grids: List<MeasureGridEntity>,
        mode: PasteMode = PasteMode.OVERWRITE
    ): FullShiftResult {
        if (clipboard.items.isEmpty() || song.measures.isEmpty()) {
            return FullShiftResult(song, EditorCursor(targetMeasureIdx.coerceAtLeast(0), 0), annotations, grids)
        }
        val barsPerLine = if (song.barsPerLine >= 8) 8 else 4
        val defaultBarSlots = if (song.barsPerLine >= 8) 2 else defaultBeatsPerMeasure(song.beatsPerMeasure, song.beatType)
        val startIdx = targetMeasureIdx.coerceIn(0, song.measures.size)
        val songId = annotations.firstOrNull()?.songId ?: grids.firstOrNull()?.songId ?: 0L

        if (mode == PasteMode.INSERT) {
            val (origCells, offsets) = flattenFull(song, annotations, grids)
            val insertPos = if (startIdx < offsets.size) offsets[startIdx] else origCells.size

            when (clipboard.scope) {
                ClipboardScope.RHYTHM_ONLY -> {
                    val rhythmStream = origCells.map { it.rhythmItems }.toMutableList()
                    val insertedRhythms = mutableListOf<List<ShiftedRhythmItem>>()
                    clipboard.items.forEach { copied ->
                        val cnt = (copied.measure.customCellCount ?: defaultBarSlots).coerceIn(1, 16)
                        val mGrid = copied.gridSlotCount ?: cnt
                        val byCell = MutableList<MutableList<ShiftedRhythmItem>>(cnt) { mutableListOf() }
                        copied.annotations.forEach { ann ->
                            val frac = (ann.slotIndex.toFloat() / mGrid.coerceAtLeast(1)) * cnt
                            val ci = floor(frac).toInt().coerceIn(0, cnt - 1)
                            byCell[ci].add(ShiftedRhythmItem((frac - ci).coerceIn(0f, 0.999f), mGrid, ann.copy(id = 0, songId = songId)))
                        }
                        insertedRhythms.addAll(byCell)
                    }
                    rhythmStream.addAll(insertPos, insertedRhythms)
                    val lastR = rhythmStream.indexOfLast { it.isNotEmpty() }
                    val needed = maxOf(origCells.size, lastR + 1)
                    while (origCells.size < needed) origCells.add(FlatBeatCell(barStart = (origCells.size % defaultBarSlots == 0)))
                    for (i in origCells.indices) origCells[i] = origCells[i].copy(rhythmItems = rhythmStream.getOrNull(i).orEmpty())
                    return rebuildContinuous(song, origCells, insertPos)
                }

                ClipboardScope.CHORDS_ONLY -> {
                    val chordStream = origCells.map { it.chord to it.repeatMode }.toMutableList()
                    val insertedChords = mutableListOf<Pair<ChordSymbol?, MeasureRepeatMode>>()
                    clipboard.items.forEach { copied ->
                        val cnt = (copied.measure.customCellCount ?: defaultBarSlots).coerceIn(1, 16)
                        val m = copied.measure
                        for (s in 0 until cnt) {
                            insertedChords.add(chordAt(m, s)?.chord to if (s == 0) m.repeatMode else MeasureRepeatMode.NONE)
                        }
                    }
                    chordStream.addAll(insertPos, insertedChords)
                    val lastC = chordStream.indexOfLast { it.first != null || it.second != MeasureRepeatMode.NONE }
                    val needed = maxOf(origCells.size, lastC + 1)
                    while (origCells.size < needed) origCells.add(FlatBeatCell(barStart = (origCells.size % defaultBarSlots == 0)))
                    for (i in origCells.indices) {
                        val pair = chordStream.getOrNull(i)
                        origCells[i] = origCells[i].copy(chord = pair?.first, repeatMode = pair?.second ?: MeasureRepeatMode.NONE)
                    }
                    return rebuildContinuous(song, origCells, insertPos)
                }

                ClipboardScope.ALL -> {
                    val insertedCells = mutableListOf<FlatBeatCell>()
                    clipboard.items.forEachIndexed { cIdx, copied ->
                        val cnt = (copied.measure.customCellCount ?: defaultBarSlots).coerceIn(1, 16)
                        val m = copied.measure
                        val mGrid = copied.gridSlotCount ?: cnt
                        val byCell = MutableList<MutableList<ShiftedRhythmItem>>(cnt) { mutableListOf() }
                        copied.annotations.forEach { ann ->
                            val frac = (ann.slotIndex.toFloat() / mGrid.coerceAtLeast(1)) * cnt
                            val ci = floor(frac).toInt().coerceIn(0, cnt - 1)
                            byCell[ci].add(ShiftedRhythmItem((frac - ci).coerceIn(0f, 0.999f), mGrid, ann.copy(id = 0, songId = songId)))
                        }
                        for (s in 0 until cnt) {
                            insertedCells.add(
                                FlatBeatCell(
                                    chord = chordAt(m, s)?.chord,
                                    barStart = (s == 0 && (insertPos > 0 || cIdx > 0)),
                                    rhythmItems = byCell[s],
                                    repeatStart = if (s == 0) m.repeatStart else false,
                                    doubleBarStart = if (s == 0) m.doubleBarStart else false,
                                    rehearsalMark = if (s == 0) m.rehearsalMark else null,
                                    hasSegno = if (s == 0) m.hasSegno else false,
                                    hasCoda = if (s == 0) m.hasCoda else false,
                                    hasFermata = if (s == 0) m.hasFermata else false,
                                    endingNumber = if (s == 0) m.endingNumber else null,
                                    endingRole = if (s == 0) m.endingRole else EndingSpanRole.NONE,
                                    staffText = if (s == 0) m.staffText else null,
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
                    origCells.addAll(insertPos, insertedCells)
                    return rebuildContinuous(song, origCells, insertPos)
                }
            }
        }

        // OVERWRITE
        val neededCount = startIdx + clipboard.items.size
        val targetTotal = if (neededCount > song.measures.size) {
            ((neededCount + barsPerLine - 1) / barsPerLine) * barsPerLine
        } else song.measures.size

        val measures = song.measures.toMutableList()
        while (measures.size < targetTotal) {
            val idx = measures.size
            measures.add(ParsedMeasure(number = idx + 1, chords = emptyList(), startsNewLine = idx > 0 && idx % barsPerLine == 0))
        }

        val targetNums = (startIdx until (startIdx + clipboard.items.size)).map { measures[it].number }.toSet()
        val outAnns = if (clipboard.scope == ClipboardScope.CHORDS_ONLY) annotations.toMutableList()
            else annotations.filterNot { it.measureNumber in targetNums }.toMutableList()
        val outGrids = if (clipboard.scope == ClipboardScope.CHORDS_ONLY) grids.toMutableList()
            else grids.filterNot { it.measureNumber in targetNums }.toMutableList()

        clipboard.items.forEachIndexed { offset, copied ->
            val destIdx = startIdx + offset
            if (destIdx !in measures.indices) return@forEachIndexed
            val curDest = measures[destIdx]
            val destNum = curDest.number
            when (clipboard.scope) {
                ClipboardScope.ALL -> {
                    measures[destIdx] = copied.measure.copy(
                        number = destNum,
                        startsNewLine = curDest.startsNewLine,
                        noLeftBar = curDest.noLeftBar,
                        noRightBar = curDest.noRightBar,
                        timeSignatureChange = copied.measure.timeSignatureChange ?: curDest.timeSignatureChange,
                        customCellCount = curDest.customCellCount
                    )
                    copied.gridSlotCount?.let { outGrids.add(MeasureGridEntity(songId, destNum, it)) }
                    copied.annotations.forEach { ann -> outAnns.add(ann.copy(id = 0, songId = songId, measureNumber = destNum)) }
                }
                ClipboardScope.CHORDS_ONLY -> {
                    measures[destIdx] = curDest.copy(chords = copied.measure.chords, repeatMode = copied.measure.repeatMode)
                }
                ClipboardScope.RHYTHM_ONLY -> {
                    copied.gridSlotCount?.let { outGrids.add(MeasureGridEntity(songId, destNum, it)) }
                    copied.annotations.forEach { ann -> outAnns.add(ann.copy(id = 0, songId = songId, measureNumber = destNum)) }
                }
            }
        }

        return FullShiftResult(
            song = song.copy(measures = measures),
            cursor = EditorCursor(startIdx.coerceIn(0, measures.lastIndex), 0),
            annotations = outAnns,
            grids = outGrids.distinctBy { it.measureNumber }
        )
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
