package com.cahangir.launcher.data.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.cahangir.launcher.core.config.IconsConfig
import com.cahangir.launcher.core.icons.IconPacks
import com.cahangir.launcher.core.icons.IconRenderer
import com.cahangir.launcher.core.model.AppKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference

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
 * App icons, drawn once at the size they are shown and then kept as small files ([IconFiles]); in memory are only those
 * of the last couple of screens. Drawing an icon opens the other app's resources (its whole table of texts and pictures),
 * which costs far more memory than the icon itself, so it is done once per app and version and not every time the
 * launcher starts or a page of apps comes back. Each icon is kept per [IconStyle], so a style change redraws icons as
 * they come into view while the old ones age out.
 */
class IconCache(context: Context, private val repository: () -> AppRepository) {
    private val appContext = context.applicationContext
    private val displayMetrics = context.resources.displayMetrics
    private val iconPx = (ICON_DP * displayMetrics.density).toInt()
    private val loader = Dispatchers.IO.limitedParallelism(2)
    private val files = IconFiles(File(appContext.cacheDir, "icons"), iconPx)
    val packs = IconPacks(appContext)

    private val cache = object : LruCache<Pair<AppKey, Any>, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: Pair<AppKey, Any>, value: ImageBitmap) = value.width * value.height * 4
    }

    /**
     * Icons that are on the screen (or were a moment ago) though the budget has moved on to others: found here instead of
     * being read a second time beside the one still shown. Holds nothing by itself.
     */
    private val shown = HashMap<Pair<AppKey, Any>, WeakReference<ImageBitmap>>()

    private fun keep(key: Pair<AppKey, Any>, icon: ImageBitmap) {
        synchronized(shown) {
            if (shown.size > 400) shown.values.removeAll { it.get() == null }
            shown[key] = WeakReference(icon)
        }
        cache.put(key, icon)
    }

    /** The icons of home itself: they stay in memory whatever happens to the rest, so home is whole in its first frame. */
    @Volatile private var pinned: Map<Pair<AppKey, Any>, ImageBitmap> = emptyMap()

    suspend fun pin(entries: List<AppEntry>, style: IconStyle) {
        pinned = entries.mapNotNull { e -> load(e, style)?.let { (e.key to style.cacheKey) to it } }.toMap()
    }

    fun cached(key: AppKey, style: IconStyle = IconStyle()): ImageBitmap? {
        val k = key to style.cacheKey
        return pinned[k] ?: cache.get(k) ?: synchronized(shown) { shown[k]?.get() }?.also { cache.put(k, it) }
    }

    suspend fun load(entry: AppEntry, style: IconStyle = IconStyle()): ImageBitmap? = cached(entry.key, style) ?: withContext(loader) {
        val name = files.name(entry, if (style.plain) 0 else style.toString().hashCode())
        val icon = files.read(name) ?: draw(entry, style)?.also { files.write(name, it) }
        icon?.asImageBitmap()?.also { keep(entry.key to style.cacheKey, it) }
    }

    private fun draw(entry: AppEntry, style: IconStyle): Bitmap? {
        val info = repository().resolve(entry) ?: return null
        return runCatching {
            if (style.plain) info.getBadgedIcon(displayMetrics.densityDpi).toBitmap(iconPx, iconPx)
            else IconRenderer.render(appContext, info, style.config, iconPx, displayMetrics.densityDpi, style.colors, packs)
        }.getOrNull()
    }

    /** Shrinks what is in memory to [fraction] of its budget (0 = empty). The files bring icons back in a moment. */
    fun trim(fraction: Float) {
        cache.trimToSize((MAX_BYTES * fraction.coerceIn(0f, 1f)).toInt())
    }

    fun evictPackage(packageName: String) {
        pinned = pinned.filterKeys { it.first.packageName != packageName }
        cache.snapshot().keys.filter { it.first.packageName == packageName }.forEach { cache.remove(it) }
        synchronized(shown) { shown.keys.removeAll { it.first.packageName == packageName } }
        // An icon pack that was updated or removed: read its list again next time.
        packs.forget(packageName)
    }

    private companion object {
        const val ICON_DP = 56
        /** Two screens of apps and Home's own. */
        const val MAX_BYTES = 6 * 1024 * 1024
    }
}

/** Drawn icons as files in the app's cache folder: one per app, version and style. Android may delete them at any time. */
internal class IconFiles(private val dir: File, private val px: Int) {
    fun name(e: AppEntry, style: Int): String =
        "${e.key.packageName}~${(e.key.className + e.key.userSerial).hashCode().toUInt().toString(36)}~${e.stamp.toUInt().toString(36)}~${style.toUInt().toString(36)}~$px"

    fun read(name: String): Bitmap? {
        val f = File(dir, name)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull()?.takeIf { it.width == px && it.height == px }
    }

    fun write(name: String, icon: Bitmap) {
        runCatching {
            dir.mkdirs()
            val own = name.split('~')
            // The same app in the same look from before its update.
            dir.listFiles { f -> f.name.split('~').let { it.size == 5 && it[0] == own[0] && it[1] == own[1] && it[3] == own[3] } }?.forEach { it.delete() }
            val part = File(dir, "$name.part")
            part.outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
            part.renameTo(File(dir, name))
            tidy()
        }
    }

    /** Looks that were tried once and left: the oldest files go when there are too many. */
    private fun tidy() {
        val all = dir.listFiles() ?: return
        if (all.size > MAX_FILES) all.sortedBy { it.lastModified() }.take(all.size - MAX_FILES * 3 / 4).forEach { it.delete() }
    }

    private companion object { const val MAX_FILES = 900 }
}
