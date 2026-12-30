package com.tuapp.chords.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tuapp.chords.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val CONTACT_FORM_ENDPOINT = "https://formspree.io/f/TU_ID_FORMSPREE"
private const val PRIVACY_CONTROLLER = "[NOMBRE O RAZÓN SOCIAL]"
private const val PRIVACY_CONTACT_EMAIL = "[correo-alias-del-proyecto]"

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
    onCancelBackupClick: () -> Unit = {},
    onTogglePedalEnabled: (Boolean) -> Unit = {},
    onSetPedalPrevKey: (Int) -> Unit = {},
    onSetPedalNextKey: (Int) -> Unit = {},
    onResetPedalKeys: () -> Unit = {}
) {
    val isEs = LocalIsSpanish.current
    var expandInstrument by remember { mutableStateOf(false) }
    var expandTheme by remember { mutableStateOf(false) }
    var expandLanguage by remember { mutableStateOf(false) }
    var expandPedal by remember { mutableStateOf(false) }
    var expandLicenses by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showContactDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var learningTarget by remember { mutableStateOf<String?>(null) } // "prev" o "next"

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

            // Pedal Bluetooth (HID, sin permisos Bluetooth)
            Text(tr("Pedal Bluetooth", "Bluetooth pedal"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(onClick = { expandPedal = !expandPedal }, shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f), border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Keyboard, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (settings.pedalEnabled) tr("Activado", "Enabled") else tr("Desactivado", "Disabled"),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            tr("Pasa de página atrás/adelante en setlists con un pedal externo (HID)", "Turn pages back/forward in setlists with an external HID pedal"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.pedalEnabled,
                        onCheckedChange = {
                            onTogglePedalEnabled(it)
                            if (it) expandPedal = true
                        }
                    )
                }
            }
            AnimatedVisibility(visible = expandPedal && settings.pedalEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("No requiere permisos de Bluetooth. Por defecto reconoce Page Up/Down, flechas y controles multimedia; o puedes asignar tu pedal:", "No Bluetooth permissions required. By default recognizes Page Up/Down, arrow keys, and media controls; or assign your pedal:"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { learningTarget = "prev" }, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("Página anterior: ", "Previous page: ") + pedalKeyDisplayName(settings.pedalPrevKeyCode, isEs))
                    }
                    OutlinedButton(onClick = { learningTarget = "next" }, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("Página siguiente: ", "Next page: ") + pedalKeyDisplayName(settings.pedalNextKeyCode, isEs))
                    }
                    if (settings.pedalPrevKeyCode != 0 || settings.pedalNextKeyCode != 0) {
                        TextButton(onClick = onResetPedalKeys, modifier = Modifier.align(Alignment.End)) {
                            Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Restablecer teclas estándar", "Reset to standard keys"))
                        }
                    }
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

            // Contacto y Política de Privacidad
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Soporte y privacidad", "Support and privacy"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(onClick = { showContactDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Email, null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Contacto / Enviar sugerencia", "Contact / Send feedback"))
                }
                OutlinedButton(onClick = { showPrivacyDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Lock, null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Política de Privacidad", "Privacy Policy"))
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

    learningTarget?.let { target ->
        PedalKeyCaptureDialog(
            title = if (target == "prev") tr("Asignar pedal atrás", "Assign previous pedal") else tr("Asignar pedal adelante", "Assign next pedal"),
            onDismiss = { learningTarget = null },
            onKeyCaptured = { code ->
                if (target == "prev") onSetPedalPrevKey(code) else onSetPedalNextKey(code)
                learningTarget = null
            }
        )
    }

    if (showContactDialog) {
        ContactFeedbackDialog(
            isEs = isEs,
            onDismiss = { showContactDialog = false },
            onOpenPrivacyPolicy = { showPrivacyDialog = true }
        )
    }

    if (showPrivacyDialog) {
        PrivacyPolicyDialog(
            isEs = isEs,
            onDismiss = { showPrivacyDialog = false }
        )
    }
}

@Composable
private fun PedalKeyCaptureDialog(
    title: String,
    onDismiss: () -> Unit,
    onKeyCaptured: (Int) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { focusRequester.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val code = event.nativeKeyEvent.keyCode
                        val ignored = code == AndroidKeyEvent.KEYCODE_BACK ||
                            code == AndroidKeyEvent.KEYCODE_HOME ||
                            code == AndroidKeyEvent.KEYCODE_VOLUME_UP ||
                            code == AndroidKeyEvent.KEYCODE_VOLUME_DOWN ||
                            code == AndroidKeyEvent.KEYCODE_SHIFT_LEFT ||
                            code == AndroidKeyEvent.KEYCODE_SHIFT_RIGHT ||
                            code == AndroidKeyEvent.KEYCODE_CTRL_LEFT ||
                            code == AndroidKeyEvent.KEYCODE_CTRL_RIGHT ||
                            code == AndroidKeyEvent.KEYCODE_ALT_LEFT ||
                            code == AndroidKeyEvent.KEYCODE_ALT_RIGHT ||
                            code == AndroidKeyEvent.KEYCODE_META_LEFT ||
                            code == AndroidKeyEvent.KEYCODE_META_RIGHT
                        if (ignored) return@onPreviewKeyEvent false
                        onKeyCaptured(code)
                        true
                    }
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    tr("Pulsa ahora el botón correspondiente en tu pedal Bluetooth…", "Press the corresponding button on your Bluetooth pedal now…"),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) }
        }
    )
}

@Composable
private fun ContactFeedbackDialog(
    isEs: Boolean,
    onDismiss: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories = listOf(
        "suggestion" to tr("Sugerencia", "Suggestion"),
        "bug" to tr("Error", "Bug"),
        "other" to tr("Otro", "Other")
    )

    var selectedCategory by remember { mutableStateOf("suggestion") }
    var message by remember { mutableStateOf("") }
    var replyEmail by remember { mutableStateOf("") }
    var includeDeviceInfo by remember { mutableStateOf(false) } // opt-in (RGPD)
    var acceptedPrivacy by remember { mutableStateOf(false) }
    var isSending by remember { mutableStateOf(false) }
    var sendSuccess by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        title = { Text(tr("Contacto y sugerencias", "Contact and feedback")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (sendSuccess) {
                    Text(
                        tr("¡Gracias! Tu mensaje se ha enviado correctamente.", "Thank you! Your message has been sent."),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        categories.forEach { (key, label) ->
                            FilterChip(
                                selected = selectedCategory == key,
                                onClick = { selectedCategory = key },
                                enabled = !isSending,
                                label = { Text(label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it; errorMessage = null },
                        enabled = !isSending,
                        label = { Text(tr("Mensaje *", "Message *")) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = replyEmail,
                        onValueChange = { replyEmail = it },
                        enabled = !isSending,
                        label = { Text(tr("Email (opcional, si deseas respuesta)", "Email (optional, for a reply)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = includeDeviceInfo,
                            onCheckedChange = { includeDeviceInfo = it },
                            enabled = !isSending
                        )
                        Text(
                            tr("Adjuntar versión de la app y modelo de móvil", "Attach app version and device model"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = acceptedPrivacy,
                            onCheckedChange = { acceptedPrivacy = it },
                            enabled = !isSending
                        )
                        Text(
                            tr("Acepto el tratamiento de estos datos según la Política de Privacidad.", "I accept the processing of this data under the Privacy Policy."),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    // Primera capa informativa RGPD
                    Text(
                        tr(
                            "Información básica RGPD: Responsable: $PRIVACY_CONTROLLER. Finalidad: gestionar tu consulta/sugerencia. Base legal: tu consentimiento. Encargado de envío: Formspree. Derechos en $PRIVACY_CONTACT_EMAIL.",
                            "Basic GDPR notice: Controller: $PRIVACY_CONTROLLER. Purpose: handle your inquiry/suggestion. Legal basis: your consent. Form processor: Formspree. Rights at $PRIVACY_CONTACT_EMAIL."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = onOpenPrivacyPolicy,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(tr("Leer Política de Privacidad completa", "Read full Privacy Policy"))
                    }

                    errorMessage?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (isSending) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            if (sendSuccess) {
                TextButton(onClick = onDismiss) { Text(tr("Cerrar", "Close")) }
            } else {
                Button(
                    enabled = !isSending && message.isNotBlank() && acceptedPrivacy,
                    onClick = {
                        scope.launch {
                            isSending = true
                            errorMessage = null
                            val result = sendFeedbackFormspree(
                                context = context,
                                category = selectedCategory,
                                message = message.trim(),
                                replyEmail = replyEmail.trim(),
                                includeDeviceInfo = includeDeviceInfo,
                                isEs = isEs
                            )
                            isSending = false
                            result.onSuccess { sendSuccess = true }
                                .onFailure { errorMessage = it.localizedMessage ?: trS(isEs, "No se pudo enviar el mensaje.", "Could not send message.") }
                        }
                    }
                ) {
                    Text(tr("Enviar", "Send"))
                }
            }
        },
        dismissButton = {
            if (!sendSuccess) {
                TextButton(onClick = onDismiss, enabled = !isSending) { Text(tr("Cancelar", "Cancel")) }
            }
        }
    )
}

@Composable
private fun PrivacyPolicyDialog(isEs: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Política de Privacidad", "Privacy Policy")) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val text = if (isEs) {
                    """
Última actualización: diciembre de 2026

1. Responsable del tratamiento
$PRIVACY_CONTROLLER. Contacto de privacidad: $PRIVACY_CONTACT_EMAIL.

2. Datos locales en el dispositivo
Las canciones, listas (setlists), anotaciones y ajustes (incluido el modo de pedal Bluetooth) se guardan únicamente en tu dispositivo. El desarrollador no accede a ellos.

3. Pedal Bluetooth
La compatibilidad funciona mediante pulsaciones estándar de teclado externo (HID). La app no solicita permisos de Bluetooth, no escanea dispositivos cercanos ni recoge ubicación.

4. Formulario de contacto y sugerencias
Al enviar el formulario voluntariamente, se trata tu mensaje y, solo si los facilitas, tu email (para responderte) y los datos técnicos que marques expresamente (versión de la app y modelo de dispositivo).
• Finalidad: atender sugerencias, dudas o fallos.
• Base jurídica: consentimiento del usuario (art. 6.1.a RGPD).
• Encargado de envío: Formspree (con garantías adecuadas RGPD / Cláusulas Contractuales Tipo cuando proceda).
• Conservación: el tiempo necesario para gestionar el mensaje y un máximo de 12 meses, salvo obligación legal.

5. Analítica, publicidad y cuentas
Esta versión no incluye publicidad, analítica de terceros ni cuentas en la nube.

6. Derechos
Puedes ejercer acceso, rectificación, supresión, oposición, limitación y portabilidad escribiendo a $PRIVACY_CONTACT_EMAIL, y reclamar ante la AEPD (www.aepd.es).
                    """.trimIndent()
                } else {
                    """
Last updated: December 2026

1. Data Controller
$PRIVACY_CONTROLLER. Privacy contact: $PRIVACY_CONTACT_EMAIL.

2. Local device data
Songs, setlists, annotations, and settings (including Bluetooth pedal preferences) are stored locally on your device. The developer does not access them.

3. Bluetooth pedal
Pedal support uses standard external keyboard (HID) signals. The app does not request Bluetooth permissions, scan nearby devices, or collect location data.

4. Contact and feedback form
When you voluntarily submit the form, we process your message and, only if you provide them, your email (to reply) and technical info if you explicitly opt in (app version and device model).
• Purpose: handle suggestions, questions, or bug reports.
• Legal basis: user consent (Art. 6(1)(a) GDPR).
• Form processor: Formspree (with appropriate GDPR safeguards / Standard Contractual Clauses where applicable).
• Retention: only as long as needed to address the message and up to 12 months, unless legally required otherwise.

5. Analytics, ads, and accounts
This version contains no ads, third-party analytics, or cloud accounts.

6. Your rights
You may exercise access, rectification, erasure, objection, restriction, and portability rights by contacting $PRIVACY_CONTACT_EMAIL, and lodge a complaint with your supervisory authority (e.g., www.aepd.es in Spain).
                    """.trimIndent()
                }
                Text(text, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cerrar", "Close")) }
        }
    )
}

private suspend fun sendFeedbackFormspree(
    context: Context,
    category: String,
    message: String,
    replyEmail: String,
    includeDeviceInfo: Boolean,
    isEs: Boolean
): Result<Unit> = withContext(Dispatchers.IO) {
    if (CONTACT_FORM_ENDPOINT.contains("TU_ID_FORMSPREE")) {
        return@withContext Result.failure(
            IllegalStateException(
                trS(
                    isEs,
                    "Falta configurar la URL del formulario (Formspree) en SettingsScreen.kt.",
                    "Form endpoint URL (Formspree) is not configured yet in SettingsScreen.kt."
                )
            )
        )
    }

    runCatching {
        val payload = JSONObject().apply {
            put("type", category)
            put("message", message)
            if (replyEmail.isNotBlank()) put("email", replyEmail)
            if (includeDeviceInfo) {
                put("appVersion", getAppVersionName(context))
                put("device", "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})")
            }
        }

        val conn = (URL(CONTACT_FORM_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException(trS(isEs, "Error al enviar (HTTP $code).", "Failed to send (HTTP $code)."))
            }
        } finally {
            conn.disconnect()
        }
    }
}

private fun getAppVersionName(context: Context): String {
    return runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName ?: "unknown"
    }.getOrDefault("unknown")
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
