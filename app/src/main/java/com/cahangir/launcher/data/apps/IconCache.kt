package com.cahangir.launcher.data.apps

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.cahangir.launcher.core.config.IconsConfig
import com.cahangir.launcher.core.icons.IconPacks
import com.cahangir.launcher.core.icons.IconRenderer
import com.cahangir.launcher.core.model.AppKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How icons are drawn right now: the user's icon settings and the theme colours they use. */
data class IconStyle(
    val config: IconsConfig = IconsConfig(),
    val colors: IconRenderer.Colors = IconRenderer.Colors(accent = 0, plate = 0),
) {
    /** The apps' own icons, unchanged (the colours then don't matter). */
    val plain: Boolean get() = config == IconsConfig()
    /** Two styles that draw the same pixels share cached icons. */
    val cacheKey: Any get() = if (plain) PLAIN else this

    private companion object { val PLAIN = Any() }
}

/**
 * Memory-bounded icon cache. Icons are rasterised once, off the main thread, at the
 * size they are displayed, and evicted by byte budget (not by count). Each icon is cached per [IconStyle], so a
 * style change redraws icons as they come into view while the old ones age out.
 */
class IconCache(context: Context, private val repository: () -> AppRepository) {
    private val appContext = context.applicationContext
    private val displayMetrics = context.resources.displayMetrics
    private val iconPx = (ICON_DP * displayMetrics.density).toInt()
    private val loader = Dispatchers.IO.limitedParallelism(4)
    val packs = IconPacks(appContext)

    private val cache = object : LruCache<Pair<AppKey, Any>, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: Pair<AppKey, Any>, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cached(key: AppKey, style: IconStyle = IconStyle()): ImageBitmap? = cache.get(key to style.cacheKey)

    suspend fun load(entry: AppEntry, style: IconStyle = IconStyle()): ImageBitmap? = cached(entry.key, style) ?: withContext(loader) {
        val info = repository().resolve(entry) ?: return@withContext null
        runCatching {
            if (style.plain) info.getBadgedIcon(displayMetrics.densityDpi).toBitmap(iconPx, iconPx).asImageBitmap()
            else IconRenderer.render(appContext, info, style.config, iconPx, displayMetrics.densityDpi, style.colors, packs).asImageBitmap()
        }
            // Kept where the display reads it and nowhere else: otherwise every icon is in memory twice, once for the app
            // and once for the screen.
            .map { b -> runCatching { b.asAndroidBitmap().copy(Bitmap.Config.HARDWARE, false) }.getOrNull()?.asImageBitmap() ?: b }
            .getOrNull()
            ?.also { cache.put(entry.key to style.cacheKey, it) }
    }

    /** Shrinks the cache to [fraction] of its budget (0 = empty). Icons that are needed again are redrawn off-thread. */
    fun trim(fraction: Float) {
        cache.trimToSize((MAX_BYTES * fraction.coerceIn(0f, 1f)).toInt())
    }

    fun evictPackage(packageName: String) {
        cache.snapshot().keys.filter { it.first.packageName == packageName }.forEach { cache.remove(it) }
        // An icon pack that was updated or removed: read its list again next time.
        packs.forget(packageName)
    }

    private companion object {
        const val ICON_DP = 56
        const val MAX_BYTES = 12 * 1024 * 1024
    }
}
