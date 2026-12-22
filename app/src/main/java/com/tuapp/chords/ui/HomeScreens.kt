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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListNumbered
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
    database: AppDatabase,
    settings: AppSettings,
    isImporting: Boolean,
    onOpenSongAtIndex: (orderedSongs: List<SongEntity>, index: Int) -> Unit,
    onOpenSetlist: (SetlistEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onSongsSortChange: (SetlistSortMode) -> Unit,
    onSetlistsSortChange: (SetlistSortMode) -> Unit,
    onImportFilesClick: () -> Unit,
    onImportFolderClick: () -> Unit,
    onExportSongPdf: (SongEntity) -> Unit,
    onExportSongXml: (SongEntity) -> Unit,
    onExportSetlistPdf: (SetlistEntity) -> Unit,
    onExportSetlistIndexPdf: (SetlistEntity) -> Unit = {},
    onExportSetlistXmlZip: (SetlistEntity) -> Unit,
    onExportSetlistBundle: (SetlistEntity) -> Unit
) {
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
        val collator = Collator.getInstance(Locale("es", "ES"))
        when (settings.setlistsSortMode) {
            SetlistSortMode.ALPHABETICAL -> setlists.sortedWith { a, b -> collator.compare(a.name, b.name) }
            SetlistSortMode.ALPHABETICAL_DESC -> setlists.sortedWith { a, b -> collator.compare(b.name, a.name) }
            SetlistSortMode.CUSTOM -> setlists.sortedBy { it.customOrderIndex }
        }
    }

    val orderedSongs = remember(songs, settings.songsSortMode) {
        val collator = Collator.getInstance(Locale("es", "ES"))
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
                        if (appIconBitmap != null) {
                            Image(appIconBitmap, "RaScore", Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("RaScore", fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary, titleContentColor = Color.White, actionIconContentColor = Color.White
                ),
                actions = { IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Ajustes") } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { if (selectedTab == 0) showCreateSetlistDialog = true else showBibliotecaPlusSheet = true },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White
            ) { Icon(Icons.Default.Add, contentDescription = if (selectedTab == 0) "Nuevo Setlist" else "Nuevo o importar") }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (isImporting) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Setlists (${setlists.size})") }, icon = { Icon(Icons.Default.QueueMusic, null) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Biblioteca (${songs.size})") }, icon = { Icon(Icons.Default.MusicNote, null) })
            }

            Box(modifier = Modifier.fillMaxSize()) {
                if (selectedTab == 0) {
                    if (orderedSetlists.isEmpty()) {
                        EmptyStateBox("Aún no tienes setlists.\nCrea uno con '+' o importa un .zip / .html / carpeta desde Biblioteca.")
                    } else {
                        val isManualSetlists = settings.setlistsSortMode == SetlistSortMode.CUSTOM
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(orderedSetlists, key = { _, sl -> sl.id }) { idx, setlist ->
                                ElevatedCard(Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.fillMaxWidth().combinedClickable(onClick = { onOpenSetlist(setlist) }, onLongClick = { longPressedSetlist = setlist }).padding(horizontal = 16.dp, vertical = 14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text(
                                                when (setlist.sortMode) {
                                                    SetlistSortMode.ALPHABETICAL -> "Orden A-Z"
                                                    SetlistSortMode.ALPHABETICAL_DESC -> "Orden Z-A"
                                                    SetlistSortMode.CUSTOM -> "Orden personalizado"
                                                },
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (isManualSetlists) {
                                            IconButton(enabled = idx > 0, onClick = { scope.launch(Dispatchers.IO) { swapSetlistsOrder(database, orderedSetlists, idx, idx - 1) } }) {
                                                Icon(Icons.Default.KeyboardArrowUp, "Subir")
                                            }
                                            IconButton(enabled = idx < orderedSetlists.lastIndex, onClick = { scope.launch(Dispatchers.IO) { swapSetlistsOrder(database, orderedSetlists, idx, idx + 1) } }) {
                                                Icon(Icons.Default.KeyboardArrowDown, "Bajar")
                                            }
                                        }
                                        Icon(Icons.Default.MoreVert, "Opciones", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { longPressedSetlist = setlist })
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(84.dp)) }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        OutlinedTextField(
                            value = searchQuery, onValueChange = { searchQuery = it },
                            placeholder = { Text("Buscar por título o compositor...") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                            singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                        if (filteredSongs.isEmpty()) {
                            EmptyStateBox("No hay canciones.\nPulsa '+' para crear una partitura nueva o importar (.musicxml, .mxl, .html, carpetas o .zip).")
                        } else {
                            val isManualSongs = settings.songsSortMode == SetlistSortMode.CUSTOM
                            val showAlphaRail = filteredSongs.size >= 10 && !isManualSongs
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(
                                    state = libraryListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 12.dp, end = if (showAlphaRail) 30.dp else 12.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    itemsIndexed(filteredSongs, key = { _, song -> song.id }) { idx, song ->
                                        ListItem(
                                            headlineContent = { Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            supportingContent = if (song.composer.isNotBlank()) { { Text(song.composer, maxLines = 1) } } else null,
                                            leadingContent = { Icon(Icons.Default.Description, null) },
                                            trailingContent = if (isManualSongs) {
                                                {
                                                    Row {
                                                        IconButton(enabled = idx > 0, onClick = { scope.launch(Dispatchers.IO) { swapSongsOrder(database, orderedSongs, orderedSongs.indexOf(song), orderedSongs.indexOf(song) - 1) } }) {
                                                            Icon(Icons.Default.KeyboardArrowUp, "Subir")
                                                        }
                                                        IconButton(enabled = idx < orderedSongs.lastIndex, onClick = { scope.launch(Dispatchers.IO) { swapSongsOrder(database, orderedSongs, orderedSongs.indexOf(song), orderedSongs.indexOf(song) + 1) } }) {
                                                            Icon(Icons.Default.KeyboardArrowDown, "Bajar")
                                                        }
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
                                    Box(
                                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 42.dp).size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("$ch", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                val activeMode = if (selectedTab == 0) settings.setlistsSortMode else settings.songsSortMode
                Box(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    FilledTonalButton(onClick = { showSortMenu = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (activeMode) {
                                SetlistSortMode.ALPHABETICAL -> "Alfabético ↑"
                                SetlistSortMode.ALPHABETICAL_DESC -> "Alfabético ↓"
                                SetlistSortMode.CUSTOM -> "Manual"
                            }
                        )
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        DropdownMenuItem(text = { Text("Manual") }, onClick = {
                            showSortMenu = false
                            if (selectedTab == 0) onSetlistsSortChange(SetlistSortMode.CUSTOM) else onSongsSortChange(SetlistSortMode.CUSTOM)
                        })
                        DropdownMenuItem(text = { Text("Alfabético ↑") }, onClick = {
                            showSortMenu = false
                            if (selectedTab == 0) onSetlistsSortChange(SetlistSortMode.ALPHABETICAL) else onSongsSortChange(SetlistSortMode.ALPHABETICAL)
                        })
                        DropdownMenuItem(text = { Text("Alfabético ↓") }, onClick = {
                            showSortMenu = false
                            if (selectedTab == 0) onSetlistsSortChange(SetlistSortMode.ALPHABETICAL_DESC) else onSongsSortChange(SetlistSortMode.ALPHABETICAL_DESC)
                        })
                    }
                }
            }
        }
    }

    if (showCreateSetlistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateSetlistDialog = false }, title = { Text("Nuevo Setlist") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nombre (ej. Repertorio Verano)") }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch(Dispatchers.IO) {
                            val nextIdx = database.setlistDao().getNextSetlistOrderIndex()
                            database.setlistDao().insertSetlist(SetlistEntity(name = name.trim(), customOrderIndex = nextIdx))
                        }
                        showCreateSetlistDialog = false
                    }
                }) { Text("Crear") }
            },
            dismissButton = { TextButton({ showCreateSetlistDialog = false }) { Text("Cancelar") } }
        )
    }

    if (showBibliotecaPlusSheet) {
        ModalBottomSheet({ showBibliotecaPlusSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Biblioteca", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem(headlineContent = { Text("Nuevo") }, supportingContent = { Text("Crea una partitura desde plantilla") }, leadingContent = { Icon(Icons.Default.Edit, null) },
                    modifier = Modifier.clickable { showBibliotecaPlusSheet = false; showNewSongDialog = true })
                ListItem(headlineContent = { Text("Importar") }, supportingContent = { Text("Carga archivos (.musicxml, .mxl, .html, .zip) o carpetas") }, leadingContent = { Icon(Icons.Default.FileUpload, null) },
                    modifier = Modifier.clickable { showBibliotecaPlusSheet = false; showImportOptionsSheet = true })
            }
        }
    }

    if (showNewSongDialog) {
        NewBlankSongDialog(onDismiss = { showNewSongDialog = false }) { title, composer, style, bpm, beats, beatType, barsPerLine, measureCount ->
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
                Text("Importar partituras o setlists", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem(headlineContent = { Text("Archivos (.musicxml, .xml, .mxl, .html, .zip)") }, supportingContent = { Text("Importa temas o playlists de iReal (.html), MusicXML o .zip") },
                    leadingContent = { Icon(Icons.Default.AudioFile, null) }, modifier = Modifier.clickable { showImportOptionsSheet = false; onImportFilesClick() })
                ListItem(headlineContent = { Text("Carpeta entera (Colección)") }, supportingContent = { Text("Importa todas las partituras de una carpeta y sus subcarpetas") },
                    leadingContent = { Icon(Icons.Default.FolderOpen, null) }, modifier = Modifier.clickable { showImportOptionsSheet = false; onImportFolderClick() })
            }
        }
    }

    longPressedSong?.let { song ->
        ModalBottomSheet({ longPressedSong = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(headlineContent = { Text("Exportar como PDF") }, leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { longPressedSong = null; onExportSongPdf(song) })
                ListItem(headlineContent = { Text("Exportar como MusicXML (.musicxml)") }, leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { longPressedSong = null; onExportSongXml(song) })
                ListItem(headlineContent = { Text("Duplicar canción") }, leadingContent = { Icon(Icons.Default.ContentCopy, null) },
                    modifier = Modifier.clickable { val s = song; longPressedSong = null; scope.launch(Dispatchers.IO) { duplicateSong(context, database, s) } })
                ListItem(headlineContent = { Text("Eliminar canción", color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { val s = song; longPressedSong = null; scope.launch(Dispatchers.IO) { database.songDao().deleteSong(s) } })
            }
        }
    }

    longPressedSetlist?.let { setlist ->
        ModalBottomSheet({ longPressedSetlist = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(headlineContent = { Text("Exportar Setlist como PDF") }, supportingContent = { Text("Genera un PDF con todas las partituras en orden y transpuestas") },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistPdf(setlist) })
                ListItem(headlineContent = { Text("Exportar lista numerada (PDF)") }, supportingContent = { Text("Hoja con los títulos numerados en el orden actual del setlist") },
                    leadingContent = { Icon(Icons.AutoMirrored.Filled.FormatListNumbered, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistIndexPdf(setlist) })
                ListItem(headlineContent = { Text("Exportar canciones MusicXML (.zip)") }, supportingContent = { Text("Todos los .musicxml numerados y transpuestos en un ZIP") },
                    leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistXmlZip(setlist) })
                ListItem(headlineContent = { Text("Exportar paquete RaScore (.zip)") }, supportingContent = { Text("Para compartir con otro móvil con tonos y anotaciones") },
                    leadingContent = { Icon(Icons.Default.Share, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistBundle(setlist) })
                ListItem(headlineContent = { Text("Duplicar setlist") }, leadingContent = { Icon(Icons.Default.ContentCopy, null) },
                    modifier = Modifier.clickable { val sl = setlist; longPressedSetlist = null; scope.launch(Dispatchers.IO) { duplicateSetlist(database, sl) } })
                ListItem(headlineContent = { Text("Eliminar setlist", color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { val sl = setlist; longPressedSetlist = null; scope.launch(Dispatchers.IO) { database.setlistDao().deleteSetlist(sl) } })
            }
        }
    }
}

@Composable
private fun AlphabetFastScroller(descending: Boolean, onSelectLetter: (Char) -> Unit, onRelease: () -> Unit, modifier: Modifier = Modifier) {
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
        letters.forEach { ch ->
            Text("$ch", fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { onSelectLetter(ch) })
        }
    }
}

private fun normalizedInitial(title: String): Char {
    val clean = Normalizer.normalize(title.trim().uppercase(), Normalizer.Form.NFD).replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    return clean.firstOrNull { it in 'A'..'Z' } ?: 'A'
}

private fun findSongIndexForLetter(songs: List<SongEntity>, letter: Char, descending: Boolean): Int {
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

private suspend fun duplicateSong(context: Context, database: AppDatabase, src: SongEntity) {
    val srcFile = File(src.localXmlPath); if (!srcFile.exists()) return
    val newTitle = "${src.title} (Copia)"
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

private suspend fun duplicateSetlist(database: AppDatabase, src: SetlistEntity) {
    val nextIdx = database.setlistDao().getNextSetlistOrderIndex()
    val newId = database.setlistDao().insertSetlist(src.copy(id = 0, name = "${src.name} (Copia)", customOrderIndex = nextIdx))
    database.setlistDao().observeSetlistItems(src.id).first().forEach { d -> database.setlistDao().insertSetlistItem(d.item.copy(id = 0, setlistId = newId)) }
}

private enum class NewChartTemplate(val label: String, val barsPerLine: Int, val lineCount: Int) {
    BLANK("En blanco (1 línea)", 4, 1),
    FOUR_BY_TWELVE("4 compases × 12 líneas", 4, 12),
    EIGHT_BY_TWELVE("8 compases × 12 líneas", 8, 12)
}

@Composable
private fun NewBlankSongDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, composer: String, style: String, bpm: Int?, beats: Int, beatType: Int, barsPerLine: Int, measureCount: Int) -> Unit
) {
    var title by remember { mutableStateOf("") }; var composer by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("") }; var bpmText by remember { mutableStateOf("120") }
    var selectedTs by remember { mutableStateOf(4 to 4) }
    var template by remember { mutableStateOf(NewChartTemplate.FOUR_BY_TWELVE) }
    val timeOptions = listOf(4 to 4, 3 to 4, 2 to 4, 6 to 8, 12 to 8)

    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Nueva partitura") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(composer, { composer = it }, label = { Text("Compositor (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(style, { style = it }, label = { Text("Estilo") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(bpmText, { bpmText = it.filter { ch -> ch.isDigit() }.take(3) }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.width(90.dp))
                }
                Text("Plantilla", style = MaterialTheme.typography.labelMedium)
                NewChartTemplate.entries.forEach { tpl ->
                    FilterChip(selected = template == tpl, onClick = { template = tpl }, label = { Text(tpl.label) }, modifier = Modifier.fillMaxWidth())
                }
                Text("Compás", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    timeOptions.forEach { ts -> FilterChip(selectedTs == ts, { selectedTs = ts }, { Text("${ts.first}/${ts.second}") }) }
                }
            }
        },
        confirmButton = {
            Button(enabled = title.isNotBlank(), onClick = {
                onCreate(title.trim(), composer.trim(), style.trim(), bpmText.toIntOrNull()?.takeIf { it in 30..320 },
                    selectedTs.first, selectedTs.second, template.barsPerLine, template.barsPerLine * template.lineCount)
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } }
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
    sb.appendLine("""    <encoding><software>iReal Pro</software></encoding>""")
    sb.appendLine("""    <miscellaneous><miscellaneous-field name="bars-per-line">$barsPerLine</miscellaneous-field></miscellaneous>""")
    sb.appendLine("""  </identification>""")
    sb.appendLine("""  <part-list><score-part id="P1"><part-name>Lead sheet</part-name></score-part></part-list>""").appendLine("""  <part id="P1">""")
    for (i in 1..measureCount) {
        sb.appendLine("""    <measure number="$i">""")
        if (i > 1 && (i - 1) % barsPerLine == 0) sb.appendLine("""      <print new-system="yes"/>""")
        if (i == 1) {
            sb.appendLine("""      <attributes><divisions>$div</divisions><key><fifths>0</fifths><mode>major</mode></key><time><beats>$beats</beats><beat-type>$beatType</beat-type></time></attributes>""")
            if (bpm != null) sb.appendLine("""      <direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>$bpm</per-minute></metronome></direction-type><sound tempo="$bpm"/></direction>""")
            sb.appendLine("""      <barline location="left"><bar-style>light-light</bar-style></barline>""")
        }
        if (i == measureCount) sb.appendLine("""      <barline location="right"><bar-style>light-heavy</bar-style></barline>""")
        sb.appendLine("""      <note><rest/><duration>$dur</duration></note>""").appendLine("""    </measure>""")
    }
    return sb.appendLine("""  </part>""").appendLine("""</score-partwise>""").toString()
}

private fun escapeXmlText(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

@Composable
fun EmptyStateBox(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text = message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
