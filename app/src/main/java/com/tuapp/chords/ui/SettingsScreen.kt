package com.tuapp.chords.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tuapp.chords.data.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings, isBackingUp: Boolean, onBack: () -> Unit,
    onSelectTheme: (ReadingTheme) -> Unit,
    onSelectInstrument: (InstrumentTransposition) -> Unit = {},
    onSelectLanguage: (AppLanguage) -> Unit = {},
    onCreateBackupClick: (fileName: String) -> Unit,
    onSaveBackupToDownloads: (fileName: String) -> Unit = {},
    onRestoreBackupClick: () -> Unit,
    onCancelBackupClick: () -> Unit = {}
) {
    val isEs = LocalIsSpanish.current
    var expandInstrument by remember { mutableStateOf(false) }
    var expandTheme by remember { mutableStateOf(false) }
    var expandLanguage by remember { mutableStateOf(false) }
    var expandLicenses by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = Color.White, navigationIconContentColor = Color.White),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Volver", "Back")) } },
                title = { Text(tr("Ajustes", "Settings"), fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (isBackingUp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(Modifier.weight(1f))
                    TextButton(onClick = onCancelBackupClick) { Text(tr("Cancelar", "Cancel"), color = MaterialTheme.colorScheme.error) }
                }
            }

            Text(tr("Idioma / Language", "Language / Idioma"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(onClick = { expandLanguage = !expandLanguage }, shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Language, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(settings.language.displayLabel(isEs), fontWeight = FontWeight.SemiBold)
                        Text(settings.language.displaySubtitle(isEs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (expandLanguage) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
            }
            AnimatedVisibility(visible = expandLanguage) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        CompactOptionRow(lang.displayLabel(isEs), lang.displaySubtitle(isEs), settings.language == lang) {
                            onSelectLanguage(lang); expandLanguage = false
                        }
                    }
                }
            }

            HorizontalDivider()

            Text(tr("Instrumento transpositor", "Transposing instrument"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(onClick = { expandInstrument = !expandInstrument }, shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(settings.instrument.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(settings.instrument.displayLabel(isEs), fontWeight = FontWeight.SemiBold)
                        Text(settings.instrument.displaySubtitle(isEs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (expandInstrument) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
            }
            AnimatedVisibility(visible = expandInstrument) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InstrumentTransposition.entries.forEach { inst ->
                        CompactOptionRow(inst.displayLabel(isEs), inst.displaySubtitle(isEs), settings.instrument == inst) {
                            onSelectInstrument(inst); expandInstrument = false
                        }
                    }
                }
            }

            HorizontalDivider()

            Text(tr("Apariencia de lectura", "Reading appearance"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val themeTitle = if (settings.theme == ReadingTheme.DARK_STAGE) tr("Modo Oscuro Escenario", "Dark Stage Mode") else tr("Papel Cálido (Vista descansada)", "Warm Paper (Easy on eyes)")
            val themeSub = if (settings.theme == ReadingTheme.DARK_STAGE) tr("Fondo negro sin reflejos, ideal para tocar en directo", "Glare-free black background, ideal for live gigs") else tr("Tono crema suave sin blanco agresivo", "Soft cream tone without harsh white")
            Surface(onClick = { expandTheme = !expandTheme }, shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (settings.theme == ReadingTheme.DARK_STAGE) Icons.Default.DarkMode else Icons.Default.LightMode, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(themeTitle, fontWeight = FontWeight.SemiBold)
                        Text(themeSub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (expandTheme) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
            }
            AnimatedVisibility(visible = expandTheme) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactOptionRow(
                        tr("Modo Oscuro Escenario", "Dark Stage Mode"),
                        tr("Fondo negro sin reflejos, ideal para tocar en directo", "Glare-free black background, ideal for live gigs"),
                        settings.theme == ReadingTheme.DARK_STAGE
                    ) { onSelectTheme(ReadingTheme.DARK_STAGE); expandTheme = false }
                    CompactOptionRow(
                        tr("Papel Cálido (Vista descansada)", "Warm Paper (Easy on eyes)"),
                        tr("Tono crema suave sin blanco agresivo", "Soft cream tone without harsh white"),
                        settings.theme == ReadingTheme.WARM_PAPER
                    ) { onSelectTheme(ReadingTheme.WARM_PAPER); expandTheme = false }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Copia de seguridad (Backup)", "Backup"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    tr("Guarda o restaura todas tus canciones, setlists, órdenes, transposiciones y anotaciones en un único archivo .zip.", "Save or restore all your songs, setlists, order, transpositions, and annotations in a single .zip file."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button({ showBackupDialog = true }, enabled = !isBackingUp, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Backup, null); Spacer(Modifier.width(8.dp)); Text(tr("Crear copia de seguridad (.zip)", "Create backup (.zip)"))
                }
                OutlinedButton(onRestoreBackupClick, enabled = !isBackingUp, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Restore, null); Spacer(Modifier.width(8.dp)); Text(tr("Restaurar desde copia (.zip)", "Restore from backup (.zip)"))
                }
            }

            HorizontalDivider()

            Surface(onClick = { expandLicenses = !expandLicenses }, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Licencias tipográficas y avisos", "Font licenses and notices"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Icon(if (expandLicenses) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
            }
            AnimatedVisibility(visible = expandLicenses) {
                Text(
                    tr("Esta aplicación utiliza las fuentes musicales Bravura Text y Petaluma Script (Copyright Steinberg Media Technologies GmbH), distribuidas bajo licencia SIL Open Font License 1.1 (OFL-1.1).", "This application uses the Bravura Text and Petaluma Script music fonts (Copyright Steinberg Media Technologies GmbH), distributed under the SIL Open Font License 1.1 (OFL-1.1)."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }

    if (showBackupDialog) {
        val stamp = remember { SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date()) }
        var fileName by remember { mutableStateOf("RaScore_Backup_$stamp.zip") }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(tr("Guardar copia de seguridad", "Save backup")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Elige el nombre y dónde guardar la copia (.zip):", "Choose the filename and where to save the backup (.zip):"), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(fileName, { fileName = it }, label = { Text(tr("Nombre del archivo", "File name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            val finalName = fileName.trim().ifBlank { "RaScore_Backup_$stamp.zip" }
                            showBackupDialog = false
                            onSaveBackupToDownloads(finalName)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Guardar en Descargas/RaScore", "Save to Downloads/RaScore"))
                    }
                    OutlinedButton(
                        onClick = {
                            val finalName = fileName.trim().ifBlank { "RaScore_Backup_$stamp.zip" }
                            showBackupDialog = false
                            onCreateBackupClick(finalName)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Elegir otra carpeta...", "Choose another folder..."))
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton({ showBackupDialog = false }) { Text(tr("Cancelar", "Cancel")) }
            }
        )
    }
}

@Composable
private fun CompactOptionRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected, onClick)
        }
    }
}
