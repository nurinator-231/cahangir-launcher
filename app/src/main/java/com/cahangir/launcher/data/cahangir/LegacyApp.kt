package com.cahangir.launcher.data.cahangir

import android.content.Context
import android.content.pm.PackageManager

/**
 * The deprecated CahangirAI assistant app (com.cahangir.assistant). Cahangir Launcher is the only Android
 * app; this exists only for the migration period and nothing in the launcher needs the old app to run.
 *
 * The one thing it changes: reminders with no notify_devices ("unassigned", e.g. created by the old app,
 * the server or the Windows desktop) used to alert on the old app. While it is still installed the
 * launcher leaves them to it, so the two never ring together; once it is uninstalled the launcher alerts
 * for them. [ReminderSystemReceiver] re-arms alarms when the old app is removed.
 *
 * Delete this file (and the `<package>` query in the manifest) once no device has the old app.
 */
object LegacyApp {
    const val PACKAGE = "com.cahangir.assistant"

    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Whether this launcher alerts for unassigned reminders (see the class comment). */
    fun adoptsUnassigned(context: Context): Boolean = !installed(context)
}
