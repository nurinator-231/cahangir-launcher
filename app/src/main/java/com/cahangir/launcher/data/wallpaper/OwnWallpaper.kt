package com.cahangir.launcher.data.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.cahangir.launcher.core.config.WallpaperFrame
import java.io.File
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The launcher's own wallpaper for Cahangir Liquid. Android never gives another app the pixels of the system wallpaper,
 * so glass can only bend a picture the launcher draws itself. The user picks it with the system Photo Picker (no storage
 * permission) and then places it, as on a phone's wallpaper picker ([WallpaperFrame]).
 *
 * Two private files: the picked picture (up to [SOURCE_LONG_SIDE], so zooming in stays sharp) and the screen-sized
 * picture the home draws, cut from it with only the needed part decoded ([render]). The home keeps just the
 * screen-sized one in memory. Call everything from a background thread.
 */
object OwnWallpaper {
    private const val FILE = "liquid_wallpaper.jpg"
    private const val SOURCE = "liquid_wallpaper_source.jpg"
    private const val SOURCE_LONG_SIDE = 3072

    private fun file(context: Context) = File(context.filesDir, FILE)
    private fun source(context: Context) = File(context.filesDir, SOURCE)

    /** The screen in portrait, in pixels (the whole display: the home draws edge to edge). */
    fun screenSize(context: Context): Pair<Int, Int> {
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            val b = context.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
            b.width() to b.height()
        } else context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
        return min(w, h).coerceAtLeast(1) to max(w, h).coerceAtLeast(1)
    }

    /**
     * Copies [uri] into private storage (turned upright, at most [SOURCE_LONG_SIDE] on its long side) and makes the
     * screen picture at the default place (fill, centred). False if it can't be read.
     */
    fun save(context: Context, uri: Uri): Boolean = runCatching {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // compress() needs a software bitmap
            val longSide = max(info.size.width, info.size.height)
            if (longSide > SOURCE_LONG_SIDE) {
                val k = SOURCE_LONG_SIDE.toFloat() / longSide
                decoder.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
            }
        }
        val tmp = File(context.filesDir, "$SOURCE.tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it) }
        bitmap.recycle()
        tmp.renameTo(source(context)) && render(context, 1f, 0.5f, 0.5f)
    }.getOrDefault(false)

    /** The picked picture, or (picked before this setting existed, when only the screen picture was kept) that one. */
    private fun sourceOrScreen(context: Context): File? =
        source(context).takeIf { it.exists() } ?: file(context).takeIf { it.exists() }

    /** The picked picture for the placing screen, about [maxSide] on its long side (small, so the picker stays light). */
    fun loadPreview(context: Context, maxSide: Int): ImageBitmap? = runCatching {
        val f = sourceOrScreen(context) ?: return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }.getOrNull()

    /**
     * Makes the screen picture from the picked one at ([zoom], [x], [y]): only the visible part is decoded, at about the
     * screen's resolution. Where the picture does not reach (zoomed out), the screen shows a soft, darker copy of it.
     */
    fun render(context: Context, zoom: Float, x: Float, y: Float): Boolean = runCatching {
        val src = sourceOrScreen(context) ?: return false
        // Rendering from the screen picture itself (an older pick): read it fully first, the file is then replaced.
        val bytes = src.readBytes()
        val (sw, sh) = screenSize(context)
        val decoder = if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
            else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
            ?: return false
        val out = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        try {
            val pw = decoder.width.toFloat()
            val ph = decoder.height.toFloat()
            val r = WallpaperFrame.region(zoom, x, y, pw, ph, sw.toFloat(), sh.toFloat())
            val s = sw / r.width
            val canvas = Canvas(out)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            if (r.left < -0.5f || r.top < -0.5f || r.right > pw + 0.5f || r.bottom > ph + 0.5f) {
                // The soft fill: the whole picture decoded tiny and stretched over the screen (smooth by itself), darkened.
                val sample = Integer.highestOneBit((max(pw, ph) / 48f).toInt().coerceAtLeast(1))
                decoder.decodeRegion(Rect(0, 0, pw.toInt(), ph.toInt()), BitmapFactory.Options().apply { inSampleSize = sample })?.let { tiny ->
                    val k = max(sw / pw, sh / ph)
                    val fw = pw * k
                    val fh = ph * k
                    canvas.drawBitmap(tiny, null, RectF((sw - fw) / 2f, (sh - fh) / 2f, (sw + fw) / 2f, (sh + fh) / 2f), paint)
                    tiny.recycle()
                }
                canvas.drawColor(Color.argb(90, 0, 0, 0))
            }
            // The visible part of the picture, decoded no larger than the screen needs.
            val ix0 = floor(max(0f, r.left)).toInt()
            val iy0 = floor(max(0f, r.top)).toInt()
            val ix1 = min(pw, r.right).roundToInt()
            val iy1 = min(ph, r.bottom).roundToInt()
            if (ix1 > ix0 && iy1 > iy0) {
                var sample = 1
                while (s * sample * 2 <= 1f) sample *= 2 // each decoded pixel still covers at least one screen pixel
                decoder.decodeRegion(Rect(ix0, iy0, ix1, iy1), BitmapFactory.Options().apply { inSampleSize = sample })?.let { part ->
                    canvas.drawBitmap(part, null, RectF((ix0 - r.left) * s, (iy0 - r.top) * s, (ix1 - r.left) * s, (iy1 - r.top) * s), paint)
                    part.recycle()
                }
            }
            val tmp = File(context.filesDir, "$FILE.tmp")
            tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            // An older pick had no separate source: keep its original as the source, so placing it again stays sharp.
            if (!source(context).exists()) src.copyTo(source(context), overwrite = true)
            tmp.renameTo(file(context))
        } finally {
            out.recycle()
            decoder.recycle()
        }
    }.getOrDefault(false)

    fun load(context: Context): ImageBitmap? = runCatching {
        val f = file(context)
        if (!f.exists()) null else BitmapFactory.decodeFile(f.path)?.asImageBitmap()
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        runCatching { source(context).delete() }
    }
}
