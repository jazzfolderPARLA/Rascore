package com.tuapp.chords

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.MusicXmlParser
import com.tuapp.chords.parser.ParsedSong
import com.tuapp.chords.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface AppRoute {
    data object Home : AppRoute
    data object Settings : AppRoute
    data class SingleSong(val song: SongEntity) : AppRoute
    data class SetlistDetail(val setlistId: Long) : AppRoute
    data class SetlistPager(val setlistId: Long, val orderedSongs: List<SetlistSongDetail>, val initialIndex: Int) : AppRoute
}

sealed interface ExportRequest {
    data class SongPdf(val song: SongEntity, val shift: Int = 0, val fifths: Int? = null) : ExportRequest
    data class SongXml(val song: SongEntity, val shift: Int = 0, val fifths: Int? = null) : ExportRequest
    data class SetlistPdf(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
    data class SetlistXmlZip(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
    data class SetlistBundle(val setlist: SetlistEntity, val items: List<SetlistSongDetail>? = null) : ExportRequest
}

private val DarkStageColors = darkColorScheme(
    primary = Color(0xFFE66000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF662A00),
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Color(0xFFFF8C24),
    background = Color(0xFF0A0A0D),
    surface = Color(0xFF121217),
    surfaceVariant = Color(0xFF1E1E26),
    onBackground = Color(0xFFF3F3F5),
    onSurface = Color(0xFFF3F3F5)
)

private val WarmPaperColors = lightColorScheme(
    primary = Color(0xFFE66000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCC2),
    onPrimaryContainer = Color(0xFF331400),
    secondary = Color(0xFFB84D00),
    background = Color(0xFFF6F1E7),
    surface = Color(0xFFF6F1E7),
    surfaceVariant = Color(0xFFE9E1D2),
    onBackground = Color(0xFF23201B),
    onSurface = Color(0xFF23201B),
    onSurfaceVariant = Color(0xFF5C564D)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = AppDatabase.getInstance(applicationContext)
        val importManager = ImportManager(applicationContext, database)
        val settingsStore = SettingsStore(applicationContext)

        setContent {
            val settings by settingsStore.settings.collectAsState()
            val colorScheme = if (settings.theme == ReadingTheme.DARK_STAGE) DarkStageColors else WarmPaperColors

            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    val prefs = getSharedPreferences("rascore_prefs", MODE_PRIVATE)
                    val hasAsset = runCatching { assets.list("")?.contains("example.musicxml") == true }.getOrDefault(false)
                    if (hasAsset && !prefs.getBoolean("seeded_example_v1", false)) {
                        val bytes = assets.open("example.musicxml").readBytes()
                        val (parsed, plainXml) = MusicXmlParser.parseFromBytes(bytes, "example.musicxml")
                        val songsDir = File(filesDir, "songs").apply { mkdirs() }
                        val localFile = File(songsDir, "seed_example.musicxml")
                        localFile.writeText(plainXml)
                        val existing = database.songDao().observeAllSongs().first().find { it.title == "example" }
                        if (existing == null) {
                            database.songDao().insertSong(
                                SongEntity(title = "example", composer = parsed.composer, originalFifths = parsed.originalFifths, isMinor = parsed.isMinor, localXmlPath = localFile.absolutePath)
                            )
                        } else {
                            File(existing.localXmlPath).writeText(plainXml)
                        }
                        prefs.edit().putBoolean("seeded_example_v1", true).apply()
                    }
                }
            }

            MaterialTheme(colorScheme = colorScheme) {
                var currentRoute by remember { mutableStateOf<AppRoute>(AppRoute.Home) }
                var isBusy by remember { mutableStateOf(false) }
                var pendingFolderUri by remember { mutableStateOf<Uri?>(null) }
                var pendingExport by remember { mutableStateOf<ExportRequest?>(null) }
                val scope = rememberCoroutineScope()

                val openFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                    if (uris.isNotEmpty()) {
                        isBusy = true
                        scope.launch {
                            val res = importManager.importDocuments(uris); isBusy = false
                            Toast.makeText(this@MainActivity, "Importadas ${res.songsImported} canciones", Toast.LENGTH_LONG).show()
                        }
                    }
                }

                val openFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) pendingFolderUri = uri
                }

                val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { outUri ->
                    val req = pendingExport; pendingExport = null
                    if (outUri != null && req != null) {
                        isBusy = true
                        scope.launch {
                            val entries = when (req) {
                                is ExportRequest.SongPdf -> listOf(PdfSongInput(req.song, req.shift, req.fifths))
                                is ExportRequest.SetlistPdf -> (req.items ?: resolveOrderedSetlistItems(database, req.setlist)).map { PdfSongInput(it.song, it.item.transposeSemitones, it.item.targetFifths) }
                                else -> emptyList()
                            }
                            val res = PdfExporter.exportToPdf(this@MainActivity, database, entries, settings.fontStyle, outUri)
                            isBusy = false
                            Toast.makeText(this@MainActivity, if (res.isSuccess) "PDF exportado" else "Error PDF: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                        }
                    }
                }

                val exportXmlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/xml")) { outUri ->
                    val req = pendingExport; pendingExport = null
                    if (outUri != null && req is ExportRequest.SongXml) {
                        isBusy = true
                        scope.launch {
                            val res = MusicXmlExporter.exportSongAsMusicXml(this@MainActivity, req.song, req.shift, req.fifths, outUri)
                            isBusy = false
                            Toast.makeText(this@MainActivity, if (res.isSuccess) "MusicXML exportado" else "Error XML: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                val exportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { outUri ->
                    val req = pendingExport; pendingExport = null
                    if (outUri != null && req != null) {
                        isBusy = true
                        scope.launch {
                            val res = when (req) {
                                is ExportRequest.SetlistXmlZip -> MusicXmlExporter.exportSetlistSongsAsMusicXmlZip(this@MainActivity, req.items ?: resolveOrderedSetlistItems(database, req.setlist), outUri)
                                is ExportRequest.SetlistBundle -> SetlistExporter.exportSetlistToZip(this@MainActivity, database, req.setlist, req.items ?: resolveOrderedSetlistItems(database, req.setlist), outUri)
                                else -> Result.success(Unit)
                            }
                            isBusy = false
                            Toast.makeText(this@MainActivity, if (res.isSuccess) "ZIP exportado" else "Error ZIP: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                val createBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { outUri ->
                    if (outUri != null) {
                        isBusy = true
                        scope.launch {
                            val res = BackupManager.exportFullBackup(this@MainActivity, database, outUri)
                            isBusy = false
                            Toast.makeText(this@MainActivity, if (res.isSuccess) "Copia de seguridad guardada" else "Error: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                        }
                    }
                }

                val restoreBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { inUri ->
                    if (inUri != null) {
                        isBusy = true
                        scope.launch {
                            val res = BackupManager.restoreFullBackup(this@MainActivity, database, inUri)
                            isBusy = false
                            val msg = res.fold(onSuccess = { r -> "Restauradas ${r.songsRestored} canciones y ${r.setlistsRestored} setlists" }, onFailure = { e -> "Error al restaurar: ${e.localizedMessage}" })
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                }

                fun safeFile(name: String) = name.replace(Regex("[^a-zA-Z0-9áéíóúÁÉÍÓÚñÑ_-]"), "_").take(45)

                BackHandler(enabled = currentRoute != AppRoute.Home) {
                    currentRoute = when (val route = currentRoute) {
                        is AppRoute.SetlistPager -> AppRoute.SetlistDetail(route.setlistId)
                        is AppRoute.SetlistDetail, is AppRoute.SingleSong, AppRoute.Settings -> AppRoute.Home
                        AppRoute.Home -> AppRoute.Home
                    }
                }

                when (val route = currentRoute) {
                    AppRoute.Home -> HomeScreen(
                        database = database, isImporting = isBusy,
                        onOpenSong = { currentRoute = AppRoute.SingleSong(it) },
                        onOpenSetlist = { currentRoute = AppRoute.SetlistDetail(it.id) },
                        onOpenSettings = { currentRoute = AppRoute.Settings },
                        onImportFilesClick = { openFilesLauncher.launch(arrayOf("*/*")) },
                        onImportFolderClick = { openFolderLauncher.launch(null) },
                        onExportSongPdf = { s -> pendingExport = ExportRequest.SongPdf(s); exportPdfLauncher.launch("${safeFile(s.title)}.pdf") },
                        onExportSongXml = { s -> pendingExport = ExportRequest.SongXml(s); exportXmlLauncher.launch("${safeFile(s.title)}.musicxml") },
                        onExportSetlistPdf = { sl -> pendingExport = ExportRequest.SetlistPdf(sl); exportPdfLauncher.launch("${safeFile(sl.name)}.pdf") },
                        onExportSetlistXmlZip = { sl -> pendingExport = ExportRequest.SetlistXmlZip(sl); exportZipLauncher.launch("${safeFile(sl.name)}_MusicXML.zip") },
                        onExportSetlistBundle = { sl -> pendingExport = ExportRequest.SetlistBundle(sl); exportZipLauncher.launch("${safeFile(sl.name)}.zip") }
                    )

                    AppRoute.Settings -> SettingsScreen(
                        settings = settings, isBackingUp = isBusy,
                        onBack = { currentRoute = AppRoute.Home },
                        onSelectTheme = { settingsStore.setTheme(it) },
                        onSelectFont = { settingsStore.setFontStyle(it) },
                        onCreateBackupClick = {
                            val stamp = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
                            createBackupLauncher.launch("RaScore_Backup_$stamp.zip")
                        },
                        onRestoreBackupClick = { restoreBackupLauncher.launch(arrayOf("application/zip", "*/*")) }
                    )

                    is AppRoute.SingleSong -> SingleSongViewer(
                        songEntity = route.song,
                        database = database,
                        settings = settings,
                        onBack = { currentRoute = AppRoute.Home },
                        onExportPdf = { shift, fifths ->
                            pendingExport = ExportRequest.SongPdf(route.song, shift, fifths)
                            exportPdfLauncher.launch("${safeFile(route.song.title)}.pdf")
                        },
                        onExportXml = { shift, fifths ->
                            pendingExport = ExportRequest.SongXml(route.song, shift, fifths)
                            exportXmlLauncher.launch("${safeFile(route.song.title)}.musicxml")
                        }
                    )

                    is AppRoute.SetlistDetail -> SetlistDetailScreen(
                        setlistId = route.setlistId, database = database, onBack = { currentRoute = AppRoute.Home },
                        onOpenSongAtIndex = { ordered, index -> currentRoute = AppRoute.SetlistPager(route.setlistId, ordered, index) },
                        onExportSetlistBundle = { sl, items -> pendingExport = ExportRequest.SetlistBundle(sl, items); exportZipLauncher.launch("${safeFile(sl.name)}.zip") },
                        onExportSetlistPdf = { sl, items -> pendingExport = ExportRequest.SetlistPdf(sl, items); exportPdfLauncher.launch("${safeFile(sl.name)}.pdf") },
                        onExportSetlistXmlZip = { sl, items -> pendingExport = ExportRequest.SetlistXmlZip(sl, items); exportZipLauncher.launch("${safeFile(sl.name)}_MusicXML.zip") },
                        onExportSongPdf = { d -> pendingExport = ExportRequest.SongPdf(d.song, d.item.transposeSemitones, d.item.targetFifths); exportPdfLauncher.launch("${safeFile(d.song.title)}.pdf") },
                        onExportSongXml = { d -> pendingExport = ExportRequest.SongXml(d.song, d.item.transposeSemitones, d.item.targetFifths); exportXmlLauncher.launch("${safeFile(d.song.title)}.musicxml") }
                    )

                    is AppRoute.SetlistPager -> SetlistPagerScreen(
                        songsInSetlist = route.orderedSongs, initialSongIndex = route.initialIndex,
                        database = database, settings = settings, onBack = { currentRoute = AppRoute.SetlistDetail(route.setlistId) },
                        onExportSongPdf = { s, shift, fifths ->
                            pendingExport = ExportRequest.SongPdf(s, shift, fifths)
                            exportPdfLauncher.launch("${safeFile(s.title)}.pdf")
                        },
                        onExportSongXml = { s, shift, fifths ->
                            pendingExport = ExportRequest.SongXml(s, shift, fifths)
                            exportXmlLauncher.launch("${safeFile(s.title)}.musicxml")
                        }
                    )
                }

                pendingFolderUri?.let { treeUri ->
                    AlertDialog(
                        onDismissRequest = { pendingFolderUri = null },
                        title = { Text("Importar carpeta") },
                        text = { Text("¿Quieres crear también un Setlist automático con las canciones de esta carpeta?") },
                        confirmButton = {
                            Button(onClick = {
                                pendingFolderUri = null; isBusy = true
                                scope.launch {
                                    val res = importManager.importFolderCollection(treeUri, true); isBusy = false
                                    Toast.makeText(this@MainActivity, "Importadas ${res.songsImported} canciones y creado el Setlist", Toast.LENGTH_LONG).show()
                                }
                            }) { Text("Sí, crear Setlist") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                pendingFolderUri = null; isBusy = true
                                scope.launch {
                                    val res = importManager.importFolderCollection(treeUri, false); isBusy = false
                                    Toast.makeText(this@MainActivity, "Importadas ${res.songsImported} canciones a Biblioteca", Toast.LENGTH_LONG).show()
                                }
                            }) { Text("Solo Biblioteca") }
                        }
                    )
                }
            }
        }
    }
}

private suspend fun resolveOrderedSetlistItems(database: AppDatabase, setlist: SetlistEntity): List<SetlistSongDetail> {
    val raw = database.setlistDao().observeSetlistItems(setlist.id).first()
    return if (setlist.sortMode == SetlistSortMode.ALPHABETICAL) {
        val collator = Collator.getInstance(Locale("es", "ES"))
        raw.sortedWith { a, b -> collator.compare(a.song.title, b.song.title) }
    } else {
        raw.sortedBy { it.item.customOrderIndex }
    }
}

@Composable
private fun SingleSongViewer(
    songEntity: SongEntity,
    database: AppDatabase,
    settings: AppSettings,
    onBack: () -> Unit,
    onExportPdf: (Int, Int) -> Unit,
    onExportXml: (Int, Int) -> Unit
) {
    val scope = rememberCoroutineScope()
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
            initialTransposeSemitones = 0, initialTargetFifths = songEntity.originalFifths, onBack = onBack,
            onSaveTranspose = { _, _ -> },
            onSaveAnnotation = { mNum, slotIdx, sym, hasDot, hasTie ->
                scope.launch(Dispatchers.IO) { database.annotationDao().upsertAnnotation(songEntity.id, mNum, slotIdx, sym, hasDot, hasTie) }
            },
            onDeleteAnnotation = { mNum, slotIdx ->
                scope.launch(Dispatchers.IO) { database.annotationDao().deleteSlot(songEntity.id, mNum, slotIdx) }
            },
            onChangeMeasureSlots = { mNum, count ->
                scope.launch(Dispatchers.IO) {
                    database.measureGridDao().setMeasureGrid(MeasureGridEntity(songEntity.id, mNum, count))
                    database.annotationDao().trimSlotsAbove(songEntity.id, mNum, count)
                }
            },
            onExportPdf = onExportPdf,
            onExportXml = onExportXml
        )
    }
}
