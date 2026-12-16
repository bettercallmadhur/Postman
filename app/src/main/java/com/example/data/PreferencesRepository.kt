package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode {
    DARK, LIGHT, SYSTEM;

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

private val Context.postmanDataStore: DataStore<Preferences> by preferencesDataStore(name = "postman_prefs")

class PreferencesRepository(private val context: Context) {
    private val themeModeKey = stringPreferencesKey("theme_mode")

    private fun callsViewedKey(userId: String) = longPreferencesKey("last_calls_viewed_$userId")

    val themeMode: Flow<ThemeMode> = context.postmanDataStore.data.map { prefs ->
        ThemeMode.fromRaw(prefs[themeModeKey])
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.postmanDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.name
        }
    }

    fun observeLastCallsViewedAt(userId: String): Flow<Long> = context.postmanDataStore.data.map { prefs ->
        prefs[callsViewedKey(userId)] ?: 0L
    }

    suspend fun markCallsTabViewed(userId: String, timestampMillis: Long) {
        context.postmanDataStore.edit { prefs ->
            val previous = prefs[callsViewedKey(userId)] ?: 0L
            if (timestampMillis > previous) {
                prefs[callsViewedKey(userId)] = timestampMillis
            }
        }
    }
}
