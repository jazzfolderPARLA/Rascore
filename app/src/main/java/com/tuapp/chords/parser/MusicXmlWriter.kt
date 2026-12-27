package com.tuapp.chords.parser

import java.io.File
import kotlin.math.roundToInt

object MusicXmlWriter {

    fun writeSongToFile(song: ParsedSong, localXmlPath: String) {
        File(localXmlPath).writeText(toMusicXml(song))
    }

    fun toMusicXml(song: ParsedSong): String {
        val sb = StringBuilder()
        val div = 768
        var curBeats = song.beatsPerMeasure.coerceAtLeast(1)
        var curBeatType = song.beatType.coerceAtLeast(1)

        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<score-partwise version="3.1">""")
        sb.appendLine("""  <work><work-title>${esc(song.title)}</work-title></work>""")
        sb.appendLine("""  <identification>""")
        if (song.composer.isNotBlank()) sb.appendLine("""    <creator type="composer">${esc(song.composer)}</creator>""")
        if (song.style.isNotBlank()) sb.appendLine("""    <creator type="lyricist">${esc(song.style)}</creator>""")
        sb.appendLine("""    <encoding><software>RaScore</software></encoding>""")
        sb.appendLine("""    <miscellaneous><miscellaneous-field name="bars-per-line">${song.barsPerLine}</miscellaneous-field></miscellaneous>""")
        sb.appendLine("""  </identification>""")
        sb.appendLine("""  <part-list><score-part id="P1"><part-name>Lead sheet</part-name></score-part></part-list>""")
        sb.appendLine("""  <part id="P1">""")

        song.measures.forEachIndexed { idx, m ->
            val attrs = buildString {
                if (m.customCellCount != null) append(""" cell-count="${m.customCellCount}"""")
                if (m.noLeftBar) append(""" no-left-bar="yes"""")
                if (m.noRightBar) append(""" no-right-bar="yes"""")
            }
            sb.appendLine("""    <measure number="${idx + 1}"$attrs>""")
            if (m.startsNewLine && idx > 0) sb.appendLine("""      <print new-system="yes"/>""")
            m.timeSignatureChange?.let { curBeats = it.first.coerceAtLeast(1); curBeatType = it.second.coerceAtLeast(1) }

            sb.appendLine("""      <attributes>""")
            if (idx == 0) {
                sb.appendLine("""        <divisions>$div</divisions>""")
                sb.appendLine("""        <key><fifths>${song.originalFifths}</fifths><mode>${if (song.isMinor) "minor" else "major"}</mode></key>""")
            }
            if (idx == 0 || m.timeSignatureChange != null) sb.appendLine("""        <time><beats>$curBeats</beats><beat-type>$curBeatType</beat-type></time>""")
            when (m.repeatMode) {
                MeasureRepeatMode.ONE_BAR -> sb.appendLine("""        <measure-repeat type="start">1</measure-repeat>""")
                MeasureRepeatMode.TWO_BAR_FIRST -> sb.appendLine("""        <measure-repeat type="start">2</measure-repeat>""")
                else -> {}
            }
            sb.appendLine("""      </attributes>""")

            if (idx == 0 && song.tempo != null) {
                sb.append("""      <direction placement="above"><direction-type><metronome><beat-unit>${esc(song.tempoBeatUnit)}</beat-unit>""")
                if (song.tempoBeatDot) sb.append("""<beat-unit-dot/>""")
                sb.appendLine("""<per-minute>${song.tempo}</per-minute></metronome></direction-type><sound tempo="${song.tempo}"/></direction>""")
            }
            m.rehearsalMark?.let { sb.appendLine("""      <direction placement="above"><direction-type><rehearsal>${esc(it)}</rehearsal></direction-type></direction>""") }
            if (m.hasSegno) sb.appendLine("""      <direction placement="above"><direction-type><segno/></direction-type></direction>""")
            if (m.hasCoda) sb.appendLine("""      <direction placement="above"><direction-type><coda/></direction-type></direction>""")
            if (m.hasFermata) sb.appendLine("""      <direction placement="above"><direction-type><fermata/></direction-type></direction>""")
            m.staffText?.takeIf { it.isNotBlank() }?.let { sb.appendLine("""      <direction placement="above"><direction-type><words>${esc(it)}</words></direction-type></direction>""") }
            m.bottomText?.takeIf { it.isNotBlank() }?.let { sb.appendLine("""      <direction placement="below"><direction-type><words>${esc(it)}</words></direction-type></direction>""") }
            m.repeatCountText?.takeIf { it.isNotBlank() }?.let { sb.appendLine("""      <direction placement="above"><direction-type><words>${esc(it)}</words></direction-type></direction>""") }

            val isEndingStart = m.endingRole == EndingSpanRole.START || m.endingRole == EndingSpanRole.SINGLE
            val isEndingStop = m.endingRole == EndingSpanRole.STOP || m.endingRole == EndingSpanRole.SINGLE
            if (m.repeatStart || m.doubleBarStart || (isEndingStart && m.endingNumber != null)) {
                sb.appendLine("""      <barline location="left">""")
                if (m.repeatStart) sb.appendLine("""        <bar-style>heavy-light</bar-style><repeat direction="forward"/>""")
                else if (m.doubleBarStart) sb.appendLine("""        <bar-style>light-light</bar-style>""")
                if (isEndingStart && m.endingNumber != null) {
                    val numAttr = m.endingNumber.ifBlank { "0" }
                    sb.appendLine("""        <ending type="start" number="${esc(numAttr)}">${esc(m.endingNumber)}</ending>""")
                }
                sb.appendLine("""      </barline>""")
            }
            if (m.repeatEnd || m.doubleBarEnd || m.finalBarEnd || isEndingStop) {
                sb.appendLine("""      <barline location="right">""")
                when {
                    m.repeatEnd -> sb.appendLine("""        <bar-style>light-heavy</bar-style><repeat direction="backward"/>""")
                    m.finalBarEnd -> sb.appendLine("""        <bar-style>light-heavy</bar-style>""")
                    m.doubleBarEnd -> sb.appendLine("""        <bar-style>light-light</bar-style>""")
                }
                if (isEndingStop && m.endingNumber != null) {
                    val numAttr = m.endingNumber.ifBlank { "0" }
                    sb.appendLine("""        <ending type="stop" number="${esc(numAttr)}"/>""")
                }
                sb.appendLine("""      </barline>""")
            }

            val totalMeasureTicks = ((curBeats * div * 4) / curBeatType).coerceAtLeast(div)
            val slotCount = (m.customCellCount ?: defaultBeatsPerMeasure(curBeats, curBeatType)).coerceAtLeast(1)
            val slotTicks = (totalMeasureTicks / slotCount).coerceAtLeast(1)
            val totalTicks = (slotCount * slotTicks).coerceAtLeast(slotCount * 2)
            val sortedChords = m.chords.sortedBy { it.beatPosition }
            if (sortedChords.isEmpty()) {
                sb.appendLine("""      <note><rest/><duration>$totalTicks</duration></note>""")
            } else {
                var cursorTick = 0
                for (ci in sortedChords.indices) {
                    val tc = sortedChords[ci]
                    // Blindaje: nunca hacer coerceIn con rango vacío si cursorTick ya alcanzó totalTicks
                    if (cursorTick >= totalTicks) {
                        appendHarmony(sb, tc.chord)
                        continue
                    }
                    val rawStart = ((tc.beatPosition - 1f) * slotTicks).roundToInt()
                    val startTick = rawStart.coerceIn(cursorTick, (totalTicks - 1).coerceAtLeast(cursorTick))
                    if (startTick > cursorTick) {
                        sb.appendLine("""      <note><rest/><duration>${startTick - cursorTick}</duration></note>""")
                        cursorTick = startTick
                    }
                    appendHarmony(sb, tc.chord)
                    val nextRaw = sortedChords.getOrNull(ci + 1)?.let { ((it.beatPosition - 1f) * slotTicks).roundToInt() } ?: totalTicks
                    val safeMinNext = (cursorTick + 1).coerceAtMost(totalTicks)
                    val nextTick = nextRaw.coerceIn(safeMinNext, totalTicks)
                    val dur = (nextTick - cursorTick).coerceAtLeast(1)
                    sb.appendLine("""      <note><rest/><duration>$dur</duration></note>""")
                    cursorTick += dur
                }
                if (cursorTick < totalTicks) sb.appendLine("""      <note><rest/><duration>${totalTicks - cursorTick}</duration></note>""")
            }
            sb.appendLine("""    </measure>""")
        }
        return sb.appendLine("""  </part>""").appendLine("""</score-partwise>""").toString()
    }

    private fun appendHarmony(sb: StringBuilder, c: ChordSymbol) {
        sb.appendLine("""      <harmony print-frame="no">""")
        sb.append("""        <root><root-step>${esc(c.rootStep)}</root-step>""")
        if (c.rootAlter != 0) sb.append("""<root-alter>${c.rootAlter}</root-alter>""")
        sb.appendLine("""</root>""")
        sb.appendLine("""        <kind text="${esc(c.qualityText)}">other</kind>""")
        c.bassStep?.let { bs ->
            sb.append("""        <bass><bass-step>${esc(bs)}</bass-step>""")
            if (c.bassAlter != 0) sb.append("""<bass-alter>${c.bassAlter}</bass-alter>""")
            sb.appendLine("""</bass>""")
        }
        sb.appendLine("""      </harmony>""")
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
}
