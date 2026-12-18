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

    /** Event times ([android.os.SystemClock.uptimeMillis] base), straight from the touch events. */
    fun down(uptimeMillis: Long) { downAt = uptimeMillis; upAt = 0L }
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

    fun stopped() {
        val req = requestedAt
        val now = SystemClock.uptimeMillis()
        if (req > 0L && now - req < 5_000L) Log.i(TAG, "launcher hidden ${now - req} ms after the open request")
        requestedAt = 0L
    }
}
