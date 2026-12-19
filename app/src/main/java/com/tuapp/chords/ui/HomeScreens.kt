package com.tuapp.chords.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.MusicXmlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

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
    var showBibliotecaPlusSheet by remember { mutableStateOf(false) }
    var showNewSongDialog by remember { mutableStateOf(false) }
    var showImportOptionsSheet by remember { mutableStateOf(false) }
    var longPressedSong by remember { mutableStateOf<SongEntity?>(null) }
    var longPressedSetlist by remember { mutableStateOf<SetlistEntity?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val context = LocalContext.current
    val appIconBitmap = remember(context) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(context.applicationInfo)
            val sizePx = 96
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bmp)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        }.getOrNull()
    }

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
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (appIconBitmap != null) {
                            Image(
                                bitmap = appIconBitmap,
                                contentDescription = "RaScore",
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("RaScore", fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                actions = {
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
                FloatingActionButton(
                    onClick = { showBibliotecaPlusSheet = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Nuevo o importar")
                }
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
                    EmptyStateBox("Aún no tienes setlists.\nCrea uno con '+' o importa un .zip / .html / carpeta desde Biblioteca.")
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
                    EmptyStateBox("No hay canciones.\nPulsa '+' para crear una partitura nueva o importar (.musicxml, .mxl, .html, carpetas o .zip).")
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

    if (showBibliotecaPlusSheet) {
        ModalBottomSheet(onDismissRequest = { showBibliotecaPlusSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Biblioteca", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem(
                    headlineContent = { Text("Nuevo") },
                    supportingContent = { Text("Crea una partitura nueva desde cero") },
                    leadingContent = { Icon(Icons.Default.Edit, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showBibliotecaPlusSheet = false
                        showNewSongDialog = true
                    }
                )
                ListItem(
                    headlineContent = { Text("Importar") },
                    supportingContent = { Text("Carga archivos (.musicxml, .mxl, .html, .zip) o carpetas") },
                    leadingContent = { Icon(Icons.Default.FileUpload, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showBibliotecaPlusSheet = false
                        showImportOptionsSheet = true
                    }
                )
            }
        }
    }

    if (showNewSongDialog) {
        NewBlankSongDialog(
            onDismiss = { showNewSongDialog = false },
            onCreate = { title, composer, style, bpm, beats, beatType, measureCount ->
                showNewSongDialog = false
                scope.launch {
                    val created = withContext(Dispatchers.IO) {
                        val xml = buildBlankSongXml(title, composer, style, bpm, beats, beatType, measureCount)
                        val parsed = MusicXmlParser.parseFromBytes(xml.toByteArray(Charsets.UTF_8), "$title.musicxml").first
                        val songsDir = File(context.filesDir, "songs").apply { mkdirs() }
                        val localFile = File(songsDir, "${UUID.randomUUID()}.musicxml")
                        localFile.writeText(xml)
                        val entity = SongEntity(
                            title = parsed.title,
                            composer = parsed.composer,
                            originalFifths = parsed.originalFifths,
                            isMinor = parsed.isMinor,
                            localXmlPath = localFile.absolutePath
                        )
                        val newId = database.songDao().insertSong(entity)
                        entity.copy(id = newId)
                    }
                    onOpenSong(created)
                }
            }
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
                    headlineContent = { Text("Exportar paquete RaScore (.zip)") },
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
private fun NewBlankSongDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, composer: String, style: String, bpm: Int?, beats: Int, beatType: Int, measureCount: Int) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var composer by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("") }
    var bpmText by remember { mutableStateOf("120") }
    var selectedTs by remember { mutableStateOf(4 to 4) }
    var measureCount by remember { mutableIntStateOf(16) }

    val timeOptions = listOf(4 to 4, 3 to 4, 2 to 4, 6 to 8, 12 to 8)
    val countOptions = listOf(8, 12, 16, 24, 32)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva partitura") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = composer, onValueChange = { composer = it }, label = { Text("Compositor (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = style, onValueChange = { style = it }, label = { Text("Estilo") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = bpmText, onValueChange = { bpmText = it.filter { ch -> ch.isDigit() }.take(3) }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.width(90.dp))
                }
                Text("Compás", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    timeOptions.forEach { ts ->
                        FilterChip(
                            selected = selectedTs == ts,
                            onClick = { selectedTs = ts },
                            label = { Text("${ts.first}/${ts.second}") }
                        )
                    }
                }
                Text("Compases iniciales", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    countOptions.forEach { cnt ->
                        FilterChip(
                            selected = measureCount == cnt,
                            onClick = { measureCount = cnt },
                            label = { Text("$cnt") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val bpm = bpmText.toIntOrNull()?.takeIf { it in 30..320 }
                    onCreate(title.trim(), composer.trim(), style.trim(), bpm, selectedTs.first, selectedTs.second, measureCount)
                }
            ) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

private fun buildBlankSongXml(
    title: String,
    composer: String,
    style: String,
    bpm: Int?,
    beats: Int,
    beatType: Int,
    measureCount: Int
): String {
    val sb = StringBuilder()
    val div = 768
    val dur = (beats * div * 4) / beatType.coerceAtLeast(1)
    sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
    sb.append("""<score-partwise version="3.1">""").append('\n')
    sb.append("""  <work><work-title>${escapeXmlText(title)}</work-title></work>""").append('\n')
    sb.append("""  <identification>""").append('\n')
    if (composer.isNotBlank()) sb.append("""    <creator type="composer">${escapeXmlText(composer)}</creator>""").append('\n')
    if (style.isNotBlank()) sb.append("""    <creator type="lyricist">${escapeXmlText(style)}</creator>""").append('\n')
    sb.append("""    <encoding><software>iReal Pro</software></encoding>""").append('\n')
    sb.append("""  </identification>""").append('\n')
    sb.append("""  <part-list><score-part id="P1"><part-name>Lead sheet</part-name></score-part></part-list>""").append('\n')
    sb.append("""  <part id="P1">""").append('\n')

    for (i in 1..measureCount) {
        sb.append("""    <measure number="$i">""").append('\n')
        if (i == 1) {
            sb.append("""      <attributes><divisions>$div</divisions><key><fifths>0</fifths><mode>major</mode></key><time><beats>$beats</beats><beat-type>$beatType</beat-type></time></attributes>""").append('\n')
            if (bpm != null) {
                sb.append("""      <direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>$bpm</per-minute></metronome></direction-type><sound tempo="$bpm"/></direction>""").append('\n')
            }
            sb.append("""      <barline location="left"><bar-style>light-light</bar-style></barline>""").append('\n')
        }
        if (i == measureCount) {
            sb.append("""      <barline location="right"><bar-style>light-heavy</bar-style></barline>""").append('\n')
        }
        sb.append("""      <note><rest/><duration>$dur</duration></note>""").append('\n')
        sb.append("""    </measure>""").append('\n')
    }
    sb.append("""  </part>""").append('\n')
    sb.append("""</score-partwise>""").append('\n')
    return sb.toString()
}

private fun escapeXmlText(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")

@Composable
fun EmptyStateBox(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text = message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
