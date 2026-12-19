package com.tuapp.chords.parser

import java.io.ByteArrayOutputStream

data class IRealHtmlBundle(
    val playlistName: String?,
    val songs: List<Pair<ParsedSong, String>>
)

object IRealHtmlParser {

    private val hrefRegex = Regex("""href\s*=\s*["']((?:irealb|irealbook)://[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val rawUriRegex = Regex("""((?:irealb|irealbook)://[^\s"'<>]+)""", RegexOption.IGNORE_CASE)
    private val htmlTitleRegex = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private val keyFifthsMap = mapOf(
        "C" to 0, "G" to 1, "D" to 2, "A" to 3, "E" to 4, "B" to 5, "F#" to 6, "Gb" to -6,
        "F" to -1, "Bb" to -2, "Eb" to -3, "Ab" to -4, "Db" to -5,
        "A-" to 0, "E-" to 1, "B-" to 2, "F#-" to 3, "C#-" to 4, "G#-" to 5,
        "D-" to -1, "G-" to -2, "C-" to -3, "F-" to -4, "Bb-" to -5, "Eb-" to -6,
        "Am" to 0, "Em" to 1, "Bm" to 2, "F#m" to 3, "C#m" to 4, "G#m" to 5,
        "Dm" to -1, "Gm" to -2, "Cm" to -3, "Fm" to -4, "Bbm" to -5, "Ebm" to -6
    )

    fun parseHtmlBytes(rawBytes: ByteArray, fileName: String): IRealHtmlBundle {
        val text = rawBytes.decodeToString()
        val fallbackName = fileName.substringBeforeLast(".").ifBlank { "iReal Import" }
        val pageTitle = htmlTitleRegex.find(text)?.groupValues?.get(1)
            ?.let(::unescapeHtml)?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("iReal Pro", ignoreCase = true) && !it.equals("iReal Book", ignoreCase = true) }

        val links = hrefRegex.findAll(text).map { unescapeHtml(it.groupValues[1]) }.toList()
            .ifEmpty { rawUriRegex.findAll(text).map { unescapeHtml(it.groupValues[1]) }.toList() }

        var detectedPlaylistName: String? = pageTitle
        val xmlSongs = mutableListOf<Pair<ParsedSong, String>>()

        for (rawLink in links) {
            val isLegacy = rawLink.startsWith("irealbook://", ignoreCase = true)
            val payload = rawLink.substringAfter("://")
            val chunks = payload.split("===")
            for (chunk in chunks) {
                val decoded = percentDecode(chunk)
                val fields = decoded.split("=")
                if (fields.size < 6) {
                    val candidate = decoded.trim()
                    if (candidate.isNotBlank() && detectedPlaylistName == null && !candidate.startsWith("1r34LbKcu7")) {
                        detectedPlaylistName = candidate
                    }
                    continue
                }
                val xml = convertSongFieldsToMusicXml(fields, isLegacy) ?: continue
                val parsed = MusicXmlParser.parseFromBytes(xml.toByteArray(Charsets.UTF_8), "${fields[0]}.musicxml").first
                xmlSongs.add(parsed to xml)
            }
        }

        return IRealHtmlBundle(
            playlistName = detectedPlaylistName ?: fallbackName,
            songs = xmlSongs
        )
    }

    private fun convertSongFieldsToMusicXml(fields: List<String>, isLegacy: Boolean): String? {
        val title = fields.getOrNull(0)?.trim()?.ifBlank { "Sin título" } ?: return null
        val composer = fields.getOrNull(1)?.trim().orEmpty()

        val style: String
        val keyRaw: String
        val rawProgression: String
        val bpm: Int?

        if (isLegacy || (fields.size >= 6 && fields.getOrNull(2)?.isNotBlank() == true && !fields.getOrNull(6).orEmpty().startsWith("1r34LbKcu7"))) {
            style = fields.getOrNull(2)?.trim().orEmpty()
            keyRaw = fields.getOrNull(3)?.trim().orEmpty()
            rawProgression = fields.getOrNull(5).orEmpty()
            bpm = fields.getOrNull(7)?.trim()?.toIntOrNull()?.takeIf { it in 30..320 }
        } else {
            val catStyle = fields.getOrNull(3)?.trim().orEmpty()
            val grooveStyle = fields.getOrNull(7)?.trim().orEmpty()
            style = catStyle.ifBlank { grooveStyle }
            keyRaw = fields.getOrNull(4)?.trim().orEmpty()
            val progField = fields.getOrNull(6).orEmpty()
            rawProgression = if (progField.startsWith("1r34LbKcu7")) {
                unobfuscate(progField.removePrefix("1r34LbKcu7"))
            } else {
                progField
            }
            bpm = fields.getOrNull(8)?.trim()?.toIntOrNull()?.takeIf { it in 30..320 }
        }

        if (rawProgression.isBlank()) return null

        val isMinor = keyRaw.endsWith("-") || keyRaw.endsWith("m")
        val fifths = keyFifthsMap[keyRaw] ?: keyFifthsMap[keyRaw.replace("m", "-")] ?: 0
        val measures = parseProgressionToBars(rawProgression)
        if (measures.isEmpty()) return null

        return buildMusicXml(title, composer, style, fifths, isMinor, bpm, measures)
    }

    private fun unobfuscate(s: String): String {
        if (s.length < 50) return s
        val out = StringBuilder(s.length)
        var i = 0
        while (i + 50 <= s.length) {
            val block = s.substring(i, i + 50).toCharArray()
            val copy = block.copyOf()
            for (k in 0..4) {
                block[k] = copy[49 - k]
                block[45 + k] = copy[4 - k]
            }
            for (k in 0..13) {
                block[10 + k] = copy[39 - k]
                block[26 + k] = copy[23 - k]
            }
            out.append(block)
            i += 50
        }
        if (i < s.length) out.append(s.substring(i))
        return out.toString()
    }

    private data class IRealBar(
        var tokens: MutableList<String> = mutableListOf(),
        var repeatStart: Boolean = false,
        var repeatEnd: Boolean = false,
        var doubleBarStart: Boolean = false,
        var doubleBarEnd: Boolean = false,
        var finalBarEnd: Boolean = false,
        var newSystem: Boolean = false,
        var timeSig: Pair<Int, Int>? = null,
        var rehearsal: String? = null,
        var ending: String? = null,
        var hasSegno: Boolean = false,
        var hasCoda: Boolean = false,
        var words: MutableList<String> = mutableListOf(),
        var repeatOne: Boolean = false,
        var repeatTwo: Boolean = false,
        var chords: MutableList<String> = mutableListOf()
    )

    private fun parseProgressionToBars(raw: String): List<IRealBar> {
        val norm = raw.replace("LZ", "|")
        val bars = mutableListOf<IRealBar>()
        var cur = IRealBar()
        var hasOpenContent = false

        fun flushCurIfNeeded(force: Boolean = false) {
            if (hasOpenContent || force) {
                bars.add(cur)
                cur = IRealBar()
                hasOpenContent = false
            }
        }

        val tokenBuf = StringBuilder()
        fun flushToken() {
            if (tokenBuf.isNotEmpty()) {
                val tok = tokenBuf.toString().trim()
                tokenBuf.clear()
                if (tok.isNotEmpty()) {
                    cur.tokens.add(tok)
                    hasOpenContent = true
                }
            }
        }

        var i = 0
        while (i < norm.length) {
            val ch = norm[i]
            when {
                ch == '<' -> {
                    flushToken()
                    val end = norm.indexOf('>', i + 1)
                    if (end != -1) {
                        val txt = norm.substring(i + 1, end).trim()
                        if (txt.isNotEmpty()) {
                            cur.words.add(txt)
                            hasOpenContent = true
                        }
                        i = end
                    }
                }
                ch == '|' -> {
                    flushToken()
                    flushCurIfNeeded(force = false)
                }
                ch == '{' -> {
                    flushToken()
                    flushCurIfNeeded(force = false)
                    cur.repeatStart = true
                    hasOpenContent = true
                }
                ch == '[' -> {
                    flushToken()
                    flushCurIfNeeded(force = false)
                    cur.doubleBarStart = true
                    hasOpenContent = true
                }
                ch == '}' -> {
                    flushToken()
                    cur.repeatEnd = true
                    flushCurIfNeeded(force = true)
                }
                ch == ']' -> {
                    flushToken()
                    cur.doubleBarEnd = true
                    flushCurIfNeeded(force = true)
                }
                ch == 'Z' -> {
                    flushToken()
                    cur.finalBarEnd = true
                    flushCurIfNeeded(force = true)
                }
                ch == 'Y' -> {
                    flushToken()
                    cur.newSystem = true
                }
                ch == ' ' -> flushToken()
                else -> tokenBuf.append(ch)
            }
            i++
        }
        flushToken()
        if (hasOpenContent) bars.add(cur)

        val result = mutableListOf<IRealBar>()
        for (bar in bars) {
            extractBarDirectives(bar)
            val meaningful = bar.chords.isNotEmpty() || bar.repeatOne || bar.repeatTwo ||
                bar.repeatStart || bar.repeatEnd || bar.doubleBarStart || bar.doubleBarEnd ||
                bar.finalBarEnd || bar.ending != null || bar.rehearsal != null
            if (meaningful) result.add(bar)
        }
        return result
    }

    private fun extractBarDirectives(bar: IRealBar) {
        val rawJoined = bar.tokens.joinToString(" ")
        var idx = 0
        while (idx < rawJoined.length) {
            val c = rawJoined[idx]
            when {
                c == ' ' || c == 'X' || c == 'y' || c == 'l' || c == 's' || c == 'U' || c == 'K' || c == 'W' || c == 'f' -> idx++
                c == '*' && idx + 1 < rawJoined.length -> {
                    bar.rehearsal = rawJoined[idx + 1].toString()
                    idx += 2
                }
                c == 'T' && idx + 2 < rawJoined.length -> {
                    val d1 = rawJoined[idx + 1]
                    val d2 = rawJoined[idx + 2]
                    if (d1 == '1' && d2 == '2') {
                        bar.timeSig = 12 to 8
                        idx += 3
                    } else if (d1.isDigit() && d2.isDigit()) {
                        bar.timeSig = d1.digitToInt() to d2.digitToInt()
                        idx += 3
                    } else {
                        idx++
                    }
                }
                c == 'N' && idx + 1 < rawJoined.length && rawJoined[idx + 1].isDigit() -> {
                    bar.ending = rawJoined[idx + 1].toString()
                    idx += 2
                }
                c == 'S' -> {
                    bar.hasSegno = true
                    idx++
                }
                c == 'Q' -> {
                    bar.hasCoda = true
                    idx++
                }
                c == 'x' -> {
                    bar.repeatOne = true
                    idx++
                }
                c == 'r' -> {
                    bar.repeatTwo = true
                    idx++
                }
                c == 'p' -> {
                    bar.chords.add("/")
                    idx++
                }
                c == 'n' -> {
                    bar.chords.add("N.C.")
                    idx++
                }
                c == '(' -> {
                    val close = rawJoined.indexOf(')', idx + 1)
                    idx = if (close != -1) close + 1 else idx + 1
                }
                c in 'A'..'G' -> {
                    val sb = StringBuilder()
                    sb.append(c)
                    idx++
                    while (idx < rawJoined.length) {
                        val nc = rawJoined[idx]
                        if (nc == ' ' || nc == 'X' || nc == 'y' || nc == 'l' || nc == 's' ||
                            nc == 'U' || nc == 'K' || nc == 'W' || nc == 'Q' || nc == 'S' ||
                            nc == '*' || nc == 'N' || nc == 'T' || nc == 'p' || nc == 'n' ||
                            nc == 'x' || nc == 'r' || nc == '(' || nc == 'f'
                        ) break
                        if (nc in 'A'..'G' && sb.lastOrNull() != '/') break
                        sb.append(nc)
                        idx++
                    }
                    bar.chords.add(sb.toString())
                }
                else -> idx++
            }
        }
    }

    private fun buildMusicXml(
        title: String,
        composer: String,
        style: String,
        fifths: Int,
        isMinor: Boolean,
        bpm: Int?,
        bars: List<IRealBar>
    ): String {
        val sb = StringBuilder()
        val div = 768
        var curBeats = 4
        var curBeatType = 4
        var lastRealChords: List<String> = emptyList()
        val resolvedBarChords = MutableList<List<String>>(bars.size) { emptyList() }

        for (i in bars.indices) {
            val b = bars[i]
            b.timeSig?.let { curBeats = it.first; curBeatType = it.second }
            when {
                b.repeatOne -> resolvedBarChords[i] = lastRealChords
                b.repeatTwo && i >= 2 -> {
                    resolvedBarChords[i] = resolvedBarChords[i - 2]
                    if (i + 1 < bars.size && bars[i + 1].chords.isEmpty() && !bars[i + 1].repeatOne && !bars[i + 1].repeatTwo) {
                        resolvedBarChords[i + 1] = resolvedBarChords[i - 1]
                    }
                }
                else -> {
                    val out = mutableListOf<String>()
                    for (rawCh in b.chords) {
                        when (rawCh) {
                            "N.C." -> {}
                            "/" -> out.lastOrNull()?.let { out.add(it) } ?: lastRealChords.lastOrNull()?.let { out.add(it) }
                            else -> out.add(rawCh)
                        }
                    }
                    resolvedBarChords[i] = out
                    if (out.isNotEmpty()) lastRealChords = out
                }
            }
        }

        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<score-partwise version="3.1">""").append('\n')
        sb.append("""  <work><work-title>${escapeXml(title)}</work-title></work>""").append('\n')
        sb.append("""  <identification>""").append('\n')
        if (composer.isNotBlank()) sb.append("""    <creator type="composer">${escapeXml(composer)}</creator>""").append('\n')
        if (style.isNotBlank()) sb.append("""    <creator type="lyricist">${escapeXml(style)}</creator>""").append('\n')
        sb.append("""    <encoding><software>iReal Pro</software></encoding>""").append('\n')
        sb.append("""  </identification>""").append('\n')
        sb.append("""  <part-list><score-part id="P1"><part-name>Lead sheet</part-name></score-part></part-list>""").append('\n')
        sb.append("""  <part id="P1">""").append('\n')

        curBeats = 4
        curBeatType = 4
        bars.forEachIndexed { idx, b ->
            val mNum = idx + 1
            sb.append("""    <measure number="$mNum">""").append('\n')
            if (b.newSystem && idx > 0) sb.append("""      <print new-system="yes"/>""").append('\n')

            val barTs = b.timeSig
            if (barTs != null) {
                curBeats = barTs.first
                curBeatType = barTs.second
            }

            sb.append("""      <attributes>""").append('\n')
            if (idx == 0) {
                sb.append("""        <divisions>$div</divisions>""").append('\n')
                sb.append("""        <key><fifths>$fifths</fifths><mode>${if (isMinor) "minor" else "major"}</mode></key>""").append('\n')
            }
            if (idx == 0 || barTs != null) {
                sb.append("""        <time><beats>$curBeats</beats><beat-type>$curBeatType</beat-type></time>""").append('\n')
            }
            if (b.repeatOne) sb.append("""        <measure-repeat type="start">1</measure-repeat>""").append('\n')
            else if (b.repeatTwo) sb.append("""        <measure-repeat type="start">2</measure-repeat>""").append('\n')
            sb.append("""      </attributes>""").append('\n')

            if (idx == 0 && bpm != null) {
                sb.append("""      <direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>$bpm</per-minute></metronome></direction-type><sound tempo="$bpm"/></direction>""").append('\n')
            }
            if (b.rehearsal != null) {
                sb.append("""      <direction placement="above"><direction-type><rehearsal>${escapeXml(b.rehearsal!!)}</rehearsal></direction-type></direction>""").append('\n')
            }
            if (b.hasSegno) sb.append("""      <direction placement="above"><direction-type><segno/></direction-type></direction>""").append('\n')
            if (b.hasCoda) sb.append("""      <direction placement="above"><direction-type><coda/></direction-type></direction>""").append('\n')
            for (w in b.words) {
                sb.append("""      <direction placement="above"><direction-type><words>${escapeXml(w)}</words></direction-type></direction>""").append('\n')
            }

            if (b.repeatStart || b.doubleBarStart || b.ending != null) {
                sb.append("""      <barline location="left">""").append('\n')
                if (b.repeatStart) sb.append("""        <bar-style>heavy-light</bar-style><repeat direction="forward"/>""").append('\n')
                else if (b.doubleBarStart) sb.append("""        <bar-style>light-light</bar-style>""").append('\n')
                if (b.ending != null) sb.append("""        <ending type="start" number="${escapeXml(b.ending!!)}">${escapeXml(b.ending!!)}.</ending>""").append('\n')
                sb.append("""      </barline>""").append('\n')
            }

            if (b.repeatEnd || b.doubleBarEnd || b.finalBarEnd) {
                sb.append("""      <barline location="right">""").append('\n')
                when {
                    b.repeatEnd -> sb.append("""        <bar-style>light-heavy</bar-style><repeat direction="backward"/>""").append('\n')
                    b.finalBarEnd -> sb.append("""        <bar-style>light-heavy</bar-style>""").append('\n')
                    b.doubleBarEnd -> sb.append("""        <bar-style>light-light</bar-style>""").append('\n')
                }
                sb.append("""      </barline>""").append('\n')
            }

            val totalTicks = (curBeats * div * 4) / curBeatType.coerceAtLeast(1)
            val chords = resolvedBarChords[idx]
            if (chords.isEmpty()) {
                sb.append("""      <note><rest/><duration>$totalTicks</duration></note>""").append('\n')
            } else {
                val baseDur = totalTicks / chords.size
                var rem = totalTicks - baseDur * chords.size
                for (chStr in chords) {
                    val dur = baseDur + if (rem > 0) { rem--; 1 } else 0
                    val harmonyXml = chordStringToHarmonyXml(chStr)
                    if (harmonyXml != null) sb.append(harmonyXml)
                    sb.append("""      <note><rest/><duration>$dur</duration></note>""").append('\n')
                }
            }
            sb.append("""    </measure>""").append('\n')
        }

        sb.append("""  </part>""").append('\n')
        sb.append("""</score-partwise>""").append('\n')
        return sb.toString()
    }

    private fun chordStringToHarmonyXml(raw: String): String? {
        val parts = raw.split("/", limit = 2)
        val main = parts[0]
        val bass = parts.getOrNull(1)
        val rootMatch = Regex("^([A-G])([#b]?)(.*)$").find(main) ?: return null
        val rootStep = rootMatch.groupValues[1]
        val rootAlter = when (rootMatch.groupValues[2]) {
            "#" -> 1; "b" -> -1; else -> 0
        }
        val rawQual = rootMatch.groupValues[3]
        val qualNorm = normalizeIRealQuality(rawQual)

        val sb = StringBuilder()
        sb.append("""      <harmony print-frame="no">""").append('\n')
        sb.append("""        <root><root-step>$rootStep</root-step>""")
        if (rootAlter != 0) sb.append("""<root-alter>$rootAlter</root-alter>""")
        sb.append("""</root>""").append('\n')
        sb.append("""        <kind text="${escapeXml(qualNorm)}">other</kind>""").append('\n')

        if (!bass.isNullOrBlank()) {
            val bMatch = Regex("^([A-G])([#b]?)$").find(bass.trim())
            if (bMatch != null) {
                val bStep = bMatch.groupValues[1]
                val bAlter = when (bMatch.groupValues[2]) {
                    "#" -> 1; "b" -> -1; else -> 0
                }
                sb.append("""        <bass><bass-step>$bStep</bass-step>""")
                if (bAlter != 0) sb.append("""<bass-alter>$bAlter</bass-alter>""")
                sb.append("""</bass>""").append('\n')
            }
        }
        sb.append("""      </harmony>""").append('\n')
        return sb.toString()
    }

    private fun normalizeIRealQuality(q: String): String = when (q) {
        "^", "^7" -> "Δ"
        "^9" -> "Δ9"
        "^13" -> "Δ13"
        "h", "h7" -> "ø"
        "o" -> "o"
        "o7" -> "o7"
        "sus" -> "sus4"
        else -> q.replace("^", "Δ").replace("h", "ø")
    }

    private fun percentDecode(input: String): String {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '%' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    out.write(hex)
                    i += 3
                    continue
                }
            }
            out.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    private fun unescapeHtml(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
