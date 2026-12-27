package com.cahangir.launcher.core.system

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the launcher costs, counted on the phone itself: how long home was in front (and how much of that nobody touched
 * it), the processor time it took there and behind other apps, the current the phone drew meanwhile, how often Android
 * made it anew and why the process had ended, and how often it asked the network. Sums only, kept on this phone; it is
 * read when home comes and goes and never in between.
 */
object UseLog {
    /** Longer than this without a touch counts as "nobody is using it". */
    private const val STILL_MS = 60_000L

    enum class What { STARTS, SCREENS, VISITS, FRONT_MS, LONGEST_MS, STILL_MS, CPU_FRONT_MS, CPU_BEHIND_MS, MIC_MS, DRAWN_UAH, DRAWN_MS, PLANS, SERVER, SYNCS, NOTES }

    private val sums = LongArray(What.entries.size)
    private var since = 0L
    private var prefs: SharedPreferences? = null
    private var battery: BatteryManager? = null
    private var frontAt = 0L
    private var touchAt = 0L
    private var cpuMark = 0L
    private var chargeAt = Long.MIN_VALUE
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    fun processStarted(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val p = app.getSharedPreferences("use_log", Context.MODE_PRIVATE)
            battery = app.getSystemService(BatteryManager::class.java)
            synchronized(sums) {
                prefs = p
                since = p.getLong("since", 0L).takeIf { it > 0 } ?: System.currentTimeMillis()
                What.entries.forEach { sums[it.ordinal] += p.getLong(it.name, 0L) }
            }
        }
        add(What.STARTS)
    }

    fun add(what: What, n: Long = 1) = synchronized(sums) { sums[what.ordinal] += n }
    operator fun get(what: What): Long = synchronized(sums) { sums[what.ordinal] }

    /** Home came to the front. */
    fun front() {
        val now = SystemClock.elapsedRealtime()
        val cpu = Process.getElapsedCpuTime()
        add(What.VISITS)
        add(What.CPU_BEHIND_MS, cpu - cpuMark)
        cpuMark = cpu; frontAt = now; touchAt = now
        scope.launch { chargeAt = charge() }
    }

    fun touched() {
        if (frontAt == 0L) return
        val now = SystemClock.elapsedRealtime()
        if (now - touchAt > STILL_MS) add(What.STILL_MS, now - touchAt)
        touchAt = now
    }

    /** Home went behind another app or the screen went off. */
    fun behind() {
        if (frontAt == 0L) return
        touched()
        val stay = SystemClock.elapsedRealtime() - frontAt
        val cpu = Process.getElapsedCpuTime()
        frontAt = 0L
        synchronized(sums) {
            sums[What.FRONT_MS.ordinal] += stay
            sums[What.LONGEST_MS.ordinal] = maxOf(sums[What.LONGEST_MS.ordinal], stay)
            sums[What.CPU_FRONT_MS.ordinal] += cpu - cpuMark
        }
        cpuMark = cpu
        scope.launch {
            val before = chargeAt
            val now = charge()
            chargeAt = Long.MIN_VALUE
            // The phone counts its charge in steps, so single visits say little; many of them together do.
            if (before != Long.MIN_VALUE && now != Long.MIN_VALUE && now <= before) { add(What.DRAWN_UAH, before - now); add(What.DRAWN_MS, stay) }
            save()
        }
    }

    /** What is left in the battery in microampere-hours; MIN_VALUE while it charges or where the phone doesn't say. */
    private fun charge(): Long {
        val b = battery ?: return Long.MIN_VALUE
        return runCatching { if (b.isCharging) Long.MIN_VALUE else b.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 } ?: Long.MIN_VALUE }.getOrDefault(Long.MIN_VALUE)
    }

    private fun save() {
        val e = prefs?.edit() ?: return
        synchronized(sums) { What.entries.forEach { e.putLong(it.name, sums[it.ordinal]) }; e.putLong("since", since) }
        e.apply()
    }

    fun reset() { synchronized(sums) { sums.fill(0); since = System.currentTimeMillis() }; cpuMark = Process.getElapsedCpuTime(); save() }

    /** The average current while home was in front, in mA; 0 = not known yet. */
    val currentInFront: Int get() = this[What.DRAWN_MS].let { ms -> if (ms < 10 * 60_000L) 0 else (this[What.DRAWN_UAH] * 3_600L / ms).toInt() }

    fun time(ms: Long): String = when {
        ms < 60_000 -> String.format(Locale.US, "%.1f s", ms / 1000f)
        ms < 3_600_000 -> "${ms / 60_000} min"
        else -> "${ms / 3_600_000} h ${ms / 60_000 % 60} min"
    }

    fun report(context: Context): String = buildString {
        val f = SimpleDateFormat("d MMM HH:mm", Locale.US)
        appendLine("Since ${f.format(Date(since))}: in front ${time(this@UseLog[What.FRONT_MS])} in ${this@UseLog[What.VISITS]} visits, longest ${time(this@UseLog[What.LONGEST_MS])}, untouched ${time(this@UseLog[What.STILL_MS])}")
        appendLine("Processor: in front ${time(this@UseLog[What.CPU_FRONT_MS])}, behind other apps ${time(this@UseLog[What.CPU_BEHIND_MS])}; microphone ${time(this@UseLog[What.MIC_MS])}" + (currentInFront.takeIf { it > 0 }?.let { "; the phone drew $it mA with home in front" } ?: ""))
        appendLine("Plan counted ${this@UseLog[What.PLANS]}×, server asked ${this@UseLog[What.SERVER]}×, sync ${this@UseLog[What.SYNCS]}×, notifications ${this@UseLog[What.NOTES]}")
        appendLine("Started ${this@UseLog[What.STARTS]}×, screen made ${this@UseLog[What.SCREENS]}×" + ends(context).takeIf { it.isNotEmpty() }?.let { "; last ends: ${it.joinToString(", ")}" }.orEmpty())
    }.trim()

    /** Why Android ended the launcher's process the last times. */
    private fun ends(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val f = SimpleDateFormat("d MMM HH:mm", Locale.US)
        return runCatching {
            context.getSystemService(ActivityManager::class.java)?.getHistoricalProcessExitReasons(null, 0, 5)?.map { "${f.format(Date(it.timestamp))} ${reason(it.reason)}" } ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun reason(r: Int): String = when (r) {
        1 -> "ended itself"; 2 -> "signal"; 3 -> "low memory"; 4 -> "crash"; 5 -> "native crash"; 6 -> "not responding"; 7 -> "failed to start"
        8 -> "permission changed"; 9 -> "too much use"; 10 -> "asked by the user"; 11 -> "user stopped"; 12 -> "part of it ended"; 13 -> "other"
        14 -> "freezer"; 15 -> "app state changed"; 16 -> "app updated"; else -> "reason $r"
    }
}
