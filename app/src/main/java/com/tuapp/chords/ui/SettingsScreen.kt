package com.tuapp.chords.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuapp.chords.data.AppSettings
import com.tuapp.chords.data.ChartFontStyle
import com.tuapp.chords.data.ReadingTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isBackingUp: Boolean,
    onBack: () -> Unit,
    onSelectTheme: (ReadingTheme) -> Unit,
    onSelectFont: (ChartFontStyle) -> Unit,
    onCreateBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = { Text("Ajustes", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (isBackingUp) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Apariencia de lectura", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                ThemeOptionCard(
                    title = "Modo Oscuro Escenario",
                    subtitle = "Fondo negro sin reflejos, ideal para tocar en directo",
                    icon = { Icon(Icons.Default.DarkMode, contentDescription = null) },
                    selected = settings.theme == ReadingTheme.DARK_STAGE,
                    onClick = { onSelectTheme(ReadingTheme.DARK_STAGE) }
                )

                ThemeOptionCard(
                    title = "Papel Cálido (Vista descansada)",
                    subtitle = "Tono crema suave sin blanco agresivo, agradable para estudiar",
                    icon = { Icon(Icons.Default.LightMode, contentDescription = null) },
                    selected = settings.theme == ReadingTheme.WARM_PAPER,
                    onClick = { onSelectTheme(ReadingTheme.WARM_PAPER) }
                )
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tipo de letra de partituras", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                FontOptionCard(
                    title = "Moderna (Estilo iReal)",
                    previewText = "D-7   E7#9   A7b13   BbΔ7",
                    fontFamily = ModernChordFont,
                    selected = settings.fontStyle == ChartFontStyle.MODERN,
                    onClick = { onSelectFont(ChartFontStyle.MODERN) }
                )

                FontOptionCard(
                    title = "Manuscrita (Estilo Sibelius Inkpen / Real Book)",
                    previewText = "D-7   E7#9   A7b13   BbΔ7",
                    fontFamily = HandwrittenChordFont,
                    selected = settings.fontStyle == ChartFontStyle.HANDWRITTEN,
                    onClick = { onSelectFont(ChartFontStyle.HANDWRITTEN) }
                )
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Copia de seguridad (Backup)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Guarda o restaura todas tus canciones, setlists, órdenes, transposiciones y anotaciones musicales en un único archivo .zip.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = onCreateBackupClick,
                    enabled = !isBackingUp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Crear copia de seguridad (.zip)")
                }

                OutlinedButton(
                    onClick = onRestoreBackupClick,
                    enabled = !isBackingUp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Restaurar desde copia (.zip)")
                }
            }
        }
    }
}

@Composable
private fun ThemeOptionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

@Composable
private fun FontOptionCard(
    title: String,
    previewText: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(previewText, fontFamily = fontFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}
