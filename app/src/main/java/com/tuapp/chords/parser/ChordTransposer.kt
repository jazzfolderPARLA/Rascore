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
    private val sharpNames = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val flatNames  = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    fun transposeChord(
        chord: ChordSymbol,
        semitoneShift: Int,
        targetFifths: Int
    ): String {
        if (semitoneShift % 12 == 0) {
            val origAcc = when { chord.rootAlter > 0 -> "#"; chord.rootAlter < 0 -> "b"; else -> "" }
            val bassAcc = when { chord.bassAlter > 0 -> "#"; chord.bassAlter < 0 -> "b"; else -> "" }
            val newBass = chord.bassStep?.let { "/$it$bassAcc" } ?: ""
            return "${chord.rootStep}$origAcc${chord.qualityText}$newBass"
        }

        val useFlats = targetFifths < 0
        val newRoot = transposeNote(chord.rootStep, chord.rootAlter, semitoneShift, useFlats)
        val newBass = chord.bassStep?.let {
            "/" + transposeNote(it, chord.bassAlter, semitoneShift, useFlats)
        } ?: ""

        return "$newRoot${chord.qualityText}$newBass"
    }

    private fun transposeNote(step: String, alter: Int, shift: Int, useFlats: Boolean): String {
        val base = stepToSemitone[step.uppercase()] ?: 0
        val pitchClass = ((base + alter + shift) % 12 + 12) % 12
        return if (useFlats) flatNames[pitchClass] else sharpNames[pitchClass]
    }
}
