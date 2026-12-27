package com.cahangir.launcher.core.system

import java.io.File
import java.util.Locale

/**
 * What the launcher's memory consists of, read from the process's own files, so a number from the phone says what to look
 * at. Reading takes a few tens of milliseconds: never on the main thread, and only when somebody asks or a while after
 * the launcher came to the front or went behind another app.
 */
object MemoryProbe {
    /** Memory with home in front and behind another app, as last measured; 0 = not yet. */
    @Volatile var atHome = 0; private set
    @Volatile var away = 0; private set

    @Volatile private var usedAfter = 0L

    /**
     * Gives back what is no longer used: pages that were put together and left, their pictures and texts. Android does
     * this by itself only when the launcher's share is full, so between two such moments tens of megabytes of leftovers
     * stay. Called while nothing moves; it runs beside the screen's own work and only when enough has gathered.
     */
    fun tidy(always: Boolean = false) {
        val r = Runtime.getRuntime()
        if (!always && r.totalMemory() - r.freeMemory() - usedAfter < 12 * 1_048_576L) return
        r.gc()
        usedAfter = r.totalMemory() - r.freeMemory()
    }

    private const val EVERY_MS = 6 * 3_600_000L
    @Volatile private var homeAt = 0L
    @Volatile private var awayAt = 0L

    /** Not measured for some hours. */
    fun due(home: Boolean): Boolean = (if (home) homeAt else awayAt).let { it == 0L || android.os.SystemClock.elapsedRealtime() - it > EVERY_MS }

    fun note(home: Boolean) {
        if (home) homeAt = android.os.SystemClock.elapsedRealtime() else awayAt = android.os.SystemClock.elapsedRealtime()
        val mb = FrameMeter.memory().total; if (home) atHome = mb else away = mb }

    /** Kilobytes by kind, the largest first. */
    fun parts(lines: Sequence<String>): List<Pair<String, Int>> {
        val sum = HashMap<String, Int>()
        var kind = "other"
        for (l in lines) {
            val c = l.firstOrNull() ?: continue
            if (c in '0'..'9' || c in 'a'..'f') { kind = kindOf(l.substringAfter(':').trim().split(' ', limit = 3).getOrElse(2) { "" }.trim()); continue }
            if (l.startsWith("Pss:") || l.startsWith("SwapPss:")) {
                val kb = l.filter { it.isDigit() }.toIntOrNull() ?: 0
                if (kb > 0) sum[kind] = (sum[kind] ?: 0) + kb
            }
        }
        return sum.entries.map { it.key to it.value }.sortedByDescending { it.second }
    }

    private fun kindOf(name: String): String = when {
        "dalvik-main" in name || "dalvik-large" in name || "dalvik-free" in name -> "java objects"
        "dalvik-zygote" in name || "dalvik-non moving" in name || name.endsWith(".art]") || name.endsWith(".art") -> "java from Android"
        "dalvik" in name || "jit-cache" in name -> "java runtime"
        "scudo" in name || "malloc" in name || "GWP" in name || name == "[heap]" -> "native"
        "kgsl" in name || "mali" in name -> "graphics driver"
        "dmabuf" in name || "dma_heap" in name || "gralloc" in name -> "picture buffers"
        name.endsWith(".so") || ".so " in name -> "libraries"
        name.endsWith(".ttf") || name.endsWith(".otf") || name.endsWith(".ttc") -> "fonts"
        name.endsWith(".apk") || name.endsWith(".jar") || ".dex" in name || name.endsWith(".oat") || name.endsWith(".odex") || name.endsWith(".vdex") -> "app code"
        "stack" in name -> "stacks"
        else -> "other"
    }

    /** Sizes in bytes of the picture buffers this process holds (window frames, pictures the display reads itself). */
    private fun buffers(): List<Long> = runCatching {
        File("/proc/self/fdinfo").listFiles().orEmpty().mapNotNull { f ->
            runCatching {
                val t = f.readText()
                if ("exp_name" !in t) null else Regex("size:\\s+(\\d+)").find(t)?.groupValues?.get(1)?.toLongOrNull()
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    /** Two or three lines for the copied report; empty where Android doesn't let them be read. */
    fun report(): String = buildString {
        if (atHome > 0 || away > 0) appendLine("Home in front $atHome MB, behind another app $away MB")
        runCatching { File("/proc/self/smaps").bufferedReader().useLines { parts(it) } }.getOrNull()?.filter { it.second >= 512 }?.let { p ->
            appendLine("Parts: " + p.joinToString(", ") { (k, kb) -> "$k ${mb(kb / 1024f)}" })
        }
        appendLine("Native in use ${mb(android.os.Debug.getNativeHeapAllocatedSize() / 1_048_576f)} of ${mb(android.os.Debug.getNativeHeapSize() / 1_048_576f)}")
        val b = buffers()
        if (b.isNotEmpty()) appendLine("Buffers: " + b.groupBy { (it / 104_858L) }.toSortedMap(reverseOrder()).entries.take(6).joinToString(", ") { (_, l) -> "${l.size} × ${mb(l[0] / 1_048_576f)}" })
    }.trim()

    private fun mb(v: Float) = String.format(Locale.US, if (v < 10f) "%.1f MB" else "%.0f MB", v)
}
