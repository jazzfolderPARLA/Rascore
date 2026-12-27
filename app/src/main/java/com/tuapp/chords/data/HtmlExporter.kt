package com.tuapp.chords.data

import android.content.Context
import android.net.Uri
import com.tuapp.chords.parser.*
import com.tuapp.chords.ui.ChartEditorOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder

object HtmlExporter {

    private val fifthsMajor = mapOf(
        0 to "C", 1 to "G", 2 to "D", 3 to "A", 4 to "E", 5 to "B", 6 to "F#", 7 to "C#",
        -1 to "F", -2 to "Bb", -3 to "Eb", -4 to "Ab", -5 to "Db", -6 to "Gb"
    )
    private val fifthsMinor = mapOf(
        0 to "A-", 1 to "E-", 2 to "B-", 3 to "F#-", 4 to "C#-", 5 to "G#-",
        -1 to "D-", -2 to "G-", -3 to "C-", -4 to "F-", -5 to "Bb-", -6 to "Eb-"
    )

    suspend fun exportSongAsHtml(
        context: Context, song: SongEntity, transposeSemitones: Int, targetFifths: Int?,
        instrument: InstrumentTransposition = InstrumentTransposition.C, outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(song.localXmlPath)
            if (!file.exists()) throw IllegalStateException("XML not found")
            val parsed = MusicXmlParser.parseFromBytes(file.readBytes(), file.name).first
            val shift = transposeSemitones + instrument.semitones
            val fifths = applyInstrumentFifths(targetFifths ?: parsed.originalFifths, instrument)
            val html = buildHtmlDocument(parsed.title, listOf(Triple(parsed, shift, fifths)))
            context.contentResolver.openOutputStream(outputUri)?.use { it.write(html.toByteArray(Charsets.UTF_8)) }
                ?: throw IllegalStateException("Could not write HTML")
        }
    }

    suspend fun exportSetlistAsHtml(
        context: Context, setlistName: String, items: List<SetlistSongDetail>,
        instrument: InstrumentTransposition = InstrumentTransposition.C, outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = items.mapNotNull { detail ->
                val f = File(detail.song.localXmlPath)
                if (!f.exists()) return@mapNotNull null
                val parsed = MusicXmlParser.parseFromBytes(f.readBytes(), f.name).first
                val shift = detail.item.transposeSemitones + instrument.semitones
                val fifths = applyInstrumentFifths(detail.item.targetFifths ?: parsed.originalFifths, instrument)
                Triple(parsed, shift, fifths)
            }
            val html = buildHtmlDocument(setlistName, entries)
            context.contentResolver.openOutputStream(outputUri)?.use { it.write(html.toByteArray(Charsets.UTF_8)) }
                ?: throw IllegalStateException("Could not write HTML")
        }
    }

    private fun buildHtmlDocument(docTitle: String, songs: List<Triple<ParsedSong, Int, Int>>): String {
        val irealChunks = songs.map { (parsed, shift, fifths) ->
            val keyStr = (if (parsed.isMinor) fifthsMinor[fifths] else fifthsMajor[fifths]) ?: "C"
            val prog = buildIRealProgression(parsed, shift, fifths)
            val raw = "${parsed.title}=${parsed.composer}=${parsed.style.ifBlank { "Medium Swing" }}=$keyStr=n=$prog==${parsed.tempo ?: ""}"
            URLEncoder.encode(raw, "UTF-8").replace("+", "%20")
        }
        val playlistSuffix = if (songs.size > 1) "===" + URLEncoder.encode(docTitle, "UTF-8").replace("+", "%20") else ""
        val irealLink = "irealbook://" + irealChunks.joinToString("===") + playlistSuffix

        val sb = StringBuilder()
        sb.appendLine("""<!DOCTYPE html>""")
        sb.appendLine("""<html lang="es"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">""")
        sb.appendLine("""<title>${esc(docTitle)} - RaScore</title>""")
        sb.appendLine("""<style>body{font-family:system-ui,-apple-system,sans-serif;background:#f6f1e7;color:#23201b;max-width:860px;margin:24px auto;padding:0 16px}""")
        sb.appendLine("""h1{text-align:center;margin-bottom:4px}.btn{display:inline-block;background:#e66000;color:#fff;padding:10px 18px;border-radius:10px;text-decoration:none;font-weight:700;margin:12px 0}""")
        sb.appendLine(""".song{background:#fff;border:1px solid #e0d8c8;border-radius:12px;padding:18px;margin:18px 0;page-break-inside:avoid}""")
        sb.appendLine(""".meta{display:flex;justify-content:space-between;color:#5c564d;font-size:14px;margin-bottom:10px}""")
        sb.appendLine(""".grid{display:grid;grid-template-columns:repeat(4,1fr);gap:0;border-top:1px solid #ccc}""")
        sb.appendLine(""".bar{border-right:1px solid #333;border-bottom:1px solid #ccc;padding:8px 6px;min-height:40px;font-weight:700;font-size:16px}""")
        sb.appendLine(""".bar:nth-child(4n+1){border-left:1px solid #333}.rehearsal{display:inline-block;background:#23201b;color:#fff;font-size:11px;padding:1px 5px;border-radius:3px;margin-right:4px}""")
        sb.appendLine(""".note{font-size:11px;color:#c62828;font-weight:600;margin-left:4px}@media print{.btn{display:none}body{background:#fff}}</style></head><body>""")
        sb.appendLine("""<h1>${esc(docTitle)}</h1>""")
        sb.appendLine("""<p style="text-align:center"><a class="btn" href="${esc(irealLink)}">Open in RaScore / iReal Pro</a></p>""")

        for ((parsed, shift, fifths) in songs) {
            val keyLabel = (if (parsed.isMinor) fifthsMinor[fifths]?.replace("-", "m") else fifthsMajor[fifths]) ?: "C"
            sb.appendLine("""<div class="song"><h2>${esc(parsed.title)}</h2>""")
            sb.appendLine("""<div class="meta"><span>${esc(parsed.style)}${parsed.tempo?.let { " • ♩= $it" } ?: ""} • Key: $keyLabel</span><span>${esc(parsed.composer)}</span></div>""")
            sb.appendLine("""<div class="grid">""")
            parsed.measures.forEach { m ->
                val chordsTxt = when (m.repeatMode) {
                    MeasureRepeatMode.ONE_BAR -> "%"
                    MeasureRepeatMode.TWO_BAR_SECOND -> "%%"
                    else -> m.chords.joinToString("  ") {
                        ChordTransposer.formatChordText(ChordTransposer.transposeSymbol(it.chord, shift, fifths, parsed.originalFifths), true)
                    }
                }
                val secHtml = m.rehearsalMark?.let { """<span class="rehearsal">${esc(it)}</span>""" } ?: ""
                val staffClean = ChartEditorOps.stripBeatTextPrefixes(m.staffText)
                val noteHtml = staffClean.takeIf { it.isNotBlank() }?.let { """<span class="note">${esc(it)}</span>""" } ?: ""
                sb.appendLine("""<div class="bar">$secHtml${esc(chordsTxt)}$noteHtml</div>""")
            }
            sb.appendLine("""</div></div>""")
        }
        sb.appendLine("""</body></html>""")
        return sb.toString()
    }

    private fun buildIRealProgression(song: ParsedSong, shift: Int, fifths: Int): String {
        val sb = StringBuilder()
        song.measures.forEachIndexed { idx, m ->
            if (idx == 0) sb.append("T${song.beatsPerMeasure}${song.beatType}")
            else m.timeSignatureChange?.let { sb.append("T${it.first}${it.second}") }
            if (m.repeatStart) sb.append("{")
            else if (m.doubleBarStart) sb.append("[")
            else if (!m.noLeftBar) sb.append("|")
            m.rehearsalMark?.let { sb.append("*${it.take(1)}") }
            if (m.hasSegno) sb.append("S")
            if (m.hasCoda) sb.append("Q")
            m.endingNumber?.takeIf { m.endingRole == EndingSpanRole.START || m.endingRole == EndingSpanRole.SINGLE }?.let { sb.append("N$it") }
            val body = when (m.repeatMode) {
                MeasureRepeatMode.ONE_BAR -> "x"
                MeasureRepeatMode.TWO_BAR_SECOND -> "r"
                else -> m.chords.joinToString(" ") { tc ->
                    val sym = ChordTransposer.transposeSymbol(tc.chord, shift, fifths, song.originalFifths)
                    val q = sym.qualityText.replace("Δ", "^").replace("ø", "h").replace("o", "o")
                    val root = sym.rootStep + ChordTransposer.alterText(sym.rootAlter, false)
                    val bass = sym.bassStep?.let { "/$it${ChordTransposer.alterText(sym.bassAlter, false)}" }.orEmpty()
                    "$root$q$bass"
                }
            }
            sb.append(body.ifBlank { " " })
            when {
                m.repeatEnd -> sb.append("}")
                m.finalBarEnd -> sb.append("Z")
                m.doubleBarEnd -> sb.append("]")
            }
        }
        return sb.toString()
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
}
