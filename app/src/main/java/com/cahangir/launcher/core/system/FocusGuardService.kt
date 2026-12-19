package com.cahangir.launcher.core.system

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.core.guard.GuardRules
import com.cahangir.launcher.data.guard.GuardBus
import com.cahangir.launcher.data.guard.GuardStore
import com.cahangir.launcher.data.guard.UsageClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * "Cahangir focus guard": an accessibility service the user turns on themselves, so a locked Focus session and daily app
 * limits hold everywhere, not only in this launcher. It is told only which app's window came to the front (the package
 * name, from window-state events); it reads no window content and nothing typed. When that app may not open now, it
 * sends the phone home and the launcher shows why, with the emergency exit.
 */
class FocusGuardService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var scope: CoroutineScope? = null
    /** The app in front now (not counting the keyboard and the system's own windows). */
    @Volatile private var current: String? = null
    private var keyboards: Set<String> = emptySet()
    private val check = Runnable { current?.let { evaluate(it) } }

    private val screenOff = object : BroadcastReceiver() {
        // Locking the screen ends an emergency exit: it was for that moment only.
        override fun onReceive(context: Context, intent: Intent) { GuardStore.of(context).endPass() }
    }

    override fun onServiceConnected() {
        running = true
        keyboards = runCatching {
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
        androidx.core.content.ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        val guard = GuardStore.of(this)
        s.launch { guard.recheck.collect { main.removeCallbacks(check); main.post(check) } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in keyboards || pkg == "com.android.systemui") return
        val guard = GuardStore.of(this)
        if (pkg == packageName) {
            current = pkg
            main.removeCallbacks(check)
            // Back on home after using an app during an emergency exit: the exit is over.
            if (event.className?.toString() == MainActivity::class.java.name && guard.pass.value.used) guard.endPass()
            return
        }
        if (pkg == current) return
        current = pkg
        evaluate(pkg)
    }

    private fun evaluate(pkg: String) {
        main.removeCallbacks(check)
        if (pkg == packageName) return
        val guard = GuardStore.of(this)
        if (!guard.focusLoaded) { main.postDelayed(check, 300); return }
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val settings = guard.settings.value
        val focus = guard.focus.value
        val pass = guard.pass.value
        val watched = (focus.isLocked(now) && pkg in focus.distractingPackages) || GuardRules.limitToday(settings, pkg, now, zone) > 0
        if (pass.active(now)) {
            if (watched) guard.markPassUsed()
            main.postDelayed(check, (pass.until - now).coerceAtLeast(1_000L))
            return
        }
        var used = -1L
        val verdict = GuardRules.verdict(pkg, packageName, now, zone, focus, settings, pass) { p ->
            UsageClock.usedToday(this, p, now).also { used = it }
        }
        if (verdict != GuardRules.Verdict.Allow) { block(pkg, verdict); return }
        // Not blocked yet: look again when a limit or the session would start to apply.
        val limit = GuardRules.limitToday(settings, pkg, now, zone)
        if (limit > 0 && used >= 0) main.postDelayed(check, (limit * 60_000L - used).coerceIn(5_000L, 30 * 60_000L))
    }

    private fun block(pkg: String, verdict: GuardRules.Verdict) {
        GuardBus.show(GuardBus.Block(pkg, verdict, fromOutside = true))
        performGlobalAction(GLOBAL_ACTION_HOME)
        current = packageName
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        stop()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private fun stop() {
        if (!running) return
        running = false
        main.removeCallbacks(check)
        runCatching { unregisterReceiver(screenOff) }
        scope?.cancel()
        scope = null
    }

    companion object {
        @Volatile var running = false
            private set

        /** Turned on in Android's accessibility settings (it may take a moment to connect). */
        fun isEnabled(context: Context): Boolean {
            if (running) return true
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = ComponentName(context, FocusGuardService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
