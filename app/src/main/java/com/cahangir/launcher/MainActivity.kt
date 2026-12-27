package com.cahangir.launcher

import kotlinx.coroutines.launch
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.lifecycleScope
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import com.cahangir.launcher.ui.LauncherApp
import com.cahangir.launcher.ui.LauncherViewModel
import com.cahangir.launcher.ui.LocalIconCache
import com.cahangir.launcher.ui.opensAway
import com.cahangir.launcher.wake.HomeWake
import com.cahangir.launcher.wake.WakeBus
import com.cahangir.launcher.wake.WakeService

/** The single HOME activity. All screens are Compose overlays on top of the live wallpaper. */
class MainActivity : ComponentActivity() {
    private val container get() = (application as CahangirApplication).container
    private val viewModel: LauncherViewModel by viewModels { LauncherViewModel.factory(container) }
    private val cahangir: CahangirViewModel by viewModels { CahangirViewModel.factory(container) }
    /** "Hey Cahangir" while the home screen is in front (wake/HomeWake.kt). */
    private var homeWake: HomeWake? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        com.cahangir.launcher.ui.LaunchTrace.created(fresh = savedInstanceState == null)
        if (savedInstanceState == null) { handleWake(intent); handleWords(intent) }
        // After repeated crashes: a plain list of apps, so the phone is never without a home screen.
        if (com.cahangir.launcher.core.system.CrashGuard.tripped(this)) {
            setContent {
                com.cahangir.launcher.ui.SafeHome(
                    onRetry = { com.cahangir.launcher.core.system.CrashGuard.clear(this); recreate() },
                    onClassic = {
                        lifecycleScope.launch {
                            container.configRepository.update { it.copy(line = it.line.copy(enabled = false)) }
                            com.cahangir.launcher.core.system.CrashGuard.clear(this@MainActivity)
                            recreate()
                        }
                    },
                )
            }
            return
        }
        com.cahangir.launcher.core.system.UseLog.add(com.cahangir.launcher.core.system.UseLog.What.SCREENS)
        homeWake = HomeWake(this, lifecycleScope).also { it.attach() }
        HomeReady.hold(window.decorView)
        setContent {
            CompositionLocalProvider(LocalIconCache provides container.iconCache) {
                CompositionLocalProvider(com.cahangir.launcher.feature.home.LocalWidgetHost provides container.widgets) {
                    LauncherApp(viewModel, cahangir) // applies the user's theme
                }
            }
        }
    }

    /** How much memory home takes in front, and what stays behind another app: measured once things are at rest (System Status). */
    private var probe: kotlinx.coroutines.Job? = null
    private fun probe(home: Boolean) {
        probe?.cancel()
        // Counting memory is itself work: a few times a day is enough for the numbers in System Status.
        if (home && !com.cahangir.launcher.core.system.MemoryProbe.due(home = true)) return
        probe = container.appScopeForJobs.launch {
            kotlinx.coroutines.delay(if (home) 6_000 else 15_000)
            com.cahangir.launcher.core.system.MemoryProbe.tidy(always = !home)
            if (com.cahangir.launcher.core.system.MemoryProbe.due(home)) com.cahangir.launcher.core.system.MemoryProbe.note(home)
        }
    }

    override fun onStart() {
        super.onStart()
        probe(home = true)
        com.cahangir.launcher.ui.LaunchTrace.started()
        WakeBus.launcherVisible(true)
        com.cahangir.launcher.core.system.NotificationHub.show()
        container.widgets.startListening() // widgets update only while home is visible
    }

    /** Home sheets and pages (Tools, Settings, Widgets, the Cahangir menu) open when the user went to another app. */
    private var leftWith: List<com.cahangir.launcher.ui.Hub> = emptyList()
    private var leftAt = 0L

    override fun onStop() {
        super.onStop()
        probe(home = false)
        leftWith = viewModel.hubStack.value.filter { !it.opensAway }
        leftAt = android.os.SystemClock.elapsedRealtime()
        WakeBus.launcherVisible(false)
        container.widgets.stopListening()
        com.cahangir.launcher.ui.LaunchTrace.stopped(this)
    }

    /** A widget's own setup screen (started through AppWidgetHost, which only offers the requestCode form). */
    @Deprecated("AppWidgetHost.startAppWidgetConfigureActivityForResult has no Activity Result API form")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == com.cahangir.launcher.data.widgets.WidgetHost.REQUEST_CONFIGURE) {
            viewModel.onWidgetConfigured(resultCode == RESULT_OK)
        }
    }

    override fun onResume() {
        super.onResume()
        com.cahangir.launcher.ui.LaunchTrace.resumed(window.decorView)
        com.cahangir.launcher.core.system.FrameMeter.start(this)
        // Off the main thread: sync if the last successful sync is older than 30 minutes (no polling).
        container.cahangir.onForeground()
        com.cahangir.launcher.core.system.UseLog.front()
        WakeBus.launcherResumed(true)
        // "Hey Cahangir" everywhere (WakeMode.BACKGROUND): Android 14+ only lets the microphone service start while the
        // app is in front, so it starts here; in home-screen mode this stops it.
        WakeService.startIfEnabled(this)
    }

    /**
     * Android resumes the app being opened only after this returns, so nothing here may wait (the microphone of
     * "Hey Cahangir" is let go without waiting, see MicCapture.stop). The time it takes is logged (LaunchTrace).
     */
    override fun onPause() {
        val start = android.os.SystemClock.uptimeMillis()
        WakeBus.launcherResumed(false)
        com.cahangir.launcher.core.system.UseLog.behind()
        com.cahangir.launcher.core.system.FrameMeter.stop(this)
        super.onPause()
        com.cahangir.launcher.ui.LaunchTrace.paused(android.os.SystemClock.uptimeMillis() - start)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        com.cahangir.launcher.ui.LaunchTrace.focus(hasFocus)
    }

    override fun onDestroy() {
        homeWake?.close()
        homeWake = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing Home while the launcher is already in front returns to a clean home screen.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            // Coming back from an app (no window focus yet): show the home screen at once, with no closing animation.
            val instant = !hasWindowFocus()
            com.cahangir.launcher.ui.LaunchTrace.homeIntent(instant)
            viewModel.goHome(instant)
            // Back from another app soon after: Tools, Settings or Widgets come back where they were left (Home again
            // while home is in front still goes to a clean home screen). The theme editor stays open by itself.
            val back = leftWith
            leftWith = emptyList()
            if (instant && back.isNotEmpty() && android.os.SystemClock.elapsedRealtime() - leftAt < RESTORE_WITHIN_MS) viewModel.restoreHubs(back)
        }
        handleWake(intent)
        handleWords(intent)
    }

    /** "WhatsApp-ı aç" said over a Cahangir page (its own task): the app opens from here, with home's pauses and limits. */
    private fun handleWords(intent: Intent?) {
        if (intent?.action != ACTION_OPEN_BY_WORDS) return
        val words = intent.getStringExtra(EXTRA_WORDS)
        setIntent(Intent(intent).setAction(Intent.ACTION_MAIN))
        if (!words.isNullOrBlank()) viewModel.openAppByWords(words)
    }

    companion object {
        const val ACTION_OPEN_BY_WORDS = "com.cahangir.launcher.action.OPEN_BY_WORDS"
        const val EXTRA_WORDS = "com.cahangir.launcher.extra.WORDS"
        private const val RESTORE_WITHIN_MS = 30 * 60_000L
    }

    /**
     * The wake phrase was heard while the launcher was not in front (WakeService). Over the lock screen the launcher
     * asks Android to unlock first (face, fingerprint or PIN), then the voice panel opens; it never shows the home
     * screen over the lock screen.
     */
    private fun handleWake(intent: Intent?) {
        if (intent?.action != WakeService.ACTION_WAKE) return
        setIntent(Intent(intent).setAction(Intent.ACTION_MAIN))
        WakeService.dismissWakeNotification(this)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) {
            viewModel.openVoiceFromWake()
            return
        }
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { setShowWhenLocked(false); setTurnScreenOn(false); viewModel.openVoiceFromWake() }
            override fun onDismissCancelled() { setShowWhenLocked(false); setTurnScreenOn(false) }
            override fun onDismissError() { setShowWhenLocked(false); setTurnScreenOn(false) }
        })
    }
}
