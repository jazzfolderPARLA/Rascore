package com.tuapp.chords.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuapp.chords.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    database: AppDatabase,
    isImporting: Boolean,
    onOpenSong: (SongEntity) -> Unit,
    onOpenSetlist: (SetlistEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onImportFilesClick: () -> Unit,
    onImportFolderClick: () -> Unit,
    onExportSongPdf: (SongEntity) -> Unit,
    onExportSongXml: (SongEntity) -> Unit,
    onExportSetlistPdf: (SetlistEntity) -> Unit,
    onExportSetlistXmlZip: (SetlistEntity) -> Unit,
    onExportSetlistBundle: (SetlistEntity) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateSetlistDialog by remember { mutableStateOf(false) }
    var showImportOptionsSheet by remember { mutableStateOf(false) }
    var longPressedSong by remember { mutableStateOf<SongEntity?>(null) }
    var longPressedSetlist by remember { mutableStateOf<SetlistEntity?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val songs by database.songDao().observeAllSongs().collectAsState(initial = emptyList())
    val setlists by database.setlistDao().observeAllSetlists().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    val filteredSongs = remember(songs, searchQuery) {
        if (searchQuery.isBlank()) songs
        else songs.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.composer.contains(searchQuery, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Rascore", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                actions = {
                    TextButton(
                        onClick = { showImportOptionsSheet = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Importar")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Ajustes")
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showCreateSetlistDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Nuevo Setlist") }
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = { showImportOptionsSheet = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.LibraryAdd, contentDescription = null) },
                    text = { Text("Importar") }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (isImporting) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Setlists (${setlists.size})") }, icon = { Icon(Icons.Default.QueueMusic, contentDescription = null) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Biblioteca (${songs.size})") }, icon = { Icon(Icons.Default.MusicNote, contentDescription = null) })
            }

            if (selectedTab == 0) {
                if (setlists.isEmpty()) {
                    EmptyStateBox("Aún no tienes setlists.\nCrea uno con '+' o importa un .zip / .html / carpeta.")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(setlists, key = { it.id }) { setlist ->
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = { onOpenSetlist(setlist) },
                                            onLongClick = { longPressedSetlist = setlist }
                                        )
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = if (setlist.sortMode == SetlistSortMode.ALPHABETICAL) "Orden alfabético (A-Z)" else "Orden personalizado",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Default.MoreVert, contentDescription = "Opciones", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { longPressedSetlist = setlist })
                                }
                            }
                        }
                        item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            } else {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar por título o compositor...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                )

                if (filteredSongs.isEmpty()) {
                    EmptyStateBox("No hay canciones.\nPulsa 'Importar' para cargar .musicxml, .mxl, .html, carpetas o .zip.")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        items(filteredSongs, key = { it.id }) { song ->
                            ListItem(
                                headlineContent = { Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = if (song.composer.isNotBlank()) { { Text(song.composer, maxLines = 1) } } else null,
                                leadingContent = { Icon(Icons.Default.Description, contentDescription = null) },
                                modifier = Modifier.combinedClickable(
                                    onClick = { onOpenSong(song) },
                                    onLongClick = { longPressedSong = song }
                                )
                            )
                            HorizontalDivider()
                        }
                        item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            }
        }
    }

    if (showCreateSetlistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateSetlistDialog = false },
            title = { Text("Nuevo Setlist") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre (ej. Repertorio Verano)") }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch(Dispatchers.IO) { database.setlistDao().insertSetlist(SetlistEntity(name = name.trim())) }
                        showCreateSetlistDialog = false
                    }
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showCreateSetlistDialog = false }) { Text("Cancelar") } }
        )
    }

    if (showImportOptionsSheet) {
        ModalBottomSheet(onDismissRequest = { showImportOptionsSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Importar partituras o setlists", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem(
                    headlineContent = { Text("Archivos (.musicxml, .xml, .mxl, .html, .zip)") },
                    supportingContent = { Text("Importa temas o playlists de iReal (.html), MusicXML o .zip") },
                    leadingContent = { Icon(Icons.Default.AudioFile, contentDescription = null) },
                    modifier = Modifier.clickable { showImportOptionsSheet = false; onImportFilesClick() }
                )
                ListItem(
                    headlineContent = { Text("Carpeta entera (Colección)") },
                    supportingContent = { Text("Importa todas las partituras de una carpeta y sus subcarpetas") },
                    leadingContent = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                    modifier = Modifier.clickable { showImportOptionsSheet = false; onImportFolderClick() }
                )
            }
        }
    }

    longPressedSong?.let { song ->
        ModalBottomSheet(onDismissRequest = { longPressedSong = null }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(
                    headlineContent = { Text("Exportar como PDF") },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                    modifier = Modifier.clickable { longPressedSong = null; onExportSongPdf(song) }
                )
                ListItem(
                    headlineContent = { Text("Exportar como MusicXML (.musicxml)") },
                    leadingContent = { Icon(Icons.Default.Code, contentDescription = null) },
                    modifier = Modifier.clickable { longPressedSong = null; onExportSongXml(song) }
                )
                ListItem(
                    headlineContent = { Text("Eliminar canción", color = MaterialTheme.colorScheme.error) },
                    leadingContent = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable {
                        val toDelete = song; longPressedSong = null
                        scope.launch(Dispatchers.IO) { database.songDao().deleteSong(toDelete) }
                    }
                )
            }
        }
    }

    longPressedSetlist?.let { setlist ->
        ModalBottomSheet(onDismissRequest = { longPressedSetlist = null }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(
                    headlineContent = { Text("Exportar Setlist como PDF") },
                    supportingContent = { Text("Genera un PDF con todos los temas en orden y transpuestos") },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                    modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistPdf(setlist) }
                )
                ListItem(
                    headlineContent = { Text("Exportar canciones MusicXML (.zip)") },
                    supportingContent = { Text("Todos los .musicxml numerados y transpuestos en un ZIP") },
                    leadingContent = { Icon(Icons.Default.Code, contentDescription = null) },
                    modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistXmlZip(setlist) }
                )
                ListItem(
                    headlineContent = { Text("Exportar paquete Rascore (.zip)") },
                    supportingContent = { Text("Para compartir con otro móvil con tonos y anotaciones") },
                    leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                    modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistBundle(setlist) }
                )
                ListItem(
                    headlineContent = { Text("Eliminar setlist", color = MaterialTheme.colorScheme.error) },
                    leadingContent = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable {
                        val toDelete = setlist; longPressedSetlist = null
                        scope.launch(Dispatchers.IO) { database.setlistDao().deleteSetlist(toDelete) }
                    }
                )
            }
        }
    }
}

@Composable
fun EmptyStateBox(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text = message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
