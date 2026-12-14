package com.mmeng.slangdictionary.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** The chosen light/dark mode, remembered between launches. */
class ThemeSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var mode by mutableStateOf(ThemeMode.entries.find { it.name == prefs.getString(KEY, null) } ?: ThemeMode.SYSTEM)
        private set

    fun select(newMode: ThemeMode) {
        mode = newMode
        prefs.edit().putString(KEY, newMode.name).apply()
    }

    private companion object {
        const val KEY = "theme_mode"
    }
}
