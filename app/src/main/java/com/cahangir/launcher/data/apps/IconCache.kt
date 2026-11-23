package com.cahangir.launcher.data.apps

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.cahangir.launcher.core.model.AppKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Memory-bounded icon cache. Icons are rasterised once, off the main thread, at the
 * size they are displayed, and evicted by byte budget (not by count).
 */
class IconCache(context: Context, private val repository: () -> AppRepository) {
    private val displayMetrics = context.resources.displayMetrics
    private val iconPx = (ICON_DP * displayMetrics.density).toInt()
    private val loader = Dispatchers.IO.limitedParallelism(4)

    private val cache = object : LruCache<AppKey, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: AppKey, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cached(key: AppKey): ImageBitmap? = cache.get(key)

    suspend fun load(entry: AppEntry): ImageBitmap? = cache.get(entry.key) ?: withContext(loader) {
        val info = repository().resolve(entry) ?: return@withContext null
        runCatching { info.getBadgedIcon(displayMetrics.densityDpi).toBitmap(iconPx, iconPx).asImageBitmap() }
            .getOrNull()
            ?.also { cache.put(entry.key, it) }
    }

    fun evictPackage(packageName: String) {
        cache.snapshot().keys.filter { it.packageName == packageName }.forEach { cache.remove(it) }
    }

    private companion object {
        const val ICON_DP = 56
        const val MAX_BYTES = 12 * 1024 * 1024
    }
}
