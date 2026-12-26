package com.cahangir.launcher.core.system

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * A launcher that crashes at every start leaves the phone without a home screen. The times of the last crashes are
 * kept, and after two close together the next start shows a plain list of apps (ui/SafeHome.kt) instead of home. Only
 * crashes right after a start count: one that a button on some page causes is not home's fault (user, 2026-12-26), unless
 * it goes on again and again.
 */
object CrashGuard {
    private const val FILE = "crashes.txt"
    private const val LAST = "last_crash.txt"
    const val WINDOW_MS = 2 * 60_000L
    /** A crash this soon after the process began is one of starting. */
    const val START_MS = 12_000L
    private const val LATER = 'x'

    fun install(context: Context) {
        val dir = context.applicationContext.filesDir
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val f = File(dir, FILE)
                val age = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()
                f.writeText((read(f) + Crash(System.currentTimeMillis(), age < START_MS)).takeLast(6).joinToString("\n") { "${it.at}${if (it.starting) "" else LATER}" })
                val text = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                File(dir, LAST).writeText(text.take(12_000))
            }
            before?.uncaughtException(thread, error)
        }
    }

    internal class Crash(val at: Long, val starting: Boolean)

    fun tripped(context: Context, now: Long = System.currentTimeMillis()): Boolean = tripped(read(File(context.filesDir, FILE)), now)

    /** Two crashes at the start, or four of any kind, within [WINDOW_MS], the last not longer ago than that. Pure, unit-tested. */
    internal fun tripped(crashes: List<Crash>, now: Long): Boolean {
        fun close(list: List<Crash>, n: Int): Boolean {
            val l = list.takeLast(n).takeIf { it.size == n } ?: return false
            return l.last().at - l.first().at in 0..WINDOW_MS && now - l.last().at in 0..WINDOW_MS
        }
        return close(crashes.filter { it.starting }, 2) || close(crashes, 4)
    }

    fun clear(context: Context) { runCatching { File(context.filesDir, FILE).delete() } }

    /** What went wrong the last time (no user data: only the error and where it happened). */
    fun lastError(context: Context): String? = runCatching { File(context.filesDir, LAST).readText() }.getOrNull()

    /** When that was (0 = never). */
    fun lastErrorAt(context: Context): Long = runCatching { File(context.filesDir, LAST).lastModified() }.getOrDefault(0L)

    private fun read(f: File): List<Crash> = runCatching {
        f.readLines().mapNotNull { l -> val t = l.trim(); t.trimEnd(LATER).toLongOrNull()?.let { Crash(it, !t.endsWith(LATER)) } }
    }.getOrDefault(emptyList())
}
