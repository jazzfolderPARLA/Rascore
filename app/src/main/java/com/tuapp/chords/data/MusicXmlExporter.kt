package com.tuapp.chords.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        context: Context,
        song: SongEntity,
        transposeSemitones: Int,
        targetFifths: Int?,
        outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(song.localXmlPath)
            if (!file.exists()) throw IllegalStateException("Archivo XML no encontrado")
            val rawXml = file.readBytes()
            val finalBytes = if (transposeSemitones % 12 != 0) {
                transposeXmlBytes(rawXml, transposeSemitones, targetFifths ?: song.originalFifths)
            } else {
                rawXml
            }
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                out.write(finalBytes)
            } ?: throw IllegalStateException("No se pudo guardar el archivo")
        }
    }

    suspend fun exportSetlistSongsAsMusicXmlZip(
        context: Context,
        items: List<SetlistSongDetail>,
        outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                ZipOutputStream(out).use { zos ->
                    items.forEachIndexed { idx, detail ->
                        val song = detail.song
                        val file = File(song.localXmlPath)
                        if (file.exists()) {
                            val raw = file.readBytes()
                            val shift = detail.item.transposeSemitones
                            val bytes = if (shift % 12 != 0) {
                                transposeXmlBytes(raw, shift, detail.item.targetFifths ?: song.originalFifths)
                            } else raw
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

    private fun transposeXmlBytes(xmlBytes: ByteArray, shift: Int, targetFifths: Int): ByteArray {
        val dbf = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val useFlats = targetFifths < 0

        val fifthsNodes = doc.getElementsByTagName("fifths")
        for (i in 0 until fifthsNodes.length) {
            fifthsNodes.item(i).textContent = targetFifths.toString()
        }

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

    private fun transposePair(
        doc: org.w3c.dom.Document,
        parent: Element,
        stepTag: String,
        alterTag: String,
        shift: Int,
        useFlats: Boolean
    ) {
        val stepEl = parent.getElementsByTagName(stepTag).item(0) ?: return
        val alterEl = parent.getElementsByTagName(alterTag).item(0)
        val oldStep = stepEl.textContent.trim().uppercase()
        val oldAlter = alterEl?.textContent?.trim()?.toIntOrNull() ?: 0
        val base = stepToSemitone[oldStep] ?: return
        val pc = ((base + oldAlter + shift) % 12 + 12) % 12
        val (newStep, newAlter) = if (useFlats) flatSpelling[pc] else sharpSpelling[pc]

        stepEl.textContent = newStep
        if (alterEl != null) {
            alterEl.textContent = newAlter.toString()
        } else if (newAlter != 0) {
            val newAlterEl = doc.createElement(alterTag).apply { textContent = newAlter.toString() }
            stepEl.parentNode.insertBefore(newAlterEl, stepEl.nextSibling)
        }
    }
}
