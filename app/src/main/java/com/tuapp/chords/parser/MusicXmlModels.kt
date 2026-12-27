package com.tuapp.chords.parser

import org.xmlpull.v1.XmlPullParser

fun defaultBeatsPerMeasure(beats: Int, beatType: Int): Int = when {
    beatType == 8 && beats % 3 == 0 && beats >= 6 -> (beats / 3).coerceIn(1, 12)
    else -> beats.coerceIn(1, 12)
}

enum class MeasureRepeatMode { NONE, ONE_BAR, TWO_BAR_FIRST, TWO_BAR_SECOND }
enum class EndingSpanRole { NONE, START, MIDDLE, STOP, SINGLE }

data class TimedChord(val beatPosition: Float, val chord: ChordSymbol)

data class ParsedMeasure(
    val number: Int,
    val chords: List<TimedChord>,
    val rehearsalMark: String? = null,
    val hasSegno: Boolean = false,
    val hasCoda: Boolean = false,
    val hasFermata: Boolean = false,
    val bottomText: String? = null,
    val repeatCountText: String? = null,
    val staffText: String? = null,
    val repeatMode: MeasureRepeatMode = MeasureRepeatMode.NONE,
    val startsNewLine: Boolean = false,
    val repeatStart: Boolean = false,
    val repeatEnd: Boolean = false,
    val doubleBarStart: Boolean = false,
    val doubleBarEnd: Boolean = false,
    val finalBarEnd: Boolean = false,
    val noLeftBar: Boolean = false,
    val noRightBar: Boolean = false,
    val endingNumber: String? = null,
    val endingRole: EndingSpanRole = EndingSpanRole.NONE,
    val timeSignatureChange: Pair<Int, Int>? = null,
    val customCellCount: Int? = null
)

data class ParsedSong(
    val title: String,
    val composer: String,
    val style: String = "",
    val tempo: Int? = null,
    val tempoBeatUnit: String = "quarter",
    val tempoBeatDot: Boolean = false,
    val originalFifths: Int,
    val isMinor: Boolean,
    val beatsPerMeasure: Int,
    val beatType: Int,
    val barsPerLine: Int = 4,
    val measures: List<ParsedMeasure>
)

internal data class DirInfo(
    val rehearsal: String? = null, val words: String? = null, val tempo: Int? = null,
    val beatUnit: String? = null, val beatDot: Boolean = false,
    val hasSegno: Boolean = false, val hasCoda: Boolean = false, val hasFermata: Boolean = false
)

internal data class BarlineInfo(
    val barStyle: String? = null, val repeatDir: String? = null,
    val endingStart: String? = null, val endingStop: Boolean = false
)

internal data class AttrInfo(
    val divisions: Int? = null, val fifths: Int? = null, val isMinor: Boolean? = null,
    val beats: Int? = null, val beatType: Int? = null, val repeatStartCount: Int = 0, val repeatStop: Boolean = false
)

internal object MusicXmlTagReaders {

    private val repeatCountRegex = Regex("^(\\d+\\s*[x×]|[x×]\\s*\\d+)$", RegexOption.IGNORE_CASE)
    private val bareSusRegex = Regex("sus(?![24])")

    fun cleanText(raw: String): String = raw.replace(Regex("\\s+"), " ").trim()

    fun normalizeRehearsal(raw: String): String = when (raw.lowercase()) {
        "i", "in" -> "IN"
        "v" -> "V"
        else -> raw
    }

    fun tempoSymbolSmufl(beatUnit: String): String = when (beatUnit.lowercase()) {
        "whole" -> "\uE1D2"; "half" -> "\uE1D3"; "eighth" -> "\uE1D7"; "16th" -> "\uE1D9"; else -> "\uE1D5"
    }

    fun isRepeatCountWord(word: String): Boolean = repeatCountRegex.matches(word.trim())

    fun isNavOrRepeatWord(word: String): Boolean {
        val w = word.lowercase().trim()
        return w.startsWith("d.c") || w.startsWith("d.s") || w.contains("coda") ||
            w == "fine" || w.contains("al fine") || w.contains("segno") || isRepeatCountWord(w)
    }

    fun isBottomNavWord(word: String): Boolean {
        val w = word.lowercase().trim()
        return w.startsWith("d.c") || w.startsWith("d.s") || w.contains("coda") || w == "fine" || w.contains("al fine")
    }

    fun extractTempoFromWords(words: String): Int? = extractTempoInfoFromWords(words)?.first

    fun extractTempoInfoFromWords(words: String): Triple<Int, String, Boolean>? {
        val trimmed = words.trim()
        val symMatch = Regex("(𝅝|𝅗𝅥|♩|♪|q|h|e)(\\.?)\\s*=\\s*(\\d{2,3})", RegexOption.IGNORE_CASE).find(trimmed)
        if (symMatch != null) {
            val bpm = symMatch.groupValues[3].toIntOrNull()?.takeIf { it in 30..320 }
            if (bpm != null) {
                val unit = when (symMatch.groupValues[1].lowercase()) {
                    "𝅝" -> "whole"; "𝅗𝅥", "h" -> "half"; "♪", "e" -> "eighth"; else -> "quarter"
                }
                return Triple(bpm, unit, symMatch.groupValues[2] == ".")
            }
        }
        val match = Regex("(?:=|bpm\\s*|tempo\\s*:?\\s*)\\s*(\\d{2,3})", RegexOption.IGNORE_CASE).find(trimmed)
            ?: Regex("^(\\d{2,3})\\s*bpm$", RegexOption.IGNORE_CASE).find(trimmed)
        val bpm = match?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 30..320 } ?: return null
        return Triple(bpm, "quarter", false)
    }

    fun readCredit(parser: XmlPullParser): Pair<String?, String> {
        var creditType: String? = null
        val words = mutableListOf<String>()
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "credit")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "credit-type" -> creditType = cleanText(parser.nextText()).lowercase()
                    "credit-words" -> cleanText(parser.nextText()).takeIf { it.isNotBlank() }?.let { words.add(it) }
                }
            }
            parser.next()
        }
        return creditType to words.joinToString(" ").trim()
    }

    fun readDirection(parser: XmlPullParser): DirInfo {
        var rehearsal: String? = null; var words: String? = null; var tempo: Int? = null
        var beatUnit: String? = null; var beatDot = false
        var hasSegno = false; var hasCoda = false; var hasFermata = false
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "direction")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "rehearsal" -> rehearsal = normalizeRehearsal(cleanText(parser.nextText()))
                    "words" -> { val w = cleanText(parser.nextText()); if (w != "//") words = w }
                    "segno" -> hasSegno = true
                    "coda" -> hasCoda = true
                    "fermata" -> hasFermata = true
                    "beat-unit" -> beatUnit = cleanText(parser.nextText()).lowercase()
                    "beat-unit-dot" -> beatDot = true
                    "per-minute" -> tempo = cleanText(parser.nextText()).toFloatOrNull()?.toInt()
                    "sound" -> parser.getAttributeValue(null, "tempo")?.toFloatOrNull()?.toInt()?.let { if (tempo == null) tempo = it }
                }
            }
            parser.next()
        }
        return DirInfo(rehearsal, words, tempo, beatUnit, beatDot, hasSegno, hasCoda, hasFermata)
    }

    fun readBarline(parser: XmlPullParser): BarlineInfo {
        var barStyle: String? = null; var repeatDir: String? = null; var endingStart: String? = null; var endingStop = false
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "barline")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "bar-style" -> barStyle = cleanText(parser.nextText())
                    "repeat" -> repeatDir = parser.getAttributeValue(null, "direction")
                    "ending" -> {
                        val type = parser.getAttributeValue(null, "type")?.lowercase()
                        val rawNum = parser.getAttributeValue(null, "number")?.trim()?.removeSuffix(".")
                        if (type == "start" && rawNum != null) endingStart = if (rawNum == "0") "" else rawNum
                        else if (type == "stop" || type == "discontinue") endingStop = true
                    }
                }
            }
            parser.next()
        }
        return BarlineInfo(barStyle, repeatDir, endingStart, endingStop)
    }

    fun readAttributes(parser: XmlPullParser): AttrInfo {
        var div: Int? = null; var fifths: Int? = null; var isMinor: Boolean? = null
        var beats: Int? = null; var beatType: Int? = null; var repeatStartCount = 0; var repeatStop = false
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "attributes")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "divisions" -> div = parser.nextText().trim().toIntOrNull()
                    "fifths" -> fifths = parser.nextText().trim().toIntOrNull()
                    "mode" -> isMinor = parser.nextText().trim().equals("minor", true)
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
        var rootStep: String? = null; var rootAlter = 0
        var kindTextAttr: String? = null; var kindName = "major"
        var bassStep: String? = null; var bassAlter = 0; var offset = 0
        val degrees = mutableListOf<String>()
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "harmony")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "root-step" -> rootStep = cleanText(parser.nextText())
                    "root-alter" -> rootAlter = parser.nextText().trim().toIntOrNull() ?: 0
                    "kind" -> {
                        kindTextAttr = parser.getAttributeValue(null, "text")?.replace("*", "")?.replace(",", "")?.trim()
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
        val baseQuality = if (kindTextAttr == null) mapKindToText(kindName) else normalizeQualityText(kindTextAttr)
        val qualityFinal = if (baseQuality.contains("alt", true)) {
            baseQuality
        } else if ((baseQuality == "-7" || baseQuality == "m7") && "b5" in degrees) {
            "ø" + degrees.filter { it != "b5" && !baseQuality.contains(it, true) }.joinToString("")
        } else {
            baseQuality + degrees.filter { !baseQuality.contains(it, true) }.joinToString("")
        }.replace(bareSusRegex, "sus4")
        return ChordSymbol(step, rootAlter, qualityFinal, bassStep, bassAlter) to offset
    }

    private fun normalizeQualityText(raw: String): String {
        val base = when (raw) {
            "maj7", "Maj7", "M7", "ma7", "Δ7" -> "Δ"
            "-Δ7", "mMaj7", "mM7" -> "-Δ"
            "oΔ7" -> "oΔ"
            "maj9", "Maj9", "M9" -> "Δ9"; "maj13", "Maj13", "M13" -> "Δ13"
            "m" -> "-"; "m7" -> "-7"; "m6" -> "-6"; "m9" -> "-9"; "m11" -> "-11"; "m13" -> "-13"
            "m7b5" -> "ø"; "dim", "°" -> "o"; "dim7", "°7" -> "o7"
            else -> raw
        }
        return base.replace(bareSusRegex, "sus4")
    }

    private fun readDegree(parser: XmlPullParser): String? {
        var value = ""; var alter = 0; var type = "add"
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
        val acc = when { alter > 0 -> "#"; alter < 0 -> "b"; else -> if (type == "add") "add" else "" }
        return "$acc$value"
    }

    fun readNoteWithFermata(parser: XmlPullParser): Pair<Int, Boolean> {
        var duration = 0; var isChord = false; var hasFermata = false
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "note")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "chord" -> isChord = true
                    "duration" -> duration = parser.nextText().trim().toIntOrNull() ?: 0
                    "fermata" -> hasFermata = true
                }
            }
            parser.next()
        }
        return (if (isChord) 0 else duration) to hasFermata
    }

    fun readDurationTag(parser: XmlPullParser, tagName: String): Int {
        var duration = 0
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == tagName)) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "duration") duration = parser.nextText().trim().toIntOrNull() ?: 0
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
        "major" -> ""; "minor" -> "-"; "dominant" -> "7"; "major-seventh" -> "Δ"; "minor-seventh" -> "-7"
        "half-diminished" -> "ø"; "diminished" -> "o"; "diminished-seventh" -> "o7"; "augmented" -> "+"
        "major-sixth" -> "6"; "minor-sixth" -> "-6"; "dominant-ninth" -> "9"; "major-ninth" -> "Δ9"; "minor-ninth" -> "-9"
        "suspended-fourth" -> "sus4"; "suspended-second" -> "sus2"; "power" -> "5"; else -> ""
    }
}
