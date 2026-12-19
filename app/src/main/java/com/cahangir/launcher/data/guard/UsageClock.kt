package com.cahangir.launcher.data.guard

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import com.cahangir.launcher.core.guard.GuardRules
import java.time.ZoneId

/**
 * Today's time in apps, from Android's own usage events (needs "Usage access", which the user turns on in Android's
 * settings). Read on the phone only; nothing is stored or sent.
 */
object UsageClock {
    fun hasAccess(context: Context): Boolean = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Foreground time today of each of [pkgs], in milliseconds. Empty without Usage access. */
    fun usedToday(context: Context, pkgs: Set<String>, now: Long = System.currentTimeMillis()): Map<String, Long> {
        if (pkgs.isEmpty() || !hasAccess(context)) return emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val dayStart = GuardRules.startOfDay(now, ZoneId.systemDefault())
        val events = ArrayList<GuardRules.UsageEvent>()
        runCatching {
            val q = usm.queryEvents(dayStart, now)
            val e = UsageEvents.Event()
            while (q.hasNextEvent()) {
                q.getNextEvent(e)
                val kind = when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> GuardRules.Kind.RESUMED
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> GuardRules.Kind.PAUSED
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> GuardRules.Kind.SCREEN_OFF
                    else -> null
                } ?: continue
                if (kind != GuardRules.Kind.SCREEN_OFF && e.packageName !in pkgs) continue
                events += GuardRules.UsageEvent(e.packageName ?: "", kind, e.timeStamp)
            }
        }
        return pkgs.associateWith { GuardRules.foregroundMillis(events, it, dayStart, now) }
    }

    /** Apps that came to the front today: (package, time), oldest first. Empty without Usage access. */
    fun openedToday(context: Context, now: Long = System.currentTimeMillis()): List<Pair<String, Long>> {
        if (!hasAccess(context)) return emptyList()
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val out = ArrayList<Pair<String, Long>>()
        runCatching {
            val q = usm.queryEvents(GuardRules.startOfDay(now, ZoneId.systemDefault()), now)
            val e = UsageEvents.Event()
            while (q.hasNextEvent()) {
                q.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) e.packageName?.let { out += it to e.timeStamp }
            }
        }
        return out
    }

    fun usedToday(context: Context, pkg: String, now: Long = System.currentTimeMillis()): Long = usedToday(context, setOf(pkg), now)[pkg] ?: 0L

    /** Android's Usage access page (for this app where the phone has one). */
    fun openSettings(context: Context) {
        val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val list = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(own) }.recoverCatching { context.startActivity(list) }
    }
}
