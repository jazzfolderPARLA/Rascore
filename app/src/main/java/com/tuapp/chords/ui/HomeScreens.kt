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
    database: AppDatabase, isImporting: Boolean,
    onOpenSong: (SongEntity) -> Unit, onOpenSetlist: (SetlistEntity) -> Unit, onOpenSettings: () -> Unit,
    onImportFilesClick: () -> Unit, onImportFolderClick: () -> Unit,
    onExportSongPdf: (SongEntity) -> Unit, onExportSongXml: (SongEntity) -> Unit,
    onExportSetlistPdf: (SetlistEntity) -> Unit, onExportSetlistXmlZip: (SetlistEntity) -> Unit, onExportSetlistBundle: (SetlistEntity) -> Unit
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
            val d = context.packageManager.getApplicationIcon(context.applicationInfo)
            val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 96, 96); d.draw(AndroidCanvas(bmp)); bmp.asImageBitmap()
        }.getOrNull()
    }
    val songs by database.songDao().observeAllSongs().collectAsState(initial = emptyList())
    val setlists by database.setlistDao().observeAllSetlists().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val filteredSongs = remember(songs, searchQuery) {
        if (searchQuery.isBlank()) songs
        else songs.filter { it.title.contains(searchQuery, true) || it.composer.contains(searchQuery, true) }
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
            if (selectedTab == 0) {
                if (setlists.isEmpty()) {
                    EmptyStateBox("Aún no tienes setlists.\nCrea uno con '+' o importa un .zip / .html / carpeta desde Biblioteca.")
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(setlists, key = { it.id }) { setlist ->
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.fillMaxWidth().combinedClickable(onClick = { onOpenSetlist(setlist) }, onLongClick = { longPressedSetlist = setlist }).padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(if (setlist.sortMode == SetlistSortMode.ALPHABETICAL) "Orden alfabético (A-Z)" else "Orden personalizado", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Icon(Icons.Default.MoreVert, "Opciones", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { longPressedSetlist = setlist })
                                }
                            }
                        }
                        item { Spacer(Modifier.height(72.dp)) }
                    }
                }
            } else {
                OutlinedTextField(
                    value = searchQuery, onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar por título o compositor...") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                )
                if (filteredSongs.isEmpty()) {
                    EmptyStateBox("No hay canciones.\nPulsa '+' para crear una partitura nueva o importar (.musicxml, .mxl, .html, carpetas o .zip).")
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                        items(filteredSongs, key = { it.id }) { song ->
                            ListItem(
                                headlineContent = { Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = if (song.composer.isNotBlank()) { { Text(song.composer, maxLines = 1) } } else null,
                                leadingContent = { Icon(Icons.Default.Description, null) },
                                modifier = Modifier.combinedClickable(onClick = { onOpenSong(song) }, onLongClick = { longPressedSong = song })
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
            onDismissRequest = { showCreateSetlistDialog = false }, title = { Text("Nuevo Setlist") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nombre (ej. Repertorio Verano)") }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) { scope.launch(Dispatchers.IO) { database.setlistDao().insertSetlist(SetlistEntity(name = name.trim())) }; showCreateSetlistDialog = false }
                }) { Text("Crear") }
            },
            dismissButton = { TextButton({ showCreateSetlistDialog = false }) { Text("Cancelar") } }
        )
    }

    if (showBibliotecaPlusSheet) {
        ModalBottomSheet({ showBibliotecaPlusSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Biblioteca", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ListItem(headlineContent = { Text("Nuevo") }, supportingContent = { Text("Crea una partitura nueva desde cero") }, leadingContent = { Icon(Icons.Default.Edit, null) },
                    modifier = Modifier.clickable { showBibliotecaPlusSheet = false; showNewSongDialog = true })
                ListItem(headlineContent = { Text("Importar") }, supportingContent = { Text("Carga archivos (.musicxml, .mxl, .html, .zip) o carpetas") }, leadingContent = { Icon(Icons.Default.FileUpload, null) },
                    modifier = Modifier.clickable { showBibliotecaPlusSheet = false; showImportOptionsSheet = true })
            }
        }
    }

    if (showNewSongDialog) {
        NewBlankSongDialog(onDismiss = { showNewSongDialog = false }) { title, composer, style, bpm, beats, beatType, measureCount ->
            showNewSongDialog = false
            scope.launch {
                val created = withContext(Dispatchers.IO) {
                    val xml = buildBlankSongXml(title, composer, style, bpm, beats, beatType, measureCount)
                    val parsed = MusicXmlParser.parseFromBytes(xml.toByteArray(Charsets.UTF_8), "$title.musicxml").first
                    val songsDir = File(context.filesDir, "songs").apply { mkdirs() }
                    val localFile = File(songsDir, "${UUID.randomUUID()}.musicxml").apply { writeText(xml) }
                    val entity = SongEntity(title = parsed.title, composer = parsed.composer, originalFifths = parsed.originalFifths, isMinor = parsed.isMinor, localXmlPath = localFile.absolutePath)
                    entity.copy(id = database.songDao().insertSong(entity))
                }
                onOpenSong(created)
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
                ListItem(headlineContent = { Text("Eliminar canción", color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { val s = song; longPressedSong = null; scope.launch(Dispatchers.IO) { database.songDao().deleteSong(s) } })
            }
        }
    }

    longPressedSetlist?.let { setlist ->
        ModalBottomSheet({ longPressedSetlist = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Text(setlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                ListItem(headlineContent = { Text("Exportar Setlist como PDF") }, supportingContent = { Text("Genera un PDF con todos los temas en orden y transpuestos") },
                    leadingContent = { Icon(Icons.Default.PictureAsPdf, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistPdf(setlist) })
                ListItem(headlineContent = { Text("Exportar canciones MusicXML (.zip)") }, supportingContent = { Text("Todos los .musicxml numerados y transpuestos en un ZIP") },
                    leadingContent = { Icon(Icons.Default.Code, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistXmlZip(setlist) })
                ListItem(headlineContent = { Text("Exportar paquete RaScore (.zip)") }, supportingContent = { Text("Para compartir con otro móvil con tonos y anotaciones") },
                    leadingContent = { Icon(Icons.Default.Share, null) }, modifier = Modifier.clickable { longPressedSetlist = null; onExportSetlistBundle(setlist) })
                ListItem(headlineContent = { Text("Eliminar setlist", color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { val sl = setlist; longPressedSetlist = null; scope.launch(Dispatchers.IO) { database.setlistDao().deleteSetlist(sl) } })
            }
        }
    }
}

@Composable
private fun NewBlankSongDialog(
    onDismiss: () -> Unit,
    onCreate: (title: String, composer: String, style: String, bpm: Int?, beats: Int, beatType: Int, measureCount: Int) -> Unit
) {
    var title by remember { mutableStateOf("") }; var composer by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("") }; var bpmText by remember { mutableStateOf("120") }
    var selectedTs by remember { mutableStateOf(4 to 4) }; var measureCount by remember { mutableIntStateOf(16) }
    val timeOptions = listOf(4 to 4, 3 to 4, 2 to 4, 6 to 8, 12 to 8); val countOptions = listOf(8, 12, 16, 24, 32)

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
                Text("Compás", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    timeOptions.forEach { ts -> FilterChip(selectedTs == ts, { selectedTs = ts }, { Text("${ts.first}/${ts.second}") }) }
                }
                Text("Compases iniciales", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    countOptions.forEach { cnt -> FilterChip(measureCount == cnt, { measureCount = cnt }, { Text("$cnt") }) }
                }
            }
        },
        confirmButton = {
            Button(enabled = title.isNotBlank(), onClick = {
                onCreate(title.trim(), composer.trim(), style.trim(), bpmText.toIntOrNull()?.takeIf { it in 30..320 }, selectedTs.first, selectedTs.second, measureCount)
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } }
    )
}

private fun buildBlankSongXml(title: String, composer: String, style: String, bpm: Int?, beats: Int, beatType: Int, measureCount: Int): String {
    val sb = StringBuilder(); val div = 768; val dur = (beats * div * 4) / beatType.coerceAtLeast(1)
    sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""").appendLine("""<score-partwise version="3.1">""")
    sb.appendLine("""  <work><work-title>${escapeXmlText(title)}</work-title></work>""").appendLine("""  <identification>""")
    if (composer.isNotBlank()) sb.appendLine("""    <creator type="composer">${escapeXmlText(composer)}</creator>""")
    if (style.isNotBlank()) sb.appendLine("""    <creator type="lyricist">${escapeXmlText(style)}</creator>""")
    sb.appendLine("""    <encoding><software>iReal Pro</software></encoding>""").appendLine("""  </identification>""")
    sb.appendLine("""  <part-list><score-part id="P1"><part-name>Lead sheet</part-name></score-part></part-list>""").appendLine("""  <part id="P1">""")
    for (i in 1..measureCount) {
        sb.appendLine("""    <measure number="$i">""")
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
