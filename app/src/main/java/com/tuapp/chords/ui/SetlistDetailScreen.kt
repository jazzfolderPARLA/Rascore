package com.tuapp.chords.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuapp.chords.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SetlistDetailScreen(
    setlistId: Long,
    database: AppDatabase,
    onBack: () -> Unit,
    onOpenSongAtIndex: (orderedSongs: List<SetlistSongDetail>, index: Int) -> Unit,
    onExportSetlistBundle: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit,
    onExportSetlistPdf: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit,
    onExportSetlistXmlZip: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit,
    onExportSongPdf: (detail: SetlistSongDetail) -> Unit,
    onExportSongXml: (detail: SetlistSongDetail) -> Unit
) {
    val allSetlists by database.setlistDao().observeAllSetlists().collectAsState(initial = emptyList())
    val setlist = allSetlists.find { it.id == setlistId }

    val rawItems by database.setlistDao().observeSetlistItems(setlistId).collectAsState(initial = emptyList())
    val allSongs by database.songDao().observeAllSongs().collectAsState(initial = emptyList())

    var showAddSongsDialog by remember { mutableStateOf(false) }
    var showExportSetlistSheet by remember { mutableStateOf(false) }
    var longPressedItem by remember { mutableStateOf<SetlistSongDetail?>(null) }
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = { Text(setlist?.name ?: "Setlist", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
                actions = {
                    if (setlist != null && sortedItems.isNotEmpty()) {
                        IconButton(onClick = { showExportSetlistSheet = true }) {
                            Icon(Icons.Default.Share, contentDescription = "Exportar setlist")
                        }
                    }
                    if (setlist != null) {
                        val isAlpha = setlist.sortMode == SetlistSortMode.ALPHABETICAL
                        FilledTonalButton(
                            onClick = {
                                val nextMode = if (isAlpha) SetlistSortMode.CUSTOM else SetlistSortMode.ALPHABETICAL
                                scope.launch(Dispatchers.IO) { database.setlistDao().updateSetlist(setlist.copy(sortMode = nextMode)) }
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color.White.copy(alpha = 0.22f),
                                contentColor = Color.White
                            ),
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
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Añadir temas") }
            )
        }
    ) { padding ->
        if (sortedItems.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                EmptyStateBox("Este setlist está vacío.\nPulsa 'Añadir temas' para agregar canciones.")
            }
        } else {
            val isManualOrder = setlist?.sortMode == SetlistSortMode.CUSTOM
            LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(vertical = 8.dp)) {
                itemsIndexed(sortedItems, key = { _, detail -> detail.item.id }) { index, detail ->
                    val transposeLabel = formatSetlistTransposeBadge(detail)
                    ListItem(
                        leadingContent = { Text("${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(detail.song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = if (transposeLabel != null) { { Text(transposeLabel, color = MaterialTheme.colorScheme.secondary) } } else null,
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isManualOrder) {
                                    IconButton(enabled = index > 0, onClick = { scope.launch(Dispatchers.IO) { swapItemsOrder(database, sortedItems, index, index - 1) } }) {
                                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir")
                                    }
                                    IconButton(enabled = index < sortedItems.lastIndex, onClick = { scope.launch(Dispatchers.IO) { swapItemsOrder(database, sortedItems, index, index + 1) } }) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Bajar")
                                    }
                                }
                                IconButton(onClick = { scope.launch(Dispatchers.IO) { database.setlistDao().deleteSetlistItem(detail.item.id) } }) {
                                    Icon(Icons.Default.Close, contentDescription = "Quitar")
                                }
                            }
                        },
                        modifier = Modifier.combinedClickable(
                            onClick = { onOpenSongAtIndex(sortedItems, index) },
                            onLongClick = { longPressedItem = detail }
                        )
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
                        database.setlistDao().insertSetlistItem(SetlistItemEntity(setlistId = setlistId, songId = song.id, customOrderIndex = nextIdx++))
                    }
                }
                showAddSongsDialog = false
            },
            onDismiss = { showAddSongsDialog = false }
        )
    }

    if (showExportSetlistSheet && setlist != null) {
        ModalBottomSheet(onDismissRequest = { showExportSetlistSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("Exportar ${setlist.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(
                    headlineContent = { Text("Exportar como PDF") },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                    modifier = Modifier.clickable { showExportSetlistSheet = false; onExportSetlistPdf(setlist, sortedItems) }
                )
                ListItem(
                    headlineContent = { Text("Exportar canciones MusicXML (.zip)") },
                    leadingContent = { Icon(Icons.Default.Code, contentDescription = null) },
                    modifier = Modifier.clickable { showExportSetlistSheet = false; onExportSetlistXmlZip(setlist, sortedItems) }
                )
                ListItem(
                    headlineContent = { Text("Exportar paquete Rascore (.zip)") },
                    leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                    modifier = Modifier.clickable { showExportSetlistSheet = false; onExportSetlistBundle(setlist, sortedItems) }
                )
            }
        }
    }

    longPressedItem?.let { detail ->
        ModalBottomSheet(onDismissRequest = { longPressedItem = null }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(detail.song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(
                    headlineContent = { Text("Exportar como PDF (en tono del setlist)") },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                    modifier = Modifier.clickable { longPressedItem = null; onExportSongPdf(detail) }
                )
                ListItem(
                    headlineContent = { Text("Exportar como MusicXML (transpuesto)") },
                    leadingContent = { Icon(Icons.Default.Code, contentDescription = null) },
                    modifier = Modifier.clickable { longPressedItem = null; onExportSongXml(detail) }
                )
                ListItem(
                    headlineContent = { Text("Quitar del setlist", color = MaterialTheme.colorScheme.error) },
                    leadingContent = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable {
                        val toRemove = detail.item.id; longPressedItem = null
                        scope.launch(Dispatchers.IO) { database.setlistDao().deleteSetlistItem(toRemove) }
                    }
                )
            }
        }
    }
}

@Composable
private fun AddSongsToSetlistDialog(allSongs: List<SongEntity>, onAddSelected: (List<SongEntity>) -> Unit, onDismiss: () -> Unit) {
    val selectedIds = remember { mutableStateListOf<Long>() }
    var filter by remember { mutableStateOf("") }
    val filtered = remember(allSongs, filter) {
        if (filter.isBlank()) allSongs else allSongs.filter { it.title.contains(filter, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Añadir canciones") },
        text = {
            Column(modifier = Modifier.heightIn(max = 380.dp)) {
                OutlinedTextField(value = filter, onValueChange = { filter = it }, placeholder = { Text("Filtrar...") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                LazyColumn {
                    items(filtered, key = { it.id }) { song ->
                        val checked = selectedIds.contains(song.id)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { if (checked) selectedIds.remove(song.id) else selectedIds.add(song.id) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { if (it) selectedIds.add(song.id) else selectedIds.remove(song.id) })
                            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onAddSelected(allSongs.filter { it.id in selectedIds }) }, enabled = selectedIds.isNotEmpty()) {
                Text("Añadir (${selectedIds.size})")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

private suspend fun swapItemsOrder(database: AppDatabase, currentList: List<SetlistSongDetail>, fromIndex: Int, toIndex: Int) {
    val mutable = currentList.toMutableList()
    val moved = mutable.removeAt(fromIndex)
    mutable.add(toIndex, moved)
    mutable.forEachIndexed { idx, detail -> database.setlistDao().updateItemOrder(detail.item.id, idx) }
}

private fun formatSetlistTransposeBadge(detail: SetlistSongDetail): String? {
    val shift = detail.item.transposeSemitones
    val targetFifths = detail.item.targetFifths
    if (shift == 0 && (targetFifths == null || targetFifths == detail.song.originalFifths)) return null
    val fifthsMap = mapOf(0 to "C", 1 to "G", 2 to "D", 3 to "A", 4 to "E", 5 to "B", 6 to "F#", -1 to "F", -2 to "Bb", -3 to "Eb", -4 to "Ab", -5 to "Db", -6 to "Gb")
    val minorMap = mapOf(0 to "Am", 1 to "Em", 2 to "Bm", 3 to "F#m", 4 to "C#m", 5 to "G#m", -1 to "Dm", -2 to "Gm", -3 to "Cm", -4 to "Fm", -5 to "Bbm", -6 to "Ebm")
    val keyLabel = targetFifths?.let { if (detail.song.isMinor) minorMap[it] else fifthsMap[it] }
    return if (keyLabel != null) "Transportado a $keyLabel" else "Transposición: +$shift st"
}
