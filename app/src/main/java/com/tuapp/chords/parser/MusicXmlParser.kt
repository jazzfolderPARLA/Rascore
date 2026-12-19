package com.tuapp.chords.parser

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

object MusicXmlParser {

    private data class RawMeasureData(
        val measure: ParsedMeasure,
        val repeatStartCount: Int,
        val repeatStop: Boolean,
        val endingStart: String?,
        val endingStop: Boolean
    )

    fun parseFromBytes(rawBytes: ByteArray, fileName: String): Pair<ParsedSong, String> {
        val xmlBytes = if (fileName.endsWith(".mxl", ignoreCase = true) || isZipHeader(rawBytes)) {
            extractXmlFromMxl(rawBytes)
        } else {
            rawBytes
        }

        val song = parseXmlStream(
            ByteArrayInputStream(xmlBytes),
            fallbackTitle = fileName.substringBeforeLast(".")
        )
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
                if (!entry.isDirectory) entries[entry.name] = zis.readBytes()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val containerBytes = entries["META-INF/container.xml"]
        if (containerBytes != null) {
            val rootPath = parseContainerRootFile(ByteArrayInputStream(containerBytes))
            if (rootPath != null && entries.containsKey(rootPath)) return entries[rootPath]!!
        }
        return entries.entries.firstOrNull { (name, _) ->
            !name.startsWith("META-INF", true) &&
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
        var composerFromCreator = false
        var style = ""
        var tempo: Int? = null
        var tempoBeatUnit = "quarter"
        var tempoBeatDot = false
        var isIRealPro = false
        var originalFifths = 0
        var isMinor = false
        var beats = 4
        var beatType = 4
        var divisions = 1
        var firstPartParsed = false
        var firstTimeCaptured = false
        val measures = mutableListOf<ParsedMeasure>()

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "work-title" -> if (title.isBlank()) title = MusicXmlTagReaders.cleanText(parser.nextText())
                    "movement-title" -> if (title.isBlank()) title = MusicXmlTagReaders.cleanText(parser.nextText())
                    "software", "rights" -> {
                        val txt = MusicXmlTagReaders.cleanText(parser.nextText())
                        if (txt.contains("iReal", ignoreCase = true)) isIRealPro = true
                    }
                    "creator" -> {
                        val type = parser.getAttributeValue(null, "type")
                        val value = MusicXmlTagReaders.cleanText(parser.nextText())
                        if (type == "composer" && value.isNotBlank()) {
                            composer = value
                            composerFromCreator = true
                        } else if ((type == "arranger" || type == "lyricist") && style.isBlank()) {
                            style = value
                        }
                    }
                    "miscellaneous-field" -> {
                        val fieldName = parser.getAttributeValue(null, "name")?.lowercase().orEmpty()
                        val value = MusicXmlTagReaders.cleanText(parser.nextText())
                        if ((fieldName.contains("style") || fieldName.contains("genre")) && style.isBlank()) style = value
                        else if (fieldName.contains("tempo") && tempo == null) tempo = value.toFloatOrNull()?.toInt()
                    }
                    "credit" -> {
                        val (creditType, txt) = MusicXmlTagReaders.readCredit(parser)
                        if (txt.isNotBlank() && txt != title && !txt.matches(Regex("^\\d+$"))) {
                            if (tempo == null) {
                                MusicXmlTagReaders.extractTempoInfoFromWords(txt)?.let { (bpm, unit, dot) ->
                                    tempo = bpm; tempoBeatUnit = unit; tempoBeatDot = dot
                                }
                            }
                            when (creditType) {
                                "composer" -> if (!composerFromCreator) composer = txt
                                "subtitle" -> if (style.isBlank()) style = txt.removeSurrounding("(", ")")
                                "title" -> if (title.isBlank()) title = txt
                                else -> {
                                    if (txt.startsWith("(") && txt.endsWith(")") && style.isBlank()) style = txt.removeSurrounding("(", ")")
                                    else if (style.isBlank() && composerFromCreator) style = txt
                                    else if (composer.isBlank()) composer = txt
                                }
                            }
                        }
                    }
                    "part" -> {
                        if (!firstPartParsed) {
                            firstPartParsed = true
                            parsePart(
                                parser = parser,
                                isIRealPro = { isIRealPro },
                                onAttributes = { div, fifths, minor, b, bt ->
                                    if (div != null) divisions = div
                                    if (fifths != null) originalFifths = fifths
                                    if (minor != null) isMinor = minor
                                    if (b != null && bt != null && !firstTimeCaptured) {
                                        beats = b; beatType = bt; firstTimeCaptured = true
                                    }
                                },
                                onFirstMeasureFinished = { firstTimeCaptured = true },
                                onMeta = { foundStyle, foundTempo, foundUnit, foundDot ->
                                    if (style.isBlank() && !foundStyle.isNullOrBlank()) style = foundStyle
                                    if (tempo == null && foundTempo != null) {
                                        tempo = foundTempo
                                        if (!foundUnit.isNullOrBlank()) tempoBeatUnit = foundUnit
                                        if (foundDot != null) tempoBeatDot = foundDot
                                    }
                                },
                                currentDivisions = { divisions },
                                measuresOut = measures
                            )
                        } else {
                            MusicXmlTagReaders.skipTag(parser)
                        }
                    }
                }
            }
            parser.next()
        }

        return ParsedSong(
            title = title.ifBlank { fallbackTitle },
            composer = composer,
            style = style,
            tempo = tempo,
            tempoBeatUnit = tempoBeatUnit,
            tempoBeatDot = tempoBeatDot,
            originalFifths = originalFifths,
            isMinor = isMinor,
            beatsPerMeasure = beats,
            beatType = beatType,
            measures = measures
        )
    }

    private fun parsePart(
        parser: XmlPullParser,
        isIRealPro: () -> Boolean,
        onAttributes: (Int?, Int?, Boolean?, Int?, Int?) -> Unit,
        onFirstMeasureFinished: () -> Unit,
        onMeta: (String?, Int?, String?, Boolean?) -> Unit,
        currentDivisions: () -> Int,
        measuresOut: MutableList<ParsedMeasure>
    ) {
        var lastTime: Pair<Int, Int>? = null
        val rawList = mutableListOf<RawMeasureData>()

        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "part")) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "measure") {
                val isFirst = rawList.isEmpty()
                val measureNum = parser.getAttributeValue(null, "number")?.toIntOrNull() ?: (rawList.size + 1)
                val parsed = parseMeasure(
                    parser = parser,
                    measureNumber = measureNum,
                    isFirstMeasure = isFirst,
                    onAttributes = { div, fifths, minor, b, bt ->
                        onAttributes(div, fifths, minor, b, bt)
                        if (b != null && bt != null) lastTime = b to bt
                    },
                    onMeta = onMeta,
                    currentDivisions = currentDivisions,
                    lastKnownTime = lastTime
                )
                if (isFirst) {
                    if (lastTime == null) lastTime = 4 to 4
                    onFirstMeasureFinished()
                }
                rawList.add(parsed)
            }
            parser.next()
        }

        val modes = resolveRepeatModes(rawList, isIRealPro())
        val endings = resolveEndingSpans(rawList)

        rawList.forEachIndexed { idx, raw ->
            val (endingNum, endingRole) = endings[idx]
            measuresOut.add(
                raw.measure.copy(
                    repeatMode = modes[idx],
                    endingNumber = endingNum,
                    endingRole = endingRole
                )
            )
        }
    }

    private fun resolveRepeatModes(
        rawList: List<RawMeasureData>,
        ireal: Boolean
    ): List<MeasureRepeatMode> {
        val modes = MutableList(rawList.size) { MeasureRepeatMode.NONE }
        var activeSpan = 0
        var spanStep = 0

        var i = 0
        while (i < rawList.size) {
            val raw = rawList[i]
            val m = raw.measure
            if (raw.repeatStop || m.rehearsalMark != null || raw.endingStart != null) {
                if (raw.repeatStartCount == 0) {
                    activeSpan = 0
                    spanStep = 0
                }
            }
            if (raw.repeatStartCount > 0) {
                activeSpan = raw.repeatStartCount
                spanStep = 0
            }

            if (activeSpan >= 2) {
                modes[i] = if (spanStep % 2 == 0) MeasureRepeatMode.TWO_BAR_FIRST else MeasureRepeatMode.TWO_BAR_SECOND
                spanStep++
                i++
            } else if (activeSpan == 1) {
                modes[i] = MeasureRepeatMode.ONE_BAR
                spanStep++
                i++
            } else if (ireal) {
                val nextRaw = rawList.getOrNull(i + 1)
                val canTwoBar = i >= 2 && nextRaw != null &&
                    m.timeSignatureChange == null &&
                    nextRaw.measure.timeSignatureChange == null &&
                    nextRaw.endingStart == null &&
                    nextRaw.measure.rehearsalMark == null &&
                    (m.chords.isNotEmpty() || nextRaw.measure.chords.isNotEmpty()) &&
                    chordsMatchOrBothEmpty(m.chords, rawList[i - 2].measure.chords) &&
                    chordsMatchOrBothEmpty(nextRaw.measure.chords, rawList[i - 1].measure.chords)

                if (canTwoBar) {
                    modes[i] = MeasureRepeatMode.TWO_BAR_FIRST
                    modes[i + 1] = MeasureRepeatMode.TWO_BAR_SECOND
                    i += 2
                } else {
                    val canOneBar = i >= 1 &&
                        m.chords.isNotEmpty() &&
                        m.timeSignatureChange == null &&
                        m.rehearsalMark == null &&
                        !m.repeatStart &&
                        !m.doubleBarStart &&
                        chordsMatch(m.chords, rawList[i - 1].measure.chords)
                    if (canOneBar) modes[i] = MeasureRepeatMode.ONE_BAR
                    i++
                }
            } else {
                if (m.chords.isEmpty()) modes[i] = MeasureRepeatMode.ONE_BAR
                i++
            }
        }
        return modes
    }

    private fun resolveEndingSpans(rawList: List<RawMeasureData>): List<Pair<String?, EndingSpanRole>> {
        val result = MutableList<Pair<String?, EndingSpanRole>>(rawList.size) { null to EndingSpanRole.NONE }
        var i = 0
        while (i < rawList.size) {
            val startNum = rawList[i].endingStart
            if (startNum == null) {
                i++
                continue
            }

            val startMeasure = rawList[i].measure
            val endIdx: Int = if (startMeasure.repeatEnd || startMeasure.finalBarEnd || startMeasure.doubleBarEnd) {
                i
            } else {
                var foundEnd: Int? = null
                val maxLookAhead = (i + 3).coerceAtMost(rawList.lastIndex)
                for (j in (i + 1)..maxLookAhead) {
                    val r = rawList[j]
                    val mj = r.measure
                    if (r.endingStart != null || mj.rehearsalMark != null || mj.doubleBarStart || mj.repeatStart) {
                        if (!rawList[i].endingStop) foundEnd = j - 1
                        break
                    }
                    if (r.endingStop || mj.repeatEnd || mj.finalBarEnd || mj.doubleBarEnd) {
                        foundEnd = j
                        break
                    }
                }
                foundEnd ?: i
            }

            if (endIdx <= i) {
                result[i] = startNum to EndingSpanRole.SINGLE
                i++
            } else {
                for (k in i..endIdx) {
                    val role = when (k) {
                        i -> EndingSpanRole.START
                        endIdx -> EndingSpanRole.STOP
                        else -> EndingSpanRole.MIDDLE
                    }
                    result[k] = startNum to role
                }
                i = endIdx + 1
            }
        }
        return result
    }

    private fun chordsMatch(a: List<TimedChord>, b: List<TimedChord>): Boolean {
        if (a.isEmpty() || a.size != b.size) return false
        return a.indices.all { idx -> a[idx].chord == b[idx].chord }
    }

    private fun chordsMatchOrBothEmpty(a: List<TimedChord>, b: List<TimedChord>): Boolean {
        if (a.size != b.size) return false
        return a.indices.all { idx -> a[idx].chord == b[idx].chord }
    }

    private fun parseMeasure(
        parser: XmlPullParser,
        measureNumber: Int,
        isFirstMeasure: Boolean,
        onAttributes: (Int?, Int?, Boolean?, Int?, Int?) -> Unit,
        onMeta: (String?, Int?, String?, Boolean?) -> Unit,
        currentDivisions: () -> Int,
        lastKnownTime: Pair<Int, Int>?
    ): RawMeasureData {
        var currentTicks = 0
        val chords = mutableListOf<TimedChord>()
        val extraTexts = mutableListOf<String>()
        val bottomTexts = mutableListOf<String>()
        var repeatCountText: String? = null
        var rehearsal: String? = null
        var hasSegno = false
        var hasCoda = false
        var repeatStartCount = 0
        var repeatStop = false
        var startsNewLine = false
        var repeatStart = false
        var repeatEnd = false
        var doubleBarStart = false
        var doubleBarEnd = false
        var finalBarEnd = false
        var endingStart: String? = null
        var endingStop = false
        var timeChange: Pair<Int, Int>? = null

        while (!(parser.eventType == XmlPullParser.END_TAG && parser.name == "measure")) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "print" -> if (parser.getAttributeValue(null, "new-system") == "yes") startsNewLine = true
                    "sound" -> parser.getAttributeValue(null, "tempo")?.toFloatOrNull()?.toInt()?.let {
                        onMeta(null, it, "quarter", false)
                    }
                    "attributes" -> {
                        val attr = MusicXmlTagReaders.readAttributes(parser)
                        onAttributes(attr.divisions, attr.fifths, attr.isMinor, attr.beats, attr.beatType)
                        if (attr.repeatStartCount > 0) repeatStartCount = attr.repeatStartCount
                        if (attr.repeatStop) repeatStop = true
                        if (attr.beats != null && attr.beatType != null) {
                            val newTime = attr.beats to attr.beatType
                            if (isFirstMeasure || newTime != lastKnownTime) timeChange = newTime
                        }
                    }
                    "direction" -> {
                        val dir = MusicXmlTagReaders.readDirection(parser)
                        if (!dir.rehearsal.isNullOrBlank()) rehearsal = dir.rehearsal
                        if (dir.tempo != null) onMeta(null, dir.tempo, dir.beatUnit, dir.beatDot)
                        if (dir.hasSegno) hasSegno = true
                        if (dir.hasCoda) hasCoda = true
                        if (!dir.words.isNullOrBlank()) {
                            val inlineTempo = MusicXmlTagReaders.extractTempoInfoFromWords(dir.words)
                            if (inlineTempo != null) onMeta(null, inlineTempo.first, inlineTempo.second, inlineTempo.third)
                            when {
                                isFirstMeasure && !MusicXmlTagReaders.isNavOrRepeatWord(dir.words) ->
                                    onMeta(dir.words.removeSurrounding("(", ")"), inlineTempo?.first, inlineTempo?.second, inlineTempo?.third)
                                MusicXmlTagReaders.isRepeatCountWord(dir.words) ->
                                    repeatCountText = dir.words.trim()
                                MusicXmlTagReaders.isBottomNavWord(dir.words) ->
                                    bottomTexts.add(dir.words)
                                else ->
                                    extraTexts.add(dir.words)
                            }
                        }
                    }
                    "barline" -> {
                        val loc = parser.getAttributeValue(null, "location") ?: "right"
                        val info = MusicXmlTagReaders.readBarline(parser)
                        if (info.repeatDir == "forward") repeatStart = true
                        if (info.repeatDir == "backward") repeatEnd = true
                        if (loc == "left" && info.barStyle == "light-light") doubleBarStart = true
                        if (loc == "right") {
                            if (info.barStyle == "light-light") doubleBarEnd = true
                            if (info.barStyle == "light-heavy") finalBarEnd = true
                        }
                        if (!info.endingStart.isNullOrBlank()) endingStart = info.endingStart
                        if (info.endingStop) endingStop = true
                    }
                    "harmony" -> {
                        val (chord, offsetTicks) = MusicXmlTagReaders.readHarmony(parser)
                        if (chord != null) {
                            val div = currentDivisions().coerceAtLeast(1)
                            val beatPos = ((currentTicks + offsetTicks).toFloat() / div) + 1f
                            chords.add(TimedChord(beatPosition = beatPos.coerceAtLeast(1f), chord = chord))
                        }
                    }
                    "note" -> currentTicks += MusicXmlTagReaders.readNoteDuration(parser)
                    "forward" -> currentTicks += MusicXmlTagReaders.readDurationTag(parser, "forward")
                    "backup" -> currentTicks = (currentTicks - MusicXmlTagReaders.readDurationTag(parser, "backup")).coerceAtLeast(0)
                }
            }
            parser.next()
        }

        val measure = ParsedMeasure(
            number = measureNumber,
            chords = chords,
            rehearsalMark = rehearsal,
            hasSegno = hasSegno,
            hasCoda = hasCoda,
            bottomText = bottomTexts.distinct().joinToString(" ").ifBlank { null },
            repeatCountText = repeatCountText,
            staffText = extraTexts.distinct().joinToString(" ").ifBlank { null },
            startsNewLine = startsNewLine,
            repeatStart = repeatStart,
            repeatEnd = repeatEnd,
            doubleBarStart = doubleBarStart,
            doubleBarEnd = doubleBarEnd,
            finalBarEnd = finalBarEnd,
            timeSignatureChange = timeChange
        )
        return RawMeasureData(
            measure = measure,
            repeatStartCount = repeatStartCount,
            repeatStop = repeatStop,
            endingStart = endingStart,
            endingStop = endingStop
        )
    }
}
