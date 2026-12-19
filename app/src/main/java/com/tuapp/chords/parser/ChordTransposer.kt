package com.tuapp.chords.parser

data class ChordSymbol(
    val rootStep: String,
    val rootAlter: Int = 0,
    val qualityText: String,
    val bassStep: String? = null,
    val bassAlter: Int = 0
)

object ChordTransposer {
    private val stepToSemitone = mapOf(
        "C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11
    )
    private val sharpSpellings = listOf(
        "C" to 0, "C" to 1, "D" to 0, "D" to 1, "E" to 0, "F" to 0,
        "F" to 1, "G" to 0, "G" to 1, "A" to 0, "A" to 1, "B" to 0
    )
    private val flatSpellings = listOf(
        "C" to 0, "D" to -1, "D" to 0, "E" to -1, "E" to 0, "F" to 0,
        "G" to -1, "G" to 0, "A" to -1, "A" to 0, "B" to -1, "B" to 0
    )

    fun transposeSymbol(
        chord: ChordSymbol,
        semitoneShift: Int,
        targetFifths: Int
    ): ChordSymbol {
        if (semitoneShift % 12 == 0) return chord

        val useFlats = targetFifths < 0
        val (newRootStep, newRootAlter) = transposeNote(chord.rootStep, chord.rootAlter, semitoneShift, useFlats)
        val bassPair = chord.bassStep?.let { transposeNote(it, chord.bassAlter, semitoneShift, useFlats) }

        return chord.copy(
            rootStep = newRootStep,
            rootAlter = newRootAlter,
            bassStep = bassPair?.first,
            bassAlter = bassPair?.second ?: 0
        )
    }

    fun formatChordText(chord: ChordSymbol, unicodeAccidentals: Boolean = false): String {
        val rootAcc = alterText(chord.rootAlter, unicodeAccidentals)
        val bassPart = chord.bassStep?.let { "/$it${alterText(chord.bassAlter, unicodeAccidentals)}" }.orEmpty()
        return "${chord.rootStep}$rootAcc${chord.qualityText}$bassPart"
    }

    fun alterText(alter: Int, unicode: Boolean = false): String = when {
        alter > 0 -> if (unicode) "♯" else "#"
        alter < 0 -> if (unicode) "♭" else "b"
        else -> ""
    }

    fun transposeChord(
        chord: ChordSymbol,
        semitoneShift: Int,
        targetFifths: Int
    ): String = formatChordText(transposeSymbol(chord, semitoneShift, targetFifths), unicodeAccidentals = false)

    private fun transposeNote(step: String, alter: Int, shift: Int, useFlats: Boolean): Pair<String, Int> {
        val base = stepToSemitone[step.uppercase()] ?: 0
        val pitchClass = ((base + alter + shift) % 12 + 12) % 12
        return if (useFlats) flatSpellings[pitchClass] else sharpSpellings[pitchClass]
    }
}
