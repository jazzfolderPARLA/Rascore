package com.tuapp.chords.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object SetlistExporter {
    private val json = Json { prettyPrint = true }

    suspend fun exportSetlistToZip(
        context: Context,
        database: AppDatabase,
        setlist: SetlistEntity,
        items: List<SetlistSongDetail>,
        outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bundleItems = mutableListOf<SetlistBundleItem>()

            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                ZipOutputStream(out).use { zos ->
                    val addedFiles = mutableSetOf<String>()

                    items.forEachIndexed { idx, detail ->
                        val song = detail.song
                        val safeName = song.title
                            .replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_-]"), "_")
                            .take(40)
                        val zipPath = "songs/${safeName}_${song.id}.musicxml"

                        if (addedFiles.add(zipPath)) {
                            val localFile = File(song.localXmlPath)
                            if (localFile.exists()) {
                                zos.putNextEntry(ZipEntry(zipPath))
                                localFile.inputStream().use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                        }

                        val annotations = database.annotationDao()
                            .getAnnotationsForSongOnce(song.id)
                            .map { ann ->
                                AnnotationDto(
                                    measureNumber = ann.measureNumber,
                                    slotIndex = ann.slotIndex,
                                    symbolTypeName = ann.symbolType.name,
                                    hasDot = ann.hasDot,
                                    hasTieToNext = ann.hasTieToNext
                                )
                            }

                        bundleItems.add(
                            SetlistBundleItem(
                                fileName = zipPath,
                                orderIndex = idx,
                                transposeSemitones = detail.item.transposeSemitones,
                                targetFifths = detail.item.targetFifths,
                                annotations = annotations
                            )
                        )
                    }

                    val manifest = SetlistBundleManifest(
                        setlistName = setlist.name,
                        sortMode = setlist.sortMode.name,
                        items = bundleItems
                    )

                    zos.putNextEntry(ZipEntry("setlist.json"))
                    zos.write(json.encodeToString(manifest).toByteArray())
                    zos.closeEntry()
                }
            } ?: throw IllegalStateException("No se pudo crear el archivo ZIP")
        }
    }
}
