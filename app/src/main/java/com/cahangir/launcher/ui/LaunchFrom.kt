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
 * The animation is the public clip-reveal transition (`ActivityOptions.makeClipRevealAnimation`), the same one Launcher3
 * uses when it has no system permission for its own remote animation. The Bundle holds only numbers, never the View.
 */
class LaunchFrom(val bounds: Rect, val options: Bundle?)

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
    val options = runCatching { ActivityOptions.makeClipRevealAnimation(view, left, top, width, height).toBundle() }.getOrNull()
    return LaunchFrom(bounds, options)
}

/**
 * Measures the launcher's own share of an app launch, in logcat under the tag `CahangirLaunch`:
 * finger up → open request (input waiting for a busy main thread), and how long the launcher's onPause took
 * (Android resumes the new app only after the launcher has paused). The system's own line
 * `ActivityTaskManager: Displayed <app>: +N ms` then gives the whole time to the app's first frame, which can be
 * compared with the same app opened from One UI Home.
 */
object LaunchTrace {
    private const val TAG = "CahangirLaunch"
    @Volatile private var downAt = 0L
    @Volatile private var upAt = 0L
    @Volatile private var requestedAt = 0L

    @Volatile private var homeIntentAt = 0L
    @Volatile private var resumedAt = 0L

    /** Event times ([android.os.SystemClock.uptimeMillis] base), straight from the touch events. */
    fun down(uptimeMillis: Long) {
        downAt = uptimeMillis; upAt = 0L
        val back = resumedAt
        if (back > 0L) {
            resumedAt = 0L
            val since = uptimeMillis - back
            if (since in 0L..5_000L) Log.i(TAG, "back home: first touch $since ms after the launcher resumed")
        }
    }
    fun up(uptimeMillis: Long) { upAt = uptimeMillis }

    fun requested(label: String) {
        val now = SystemClock.uptimeMillis()
        requestedAt = now
        val up = upAt
        if (up > 0L && now - up < 2_000L) {
            Log.i(TAG, "$label: finger up → open request ${now - up} ms (press held ${up - downAt} ms)")
        } else {
            Log.i(TAG, "$label: open request")
        }
    }

    fun paused(tookMillis: Long) {
        val req = requestedAt
        val now = SystemClock.uptimeMillis()
        if (req > 0L && now - req < 3_000L) Log.i(TAG, "launcher paused ${now - req} ms after the open request (onPause took $tookMillis ms)")
    }

    /** The Home key / home gesture reached the launcher; [instant] = it came back from an app (nothing animates). */
    fun homeIntent(instant: Boolean) {
        homeIntentAt = SystemClock.uptimeMillis()
        Log.i(TAG, "home intent (${if (instant) "back from an app, All apps closes at once" else "already home"})")
    }

    /**
     * The launcher is in front again. Logs how long after the Home intent that was, when its first frame was drawn,
     * and every frame in the next 2 s that took longer than [STALL_MS] (the main thread was busy: a touch then waits).
     */
    fun resumed(view: View) {
        val now = SystemClock.uptimeMillis()
        resumedAt = now
        val intent = homeIntentAt
        homeIntentAt = 0L
        if (intent > 0L && now - intent < 5_000L) Log.i(TAG, "back home: resumed ${now - intent} ms after the home intent")
        val choreographer = android.view.Choreographer.getInstance()
        var last = 0L
        var first = true
        val watch = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val t = SystemClock.uptimeMillis()
                if (first) { first = false; Log.i(TAG, "back home: first frame ${t - now} ms after resume") }
                else if (t - last > STALL_MS) Log.i(TAG, "back home: main thread busy ${t - last} ms at ${t - now} ms after resume")
                last = t
                if (t - now < WATCH_MS && view.isAttachedToWindow) choreographer.postFrameCallback(this)
            }
        }
        choreographer.postFrameCallback(watch)
    }

    private const val STALL_MS = 48L
    private const val WATCH_MS = 2_000L

    fun stopped() {
        val req = requestedAt
        val now = SystemClock.uptimeMillis()
        if (req > 0L && now - req < 5_000L) Log.i(TAG, "launcher hidden ${now - req} ms after the open request")
        requestedAt = 0L
    }
}
