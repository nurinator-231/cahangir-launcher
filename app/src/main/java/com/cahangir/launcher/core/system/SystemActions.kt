package com.cahangir.launcher.core.system

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/** Thin helpers around system screens. The user always makes the final choice. */
object SystemActions {
    @Suppress("DEPRECATION")
    fun isDefaultHome(context: Context): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName
    }

    /** Opens the system "Default home app" screen. Never changes the default itself. */
    fun openHomeSettings(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_HOME_SETTINGS)) || start(context, Intent(Settings.ACTION_SETTINGS))

    fun openWallpaperPicker(context: Context): Boolean =
        start(context, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null))

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
