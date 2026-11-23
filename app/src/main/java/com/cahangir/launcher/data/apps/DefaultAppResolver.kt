package com.cahangir.launcher.data.apps

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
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
}
