package com.tuapp.chords.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ChartFontStyle { MODERN, HANDWRITTEN }
enum class ReadingTheme { DARK_STAGE, WARM_PAPER }

data class AppSettings(
    val fontStyle: ChartFontStyle = ChartFontStyle.HANDWRITTEN,
    val theme: ReadingTheme = ReadingTheme.DARK_STAGE
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("rascore_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val fontName = prefs.getString("font_style", ChartFontStyle.HANDWRITTEN.name)
        val themeName = prefs.getString("reading_theme", ReadingTheme.DARK_STAGE.name)
        return AppSettings(
            fontStyle = runCatching { ChartFontStyle.valueOf(fontName ?: "") }.getOrDefault(ChartFontStyle.HANDWRITTEN),
            theme = runCatching { ReadingTheme.valueOf(themeName ?: "") }.getOrDefault(ReadingTheme.DARK_STAGE)
        )
    }

    fun setFontStyle(style: ChartFontStyle) {
        prefs.edit().putString("font_style", style.name).apply()
        _settings.value = _settings.value.copy(fontStyle = style)
    }

    fun setTheme(theme: ReadingTheme) {
        prefs.edit().putString("reading_theme", theme.name).apply()
        _settings.value = _settings.value.copy(theme = theme)
    }
}
