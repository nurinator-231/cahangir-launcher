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

    /**
     * Opens the notification shade (swipe down on home, as on One UI). StatusBarManager.expandNotificationsPanel is not in
     * the public SDK, so it is called reflectively with the normal EXPAND_STATUS_BAR permission; false if Android refuses.
     */
    fun expandNotifications(context: Context): Boolean = try {
        val sbm = context.getSystemService("statusbar") ?: return false
        sbm.javaClass.getMethod("expandNotificationsPanel").invoke(sbm)
        true
    } catch (t: Throwable) {
        android.util.Log.i("CahangirSystem", "Notification shade not available: ${t.javaClass.simpleName}")
        false
    }

    /** The quick settings panel (reflective, like [expandNotifications]); false if Android refuses. */
    fun expandQuickSettings(context: Context): Boolean = try {
        val sbm = context.getSystemService("statusbar") ?: return false
        sbm.javaClass.getMethod("expandSettingsPanel").invoke(sbm)
        true
    } catch (t: Throwable) {
        android.util.Log.i("CahangirSystem", "Quick settings not available: ${t.javaClass.simpleName}")
        false
    }

    /** Android's accessibility settings, where the user turns the home actions service on or off. */
    fun openAccessibilitySettings(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) || start(context, Intent(Settings.ACTION_SETTINGS))

    /** This app's own App info page (Android 13+: "Allow restricted settings" lives in its menu). */
    fun openOwnAppInfo(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))

    /** Android's Notification access page, where the user turns Cahangir's listener on or off. */
    fun openNotificationAccess(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    android.content.ComponentName(context, NotificationsService::class.java).flattenToString(),
                )
            if (start(context, detail)) return true
        }
        return start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) || start(context, Intent(Settings.ACTION_SETTINGS))
    }

    /** Android's "Alarms & reminders" page for this app (Android 12+), else its App info. */
    fun openExactAlarmSettings(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
            start(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.fromParts("package", context.packageName, null)))
        ) return true
        return openOwnAppInfo(context)
    }

    /** One app's notification settings (to set it to Silent while its notifications are batched). */
    fun openAppNotificationSettings(context: Context, pkg: String): Boolean =
        start(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)) ||
            start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", pkg, null)))
}
