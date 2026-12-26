package com.tuapp.chords.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.tuapp.chords.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SetlistDetailScreen(
    setlistId: Long, database: AppDatabase, isBusy: Boolean = false, onBack: () -> Unit,
    onOpenSongAtIndex: (orderedSongs: List<SetlistSongDetail>, index: Int) -> Unit,
    onImportFilesToSetlist: (setlistId: Long) -> Unit = {},
    onImportFolderToSetlist: (setlistId: Long) -> Unit = {},
    onExportSetlistBundle: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit,
    onExportSetlistPdf: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit,
    onExportSetlistIndexPdf: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit = { _, _ -> },
    onExportSetlistXmlZip: (setlist: SetlistEntity, items: List<SetlistSongDetail>) -> Unit,
    onExportSongPdf: (detail: SetlistSongDetail) -> Unit,
    onExportSongXml: (detail: SetlistSongDetail) -> Unit
) {
    val isEs = LocalIsSpanish.current
    val allSetlists by database.setlistDao().observeAllSetlists().collectAsState(initial = emptyList())
    val setlist = allSetlists.find { it.id == setlistId }
    val rawItems by database.setlistDao().observeSetlistItems(setlistId).collectAsState(initial = emptyList())
    val allSongs by database.songDao().observeAllSongs().collectAsState(initial = emptyList())

    val context = LocalContext.current
    val appIconBitmap = remember(context) {
        runCatching {
            val d = context.packageManager.getApplicationIcon(context.applicationInfo)
            val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 72, 72); d.draw(AndroidCanvas(bmp)); bmp.asImageBitmap()
        }.getOrNull()
    }

    var isEditMode by rememberSaveable(setlistId) { mutableStateOf(false) }
    var showPlusSheet by remember { mutableStateOf(false) }
    var showAddSongsDialog by remember { mutableStateOf(false) }
    var showExportSetlistSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var longPressedItem by remember { mutableStateOf<SetlistSongDetail?>(null) }
    var pendingDeleteItem by remember { mutableStateOf<SetlistSongDetail?>(null) }
    val scope = rememberCoroutineScope()

    val sortMode = setlist?.sortMode ?: SetlistSortMode.CUSTOM
    val sortedItems = remember(rawItems, sortMode) {
        val collator = Collator.getInstance(Locale.getDefault())
        when (sortMode) {
            SetlistSortMode.ALPHABETICAL -> rawItems.sortedWith { a, b -> collator.compare(a.song.title, b.song.title) }
            SetlistSortMode.ALPHABETICAL_DESC -> rawItems.sortedWith { a, b -> collator.compare(b.song.title, a.song.title) }
            SetlistSortMode.CUSTOM -> rawItems.sortedBy { it.item.customOrderIndex }
        }
    }

    val dragList = remember { mutableStateListOf<SetlistSongDetail>() }
    var draggingItemId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeightPx = remember { mutableStateMapOf<Long, Int>() }
    val latestSetlist by rememberUpdatedState(setlist)

    LaunchedEffect(sortedItems, draggingItemId) {
        if (draggingItemId == null) { dragList.clear(); dragList.addAll(sortedItems) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary, titleContentColor = Color.White,
                    navigationIconContentColor = Color.White, actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton({ if (isEditMode) isEditMode = false else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Volver", "Back"))
                    }
                },
                title = { Text(if (isEditMode) tr("Editar setlist", "Edit setlist") else (setlist?.name ?: "Setlist"), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
                actions = {
                    if (isEditMode) {
                        IconButton({ isEditMode = false }) { Icon(Icons.Default.Check, tr("Hecho", "Done"), tint = Color(0xFFFFEE58)) }
                    } else {
                        if (sortedItems.isNotEmpty()) IconButton({ isEditMode = true }) { Icon(Icons.Default.Edit, tr("Editar orden y canciones", "Edit order and songs")) }
                        if (setlist != null && sortedItems.isNotEmpty()) IconButton({ showExportSetlistSheet = true }) { Icon(Icons.Default.Share, tr("Exportar setlist", "Export setlist")) }
                    }
                }
            )
        },
        floatingActionButton = {
            if (!isEditMode) {
                FloatingActionButton({ showPlusSheet = true }, containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White) {
                    Icon(Icons.Default.Add, tr("Añadir o importar", "Add or import"))
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (isEditMode) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Arrastra el icono ≡ para reordenar o pulsa la papelera para quitar", "Drag the ≡ handle to reorder or tap the trash icon to remove"), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val displayItems = if (isEditMode) dragList else sortedItems
                if (displayItems.isEmpty()) {
                    EmptyStateBox(tr("Este setlist está vacío.\nPulsa '+' para agregar desde Biblioteca o importar archivos.", "This setlist is empty.\nTap '+' to add from Library or import files."))
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 6.dp)) {
                        itemsIndexed(displayItems, key = { _, d -> d.item.id }) { index, detail ->
                            val isDragging = draggingItemId == detail.item.id
                            val transposeLabel = formatSetlistTransposeBadge(detail, isEs)
                            Surface(
                                color = if (isDragging) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                                shadowElevation = if (isDragging) 8.dp else 0.dp,
                                modifier = Modifier.fillMaxWidth()
                                    .onSizeChanged { itemHeightPx[detail.item.id] = it.height }
                                    .zIndex(if (isDragging) 2f else 0f)
                                    .graphicsLayer { translationY = if (isDragging) dragOffsetY else 0f }
                            ) {
                                Column {
                                    ListItem(
                                        leadingContent = {
                                            if (isEditMode) {
                                                Box(
                                                    Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))
                                                        .pointerInput(detail.item.id) {
                                                            detectVerticalDragGestures(
                                                                onDragStart = { draggingItemId = detail.item.id; dragOffsetY = 0f },
                                                                onVerticalDrag = { change, dragAmount ->
                                                                    change.consume(); dragOffsetY += dragAmount
                                                                    val curIdx = dragList.indexOfFirst { it.item.id == detail.item.id }
                                                                    if (curIdx == -1) return@detectVerticalDragGestures
                                                                    val curH = (itemHeightPx[detail.item.id] ?: 140).coerceAtLeast(60)
                                                                    if (dragOffsetY > curH * 0.58f && curIdx < dragList.lastIndex) {
                                                                        val nextH = (itemHeightPx[dragList[curIdx + 1].item.id] ?: curH).coerceAtLeast(60)
                                                                        val moved = dragList.removeAt(curIdx); dragList.add(curIdx + 1, moved)
                                                                        dragOffsetY -= nextH
                                                                    } else if (dragOffsetY < -curH * 0.58f && curIdx > 0) {
                                                                        val prevH = (itemHeightPx[dragList[curIdx - 1].item.id] ?: curH).coerceAtLeast(60)
                                                                        val moved = dragList.removeAt(curIdx); dragList.add(curIdx - 1, moved)
                                                                        dragOffsetY += prevH
                                                                    }
                                                                },
                                                                onDragEnd = {
                                                                    val snapshot = dragList.toList()
                                                                    draggingItemId = null; dragOffsetY = 0f
                                                                    val sl = latestSetlist
                                                                    if (sl != null) {
                                                                        scope.launch(Dispatchers.IO) {
                                                                            snapshot.forEachIndexed { idx, d -> database.setlistDao().updateItemOrder(d.item.id, idx) }
                                                                            if (sl.sortMode != SetlistSortMode.CUSTOM) database.setlistDao().updateSetlist(sl.copy(sortMode = SetlistSortMode.CUSTOM))
                                                                        }
                                                                    }
                                                                },
                                                                onDragCancel = { draggingItemId = null; dragOffsetY = 0f }
                                                            )
                                                        }, contentAlignment = Alignment.Center
                                                ) { Icon(Icons.Default.DragHandle, tr("Arrastrar", "Drag"), tint = MaterialTheme.colorScheme.primary) }
                                            } else {
                                                Text("${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            }
                                        },
                                        headlineContent = { Text(detail.song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        supportingContent = if (transposeLabel != null) { { Text(transposeLabel, color = MaterialTheme.colorScheme.secondary) } } else null,
                                        trailingContent = if (isEditMode) {
                                            { IconButton({ pendingDeleteItem = detail }) { Icon(Icons.Default.Delete, tr("Quitar", "Remove"), tint = MaterialTheme.colorScheme.error) } }
                                        } else null,
                                        modifier = if (isEditMode) Modifier else Modifier.combinedClickable(onClick = { onOpenSongAtIndex(sortedItems, index) }, onLongClick = { longPressedItem = detail })
                                    )
                                    HorizontalDivider()
                                }
                            }
                        }
                        item { Spacer(Modifier.height(84.dp)) }
                    }
                }

                if (setlist != null && !isEditMode) {
                    Box(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                        FilledTonalButton({ showSortMenu = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                            if (appIconBitmap != null) {
                                Image(appIconBitmap, "RaScore", Modifier.size(20.dp).clip(RoundedCornerShape(5.dp)))
                            } else {
                                Icon(Icons.Default.MusicNote, null, Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(7.dp))
                            Text(when (sortMode) {
                                SetlistSortMode.ALPHABETICAL -> tr("Alfabético ↑", "A–Z ↑")
                                SetlistSortMode.ALPHABETICAL_DESC -> tr("Alfabético ↓", "Z–A ↓")
                                SetlistSortMode.CUSTOM -> tr("Manual", "Manual")
                            })
                        }
                        DropdownMenu(showSortMenu, { showSortMenu = false }) {
                            DropdownMenuItem({ Text(tr("Manual", "Manual")) }, { showSortMenu = false; scope.launch(Dispatchers.IO) { database.setlistDao().updateSetlist(setlist.copy(sortMode = SetlistSortMode.CUSTOM)) } })
                            DropdownMenuItem({ Text(tr("Alfabético ↑", "A–Z ↑")) }, { showSortMenu = false; scope.launch(Dispatchers.IO) { database.setlistDao().updateSetlist(setlist.copy(sortMode = SetlistSortMode.ALPHABETICAL)) } })
                            DropdownMenuItem({ Text(tr("Alfabético ↓", "Z–A ↓")) }, { showSortMenu = false; scope.launch(Dispatchers.IO) { database.setlistDao().updateSetlist(setlist.copy(sortMode = SetlistSortMode.ALPHABETICAL_DESC)) } })
                        }
                    }
                }
            }
        }
    }

    if (showPlusSheet) {
        ModalBottomSheet({ showPlusSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Añadir al setlist", "Add to setlist"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem({ Text(tr("Añadir desde Biblioteca", "Add from Library")) }, supportingContent = { Text(tr("Elige canciones ya guardadas en RaScore", "Pick songs already saved in RaScore")) },
                    leadingContent = { Icon(Icons.Default.LibraryMusic, null) }, modifier = Modifier.clickable { showPlusSheet = false; showAddSongsDialog = true })
                ListItem({ Text(tr("Importar archivos (.musicxml, .xml, .mxl, .html, .zip)", "Import files (.musicxml, .xml, .mxl, .html, .zip)")) }, supportingContent = { Text(tr("Importa a Biblioteca y los añade directo a este setlist", "Imports to Library and adds them straight to this setlist")) },
                    leadingContent = { Icon(Icons.Default.FileUpload, null) }, modifier = Modifier.clickable { showPlusSheet = false; onImportFilesToSetlist(setlistId) })
                ListItem({ Text(tr("Importar carpeta entera", "Import entire folder")) }, supportingContent = { Text(tr("Importa todas las partituras de una carpeta a este setlist", "Imports all charts from a folder into this setlist")) },
                    leadingContent = { Icon(Icons.Default.FolderOpen, null) }, modifier = Modifier.clickable { showPlusSheet = false; onImportFolderToSetlist(setlistId) })
            }
        }
    }

    pendingDeleteItem?.let { detail ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null }, title = { Text(tr("Quitar del setlist", "Remove from setlist")) },
            text = { Text(tr("¿Seguro que quieres quitar \"${detail.song.title}\" de este setlist?\n(La canción seguirá en tu Biblioteca.)", "Remove \"${detail.song.title}\" from this setlist?\n(The song will stay in your Library.)")) },
            confirmButton = {
                Button({
                    val id = detail.item.id; pendingDeleteItem = null
                    scope.launch(Dispatchers.IO) { database.setlistDao().deleteSetlistItem(id) }
                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text(tr("Quitar", "Remove")) }
            },
            dismissButton = { TextButton({ pendingDeleteItem = null }) { Text(tr("Cancelar", "Cancel")) } }
        )
    }

    if (showAddSongsDialog) {
        AddSongsToSetlistDialog(
            allSongs = allSongs,
            onAddSelected = { selectedSongs ->
                scope.launch(Dispatchers.IO) {
                    var nextIdx = database.setlistDao().getNextOrderIndex(setlistId)
                    selectedSongs.forEach { song -> database.setlistDao().insertSetlistItem(SetlistItemEntity(setlistId = setlistId, songId = song.id, customOrderIndex = nextIdx++)) }
                }
                showAddSongsDialog = false
            },
            onDismiss = { showAddSongsDialog = false }
        )
    }

    if (showExportSetlistSheet && setlist != null) {
        ModalBottomSheet({ showExportSetlistSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text("${tr("Exportar", "Export")} ${setlist.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem({ Text(tr("Exportar partituras (PDF)", "Export charts (PDF)")) }, leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { showExportSetlistSheet = false; onExportSetlistPdf(setlist, sortedItems) })
                ListItem({ Text(tr("Exportar lista numerada (PDF)", "Export numbered list (PDF)")) }, leadingContent = { Icon(Icons.Default.FormatListNumbered, null) }, modifier = Modifier.clickable { showExportSetlistSheet = false; onExportSetlistIndexPdf(setlist, sortedItems) })
                ListItem({ Text(tr("Exportar canciones MusicXML (.zip)", "Export MusicXML songs (.zip)")) }, leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { showExportSetlistSheet = false; onExportSetlistXmlZip(setlist, sortedItems) })
                ListItem({ Text(tr("Exportar paquete RaScore (.zip)", "Export RaScore bundle (.zip)")) }, leadingContent = { Icon(Icons.Default.Share, null) }, modifier = Modifier.clickable { showExportSetlistSheet = false; onExportSetlistBundle(setlist, sortedItems) })
            }
        }
    }

    longPressedItem?.let { detail ->
        ModalBottomSheet({ longPressedItem = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(detail.song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem({ Text(tr("Exportar como PDF (en tono del setlist)", "Export as PDF (in setlist key)")) }, leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { longPressedItem = null; onExportSongPdf(detail) })
                ListItem({ Text(tr("Exportar como MusicXML (transpuesto)", "Export as MusicXML (transposed)")) }, leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { longPressedItem = null; onExportSongXml(detail) })
                ListItem({ Text(tr("Quitar del setlist", "Remove from setlist"), color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { val d = detail; longPressedItem = null; pendingDeleteItem = d })
            }
        }
    }
}

@Composable
private fun AddSongsToSetlistDialog(allSongs: List<SongEntity>, onAddSelected: (List<SongEntity>) -> Unit, onDismiss: () -> Unit) {
    val selectedIds = remember { mutableStateListOf<Long>() }
    var filter by remember { mutableStateOf("") }
    var activeScrubLetter by remember { mutableStateOf<Char?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val sortedAll = remember(allSongs) {
        val collator = Collator.getInstance(Locale.getDefault())
        allSongs.sortedWith { a, b -> collator.compare(a.title, b.title) }
    }
    val filtered = remember(sortedAll, filter) {
        if (filter.isBlank()) sortedAll else sortedAll.filter { it.title.contains(filter, true) || it.composer.contains(filter, true) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.86f)) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Añadir canciones", "Add songs"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(tr("${selectedIds.size} seleccionada(s) de ${filtered.size}", "${selectedIds.size} selected of ${filtered.size}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, tr("Cerrar", "Close")) }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = filter, onValueChange = { filter = it }, placeholder = { Text(tr("Buscar por título o compositor...", "Search by title or composer...")) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = if (filter.isNotEmpty()) { { IconButton({ filter = "" }) { Icon(Icons.Default.Clear, tr("Limpiar", "Clear")) } } } else null,
                    singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (filtered.isEmpty()) {
                        EmptyStateBox(tr("No se encontraron canciones.", "No songs found."))
                    } else {
                        val showRail = filtered.size >= 8
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(end = if (showRail) 28.dp else 0.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            itemsIndexed(filtered, key = { _, s -> s.id }) { _, song ->
                                val checked = selectedIds.contains(song.id)
                                Surface(
                                    onClick = { if (checked) selectedIds.remove(song.id) else selectedIds.add(song.id) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                ) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(if (checked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                                            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(song.title, fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (song.composer.isNotBlank()) Text(song.composer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                        if (showRail) {
                            AlphabetFastScroller(
                                descending = false,
                                onSelectLetter = { letter ->
                                    activeScrubLetter = letter
                                    val idx = findSongIndexForLetter(filtered, letter, false)
                                    if (idx >= 0) scope.launch { listState.scrollToItem(idx) }
                                },
                                onRelease = { activeScrubLetter = null },
                                modifier = Modifier.align(Alignment.CenterEnd).padding(vertical = 4.dp)
                            )
                        }
                        activeScrubLetter?.let { ch ->
                            Box(Modifier.align(Alignment.CenterEnd).padding(end = 36.dp).size(50.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                                Text("$ch", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onDismiss, Modifier.weight(1f)) { Text(tr("Cancelar", "Cancel")) }
                    Button({ onAddSelected(sortedAll.filter { it.id in selectedIds }) }, enabled = selectedIds.isNotEmpty(), modifier = Modifier.weight(1.4f)) {
                        Text("${tr("Añadir", "Add")} (${selectedIds.size})", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun formatSetlistTransposeBadge(detail: SetlistSongDetail, isEs: Boolean): String? {
    val shift = detail.item.transposeSemitones
    val targetFifths = detail.item.targetFifths
    if (shift == 0 && (targetFifths == null || targetFifths == detail.song.originalFifths)) return null
    val fifthsMap = mapOf(0 to "C", 1 to "G", 2 to "D", 3 to "A", 4 to "E", 5 to "B", 6 to "F#", 7 to "C#", 8 to "G#", 10 to "A#", -1 to "F", -2 to "Bb", -3 to "Eb", -4 to "Ab", -5 to "Db", -6 to "Gb")
    val minorMap = mapOf(0 to "Am", 1 to "Em", 2 to "Bm", 3 to "F#m", 4 to "C#m", 5 to "G#m", 6 to "D#m", 7 to "A#m", -1 to "Dm", -2 to "Gm", -3 to "Cm", -4 to "Fm", -5 to "Bbm", -6 to "Ebm")
    val keyLabel = targetFifths?.let { if (detail.song.isMinor) minorMap[it] else fifthsMap[it] }
    return if (keyLabel != null) trS(isEs, "Transportado a $keyLabel", "Transposed to $keyLabel") else trS(isEs, "Transposición: +$shift st", "Transpose: +$shift st")
}
