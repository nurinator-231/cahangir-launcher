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
        null -> SpanSpec(1, 1, columns, rows, 1, 1)
    }

    /** Visible, placed, known modules except [exceptId]. */
    private fun occupied(layout: HomeLayout, exceptId: String?): List<GridRect> =
        layout.modules.filter { it.id != exceptId && it.visible && it.moduleType != null && it.isPlaced }.map { it.rect }

    fun canPlace(layout: HomeLayout, id: String?, rect: GridRect): Boolean =
        rect.fitsIn(layout.gridColumns, layout.totalRows) && occupied(layout, id).none { it.overlaps(rect) }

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
            else if (m.rect.fitsIn(cols, bottom) && kept.none { it.overlaps(m.rect) }) { kept += m.rect; m }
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
        return current
    }

    /** Moves module [id] to ([col], [row]) if that is valid; otherwise returns the layout unchanged. */
    fun move(layout: HomeLayout, id: String, col: Int, row: Int): HomeLayout {
        val m = layout.modules.firstOrNull { it.id == id } ?: return layout
        val rect = GridRect(col, row, m.colSpan, m.rowSpan)
        return if (canPlace(layout, id, rect)) layout.update(id) { it.copy(col = col, row = row) } else layout
    }

    /** Resizes module [id] within its type's limits if that is valid; otherwise unchanged. */
    fun resize(layout: HomeLayout, id: String, colSpan: Int, rowSpan: Int): HomeLayout {
        val m = layout.modules.firstOrNull { it.id == id } ?: return layout
        val s = spec(m.moduleType, layout.gridColumns, layout.gridRows)
        val rect = GridRect(m.col, m.row, colSpan.coerceIn(s.minCols, s.maxCols), rowSpan.coerceIn(s.minRows, s.maxRows))
        return if (canPlace(layout, id, rect)) layout.update(id) { it.copy(colSpan = rect.colSpan, rowSpan = rect.rowSpan) } else layout
    }

    /** Puts every module back to its default size, stacked from the top (the "restore layout" action). */
    fun reflow(layout: HomeLayout): HomeLayout =
        place(layout.copy(modules = layout.modules.map { it.copy(col = -1, row = -1, colSpan = 0, rowSpan = 0) }))
}
