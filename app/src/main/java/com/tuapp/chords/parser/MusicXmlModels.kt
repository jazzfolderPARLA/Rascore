package com.tuapp.chords.parser

import org.xmlpull.v1.XmlPullParser

enum class MeasureRepeatMode { NONE, ONE_BAR, TWO_BAR_FIRST, TWO_BAR_SECOND }

data class TimedChord(
    val beatPosition: Float,
    val chord: ChordSymbol
)

data class ParsedMeasure(
    val number: Int,
    val chords: List<TimedChord>,
    val rehearsalMark: String? = null,
    val staffText: String? = null,
    val repeatMode: MeasureRepeatMode = MeasureRepeatMode.NONE,
    val startsNewLine: Boolean = false,
    val repeatStart: Boolean = false,
    val repeatEnd: Boolean = false,
    val doubleBarStart: Boolean = false,
    val doubleBarEnd: Boolean = false,
    val finalBarEnd: Boolean = false,
    val endingNumber: String? = null,
    val timeSignatureChange: Pair<Int, Int>? = null
)

data class ParsedSong(
    val title: String,
    val composer: String,
    val style: String = "",
    val tempo: Int? = null,
    val originalFifths: Int,
    val isMinor: Boolean,
    val beatsPerMeasure: Int,
    val beatType: Int,
    val measures: List<ParsedMeasure>
)

internal data class DirInfo(
    val rehearsal: String? = null,
    val words: String? = null,
    val tempo: Int? = null,
    val hasSegno: Boolean = false,
    val hasCoda: Boolean = false
)

internal data class AttrInfo(
    val divisions: Int? = null,
    val fifths: Int? = null,
    val isMinor: Boolean? = null,
    val beats: Int? = null,
    val beatType: Int? = null,
    val repeatStartCount: Int = 0,
    val repeatStop: Boolean = false
)

internal object MusicXmlTagReaders {

    fun cleanText(raw: String): String = raw.replace(Regex("\\s+"), " ").trim()

    fun normalizeRehearsal(raw: String): String = when (raw.lowercase()) {
        "i", "in" -> "IN"
        "v" -> "V"
        else -> raw
    }

    fun isNavOrRepeatWord(word: String): Boolean {
        val w = word.lowercase()
        return w.startsWith("d.c") || w.startsWith("d.s") || w.contains("coda") || w == "fine" || w.contains("segno")
    }

    fun extractTempoFromWords(words: String): Int? {
        val match = Regex("(?:=|bpm\\s*|tempo\\s*:?\\s*)(\\d{2,3})", RegexOption.IGNORE_CASE).find(words)
            ?: Regex("^(\\d{2,3})\\s*bpm$", RegexOption.IGNORE_CASE).find(words.trim())
        return match?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 30..320 }
    }

    fun readCredit(parser: XmlPullParser): Pair<String?, String> {
        var creditType: String? = null
        val words = mutableListOf<String>()
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "credit")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "credit-type" -> creditType = cleanText(parser.nextText()).lowercase()
                    "credit-words" -> {
                        val t = cleanText(parser.nextText())
                        if (t.isNotBlank()) words.add(t)
                    }
                }
            }
            parser.next()
        }
        return creditType to words.joinToString(" ").trim()
    }

    fun readDirection(parser: XmlPullParser): DirInfo {
        var rehearsal: String? = null
        var words: String? = null
        var tempo: Int? = null
        var hasSegno = false
        var hasCoda = false
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "direction")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "rehearsal" -> rehearsal = normalizeRehearsal(cleanText(parser.nextText()))
                    "words" -> {
                        val w = cleanText(parser.nextText())
                        if (w != "//") words = w
                    }
                    "segno" -> hasSegno = true
                    "coda" -> hasCoda = true
                    "per-minute" -> tempo = cleanText(parser.nextText()).toFloatOrNull()?.toInt()
                    "sound" -> parser.getAttributeValue(null, "tempo")?.toFloatOrNull()?.toInt()?.let { tempo = it }
                }
            }
            parser.next()
        }
        return DirInfo(rehearsal, words, tempo, hasSegno, hasCoda)
    }

    fun readBarline(
        parser: XmlPullParser,
        onResult: (barStyle: String?, repeatDir: String?, ending: String?) -> Unit
    ) {
        var barStyle: String? = null
        var repeatDir: String? = null
        var ending: String? = null
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "barline")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "bar-style" -> barStyle = cleanText(parser.nextText())
                    "repeat" -> repeatDir = parser.getAttributeValue(null, "direction")
                    "ending" -> {
                        val type = parser.getAttributeValue(null, "type")
                        val num = parser.getAttributeValue(null, "number")
                        if (type == "start" && !num.isNullOrBlank()) ending = num
                    }
                }
            }
            parser.next()
        }
        onResult(barStyle, repeatDir, ending)
    }

    fun readAttributes(parser: XmlPullParser): AttrInfo {
        var div: Int? = null
        var fifths: Int? = null
        var isMinor: Boolean? = null
        var beats: Int? = null
        var beatType: Int? = null
        var repeatStartCount = 0
        var repeatStop = false

        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "attributes")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "divisions" -> div = parser.nextText().trim().toIntOrNull()
                    "fifths" -> fifths = parser.nextText().trim().toIntOrNull()
                    "mode" -> isMinor = parser.nextText().trim().equals("minor", ignoreCase = true)
                    "beats" -> beats = parser.nextText().trim().toIntOrNull()
                    "beat-type" -> beatType = parser.nextText().trim().toIntOrNull()
                    "measure-repeat" -> {
                        val type = parser.getAttributeValue(null, "type") ?: "start"
                        val slashes = parser.getAttributeValue(null, "slashes")?.toIntOrNull()
                        val textNum = cleanText(parser.nextText()).toIntOrNull()
                        if (type == "stop") repeatStop = true
                        else repeatStartCount = (textNum ?: slashes ?: 1).coerceIn(1, 4)
                    }
                }
            }
            parser.next()
        }
        return AttrInfo(div, fifths, isMinor, beats, beatType, repeatStartCount, repeatStop)
    }

    fun readHarmony(parser: XmlPullParser): Pair<ChordSymbol?, Int> {
        var rootStep: String? = null
        var rootAlter = 0
        var kindTextAttr: String? = null
        var kindName = "major"
        var bassStep: String? = null
        var bassAlter = 0
        var offset = 0
        val degrees = mutableListOf<String>()

        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "harmony")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "root-step" -> rootStep = cleanText(parser.nextText())
                    "root-alter" -> rootAlter = parser.nextText().trim().toIntOrNull() ?: 0
                    "kind" -> {
                        kindTextAttr = parser.getAttributeValue(null, "text")?.replace("*", "")?.trim()
                        kindName = cleanText(parser.nextText())
                    }
                    "bass-step" -> bassStep = cleanText(parser.nextText())
                    "bass-alter" -> bassAlter = parser.nextText().trim().toIntOrNull() ?: 0
                    "offset" -> offset = parser.nextText().trim().toIntOrNull() ?: 0
                    "degree" -> readDegree(parser)?.let { degrees.add(it) }
                }
            }
            parser.next()
        }

        val step = rootStep ?: return null to 0
        val baseQuality = when (kindTextAttr) {
            null -> mapKindToText(kindName)
            "maj7" -> "Δ"
            "m" -> "-"
            else -> kindTextAttr
        }

        val qualityFinal = if (baseQuality.contains("alt", ignoreCase = true)) {
            baseQuality
        } else if ((baseQuality == "m7" || baseQuality == "-7") && "b5" in degrees) {
            val rest = degrees.filter { it != "b5" && !baseQuality.contains(it, true) }.joinToString("")
            "ø$rest"
        } else {
            val extra = degrees.filter { !baseQuality.contains(it, ignoreCase = true) }.joinToString("")
            "$baseQuality$extra"
        }

        return ChordSymbol(step, rootAlter, qualityFinal, bassStep, bassAlter) to offset
    }

    private fun readDegree(parser: XmlPullParser): String? {
        var value = ""
        var alter = 0
        var type = "add"
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "degree")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "degree-value" -> value = cleanText(parser.nextText())
                    "degree-alter" -> alter = parser.nextText().trim().toIntOrNull() ?: 0
                    "degree-type" -> type = cleanText(parser.nextText())
                }
            }
            parser.next()
        }
        if (value.isBlank() || type == "subtract") return null
        val acc = when {
            alter > 0 -> "#"
            alter < 0 -> "b"
            else -> if (type == "add") "add" else ""
        }
        return "$acc$value"
    }

    fun readNoteDuration(parser: XmlPullParser): Int {
        var duration = 0
        var isChord = false
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "note")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "chord" -> isChord = true
                    "duration" -> duration = parser.nextText().trim().toIntOrNull() ?: 0
                }
            }
            parser.next()
        }
        return if (isChord) 0 else duration
    }

    fun readDurationTag(parser: XmlPullParser, tagName: String): Int {
        var duration = 0
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == tagName)) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "duration") {
                duration = parser.nextText().trim().toIntOrNull() ?: 0
            }
            parser.next()
        }
        return duration
    }

    fun skipTag(parser: XmlPullParser) {
        var depth = 1
        while (depth != 0) {
            when (parser.next()) {
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.START_TAG -> depth++
            }
        }
    }

    private fun mapKindToText(kind: String): String = when (kind) {
        "major" -> ""
        "minor" -> "-"
        "dominant" -> "7"
        "major-seventh" -> "Δ"
        "minor-seventh" -> "-7"
        "half-diminished" -> "ø"
        "diminished" -> "°"
        "diminished-seventh" -> "°7"
        "augmented" -> "+"
        "major-sixth" -> "6"
        "minor-sixth" -> "-6"
        "dominant-ninth" -> "9"
        "major-ninth" -> "Δ9"
        "minor-ninth" -> "-9"
        "suspended-fourth" -> "sus4"
        "suspended-second" -> "sus2"
        "power" -> "5"
        else -> ""
    }
}
