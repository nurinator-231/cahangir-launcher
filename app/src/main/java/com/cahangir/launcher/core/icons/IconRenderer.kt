package com.cahangir.launcher.core.icons

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import com.cahangir.launcher.core.config.IconShape
import com.cahangir.launcher.core.config.IconTint
import com.cahangir.launcher.core.config.IconsConfig
import org.xmlpull.v1.XmlPullParser
import java.util.concurrent.ConcurrentHashMap

/** Installed icon packs (the kind made for Nova, ADW and GO launchers) and the icons they hold. */
class IconPacks(private val context: Context) {
    data class Pack(val pkg: String, val label: String)

    private val filters = ConcurrentHashMap<String, Map<String, String>>()

    fun installed(): List<Pack> {
        val pm = context.packageManager
        return ACTIONS.flatMap { action ->
            runCatching { pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA) }.getOrDefault(emptyList())
        }
            .map { it.activityInfo.packageName }
            .distinct()
            .mapNotNull { pkg ->
                runCatching { Pack(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()) }.getOrNull()
            }
            .sortedBy { it.label.lowercase() }
    }

    /** The pack's own icon for this activity, or null when the pack has none (then the app's icon is used). */
    fun drawableFor(pack: String, pkg: String, cls: String, densityDpi: Int): Drawable? {
        val res = runCatching { context.packageManager.getResourcesForApplication(pack) }.getOrNull() ?: return null
        val filter = filters.getOrPut(pack) { readFilter(pack) }
        val name = IconMath.lookup(filter, pkg, cls) ?: return null
        @Suppress("DiscouragedApi")
        val id = res.getIdentifier(name, "drawable", pack).takeIf { it != 0 } ?: return null
        return runCatching { res.getDrawableForDensity(id, densityDpi, null) }.getOrNull()
    }

    fun forget(pack: String) { filters.remove(pack) }

    private fun readFilter(pack: String): Map<String, String> {
        val res = runCatching { context.packageManager.getResourcesForApplication(pack) }.getOrNull() ?: return emptyMap()
        // Most packs ship res/xml/appfilter.xml; older ones keep it in assets.
        @Suppress("DiscouragedApi")
        val xmlId = res.getIdentifier("appfilter", "xml", pack)
        if (xmlId != 0) {
            val out = LinkedHashMap<String, String>()
            runCatching {
                val p = res.getXml(xmlId)
                try {
                    var e = p.eventType
                    while (e != XmlPullParser.END_DOCUMENT) {
                        if (e == XmlPullParser.START_TAG && p.name.equals("item", ignoreCase = true)) {
                            val comp = p.getAttributeValue(null, "component")
                            val drawable = p.getAttributeValue(null, "drawable")
                            val key = comp?.let(IconMath::componentKey)
                            if (key != null && !drawable.isNullOrBlank()) out.putIfAbsent(key, drawable.trim())
                        }
                        e = p.next()
                    }
                } finally {
                    p.close()
                }
            }
            if (out.isNotEmpty()) return out
        }
        return runCatching {
            res.assets.open("appfilter.xml").use { stream -> IconMath.parseAppFilter(stream.bufferedReader().readText()) }
        }.getOrDefault(emptyMap())
    }

    private companion object {
        val ACTIONS = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme", "com.teslacoilsw.launcher.THEME")
    }
}

/**
 * Draws an app icon the way [IconsConfig] asks: the pack's icon, or the app's own cut to a shape, in one colour
 * when monochrome is on, with an optional soft top light and bottom shade. Runs off the main thread.
 */
object IconRenderer {
    /** The colours the renderer needs from the theme. */
    data class Colors(val accent: Int, val plate: Int)

    fun render(context: Context, info: LauncherActivityInfo, cfg: IconsConfig, px: Int, densityDpi: Int, colors: Colors, packs: IconPacks): Bitmap {
        val cn = info.componentName
        val packIcon = cfg.pack?.let { packs.drawableFor(it, cn.packageName, cn.className, densityDpi) }
        var bmp: Bitmap = when {
            packIcon != null -> packIcon.toBitmap(px, px, Bitmap.Config.ARGB_8888)
            else -> {
                val d = info.getIcon(densityDpi)
                when {
                    cfg.monochrome && monochromeLayer(d) != null -> monochrome(d as AdaptiveIconDrawable, cfg, px, colors)
                    cfg.shape != IconShape.SYSTEM -> shaped(d, cfg.shape, px)
                    else -> d.toBitmap(px, px, Bitmap.Config.ARGB_8888)
                }
            }
        }
        // Monochrome asked for but the icon has no themed layer (or it came from a pack): grey it.
        if (cfg.monochrome && (packIcon != null || monochromeLayer(info.getIcon(densityDpi)) == null)) bmp = grey(bmp)
        if (cfg.depth) bmp = depth(bmp)
        // Work-profile apps keep their briefcase badge.
        return runCatching {
            context.packageManager.getUserBadgedIcon(BitmapDrawable(context.resources, bmp), info.user).toBitmap(px, px, Bitmap.Config.ARGB_8888)
        }.getOrDefault(bmp)
    }

    private fun monochromeLayer(d: Drawable): Drawable? =
        if (Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable) d.monochrome else null

    /** The outline for [shape] at [px]; SYSTEM falls back to the device's adaptive icon mask, else a squircle. */
    fun path(shape: IconShape, px: Int, adaptive: AdaptiveIconDrawable? = null): Path {
        val s = px.toFloat()
        return when (shape) {
            IconShape.CIRCLE -> Path().apply { addCircle(s / 2, s / 2, s / 2, Path.Direction.CW) }
            IconShape.ROUNDED -> Path().apply { addRoundRect(RectF(0f, 0f, s, s), s * 0.22f, s * 0.22f, Path.Direction.CW) }
            IconShape.TEARDROP -> Path().apply {
                val r = s / 2
                val k = s * 0.14f
                addRoundRect(RectF(0f, 0f, s, s), floatArrayOf(r, r, r, r, k, k, r, r), Path.Direction.CW)
            }
            IconShape.SQUIRCLE -> squirclePath(s)
            IconShape.SYSTEM -> adaptive?.iconMask?.let { mask ->
                Path(mask).apply { transform(Matrix().apply { setScale(s / 100f, s / 100f) }) }
            } ?: squirclePath(s)
        }
    }

    private fun squirclePath(s: Float) = Path().apply {
        IconMath.squircle().forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * s, y * s) else lineTo(x * s, y * s) }
        close()
    }

    /** The app's icon cut to [shape]. Adaptive icons fill the shape; older square or odd icons sit on a light plate. */
    private fun shaped(d: Drawable, shape: IconShape, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val clip = path(shape, px)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.save()
        c.clipPath(clip)
        if (d is AdaptiveIconDrawable) {
            // Layers are 108 units with the visible 72 in the middle: draw them 1.5× and centred.
            val inset = px / 4
            d.background?.let { it.setBounds(-inset, -inset, px + inset, px + inset); it.draw(c) }
            d.foreground?.let { it.setBounds(-inset, -inset, px + inset, px + inset); it.draw(c) }
        } else {
            paint.color = Color.rgb(244, 246, 248)
            c.drawPath(clip, paint)
            val pad = (px * 0.16f).toInt()
            d.setBounds(pad, pad, px - pad, px - pad)
            d.draw(c)
        }
        c.restore()
        return out
    }

    /** The themed (monochrome) layer in the accent or white on a dark plate of the chosen shape. */
    private fun monochrome(d: AdaptiveIconDrawable, cfg: IconsConfig, px: Int, colors: Colors): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val clip = path(cfg.shape, px, d)
        c.drawPath(clip, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.plate })
        c.save()
        c.clipPath(clip)
        val inset = px / 4
        val mono = monochromeLayer(d)!!.mutate()
        mono.colorFilter = PorterDuffColorFilter(if (cfg.monoTint == IconTint.WHITE) Color.WHITE else colors.accent, PorterDuff.Mode.SRC_IN)
        mono.setBounds(-inset, -inset, px + inset, px + inset)
        mono.draw(c)
        c.restore()
        return out
    }

    private fun grey(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val m = ColorMatrix().apply { setSaturation(0f) }
        Canvas(out).drawBitmap(src, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(m) })
        return out
    }

    /** A soft light from the top and a shade at the bottom, only where the icon is (it follows any outline). */
    private fun depth(src: Bitmap): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val h = out.height.toFloat()
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 0, 0, 0), Color.argb(60, 0, 0, 0)),
                floatArrayOf(0f, 0.42f, 0.6f, 1f), Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, out.width.toFloat(), h, p)
        return out
    }
}
