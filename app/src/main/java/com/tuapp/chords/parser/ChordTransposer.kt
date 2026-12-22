package com.tuapp.chords.parser

data class ChordSymbol(
    val rootStep: String,
    val rootAlter: Int = 0,
    val qualityText: String,
    val bassStep: String? = null,
    val bassAlter: Int = 0
)

object ChordTransposer {
    private val stepToFifths = mapOf("F" to -1, "C" to 0, "G" to 1, "D" to 2, "A" to 3, "E" to 4, "B" to 5)
    private val fifthsToStep = listOf("F", "C", "G", "D", "A", "E", "B")

    fun transposeSymbol(
        chord: ChordSymbol,
        semitoneShift: Int,
        targetFifths: Int,
        sourceFifths: Int? = null
    ): ChordSymbol {
        if (chord.rootStep == "/") return chord
        val shiftMod = ((semitoneShift % 12) + 12) % 12
        if (shiftMod == 0 && (sourceFifths == null || sourceFifths == targetFifths)) return chord

        val effSourceFifths = if (sourceFifths != null &&
            ((targetFifths - sourceFifths) * 7 % 12 + 12) % 12 == shiftMod
        ) {
            sourceFifths
        } else {
            (-6..10).filter { ((targetFifths - it) * 7 % 12 + 12) % 12 == shiftMod }
                .minByOrNull { kotlin.math.abs(it - (sourceFifths ?: 0)) } ?: 0
        }

        val fifthDelta = targetFifths - effSourceFifths
        val (newRoot, newRootAlt) = transposeNoteByFifths(chord.rootStep, chord.rootAlter, fifthDelta)
        val bassPair = chord.bassStep?.let { transposeNoteByFifths(it, chord.bassAlter, fifthDelta) }

        return chord.copy(
            rootStep = newRoot,
            rootAlter = newRootAlt,
            bassStep = bassPair?.first,
            bassAlter = bassPair?.second ?: 0
        )
    }

    private fun transposeNoteByFifths(step: String, alter: Int, fifthDelta: Int): Pair<String, Int> {
        val basePos = stepToFifths[step.uppercase()] ?: return step to alter
        var pos = basePos + alter * 7 + fifthDelta
        while (pos > 13) pos -= 12
        while (pos < -14) pos += 12
        val idx = ((pos + 1) % 7 + 7) % 7
        val newStep = fifthsToStep[idx]
        val newAlter = Math.floorDiv(pos + 1, 7)
        return newStep to newAlter
    }

    fun formatChordText(chord: ChordSymbol, unicodeAccidentals: Boolean = false): String {
        if (chord.rootStep == "/") return "/"
        val rootAcc = alterText(chord.rootAlter, unicodeAccidentals)
        val bassPart = chord.bassStep?.let { "/$it${alterText(chord.bassAlter, unicodeAccidentals)}" }.orEmpty()
        return "${chord.rootStep}$rootAcc${chord.qualityText}$bassPart"
    }

    fun alterText(alter: Int, unicode: Boolean = false): String = when {
        alter >= 2 -> if (unicode) "𝄪" else "##"
        alter == 1 -> if (unicode) "♯" else "#"
        alter == -1 -> if (unicode) "♭" else "b"
        alter <= -2 -> if (unicode) "𝄫" else "bb"
        else -> ""
    }

    fun transposeChord(chord: ChordSymbol, semitoneShift: Int, targetFifths: Int): String =
        formatChordText(transposeSymbol(chord, semitoneShift, targetFifths), unicodeAccidentals = false)
}
