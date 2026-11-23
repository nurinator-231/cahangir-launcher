package com.cahangir.launcher.core.config

/**
 * An editing session over [LauncherConfig]: the Home Editor edits [draft] (which the home
 * screen renders immediately — live preview), and only "Save" persists it.
 *
 * Undo granularity: consecutive edits with the same non-null coalesce key (e.g. one slider
 * drag) collapse into a single undo step.
 */
data class ConfigEditSession(
    val original: LauncherConfig,
    val draft: LauncherConfig,
    private val undoStack: List<LauncherConfig> = emptyList(),
    private val redoStack: List<LauncherConfig> = emptyList(),
    private val lastKey: String? = null,
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val isDirty: Boolean get() = draft != original

    fun edit(coalesceKey: String?, transform: (LauncherConfig) -> LauncherConfig): ConfigEditSession {
        val next = transform(draft).sanitized()
        if (next == draft) return this
        val coalesce = coalesceKey != null && coalesceKey == lastKey
        val undo = if (coalesce) undoStack else (undoStack + draft).takeLast(MAX_UNDO)
        return copy(draft = next, undoStack = undo, redoStack = emptyList(), lastKey = coalesceKey)
    }

    fun undo(): ConfigEditSession =
        if (!canUndo) this
        else copy(draft = undoStack.last(), undoStack = undoStack.dropLast(1), redoStack = redoStack + draft, lastKey = null)

    fun redo(): ConfigEditSession =
        if (!canRedo) this
        else copy(draft = redoStack.last(), redoStack = redoStack.dropLast(1), undoStack = undoStack + draft, lastKey = null)

    companion object {
        const val MAX_UNDO = 50
        fun start(config: LauncherConfig) = ConfigEditSession(original = config, draft = config)
    }
}

/** Splits [itemCount] items into balanced rows of at most [perRow] (e.g. 10 items, 7 per row → 5 + 5). */
object DockRows {
    fun perRow(availableWidthDp: Float, cellWidthDp: Float): Int =
        if (cellWidthDp <= 0f) 1 else (availableWidthDp / cellWidthDp).toInt().coerceAtLeast(1)

    fun split(itemCount: Int, perRow: Int): List<IntRange> {
        if (itemCount <= 0) return emptyList()
        val rows = (itemCount + perRow - 1) / perRow
        val size = (itemCount + rows - 1) / rows
        return (0 until itemCount step size).map { it until minOf(it + size, itemCount) }
    }
}
