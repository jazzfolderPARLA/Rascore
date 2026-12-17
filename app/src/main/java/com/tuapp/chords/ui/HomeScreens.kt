package com.tuapp.chords.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuapp.chords.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    database: AppDatabase,
    isImporting: Boolean,
    onOpenSong: (SongEntity) -> Unit,
    onOpenSetlist: (SetlistEntity) -> Unit,
    onImportFilesClick: () -> Unit,
    onImportFolderClick: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateSetlistDialog by remember { mutableStateOf(false) }
    var showImportOptionsSheet by remember { mutableStateOf(false) }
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
                actions = {
                    TextButton(onClick = { showImportOptionsSheet = true }) {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Importar")
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showCreateSetlistDialog = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Nuevo Setlist") }
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = { showImportOptionsSheet = true },
                    icon = { Icon(Icons.Default.LibraryAdd, contentDescription = null) },
                    text = { Text("Importar") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isImporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Setlists (${setlists.size})") },
                    icon = { Icon(Icons.Default.QueueMusic, contentDescription = null) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Biblioteca (${songs.size})") },
                    icon = { Icon(Icons.Default.MusicNote, contentDescription = null) }
                )
            }

            if (selectedTab == 0) {
                if (setlists.isEmpty()) {
                    EmptyStateBox("Aún no tienes setlists.\nCrea uno con '+' o importa un .zip / carpeta.")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(setlists, key = { it.id }) { setlist ->
                            ElevatedCard(
                                onClick = { onOpenSetlist(setlist) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = setlist.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (setlist.sortMode == SetlistSortMode.ALPHABETICAL)
                                                "Orden alfabético (A-Z)" else "Orden personalizado",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        scope.launch(Dispatchers.IO) {
                                            database.setlistDao().deleteSetlist(setlist)
                                        }
                                    }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Borrar setlist")
                                    }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )

                if (filteredSongs.isEmpty()) {
                    EmptyStateBox("No hay canciones.\nPulsa 'Importar' para cargar .musicxml, .mxl, carpetas o .zip.")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredSongs, key = { it.id }) { song ->
                            ListItem(
                                headlineContent = {
                                    Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = if (song.composer.isNotBlank()) {
                                    { Text(song.composer, maxLines = 1) }
                                } else null,
                                leadingContent = { Icon(Icons.Default.Description, contentDescription = null) },
                                trailingContent = {
                                    IconButton(onClick = {
                                        scope.launch(Dispatchers.IO) {
                                            database.songDao().deleteSong(song)
                                        }
                                    }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar")
                                    }
                                },
                                modifier = Modifier.clickable { onOpenSong(song) }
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
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre (ej. Repertorio Verano)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            scope.launch(Dispatchers.IO) {
                                database.setlistDao().insertSetlist(SetlistEntity(name = name.trim()))
                            }
                            showCreateSetlistDialog = false
                        }
                    }
                ) { Text("Crear") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateSetlistDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showImportOptionsSheet) {
        ModalBottomSheet(onDismissRequest = { showImportOptionsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Importar partituras o setlists", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem(
                    headlineContent = { Text("Archivos (.musicxml, .xml, .mxl, .zip)") },
                    supportingContent = { Text("Importa 1 o varios temas a la vez, o un setlist/colección en .zip") },
                    leadingContent = { Icon(Icons.Default.AudioFile, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showImportOptionsSheet = false
                        onImportFilesClick()
                    }
                )
                ListItem(
                    headlineContent = { Text("Carpeta entera (Colección)") },
                    supportingContent = { Text("Importa todas las partituras de una carpeta y sus subcarpetas") },
                    leadingContent = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showImportOptionsSheet = false
                        onImportFolderClick()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetlistDetailScreen(
    setlistId: Long,
    database: AppDatabase,
    onBack: () -> Unit,
    onOpenSongAtIndex: (orderedSongs: List<SetlistSongDetail>, index: Int) -> Unit,
    onExportSetlist: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit
) {
    val allSetlists by database.setlistDao().observeAllSetlists().collectAsState(initial = emptyList())
    val setlist = allSetlists.find { it.id == setlistId }

    val rawItems by database.setlistDao().observeSetlistItems(setlistId).collectAsState(initial = emptyList())
    val allSongs by database.songDao().observeAllSongs().collectAsState(initial = emptyList())

    var showAddSongsDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val sortedItems = remember(rawItems, setlist?.sortMode) {
        if (setlist?.sortMode == SetlistSortMode.ALPHABETICAL) {
            val collator = Collator.getInstance(Locale("es", "ES"))
            rawItems.sortedWith { a, b -> collator.compare(a.song.title, b.song.title) }
        } else {
            rawItems.sortedBy { it.item.customOrderIndex }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = {
                    Text(setlist?.name ?: "Setlist", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (setlist != null && sortedItems.isNotEmpty()) {
                        IconButton(onClick = { onExportSetlist(setlist, sortedItems) }) {
                            Icon(Icons.Default.Share, contentDescription = "Exportar setlist (.zip)")
                        }
                    }
                    if (setlist != null) {
                        val isAlpha = setlist.sortMode == SetlistSortMode.ALPHABETICAL
                        FilledTonalButton(
                            onClick = {
                                val nextMode = if (isAlpha) SetlistSortMode.CUSTOM else SetlistSortMode.ALPHABETICAL
                                scope.launch(Dispatchers.IO) {
                                    database.setlistDao().updateSetlist(setlist.copy(sortMode = nextMode))
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isAlpha) "A-Z" else "Manual")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddSongsDialog = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Añadir temas") }
            )
        }
    ) { padding ->
        if (sortedItems.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                EmptyStateBox("Este setlist está vacío.\nPulsa 'Añadir temas' para agregar canciones de tu biblioteca.")
            }
        } else {
            val isManualOrder = setlist?.sortMode == SetlistSortMode.CUSTOM
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                itemsIndexed(sortedItems, key = { _, detail -> detail.item.id }) { index, detail ->
                    val transposeLabel = formatSetlistTransposeBadge(detail)
                    ListItem(
                        leadingContent = {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        headlineContent = {
                            Text(detail.song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = if (transposeLabel != null) {
                            { Text(transposeLabel, color = MaterialTheme.colorScheme.secondary) }
                        } else null,
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isManualOrder) {
                                    IconButton(
                                        enabled = index > 0,
                                        onClick = {
                                            scope.launch(Dispatchers.IO) {
                                                swapItemsOrder(database, sortedItems, index, index - 1)
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir")
                                    }
                                    IconButton(
                                        enabled = index < sortedItems.lastIndex,
                                        onClick = {
                                            scope.launch(Dispatchers.IO) {
                                                swapItemsOrder(database, sortedItems, index, index + 1)
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Bajar")
                                    }
                                }
                                IconButton(onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        database.setlistDao().deleteSetlistItem(detail.item.id)
                                    }
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Quitar")
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            onOpenSongAtIndex(sortedItems, index)
                        }
                    )
                    HorizontalDivider()
                }
                item { Spacer(Modifier.height(76.dp)) }
            }
        }
    }

    if (showAddSongsDialog) {
        AddSongsToSetlistDialog(
            allSongs = allSongs,
            onAddSelected = { selectedSongs ->
                scope.launch(Dispatchers.IO) {
                    var nextIdx = database.setlistDao().getNextOrderIndex(setlistId)
                    selectedSongs.forEach { song ->
                        database.setlistDao().insertSetlistItem(
                            SetlistItemEntity(
                                setlistId = setlistId,
                                songId = song.id,
                                customOrderIndex = nextIdx++
                            )
                        )
                    }
                }
                showAddSongsDialog = false
            },
            onDismiss = { showAddSongsDialog = false }
        )
    }
}

@Composable
private fun A
