package com.cahangir.asistan

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** The phone's own "do not disturb", with the exceptions the user has set there. Put back to what it was, and only when we changed it. */
object Quiet {
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    fun allowed(c: Context) = nm(c).isNotificationPolicyAccessGranted
    fun settings(c: Context): Intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS, android.net.Uri.parse("package:" + c.packageName))

    fun start(c: Context): Boolean {
        if (!allowed(c)) return false
        val m = Memory(c)
        if (m.quietBefore < 0) m.quietBefore = nm(c).currentInterruptionFilter
        return try { nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY); true } catch (_: Exception) { false }
    }

    fun end(c: Context) {
        val m = Memory(c); val before = m.quietBefore
        if (before < 0) return
        m.quietBefore = -1
        if (allowed(c)) try { nm(c).setInterruptionFilter(if (before == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) NotificationManager.INTERRUPTION_FILTER_ALL else before) } catch (_: Exception) {}
    }
}
