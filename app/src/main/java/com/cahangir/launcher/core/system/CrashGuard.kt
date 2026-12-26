package com.cahangir.launcher.core.system

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * A launcher that crashes at every start leaves the phone without a home screen. The times of the last crashes are
 * kept, and after two close together the next start shows a plain list of apps (ui/SafeHome.kt) instead of home.
 */
object CrashGuard {
    private const val FILE = "crashes.txt"
    private const val LAST = "last_crash.txt"
    const val WINDOW_MS = 2 * 60_000L

    fun install(context: Context) {
        val dir = context.applicationContext.filesDir
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val f = File(dir, FILE)
                f.writeText((times(f) + System.currentTimeMillis()).takeLast(3).joinToString("\n"))
                val text = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                File(dir, LAST).writeText(text.take(12_000))
            }
            before?.uncaughtException(thread, error)
        }
    }

    fun tripped(context: Context, now: Long = System.currentTimeMillis()): Boolean = tripped(times(File(context.filesDir, FILE)), now)

    /** Two crashes within [WINDOW_MS] of each other, the last one not longer ago than that. Pure, unit-tested. */
    internal fun tripped(times: List<Long>, now: Long): Boolean {
        val (a, b) = times.takeLast(2).takeIf { it.size == 2 } ?: return false
        return b - a in 0..WINDOW_MS && now - b in 0..WINDOW_MS
    }

    fun clear(context: Context) { runCatching { File(context.filesDir, FILE).delete() } }

    /** What went wrong the last time (no user data: only the error and where it happened). */
    fun lastError(context: Context): String? = runCatching { File(context.filesDir, LAST).readText() }.getOrNull()

    private fun times(f: File): List<Long> = runCatching { f.readLines().mapNotNull { it.trim().toLongOrNull() } }.getOrDefault(emptyList())
}
