package com.cahangir.launcher

import android.app.Application
import android.content.pm.LauncherApps
import com.cahangir.launcher.core.system.WallpaperPalette
import com.cahangir.launcher.data.apps.AppRepository
import com.cahangir.launcher.data.cahangir.CahangirRepository
import com.cahangir.launcher.data.cahangir.LegacyApp
import com.cahangir.launcher.data.config.ConfigRepository
import com.cahangir.launcher.data.flight.FlightRepository
import com.cahangir.launcher.data.apps.DefaultAppResolver
import com.cahangir.launcher.data.apps.IconCache
import com.cahangir.launcher.data.prefs.LauncherPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CahangirApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.cahangir.launcher.core.system.CrashGuard.install(this)
        com.cahangir.launcher.core.system.UseLog.processStarted(this)
        container = AppContainer(this)
    }

    /**
     * Give memory back when Android asks. Not merely because another app is in front: the icons are 6 MB at most, and home
     * must be whole at once when the user comes back (2026-12-27).
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> container.iconCache.trim(0f)
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> container.iconCache.trim(0.5f)
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> Unit
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> container.iconCache.trim(0.5f)
        }
    }
}

/** Manual dependency wiring. Small enough that a DI framework is not justified yet. */
class AppContainer(app: Application) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** For JobService and BroadcastReceiver work (finishes even when no Activity is alive). */
    val appScopeForJobs: CoroutineScope get() = appScope
    private val launcherApps: LauncherApps = app.getSystemService(LauncherApps::class.java)

    val iconCache: IconCache = IconCache(app) { appRepository }
    val appRepository: AppRepository = AppRepository(app, launcherApps, appScope) { pkg ->
        iconCache.evictPackage(pkg)
        // The deprecated assistant app appeared or went away: who alerts for unassigned reminders changed.
        if (pkg == LegacyApp.PACKAGE) appScope.launch { cahangir.rescheduleAlarms() }
    }
    val preferences = LauncherPreferences(app)
    /** Focus guard: limits, allowed chats, the emergency pass (read by the accessibility service and the listener too). */
    val guard = com.cahangir.launcher.data.guard.GuardStore(app, preferences, appScope)
    /** Which app is opened in which part of the week (smart dock slot). On this phone only. */
    val usage: com.cahangir.launcher.data.apps.UsageStore by lazy { com.cahangir.launcher.data.apps.UsageStore(app) }
    /** Swipe up on an icon → one chosen shortcut. */
    val swipeShortcuts: com.cahangir.launcher.data.apps.SwipeShortcuts by lazy { com.cahangir.launcher.data.apps.SwipeShortcuts(app) }
    val configRepository = ConfigRepository(app, preferences)
    val wallpaperPalette = WallpaperPalette(app, appScope).also { it.start() }
    val defaultApps = DefaultAppResolver(app.packageManager)
    /** CahangirAI connection, local tasks/reminders and sync. Created on first use (not at launcher start). */
    val cahangir: CahangirRepository by lazy { CahangirRepository(app, appScope) }
    /** Native widgets on home (AppWidgetHost). */
    val widgets: com.cahangir.launcher.data.widgets.WidgetHost by lazy { com.cahangir.launcher.data.widgets.WidgetHost(app) }

    /** Flight Mode's link to Cahangir Copilot (local network). Created when Flight Mode is first opened. */
    val flight: FlightRepository by lazy { FlightRepository(app, appScope) { cahangir.flightServerView() } }
}
