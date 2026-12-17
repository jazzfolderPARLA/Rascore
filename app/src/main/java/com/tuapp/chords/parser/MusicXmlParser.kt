package com.tuapp.chords.parser

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

data class TimedChord(
    val beatPosition: Float,
    val chord: ChordSymbol
)

data class ParsedMeasure(
    val number: Int,
    val chords: List<TimedChord>,
    val rehearsalMark: String? = null,
    val repeatStart: Boolean = false,
    val repeatEnd: Boolean = false
)

data class ParsedSong(
    val title: String,
    val composer: String,
    val originalFifths: Int,
    val isMinor: Boolean,
    val beatsPerMeasure: Int,
    val beatType: Int,
    val measures: List<ParsedMeasure>
)

object MusicXmlParser {

    fun parseFromBytes(rawBytes: ByteArray, fileName: String): Pair<ParsedSong, String> {
        val xmlBytes = if (fileName.endsWith(".mxl", ignoreCase = true) || isZipHeader(rawBytes)) {
            extractXmlFromMxl(rawBytes)
        } else {
            rawBytes
        }

        val song = parseXmlStream(ByteArrayInputStream(xmlBytes), fallbackTitle = fileName.substringBeforeLast("."))
        return song to xmlBytes.decodeToString()
    }

    private fun isZipHeader(bytes: ByteArray): Boolean {
        return bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
    }

    private fun extractXmlFromMxl(mxlBytes: ByteArray): ByteArray {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(mxlBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val containerBytes = entries["META-INF/container.xml"]
        if (containerBytes != null) {
            val rootPath = parseContainerRootFile(ByteArrayInputStream(containerBytes))
            if (rootPath != null && entries.containsKey(rootPath)) {
                return entries[rootPath]!!
            }
        }

        return entries.entries.firstOrNull { (name, _) ->
            !name.startsWith("META-INF", ignoreCase = true) &&
                (name.endsWith(".xml", true) || name.endsWith(".musicxml", true))
        }?.value ?: throw IllegalArgumentException("El archivo .mxl no contiene un XML válido")
    }

    private fun parseContainerRootFile(stream: InputStream): String? {
        val parser = Xml.newPullParser().apply { setInput(stream, null) }
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "rootfile") {
                return parser.getAttributeValue(null, "full-path")
            }
            parser.next()
        }
        return null
    }

    private fun parseXmlStream(stream: InputStream, fallbackTitle: String): ParsedSong {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(stream, null)
        }

        var title = ""
        var composer = ""
        var originalFifths = 0
        var isMinor = false
        var beats = 4
        var beatType = 4
        var divisions = 1
        var firstPartParsed = false

        val measures = mutableListOf<ParsedMeasure>()

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "work-title" -> if (title.isBlank()) title = parser.nextText().trim()
                    "movement-title" -> if (title.isBlank()) title = parser.nextText().trim()
                    "creator" -> {
                        if (parser.getAttributeValue(null, "type") == "composer") {
                            composer = parser.nextText().trim()
                        }
                    }
                    "part" -> {
                        if (!firstPartParsed) {
                            firstPartParsed = true
                            parsePart(
                                parser = parser,
                                onAttributes = { div, fifths, minor, b, bt ->
                                    if (div != null) divisions = div
                                    if (fifths != null) originalFifths = fifths
                                    if (minor != null) isMinor = minor
                                    if (b != null) beats = b
                                    if (bt != null) beatType = bt
                                },
                                currentDivisions = { divisions },
                                measuresOut = measures
                            )
                        } else {
                            skipTag(parser)
                        }
                    }
                }
            }
            parser.next()
        }

        return ParsedSong(
            title = title.ifBlank { fallbackTitle },
            composer = composer,
            originalFifths = originalFifths,
            isMinor = isMinor,
            beatsPerMeasure = beats,
            beatType = beatType,
            measures = measures
        )
    }

    private fun parsePart(
        parser: XmlPullParser,
        onAttributes: (Int?, Int?, Boolean?, Int?, Int?) -> Unit,
        currentDivisions: () -> Int,
        measuresOut: MutableList<ParsedMeasure>
    ) {
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "part")) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "measure") {
                val measureNum = parser.getAttributeValue(null, "number")?.toIntOrNull() ?: (measuresOut.size + 1)
                measuresOut.add(parseMeasure(parser, measureNum, onAttributes, currentDivisions))
            }
            parser.next()
        }
    }

    private fun parseMeasure(
        parser: XmlPullParser,
        measureNumber: Int,
        onAttributes: (Int?, Int?, Boolean?, Int?, Int?) -> Unit,
        currentDivisions: () -> Int
    ): ParsedMeasure {
        var currentTicks = 0
        val chords = mutableListOf<TimedChord>()
        var rehearsal: String? = null
        var repeatStart = false
        var repeatEnd = false

        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "measure")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "attributes" -> readAttributes(parser, onAttributes)
                    "rehearsal" -> rehearsal = parser.nextText().trim()
                    "repeat" -> {
                        when (parser.getAttributeValue(null, "direction")) {
                            "forward" -> repeatStart = true
                            "backward" -> repeatEnd = true
                        }
                    }
                    "harmony" -> {
                        val (chord, offsetTicks) = readHarmony(parser)
                        if (chord != null) {
                            val div = currentDivisions().coerceAtLeast(1)
                            val beatPos = ((currentTicks + offsetTicks).toFloat() / div) + 1f
                            chords.add(TimedChord(beatPosition = beatPos.coerceAtLeast(1f), chord = chord))
                        }
                    }
                    "note" -> currentTicks += readNoteDuration(parser)
                    "forward" -> currentTicks += readDurationTag(parser, "forward")
                    "backup" -> currentTicks = (currentTicks - readDurationTag(parser, "backup")).coerceAtLeast(0)
                }
            }
            parser.next()
        }

        return ParsedMeasure(
            number = measureNumber,
            chords = chords,
            rehearsalMark = rehearsal,
            repeatStart = repeatStart,
            repeatEnd = repeatEnd
        )
    }

    private fun readAttributes(
        parser: XmlPullParser,
        onAttributes: (Int?, Int?, Boolean?, Int?, Int?) -> Unit
    ) {
        var div: Int? = null
        var fifths: Int? = null
        var isMinor: Boolean? = null
        var beats: Int? = null
        var beatType: Int? = null

        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "attributes")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "divisions" -> div = parser.nextText().trim().toIntOrNull()
                    "fifths" -> fifths = parser.nextText().trim().toIntOrNull()
                    "mode" -> isMinor = parser.nextText().trim().equals("minor", ignoreCase = true)
                    "beats" -> beats = parser.nextText().trim().toIntOrNull()
                    "beat-type" -> beatType = parser.nextText().trim().toIntOrNull()
                }
            }
            parser.next()
        }
        onAttributes(div, fifths, isMinor, beats, beatType)
    }

    private fun readHarmony(parser: XmlPullParser): Pair<ChordSymbol?, Int> {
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
                    "root-step" -> rootStep = parser.nextText().trim()
                    "root-alter" -> rootAlter = parser.nextText().trim().toIntOrNull() ?: 0
                    "kind" -> {
                        kindTextAttr = parser.getAttributeValue(null, "text")
                        kindName = parser.nextText().trim()
                    }
                    "bass-step" -> bassStep = parser.nextText().trim()
                    "bass-alter" -> bassAlter = parser.nextText().trim().toIntOrNull() ?: 0
                    "offset" -> offset = parser.nextText().trim().toIntOrNull() ?: 0
                    "degree" -> readDegree(parser)?.let { degrees.add(it) }
                }
            }
            parser.next()
        }

        val step = rootStep ?: return null to 0
        val baseQuality = kindTextAttr ?: mapKindToText(kindName)
        val extraDegrees = if (kindTextAttr == null && degrees.isNotEmpty()) {
            degrees.joinToString("")
        } else ""

        return ChordSymbol(
            rootStep = step,
            rootAlter = rootAlter,
            qualityText = "$baseQuality$extraDegrees",
            bassStep = bassStep,
            bassAlter = bassAlter
        ) to offset
    }

    private fun readDegree(parser: XmlPullParser): String? {
        var value = ""
        var alter = 0
        var type = "add"
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "degree")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "degree-value" -> value = parser.nextText().trim()
                    "degree-alter" -> alter = parser.nextText().trim().toIntOrNull() ?: 0
                    "degree-type" -> type = parser.nextText().trim()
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

    private fun readNoteDuration(parser: XmlPullParser): Int {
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

    private fun readDurationTag(parser: XmlPullParser, tagName: String): Int {
        var duration = 0
        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == tagName)) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "duration") {
                duration = parser.nextText().trim().toIntOrNull() ?: 0
            }
            parser.next()
        }
        return duration
    }

    private fun skipTag(parser: XmlPullParser) {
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
        "minor" -> "m"
        "dominant" -> "7"
        "major-seventh" -> "maj7"
        "minor-seventh" -> "m7"
        "half-diminished" -> "m7b5"
        "diminished" -> "dim"
        "diminished-seventh" -> "dim7"
        "augmented" -> "+"
        "major-sixth" -> "6"
        "minor-sixth" -> "m6"
        "dominant-ninth" -> "9"
        "major-ninth" -> "maj9"
        "minor-ninth" -> "m9"
        "suspended-fourth" -> "sus4"
        "suspended-second" -> "sus2"
        "power" -> "5"
        else -> ""
    }
}
