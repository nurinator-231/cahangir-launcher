package com.cahangir.launcher.core.config

/** A rectangle of home-grid cells. */
data class GridRect(val col: Int, val row: Int, val colSpan: Int, val rowSpan: Int) {
    val right: Int get() = col + colSpan
    val bottom: Int get() = row + rowSpan
    fun overlaps(o: GridRect) = col < o.right && o.col < right && row < o.bottom && o.row < bottom
    fun fitsIn(columns: Int, rows: Int) = col >= 0 && row >= 0 && colSpan > 0 && rowSpan > 0 && right <= columns && bottom <= rows
}

/** Allowed sizes of a module on the grid (cells). */
data class SpanSpec(val minCols: Int, val minRows: Int, val maxCols: Int, val maxRows: Int, val defCols: Int, val defRows: Int)

/**
 * The free-layout home grid, One UI style: every module has a position and size in cells, can be
 * moved and resized in edit mode, and never overlaps another. Pure logic, unit-tested.
 */
object HomeGrid {
    const val DEFAULT_COLUMNS = 4
    const val DEFAULT_ROWS = 6
    const val MIN_COLUMNS = 4
    const val MAX_COLUMNS = 5
    const val MIN_ROWS = 4
    const val MAX_ROWS = 8
    const val MAX_PAGES = 3

    fun spec(type: ModuleType?, columns: Int, rows: Int): SpanSpec = when (type) {
        ModuleType.CLOCK -> SpanSpec(2, 1, columns, 3, columns, 2)
        ModuleType.FOCUS -> SpanSpec(2, 1, columns, 2, columns, 1)
        ModuleType.ASSISTANT -> SpanSpec(1, 1, columns, 1, columns, 1)
        ModuleType.APPS_PANEL -> SpanSpec(2, 1, columns, rows, columns, 2)
        // 1×1: a ring alone; 2+ wide: words beside it; 2 rows: the day's ribbon too.
        ModuleType.DAY_TIME -> SpanSpec(1, 1, columns, 2, minOf(2, columns), 1)
        ModuleType.NEXT_UP -> SpanSpec(1, 1, columns, 2, minOf(2, columns), 1)
        // Lists: 2×2 by default (four rows fit), up to the whole page; 1 row = only the first.
        ModuleType.AGENDA -> SpanSpec(2, 1, columns, rows, minOf(2, columns), 2)
        ModuleType.NEXT_LESSON -> SpanSpec(1, 1, columns, 2, minOf(2, columns), 1)
        ModuleType.TASKS -> SpanSpec(2, 1, columns, rows, minOf(2, columns), 2)
        ModuleType.OCCASIONS -> SpanSpec(2, 1, columns, 3, minOf(2, columns), 2)
        null -> SpanSpec(1, 1, columns, rows, 1, 1)
    }

    /** Visible, placed, known modules and placed widgets, except [exceptId] (a module id or a widget's [HomeWidget.gridId]). */
    private fun occupied(layout: HomeLayout, exceptId: String?): List<GridRect> =
        layout.modules.filter { it.id != exceptId && it.visible && it.moduleType != null && it.isPlaced }.map { it.rect } +
            layout.widgets.filter { it.gridId != exceptId && it.isPlaced }.map { it.rect }

    /** The cells the visible, placed modules and widgets cover (desktop icons keep out of them). */
    fun occupiedRects(layout: HomeLayout): List<GridRect> = occupied(layout, null)

    /** The allowed spans of the item [id] (module or widget), or null when there is no such item. */
    fun specOf(layout: HomeLayout, id: String): SpanSpec? {
        layout.widgets.firstOrNull { it.gridId == id }?.let { return it.spec(layout.gridColumns, layout.gridRows) }
        val m = layout.modules.firstOrNull { it.id == id } ?: return null
        return spec(m.moduleType, layout.gridColumns, layout.gridRows)
    }

    private fun rectOf(layout: HomeLayout, id: String): GridRect? =
        layout.widgets.firstOrNull { it.gridId == id }?.rect ?: layout.modules.firstOrNull { it.id == id }?.rect

    private fun setRect(layout: HomeLayout, id: String, r: GridRect): HomeLayout =
        if (layout.widgets.any { it.gridId == id }) layout.updateWidget(id) { it.copy(col = r.col, row = r.row, colSpan = r.colSpan, rowSpan = r.rowSpan) }
        else layout.update(id) { it.copy(col = r.col, row = r.row, colSpan = r.colSpan, rowSpan = r.rowSpan) }

    /** True when [r] lies on one home screen: an item never runs over a screen's edge (it would be cut in two). */
    fun onOnePage(r: GridRect, rows: Int): Boolean = rows <= 0 || r.row / rows == (r.bottom - 1) / rows

    fun canPlace(layout: HomeLayout, id: String?, rect: GridRect): Boolean =
        rect.fitsIn(layout.gridColumns, layout.totalRows) && onOnePage(rect, layout.gridRows) && occupied(layout, id).none { it.overlaps(rect) }

    /** First free space of [colSpan]×[rowSpan], scanning rows top to bottom, then columns. */
    fun findFree(layout: HomeLayout, id: String?, colSpan: Int, rowSpan: Int): GridRect? {
        for (r in 0..layout.totalRows - rowSpan) for (c in 0..layout.gridColumns - colSpan) {
            val rect = GridRect(c, r, colSpan, rowSpan)
            if (canPlace(layout, id, rect)) return rect
        }
        return null
    }

    /**
     * Makes the layout valid and idempotent: modules keep their place if it is still valid
     * (earlier modules win conflicts); others (new, or from an older config without positions)
     * go to the first free space at their default size, shrinking towards their minimum if needed.
     * Hidden modules keep their stored rect but don't occupy space.
     */
    fun place(layout: HomeLayout): HomeLayout {
        val cols = layout.gridColumns
        val rows = layout.gridRows // a module is at most one screen tall
        val bottom = layout.totalRows
        var current = layout.copy(modules = layout.modules.map { m ->
            val s = spec(m.moduleType, cols, rows)
            if (!m.isPlaced) m else m.copy(colSpan = m.colSpan.coerceIn(s.minCols, s.maxCols), rowSpan = m.rowSpan.coerceIn(s.minRows, s.maxRows))
        })
        // Pass 1: drop invalid placements (out of bounds or overlapping an earlier module).
        val kept = ArrayList<GridRect>()
        current = current.copy(modules = current.modules.map { m ->
            if (!m.visible || m.moduleType == null || !m.isPlaced) m
            else if (m.rect.fitsIn(cols, bottom) && onOnePage(m.rect, rows) && kept.none { it.overlaps(m.rect) }) { kept += m.rect; m }
            else m.copy(col = -1, row = -1)
        })
        // Pass 2: place everything visible that has no valid place.
        for (m in current.modules) {
            if (!m.visible || m.moduleType == null || m.col >= 0) continue
            val s = spec(m.moduleType, cols, rows)
            val wantCols = (if (m.colSpan > 0) m.colSpan else s.defCols).coerceIn(s.minCols, s.maxCols)
            val wantRows = (if (m.rowSpan > 0) m.rowSpan else s.defRows).coerceIn(s.minRows, s.maxRows)
            val rect = sequence {
                yield(wantCols to wantRows)
                for (h in wantRows downTo s.minRows) for (w in wantCols downTo s.minCols) yield(w to h)
            }.firstNotNullOfOrNull { (w, h) -> findFree(current, m.id, w, h) }
            if (rect != null) {
                current = current.update(m.id) { it.copy(col = rect.col, row = rect.row, colSpan = rect.colSpan, rowSpan = rect.rowSpan) }
            }
        }
        // Widgets after modules (modules win conflicts): keep a valid place, clamp to the app's limits, else first free space.
        current = current.copy(widgets = current.widgets.map { w ->
            val ws = w.spec(cols, rows)
            if (!w.isPlaced) w else w.copy(colSpan = w.colSpan.coerceIn(ws.minCols, ws.maxCols), rowSpan = w.rowSpan.coerceIn(ws.minRows, ws.maxRows))
        })
        val taken = ArrayList(current.modules.filter { it.visible && it.moduleType != null && it.isPlaced }.map { it.rect })
        current = current.copy(widgets = current.widgets.map { w ->
            if (w.isPlaced && w.rect.fitsIn(cols, bottom) && onOnePage(w.rect, rows) && taken.none { it.overlaps(w.rect) }) { taken += w.rect; w }
            else w.copy(col = -1, row = -1)
        })
        for (w in current.widgets) {
            if (w.col >= 0) continue
            val ws = w.spec(cols, rows)
            val wantCols = (if (w.colSpan > 0) w.colSpan else ws.defCols).coerceIn(ws.minCols, ws.maxCols)
            val wantRows = (if (w.rowSpan > 0) w.rowSpan else ws.defRows).coerceIn(ws.minRows, ws.maxRows)
            val rect = sequence {
                yield(wantCols to wantRows)
                for (h in wantRows downTo ws.minRows) for (c in wantCols downTo ws.minCols) yield(c to h)
            }.firstNotNullOfOrNull { (c, h) -> findFree(current, w.gridId, c, h) }
            if (rect != null) current = setRect(current, w.gridId, rect)
        }
        return current
    }

    /**
     * Tools / the widget picker → add [type] to home: the first screen with room (default size, then smaller down to the
     * minimum), else a new screen at the end when there is room for one. The screen it lands on is opened (not folded) so
     * it can be seen. Returns the new layout and the screen (0-based), or null when no screen has room and no screen can
     * be added.
     */
    fun addModule(layout: HomeLayout, type: ModuleType): Pair<HomeLayout, Int>? {
        val existing = layout.modules.firstOrNull { it.type == type.key }
        val base = if (existing != null) layout.update(existing.id) { it.copy(visible = true, col = -1, row = -1) }
            else layout.copy(modules = layout.modules + ModuleInstance(id = type.key, type = type.key))
        val id = existing?.id ?: type.key
        val s = spec(type, base.gridColumns, base.gridRows)
        val sizes = sequence { for (h in s.defRows downTo s.minRows) for (w in s.defCols downTo s.minCols) yield(w to h) }.toList()
        fun onPage(l: HomeLayout, page: Int): GridRect? {
            val rows = l.gridRows
            for ((w, h) in sizes) for (r in page * rows..(page + 1) * rows - h) for (c in 0..l.gridColumns - w) {
                val rect = GridRect(c, r, w, h)
                if (canPlace(l, id, rect)) return rect
            }
            return null
        }
        fun put(l: HomeLayout, page: Int, rect: GridRect): Pair<HomeLayout, Int> =
            l.update(id) { it.copy(col = rect.col, row = rect.row, colSpan = rect.colSpan, rowSpan = rect.rowSpan) }
                .let { it.copy(collapsedSections = it.collapsedSections - page) } to page
        for (p in 0 until base.pages) onPage(base, p)?.let { return put(base, p, it) }
        if (base.pages >= MAX_PAGES) return null
        val grown = insertPage(base, base.pages - 1)
        return onPage(grown, grown.pages - 1)?.let { put(grown, grown.pages - 1, it) }
    }

    /** Moves item [id] (module or widget) to ([col], [row]) if that is valid; otherwise returns the layout unchanged. */
    fun move(layout: HomeLayout, id: String, col: Int, row: Int): HomeLayout {
        val r = rectOf(layout, id) ?: return layout
        val rect = GridRect(col, row, r.colSpan, r.rowSpan)
        return if (canPlace(layout, id, rect)) setRect(layout, id, rect) else layout
    }

    /** Resizes item [id] within its limits (a module's type, a widget's app) if that is valid; otherwise unchanged. */
    fun resize(layout: HomeLayout, id: String, colSpan: Int, rowSpan: Int): HomeLayout {
        val r = rectOf(layout, id) ?: return layout
        val s = specOf(layout, id) ?: return layout
        val rect = GridRect(r.col, r.row, colSpan.coerceIn(s.minCols, s.maxCols), rowSpan.coerceIn(s.minRows, s.maxRows))
        return if (canPlace(layout, id, rect)) setRect(layout, id, rect) else layout
    }

    /** Puts every module back to its default size, stacked from the top (the "restore layout" action). */
    fun reflow(layout: HomeLayout): HomeLayout =
        place(layout.copy(modules = layout.modules.map { it.copy(col = -1, row = -1, colSpan = 0, rowSpan = 0) },
            widgets = layout.widgets.map { it.copy(col = -1, row = -1, colSpan = 0, rowSpan = 0) }))

    /**
     * The free space of [colSpan]×[rowSpan] nearest to ([col], [row]) (a long press on the home): the press cell itself
     * when the item fits there, else the closest place on the same screen, else anywhere. Null when the grid is full.
     */
    fun findFreeNear(layout: HomeLayout, id: String?, colSpan: Int, rowSpan: Int, col: Int, row: Int): GridRect? {
        val rows = layout.gridRows.coerceAtLeast(1)
        val page = (row / rows).coerceIn(0, layout.pages - 1)
        val c0 = col.coerceIn(0, (layout.gridColumns - colSpan).coerceAtLeast(0))
        // Keep the item on the pressed screen: a widget never runs over a screen's edge.
        val r0 = page * rows + (row - page * rows).coerceIn(0, (rows - rowSpan).coerceAtLeast(0))
        var best: GridRect? = null
        var bestScore = Int.MAX_VALUE
        for (r in 0..layout.totalRows - rowSpan) for (c in 0..layout.gridColumns - colSpan) {
            val rect = GridRect(c, r, colSpan, rowSpan)
            if (!canPlace(layout, id, rect)) continue
            val samePage = r / rows == page
            val score = (if (samePage) 0 else 10_000) + (c - c0) * (c - c0) + (r - r0) * (r - r0)
            if (score < bestScore) { bestScore = score; best = rect }
        }
        return best
    }

    /**
     * A new, empty home screen (section) right after screen [after]: everything on later screens moves one screen down,
     * with its section name and fold. Unchanged when the home already has [MAX_PAGES] screens.
     */
    fun insertPage(layout: HomeLayout, after: Int): HomeLayout {
        if (layout.pages >= MAX_PAGES) return layout
        val at = (after + 1).coerceIn(0, layout.pages)
        val rows = layout.gridRows
        val split = at * rows
        val names = List(maxOf(layout.pages, layout.sectionNames.size)) { layout.sectionNames.getOrNull(it).orEmpty() }.toMutableList()
        names.add(at.coerceAtMost(names.size), "")
        return layout.copy(
            pages = layout.pages + 1,
            modules = layout.modules.map { if (it.isPlaced && it.row >= split) it.copy(row = it.row + rows) else it },
            widgets = layout.widgets.map { if (it.isPlaced && it.row >= split) it.copy(row = it.row + rows) else it },
            desktop = layout.desktop.map { if (it.page >= at) it.copy(page = it.page + 1) else it },
            sectionNames = names.dropLastWhile { it.isEmpty() },
            collapsedSections = layout.collapsedSections.map { if (it >= at) it + 1 else it },
        )
    }
}


/**
 * A widget's allowed sizes in home-grid cells, from its provider's declared sizes in dp (AppWidgetProviderInfo).
 * Pure, unit-tested (WidgetSpansTest). The rules a widget's app sets are kept: it never gets smaller than its minimum
 * (or minimum-resize) size, never larger than its maximum-resize size (Android 12+), and only grows in the directions
 * its resizeMode allows; the preferred size is its target cells (Android 12+) or what its minimum size needs.
 */
object WidgetSpans {
    /** Cells needed for [dp] on cells of [cellDp]; a few dp of slack so a widget made for N cells is not pushed to N+1. */
    fun cells(dp: Int, cellDp: Float): Int = if (dp <= 0 || cellDp <= 0f) 1 else kotlin.math.max(1, kotlin.math.ceil((dp - 8) / cellDp).toInt())

    fun compute(
        minWidthDp: Int, minHeightDp: Int, minResizeWidthDp: Int, minResizeHeightDp: Int,
        maxResizeWidthDp: Int, maxResizeHeightDp: Int, targetCols: Int, targetRows: Int,
        resizeHorizontal: Boolean, resizeVertical: Boolean,
        cellWidthDp: Float, cellHeightDp: Float, columns: Int, rows: Int,
    ): SpanSpec {
        val baseC = cells(minWidthDp, cellWidthDp).coerceIn(1, columns)
        val baseR = cells(minHeightDp, cellHeightDp).coerceIn(1, rows)
        val defC = (if (targetCols > 0) targetCols else baseC).coerceIn(1, columns)
        val defR = (if (targetRows > 0) targetRows else baseR).coerceIn(1, rows)
        val minC = if (!resizeHorizontal) defC else (if (minResizeWidthDp > 0) cells(minResizeWidthDp, cellWidthDp) else baseC).coerceIn(1, defC)
        val minR = if (!resizeVertical) defR else (if (minResizeHeightDp > 0) cells(minResizeHeightDp, cellHeightDp) else baseR).coerceIn(1, defR)
        val maxC = if (!resizeHorizontal) defC else (if (maxResizeWidthDp > 0) kotlin.math.max(defC, (maxResizeWidthDp / cellWidthDp).toInt()) else columns).coerceIn(defC, columns)
        val maxR = if (!resizeVertical) defR else (if (maxResizeHeightDp > 0) kotlin.math.max(defR, (maxResizeHeightDp / cellHeightDp).toInt()) else rows).coerceIn(defR, rows)
        return SpanSpec(minC, minR, maxC, maxR, defC, defR)
    }
}

/** A cell of one home screen that the user pressed (long press on empty space): where New puts what it makes. */
data class HomeSpot(val page: Int, val col: Int, val row: Int) {
    /** The spot's row on the whole scrolling grid ([rows] rows per screen). */
    fun gridRow(rows: Int): Int = page * rows + row
}
