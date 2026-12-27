package com.cahangir.launcher.core.system

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.FrameMetrics
import android.view.Window
import java.util.Locale

/**
 * How smooth the home screen is and how much memory it takes, measured on the phone itself while it is used, so a feeling
 * ("not smooth") can be read as numbers and sent. Android tells after every frame how long it took; this counts them by
 * the place they were drawn in. Counting costs one short message to a background thread per frame, nothing at rest (no
 * frames are drawn then), and only sums are kept: nothing is written to disk or sent anywhere by itself.
 */
object FrameMeter {
    /** Where the user is ("home", "apps") and what moves ("dial", "letters", "turn"); set by the pages. */
    @Volatile var place: String = "home"
    @Volatile var act: String = ""

    class Sum {
        var frames = 0; internal set
        /** Frames that came later than the display wanted them. */
        var late = 0; internal set
        var totalMs = 0.0; internal set
        var worstMs = 0f; internal set
        /** Frames by length in whole milliseconds, the last one for everything longer. */
        private val length = IntArray(65)

        internal fun add(ms: Float, isLate: Boolean) {
            frames++; if (isLate) late++
            totalMs += ms; if (ms > worstMs) worstMs = ms
            length[ms.toInt().coerceIn(0, length.size - 1)]++
        }

        internal fun add(o: Sum) {
            frames += o.frames; late += o.late; totalMs += o.totalMs; worstMs = maxOf(worstMs, o.worstMs)
            for (i in length.indices) length[i] += o.length[i]
        }

        val latePercent: Float get() = if (frames == 0) 0f else late * 100f / frames

        /** [part] of all frames (0..1) were not longer than this many milliseconds. */
        fun within(part: Float): Int {
            val goal = frames * part
            var n = 0
            for (i in length.indices) { n += length[i]; if (n >= goal) return i + 1 }
            return length.size
        }
    }

    private val sums = LinkedHashMap<String, Sum>()
    private var since = System.nanoTime()
    private var thread: HandlerThread? = null

    private val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
        // The first frame of a window builds everything; it belongs to opening, not to moving.
        if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
        val took = m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6f
        val had = if (Build.VERSION.SDK_INT >= 31) m.getMetric(FrameMetrics.DEADLINE) / 1e6f else 16.7f
        record(if (act.isEmpty()) place else "$place, $act", took, took > had)
    }

    internal fun record(where: String, ms: Float, late: Boolean) = synchronized(sums) { sums.getOrPut(where) { Sum() }.add(ms, late) }

    /** While [activity] is in front. */
    fun start(activity: Activity) {
        val t = thread ?: HandlerThread("cahangir-frames", Process.THREAD_PRIORITY_BACKGROUND).also { it.start(); thread = it }
        runCatching { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(t.looper)) }
    }

    fun stop(activity: Activity) { runCatching { activity.window.removeOnFrameMetricsAvailableListener(listener) } }

    fun reset() { synchronized(sums) { sums.clear(); since = System.nanoTime() }; UseLog.reset() }

    class Memory(val total: Int, val java: Int, val native: Int, val graphics: Int, val code: Int)

    /** Megabytes in use by the launcher now, as Android counts them. Takes some tens of milliseconds: not on the main thread. */
    fun memory(): Memory {
        val i = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        fun mb(k: String) = (i.getMemoryStat(k)?.toIntOrNull() ?: 0) / 1024
        return Memory(mb("summary.total-pss"), mb("summary.java-heap"), mb("summary.native-heap"), mb("summary.graphics"), mb("summary.code"))
    }

    class Reading(val memory: Memory, val all: Sum, val places: List<Pair<String, Sum>>, val minutes: Int)

    fun read(): Reading {
        val m = memory()
        return synchronized(sums) {
            val all = Sum()
            val copy = sums.map { (k, v) -> all.add(v); k to Sum().also { it.add(v) } }.sortedByDescending { it.second.frames }
            Reading(m, all, copy, ((System.nanoTime() - since) / 60_000_000_000L).toInt())
        }
    }

    /** Everything as text to copy and send: numbers, the phone's model and this build, nothing of the user's. */
    fun report(context: Context, r: Reading): String = buildString {
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
        val hz = runCatching { context.getSystemService(android.hardware.display.DisplayManager::class.java)!!.getDisplay(0).refreshRate }.getOrDefault(0f)
        appendLine("Cahangir $version, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${hz.toInt()} Hz")
        appendLine("Memory ${r.memory.total} MB (java ${r.memory.java}, native ${r.memory.native}, graphics ${r.memory.graphics}, code ${r.memory.code})")
        MemoryProbe.report().takeIf { it.isNotEmpty() }?.let(::appendLine)
        appendLine(UseLog.report(context))
        appendLine("Frames in ${r.minutes} min: ${line(r.all)}")
        r.places.take(14).forEach { (k, s) -> appendLine("- $k: ${line(s)}") }
        // One from before this version was put on the phone is about code that is no longer there.
        val since = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        CrashGuard.lastError(context)?.takeIf { CrashGuard.lastErrorAt(context) > since }?.let { e -> appendLine("Last stop ${java.text.SimpleDateFormat("d MMM HH:mm", Locale.US).format(java.util.Date(CrashGuard.lastErrorAt(context)))}: ${e.lineSequence().take(3).joinToString(" ") { it.trim() }.take(400)}") }
    }.trim()

    private fun line(s: Sum) = String.format(Locale.US, "%d, late %.1f%%, half under %d ms, 95%% under %d ms, worst %d ms", s.frames, s.latePercent, s.within(0.5f), s.within(0.95f), s.worstMs.toInt())
}
