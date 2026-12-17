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
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.MusicXmlParser
import com.tuapp.chords.parser.ParsedSong
import com.tuapp.chords.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface AppRoute {
    data object Home : AppRoute
    data class SingleSong(val song: SongEntity) : AppRoute
    data class SetlistDetail(val setlistId: Long) : AppRoute
    data class SetlistPager(
        val setlistId: Long,
        val orderedSongs: List<SetlistSongDetail>,
        val initialIndex: Int
    ) : AppRoute
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = AppDatabase.getInstance(applicationContext)
        val importManager = ImportManager(applicationContext, database)

        setContent {
            MaterialTheme {
                var currentRoute by remember { mutableStateOf<AppRoute>(AppRoute.Home) }
                var isImporting by remember { mutableStateOf(false) }
                var pendingFolderUri by remember { mutableStateOf<Uri?>(null) }
                var pendingExport by remember { mutableStateOf<Pair<SetlistEntity, List<SetlistSongDetail>>?>(null) }

                val scope = rememberCoroutineScope()

                val openFilesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        isImporting = true
                        scope.launch {
                            val res = importManager.importDocuments(uris)
                            isImporting = false
                            val msg = buildString {
                                append("Importadas ${res.songsImported} canciones")
                                if (res.setlistsImported > 0) append(" y ${res.setlistsImported} setlist(s)")
                                if (res.errors.isNotEmpty()) append(" (${res.errors.size} errores)")
                            }
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                }

                val openFolderLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { treeUri ->
                    if (treeUri != null) {
                        pendingFolderUri = treeUri
                    }
                }

                val exportZipLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/zip")
                ) { outUri ->
                    val exportData = pendingExport
                    pendingExport = null
                    if (outUri != null && exportData != null) {
                        scope.launch {
                            val result = SetlistExporter.exportSetlistToZip(
                                context = this@MainActivity,
                                database = database,
                                setlist = exportData.first,
                                items = exportData.second,
                                outputUri = outUri
                            )
                            val msg = if (result.isSuccess) "Setlist exportado correctamente"
                            else "Error al exportar: ${result.exceptionOrNull()?.localizedMessage}"
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                BackHandler(enabled = currentRoute != AppRoute.Home) {
                    currentRoute = when (val route = currentRoute) {
                        is AppRoute.SetlistPager -> AppRoute.SetlistDetail(route.setlistId)
                        is AppRoute.SetlistDetail -> AppRoute.Home
                        is AppRoute.SingleSong -> AppRoute.Home
                        AppRoute.Home -> AppRoute.Home
                    }
                }

                when (val route = currentRoute) {
                    AppRoute.Home -> {
                        HomeScreen(
                            database = database,
                            isImporting = isImporting,
                            onOpenSong = { song -> currentRoute = AppRoute.SingleSong(song) },
                            onOpenSetlist = { setlist -> currentRoute = AppRoute.SetlistDetail(setlist.id) },
                            onImportFilesClick = { openFilesLauncher.launch(arrayOf("*/*")) },
                            onImportFolderClick = { openFolderLauncher.launch(null) }
                        )
                    }

                    is AppRoute.SingleSong -> {
                        SingleSongViewer(
                            songEntity = route.song,
                            database = database,
                            onBack = { currentRoute = AppRoute.Home }
                        )
                    }

                    is AppRoute.SetlistDetail -> {
                        SetlistDetailScreen(
                            setlistId = route.setlistId,
                            database = database,
                            onBack = { currentRoute = AppRoute.Home },
                            onOpenSongAtIndex = { ordered, index ->
                                currentRoute = AppRoute.SetlistPager(route.setlistId, ordered, index)
                            },
                            onExportSetlist = { setlist, items ->
                                pendingExport = setlist to items
                                val safeName = setlist.name.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                                exportZipLauncher.launch("$safeName.zip")
                            }
                        )
                    }

                    is AppRoute.SetlistPager -> {
                        SetlistPagerScreen(
                            songsInSetlist = route.orderedSongs,
                            initialSongIndex = route.initialIndex,
                            database = database,
                            onBack = { currentRoute = AppRoute.SetlistDetail(route.setlistId) }
                        )
                    }
                }

                pendingFolderUri?.let { treeUri ->
                    AlertDialog(
                        onDismissRequest = { pendingFolderUri = null },
                        title = { Text("Importar carpeta") },
                        text = { Text("¿Quieres crear también un Setlist automático con las canciones de esta carpeta?") },
                        confirmButton = {
                            Button(onClick = {
                                pendingFolderUri = null
                                isImporting = true
                                scope.launch {
                                    val res = importManager.importFolderCollection(treeUri, createSetlistWithFolderName = true)
                                    isImporting = false
                                    Toast.makeText(this@MainActivity, "Importadas ${res.songsImported} canciones y creado el Setlist", Toast.LENGTH_LONG).show()
                                }
                            }) { Text("Sí, crear Setlist") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                pendingFolderUri = null
                                isImporting = true
                                scope.launch {
                                    val res = importManager.importFolderCollection(treeUri, createSetlistWithFolderName = false)
                                    isImporting = false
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

@Composable
private fun SingleSongViewer(
    songEntity: SongEntity,
    database: AppDatabase,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val parsedSong by produceState<ParsedSong?>(initialValue = null, key1 = songEntity.id) {
        value = withContext(Dispatchers.IO) {
            val file = File(songEntity.localXmlPath)
            if (file.exists()) MusicXmlParser.parseFromBytes(file.readBytes(), file.name).first else null
        }
    }
    val annotations by database.annotationDao()
        .observeAnnotationsForSong(songEntity.id)
        .collectAsState(initial = emptyList())

    val current = parsedSong
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        ChordSheetScreen(
            song = current,
            annotations = annotations,
            initialTransposeSemitones = 0,
            initialTargetFifths = songEntity.originalFifths,
            onBack = onBack,
            onSaveTranspose = { _, _ -> },
            onSaveAnnotation = { measureNum, slotIdx, symbol, hasDot, hasTie ->
                scope.launch(Dispatchers.IO) {
                    database.annotationDao().upsertAnnotation(
                        songId = songEntity.id,
                        measureNumber = measureNum,
                        slotIndex = slotIdx,
                        symbolType = symbol,
                        hasDot = hasDot,
                        hasTie = hasTie
                    )
                }
            },
            onDeleteAnnotation = { measureNum, slotIdx ->
                scope.launch(Dispatchers.IO) {
                    database.annotationDao().deleteSlot(songEntity.id, measureNum, slotIdx)
                }
            }
        )
    }
}
