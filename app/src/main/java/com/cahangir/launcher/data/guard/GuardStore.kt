package com.cahangir.launcher.data.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.core.guard.GuardRules
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.core.notify.NotificationRules
import com.cahangir.launcher.core.system.BatchDelivery
import com.cahangir.launcher.data.prefs.LauncherPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * The focus guard's settings and state, on this phone only (SharedPreferences "cahangir_guard", never backed up or
 * synced): daily limits, chats that may still notify, the emergency pass, and notifications hidden during a locked
 * session. Read by the launcher, the accessibility service ([com.cahangir.launcher.core.system.FocusGuardService]) and the
 * notification listener, all in this one process.
 */
class GuardStore(private val context: Context, private val preferences: LauncherPreferences, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<GuardRules.Settings> = _settings.asStateFlow()

    private val _pass = MutableStateFlow(readPass())
    val pass: StateFlow<GuardRules.Pass> = _pass.asStateFlow()

    private val _focus = MutableStateFlow(FocusState())
    /** The Focus session as stored (kept current from [LauncherPreferences.focus]). */
    val focus: StateFlow<FocusState> = _focus.asStateFlow()
    @Volatile var focusLoaded = false
        private set

    /** Something changed that may block the app on screen now (Focus started, a pass ended, a limit changed). */
    private val _recheck = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val recheck: SharedFlow<Unit> = _recheck.asSharedFlow()

    init {
        scope.launch {
            preferences.focus.collect { f ->
                _focus.value = f
                focusLoaded = true
                onFocusChanged(f)
            }
        }
    }

    val ownPackage: String get() = context.packageName

    /** Today's time in each of [pkgs] (empty without Usage access). Off the main thread when it can be. */
    fun usedToday(pkgs: Set<String>): Map<String, Long> = UsageClock.usedToday(context, pkgs)

    fun hasUsageAccess(): Boolean = UsageClock.hasAccess(context)

    /** Apps that came to the front today (for the dock's recent strip); empty without Usage access. */
    fun openedToday(): List<Pair<String, Long>> = UsageClock.openedToday(context)

    fun openUsageSettings() = UsageClock.openSettings(context)

    fun updateSettings(transform: (GuardRules.Settings) -> GuardRules.Settings) {
        val next = transform(_settings.value).sanitized()
        _settings.value = next
        prefs.edit().putString(SETTINGS, json.encodeToString(GuardRules.Settings.serializer(), next)).apply()
        _recheck.tryEmit(Unit)
    }

    /**
     * The emergency exit: everything opens for up to the chosen minutes; then Focus and limits are back. A locked
     * session's clock stands still meanwhile: its end moves out by the pass, and what isn't used is taken back.
     */
    fun startPass(now: Long = System.currentTimeMillis()) {
        if (_pass.value.active(now)) return
        val pass = GuardRules.startPass(_settings.value, now, lockedSession = _focus.value.isLocked(now))
        setPass(pass)
        prefs.edit().putInt(PASS_COUNT_DAY_PREFIX + GuardRules.epochDay(now, java.time.ZoneId.systemDefault()), passesToday(now) + 1).apply()
        PassEndReceiver.schedule(context, pass.until)
        if (pass.added > 0L) scope.launch { preferences.updateFocus { if (it.isLocked(now)) GuardRules.withPassStarted(it, pass) else it } }
    }

    fun endPass(now: Long = System.currentTimeMillis()) {
        val pass = _pass.value
        if (pass.until == 0L) return
        setPass(GuardRules.Pass())
        PassEndReceiver.cancel(context)
        if (pass.heldMillis(now) > 0L) scope.launch { preferences.updateFocus { GuardRules.withPassEnded(it, pass, now) } }
        _recheck.tryEmit(Unit)
    }

    /**
     * Turns the whole guard on or off (for testing). Off: any exit ends, a locked session becomes a plain one (it can be
     * paused or ended) and hidden notifications arrive at once.
     */
    fun setEnabled(on: Boolean) {
        updateSettings { it.copy(enabled = on) }
        if (on) return
        endPass()
        scope.launch { preferences.updateFocus { it.copy(locked = false) } }
    }

    fun markPassUsed() { if (!_pass.value.used) setPass(_pass.value.copy(used = true)) }

    /** How many emergency exits were used today (kept for the user's own look, nothing is sent anywhere). */
    fun passesToday(now: Long = System.currentTimeMillis()): Int =
        prefs.getInt(PASS_COUNT_DAY_PREFIX + GuardRules.epochDay(now, java.time.ZoneId.systemDefault()), 0)

    private fun setPass(p: GuardRules.Pass) {
        _pass.value = p
        prefs.edit().putString(PASS, json.encodeToString(GuardRules.Pass.serializer(), p)).apply()
    }

    // --- Notifications held during a locked session --------------------------------------------------------------

    @Synchronized fun hold(h: NotificationRules.Held) {
        val next = NotificationRules.add(held(), h)
        prefs.edit().putString(HELD, NotificationRules.encode(next)).apply()
    }

    @Synchronized fun held(): List<NotificationRules.Held> = NotificationRules.decode(prefs.getString(HELD, null))

    @Synchronized private fun takeHeld(): List<NotificationRules.Held> {
        val list = held()
        prefs.edit().remove(HELD).apply()
        return list
    }

    /** Recent conversations seen in notifications of distracting apps (in memory only), for the chat picker. */
    private val _recentChats = MutableStateFlow<List<GuardRules.AllowedChat>>(emptyList())
    val recentChats: StateFlow<List<GuardRules.AllowedChat>> = _recentChats.asStateFlow()

    fun sawChat(chat: GuardRules.AllowedChat) {
        _recentChats.value = (listOf(chat) + _recentChats.value.filterNot { it.pkg == chat.pkg && it.title == chat.title }).take(30)
    }

    /** When the session is no longer locked, the hidden notifications arrive together. */
    fun deliverHeldIfOver(now: Long = System.currentTimeMillis()) {
        if (_focus.value.isLocked(now) && _settings.value.enabled) return
        val list = takeHeld()
        if (list.isNotEmpty()) BatchDelivery.deliver(context, list)
    }

    private fun onFocusChanged(f: FocusState) {
        val now = System.currentTimeMillis()
        if (f.isLocked(now)) FocusEndReceiver.schedule(context, f.activeUntilMillis) else { FocusEndReceiver.cancel(context); deliverHeldIfOver(now) }
        _recheck.tryEmit(Unit)
    }

    private fun readSettings(): GuardRules.Settings = prefs.getString(SETTINGS, null)
        ?.let { runCatching { json.decodeFromString(GuardRules.Settings.serializer(), it) }.getOrNull() }?.sanitized() ?: GuardRules.Settings()

    private fun readPass(): GuardRules.Pass = prefs.getString(PASS, null)
        ?.let { runCatching { json.decodeFromString(GuardRules.Pass.serializer(), it) }.getOrNull() } ?: GuardRules.Pass()

    companion object {
        private const val FILE = "cahangir_guard"
        private const val SETTINGS = "settings"
        private const val PASS = "pass"
        private const val HELD = "held"
        private const val PASS_COUNT_DAY_PREFIX = "passes_"

        fun of(context: Context): GuardStore = (context.applicationContext as CahangirApplication).container.guard
    }
}

/** Fires when a locked session's time is up: the hidden notifications are delivered. */
class FocusEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GuardStore.of(context).deliverHeldIfOver()
    }

    companion object {
        private fun pending(context: Context) = PendingIntent.getBroadcast(context, 31, Intent(context, FocusEndReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun schedule(context: Context, at: Long) {
            context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + 1_000L, pending(context))
        }

        fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java)?.cancel(pending(context)) }
    }
}

/** Fires when an emergency exit's time is up: Focus and limits are back for the app on screen. */
class PassEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        GuardStore.of(context).endPass()
    }

    companion object {
        private fun pending(context: Context) = PendingIntent.getBroadcast(context, 32, Intent(context, PassEndReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun schedule(context: Context, at: Long) {
            context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context))
        }

        fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java)?.cancel(pending(context)) }
    }
}
