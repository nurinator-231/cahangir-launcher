package com.cahangir.launcher.data.cahangir

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.core.cahangir.FocusMarks
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Starts Focus when a marked calendar item begins ([FocusMarks]) and lets it run until the item is over. One alarm for the
 * next one, set again on every change of the data, after a restart and when the clock changes (with the other alarms, see
 * [ReminderAlarms.reschedule]). The session itself is the ordinary one: the user's list of apps, the lock and the
 * emergency exit are what they are on Focus, and the end needs no alarm.
 */
object FocusAlarms {
    private const val TAG = "CahangirFocusAlarms"
    private const val HORIZON_MS = 8 * 86_400_000L

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, 5, Intent(context, FocusStartReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Begins what is due and arms the next one. Off the main thread. */
    suspend fun refresh(context: Context) {
        val app = context.applicationContext as CahangirApplication
        val prefs = ItemAlertPrefs.get(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val marked = prefs.overrides.value.filterValues { it.focus }.keys
        if (marked.isEmpty()) { am.cancel(pending(context)); return }
        val (events, blocks, tasks) = app.container.cahangir.alertSources()
        val spans = FocusMarks.spans(events, blocks, tasks, marked, now, now + HORIZON_MS, ZoneId.systemDefault())
        val due = FocusMarks.due(spans, prefs.fired(now).keys, now)
        if (due.isNotEmpty()) {
            val lock = app.container.guard.settings.value.let { it.lockFocus && it.enabled }
            val until = due.maxOf { it.end }
            prefs.markFired(due.map { it.key }, now)
            app.container.preferences.updateFocus { it.startedUntil(now, until, lock) }
            Log.i(TAG, "focus until $until for ${due.size} item(s)")
        }
        val next = FocusMarks.next(spans, now)
        if (next == null) { am.cancel(pending(context)); return }
        try {
            if (ReminderAlarms.canExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending(context))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending(context))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending(context))
        }
    }

    /** From places that cannot wait. */
    fun refreshSoon(context: Context) {
        val app = context.applicationContext as CahangirApplication
        app.container.appScopeForJobs.launch { runCatching { refresh(app) }.onFailure { Log.w(TAG, "not refreshed", it) } }
    }
}

class FocusStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        (context.applicationContext as CahangirApplication).container.appScopeForJobs.launch {
            try { FocusAlarms.refresh(context) } catch (e: Exception) { Log.w("CahangirFocusAlarms", "not started", e) } finally { pending.finish() }
        }
    }
}
