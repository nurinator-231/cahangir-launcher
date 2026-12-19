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
import com.cahangir.launcher.core.cahangir.DayModes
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
        val focusLocked = booleanPreferencesKey("focus_locked")
        val focusStarted = longPreferencesKey("focus_started_at")
        val modeOverride = stringPreferencesKey("day_mode_override")

        // 0.1.0 layout keys (imported into launcher_config.json, then removed).
        val legacyModules = stringPreferencesKey("home_modules")
        val legacyDock = stringPreferencesKey("dock_apps")
        val legacyDockSize = intPreferencesKey("dock_size")
        val legacyDockInitialized = booleanPreferencesKey("dock_initialized")
    }

    private val data = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }

    val focus: Flow<FocusState> = data
        .map { p -> FocusState(p[Keys.focusUntil] ?: 0L, p[Keys.distracting] ?: emptySet(), p[Keys.focusPaused] ?: 0L, p[Keys.focusLocked] ?: false, p[Keys.focusStarted] ?: 0L) }
        .distinctUntilChanged()

    /** Atomically applies a session change (start, pause, resume, end) to the stored state. */
    suspend fun updateFocus(transform: (FocusState) -> FocusState) {
        store.edit {
            val next = transform(FocusState(it[Keys.focusUntil] ?: 0L, it[Keys.distracting] ?: emptySet(), it[Keys.focusPaused] ?: 0L, it[Keys.focusLocked] ?: false, it[Keys.focusStarted] ?: 0L))
            it[Keys.focusUntil] = next.activeUntilMillis
            it[Keys.focusPaused] = next.pausedRemainingMillis
            it[Keys.focusLocked] = next.locked
            it[Keys.focusStarted] = next.startedAtMillis
        }
    }

    suspend fun toggleDistracting(packageName: String) {
        store.edit {
            val current = it[Keys.distracting] ?: emptySet()
            val locked = (it[Keys.focusLocked] ?: false) && (it[Keys.focusUntil] ?: 0L) > System.currentTimeMillis()
            // During a locked session an app can be added to the list, never taken off it.
            if (packageName in current && locked) return@edit
            it[Keys.distracting] = if (packageName in current) current - packageName else current + packageName
        }
    }

    /** Replaces the Focus list of distracting apps (a restored backup). */
    suspend fun setDistracting(packages: Set<String>) {
        store.edit {
            val locked = (it[Keys.focusLocked] ?: false) && (it[Keys.focusUntil] ?: 0L) > System.currentTimeMillis()
            it[Keys.distracting] = if (locked) (it[Keys.distracting] ?: emptySet()) + packages else packages
        }
    }

    /** A day mode chosen by hand on the mode chip (runtime state: it runs out by itself). */
    val modeOverride: Flow<DayModes.Override?> = data.map { DayModes.Override.decode(it[Keys.modeOverride]) }.distinctUntilChanged()

    suspend fun setModeOverride(value: DayModes.Override?) {
        store.edit { if (value == null) it.remove(Keys.modeOverride) else it[Keys.modeOverride] = value.encode() }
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
