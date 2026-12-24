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
import com.tuapp.chords.data.AppSettings
import com.tuapp.chords.data.InstrumentTransposition
import com.tuapp.chords.data.ReadingTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings, isBackingUp: Boolean, onBack: () -> Unit,
    onSelectTheme: (ReadingTheme) -> Unit, onSelectInstrument: (InstrumentTransposition) -> Unit = {},
    onCreateBackupClick: (fileName: String) -> Unit,
    onSaveBackupToDownloads: (fileName: String) -> Unit = {},
    onRestoreBackupClick: () -> Unit,
    onCancelBackupClick: () -> Unit = {}
) {
    var expandInstrument by remember { mutableStateOf(false) }
    var expandTheme by remember { mutableStateOf(false) }
    var expandLicenses by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = Color.White, navigationIconContentColor = Color.White),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                title = { Text("Ajustes", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (isBackingUp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(Modifier.weight(1f))
                    TextButton(onClick = onCancelBackupClick) { Text("Cancelar", color = MaterialTheme.colorScheme.error) }
                }
            }

            Text("Instrumento transpositor", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(onClick = { expandInstrument = !expandInstrument }, shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(settings.instrument.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(settings.instrument.label, fontWeight = FontWeight.SemiBold)
                        Text(settings.instrument.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (expandInstrument) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
            }
            AnimatedVisibility(visible = expandInstrument) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InstrumentTransposition.entries.forEach { inst ->
                        CompactOptionRow(inst.label, inst.subtitle, settings.instrument == inst) { onSelectInstrument(inst); expandInstrument = false }
                    }
                }
            }

            HorizontalDivider()

            Text("Apariencia de lectura", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val themeTitle = if (settings.theme == ReadingTheme.DARK_STAGE) "Modo Oscuro Escenario" else "Papel Cálido (Vista descansada)"
            val themeSub = if (settings.theme == ReadingTheme.DARK_STAGE) "Fondo negro sin reflejos, ideal para tocar en directo" else "Tono crema suave sin blanco agresivo"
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
                    CompactOptionRow("Modo Oscuro Escenario", "Fondo negro sin reflejos, ideal para tocar en directo", settings.theme == ReadingTheme.DARK_STAGE) { onSelectTheme(ReadingTheme.DARK_STAGE); expandTheme = false }
                    CompactOptionRow("Papel Cálido (Vista descansada)", "Tono crema suave sin blanco agresivo", settings.theme == ReadingTheme.WARM_PAPER) { onSelectTheme(ReadingTheme.WARM_PAPER); expandTheme = false }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Copia de seguridad (Backup)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Guarda o restaura todas tus canciones, setlists, órdenes, transposiciones y anotaciones en un único archivo .zip.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ showBackupDialog = true }, enabled = !isBackingUp, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Backup, null); Spacer(Modifier.width(8.dp)); Text("Crear copia de seguridad (.zip)")
                }
                OutlinedButton(onRestoreBackupClick, enabled = !isBackingUp, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Restore, null); Spacer(Modifier.width(8.dp)); Text("Restaurar desde copia (.zip)")
                }
            }

            HorizontalDivider()

            Surface(onClick = { expandLicenses = !expandLicenses }, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Licencias tipográficas y avisos", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Icon(if (expandLicenses) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
            }
            AnimatedVisibility(visible = expandLicenses) {
                Text("Esta aplicación utiliza las fuentes musicales Bravura Text y Petaluma Script (Copyright Steinberg Media Technologies GmbH), distribuidas bajo licencia SIL Open Font License 1.1 (OFL-1.1).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }

    if (showBackupDialog) {
        val stamp = remember { SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date()) }
        var fileName by remember { mutableStateOf("RaScore_Backup_$stamp.zip") }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Guardar copia de seguridad") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Elige el nombre y dónde guardar la copia (.zip):", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(fileName, { fileName = it }, label = { Text("Nombre del archivo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                        Text("Guardar en Descargas/RaScore")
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
                        Text("Elegir otra carpeta...")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton({ showBackupDialog = false }) { Text("Cancelar") }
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
