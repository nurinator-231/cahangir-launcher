package com.cahangir.launcher.core.icons

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Icon logic that needs no Android (unit-tested): reading an icon pack's app list and the squircle outline. */
object IconMath {
    private val itemTag = Regex("""<item\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val componentAttr = Regex("""component\s*=\s*"([^"]*)"""")
    private val drawableAttr = Regex("""drawable\s*=\s*"([^"]*)"""")
    private val componentInfo = Regex("""ComponentInfo\{([^/}]+)/([^}]+)\}""")

    /**
     * An icon pack's appfilter.xml as "package/Class" → drawable name. Entries that are not well formed are skipped;
     * a short class name (".Main") is expanded with the package.
     */
    fun parseAppFilter(xml: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        itemTag.findAll(xml).forEach { m ->
            val tag = m.value
            val comp = componentAttr.find(tag)?.groupValues?.get(1) ?: return@forEach
            val drawable = drawableAttr.find(tag)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            val key = componentKey(comp) ?: return@forEach
            out.putIfAbsent(key, drawable)
        }
        return out
    }

    /** "ComponentInfo{pkg/.Cls}" → "pkg/pkg.Cls"; null if it is not a component. */
    fun componentKey(raw: String): String? {
        val m = componentInfo.find(raw) ?: return null
        val pkg = m.groupValues[1].trim()
        var cls = m.groupValues[2].trim()
        if (pkg.isEmpty() || cls.isEmpty()) return null
        if (cls.startsWith(".")) cls = pkg + cls
        return "$pkg/$cls"
    }

    /** The pack's drawable for an app: its exact activity first, else any entry for the same package. */
    fun lookup(filter: Map<String, String>, pkg: String, cls: String): String? =
        filter["$pkg/$cls"] ?: filter.entries.firstOrNull { it.key.startsWith("$pkg/") }?.value

    /**
     * A squircle (superellipse |x|^n + |y|^n = 1) as [points] points in the unit square (0..1), clockwise from the
     * right edge. n = 4 sits between a rounded square and a circle.
     */
    fun squircle(points: Int = 96, n: Double = 4.0): List<Pair<Float, Float>> = (0 until points).map { i ->
        val t = 2 * PI * i / points
        val c = cos(t)
        val s = sin(t)
        val x = sign(c) * abs(c).pow(2 / n)
        val y = sign(s) * abs(s).pow(2 / n)
        ((x + 1) / 2).toFloat() to ((y + 1) / 2).toFloat()
    }
}
