package com.tuapp.chords.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.MusicXmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    database: AppDatabase, settings: AppSettings, isImporting: Boolean,
    onOpenSongAtIndex: (orderedSongs: List<SongEntity>, index: Int) -> Unit,
    onOpenSetlist: (SetlistEntity) -> Unit, onOpenSettings: () -> Unit,
    onSongsSortChange: (SetlistSortMode) -> Unit, onSetlistsSortChange: (SetlistSortMode) -> Unit,
    onImportFilesClick: () -> Unit, onImportFolderClick: () -> Unit,
    onExportSongPdf: (SongEntity) -> Unit, onExportSongXml: (SongEntity) -> Unit,
    onExportSetlistPdf: (SetlistEntity) -> Unit, onExportSetlistIndexPdf: (SetlistEntity) -> Unit = {},
    onExportSetlistXmlZip: (SetlistEntity) -> Unit, onExportSetlistBundle: (SetlistEntity) -> Unit
) {
    val latestIsEs by rememberUpdatedState(LocalIsSpanish.current)
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateSetlistDialog by remember { mutableStateOf(false) }
    var showBibliotecaPlusSheet by remember { mutableStateOf(false) }
    var showNewSongDialog by remember { mutableStateOf(false) }
    var showImportOptionsSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var longPressedSong by remember { mutableStateOf<SongEntity?>(null) }
    var longPressedSetlist by remember { mutableStateOf<SetlistEntity?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var activeScrubLetter by remember { mutableStateOf<Char?>(null) }

    val context = LocalContext.current
    val appIconBitmap = remember(context) {
        runCatching {
            val d = context.packageManager.getApplicationIcon(context.applicationInfo)
            val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 96, 96); d.draw(AndroidCanvas(bmp)); bmp.asImageBitmap()
        }.getOrNull()
    }

    val songs by database.songDao().observeAllSongs().collectAsState(initial = emptyList())
    val setlists by database.setlistDao().observeAllSetlists().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val libraryListState = rememberLazyListState()

    val orderedSetlists = remember(setlists, settings.setlistsSortMode) {
        val collator = Collator.getInstance(Locale.getDefault())
        when (settings.setlistsSortMode) {
            SetlistSortMode.ALPHABETICAL -> setlists.sortedWith { a, b -> collator.compare(a.name, b.name) }
            SetlistSortMode.ALPHABETICAL_DESC -> setlists.sortedWith { a, b -> collator.compare(b.name, a.name) }
            SetlistSortMode.CUSTOM -> setlists.sortedBy { it.customOrderIndex }
        }
    }

    val orderedSongs = remember(songs, settings.songsSortMode) {
        val collator = Collator.getInstance(Locale.getDefault())
        when (settings.songsSortMode) {
            SetlistSortMode.ALPHABETICAL -> songs.sortedWith { a, b -> collator.compare(a.title, b.title) }
            SetlistSortMode.ALPHABETICAL_DESC -> songs.sortedWith { a, b -> collator.compare(b.title, a.title) }
            SetlistSortMode.CUSTOM -> songs.sortedBy { it.customOrderIndex }
        }
    }

    val filteredSongs = remember(orderedSongs, searchQuery) {
        if (searchQuery.isBlank()) orderedSongs
        else orderedSongs.filter { it.title.contains(searchQuery, true) || it.composer.contains(searchQuery, true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (appIconBitmap != null) { Image(appIconBitmap, "RaScore", Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))); Spacer(Modifier.width(8.dp)) }
                        Text("RaScore", fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = Color.White, actionIconContentColor = Color.White),
                actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, tr("Ajustes", "Settings")) } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { if (selectedTab == 0) showCreateSetlistDialog = true else showBibliotecaPlusSheet = true },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White
            ) { Icon(Icons.Default.Add, if (selectedTab == 0) tr("Nuevo Setlist", "New Setlist") else tr("Nuevo o importar", "New or import")) }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (isImporting) LinearProgressIndicator(Modifier.fillMaxWidth())
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selectedTab == 0, { selectedTab = 0 }, text = { Text("Setlists (${setlists.size})") }, icon = { Icon(Icons.Default.QueueMusic, null) })
                Tab(selectedTab == 1, { selectedTab = 1 }, text = { Text("${tr("Biblioteca", "Library")} (${songs.size})") }, icon = { Icon(Icons.Default.MusicNote, null) })
            }

            Box(Modifier.fillMaxSize()) {
                if (selectedTab == 0) {
                    if (orderedSetlists.isEmpty()) {
                        EmptyStateBox(tr("Aún no tienes setlists.\nCrea uno con '+' o importa un .zip / .html / carpeta desde Biblioteca.", "No setlists yet.\nCreate one with '+' or import a .zip / .html / folder from Library."))
                    } else {
                        val isManualSetlists = settings.setlistsSortMode == SetlistSortMode.CUSTOM
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(orderedSetlists, key = { _, sl -> sl.id }) { idx, setlist ->
                                ElevatedCard(Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth().combinedClickable(onClick = { onOpenSetlist(setlist) }, onLongClick = { longPressedSetlist = setlist }).padding(horizontal = 16.dp, vertical = 14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(when (setlist.sortMode) {
                                                SetlistSortMode.ALPHABETICAL -> tr("Orden A-Z", "A-Z order")
                                                SetlistSortMode.ALPHABETICAL_DESC -> tr("Orden Z-A", "Z-A order")
                                                SetlistSortMode.CUSTOM -> tr("Orden personalizado", "Custom order")
                                            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (isManualSetlists) {
                                            IconButton(enabled = idx > 0, onClick = { scope.launch(Dispatchers.IO) { swapSetlistsOrder(database, orderedSetlists, idx, idx - 1) } }) { Icon(Icons.Default.KeyboardArrowUp, tr("Subir", "Move up")) }
                                            IconButton(enabled = idx < orderedSetlists.lastIndex, onClick = { scope.launch(Dispatchers.IO) { swapSetlistsOrder(database, orderedSetlists, idx, idx + 1) } }) { Icon(Icons.Default.KeyboardArrowDown, tr("Bajar", "Move down")) }
                                        }
                                        Icon(Icons.Default.MoreVert, tr("Opciones", "Options"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { longPressedSetlist = setlist })
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(84.dp)) }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        OutlinedTextField(searchQuery, { searchQuery = it }, placeholder = { Text(tr("Buscar por título o compositor...", "Search by title or composer...")) },
                            leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
                        if (filteredSongs.isEmpty()) {
                            EmptyStateBox(tr("No hay canciones.\nPulsa '+' para crear una partitura nueva o importar (.musicxml, .mxl, .html, carpetas o .zip).", "No songs yet.\nTap '+' to create a new chart or import (.musicxml, .mxl, .html, folders, or .zip)."))
                        } else {
                            val isManualSongs = settings.songsSortMode == SetlistSortMode.CUSTOM
                            val showAlphaRail = filteredSongs.size >= 10 && !isManualSongs
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(state = libraryListState, modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 12.dp, end = if (showAlphaRail) 30.dp else 12.dp, top = 4.dp, bottom = 4.dp)) {
                                    itemsIndexed(filteredSongs, key = { _, song -> song.id }) { idx, song ->
                                        ListItem(
                                            headlineContent = { Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            supportingContent = if (song.composer.isNotBlank()) { { Text(song.composer, maxLines = 1) } } else null,
                                            leadingContent = { Icon(Icons.Default.Description, null) },
                                            trailingContent = if (isManualSongs) {
                                                {
                                                    Row {
                                                        IconButton(enabled = idx > 0, onClick = { scope.launch(Dispatchers.IO) { swapSongsOrder(database, orderedSongs, orderedSongs.indexOf(song), orderedSongs.indexOf(song) - 1) } }) { Icon(Icons.Default.KeyboardArrowUp, tr("Subir", "Move up")) }
                                                        IconButton(enabled = idx < orderedSongs.lastIndex, onClick = { scope.launch(Dispatchers.IO) { swapSongsOrder(database, orderedSongs, orderedSongs.indexOf(song), orderedSongs.indexOf(song) + 1) } }) { Icon(Icons.Default.KeyboardArrowDown, tr("Bajar", "Move down")) }
                                                    }
                                                }
                                            } else null,
                                            modifier = Modifier.combinedClickable(onClick = { onOpenSongAtIndex(filteredSongs, idx) }, onLongClick = { longPressedSong = song })
                                        )
                                        HorizontalDivider()
                                    }
                                    item { Spacer(Modifier.height(84.dp)) }
                                }
                                if (showAlphaRail) {
                                    AlphabetFastScroller(
                                        descending = settings.songsSortMode == SetlistSortMode.ALPHABETICAL_DESC,
                                        onSelectLetter = { letter ->
                                            activeScrubLetter = letter
                                            val targetIdx = findSongIndexForLetter(filteredSongs, letter, settings.songsSortMode == SetlistSortMode.ALPHABETICAL_DESC)
                                            if (targetIdx >= 0) scope.launch { libraryListState.scrollToItem(targetIdx) }
                                        },
                                        onRelease = { activeScrubLetter = null },
                                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 2.dp, top = 4.dp, bottom = 78.dp)
                                    )
                                }
                                activeScrubLetter?.let { ch ->
                                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 42.dp).size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                                        Text("$ch", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                val activeMode = if (selectedTab == 0) settings.setlistsSortMode else settings.songsSortMode
                Box(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    FilledTonalButton({ showSortMenu = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(when (activeMode) {
                            SetlistSortMode.ALPHABETICAL -> tr("Alfabético ↑", "A–Z ↑")
                            SetlistSortMode.ALPHABETICAL_DESC -> tr("Alfabético ↓", "Z–A ↓")
                            SetlistSortMode.CUSTOM -> tr("Manual", "Manual")
                        })
                    }
                    DropdownMenu(showSortMenu, { showSortMenu = false }) {
                        DropdownMenuItem({ Text(tr("Manual", "Manual")) }, { showSortMenu = false; if (selectedTab == 0) onSetlistsSortChange(SetlistSortMode.CUSTOM) else onSongsSortChange(SetlistSortMode.CUSTOM) })
                        DropdownMenuItem({ Text(tr("Alfabético ↑", "A–Z ↑")) }, { showSortMenu = false; if (selectedTab == 0) onSetlistsSortChange(SetlistSortMode.ALPHABETICAL) else onSongsSortChange(SetlistSortMode.ALPHABETICAL) })
                        DropdownMenuItem({ Text(tr("Alfabético ↓", "Z–A ↓")) }, { showSortMenu = false; if (selectedTab == 0) onSetlistsSortChange(SetlistSortMode.ALPHABETICAL_DESC) else onSongsSortChange(SetlistSortMode.ALPHABETICAL_DESC) })
                    }
                }
            }
        }
    }

    if (showCreateSetlistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateSetlistDialog = false }, title = { Text(tr("Nuevo Setlist", "New Setlist")) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(tr("Nombre (ej. Repertorio Verano)", "Name (e.g. Summer Gig)")) }, singleLine = true) },
            confirmButton = {
                Button({
                    if (name.isNotBlank()) {
                        scope.launch(Dispatchers.IO) {
                            val nextIdx = database.setlistDao().getNextSetlistOrderIndex()
                            database.setlistDao().insertSetlist(SetlistEntity(name = name.trim(), customOrderIndex = nextIdx))
                        }
                        showCreateSetlistDialog = false
                    }
                }) { Text(tr("Crear", "Create")) }
            },
            dismissButton = { TextButton({ showCreateSetlistDialog = false }) { Text(tr("Cancelar", "Cancel")) } }
        )
    }

    if (showBibliotecaPlusSheet) {
        ModalBottomSheet({ showBibliotecaPlusSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Biblioteca", "Library"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem({ Text(tr("Nuevo", "New")) }, supportingContent = { Text(tr("Crea una partitura desde plantilla", "Create a chart from a template")) }, leadingContent = { Icon(Icons.Default.Edit, null) },
                    modifier = Modifier.clickable { showBibliotecaPlusSheet = false; showNewSongDialog = true })
                ListItem({ Text(tr("Importar", "Import")) }, supportingContent = { Text(tr("Carga archivos (.musicxml, .mxl, .html, .zip) o carpetas", "Load files (.musicxml, .mxl, .html, .zip) or folders")) }, leadingContent = { Icon(Icons.Default.FileUpload, null) },
                    modifier = Modifier.clickable { showBibliotecaPlusSheet = false; showImportOptionsSheet = true })
            }
        }
    }

    if (showNewSongDialog) {
        NewBlankSongDialog({ showNewSongDialog = false }) { title, composer, style, bpm, beats, beatType, barsPerLine, measureCount ->
            showNewSongDialog = false
            scope.launch {
                val created = withContext(Dispatchers.IO) {
                    val xml = buildBlankSongXml(title, composer, style, bpm, beats, beatType, barsPerLine, measureCount)
                    val parsed = MusicXmlParser.parseFromBytes(xml.toByteArray(Charsets.UTF_8), "$title.musicxml").first
                    val songsDir = File(context.filesDir, "songs").apply { mkdirs() }
                    val localFile = File(songsDir, "${UUID.randomUUID()}.musicxml").apply { writeText(xml) }
                    val nextIdx = database.songDao().getNextSongOrderIndex()
                    val entity = SongEntity(title = parsed.title, composer = parsed.composer, originalFifths = parsed.originalFifths, isMinor = parsed.isMinor, localXmlPath = localFile.absolutePath, customOrderIndex = nextIdx)
                    entity.copy(id = database.songDao().insertSong(entity))
                }
                onOpenSongAtIndex(listOf(created), 0)
            }
        }
    }

    if (showImportOptionsSheet) {
        ModalBottomSheet({ showImportOptionsSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Importar partituras o setlists", "Import charts or setlists"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem({ Text(tr("Archivos (.musicxml, .xml, .mxl, .html, .zip)", "Files (.musicxml, .xml, .mxl, .html, .zip)")) }, supportingContent = { Text(tr("Importa temas o playlists de iReal (.html), MusicXML o .zip", "Import iReal (.html), MusicXML, or .zip files")) },
                    leadingContent = { Icon(Icons.Default.AudioFile, null) }, modifier = Modifier.clickable { showImportOptionsSheet = false; onImportFilesClick() })
                ListItem({ Text(tr("Carpeta entera (Colección)", "Entire folder (Collection)")) }, supportingContent = { Text(tr("Importa todas las partituras de una carpeta y sus subcarpetas", "Import all charts from a folder and its subfolders")) },
                    leadingContent = { Icon(Icons.Default.FolderOpen, null) }, modifier = Modifier.clickable { showImportOptionsSheet = false; onImportFolderClick() })
            }
        }
    }

    longPressedSong?.let { song ->
        ModalBottomSheet({ longPressedSong = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem({ Text(tr("Exportar como PDF", "Export as PDF")) }, leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { longPressedSong = null; onExportSongPdf(song) })
                ListItem({ Text(tr("Exportar como MusicXML (.musicxml)", "Export as MusicXML (.musicxml)")) }, leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { longPressedSong = null; onExportSongXml(song) })
                ListItem({ Text(tr("Duplicar canción", "Duplicate song")) }, leadingContent = { Icon(Icons.Default.ContentCopy, null) },
                    modifier = Modifier.clickable { val s = song; longPressedSong = null; scope.launch(Dispatchers.IO) { duplicateSong(context, database, s, latestIsEs) } })
                ListItem({ Text(tr("Eliminar canción", "Delete song"), color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { val s = song; longPressedSong = null; scope.launch(Dispatchers.IO) { database.songDao().deleteSong(s) } })
            }
        }
    }

    longPressedSetlist?.let { setlist ->
        ModalBottomSheet({ longPressedSetlist = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem({ Text(tr("Exportar Setlist como PDF", "Export Setlist as PDF")) }, supportingContent = { Text(tr("Genera un PDF con todas las partituras en orden y transpuestas", "Creates a PDF with all charts in order and transposed")) },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistPdf(setlist) })
                ListItem({ Text(tr("Exportar lista numerada (PDF)", "Export numbered list (PDF)")) }, supportingContent = { Text(tr("Hoja con los títulos numerados en el orden actual del setlist", "Sheet with numbered titles in the current setlist order")) },
                    leadingContent = { Icon(Icons.Default.FormatListNumbered, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistIndexPdf(setlist) })
                ListItem({ Text(tr("Exportar canciones MusicXML (.zip)", "Export MusicXML songs (.zip)")) }, supportingContent = { Text(tr("Todos los .musicxml numerados y transpuestos en un ZIP", "All .musicxml files numbered and transposed in a ZIP")) },
                    leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistXmlZip(setlist) })
                ListItem({ Text(tr("Exportar paquete RaScore (.zip)", "Export RaScore bundle (.zip)")) }, supportingContent = { Text(tr("Para compartir con otro móvil con tonos y anotaciones", "Share with another device including keys and annotations")) },
                    leadingContent = { Icon(Icons.Default.Share, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistBundle(setlist) })
                ListItem({ Text(tr("Duplicar setlist", "Duplicate setlist")) }, leadingContent = { Icon(Icons.Default.ContentCopy, null) },
                    modifier = Modifier.clickable { val sl = setlist; longPressedSetlist = null; scope.launch(Dispatchers.IO) { duplicateSetlist(database, sl, latestIsEs) } })
                ListItem({ Text(tr("Eliminar setlist", "Delete setlist"), color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { val sl = setlist; longPressedSetlist = null; scope.launch(Dispatchers.IO) { database.setlistDao().deleteSetlist(sl) } })
            }
        }
    }
}

@Composable
internal fun AlphabetFastScroller(descending: Boolean, onSelectLetter: (Char) -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
    val letters = remember(descending) { if (descending) ('Z' downTo 'A').toList() else ('A'..'Z').toList() }
    var railHeightPx by remember { mutableIntStateOf(1) }
    Column(
        modifier = modifier.width(22.dp).fillMaxHeight().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .onSizeChanged { railHeightPx = it.height.coerceAtLeast(1) }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragEnd = { onRelease() }, onDragCancel = { onRelease() },
                    onVerticalDrag = { change, _ -> onSelectLetter(letters[((change.position.y / railHeightPx) * letters.size).toInt().coerceIn(0, letters.lastIndex)]) }
                )
            }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly
    ) {
        letters.forEach { ch -> Text("$ch", fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { onSelectLetter(ch) }) }
    }
}

internal fun normalizedInitial(title: String): Char {
    val clean = Normalizer.normalize(title.trim().uppercase(), Normalizer.Form.NFD).replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    return clean.firstOrNull { it in 'A'..'Z' } ?: 'A'
}

internal fun findSongIndexForLetter(songs: List<SongEntity>, letter: Char, descending: Boolean): Int {
    val exact = songs.indexOfFirst { normalizedInitial(it.title) == letter }
    if (exact >= 0) return exact
    return if (descending) songs.indexOfFirst { normalizedInitial(it.title) <= letter }.takeIf { it >= 0 } ?: 0
    else songs.indexOfFirst { normalizedInitial(it.title) >= letter }.takeIf { it >= 0 } ?: songs.lastIndex
}

private suspend fun swapSongsOrder(database: AppDatabase, current: List<SongEntity>, from: Int, to: Int) {
    if (from !in current.indices || to !in current.indices) return
    val m = current.toMutableList(); val moved = m.removeAt(from); m.add(to, moved)
    m.forEachIndexed { idx, s -> database.songDao().updateSongOrder(s.id, idx) }
}

private suspend fun swapSetlistsOrder(database: AppDatabase, current: List<SetlistEntity>, from: Int, to: Int) {
    if (from !in current.indices || to !in current.indices) return
    val m = current.toMutableList(); val moved = m.removeAt(from); m.add(to, moved)
    m.forEachIndexed { idx, sl -> database.setlistDao().updateSetlistOrder(sl.id, idx) }
}

private suspend fun duplicateSong(context: Context, database: AppDatabase, src: SongEntity, isEs: Boolean) {
    val srcFile = File(src.localXmlPath); if (!srcFile.exists()) return
    val newTitle = "${src.title} ${trS(isEs, "(Copia)", "(Copy)")}"
    val songsDir = File(context.filesDir, "songs").apply { mkdirs() }
    val destFile = File(songsDir, "${UUID.randomUUID()}.musicxml")
    srcFile.copyTo(destFile, overwrite = true)
    val parsed = MusicXmlParser.parseFromBytes(destFile.readBytes(), destFile.name).first
    MusicXmlExporter.updateSongMetadataInXml(destFile.absolutePath, newTitle, parsed.composer, parsed.style, parsed.tempo, parsed.tempoBeatUnit, parsed.tempoBeatDot)
    val nextIdx = database.songDao().getNextSongOrderIndex()
    val newSongId = database.songDao().insertSong(src.copy(id = 0, title = newTitle, localXmlPath = destFile.absolutePath, customOrderIndex = nextIdx))
    database.measureGridDao().getGridsForSongOnce(src.id).forEach { g -> database.measureGridDao().setMeasureGrid(g.copy(songId = newSongId)) }
    database.annotationDao().getAnnotationsForSongOnce(src.id).forEach { ann -> database.annotationDao().insert(ann.copy(id = 0, songId = newSongId)) }
}

private suspend fun duplicateSetlist(database: AppDatabase, src: SetlistEntity, isEs: Boolean) {
    val nextIdx = database.setlistDao().getNextSetlistOrderIndex()
    val newId = database.setlistDao().insertSetlist(src.copy(id = 0, name = "${src.name} ${trS(isEs, "(Copia)", "(Copy)")}", customOrderIndex = nextIdx))
    database.setlistDao().observeSetlistItems(src.id).first().forEach { d -> database.setlistDao().insertSetlistItem(d.item.copy(id = 0, setlistId = newId)) }
}

private enum class NewChartTemplate(val barsPerLine: Int, val lineCount: Int) {
    BLANK(4, 1),
    FOUR_BY_TWELVE(4, 12),
    EIGHT_BY_TWELVE(8, 12)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewBlankSongDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, composer: String, style: String, bpm: Int?, beats: Int, beatType: Int, barsPerLine: Int, measureCount: Int) -> Unit
) {
    var title by remember { mutableStateOf("") }; var composer by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("") }; var bpmText by remember { mutableStateOf("120") }
    var selectedTs by remember { mutableStateOf(4 to 4) }
    var template by remember { mutableStateOf(NewChartTemplate.FOUR_BY_TWELVE) }
    val timeOptions = listOf(4 to 4, 3 to 4, 2 to 4, 6 to 8, 9 to 8, 12 to 8)

    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(tr("Nueva partitura", "New chart")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(tr("Título", "Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(composer, { composer = it }, label = { Text(tr("Compositor (opcional)", "Composer (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(style, { style = it }, label = { Text(tr("Estilo", "Style")) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(bpmText, { bpmText = it.filter { ch -> ch.isDigit() }.take(3) }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.width(90.dp))
                }
                Text(tr("Plantilla", "Template"), style = MaterialTheme.typography.labelMedium)
                NewChartTemplate.entries.forEach { tpl ->
                    val lbl = when (tpl) {
                        NewChartTemplate.BLANK -> tr("En blanco (1 línea)", "Blank (1 line)")
                        NewChartTemplate.FOUR_BY_TWELVE -> tr("4 compases × 12 líneas", "4 bars × 12 lines")
                        NewChartTemplate.EIGHT_BY_TWELVE -> tr("8 compases × 12 líneas", "8 bars × 12 lines")
                    }
                    FilterChip(template == tpl, { template = tpl }, { Text(lbl) }, modifier = Modifier.fillMaxWidth())
                }
                Text(tr("Compás", "Time signature"), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    timeOptions.forEach { ts -> FilterChip(selectedTs == ts, { selectedTs = ts }, { Text("${ts.first}/${ts.second}") }) }
                }
            }
        },
        confirmButton = {
            Button(enabled = title.isNotBlank(), onClick = {
                onCreate(title.trim(), composer.trim(), style.trim(), bpmText.toIntOrNull()?.takeIf { it in 30..320 },
                    selectedTs.first, selectedTs.second, template.barsPerLine, template.barsPerLine * template.lineCount)
            }) { Text(tr("Crear", "Create")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancelar", "Cancel")) } }
    )
}

private fun buildBlankSongXml(
    title: String, composer: String, style: String, bpm: Int?, beats: Int, beatType: Int, barsPerLine: Int, measureCount: Int
): String {
    val sb = StringBuilder(); val div = 768; val dur = (beats * div * 4) / beatType.coerceAtLeast(1)
    sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""").appendLine("""<score-partwise version="3.1">""")
    sb.appendLine("""  <work><work-title>${escapeXmlText(title)}</work-title></work>""").appendLine("""  <identification>""")
    if (composer.isNotBlank()) sb.appendLine("""    <creator type="composer">${escapeXmlText(composer)}</creator>""")
    if (style.isNotBlank()) sb.appendLine("""    <creator type="lyricist">${escapeXmlText(style)}</creator>""")
    sb.appendLine("""    <encoding><software>RaScore</software></encoding>""")
    sb.appendLine("""    <miscellaneous><miscellaneous-field name="bars-per-line">$barsPerLine</miscellaneous-field></miscellaneous>""")
    sb.appendLine("""  </identification>""")
    sb.appendLine("""  <part-list><score-part id="P1"><part-name>Lead sheet</part-name></score-part></part-list>""").appendLine("""  <part id="P1">""")
    for (i in 1..measureCount) {
        sb.appendLine("""    <measure number="$i">""")
        if (i > 1 && (i - 1) % barsPerLine == 0) sb.appendLine("""      <print new-system="yes"/>""")
        if (i == 1) {
            sb.appendLine("""      <attributes><divisions>$div</divisions><key><fifths>0</fifths><mode>major</mode></key><time><beats>$beats</beats><beat-type>$beatType</beat-type></time></attributes>""")
            if (bpm != null) sb.appendLine("""      <direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>$bpm</per-minute></metronome></direction-type><sound tempo="$bpm"/></direction>""")
        }
        sb.appendLine("""      <note><rest/><duration>$dur</duration></note>""").appendLine("""    </measure>""")
    }
    return sb.appendLine("""  </part>""").appendLine("""</score-partwise>""").toString()
}

private fun escapeXmlText(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

@Composable
fun EmptyStateBox(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
