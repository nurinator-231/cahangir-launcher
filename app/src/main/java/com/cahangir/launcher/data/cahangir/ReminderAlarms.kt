package com.cahangir.launcher.data.cahangir

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.ReminderRules
import com.cahangir.launcher.core.cahangir.jsonObjectOf
import com.cahangir.launcher.core.cahangir.str
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * One AlarmManager alarm for the earliest reminder THIS phone owns (notify_devices contains its id).
 * Re-armed after every data change, sync, boot, app update, time change and time-zone change.
 * Exact timing is used only when the user granted "Alarms & reminders"; otherwise the alarm is
 * inexact-while-idle (Android may deliver it a few minutes late) and the status page says so.
 */
object ReminderAlarms {
    const val CHANNEL = "cahangir_reminders"
    private const val TAG = "CahangirAlarms"

    private fun firePending(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, ReminderAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun notificationsAllowed(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** Must be called off the main thread (reads the database). */
    fun reschedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        if (repo.isAuthLost()) { am.cancel(firePending(context)); return }
        val now = System.currentTimeMillis()
        val trigger = ReminderRules.nextTrigger(repo.reminderRows().map { ReminderRules.Candidate(it.data, it.firedAt) }, repo.deviceId, now)
        if (trigger == null) { am.cancel(firePending(context)); return }
        try {
            if (canExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, firePending(context))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, firePending(context))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, firePending(context))
        }
    }

    fun cancelAll(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(firePending(context))
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    /** Fires every due reminder this phone owns, advances repeating ones, then re-arms. Off the main thread. */
    fun processDue(context: Context) {
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        if (repo.isAuthLost()) return
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        var changed = false
        for (row in repo.reminderRows()) {
            if (!ReminderRules.notifiesHere(row.data, repo.deviceId) || !ReminderRules.isDue(row.data, row.firedAt, now)) continue
            val action = ReminderRules.decide(row.data, now, zone)
            if (action.notify) notify(context, row.id, row.data.str("text") ?: "", action.missed)
            if (action.nextDue != null) {
                repo.store.saveLocal("reminders", row.id, jsonObjectOf("due" to action.nextDue, "snooze" to null))
                repo.store.setFiredAt("reminders", row.id, null)
                changed = true
            } else {
                repo.store.setFiredAt("reminders", row.id, now)
            }
        }
        reschedule(context)
        repo.refreshFromDisk()
        if (changed && repo.connection.value is Connection.Paired) SyncScheduler.requestSoon(context)
    }

    private fun notify(context: Context, id: String, text: String, missed: Boolean) {
        if (!notificationsAllowed(context)) { Log.w(TAG, "Reminder due but notifications are blocked"); return }
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.reminders_channel), NotificationManager.IMPORTANCE_HIGH))
        }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        fun action(kind: String, req: Int) = PendingIntent.getBroadcast(context, req,
            Intent(context, ReminderActionReceiver::class.java).setAction(kind).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(if (missed) R.string.reminder_missed_title else R.string.reminder_title))
            .setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setCategory(android.app.Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(android.app.Notification.Action.Builder(null, context.getString(R.string.reminder_done), action(ReminderActionReceiver.DONE, id.hashCode())).build())
            .addAction(android.app.Notification.Action.Builder(null, context.getString(R.string.reminder_snooze), action(ReminderActionReceiver.SNOOZE, id.hashCode() + 1)).build())
            .build()
        nm.notify(id.hashCode(), n)
    }
}

private fun BroadcastReceiver.async(context: Context, block: suspend () -> Unit) {
    val pending = goAsync()
    (context.applicationContext as CahangirApplication).container.appScopeForJobs.launch {
        try { block() } catch (e: Exception) { Log.e("CahangirAlarms", "Receiver failed", e) } finally { pending.finish() }
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async(context) { ReminderAlarms.processDue(context) }
}

/** Done / Snooze buttons on a reminder notification. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        async(context) {
            when (intent.action) {
                DONE -> repo.completeReminder(id)
                SNOOZE -> repo.snoozeReminder(id, 10)
            }
            context.getSystemService(NotificationManager::class.java).cancel(id.hashCode())
        }
    }

    companion object {
        const val DONE = "com.cahangir.launcher.REMINDER_DONE"
        const val SNOOZE = "com.cahangir.launcher.REMINDER_SNOOZE"
    }
}

/** Boot, app update, clock and time-zone changes, exact-alarm permission changes: re-arm the alarm. */
class ReminderSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async(context) { ReminderAlarms.processDue(context) }
}
