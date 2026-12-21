package com.tuapp.chords.parser

import java.io.ByteArrayOutputStream

data class IRealHtmlBundle(val playlistName: String?, val songs: List<Pair<ParsedSong, String>>)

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
        val pageTitle = htmlTitleRegex.find(text)?.groupValues?.get(1)?.let(::unescapeHtml)?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("iReal Pro", true) && !it.equals("iReal Book", true) }
        val links = hrefRegex.findAll(text).map { unescapeHtml(it.groupValues[1]) }.toList()
            .ifEmpty { rawUriRegex.findAll(text).map { unescapeHtml(it.groupValues[1]) }.toList() }

        var detectedPlaylistName: String? = pageTitle
        val xmlSongs = mutableListOf<Pair<ParsedSong, String>>()
        for (rawLink in links) {
            val isLegacy = rawLink.startsWith("irealbook://", true)
            for (chunk in rawLink.substringAfter("://").split("===")) {
                val decoded = percentDecode(chunk)
                val fields = decoded.split("=")
                if (fields.size < 6) {
                    val cand = decoded.trim()
                    if (cand.isNotBlank() && detectedPlaylistName == null && !cand.startsWith("1r34LbKcu7")) detectedPlaylistName = cand
                    continue
                }
                val xml = convertSongFieldsToMusicXml(fields, isLegacy) ?: continue
                val parsed = MusicXmlParser.parseFromBytes(xml.toByteArray(Charsets.UTF_8), "${fields[0]}.musicxml").first
                xmlSongs.add(parsed to xml)
            }
        }
        return IRealHtmlBundle(detectedPlaylistName ?: fallbackName, xmlSongs)
    }

    private fun convertSongFieldsToMusicXml(fields: List<String>, isLegacy: Boolean): String? {
        val title = fields.getOrNull(0)?.trim()?.ifBlank { "Sin título" } ?: return null
        val composer = fields.getOrNull(1)?.trim().orEmpty()
        val style: String; val keyRaw: String; val rawProg: String; val bpm: Int?
        if (isLegacy || (fields.size >= 6 && !fields.getOrNull(2).isNullOrBlank() && !fields.getOrNull(6).orEmpty().startsWith("1r34LbKcu7"))) {
            style = fields.getOrNull(2)?.trim().orEmpty()
            keyRaw = fields.getOrNull(3)?.trim().orEmpty()
            rawProg = fields.getOrNull(5).orEmpty()
            bpm = fields.getOrNull(7)?.trim()?.toIntOrNull()?.takeIf { it in 30..320 }
        } else {
            style = fields.getOrNull(3)?.trim().orEmpty().ifBlank { fields.getOrNull(7)?.trim().orEmpty() }
            keyRaw = fields.getOrNull(4)?.trim().orEmpty()
            val prog = fields.getOrNull(6).orEmpty()
            rawProg = if (prog.startsWith("1r34LbKcu7")) unobfuscate(prog.removePrefix("1r34LbKcu7")) else prog
            bpm = fields.getOrNull(8)?.trim()?.toIntOrNull()?.takeIf { it in 30..320 }
        }
        if (rawProg.isBlank()) return null
        val isMinor = keyRaw.endsWith("-") || keyRaw.endsWith("m")
        val fifths = keyFifthsMap[keyRaw] ?: keyFifthsMap[keyRaw.replace("m", "-")] ?: 0
        val bars = parseProgressionToBars(rawProg)
        if (bars.isEmpty()) return null
        return buildMusicXml(title, composer, style, fifths, isMinor, bpm, bars)
    }

    private fun unobfuscate(s: String): String {
        if (s.length < 50) return s
        val out = StringBuilder(s.length)
        var i = 0
        while (i + 50 <= s.length) {
            val block = s.substring(i, i + 50).toCharArray()
            val copy = block.copyOf()
            for (k in 0..4) { block[k] = copy[49 - k]; block[45 + k] = copy[4 - k] }
            for (k in 0..13) { block[10 + k] = copy[39 - k]; block[26 + k] = copy[23 - k] }
            out.append(block); i += 50
        }
        if (i < s.length) out.append(s.substring(i))
        return out.toString()
    }

    private data class IRealBar(
        val tokens: MutableList<String> = mutableListOf(),
        var repeatStart: Boolean = false, var repeatEnd: Boolean = false,
        var doubleBarStart: Boolean = false, var doubleBarEnd: Boolean = false,
        var finalBarEnd: Boolean = false, var newSystem: Boolean = false,
        var timeSig: Pair<Int, Int>? = null, var rehearsal: String? = null,
        var ending: String? = null, var hasSegno: Boolean = false, var hasCoda: Boolean = false,
        val words: MutableList<String> = mutableListOf(),
        var repeatOne: Boolean = false, var repeatTwo: Boolean = false,
        val chords: MutableList<String> = mutableListOf()
    )

    private fun parseProgressionToBars(raw: String): List<IRealBar> {
        val norm = raw.replace("XyQ", "   ").replace("Kcl", "| x ").replace("LZ", "|")
        val bars = mutableListOf<IRealBar>()
        var cur = IRealBar(); var hasOpen = false
        val tokBuf = StringBuilder()
        fun flushTok() {
            if (tokBuf.isNotEmpty()) {
                val t = tokBuf.toString().trim(); tokBuf.clear()
                if (t.isNotEmpty()) { cur.tokens.add(t); hasOpen = true }
            }
        }
        fun flushBar(force: Boolean = false) {
            if (hasOpen || force) { bars.add(cur); cur = IRealBar(); hasOpen = false }
        }
        var i = 0
        while (i < norm.length) {
            when (val ch = norm[i]) {
                '<' -> {
                    flushTok(); val end = norm.indexOf('>', i + 1)
                    if (end != -1) {
                        val txt = norm.substring(i + 1, end).trim()
                        if (txt.isNotEmpty()) { cur.words.add(txt); hasOpen = true }
                        i = end
                    }
                }
                '|' -> { flushTok(); flushBar(false) }
                '{' -> { flushTok(); flushBar(false); cur.repeatStart = true; hasOpen = true }
                '[' -> { flushTok(); flushBar(false); cur.doubleBarStart = true; hasOpen = true }
                '}' -> { flushTok(); cur.repeatEnd = true; flushBar(true) }
                ']' -> { flushTok(); cur.doubleBarEnd = true; flushBar(true) }
                'Z' -> { flushTok(); cur.finalBarEnd = true; flushBar(true) }
                'Y' -> { flushTok(); cur.newSystem = true }
                ' ' -> flushTok()
                else -> tokBuf.append(ch)
            }
            i++
        }
        flushTok(); if (hasOpen) bars.add(cur)
        return bars.filter { b ->
            extractBarDirectives(b)
            b.chords.isNotEmpty() || b.repeatOne || b.repeatTwo || b.repeatStart || b.repeatEnd ||
                b.doubleBarStart || b.doubleBarEnd || b.finalBarEnd || b.ending != null || b.rehearsal != null
        }
    }

    private fun extractBarDirectives(bar: IRealBar) {
        val s = bar.tokens.joinToString(" ")
        var idx = 0
        while (idx < s.length) {
            val c = s[idx]
            when {
                c == ' ' || c == ',' || c == 'X' || c == 'y' || c == 'l' || c == 's' ||
                    c == 'U' || c == 'K' || c == 'W' || c == 'f' -> idx++
                c == '*' && idx + 1 < s.length -> { bar.rehearsal = s[idx + 1].toString(); idx += 2 }
                c == 'T' && idx + 2 < s.length -> {
                    val d1 = s[idx + 1]; val d2 = s[idx + 2]
                    when {
                        d1 == '1' && d2 == '2' -> { bar.timeSig = 12 to 8; idx += 3 }
                        d1.isDigit() && d2.isDigit() -> { bar.timeSig = d1.digitToInt() to d2.digitToInt(); idx += 3 }
                        else -> idx++
                    }
                }
                c == 'N' && idx + 1 < s.length && s[idx + 1].isDigit() -> { bar.ending = s[idx + 1].toString(); idx += 2 }
                c == 'S' -> { bar.hasSegno = true; idx++ }
                c == 'Q' -> { bar.hasCoda = true; idx++ }
                c == 'x' -> { bar.repeatOne = true; idx++ }
                c == 'r' -> { bar.repeatTwo = true; idx++ }
                c == 'p' -> { bar.chords.add("/"); idx++ }
                c == 'n' -> { bar.chords.add("N.C."); idx++ }
                c == '(' -> { val close = s.indexOf(')', idx + 1); idx = if (close != -1) close + 1 else idx + 1 }
                c in 'A'..'G' -> {
                    val sb = StringBuilder().append(c); idx++
                    while (idx < s.length) {
                        val nc = s[idx]
                        if (nc in " ,XyUKWQS*NTpxr(f") break
                        if (nc in 'A'..'G' && sb.lastOrNull() != '/') break
                        sb.append(nc); idx++
                    }
                    bar.chords.add(sb.toString())
                }
                else -> idx++
            }
        }
    }

    private fun buildMusicXml(
        title: String, composer: String, style: String, fifths: Int, isMinor: Boolean, bpm: Int?, bars: List<IRealBar>
    ): String {
        val sb = StringBuilder(); val div = 768
        var curBeats = 4; var curBeatType = 4
        var lastReal: List<String> = emptyList()
        val resolved = MutableList<List<String>>(bars.size) { emptyList() }
        for (i in bars.indices) {
            val b = bars[i]
            when {
                b.repeatOne -> resolved[i] = lastReal
                b.repeatTwo && i >= 2 -> {
                    resolved[i] = resolved[i - 2]
                    if (i + 1 < bars.size && bars[i + 1].chords.isEmpty() && !bars[i + 1].repeatOne && !bars[i + 1].repeatTwo) {
                        resolved[i + 1] = resolved[i - 1]
                    }
                }
                else -> {
                    val out = mutableListOf<String>()
                    for (rawCh in b.chords) {
                        when (rawCh) {
                            "N.C." -> {}
                            "/" -> (out.lastOrNull() ?: lastReal.lastOrNull())?.let { out.add(it) }
                            else -> out.add(rawCh)
                        }
                    }
                    resolved[i] = out; if (out.isNotEmpty()) lastReal = out
                }
            }
        }

        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<score-partwise version="3.1">""")
        sb.appendLine("""  <work><work-title>${escapeXml(title)}</work-title></work>""")
        sb.appendLine("""  <identification>""")
        if (composer.isNotBlank()) sb.appendLine("""    <creator type="composer">${escapeXml(composer)}</creator>""")
        if (style.isNotBlank()) sb.appendLine("""    <creator type="lyricist">${escapeXml(style)}</creator>""")
        sb.appendLine("""    <encoding><software>iReal Pro</software></encoding>""")
        sb.appendLine("""  </identification>""")
        sb.appendLine("""  <part-list><score-part id="P1"><part-name>Lead sheet</part-name></score-part></part-list>""")
        sb.appendLine("""  <part id="P1">""")

        bars.forEachIndexed { idx, b ->
            sb.appendLine("""    <measure number="${idx + 1}">""")
            if (b.newSystem && idx > 0) sb.appendLine("""      <print new-system="yes"/>""")
            val barTs = b.timeSig
            if (barTs != null) { curBeats = barTs.first; curBeatType = barTs.second }
            sb.appendLine("""      <attributes>""")
            if (idx == 0) {
                sb.appendLine("""        <divisions>$div</divisions>""")
                sb.appendLine("""        <key><fifths>$fifths</fifths><mode>${if (isMinor) "minor" else "major"}</mode></key>""")
            }
            if (idx == 0 || barTs != null) sb.appendLine("""        <time><beats>$curBeats</beats><beat-type>$curBeatType</beat-type></time>""")
            if (b.repeatOne) sb.appendLine("""        <measure-repeat type="start">1</measure-repeat>""")
            else if (b.repeatTwo) sb.appendLine("""        <measure-repeat type="start">2</measure-repeat>""")
            sb.appendLine("""      </attributes>""")

            if (idx == 0 && bpm != null) sb.appendLine("""      <direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>$bpm</per-minute></metronome></direction-type><sound tempo="$bpm"/></direction>""")
            b.rehearsal?.let { sb.appendLine("""      <direction placement="above"><direction-type><rehearsal>${escapeXml(it)}</rehearsal></direction-type></direction>""") }
            if (b.hasSegno) sb.appendLine("""      <direction placement="above"><direction-type><segno/></direction-type></direction>""")
            if (b.hasCoda) sb.appendLine("""      <direction placement="above"><direction-type><coda/></direction-type></direction>""")
            b.words.forEach { sb.appendLine("""      <direction placement="above"><direction-type><words>${escapeXml(it)}</words></direction-type></direction>""") }

            if (b.repeatStart || b.doubleBarStart || b.ending != null) {
                sb.appendLine("""      <barline location="left">""")
                if (b.repeatStart) sb.appendLine("""        <bar-style>heavy-light</bar-style><repeat direction="forward"/>""")
                else if (b.doubleBarStart) sb.appendLine("""        <bar-style>light-light</bar-style>""")
                b.ending?.let { sb.appendLine("""        <ending type="start" number="${escapeXml(it)}">${escapeXml(it)}.</ending>""") }
                sb.appendLine("""      </barline>""")
            }
            if (b.repeatEnd || b.doubleBarEnd || b.finalBarEnd) {
                sb.appendLine("""      <barline location="right">""")
                when {
                    b.repeatEnd -> sb.appendLine("""        <bar-style>light-heavy</bar-style><repeat direction="backward"/>""")
                    b.finalBarEnd -> sb.appendLine("""        <bar-style>light-heavy</bar-style>""")
                    b.doubleBarEnd -> sb.appendLine("""        <bar-style>light-light</bar-style>""")
                }
                sb.appendLine("""      </barline>""")
            }

            val totalTicks = (curBeats * div * 4) / curBeatType.coerceAtLeast(1)
            val chords = resolved[idx]
            if (chords.isEmpty()) {
                sb.appendLine("""      <note><rest/><duration>$totalTicks</duration></note>""")
            } else {
                val baseDur = totalTicks / chords.size
                var rem = totalTicks - baseDur * chords.size
                for (chStr in chords) {
                    val dur = baseDur + if (rem > 0) { rem--; 1 } else 0
                    chordStringToHarmonyXml(chStr)?.let { sb.append(it) }
                    sb.appendLine("""      <note><rest/><duration>$dur</duration></note>""")
                }
            }
            sb.appendLine("""    </measure>""")
        }
        sb.appendLine("""  </part>""").appendLine("""</score-partwise>""")
        return sb.toString()
    }

    private fun chordStringToHarmonyXml(raw: String): String? {
        val parts = raw.split("/", limit = 2)
        val m = Regex("^([A-G])([#b]?)(.*)$").find(parts[0]) ?: return null
        val alter = when (m.groupValues[2]) { "#" -> 1; "b" -> -1; else -> 0 }
        val qual = normalizeQuality(m.groupValues[3])
        val sb = StringBuilder()
        sb.appendLine("""      <harmony print-frame="no">""")
        sb.append("""        <root><root-step>${m.groupValues[1]}</root-step>""")
        if (alter != 0) sb.append("""<root-alter>$alter</root-alter>""")
        sb.appendLine("""</root>""")
        sb.appendLine("""        <kind text="${escapeXml(qual)}">other</kind>""")
        parts.getOrNull(1)?.trim()?.let { bass ->
            Regex("^([A-G])([#b]?)$").find(bass)?.let { bm ->
                val ba = when (bm.groupValues[2]) { "#" -> 1; "b" -> -1; else -> 0 }
                sb.append("""        <bass><bass-step>${bm.groupValues[1]}</bass-step>""")
                if (ba != 0) sb.append("""<bass-alter>$ba</bass-alter>""")
                sb.appendLine("""</bass>""")
            }
        }
        sb.appendLine("""      </harmony>""")
        return sb.toString()
    }

    private fun normalizeQuality(q: String): String = when (q) {
        "^", "^7" -> "Δ"; "^9" -> "Δ9"; "^13" -> "Δ13"
        "h", "h7" -> "ø"; "o" -> "o"; "o7" -> "o7"; "sus" -> "sus4"
        else -> q.replace("^", "Δ").replace("h", "ø")
    }

    private fun percentDecode(input: String): String {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            if (input[i] == '%' && i + 2 < input.length) {
                val hex = input.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) { out.write(hex); i += 3; continue }
            }
            out.write(input[i].toString().toByteArray(Charsets.UTF_8)); i++
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    private fun unescapeHtml(s: String): String =
        s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
}
