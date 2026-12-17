package com.tuapp.chords.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class FullBackupManifest(
    val version: Int = 1,
    val songs: List<BackupSongDto>,
    val annotations: List<BackupAnnotationDto>,
    val setlists: List<BackupSetlistDto>
)

@Serializable
data class BackupSongDto(
    val oldId: Long,
    val title: String,
    val composer: String,
    val originalFifths: Int,
    val isMinor: Boolean,
    val xmlFileName: String
)

@Serializable
data class BackupAnnotationDto(
    val oldSongId: Long,
    val measureNumber: Int,
    val slotIndex: Int,
    val symbolTypeName: String,
    val hasDot: Boolean,
    val hasTieToNext: Boolean
)

@Serializable
data class BackupSetlistDto(
    val name: String,
    val sortMode: String,
    val items: List<BackupSetlistItemDto>
)

@Serializable
data class BackupSetlistItemDto(
    val oldSongId: Long,
    val customOrderIndex: Int,
    val transposeSemitones: Int,
    val targetFifths: Int?
)

data class BackupRestoreResult(
    val songsRestored: Int,
    val setlistsRestored: Int,
    val annotationsRestored: Int
)

object BackupManager {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    suspend fun exportFullBackup(
        context: Context,
        database: AppDatabase,
        outputUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val allSongs = database.songDao().observeAllSongs().first()
            val allSetlists = database.setlistDao().observeAllSetlists().first()
            val songDtos = mutableListOf<BackupSongDto>()
            val annotationDtos = mutableListOf<BackupAnnotationDto>()
            val setlistDtos = mutableListOf<BackupSetlistDto>()

            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                ZipOutputStream(out).use { zos ->
                    allSongs.forEach { song ->
                        val zipPath = "songs/song_${song.id}.musicxml"
                        val file = File(song.localXmlPath)
                        if (file.exists()) {
                            zos.putNextEntry(ZipEntry(zipPath))
                            file.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()

                            songDtos.add(
                                BackupSongDto(
                                    oldId = song.id,
                                    title = song.title,
                                    composer = song.composer,
                                    originalFifths = song.originalFifths,
                                    isMinor = song.isMinor,
                                    xmlFileName = zipPath
                                )
                            )

                            database.annotationDao().getAnnotationsForSongOnce(song.id).forEach { ann ->
                                annotationDtos.add(
                                    BackupAnnotationDto(
                                        oldSongId = song.id,
                                        measureNumber = ann.measureNumber,
                                        slotIndex = ann.slotIndex,
                                        symbolTypeName = ann.symbolType.name,
                                        hasDot = ann.hasDot,
                                        hasTieToNext = ann.hasTieToNext
                                    )
                                )
                            }
                        }
                    }

                    allSetlists.forEach { setlist ->
                        val details = database.setlistDao().observeSetlistItems(setlist.id).first()
                        setlistDtos.add(
                            BackupSetlistDto(
                                name = setlist.name,
                                sortMode = setlist.sortMode.name,
                                items = details.map { d ->
                                    BackupSetlistItemDto(
                                        oldSongId = d.item.songId,
                                        customOrderIndex = d.item.customOrderIndex,
                                        transposeSemitones = d.item.transposeSemitones,
                                        targetFifths = d.item.targetFifths
                                    )
                                }
                            )
                        )
                    }

                    val manifest = FullBackupManifest(
                        songs = songDtos,
                        annotations = annotationDtos,
                        setlists = setlistDtos
                    )
                    zos.putNextEntry(ZipEntry("rascore_backup.json"))
                    zos.write(json.encodeToString(manifest).toByteArray())
                    zos.closeEntry()
                }
            } ?: throw IllegalStateException("No se pudo abrir el archivo de destino")
        }
    }

    suspend fun restoreFullBackup(
        context: Context,
        database: AppDatabase,
        inputUri: Uri
    ): Result<BackupRestoreResult> = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.cacheDir, "backup_restore_${UUID.randomUUID()}").apply { mkdirs() }
            try {
                context.contentResolver.openInputStream(inputUri)?.use { input ->
                    ZipInputStream(input).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val outFile = File(tempDir, entry.name).canonicalFile
                                if (outFile.path.startsWith(tempDir.canonicalPath)) {
                                    outFile.parentFile?.mkdirs()
                                    outFile.outputStream().use { zis.copyTo(it) }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                } ?: throw IllegalStateException("No se pudo leer el backup")

                val manifestFile = File(tempDir, "rascore_backup.json")
                if (!manifestFile.exists()) {
                    throw IllegalArgumentException("Este archivo no es un backup válido de Rascore")
                }

                val manifest = json.decodeFromString<FullBackupManifest>(manifestFile.readText())
                val songsDir = File(context.filesDir, "songs").apply { mkdirs() }
                val oldToNewSongId = mutableMapOf<Long, Long>()

                manifest.songs.forEach { sDto ->
                    val srcFile = File(tempDir, sDto.xmlFileName)
                    if (srcFile.exists()) {
                        val destFile = File(songsDir, "${UUID.randomUUID()}.musicxml")
                        srcFile.copyTo(destFile, overwrite = true)
                        val newId = database.songDao().insertSong(
                            SongEntity(
                                title = sDto.title,
                                composer = sDto.composer,
                                originalFifths = sDto.originalFifths,
                                isMinor = sDto.isMinor,
                                localXmlPath = destFile.absolutePath
                            )
                        )
                        oldToNewSongId[sDto.oldId] = newId
                    }
                }

                var annotationsCount = 0
                manifest.annotations.forEach { aDto ->
                    val newSongId = oldToNewSongId[aDto.oldSongId] ?: return@forEach
                    val symType = runCatching { MusicSymbolType.valueOf(aDto.symbolTypeName) }.getOrNull()
                        ?: return@forEach
                    database.annotationDao().insert(
                        MeasureAnnotationEntity(
                            songId = newSongId,
                            measureNumber = aDto.measureNumber,
                            slotIndex = aDto.slotIndex,
                            symbolType = symType,
                            hasDot = aDto.hasDot,
                            hasTieToNext = aDto.hasTieToNext
                        )
                    )
                    annotationsCount++
                }

                var setlistsCount = 0
                manifest.setlists.forEach { slDto ->
                    val newSetlistId = database.setlistDao().insertSetlist(
                        SetlistEntity(
                            name = slDto.name,
                            sortMode = runCatching { SetlistSortMode.valueOf(slDto.sortMode) }
                                .getOrDefault(SetlistSortMode.CUSTOM)
                        )
                    )
                    slDto.items.forEach { itemDto ->
                        val newSongId = oldToNewSongId[itemDto.oldSongId] ?: return@forEach
                        database.setlistDao().insertSetlistItem(
                            SetlistItemEntity(
                                setlistId = newSetlistId,
                                songId = newSongId,
                                customOrderIndex = itemDto.customOrderIndex,
                                transposeSemitones = itemDto.transposeSemitones,
                                targetFifths = itemDto.targetFifths
                            )
                        )
                    }
                    setlistsCount++
                }

                BackupRestoreResult(
                    songsRestored = oldToNewSongId.size,
                    setlistsRestored = setlistsCount,
                    annotationsRestored = annotationsCount
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }
}
