package com.tuapp.chords.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ChartFontStyle { MODERN, HANDWRITTEN }
enum class ReadingTheme { DARK_STAGE, WARM_PAPER }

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
    val setlistsSortMode: SetlistSortMode = SetlistSortMode.ALPHABETICAL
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
        return AppSettings(
            fontStyle = ChartFontStyle.HANDWRITTEN,
            theme = runCatching { ReadingTheme.valueOf(themeName ?: "") }.getOrDefault(ReadingTheme.DARK_STAGE),
            instrument = runCatching { InstrumentTransposition.valueOf(instName ?: "") }.getOrDefault(InstrumentTransposition.C),
            songsSortMode = runCatching { SetlistSortMode.valueOf(songsSort ?: "") }.getOrDefault(SetlistSortMode.ALPHABETICAL),
            setlistsSortMode = runCatching { SetlistSortMode.valueOf(setlistsSort ?: "") }.getOrDefault(SetlistSortMode.ALPHABETICAL)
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
}
