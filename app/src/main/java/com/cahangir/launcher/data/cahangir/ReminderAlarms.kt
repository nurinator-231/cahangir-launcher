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
import com.cahangir.launcher.core.cahangir.AlarmPolicy
import com.cahangir.launcher.core.cahangir.AlertKinds
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.core.cahangir.ReminderRules
import com.cahangir.launcher.core.cahangir.ReminderStyle
import com.cahangir.launcher.core.cahangir.SpokenAlert
import com.cahangir.launcher.core.cahangir.jsonObjectOf
import com.cahangir.launcher.core.cahangir.str
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * One AlarmManager alarm for the earliest reminder THIS phone alerts for: notify_devices contains its id, or the
 * reminder is unassigned and the deprecated assistant app is gone ([LegacyApp]).
 * When it fires, each due reminder either RINGS (AlarmService, until Stop/Snooze/Done) or is NOTIFIED,
 * said once by Cahangir ([VoiceAlerts]), per [AlarmPolicy] (its own sound, else its kind's, see [AlertKinds]).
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

    /** Must be called off the main thread (reads the database). Also re-arms the calendar-item alerts ([ItemAlarms]). */
    fun reschedule(context: Context) {
        rescheduleReminders(context)
        try { ItemAlarms.reschedule(context) } catch (e: Exception) { ItemAlarms.log(e) }
        FocusAlarms.refreshSoon(context)
    }

    private fun rescheduleReminders(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        if (repo.isAuthLost()) { am.cancel(firePending(context)); return }
        val now = System.currentTimeMillis()
        val rows = repo.reminderRows()
        val adopt = LegacyApp.adoptsUnassigned(context)
        // A ringing alarm whose reminder was completed, deleted or moved to another device stops ringing.
        val activeHere = rows.filter { ReminderRules.isActive(it.data) && ReminderRules.notifiesHere(it.data, repo.deviceId, adopt) }.map { it.id }.toSet()
        AlarmService.retainActive(context, activeHere)
        AlarmPrefs.get(context).pruneStyles(rows.map { it.id }.toSet())
        val next = ReminderRules.nextTriggerWithRow(rows.map { ReminderRules.Candidate(it.data, it.firedAt, it.id) }, repo.deviceId, now, adopt)
        if (next == null) { am.cancel(firePending(context)); return }
        val (trigger, candidate) = next
        val rings = present(context, candidate.id, candidate.row.str("text").orEmpty(), trigger, missed = false) == AlarmPolicy.Presentation.RING
        try {
            when {
                AlarmPolicy.useAlarmClock(rings, canExact(context)) ->
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, alarmScreenPending(context)), firePending(context))
                canExact(context) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, firePending(context))
                else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, firePending(context))
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, firePending(context))
        }
    }

    /** The sound of a reminder: its own choice, else what its kind has (a reminder to wake up rings, the rest are said). */
    fun styleOf(context: Context, id: String, text: String): ReminderStyle {
        val own = AlarmPrefs.get(context).style(id)
        if (own != ReminderStyle.DEFAULT) return own
        val kind = AlertKinds.of(ItemAlerts.Kind.REMINDER, text)
        val rule = ItemAlertPrefs.get(context).defaults.value[kind] ?: ItemAlerts.DEFAULTS.getValue(kind)
        return ItemAlerts.withKindStyle(rule, rule, kind).style
    }

    private fun present(context: Context, id: String, text: String, at: Long, missed: Boolean) =
        AlarmPolicy.present(styleOf(context, id, text), AlarmPrefs.get(context).settings.value, minuteOfDay(at), missed)

    private fun minuteOfDay(ms: Long): Int = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

    /** Shown by the system for the next alarm (status bar / lock screen); opens the Tasks page via the launcher. */
    private fun alarmScreenPending(context: Context) = PendingIntent.getActivity(
        context, 2, Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
    )

    fun cancelAll(context: Context) {
        AlarmService.stopAll(context)
        context.getSystemService(AlarmManager::class.java).cancel(firePending(context))
        ItemAlarms.cancel(context)
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    /** Fires every due reminder this phone owns, advances repeating ones, then re-arms. Off the main thread. */
    fun processDue(context: Context) {
        val repo = (context.applicationContext as CahangirApplication).container.cahangir
        if (repo.isAuthLost()) return
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        var changed = false
        val adopt = LegacyApp.adoptsUnassigned(context)
        val say = ArrayList<String>()
        for (row in repo.reminderRows()) {
            if (!ReminderRules.notifiesHere(row.data, repo.deviceId, adopt) || !ReminderRules.isDue(row.data, row.firedAt, now)) continue
            val action = ReminderRules.decide(row.data, now, zone)
            if (action.notify) {
                val text = row.data.str("text") ?: ""
                when (present(context, row.id, text, now, action.missed)) {
                    // Ringing needs a foreground service; if Android refuses (no exact-alarm access), fall back to a notification.
                    AlarmPolicy.Presentation.RING -> if (!AlarmService.ring(context, row.id, text)) postNotification(context, row.id, text, missed = false)
                    AlarmPolicy.Presentation.SPEAK -> {
                        say += SpokenAlert.sentence(AlertKinds.of(ItemAlerts.Kind.REMINDER, text), text, "", 0)
                        postNotification(context, row.id, text, missed = false, Tone.SPOKEN)
                    }
                    AlarmPolicy.Presentation.QUIET -> postNotification(context, row.id, text, action.missed, if (action.missed) Tone.LOUD else Tone.SILENT)
                }
            }
            if (action.nextDue != null) {
                repo.store.saveLocal("reminders", row.id, jsonObjectOf("due" to action.nextDue, "snooze" to null))
                repo.store.setFiredAt("reminders", row.id, null)
                changed = true
            } else {
                repo.store.setFiredAt("reminders", row.id, now)
            }
        }
        VoiceAlerts.say(context, say)
        reschedule(context)
        repo.refreshFromDisk()
        if (changed && repo.connection.value is Connection.Paired) SyncScheduler.requestSoon(context)
    }

    /**
     * How a notification arrives. LOUD: with the phone's notification sound (missed ones, an alarm that could not ring).
     * SPOKEN: it drops in without a sound, because Cahangir says it, and stays in the shade until the user clears it.
     * SILENT: only in the shade.
     */
    enum class Tone(val channel: String) { LOUD(CHANNEL), SPOKEN("cahangir_spoken"), SILENT("cahangir_silent") }

    private fun ensureChannel(context: Context, nm: NotificationManager, tone: Tone) {
        if (nm.getNotificationChannel(tone.channel) != null) return
        nm.createNotificationChannel(when (tone) {
            Tone.LOUD -> NotificationChannel(tone.channel, context.getString(R.string.reminders_channel), NotificationManager.IMPORTANCE_HIGH)
            Tone.SPOKEN -> NotificationChannel(tone.channel, context.getString(R.string.spoken_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply { setSound(null, null); enableVibration(false) }
            Tone.SILENT -> NotificationChannel(tone.channel, context.getString(R.string.silent_channel), NotificationManager.IMPORTANCE_LOW)
        })
        nm.deleteNotificationChannel("lesson_start") // lessons had a channel of their own before 2026-12-26
    }

    fun postNotification(context: Context, id: String, text: String, missed: Boolean, tone: Tone = Tone.LOUD) {
        if (!notificationsAllowed(context)) { Log.w(TAG, "Reminder due but notifications are blocked"); return }
        val nm = context.getSystemService(NotificationManager::class.java)
        ensureChannel(context, nm, tone)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        fun action(kind: String, req: Int) = PendingIntent.getBroadcast(context, req,
            Intent(context, ReminderActionReceiver::class.java).setAction(kind).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(context, tone.channel)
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
        // A calendar-item alert ("alert:…") has no reminder behind it: Done only dismisses, Snooze rings again later.
        if (com.cahangir.launcher.core.cahangir.ItemAlerts.isAlertKey(id)) return async(context) {
            when (intent.action) {
                DONE -> ItemAlarms.done(context, id)
                SNOOZE -> ItemAlarms.snooze(context, id, AlarmPrefs.get(context).settings.value.snoozeMinutes, null)
            }
            context.getSystemService(NotificationManager::class.java).cancel(id.hashCode())
        }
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
    override fun onReceive(context: Context, intent: Intent) = async(context) {
        // Nothing can still be ringing after a reboot: alarms that were ringing become "missed" notifications.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) AlarmService.recoverAfterBoot(context)
        ReminderAlarms.processDue(context)
        // Batched notifications: the next delivery after a reboot or a clock change.
        runCatching { com.cahangir.launcher.core.system.BatchDelivery.schedule(context) }
    }
}
