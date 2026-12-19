package com.cahangir.launcher.data.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The launcher's own wallpaper for Cahangir Liquid. Android never gives another app the pixels of the system wallpaper,
 * so glass can only bend a picture the launcher draws itself. The user picks it with the system Photo Picker (no storage
 * permission); a copy scaled to the screen lives in the app's private files. Call from a background thread.
 */
object OwnWallpaper {
    private const val FILE = "liquid_wallpaper.jpg"

    private fun file(context: Context) = File(context.filesDir, FILE)

    /** Copies [uri] (scaled so its long side is about the screen's) into private storage. False if it can't be read. */
    fun save(context: Context, uri: Uri): Boolean = runCatching {
        val dm = context.resources.displayMetrics
        val target = max(dm.widthPixels, dm.heightPixels).coerceAtLeast(1080)
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // compress() needs a software bitmap
            val longSide = max(info.size.width, info.size.height)
            if (longSide > target) {
                val k = target.toFloat() / longSide
                decoder.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
            }
        }
        val tmp = File(context.filesDir, "$FILE.tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bitmap.recycle()
        tmp.renameTo(file(context))
    }.getOrDefault(false)

    fun load(context: Context): ImageBitmap? = runCatching {
        val f = file(context)
        if (!f.exists()) null else BitmapFactory.decodeFile(f.path)?.asImageBitmap()
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
