package com.cahangir.launcher.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cahangir.launcher.core.config.LegacyImport
import com.cahangir.launcher.core.model.FocusState
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_preferences")

/**
 * Runtime state that is not user customization (currently: Focus Mode).
 * Customization lives in ConfigRepository. The 0.1.0 layout keys are read once for import.
 * Keys are persisted - never rename them.
 */
class LauncherPreferences(context: Context) {
    private val store = context.applicationContext.launcherDataStore

    private object Keys {
        val focusUntil = longPreferencesKey("focus_active_until")
        val distracting = stringSetPreferencesKey("focus_distracting_packages")
        val focusPaused = longPreferencesKey("focus_paused_remaining")

        // 0.1.0 layout keys (imported into launcher_config.json, then removed).
        val legacyModules = stringPreferencesKey("home_modules")
        val legacyDock = stringPreferencesKey("dock_apps")
        val legacyDockSize = intPreferencesKey("dock_size")
        val legacyDockInitialized = booleanPreferencesKey("dock_initialized")
    }

    private val data = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val focus: Flow<FocusState> = data
        .map { p -> FocusState(p[Keys.focusUntil] ?: 0L, p[Keys.distracting] ?: emptySet(), p[Keys.focusPaused] ?: 0L) }
        .distinctUntilChanged()

    /** Atomically applies a session change (start, pause, resume, end) to the stored state. */
    suspend fun updateFocus(transform: (FocusState) -> FocusState) {
        store.edit {
            val next = transform(FocusState(it[Keys.focusUntil] ?: 0L, emptySet(), it[Keys.focusPaused] ?: 0L))
            it[Keys.focusUntil] = next.activeUntilMillis
            it[Keys.focusPaused] = next.pausedRemainingMillis
        }
    }

    suspend fun toggleDistracting(packageName: String) {
        store.edit {
            val current = it[Keys.distracting] ?: emptySet()
            it[Keys.distracting] = if (packageName in current) current - packageName else current + packageName
        }
    }

    suspend fun readLegacyLayout(): LegacyImport.Snapshot? {
        val p = data.first()
        if (Keys.legacyModules !in p && Keys.legacyDock !in p && Keys.legacyDockSize !in p) return null
        return LegacyImport.Snapshot(p[Keys.legacyModules], p[Keys.legacyDock], p[Keys.legacyDockSize], p[Keys.legacyDockInitialized])
    }

    suspend fun clearLegacyLayout() {
        store.edit {
            it.remove(Keys.legacyModules)
            it.remove(Keys.legacyDock)
            it.remove(Keys.legacyDockSize)
            it.remove(Keys.legacyDockInitialized)
        }
    }
}
