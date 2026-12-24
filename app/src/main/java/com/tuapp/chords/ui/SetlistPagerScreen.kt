package com.tuapp.chords.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.tuapp.chords.parser.ChordHtmlParser
import com.tuapp.chords.parser.MusicXmlParser
import com.tuapp.chords.parser.ParsedSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

@Serializable
data class SetlistBundleManifest(
    val setlistName: String,
    val sortMode: String = "CUSTOM",
    val items: List<SetlistBundleItem>
)

@Serializable
data class SetlistBundleItem(
    val fileName: String,
    val orderIndex: Int,
    val transposeSemitones: Int = 0,
    val targetFifths: Int? = null,
    val annotations: List<AnnotationDto> = emptyList()
)

@Serializable
data class AnnotationDto(
    val measureNumber: Int,
    val slotIndex: Int,
    val symbolTypeName: String,
    val hasDot: Boolean = false,
    val hasTieToNext: Boolean = false
)

data class ImportResult(
    val songsImported: Int = 0,
    val setlistsImported: Int = 0,
    val errors: List<String> = emptyList()
)

class ImportManager(
    private val context: Context,
    private val database: AppDatabase
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun importDocuments(uris: List<Uri>, createSetlistFromZip: Boolean = true): ImportResult =
        withContext(Dispatchers.IO) {
            var totalSongs = 0
            var totalSetlists = 0
            val errors = mutableListOf<String>()

            for (uri in uris) {
                val name = getDisplayName(uri) ?: "archivo_${System.currentTimeMillis()}"
                try {
                    when {
                        name.endsWith(".zip", ignoreCase = true) -> {
                            val zipResult = importZipArchive(uri, name.substringBeforeLast("."), createSetlistFromZip)
                            totalSongs += zipResult.songsImported
                            totalSetlists += zipResult.setlistsImported
                            errors.addAll(zipResult.errors)
                        }
                        isHtmlFile(name) -> {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalStateException("No se pudo abrir $name")
                            val htmlResult = importHtmlBytes(bytes, name, createSetlistForPlaylist = true)
                            totalSongs += htmlResult.songsImported
                            totalSetlists += htmlResult.setlistsImported
                            errors.addAll(htmlResult.errors)
                        }
                        isMusicXmlFile(name) -> {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalStateException("No se pudo abrir $name")
                            saveSingleSong(bytes, name)
                            totalSongs++
                        }
                    }
                } catch (e: Exception) {
                    errors.add("$name: ${e.localizedMessage ?: "Error desconocido"}")
                }
            }
            ImportResult(totalSongs, totalSetlists, errors)
        }

    suspend fun importDocumentsIntoSetlist(uris: List<Uri>, setlistId: Long): ImportResult =
        withContext(Dispatchers.IO) {
            val importedIds = mutableListOf<Long>()
            val errors = mutableListOf<String>()

            for (uri in uris) {
                val name = getDisplayName(uri) ?: "archivo_${System.currentTimeMillis()}"
                try {
                    when {
                        name.endsWith(".zip", ignoreCase = true) -> {
                            val ids = importZipReturningIds(uri)
                            importedIds.addAll(ids.first)
                            errors.addAll(ids.second)
                        }
                        isHtmlFile(name) -> {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalStateException("No se pudo abrir $name")
                            val bundle = ChordHtmlParser.parseHtmlBytes(bytes, name)
                            bundle.songs.forEach { (parsed, plainXml) ->
                                importedIds.add(saveParsedSong(parsed, plainXml))
                            }
                        }
                        isMusicXmlFile(name) -> {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalStateException("No se pudo abrir $name")
                            importedIds.add(saveSingleSong(bytes, name))
                        }
                    }
                } catch (e: Exception) {
                    errors.add("$name: ${e.localizedMessage ?: "Error desconocido"}")
                }
            }

            if (importedIds.isNotEmpty()) {
                var nextIdx = database.setlistDao().getNextOrderIndex(setlistId)
                importedIds.forEach { songId ->
                    database.setlistDao().insertSetlistItem(
                        SetlistItemEntity(setlistId = setlistId, songId = songId, customOrderIndex = nextIdx++)
                    )
                }
            }

            ImportResult(songsImported = importedIds.size, setlistsImported = 0, errors = errors)
        }

    suspend fun importFolderCollection(
        treeUri: Uri,
        createSetlistWithFolderName: Boolean
    ): ImportResult = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: return@withContext ImportResult(errors = listOf("Carpeta inaccesible"))

        val musicFiles = mutableListOf<DocumentFile>()
        collectMusicFilesRecursively(rootDoc, musicFiles)

        var totalSongs = 0
        var setlistsCreated = 0
        val errors = mutableListOf<String>()
        val importedSongIds = mutableListOf<Long>()

        for (doc in musicFiles) {
            val fileName = doc.name ?: continue
            try {
                val bytes = context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() } ?: continue
                if (isHtmlFile(fileName)) {
                    val bundle = ChordHtmlParser.parseHtmlBytes(bytes, fileName)
                    bundle.songs.forEach { (parsed, plainXml) ->
                        importedSongIds.add(saveParsedSong(parsed, plainXml))
                        totalSongs++
                    }
                } else {
                    importedSongIds.add(saveSingleSong(bytes, fileName))
                    totalSongs++
                }
            } catch (e: Exception) {
                errors.add("$fileName: ${e.localizedMessage}")
            }
        }

        if (createSetlistWithFolderName && importedSongIds.isNotEmpty()) {
            val folderName = rootDoc.name ?: "Colección importada"
            createSetlistWithSongs(folderName, importedSongIds)
            setlistsCreated = 1
        }

        ImportResult(totalSongs, setlistsCreated, errors)
    }

    suspend fun importFolderIntoSetlist(treeUri: Uri, setlistId: Long): ImportResult =
        withContext(Dispatchers.IO) {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return@withContext ImportResult(errors = listOf("Carpeta inaccesible"))

            val musicFiles = mutableListOf<DocumentFile>()
            collectMusicFilesRecursively(rootDoc, musicFiles)

            val importedSongIds = mutableListOf<Long>()
            val errors = mutableListOf<String>()

            for (doc in musicFiles) {
                val fileName = doc.name ?: continue
                try {
                    val bytes = context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() } ?: continue
                    if (isHtmlFile(fileName)) {
                        val bundle = ChordHtmlParser.parseHtmlBytes(bytes, fileName)
                        bundle.songs.forEach { (parsed, plainXml) ->
                            importedSongIds.add(saveParsedSong(parsed, plainXml))
                        }
                    } else {
                        importedSongIds.add(saveSingleSong(bytes, fileName))
                    }
                } catch (e: Exception) {
                    errors.add("$fileName: ${e.localizedMessage}")
                }
            }

            if (importedSongIds.isNotEmpty()) {
                var nextIdx = database.setlistDao().getNextOrderIndex(setlistId)
                importedSongIds.forEach { songId ->
                    database.setlistDao().insertSetlistItem(
                        SetlistItemEntity(setlistId = setlistId, songId = songId, customOrderIndex = nextIdx++)
                    )
                }
            }

            ImportResult(songsImported = importedSongIds.size, setlistsImported = 0, errors = errors)
        }

    private suspend fun importHtmlBytes(
        bytes: ByteArray,
        fileName: String,
        createSetlistForPlaylist: Boolean
    ): ImportResult {
        val bundle = ChordHtmlParser.parseHtmlBytes(bytes, fileName)
        if (bundle.songs.isEmpty()) {
            return ImportResult(errors = listOf("$fileName: no se encontraron partituras compatibles"))
        }
        val ids = bundle.songs.map { (parsed, plainXml) -> saveParsedSong(parsed, plainXml) }
        var setlists = 0
        if (createSetlistForPlaylist && ids.size > 1) {
            val setlistName = bundle.playlistName?.ifBlank { null } ?: fileName.substringBeforeLast(".")
            createSetlistWithSongs(setlistName, ids)
            setlists = 1
        }
        return ImportResult(songsImported = ids.size, setlistsImported = setlists)
    }

    private suspend fun importZipReturningIds(zipUri: Uri): Pair<List<Long>, List<String>> {
        val tempDir = File(context.cacheDir, "zip_import_${UUID.randomUUID()}").apply { mkdirs() }
        return try {
            context.contentResolver.openInputStream(zipUri)?.use { input ->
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
            }
            val files = tempDir.walkTopDown().filter {
                it.isFile && (isMusicXmlFile(it.name) || isHtmlFile(it.name))
            }.toList()
            val importedIds = mutableListOf<Long>()
            val errors = mutableListOf<String>()
            for (file in files) {
                try {
                    if (isHtmlFile(file.name)) {
                        val bundle = ChordHtmlParser.parseHtmlBytes(file.readBytes(), file.name)
                        bundle.songs.forEach { (parsed, plainXml) ->
                            importedIds.add(saveParsedSong(parsed, plainXml))
                        }
                    } else {
                        importedIds.add(saveSingleSong(file.readBytes(), file.name))
                    }
                } catch (e: Exception) {
                    errors.add("${file.name}: ${e.localizedMessage}")
                }
            }
            importedIds to errors
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private suspend fun importZipArchive(
        zipUri: Uri,
        zipTitle: String,
        createSetlistIfCollection: Boolean
    ): ImportResult {
        val tempDir = File(context.cacheDir, "zip_import_${UUID.randomUUID()}").apply { mkdirs() }
        return try {
            context.contentResolver.openInputStream(zipUri)?.use { input ->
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
            }

            val manifestFile = File(tempDir, "setlist.json")
            if (manifestFile.exists()) {
                val manifest = json.decodeFromString<SetlistBundleManifest>(manifestFile.readText())
                importManifestSetlist(tempDir, manifest)
            } else {
                val files = tempDir.walkTopDown().filter {
                    it.isFile && (isMusicXmlFile(it.name) || isHtmlFile(it.name))
                }.toList()
                val importedIds = mutableListOf<Long>()
                val errors = mutableListOf<String>()

                for (file in files) {
                    try {
                        if (isHtmlFile(file.name)) {
                            val bundle = ChordHtmlParser.parseHtmlBytes(file.readBytes(), file.name)
                            bundle.songs.forEach { (parsed, plainXml) ->
                                importedIds.add(saveParsedSong(parsed, plainXml))
                            }
                        } else {
                            importedIds.add(saveSingleSong(file.readBytes(), file.name))
                        }
                    } catch (e: Exception) {
                        errors.add("${file.name}: ${e.localizedMessage}")
                    }
                }

                var setlists = 0
                if (createSetlistIfCollection && importedIds.isNotEmpty()) {
                    createSetlistWithSongs(zipTitle, importedIds)
                    setlists = 1
                }
                ImportResult(importedIds.size, setlists, errors)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private suspend fun importManifestSetlist(
        baseDir: File,
        manifest: SetlistBundleManifest
    ): ImportResult {
        val setlistId = database.setlistDao().insertSetlist(
            SetlistEntity(
                name = manifest.setlistName,
                sortMode = runCatching { SetlistSortMode.valueOf(manifest.sortMode) }
                    .getOrDefault(SetlistSortMode.CUSTOM)
            )
        )

        var songsCount = 0
        val errors = mutableListOf<String>()

        manifest.items.sortedBy { it.orderIndex }.forEach { item ->
            val songFile = File(baseDir, item.fileName)
            if (songFile.exists()) {
                try {
                    val songId = saveSingleSong(songFile.readBytes(), songFile.name)
                    database.setlistDao().insertSetlistItem(
                        SetlistItemEntity(
                            setlistId = setlistId,
                            songId = songId,
                            customOrderIndex = item.orderIndex,
                            transposeSemitones = item.transposeSemitones,
                            targetFifths = item.targetFifths
                        )
                    )
                    item.annotations.forEach { ann ->
                        val symType = runCatching { MusicSymbolType.valueOf(ann.symbolTypeName) }.getOrNull()
                        if (symType != null) {
                            database.annotationDao().insert(
                                MeasureAnnotationEntity(
                                    songId = songId,
                                    measureNumber = ann.measureNumber,
                                    slotIndex = ann.slotIndex,
                                    symbolType = symType,
                                    hasDot = ann.hasDot,
                                    hasTieToNext = ann.hasTieToNext
                                )
                            )
                        }
                    }
                    songsCount++
                } catch (e: Exception) {
                    errors.add("${item.fileName}: ${e.localizedMessage}")
                }
            } else {
                errors.add("Falta ${item.fileName}")
            }
        }

        return ImportResult(songsImported = songsCount, setlistsImported = 1, errors = errors)
    }

    private suspend fun saveSingleSong(rawBytes: ByteArray, fileName: String): Long {
        val (parsed, plainXml) = MusicXmlParser.parseFromBytes(rawBytes, fileName)
        return saveParsedSong(parsed, plainXml)
    }

    private suspend fun saveParsedSong(parsed: ParsedSong, plainXml: String): Long {
        val songsDir = File(context.filesDir, "songs").apply { mkdirs() }
        val localFile = File(songsDir, "${UUID.randomUUID()}.musicxml")
        localFile.writeText(plainXml)
        val nextIdx = database.songDao().getNextSongOrderIndex()

        return database.songDao().insertSong(
            SongEntity(
                title = parsed.title,
                composer = parsed.composer,
                originalFifths = parsed.originalFifths,
                isMinor = parsed.isMinor,
                localXmlPath = localFile.absolutePath,
                customOrderIndex = nextIdx
            )
        )
    }

    private suspend fun createSetlistWithSongs(name: String, songIds: List<Long>) {
        val nextIdx = database.setlistDao().getNextSetlistOrderIndex()
        val setlistId = database.setlistDao().insertSetlist(SetlistEntity(name = name, customOrderIndex = nextIdx))
        songIds.forEachIndexed { index, songId ->
            database.setlistDao().insertSetlistItem(
                SetlistItemEntity(
                    setlistId = setlistId,
                    songId = songId,
                    customOrderIndex = index
                )
            )
        }
    }

    private fun collectMusicFilesRecursively(dir: DocumentFile, out: MutableList<DocumentFile>) {
        dir.listFiles().forEach { file ->
            if (file.isDirectory) {
                collectMusicFilesRecursively(file, out)
            } else if (file.isFile && (isMusicXmlFile(file.name ?: "") || isHtmlFile(file.name ?: ""))) {
                out.add(file)
            }
        }
    }

    private fun isMusicXmlFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".xml") || lower.endsWith(".musicxml") || lower.endsWith(".mxl")
    }

    private fun isHtmlFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".html") || lower.endsWith(".htm")
    }

    private fun getDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && index != -1) cursor.getString(index) else null
        }
    }
}
