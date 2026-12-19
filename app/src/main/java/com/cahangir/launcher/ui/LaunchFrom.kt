package com.cahangir.launcher.ui

import android.app.ActivityOptions
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import kotlin.math.roundToInt

/**
 * Where a launch started: the pressed icon's rectangle on the screen ([bounds], handed to the app as its source bounds)
 * and the opening animation that grows the app out of that icon ([options]), as Launcher3 / One UI Home do.
 *
 * The animation is a custom window animation that scales the app up from the icon's place ([LaunchAnims]); the
 * clip-reveal transition Launcher3 uses without system permission is only a fallback (One UI 8 ignores it).
 * The Bundle holds only numbers and resource ids, never the View.
 */
class LaunchFrom(val bounds: Rect, val options: Bundle?)

/**
 * Same as [launchFrom], for a launch over the launcher's own card ([LaunchCard]): the app only fades in, because the
 * card already grew out of the icon.
 */
internal fun launchOverCard(view: View, coords: LayoutCoordinates?): LaunchFrom? {
    val base = launchFrom(view, coords) ?: return null
    val fade = runCatching {
        ActivityOptions.makeCustomAnimation(view.context, com.cahangir.launcher.R.anim.launch_fade_in, LaunchAnims.HOLD).toBundle()
    }.getOrNull()
    return LaunchFrom(base.bounds, fade ?: base.options)
}

/** The icon at [coords] inside [view] (the Compose root it is drawn in), or null when it is not on screen. */
internal fun launchFrom(view: View, coords: LayoutCoordinates?): LaunchFrom? {
    val c = coords?.takeIf { it.isAttached } ?: return null
    val r = runCatching { c.boundsInRoot() }.getOrNull() ?: return null
    if (r.isEmpty) return null
    val left = r.left.roundToInt()
    val top = r.top.roundToInt()
    val width = r.width.roundToInt()
    val height = r.height.roundToInt()
    val onScreen = IntArray(2).also(view::getLocationOnScreen)
    val bounds = Rect(onScreen[0] + left, onScreen[1] + top, onScreen[0] + left + width, onScreen[1] + top + height)
    val screen = view.resources.displayMetrics
    val fx = bounds.exactCenterX() / screen.widthPixels.coerceAtLeast(1)
    val fy = bounds.exactCenterY() / screen.heightPixels.coerceAtLeast(1)
    // The app grows out of the icon (custom window animation picked for the icon's place); the clip reveal is only a
    // fallback, since One UI 8 ignores it.
    val options = runCatching {
        ActivityOptions.makeCustomAnimation(view.context, LaunchAnims.nearest(fx, fy), LaunchAnims.HOLD).toBundle()
    }.recoverCatching { ActivityOptions.makeClipRevealAnimation(view, left, top, width, height).toBundle() }.getOrNull()
    return LaunchFrom(bounds, options)
}

/**
 * Measures the launcher's own share of opening and switching apps, in logcat under the tag `CahangirLaunch` AND in a
 * text file the user can send without a computer: Downloads/cahangir-suret-qeydi.txt (last [MAX_LINES] lines, rewritten
 * each time the launcher goes to the background).
 *
 * - finger up → open request, onPause time (Android resumes the opened app only after the launcher has paused);
 * - back home: home intent → resume → first frame, how late each touch reached the launcher;
 * - a watchdog for [WATCH_MS] after every return home: whenever the main thread does not answer for more than
 *   [STALL_MS], it records for how long and WHERE it was (the main thread's stack at that moment), so the slow code
 *   is named in the file. Class names are readable in the fast build (-dontobfuscate).
 * The file holds times, app package names and stack frames of this launcher only; nothing else of the phone.
 */
object LaunchTrace {
    private const val TAG = "CahangirLaunch"
    private const val BUILD = "instant-app-launch"
    private const val FILE = "cahangir-suret-qeydi.txt"
    /**
     * Measuring is over (Dec 19): the file in Downloads and the main-thread watchdog are off, only logcat lines stay.
     * Turn on again to measure a new slowness.
     */
    private const val RECORD = false
    private const val MAX_LINES = 400
    private const val STALL_MS = 60L
    private const val WATCH_MS = 3_000L

    @Volatile private var downAt = 0L
    @Volatile private var upAt = 0L
    @Volatile private var requestedAt = 0L
    @Volatile private var homeIntentAt = 0L
    @Volatile private var resumedAt = 0L
    @Volatile private var watchUntil = 0L
    @Volatile private var watching = false

    private val lines = ArrayDeque<String>()
    private val clock = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "cahangir-trace").apply { isDaemon = true } }

    private fun log(message: String) {
        Log.i(TAG, message)
        synchronized(lines) {
            lines.addLast(clock.format(java.util.Date()) + "  " + message)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
    }

    /** onCreate: [fresh] = no saved state (a new launcher activity; on a return home this means it had been closed). */
    fun created(fresh: Boolean) = log("--- launcher created (${if (fresh) "new" else "restored"}), $BUILD")

    /** Event times ([android.os.SystemClock.uptimeMillis] base), straight from the touch events. */
    fun down(uptimeMillis: Long) {
        downAt = uptimeMillis; upAt = 0L
        val late = SystemClock.uptimeMillis() - uptimeMillis
        val back = resumedAt
        val since = if (back > 0L) uptimeMillis - back else Long.MIN_VALUE
        resumedAt = 0L
        if (since in -2_000L..5_000L) log("back home: first touch $since ms after resume; it reached the launcher $late ms after the finger")
        else if (late > 30L) log("touch reached the launcher $late ms after the finger")
    }

    fun up(uptimeMillis: Long) { upAt = uptimeMillis }

    /** Which opening plays: the launcher's own card from the icon, or the system's animation. */
    fun opening(card: Boolean) = log(if (card) "opening: launcher card from the icon" else "opening: system animation")

    fun requested(label: String) {
        val now = SystemClock.uptimeMillis()
        requestedAt = now
        val up = upAt
        if (up > 0L && now - up < 2_000L) log("$label: finger up → open request ${now - up} ms (press held ${up - downAt} ms)")
        else log("$label: open request")
    }

    fun paused(tookMillis: Long) {
        val req = requestedAt
        val now = SystemClock.uptimeMillis()
        if (req > 0L && now - req < 3_000L) log("launcher paused ${now - req} ms after the open request (onPause took $tookMillis ms)")
        else log("launcher paused (onPause took $tookMillis ms)")
    }

    /** The Home key / home gesture reached the launcher; [instant] = it came back from an app (nothing animates). */
    fun homeIntent(instant: Boolean) {
        homeIntentAt = SystemClock.uptimeMillis()
        log("home intent (${if (instant) "back from an app" else "already home"})")
        watch()
    }

    fun started() { log("launcher visible (onStart)"); watch() }

    fun focus(has: Boolean) = log("window focus ${if (has) "gained" else "lost"}")

    /** The launcher is in front again: resume time, first frame, and the watchdog (see the class comment). */
    fun resumed(view: View) {
        val now = SystemClock.uptimeMillis()
        resumedAt = now
        val intent = homeIntentAt
        homeIntentAt = 0L
        log(if (intent > 0L && now - intent < 5_000L) "back home: resumed ${now - intent} ms after the home intent" else "resumed")
        watch()
        android.view.Choreographer.getInstance().postFrameCallback {
            log("back home: first frame ${SystemClock.uptimeMillis() - now} ms after resume")
        }
    }

    /**
     * Main-thread watchdog: a helper thread posts a tiny task to the main thread every 20 ms. If it has not run after
     * [STALL_MS], the main thread is stuck: its stack is captured once, and when the task finally runs the stall is
     * logged with that stack. Runs only for [WATCH_MS] after the launcher comes back, then stops by itself.
     */
    private fun watch() {
        if (!RECORD) return
        watchUntil = SystemClock.uptimeMillis() + WATCH_MS
        if (watching) return
        watching = true
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val mainThread = android.os.Looper.getMainLooper().thread
        Thread({
            try {
                while (SystemClock.uptimeMillis() < watchUntil) {
                    val posted = SystemClock.uptimeMillis()
                    val done = java.util.concurrent.CountDownLatch(1)
                    main.post { done.countDown() }
                    var where: String? = null
                    if (!done.await(STALL_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        where = stackOf(mainThread)
                        done.await(5, java.util.concurrent.TimeUnit.SECONDS)
                        log("MAIN THREAD STUCK ${SystemClock.uptimeMillis() - posted} ms | $where")
                    }
                    Thread.sleep(20)
                }
            } catch (_: InterruptedException) {
            } finally {
                watching = false
            }
        }, "cahangir-watchdog").apply { isDaemon = true }.start()
    }

    private fun stackOf(thread: Thread): String =
        thread.stackTrace.asSequence()
            .map { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            .take(22)
            .joinToString(" < ")

    fun stopped(context: android.content.Context) {
        val req = requestedAt
        val now = SystemClock.uptimeMillis()
        if (req > 0L && now - req < 5_000L) log("launcher hidden ${now - req} ms after the open request")
        requestedAt = 0L
        if (RECORD) save(context.applicationContext)
    }

    /** Writes the lines to Downloads (MediaStore, no permission needed on Android 10+), off the main thread. */
    private fun save(context: android.content.Context) {
        val text = synchronized(lines) { lines.joinToString("\n", postfix = "\n") }.toByteArray()
        io.execute {
            runCatching {
                val prefs = context.getSharedPreferences("launch_trace", android.content.Context.MODE_PRIVATE)
                val resolver = context.contentResolver
                val saved = prefs.getString("uri", null)?.let(android.net.Uri::parse)
                val written = saved != null && runCatching {
                    resolver.openOutputStream(saved, "wt")?.use { it.write(text) } != null
                }.getOrDefault(false)
                if (!written) {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, FILE)
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                    }
                    val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching
                    resolver.openOutputStream(uri, "wt")?.use { it.write(text) }
                    prefs.edit().putString("uri", uri.toString()).apply()
                }
            }.onFailure { Log.w(TAG, "Could not save the trace file", it) }
        }
    }
}
