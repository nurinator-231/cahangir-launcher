package com.cahangir.launcher.data.apps

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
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
    private val selfPackage = context.packageName
    private val userManager = context.getSystemService(UserManager::class.java)
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** True once the first app list load has finished (the list may legitimately be empty). */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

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
        refresh()
    }

    private fun changed(packageName: String) {
        onPackageChanged(packageName)
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = scope.launch(Dispatchers.IO) {
            _apps.value = load()
            _loaded.value = true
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
                    )
                }
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

    fun resolve(entry: AppEntry): LauncherActivityInfo? = try {
        launcherApps.getActivityList(entry.key.packageName, entry.user)
            .firstOrNull { it.componentName.className == entry.key.className }
    } catch (e: SecurityException) {
        null
    }

    /** @return false when the app could not be started (removed, disabled, profile paused). */
    fun launch(entry: AppEntry): Boolean = try {
        launcherApps.startMainActivity(entry.component(), entry.user, null, null)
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

    private fun AppEntry.component() = ComponentName(key.packageName, key.className)

    private companion object {
        const val TAG = "AppRepository"
    }
}
