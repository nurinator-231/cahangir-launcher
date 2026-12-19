package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import kotlinx.serialization.Serializable

/**
 * An icon on the home "desktop" (Windows style): an app, a folder or a file, lying freely on a home screen.
 * [x] and [y] are the icon's top-left corner as a part (0..1) of the screen's width and height, so a layout survives a
 * change of grid or screen size. Each icon owns one cell of the home grid: never one a module or widget covers, never
 * one another icon holds ([Desktop.settled] moves an icon aside when a module or widget takes its cell).
 */
@Serializable
data class DesktopIcon(
    val id: String,
    val kind: String = Desktop.APP,
    /** The app, or a folder's [com.cahangir.launcher.core.model.HomeFolders] key. */
    val app: AppKey? = null,
    /** A file's content address (kept with a lasting read grant from Android's file picker). */
    val uri: String? = null,
    val name: String = "",
    val mime: String? = null,
    val page: Int = 0,
    val x: Float = 0f,
    val y: Float = 0f,
)

/** A cell of one home screen: (page, (col, row)), rows counted on that screen. */
typealias DesktopSpot = Pair<Int, Pair<Int, Int>>

/** Desktop icon placement, moves, selection and tidying (pure, unit-tested). Positions are parts of a screen (0..1). */
object Desktop {
    const val APP = "app"
    const val FOLDER = "folder"
    const val FILE = "file"
    const val MAX_ICONS = 60

    /** The icon cell as parts of a screen: [cols] × [rows] cells fit on one screen. */
    data class Cells(val cols: Int, val rows: Int) {
        val w: Float get() = 1f / cols.coerceAtLeast(1)
        val h: Float get() = 1f / rows.coerceAtLeast(1)
    }

    /** The nearest cell corner (snapping on). */
    fun snapped(x: Float, y: Float, cells: Cells): Pair<Float, Float> {
        val c = Math.round(x / cells.w).coerceIn(0, cells.cols - 1)
        val r = Math.round(y / cells.h).coerceIn(0, cells.rows - 1)
        return c * cells.w to r * cells.h
    }

    /** Keeps a corner on the screen (the whole icon visible). */
    fun clamped(x: Float, y: Float, cells: Cells): Pair<Float, Float> =
        x.coerceIn(0f, 1f - cells.w) to y.coerceIn(0f, 1f - cells.h)

    private fun cellOf(i: DesktopIcon, cells: Cells) = Math.round(i.x / cells.w) to Math.round(i.y / cells.h)

    /** The cells that the home's modules and widgets cover, per screen: desktop icons never go there. */
    fun blocked(layout: HomeLayout): Set<DesktopSpot> {
        val out = HashSet<DesktopSpot>()
        val rows = layout.gridRows.coerceAtLeast(1)
        HomeGrid.occupiedRects(layout).forEach { r ->
            for (row in r.row until r.bottom) for (col in r.col until r.right) out += (row / rows) to (col to row % rows)
        }
        return out
    }

    /**
     * The free cell on [page] nearest to [near] (a cell; top-left when null), reading order on ties; null when the
     * screen is full.
     */
    fun freeCell(icons: List<DesktopIcon>, page: Int, cells: Cells, blocked: Set<DesktopSpot> = emptySet(), near: Pair<Int, Int>? = null): Pair<Float, Float>? {
        val taken = icons.filter { it.page == page }.mapTo(HashSet()) { cellOf(it, cells) }
        val free = (0 until cells.rows).flatMap { r -> (0 until cells.cols).map { c -> c to r } }
            .filter { it !in taken && (page to it) !in blocked }
        val pick = if (near == null) free.firstOrNull()
        else free.minByOrNull { (c, r) -> (c - near.first) * (c - near.first) + (r - near.second) * (r - near.second) }
        return pick?.let { (c, r) -> c * cells.w to r * cells.h }
    }

    /**
     * [icon] added on the first screen with room (from [page] on, then the screens before it), next to [near] when
     * given, never on a module, widget or another icon; null when the desktop is full.
     */
    fun added(
        icons: List<DesktopIcon>, icon: DesktopIcon, page: Int, pages: Int, cells: Cells,
        blocked: Set<DesktopSpot> = emptySet(), near: Pair<Int, Int>? = null,
    ): List<DesktopIcon>? {
        if (icons.size >= MAX_ICONS) return null
        val order = (page until pages.coerceAtLeast(page + 1)) + (0 until page)
        for (p in order) {
            val at = freeCell(icons, p, cells, blocked, if (p == page) near else null) ?: continue
            return icons + icon.copy(page = p, x = at.first, y = at.second)
        }
        return null
    }

    /** The cell an icon sits in. */
    fun cell(i: DesktopIcon, cells: Cells): Pair<Int, Int> = cellOf(i, cells)

    /**
     * Every icon on a cell of its own: an icon on a module's or widget's cell, or sharing one with an earlier icon, moves
     * to the nearest free cell of its screen (then of another screen). Icons already fine never move (idempotent).
     */
    fun settled(layout: HomeLayout): List<DesktopIcon> {
        val cells = Cells(layout.gridColumns, layout.gridRows)
        val blocked = blocked(layout)
        val pages = layout.pages.coerceAtLeast(1)
        val kept = ArrayList<DesktopIcon>()
        val moving = ArrayList<DesktopIcon>()
        val held = HashSet<DesktopSpot>()
        for (i in layout.desktop) {
            val snappedIcon = snapped(i.x, i.y, cells).let { (x, y) -> i.copy(x = x, y = y) }
            val spot = i.page to cellOf(snappedIcon, cells)
            if (spot !in blocked && spot !in held) { held += spot; kept += snappedIcon } else moving += snappedIcon
        }
        var out: List<DesktopIcon> = kept
        for (i in moving) {
            val placed = added(out, i, i.page.coerceIn(0, pages - 1), pages, cells, blocked, cellOf(i, cells))
            // A home with no free cell left: the icon keeps its place until room opens (it is drawn under nothing new).
            out = placed ?: (out + i)
        }
        val order = layout.desktop.map { it.id }
        return out.sortedBy { order.indexOf(it.id) }
    }

    /**
     * The icons [ids] moved by ([dx], [dy]) (parts of a screen), each kept on its screen; snapped to cells when [snap].
     * With snapping, an icon never lands on a cell another (unmoved) icon holds: it takes the nearest free one.
     */
    fun moved(icons: List<DesktopIcon>, ids: Set<String>, dx: Float, dy: Float, snap: Boolean, cells: Cells, blocked: Set<DesktopSpot> = emptySet()): List<DesktopIcon> {
        val still = icons.filter { it.id !in ids }
        val taken = HashSet<Pair<Int, Pair<Int, Int>>>().apply { addAll(blocked); still.forEach { add(it.page to cellOf(it, cells)) } }
        return icons.map { i ->
            if (i.id !in ids) return@map i
            val (cx, cy) = clamped(i.x + dx, i.y + dy, cells)
            if (!snap) return@map i.copy(x = cx, y = cy)
            val (sx, sy) = snapped(cx, cy, cells)
            var cell = Math.round(sx / cells.w) to Math.round(sy / cells.h)
            if ((i.page to cell) in taken) {
                // The nearest free cell, by distance.
                val free = (0 until cells.rows).flatMap { r -> (0 until cells.cols).map { c -> c to r } }.filter { (i.page to it) !in taken }
                cell = free.minByOrNull { (c, r) -> (c - cell.first) * (c - cell.first) + (r - cell.second) * (r - cell.second) } ?: cell
            }
            taken += i.page to cell
            i.copy(x = cell.first * cells.w, y = cell.second * cells.h)
        }
    }

    /** The icons whose cell touches the box ([left], [top]) – ([right], [bottom]) on [page] (lasso selection). */
    fun inBox(icons: List<DesktopIcon>, page: Int, left: Float, top: Float, right: Float, bottom: Float, cells: Cells): Set<String> {
        val l = minOf(left, right); val r = maxOf(left, right); val t = minOf(top, bottom); val b = maxOf(top, bottom)
        return icons.filter { it.page == page && it.x < r && it.x + cells.w > l && it.y < b && it.y + cells.h > t }.mapTo(HashSet()) { it.id }
    }

    /** Tidied by name: each screen's icons laid out in reading order, cell by cell. */
    fun arranged(icons: List<DesktopIcon>, cells: Cells, blocked: Set<DesktopSpot> = emptySet(), label: (DesktopIcon) -> String): List<DesktopIcon> {
        val out = ArrayList<DesktopIcon>()
        icons.groupBy { it.page }.forEach { (page, list) ->
            // Reading order over the cells that modules and widgets leave free.
            val free = (0 until cells.rows).flatMap { r -> (0 until cells.cols).map { c -> c to r } }.filter { (page to it) !in blocked }
            list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, label)).forEachIndexed { n, i ->
                val (c, r) = free.getOrNull(n) ?: cellOf(i, cells)
                out += i.copy(x = c * cells.w, y = r * cells.h)
            }
        }
        val order = icons.map { it.id }
        return out.sortedBy { order.indexOf(it.id) }
    }

    fun sanitized(icons: List<DesktopIcon>, pages: Int): List<DesktopIcon> = icons.distinctBy { it.id }.take(MAX_ICONS)
        .filter { (it.kind == FILE && !it.uri.isNullOrBlank()) || (it.kind != FILE && it.app != null) }
        .map { it.copy(page = it.page.coerceIn(0, (pages - 1).coerceAtLeast(0)), x = it.x.coerceIn(0f, 1f), y = it.y.coerceIn(0f, 1f), name = it.name.take(80)) }
}
