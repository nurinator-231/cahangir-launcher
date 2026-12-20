package com.cahangir.launcher.core.config

import kotlin.math.max
import kotlin.math.min

/**
 * How the launcher's own wallpaper sits on the screen, as on a phone's wallpaper picker (pure, unit-tested): the user
 * moves the picture and changes its size behind a fixed screen frame.
 *
 * [zoom] is relative to "fill" (1 = the picture just covers the screen, as before this setting existed): above 1 it is
 * larger, below 1 it shrinks down to [minZoom], where the whole picture fits on the screen and the rest of the screen is
 * a soft, darker copy of it. [x] and [y] are the point of the picture (0..1 of its width and height) at the screen's
 * middle. A picture smaller than the screen on one side is centred on that side.
 */
object WallpaperFrame {
    const val MAX_ZOOM = 4f

    /** The visible part of the picture, in picture pixels (it can reach past the picture's edges when zoomed out). */
    data class Region(val left: Float, val top: Float, val width: Float, val height: Float) {
        val right: Float get() = left + width
        val bottom: Float get() = top + height
    }

    private fun cover(pw: Float, ph: Float, sw: Float, sh: Float) = max(sw / pw, sh / ph)

    /** The smallest zoom: the whole picture visible on the screen (1 when the picture has the screen's shape). */
    fun minZoom(pw: Float, ph: Float, sw: Float, sh: Float): Float {
        if (pw <= 0f || ph <= 0f || sw <= 0f || sh <= 0f) return 1f
        return min(sw / pw, sh / ph) / cover(pw, ph, sw, sh)
    }

    fun clampZoom(zoom: Float, pw: Float, ph: Float, sw: Float, sh: Float): Float =
        zoom.coerceIn(minZoom(pw, ph, sw, sh), MAX_ZOOM)

    /** Screen pixels per picture pixel at [zoom]. */
    fun scale(zoom: Float, pw: Float, ph: Float, sw: Float, sh: Float): Float = cover(pw, ph, sw, sh) * zoom

    /** The middle point, kept so the screen never shows past an edge of the picture where the picture is big enough. */
    fun clampCentre(x: Float, y: Float, zoom: Float, pw: Float, ph: Float, sw: Float, sh: Float): Pair<Float, Float> {
        val s = scale(zoom, pw, ph, sw, sh)
        val halfW = sw / s / 2f / pw
        val halfH = sh / s / 2f / ph
        val cx = if (halfW >= 0.5f) 0.5f else x.coerceIn(halfW, 1f - halfW)
        val cy = if (halfH >= 0.5f) 0.5f else y.coerceIn(halfH, 1f - halfH)
        return cx to cy
    }

    fun region(zoom: Float, x: Float, y: Float, pw: Float, ph: Float, sw: Float, sh: Float): Region {
        val z = clampZoom(zoom, pw, ph, sw, sh)
        val (cx, cy) = clampCentre(x, y, z, pw, ph, sw, sh)
        val s = scale(z, pw, ph, sw, sh)
        val w = sw / s
        val h = sh / s
        return Region(cx * pw - w / 2f, cy * ph - h / 2f, w, h)
    }

    /**
     * A pinch or a drag on the picker: [panX]/[panY] screen pixels of finger travel and [factor] of size change about
     * the screen point ([focusX], [focusY]); the picture point under the fingers stays under them. Returns zoom, x, y.
     */
    fun transformed(
        zoom: Float, x: Float, y: Float, panX: Float, panY: Float, factor: Float, focusX: Float, focusY: Float,
        pw: Float, ph: Float, sw: Float, sh: Float,
    ): Triple<Float, Float, Float> {
        val r = region(zoom, x, y, pw, ph, sw, sh)
        val s = sw / r.width
        // The picture point under the focus before the change.
        val px = r.left + focusX / s
        val py = r.top + focusY / s
        val z = clampZoom(clampZoom(zoom, pw, ph, sw, sh) * factor, pw, ph, sw, sh)
        val s2 = scale(z, pw, ph, sw, sh)
        // Keep it under the focus (which itself moved by the pan).
        val left = px - (focusX + panX) / s2
        val top = py - (focusY + panY) / s2
        val cx = (left + sw / s2 / 2f) / pw
        val cy = (top + sh / s2 / 2f) / ph
        val (fx, fy) = clampCentre(cx, cy, z, pw, ph, sw, sh)
        return Triple(z, fx, fy)
    }
}
