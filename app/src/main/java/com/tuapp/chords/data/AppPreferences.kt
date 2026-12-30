package com.tuapp.chords.data

import android.content.Context
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class ChartFontStyle { MODERN, HANDWRITTEN }
enum class ReadingTheme { DARK_STAGE, WARM_PAPER }

enum class AppLanguage(val code: String) {
    SYSTEM("system"),
    ES("es"),
    EN("en")
}

fun resolveIsSpanish(language: AppLanguage): Boolean = when (language) {
    AppLanguage.ES -> true
    AppLanguage.EN -> false
    AppLanguage.SYSTEM -> Locale.getDefault().language.startsWith("es", ignoreCase = true)
}

val LocalIsSpanish = staticCompositionLocalOf { true }

@Composable
@ReadOnlyComposable
fun tr(es: String, en: String): String = if (LocalIsSpanish.current) es else en

fun trS(isEs: Boolean, es: String, en: String): String = if (isEs) es else en

fun AppLanguage.displayLabel(isEs: Boolean): String = when (this) {
    AppLanguage.SYSTEM -> trS(isEs, "Automático (Sistema)", "Automatic (System)")
    AppLanguage.ES -> "Español"
    AppLanguage.EN -> "English"
}

fun AppLanguage.displaySubtitle(isEs: Boolean): String = when (this) {
    AppLanguage.SYSTEM -> trS(isEs, "Sigue el idioma del dispositivo", "Follows your device language")
    AppLanguage.ES -> trS(isEs, "Interfaz en español", "Spanish interface")
    AppLanguage.EN -> trS(isEs, "Interfaz en inglés", "English interface")
}

fun InstrumentTransposition.displayLabel(isEs: Boolean): String = when (this) {
    InstrumentTransposition.C -> if (isEs) "Do (C)" else "C (Concert)"
    InstrumentTransposition.BB -> if (isEs) "Si♭ (Bb)" else "Bb"
    InstrumentTransposition.EB -> if (isEs) "Mi♭ (Eb)" else "Eb"
}

fun InstrumentTransposition.displaySubtitle(isEs: Boolean): String = when (this) {
    InstrumentTransposition.C -> trS(isEs, "Sin transponer (tono de concierto)", "No transposition (concert pitch)")
    InstrumentTransposition.BB -> trS(isEs, "Todas las partituras se ven 1 tono más alto", "All charts shown 1 whole step higher")
    InstrumentTransposition.EB -> trS(isEs, "Todas las partituras se ven una 3ª menor más baja", "All charts shown a minor 3rd lower")
}

fun MusicSymbolType.displayLabel(isEs: Boolean): String = if (isEs) label else when (this) {
    MusicSymbolType.WHOLE_NOTE -> "Whole"
    MusicSymbolType.HALF_NOTE -> "Half"
    MusicSymbolType.QUARTER_NOTE -> "Quarter"
    MusicSymbolType.EIGHTH_NOTE -> "Eighth"
    MusicSymbolType.TWO_EIGHTH_NOTES -> "2 8ths"
    MusicSymbolType.SIXTEENTH_NOTE -> "16th"
    MusicSymbolType.TWO_SIXTEENTH_NOTES -> "2 16ths"
    MusicSymbolType.WHOLE_REST -> "W. Rest"
    MusicSymbolType.HALF_REST -> "H. Rest"
    MusicSymbolType.QUARTER_REST -> "Q. Rest"
    MusicSymbolType.EIGHTH_REST -> "8th Rest"
    MusicSymbolType.SIXTEENTH_REST -> "16th Rest"
    MusicSymbolType.REST_AND_EIGHTH -> "R+8th"
    MusicSymbolType.REST_AND_SIXTEENTH -> "R+16th"
    MusicSymbolType.EIGHTH_TRIPLET -> "Triplet"
}

fun pedalKeyDisplayName(keyCode: Int, isEs: Boolean): String {
    if (keyCode == 0) return trS(isEs, "Estándar (automático)", "Standard (automatic)")
    val raw = KeyEvent.keyCodeToString(keyCode)
        .removePrefix("KEYCODE_")
        .replace('_', ' ')
        .lowercase(Locale.getDefault())
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
    return raw.ifBlank { "Key #$keyCode" }
}

enum class InstrumentTransposition(
    val label: String,
    val subtitle: String,
    val semitones: Int,
    val fifthsShift: Int
) {
    C("Do (C)", "Sin transponer (tono de concierto)", 0, 0),
    BB("Si♭ (Bb)", "Todas las partituras se ven 1 tono más alto", 2, 2),
    EB("Mi♭ (Eb)", "Todas las partituras se ven una 3ª menor más baja", -3, 3)
}

fun applyInstrumentFifths(baseFifths: Int, instrument: InstrumentTransposition): Int {
    if (instrument == InstrumentTransposition.C) return baseFifths
    val raw = baseFifths + instrument.fifthsShift
    return ((raw + 6) % 12 + 12) % 12 - 6
}

data class AppSettings(
    val fontStyle: ChartFontStyle = ChartFontStyle.HANDWRITTEN,
    val theme: ReadingTheme = ReadingTheme.DARK_STAGE,
    val instrument: InstrumentTransposition = InstrumentTransposition.C,
    val songsSortMode: SetlistSortMode = SetlistSortMode.ALPHABETICAL,
    val setlistsSortMode: SetlistSortMode = SetlistSortMode.ALPHABETICAL,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val pedalEnabled: Boolean = false,
    val pedalPrevKeyCode: Int = 0,
    val pedalNextKeyCode: Int = 0
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("rascore_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val themeName = prefs.getString("reading_theme", ReadingTheme.DARK_STAGE.name)
        val instName = prefs.getString("instrument_transp", InstrumentTransposition.C.name)
        val songsSort = prefs.getString("songs_sort_mode", SetlistSortMode.ALPHABETICAL.name)
        val setlistsSort = prefs.getString("setlists_sort_mode", SetlistSortMode.ALPHABETICAL.name)
        val langName = prefs.getString("app_language", AppLanguage.SYSTEM.name)
        return AppSettings(
            fontStyle = ChartFontStyle.HANDWRITTEN,
            theme = runCatching { ReadingTheme.valueOf(themeName ?: "") }.getOrDefault(ReadingTheme.DARK_STAGE),
            instrument = runCatching { InstrumentTransposition.valueOf(instName ?: "") }.getOrDefault(InstrumentTransposition.C),
            songsSortMode = runCatching { SetlistSortMode.valueOf(songsSort ?: "") }.getOrDefault(SetlistSortMode.ALPHABETICAL),
            setlistsSortMode = runCatching { SetlistSortMode.valueOf(setlistsSort ?: "") }.getOrDefault(SetlistSortMode.ALPHABETICAL),
            language = runCatching { AppLanguage.valueOf(langName ?: "") }.getOrDefault(AppLanguage.SYSTEM),
            pedalEnabled = prefs.getBoolean("pedal_enabled", false),
            pedalPrevKeyCode = prefs.getInt("pedal_prev_key", 0),
            pedalNextKeyCode = prefs.getInt("pedal_next_key", 0)
        )
    }

    fun setTheme(theme: ReadingTheme) {
        prefs.edit().putString("reading_theme", theme.name).apply()
        _settings.value = _settings.value.copy(theme = theme)
    }

    fun setInstrument(instrument: InstrumentTransposition) {
        prefs.edit().putString("instrument_transp", instrument.name).apply()
        _settings.value = _settings.value.copy(instrument = instrument)
    }

    fun setSongsSortMode(mode: SetlistSortMode) {
        prefs.edit().putString("songs_sort_mode", mode.name).apply()
        _settings.value = _settings.value.copy(songsSortMode = mode)
    }

    fun setSetlistsSortMode(mode: SetlistSortMode) {
        prefs.edit().putString("setlists_sort_mode", mode.name).apply()
        _settings.value = _settings.value.copy(setlistsSortMode = mode)
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString("app_language", language.name).apply()
        _settings.value = _settings.value.copy(language = language)
    }

    fun setPedalEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("pedal_enabled", enabled).apply()
        _settings.value = _settings.value.copy(pedalEnabled = enabled)
    }

    fun setPedalPrevKeyCode(keyCode: Int) {
        prefs.edit().putInt("pedal_prev_key", keyCode).apply()
        _settings.value = _settings.value.copy(pedalPrevKeyCode = keyCode)
    }

    fun setPedalNextKeyCode(keyCode: Int) {
        prefs.edit().putInt("pedal_next_key", keyCode).apply()
        _settings.value = _settings.value.copy(pedalNextKeyCode = keyCode)
    }

    fun resetPedalKeys() {
        prefs.edit().putInt("pedal_prev_key", 0).putInt("pedal_next_key", 0).apply()
        _settings.value = _settings.value.copy(pedalPrevKeyCode = 0, pedalNextKeyCode = 0)
    }
}
