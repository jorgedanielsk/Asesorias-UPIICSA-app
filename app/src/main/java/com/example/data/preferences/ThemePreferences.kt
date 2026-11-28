package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class AppThemeMode(val wireValue: String, val label: String) {
    SYSTEM("SYSTEM", "Automático (Sistema)"),
    LIGHT("LIGHT", "Tema Claro"),
    DARK("DARK", "Tema Oscuro");

    companion object {
        fun fromWire(value: String?): AppThemeMode =
            entries.firstOrNull { it.wireValue == value } ?: SYSTEM
    }
}

private val Context.upiicsaDataStore by preferencesDataStore(name = "upiicsa_preferences")

class ThemePreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("app_theme_mode")

    val themeModeFlow: Flow<AppThemeMode> = context.upiicsaDataStore.data
        .map { prefs -> AppThemeMode.fromWire(prefs[themeKey]) }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.upiicsaDataStore.edit { prefs ->
            prefs[themeKey] = mode.wireValue
        }
    }
}
