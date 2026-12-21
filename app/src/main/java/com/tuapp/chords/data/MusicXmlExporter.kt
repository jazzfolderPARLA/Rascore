package com.tuapp.chords.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

object MusicXmlExporter {

    private val stepToSemitone = mapOf("C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11)
    private val sharpSpelling = listOf("C" to 0, "C" to 1, "D" to 0, "D" to 1, "E" to 0, "F" to 0, "F" to 1, "G" to 0, "G" to 1, "A" to 0, "A" to 1, "B" to 0)
    private val flatSpelling = listOf("C" to 0, "D" to -1, "D" to 0, "E" to -1, "E" to 0, "F" to 0, "G" to -1, "G" to 0, "A" to -1, "A" to 0, "B" to -1, "B" to 0)

    suspend fun exportSongAsMusicXml(
        context: Context, song: SongEntity, transposeSemitones: Int, targetFifths: Int?,
        instrument: InstrumentTransposition = InstrumentTransposition.C, outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(song.localXmlPath)
            if (!file.exists()) throw IllegalStateException("Archivo XML no encontrado")
            val rawXml = file.readBytes()
            val effShift = transposeSemitones + instrument.semitones
            val effFifths = applyInstrumentFifths(targetFifths ?: song.originalFifths, instrument)
            val finalBytes = if (effShift % 12 != 0) transposeXmlBytes(rawXml, effShift, effFifths) else rawXml
            context.contentResolver.openOutputStream(outputUri)?.use { it.write(finalBytes) }
                ?: throw IllegalStateException("No se pudo guardar el archivo")
        }
    }

    suspend fun exportSetlistSongsAsMusicXmlZip(
        context: Context, items: List<SetlistSongDetail>,
        instrument: InstrumentTransposition = InstrumentTransposition.C, outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                ZipOutputStream(out).use { zos ->
                    items.forEachIndexed { idx, detail ->
                        val song = detail.song
                        val file = File(song.localXmlPath)
                        if (file.exists()) {
                            val raw = file.readBytes()
                            val effShift = detail.item.transposeSemitones + instrument.semitones
                            val effFifths = applyInstrumentFifths(detail.item.targetFifths ?: song.originalFifths, instrument)
                            val bytes = if (effShift % 12 != 0) transposeXmlBytes(raw, effShift, effFifths) else raw
                            val num = (idx + 1).toString().padStart(2, '0')
                            val safe = song.title.replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_-]"), "_").take(45)
                            zos.putNextEntry(ZipEntry("${num}_$safe.musicxml"))
                            zos.write(bytes)
                            zos.closeEntry()
                        }
                    }
                }
            } ?: throw IllegalStateException("No se pudo crear el ZIP")
        }
    }

    fun updateSongMetadataInXml(
        localXmlPath: String, title: String, composer: String, style: String,
        bpm: Int?, beatUnit: String, beatDot: Boolean
    ) {
        val file = File(localXmlPath)
        if (!file.exists()) return
        val dbf = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(file.readBytes()))
        val root = doc.documentElement

        // Título
        val workTitle = doc.getElementsByTagName("work-title").item(0)
        if (workTitle != null) {
            workTitle.textContent = title
        } else {
            val workEl = doc.getElementsByTagName("work").item(0) as? Element
                ?: doc.createElement("work").also { root.insertBefore(it, root.firstChild) }
            workEl.appendChild(doc.createElement("work-title").apply { textContent = title })
        }
        doc.getElementsByTagName("movement-title").item(0)?.let { it.textContent = title }

        // Identificación (Compositor y Estilo)
        val identEl = doc.getElementsByTagName("identification").item(0) as? Element
            ?: doc.createElement("identification").also { root.insertBefore(it, root.getElementsByTagName("part-list").item(0)) }
        setCreatorTag(doc, identEl, "composer", composer)
        setCreatorTag(doc, identEl, "lyricist", style)

        // Limpiar tempos anteriores y fijar el nuevo en el compás 1
        val soundNodes = doc.getElementsByTagName("sound")
        for (i in 0 until soundNodes.length) {
            (soundNodes.item(i) as? Element)?.removeAttribute("tempo")
        }
        val metronomes = doc.getElementsByTagName("metronome")
        for (i in metronomes.length - 1 downTo 0) {
            val m = metronomes.item(i)
            m.parentNode?.removeChild(m)
        }
        if (bpm != null) {
            val firstMeasure = doc.getElementsByTagName("measure").item(0) as? Element
            if (firstMeasure != null) {
                val dir = doc.createElement("direction").apply { setAttribute("placement", "above") }
                val dt = doc.createElement("direction-type")
                val met = doc.createElement("metronome")
                met.appendChild(doc.createElement("beat-unit").apply { textContent = beatUnit })
                if (beatDot) met.appendChild(doc.createElement("beat-unit-dot"))
                met.appendChild(doc.createElement("per-minute").apply { textContent = bpm.toString() })
                dt.appendChild(met)
                dir.appendChild(dt)
                dir.appendChild(doc.createElement("sound").apply { setAttribute("tempo", bpm.toString()) })
                firstMeasure.insertBefore(dir, firstMeasure.firstChild)
            }
        }

        val out = ByteArrayOutputStream()
        TransformerFactory.newInstance().newTransformer().transform(DOMSource(doc), StreamResult(out))
        file.writeBytes(out.toByteArray())
    }

    private fun setCreatorTag(doc: Document, identEl: Element, typeVal: String, value: String) {
        val creators = identEl.getElementsByTagName("creator")
        var found: Element? = null
        for (i in 0 until creators.length) {
            val c = creators.item(i) as? Element ?: continue
            if (c.getAttribute("type") == typeVal) { found = c; break }
        }
        if (value.isBlank()) {
            found?.parentNode?.removeChild(found)
        } else if (found != null) {
            found.textContent = value
        } else {
            identEl.appendChild(doc.createElement("creator").apply {
                setAttribute("type", typeVal)
                textContent = value
            })
        }
    }

    private fun transposeXmlBytes(xmlBytes: ByteArray, shift: Int, targetFifths: Int): ByteArray {
        val dbf = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val useFlats = targetFifths < 0
        val fifthsNodes = doc.getElementsByTagName("fifths")
        for (i in 0 until fifthsNodes.length) fifthsNodes.item(i).textContent = targetFifths.toString()
        val harmonies = doc.getElementsByTagName("harmony")
        for (i in 0 until harmonies.length) {
            val h = harmonies.item(i) as? Element ?: continue
            transposePair(doc, h, "root-step", "root-alter", shift, useFlats)
            transposePair(doc, h, "bass-step", "bass-alter", shift, useFlats)
        }
        val out = ByteArrayOutputStream()
        TransformerFactory.newInstance().newTransformer().transform(DOMSource(doc), StreamResult(out))
        return out.toByteArray()
    }

    private fun transposePair(doc: Document, parent: Element, stepTag: String, alterTag: String, shift: Int, useFlats: Boolean) {
        val stepEl = parent.getElementsByTagName(stepTag).item(0) ?: return
        val alterEl = parent.getElementsByTagName(alterTag).item(0)
        val oldStep = stepEl.textContent.trim().uppercase()
        val oldAlter = alterEl?.textContent?.trim()?.toIntOrNull() ?: 0
        val base = stepToSemitone[oldStep] ?: return
        val pc = ((base + oldAlter + shift) % 12 + 12) % 12
        val (newStep, newAlter) = if (useFlats) flatSpelling[pc] else sharpSpelling[pc]
        stepEl.textContent = newStep
        if (alterEl != null) alterEl.textContent = newAlter.toString()
        else if (newAlter != 0) stepEl.parentNode.insertBefore(doc.createElement(alterTag).apply { textContent = newAlter.toString() }, stepEl.nextSibling)
    }
}
