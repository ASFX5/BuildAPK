package com.example.data.firebase

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "apkforge_ui_prefs")

data class LocalUiPrefs(
    val languageCode: String = "ar",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val notificationsEnabled: Boolean = false
)

/**
 * Stores ONLY non-sensitive local UI preferences (language, theme, notification toggle)
 * for instant cold-start rendering in Arabic RTL Obsidian Dark.
 */
class PreferencesStore(private val context: Context) {
    private val keyLang = stringPreferencesKey("language_code")
    private val keyTheme = stringPreferencesKey("theme_mode")
    private val keyNotifs = booleanPreferencesKey("notifications_enabled")

    val prefsFlow: Flow<LocalUiPrefs> = context.applicationContext.dataStore.data.map { prefs ->
        val lang = prefs[keyLang] ?: "ar"
        val themeRaw = prefs[keyTheme] ?: ThemeMode.DARK.name
        val theme = ThemeMode.entries.firstOrNull { it.name == themeRaw } ?: ThemeMode.DARK
        val notifs = prefs[keyNotifs] ?: false
        LocalUiPrefs(
            languageCode = if (lang == "en") "en" else "ar",
            themeMode = theme,
            notificationsEnabled = notifs
        )
    }

    suspend fun setLanguage(code: String) {
        context.applicationContext.dataStore.edit { it[keyLang] = if (code == "en") "en" else "ar" }
    }

    suspend fun setTheme(mode: ThemeMode) {
        context.applicationContext.dataStore.edit { it[keyTheme] = mode.name }
    }

    suspend fun setNotifications(enabled: Boolean) {
        context.applicationContext.dataStore.edit { it[keyNotifs] = enabled }
    }
}
