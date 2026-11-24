package com.cahangir.launcher.data.apps

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.cahangir.launcher.core.model.AppKey

/** Suggests an initial dock from the user's default phone, messages, browser and camera apps. */
class DefaultAppResolver(private val packageManager: PackageManager) {
    private val intents = listOf(
        Intent(Intent.ACTION_DIAL),
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
        Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
    )

    @Suppress("DEPRECATION") // ResolveInfoFlags overload is API 33+; minSdk is 29.
    fun suggestDock(apps: List<AppEntry>, max: Int): List<AppKey> =
        intents.asSequence()
            .mapNotNull { packageManager.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
            // Resolver/chooser packages have no launcher activity, so they drop out here.
            .mapNotNull { pkg -> apps.firstOrNull { it.key.packageName == pkg }?.key }
            .distinct()
            .take(max)
            .toList()

    /**
     * Initial Applications Panel: the user's own default calendar, maps, gallery, email, music,
     * contacts, clock and settings apps (whichever exist), minus the dock's apps. Only apps that
     * are installed and launchable are used, so nothing on the panel is invented.
     */
    @Suppress("DEPRECATION")
    fun suggestPanel(apps: List<AppEntry>, exclude: Set<AppKey>, max: Int): List<AppKey> {
        val candidates = listOf(
            Intent.CATEGORY_APP_CALENDAR, Intent.CATEGORY_APP_MAPS, Intent.CATEGORY_APP_GALLERY, Intent.CATEGORY_APP_EMAIL,
            Intent.CATEGORY_APP_MUSIC, Intent.CATEGORY_APP_CONTACTS,
        ).map { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, it) } +
            Intent(AlarmClock.ACTION_SHOW_ALARMS) + Intent(Settings.ACTION_SETTINGS)
        val excludedPackages = exclude.mapTo(HashSet()) { it.packageName }
        return candidates.asSequence()
            .mapNotNull { runCatching { packageManager.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()?.activityInfo?.packageName }
            .filter { it !in excludedPackages }
            .mapNotNull { pkg -> apps.firstOrNull { it.key.packageName == pkg }?.key }
            .distinct()
            .take(max.coerceAtLeast(0))
            .toList()
    }
}
