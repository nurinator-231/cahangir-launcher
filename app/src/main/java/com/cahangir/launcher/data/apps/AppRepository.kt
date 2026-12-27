package com.cahangir.launcher.data.apps

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import com.cahangir.launcher.core.model.AppKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Source of truth for launchable apps across all user profiles (incl. work profile).
 *
 * Uses [LauncherApps], the platform API intended for launchers. It is event driven:
 * the list reloads only when the system reports a package change - no polling.
 */
class AppRepository(
    context: Context,
    private val launcherApps: LauncherApps,
    private val scope: CoroutineScope,
    private val onPackageChanged: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val selfPackage = context.packageName
    private val userManager = context.getSystemService(UserManager::class.java)
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** True once the first app list load has finished (the list may legitimately be empty). */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val list = java.io.File(appContext.filesDir, "apps.txt")
    private var started = false
    private var loadJob: Job? = null

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach(::changed)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach(::changed)
    }

    fun start() {
        if (started) return
        started = true
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        scope.launch(Dispatchers.IO) {
            // The list as it was last time is there in a few milliseconds; asking Android for every app and its name takes
            // many times that, and home would stand without its icons meanwhile.
            val before = runCatching { AppListFile.read(list.readText()) { userManager.getUserForSerialNumber(it) } }.getOrDefault(emptyList())
            if (before.isNotEmpty() && !_loaded.value) { _apps.value = before; _loaded.value = true }
            refresh()
        }
    }

    private fun changed(packageName: String) {
        onPackageChanged(packageName)
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = scope.launch(Dispatchers.IO) {
            val now = load()
            val same = now == _apps.value
            _apps.value = now
            _loaded.value = true
            if (!same) runCatching { list.writeText(AppListFile.write(now)) }
        }
    }

    private fun load(): List<AppEntry> =
        launcherApps.profiles.flatMap { user ->
            val serial = userManager.getSerialNumberForUser(user)
            launcherApps.getActivityList(null, user)
                .filter { it.componentName.packageName != selfPackage }
                .map { info ->
                    AppEntry(
                        key = AppKey(info.componentName.packageName, info.componentName.className, serial),
                        label = info.label?.toString().orEmpty().ifBlank { info.componentName.packageName },
                        user = user,
                        category = info.applicationInfo.category,
                        installedAt = info.firstInstallTime,
                        stamp = info.applicationInfo.sourceDir?.hashCode() ?: 0,
                    )
                }
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

    fun resolve(entry: AppEntry): LauncherActivityInfo? = try {
        launcherApps.getActivityList(entry.key.packageName, entry.user)
            .firstOrNull { it.componentName.className == entry.key.className }
    } catch (e: SecurityException) {
        null
    }

    /**
     * @param sourceBounds the pressed icon on screen, handed to the app (as Launcher3 does).
     * @param options the opening animation from that icon ([android.app.ActivityOptions] bundle).
     * @return false when the app could not be started (removed, disabled, profile paused).
     */
    fun launch(entry: AppEntry, sourceBounds: android.graphics.Rect? = null, options: android.os.Bundle? = null): Boolean = try {
        launcherApps.startMainActivity(entry.component(), entry.user, sourceBounds, options)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "Launch failed for ${entry.key}", e)
        refresh()
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "Launch failed for ${entry.key}", e)
        refresh()
        false
    }

    fun openAppInfo(entry: AppEntry): Boolean = try {
        launcherApps.startAppDetailsActivity(entry.component(), entry.user, null, null)
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "App info failed for ${entry.key}", e)
        false
    }

    /**
     * The app's own shortcuts (manifest + dynamic), as shown in the long-press menu.
     * Android only allows this for the **default home app** ([LauncherApps.hasShortcutHostPermission]);
     * otherwise the list is empty and the menu simply shows no shortcuts.
     */
    fun shortcuts(entry: AppEntry, max: Int = 4): List<ShortcutInfo> = try {
        if (!launcherApps.hasShortcutHostPermission()) emptyList()
        else {
            val query = LauncherApps.ShortcutQuery()
                .setPackage(entry.key.packageName)
                .setActivity(entry.component())
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC)
            launcherApps.getShortcuts(query, entry.user).orEmpty()
                .filter { it.isEnabled }
                .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank }))
                .take(max)
        }
    } catch (e: SecurityException) {
        emptyList()
    } catch (e: IllegalStateException) { // user locked / profile paused
        emptyList()
    }

    /**
     * Everything a swipe up on the icon can open from this app: its own shortcuts plus those pinned to Cahangir (a
     * WhatsApp group added with "Add shortcut"). Off the main thread.
     */
    fun swipeShortcuts(entry: AppEntry): List<ShortcutInfo> = try {
        if (!launcherApps.hasShortcutHostPermission()) emptyList()
        else {
            val own = shortcuts(entry, max = 30)
            val pinned = launcherApps.getShortcuts(
                LauncherApps.ShortcutQuery().setPackage(entry.key.packageName).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
                entry.user,
            ).orEmpty().filter { it.isEnabled }
            (own + pinned).distinctBy { it.id }
        }
    } catch (e: SecurityException) {
        emptyList()
    } catch (e: IllegalStateException) {
        emptyList()
    }

    /** Opens an ordinary intent (dialer, SMS, a WhatsApp chat link, a web address) from the home screen. */
    /** Gives back the lasting read right on a file the user had put on the desktop. */
    fun releaseUri(uri: String) {
        runCatching { appContext.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun startIntent(intent: android.content.Intent): Boolean = try {
        appContext.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    fun isInstalled(pkg: String): Boolean =
        runCatching { appContext.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    fun shortcutIcon(info: ShortcutInfo, densityDpi: Int): Drawable? =
        runCatching { launcherApps.getShortcutIconDrawable(info, densityDpi) }.getOrNull()

    fun startShortcut(info: ShortcutInfo): Boolean = try {
        launcherApps.startShortcut(info, null, null)
        true
    } catch (e: RuntimeException) { // ActivityNotFoundException, IllegalStateException, SecurityException
        Log.w(TAG, "Shortcut failed: ${info.`package`}/${info.id}", e)
        false
    }

    /** True for apps the user can uninstall (not a non-updated system app). */
    fun canUninstall(entry: AppEntry): Boolean {
        val flags = resolve(entry)?.applicationInfo?.flags ?: return false
        return flags and ApplicationInfo.FLAG_SYSTEM == 0 || flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
    }

    /** Opens the system's uninstall confirmation. The launcher never uninstalls anything itself. */
    fun requestUninstall(entry: AppEntry): Boolean = try {
        appContext.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.key.packageName, null))
                .putExtra(Intent.EXTRA_USER, entry.user)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "Uninstall request failed for ${entry.key}", e)
        false
    }

    private fun AppEntry.component() = ComponentName(key.packageName, key.className)

    private companion object {
        const val TAG = "AppRepository"
    }
}
