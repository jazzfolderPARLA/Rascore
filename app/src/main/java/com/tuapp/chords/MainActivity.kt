package com.tuapp.chords

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.KeyEvent as AndroidKeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.MusicXmlParser
import com.tuapp.chords.parser.MusicXmlWriter
import com.tuapp.chords.parser.ParsedSong
import com.tuapp.chords.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator
import java.util.Locale

sealed interface AppRoute {
    data object Home : AppRoute
    data object Settings : AppRoute
    data class LibraryPager(val orderedSongs: List<SongEntity>, val initialIndex: Int) : AppRoute
    data class SetlistDetail(val setlistId: Long) : AppRoute
    data class SetlistPager(val setlistId: Long, val orderedSongs: List<SetlistSongDetail>, val initialIndex: Int) : AppRoute
}

sealed interface ExportRequest {
    data class SongPdf(val song: SongEntity, val shift: Int = 0, val fifths: Int? = null) : ExportRequest
    data class SongXml(val song: SongEntity, val shift: Int = 0, val fifths: Int? = null) : ExportRequest
    data class SongHtml(val song: SongEntity, val shift: Int = 0, val fifths: Int? = null) : ExportRequest
    data class SetlistPdf(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
    data class SetlistIndexPdf(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
    data class SetlistXmlZip(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
    data class SetlistBundle(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
    data class SetlistHtml(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
}

private val DarkStageColors = darkColorScheme(
    primary = Color(0xFFE66000), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF662A00), onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Color(0xFFFF8C24), background = Color(0xFF0A0A0D),
    surface = Color(0xFF121217), surfaceVariant = Color(0xFF1E1E26),
    onBackground = Color(0xFFF3F3F5), onSurface = Color(0xFFF3F3F5)
)

private val WarmPaperColors = lightColorScheme(
    primary = Color(0xFFE66000), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCC2), onPrimaryContainer = Color(0xFF331400),
    secondary = Color(0xFFB84D00), background = Color(0xFFF6F1E7),
    surface = Color(0xFFF6F1E7), surfaceVariant = Color(0xFFE9E1D2),
    onBackground = Color(0xFF23201B), onSurface = Color(0xFF23201B), onSurfaceVariant = Color(0xFF5C564D)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = AppDatabase.getInstance(applicationContext)
        val importManager = ImportManager(applicationContext, database)
        val settingsStore = SettingsStore(applicationContext)

        setContent {
            val settings by settingsStore.settings.collectAsState()
            val isSpanish = remember(settings.language) { resolveIsSpanish(settings.language) }
            val latestIsEs by rememberUpdatedState(isSpanish)
            val colorScheme = if (settings.theme == ReadingTheme.DARK_STAGE) DarkStageColors else WarmPaperColors

            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    val prefs = getSharedPreferences("rascore_prefs", MODE_PRIVATE)
                    val hasAsset = runCatching { assets.list("")?.contains("example.musicxml") == true }.getOrDefault(false)
                    if (hasAsset && !prefs.getBoolean("seeded_example_v1", false)) {
                        val bytes = assets.open("example.musicxml").readBytes()
                        val (parsed, plainXml) = MusicXmlParser.parseFromBytes(bytes, "example.musicxml")
                        val songsDir = File(filesDir, "songs").apply { mkdirs() }
                        val localFile = File(songsDir, "seed_example.musicxml").apply { writeText(plainXml) }
                        val existing = database.songDao().observeAllSongs().first().find { it.title == "example" }
                        if (existing == null) {
                            database.songDao().insertSong(
                                SongEntity(title = "example", composer = parsed.composer, originalFifths = parsed.originalFifths, isMinor = parsed.isMinor, localXmlPath = localFile.absolutePath)
                            )
                        } else File(existing.localXmlPath).writeText(plainXml)
                        prefs.edit().putBoolean("seeded_example_v1", true).apply()
                    }
                }
            }

            CompositionLocalProvider(LocalIsSpanish provides isSpanish) {
                MaterialTheme(colorScheme = colorScheme) {
                    var currentRoute by remember { mutableStateOf<AppRoute>(AppRoute.Home) }
                    var isBusy by remember { mutableStateOf(false) }
                    var activeBackupJob by remember { mutableStateOf<Job?>(null) }
                    var pendingFolderUri by remember { mutableStateOf<Uri?>(null) }
                    var pendingExport by remember { mutableStateOf<ExportRequest?>(null) }
                    var pendingImportSetlistId by remember { mutableStateOf<Long?>(null) }
                    var pendingImportFolderSetlistId by remember { mutableStateOf<Long?>(null) }
                    val scope = rememberCoroutineScope()

                    val openFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                        val targetSetlistId = pendingImportSetlistId; pendingImportSetlistId = null
                        if (uris.isNotEmpty()) {
                            isBusy = true
                            scope.launch {
                                val res = if (targetSetlistId != null) importManager.importDocumentsIntoSetlist(uris, targetSetlistId) else importManager.importDocuments(uris)
                                isBusy = false; val es = latestIsEs
                                val base = when {
                                    targetSetlistId != null -> trS(es, "Importadas ${res.songsImported} canciones al setlist", "Imported ${res.songsImported} songs to setlist")
                                    res.setlistsImported > 0 -> trS(es, "Importadas ${res.songsImported} canciones y ${res.setlistsImported} setlist(s)", "Imported ${res.songsImported} songs and ${res.setlistsImported} setlist(s)")
                                    else -> trS(es, "Importadas ${res.songsImported} canciones", "Imported ${res.songsImported} songs")
                                }
                                Toast.makeText(this@MainActivity, buildImportMessage(base, res, es), Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    val openFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                        val targetSetlistId = pendingImportFolderSetlistId; pendingImportFolderSetlistId = null
                        if (uri != null) {
                            if (targetSetlistId != null) {
                                isBusy = true
                                scope.launch {
                                    val res = importManager.importFolderIntoSetlist(uri, targetSetlistId); isBusy = false
                                    val es = latestIsEs
                                    val base = trS(es, "Importadas ${res.songsImported} canciones al setlist", "Imported ${res.songsImported} songs to setlist")
                                    Toast.makeText(this@MainActivity, buildImportMessage(base, res, es), Toast.LENGTH_LONG).show()
                                }
                            } else pendingFolderUri = uri
                        }
                    }

                    val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { outUri ->
                        val req = pendingExport; pendingExport = null
                        if (outUri != null && req != null) {
                            isBusy = true
                            scope.launch {
                                val res = when (req) {
                                    is ExportRequest.SetlistIndexPdf -> PdfExporter.exportSetlistIndexPdf(this@MainActivity, req.setlist.name, req.items ?: resolveOrderedSetlistItems(database, req.setlist), settings.instrument, outUri)
                                    is ExportRequest.SongPdf -> PdfExporter.exportToPdf(this@MainActivity, database, listOf(PdfSongInput(req.song, req.shift, req.fifths)), settings.instrument, outUri)
                                    is ExportRequest.SetlistPdf -> PdfExporter.exportToPdf(this@MainActivity, database, (req.items ?: resolveOrderedSetlistItems(database, req.setlist)).map { PdfSongInput(it.song, it.item.transposeSemitones, it.item.targetFifths) }, settings.instrument, outUri)
                                    else -> Result.success(Unit)
                                }
                                isBusy = false; val es = latestIsEs
                                Toast.makeText(this@MainActivity, if (res.isSuccess) trS(es, "PDF exportado", "PDF exported") else trS(es, "Error PDF: ${res.exceptionOrNull()?.localizedMessage}", "PDF error: ${res.exceptionOrNull()?.localizedMessage}"), Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    val exportXmlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/xml")) { outUri ->
                        val req = pendingExport; pendingExport = null
                        if (outUri != null && req is ExportRequest.SongXml) {
                            isBusy = true
                            scope.launch {
                                val res = MusicXmlExporter.exportSongAsMusicXml(this@MainActivity, req.song, req.shift, req.fifths, settings.instrument, outUri)
                                isBusy = false; val es = latestIsEs
                                Toast.makeText(this@MainActivity, if (res.isSuccess) trS(es, "MusicXML exportado", "MusicXML exported") else trS(es, "Error XML: ${res.exceptionOrNull()?.localizedMessage}", "XML error: ${res.exceptionOrNull()?.localizedMessage}"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    val exportHtmlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { outUri ->
                        val req = pendingExport; pendingExport = null
                        if (outUri != null && req != null) {
                            isBusy = true
                            scope.launch {
                                val res = when (req) {
                                    is ExportRequest.SongHtml -> HtmlExporter.exportSongAsHtml(this@MainActivity, req.song, req.shift, req.fifths, settings.instrument, outUri)
                                    is ExportRequest.SetlistHtml -> HtmlExporter.exportSetlistAsHtml(this@MainActivity, req.setlist.name, req.items ?: resolveOrderedSetlistItems(database, req.setlist), settings.instrument, outUri)
                                    else -> Result.success(Unit)
                                }
                                isBusy = false; val es = latestIsEs
                                Toast.makeText(this@MainActivity, if (res.isSuccess) trS(es, "HTML exportado", "HTML exported") else trS(es, "Error HTML: ${res.exceptionOrNull()?.localizedMessage}", "HTML error: ${res.exceptionOrNull()?.localizedMessage}"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    val exportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { outUri ->
                        val req = pendingExport; pendingExport = null
                        if (outUri != null && req != null) {
                            isBusy = true
                            scope.launch {
                                val res = when (req) {
                                    is ExportRequest.SetlistXmlZip -> MusicXmlExporter.exportSetlistSongsAsMusicXmlZip(this@MainActivity, req.items ?: resolveOrderedSetlistItems(database, req.setlist), settings.instrument, outUri)
                                    is ExportRequest.SetlistBundle -> SetlistExporter.exportSetlistToZip(this@MainActivity, database, req.setlist, req.items ?: resolveOrderedSetlistItems(database, req.setlist), outUri)
                                    else -> Result.success(Unit)
                                }
                                isBusy = false; val es = latestIsEs
                                Toast.makeText(this@MainActivity, if (res.isSuccess) trS(es, "ZIP exportado", "ZIP exported") else trS(es, "Error ZIP: ${res.exceptionOrNull()?.localizedMessage}", "ZIP error: ${res.exceptionOrNull()?.localizedMessage}"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    val createBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { outUri ->
                        if (outUri != null) {
                            isBusy = true
                            activeBackupJob = scope.launch {
                                val res = BackupManager.exportFullBackup(this@MainActivity, database, outUri)
                                isBusy = false; activeBackupJob = null; val es = latestIsEs
                                Toast.makeText(this@MainActivity, if (res.isSuccess) trS(es, "Copia de seguridad guardada", "Backup saved") else "Error: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    val restoreBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { inUri ->
                        if (inUri != null) {
                            isBusy = true
                            activeBackupJob = scope.launch {
                                val res = BackupManager.restoreFullBackup(this@MainActivity, database, inUri)
                                isBusy = false; activeBackupJob = null; val es = latestIsEs
                                val msg = res.fold(
                                    onSuccess = { r -> trS(es, "Restauradas ${r.songsRestored} canciones y ${r.setlistsRestored} setlists", "Restored ${r.songsRestored} songs and ${r.setlistsRestored} setlists") },
                                    onFailure = { e -> trS(es, "Error al restaurar: ${e.localizedMessage}", "Restore error: ${e.localizedMessage}") }
                                )
                                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    }

                    fun safeFile(name: String) = name.replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_-]"), "_").take(45)

                    fun saveBackupToDownloads(rawName: String) {
                        val clean = if (rawName.endsWith(".zip", ignoreCase = true)) rawName else "$rawName.zip"
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            isBusy = true
                            activeBackupJob = scope.launch {
                                val es = latestIsEs
                                val res = withContext(Dispatchers.IO) {
                                    val values = ContentValues().apply {
                                        put(MediaStore.Downloads.DISPLAY_NAME, clean)
                                        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/RaScore")
                                    }
                                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                                        ?: return@withContext Result.failure(IllegalStateException(trS(es, "No se pudo crear el archivo en Descargas", "Could not create file in Downloads")))
                                    val backupRes = BackupManager.exportFullBackup(this@MainActivity, database, uri)
                                    if (backupRes.isFailure) runCatching { contentResolver.delete(uri, null, null) }
                                    backupRes
                                }
                                isBusy = false; activeBackupJob = null
                                Toast.makeText(this@MainActivity, if (res.isSuccess) trS(es, "Copia guardada en Descargas/RaScore/$clean", "Backup saved in Downloads/RaScore/$clean") else "Error: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        } else createBackupLauncher.launch(clean)
                    }

                    BackHandler(enabled = currentRoute != AppRoute.Home) {
                        currentRoute = when (val route = currentRoute) {
                            is AppRoute.SetlistPager -> AppRoute.SetlistDetail(route.setlistId)
                            is AppRoute.SetlistDetail, is AppRoute.LibraryPager, AppRoute.Settings -> AppRoute.Home
                            AppRoute.Home -> AppRoute.Home
                        }
                    }

                    when (val route = currentRoute) {
                        AppRoute.Home -> HomeScreen(
                            database = database, settings = settings, isImporting = isBusy,
                            onOpenSongAtIndex = { list, idx -> currentRoute = AppRoute.LibraryPager(list, idx) },
                            onOpenSetlist = { currentRoute = AppRoute.SetlistDetail(it.id) },
                            onOpenSettings = { currentRoute = AppRoute.Settings },
                            onSongsSortChange = { settingsStore.setSongsSortMode(it) },
                            onSetlistsSortChange = { settingsStore.setSetlistsSortMode(it) },
                            onImportFilesClick = { pendingImportSetlistId = null; openFilesLauncher.launch(arrayOf("*/*")) },
                            onImportFolderClick = { pendingImportFolderSetlistId = null; openFolderLauncher.launch(null) },
                            onExportSongPdf = { s -> pendingExport = ExportRequest.SongPdf(s); exportPdfLauncher.launch("${safeFile(s.title)}.pdf") },
                            onExportSongXml = { s -> pendingExport = ExportRequest.SongXml(s); exportXmlLauncher.launch("${safeFile(s.title)}.musicxml") },
                            onExportSetlistPdf = { sl -> pendingExport = ExportRequest.SetlistPdf(sl); exportPdfLauncher.launch("${safeFile(sl.name)}.pdf") },
                            onExportSetlistIndexPdf = { sl -> pendingExport = ExportRequest.SetlistIndexPdf(sl); exportPdfLauncher.launch("${safeFile(sl.name)}_List.pdf") },
                            onExportSetlistXmlZip = { sl -> pendingExport = ExportRequest.SetlistXmlZip(sl); exportZipLauncher.launch("${safeFile(sl.name)}_MusicXML.zip") },
                            onExportSetlistBundle = { sl -> pendingExport = ExportRequest.SetlistBundle(sl); exportZipLauncher.launch("${safeFile(sl.name)}.zip") }
                        )

                        AppRoute.Settings -> SettingsScreen(
                            settings = settings, isBackingUp = isBusy, onBack = { currentRoute = AppRoute.Home },
                            onSelectTheme = { settingsStore.setTheme(it) }, onSelectInstrument = { settingsStore.setInstrument(it) },
                            onSelectLanguage = { settingsStore.setLanguage(it) },
                            onCreateBackupClick = { f -> createBackupLauncher.launch(if (f.endsWith(".zip", true)) f else "$f.zip") },
                            onSaveBackupToDownloads = { f -> saveBackupToDownloads(f) },
                            onRestoreBackupClick = { restoreBackupLauncher.launch(arrayOf("application/zip", "*/*")) },
                            onCancelBackupClick = { activeBackupJob?.cancel(); activeBackupJob = null; isBusy = false; Toast.makeText(this@MainActivity, trS(latestIsEs, "Operación cancelada", "Operation cancelled"), Toast.LENGTH_SHORT).show() },
                            onTogglePedalEnabled = { settingsStore.setPedalEnabled(it) },
                            onSetPedalPrevKey = { settingsStore.setPedalPrevKeyCode(it) },
                            onSetPedalNextKey = { settingsStore.setPedalNextKeyCode(it) },
                            onResetPedalKeys = { settingsStore.resetPedalKeys() }
                        )

                        is AppRoute.LibraryPager -> LibraryPagerViewer(
                            songs = route.orderedSongs, initialIndex = route.initialIndex, database = database, settings = settings, onBack = { currentRoute = AppRoute.Home },
                            onExportPdf = { s, shift, fifths -> pendingExport = ExportRequest.SongPdf(s, shift, fifths); exportPdfLauncher.launch("${safeFile(s.title)}.pdf") },
                            onExportXml = { s, shift, fifths -> pendingExport = ExportRequest.SongXml(s, shift, fifths); exportXmlLauncher.launch("${safeFile(s.title)}.musicxml") },
                            onExportHtml = { s, shift, fifths -> pendingExport = ExportRequest.SongHtml(s, shift, fifths); exportHtmlLauncher.launch("${safeFile(s.title)}.html") }
                        )

                        is AppRoute.SetlistDetail -> SetlistDetailScreen(
                            setlistId = route.setlistId, database = database, isBusy = isBusy, onBack = { currentRoute = AppRoute.Home },
                            onOpenSongAtIndex = { ordered, index -> currentRoute = AppRoute.SetlistPager(route.setlistId, ordered, index) },
                            onImportFilesToSetlist = { id -> pendingImportSetlistId = id; openFilesLauncher.launch(arrayOf("*/*")) },
                            onImportFolderToSetlist = { id -> pendingImportFolderSetlistId = id; openFolderLauncher.launch(null) },
                            onExportSetlistBundle = { sl, items -> pendingExport = ExportRequest.SetlistBundle(sl, items); exportZipLauncher.launch("${safeFile(sl.name)}.zip") },
                            onExportSetlistPdf = { sl, items -> pendingExport = ExportRequest.SetlistPdf(sl, items); exportPdfLauncher.launch("${safeFile(sl.name)}.pdf") },
                            onExportSetlistIndexPdf = { sl, items -> pendingExport = ExportRequest.SetlistIndexPdf(sl, items); exportPdfLauncher.launch("${safeFile(sl.name)}_List.pdf") },
                            onExportSetlistXmlZip = { sl, items -> pendingExport = ExportRequest.SetlistXmlZip(sl, items); exportZipLauncher.launch("${safeFile(sl.name)}_MusicXML.zip") },
                            onExportSongPdf = { d -> pendingExport = ExportRequest.SongPdf(d.song, d.item.transposeSemitones, d.item.targetFifths); exportPdfLauncher.launch("${safeFile(d.song.title)}.pdf") },
                            onExportSongXml = { d -> pendingExport = ExportRequest.SongXml(d.song, d.item.transposeSemitones, d.item.targetFifths); exportXmlLauncher.launch("${safeFile(d.song.title)}.musicxml") }
                        )

                        is AppRoute.SetlistPager -> SetlistPagerScreen(
                            songsInSetlist = route.orderedSongs, initialSongIndex = route.initialIndex, database = database, settings = settings, onBack = { currentRoute = AppRoute.SetlistDetail(route.setlistId) },
                            onExportSongPdf = { s, shift, fifths -> pendingExport = ExportRequest.SongPdf(s, shift, fifths); exportPdfLauncher.launch("${safeFile(s.title)}.pdf") },
                            onExportSongXml = { s, shift, fifths -> pendingExport = ExportRequest.SongXml(s, shift, fifths); exportXmlLauncher.launch("${safeFile(s.title)}.musicxml") }
                        )
                    }

                    pendingFolderUri?.let { treeUri ->
                        AlertDialog(
                            onDismissRequest = { pendingFolderUri = null },
                            title = { Text(tr("Importar carpeta", "Import folder")) },
                            text = { Text(tr("¿Quieres crear también un Setlist automático con las canciones de esta carpeta?", "Do you also want to create an automatic Setlist with the songs in this folder?")) },
                            confirmButton = {
                                Button({
                                    pendingFolderUri = null; isBusy = true
                                    scope.launch {
                                        val res = importManager.importFolderCollection(treeUri, true); isBusy = false
                                        val es = latestIsEs
                                        val base = trS(es, "Importadas ${res.songsImported} canciones y creado el Setlist", "Imported ${res.songsImported} songs and created the Setlist")
                                        Toast.makeText(this@MainActivity, buildImportMessage(base, res, es), Toast.LENGTH_LONG).show()
                                    }
                                }) { Text(tr("Sí, crear Setlist", "Yes, create Setlist")) }
                            },
                            dismissButton = {
                                TextButton({
                                    pendingFolderUri = null; isBusy = true
                                    scope.launch {
                                        val res = importManager.importFolderCollection(treeUri, false); isBusy = false
                                        val es = latestIsEs
                                        val base = trS(es, "Importadas ${res.songsImported} canciones a Biblioteca", "Imported ${res.songsImported} songs to Library")
                                        Toast.makeText(this@MainActivity, buildImportMessage(base, res, es), Toast.LENGTH_LONG).show()
                                    }
                                }) { Text(tr("Solo Biblioteca", "Library only")) }
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun buildImportMessage(base: String, res: ImportResult, isEs: Boolean): String {
    val parts = mutableListOf(base)
    if (res.warnings.isNotEmpty()) {
        parts.add(
            trS(
                isEs,
                "⚠ ${res.warnings.size} sin acordes (<harmony>)",
                "⚠ ${res.warnings.size} without chords (<harmony>)"
            )
        )
    }
    if (res.errors.isNotEmpty()) {
        parts.add(
            trS(
                isEs,
                "✕ ${res.errors.size} error(es)",
                "✕ ${res.errors.size} error(s)"
            )
        )
    }
    return parts.joinToString("\n")
}

private suspend fun resolveOrderedSetlistItems(database: AppDatabase, setlist: SetlistEntity): List<SetlistSongDetail> {
    val raw = database.setlistDao().observeSetlistItems(setlist.id).first()
    val collator = Collator.getInstance(Locale.getDefault())
    return when (setlist.sortMode) {
        SetlistSortMode.ALPHABETICAL -> raw.sortedWith { a, b -> collator.compare(a.song.title, b.song.title) }
        SetlistSortMode.ALPHABETICAL_DESC -> raw.sortedWith { a, b -> collator.compare(b.song.title, a.song.title) }
        SetlistSortMode.CUSTOM -> raw.sortedBy { it.item.customOrderIndex }
    }
}

@Composable
private fun LibraryPagerViewer(
    songs: List<SongEntity>, initialIndex: Int, database: AppDatabase, settings: AppSettings,
    onBack: () -> Unit,
    onExportPdf: (SongEntity, Int, Int) -> Unit,
    onExportXml: (SongEntity, Int, Int) -> Unit,
    onExportHtml: (SongEntity, Int, Int) -> Unit
) {
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0)), pageCount = { songs.size })
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(settings.pedalEnabled) {
        if (settings.pedalEnabled) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (!settings.pedalEnabled) return@onKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (event.nativeKeyEvent.repeatCount > 0) return@onKeyEvent false

                val keyCode = event.nativeKeyEvent.keyCode
                val isPrev = if (settings.pedalPrevKeyCode != 0) {
                    keyCode == settings.pedalPrevKeyCode
                } else {
                    keyCode == AndroidKeyEvent.KEYCODE_PAGE_UP ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP ||
                        keyCode == AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS
                }
                val isNext = if (settings.pedalNextKeyCode != 0) {
                    keyCode == settings.pedalNextKeyCode
                } else {
                    keyCode == AndroidKeyEvent.KEYCODE_PAGE_DOWN ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN ||
                        keyCode == AndroidKeyEvent.KEYCODE_MEDIA_NEXT
                }

                when {
                    isPrev && pagerState.currentPage > 0 -> {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        true
                    }
                    isNext && pagerState.currentPage < songs.lastIndex -> {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        true
                    }
                    isPrev || isNext -> true
                    else -> false
                }
            }
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val songEntity = songs[page]
            val parsedSong by produceState<ParsedSong?>(initialValue = null, key1 = songEntity.id) {
                value = withContext(Dispatchers.IO) {
                    val file = File(songEntity.localXmlPath)
                    if (file.exists()) MusicXmlParser.parseFromBytes(file.readBytes(), file.name).first else null
                }
            }
            val annotations by database.annotationDao().observeAnnotationsForSong(songEntity.id).collectAsState(initial = emptyList())
            val measureGrids by database.measureGridDao().observeGridsForSong(songEntity.id).collectAsState(initial = emptyList())

            val current = parsedSong
            if (current == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                ChordSheetScreen(
                    song = current, annotations = annotations, measureGrids = measureGrids, settings = settings,
                    initialTransposeSemitones = 0, initialTargetFifths = songEntity.originalFifths,
                    setlistPositionLabel = null, onBack = onBack, onSaveTranspose = { _, _ -> },
                    onSaveAnnotation = { mNum, slotIdx, sym, hasDot, hasTie -> scope.launch(Dispatchers.IO) { database.annotationDao().upsertAnnotation(songEntity.id, mNum, slotIdx, sym, hasDot, hasTie) } },
                    onDeleteAnnotation = { mNum, slotIdx -> scope.launch(Dispatchers.IO) { database.annotationDao().deleteSlot(songEntity.id, mNum, slotIdx) } },
                    onSaveMeasureAnnotations = { mNum, slotCount, items -> scope.launch(Dispatchers.IO) { database.measureGridDao().setMeasureGrid(MeasureGridEntity(songEntity.id, mNum, slotCount)); database.annotationDao().replaceMeasureAnnotations(songEntity.id, mNum, items) } },
                    onChangeMeasureSlots = { mNum, count -> scope.launch(Dispatchers.IO) { database.measureGridDao().setMeasureGrid(MeasureGridEntity(songEntity.id, mNum, count)); database.annotationDao().trimSlotsAbove(songEntity.id, mNum, count) } },
                    onSaveFullSong = { updatedSong -> scope.launch(Dispatchers.IO) { MusicXmlWriter.writeSongToFile(updatedSong, songEntity.localXmlPath); database.songDao().updateSong(songEntity.copy(title = updatedSong.title, composer = updatedSong.composer, originalFifths = updatedSong.originalFifths, isMinor = updatedSong.isMinor)) } },
                    onSaveFullSongWithExtras = { updatedSong, updatedAnns, updatedGrids -> scope.launch(Dispatchers.IO) { MusicXmlWriter.writeSongToFile(updatedSong, songEntity.localXmlPath); database.songDao().updateSong(songEntity.copy(title = updatedSong.title, composer = updatedSong.composer, originalFifths = updatedSong.originalFifths, isMinor = updatedSong.isMinor)); database.annotationDao().replaceAllForSong(songEntity.id, updatedAnns); database.measureGridDao().replaceAllForSong(songEntity.id, updatedGrids) } },
                    onExportPdf = { shift, fifths -> onExportPdf(songEntity, shift, fifths) },
                    onExportXml = { shift, fifths -> onExportXml(songEntity, shift, fifths) },
                    onExportHtml = { shift, fifths -> onExportHtml(songEntity, shift, fifths) }
                )
            }
        }
    }
}
