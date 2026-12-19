package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------------------------
// Applications Panel (the app grid on the home screen)
// ---------------------------------------------------------------------------------------------

/**
 * The signature app grid on home. It always ends with the All apps tile, which is a real grid
 * item: a panel of `columns × rows` positions holds `columns × rows − 1` chosen apps plus the tile.
 * The tile is always the last item, so it cannot be lost by removing shortcuts.
 */
@Serializable
data class AppsPanelConfig(
    /** Ordered. Uninstalled apps are hidden, not deleted (they return when reinstalled). */
    val apps: List<AppKey> = emptyList(),
    /** Whether the first-run suggestion has happened. */
    val initialized: Boolean = false,
    val columns: Int = 4,
    val rows: Int = 2,
    val iconSizeDp: Float = 52f,
    val rowSpacingDp: Float = 8f,
    val showLabels: Boolean = true,
    val labelSizeSp: Float = 12f,
    /** "Your applications" title with its Edit link. Off by default (schema 4); switchable in Settings. */
    val showHeader: Boolean = false,
    val background: SurfaceStyle = SurfaceStyle.GLASS,
    val backgroundOpacity: Float = 1f,
    val cornerRadiusDp: Float = 28f,
    val elevationDp: Float = 0f,
    /** Where the All apps tile sits: the first or (default) the last grid cell. Always a fixed, predictable place. */
    val tileFirst: Boolean = false,
) {
    /** Total grid positions, including the All apps tile. */
    val capacity: Int get() = columns * rows

    /** Positions available for chosen apps. */
    val appSlots: Int get() = capacity - 1

    fun sanitized() = copy(
        apps = apps.distinct().take(MAX_STORED_APPS),
        columns = columns.coerceIn(MIN_COLUMNS, MAX_COLUMNS),
        rows = rows.coerceIn(MIN_ROWS, MAX_ROWS),
        iconSizeDp = iconSizeDp.clampTo(36f, 68f, 52f),
        rowSpacingDp = rowSpacingDp.clampTo(0f, 24f, 8f),
        labelSizeSp = labelSizeSp.clampTo(9f, 14f, 12f),
        backgroundOpacity = backgroundOpacity.clampTo(0f, 1f, 1f),
        cornerRadiusDp = cornerRadiusDp.clampTo(0f, 40f, 28f),
        elevationDp = elevationDp.clampTo(0f, 16f, 0f),
    )

    /** Chosen apps that resolve to installed apps, in order, limited to [appSlots]. */
    fun visibleApps(installed: Set<AppKey>): List<AppKey> = apps.filter { it in installed }.take(appSlots)

    fun add(key: AppKey, installed: Set<AppKey>): ListEdit<AppsPanelConfig> = when {
        key in apps -> ListEdit.AlreadyPresent
        visibleApps(installed).size >= appSlots -> ListEdit.Full
        else -> ListEdit.Changed(copy(apps = apps + key, initialized = true))
    }

    fun remove(key: AppKey) = copy(apps = apps - key, initialized = true)

    fun move(key: AppKey, delta: Int, installed: Set<AppKey>) =
        copy(apps = apps.movedAmongVisible(key, delta, visibleApps(installed)))

    companion object {
        const val MIN_COLUMNS = 3
        const val MAX_COLUMNS = 6
        const val MIN_ROWS = 1
        const val MAX_ROWS = 4
        private const val MAX_STORED_APPS = 40
    }
}

/** Result of adding to a bounded app list. */
sealed interface ListEdit<out T> {
    data class Changed<T>(val value: T) : ListEdit<T>
    data object AlreadyPresent : ListEdit<Nothing>
    data object Full : ListEdit<Nothing>
}

/** Moves [key] by [delta] among the [visible] entries; hidden entries keep their slots. */
internal fun List<AppKey>.movedAmongVisible(key: AppKey, delta: Int, visible: List<AppKey>): List<AppKey> {
    val target = visible.getOrNull(visible.indexOf(key) + delta) ?: return this
    val from = indexOf(key)
    val to = indexOf(target)
    if (from < 0 || to < 0 || visible.indexOf(key) < 0) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

// ---------------------------------------------------------------------------------------------
// Full-screen Applications
// ---------------------------------------------------------------------------------------------

/** Persisted by name: never rename constants. CUSTOM = the user's own arrangement ([AppsScreenConfig.order]). */
@Serializable
enum class AppSort { ALPHABETICAL, RECENTLY_INSTALLED, CUSTOM }

/**
 * A named group of apps in All apps. Apps that are uninstalled stay listed (hidden) and return on reinstall.
 * A folder can sit inside another one ([parent], up to [AppsScreenConfig.MAX_FOLDER_DEPTH] levels); only top-level
 * folders are cells of the grid.
 */
@Serializable
data class AppFolder(val id: String, val name: String, val apps: List<AppKey> = emptyList(), val parent: String? = null)

@Serializable
data class AppsScreenConfig(
    /** 0 = automatic (as many as fit at the icon size). */
    val columns: Int = 0,
    val iconSizeDp: Float = 52f,
    val showLabels: Boolean = true,
    val sort: AppSort = AppSort.ALPHABETICAL,
    /** Category chips from the system's app categories (Games, Social, ...). */
    val showCategories: Boolean = true,
    /** Hidden from All apps and search; still installed and still launchable from elsewhere. */
    val hiddenApps: List<AppKey> = emptyList(),
    /** 0 = as many rows per page as fit the screen. */
    val rows: Int = 0,
    val folders: List<AppFolder> = emptyList(),
    /** The user's arrangement (used when [sort] is CUSTOM): item ids, see [appId] and [folderId]. */
    val order: List<String> = emptyList(),
    /** Games get their own place (a Games tile and chip) and are left out of the main grid. */
    val separateGames: Boolean = true,
    /** Apps the user marked as games, and system "games" the user says are not games. */
    val markedGames: List<AppKey> = emptyList(),
    val unmarkedGames: List<AppKey> = emptyList(),
    /** While an app is dragged, "Home panel" and "Dock" targets appear at the top to drop it on. */
    val dropToHome: Boolean = true,
) {
    /** A game by the system category (`ApplicationInfo.CATEGORY_GAME` = 0) unless the user overrode it. */
    fun isGame(key: AppKey, category: Int): Boolean =
        key in markedGames || (category == CATEGORY_GAME && key !in unmarkedGames)

    fun toggleGame(key: AppKey, category: Int): AppsScreenConfig =
        if (isGame(key, category)) copy(markedGames = markedGames - key, unmarkedGames = (unmarkedGames + key).distinct())
        else copy(markedGames = (markedGames + key).distinct(), unmarkedGames = unmarkedGames - key)

    fun setGame(key: AppKey, category: Int, game: Boolean): AppsScreenConfig =
        if (isGame(key, category) == game) this else toggleGame(key, category)

    /**
     * Drag-and-drop: [dragged] dropped onto [target] (both apps) creates a folder named [name] in
     * [target]'s place holding both, as on One UI. Switches to the custom arrangement.
     */
    fun createFolderFrom(id: String, name: String, dragged: AppKey, target: AppKey, displayed: List<String>): AppsScreenConfig {
        if (dragged == target) return this
        val base = withoutInFolders(dragged).let { it.withoutInFolders(target) }
        val position = displayed.indexOf(appId(target)).takeIf { it >= 0 } ?: displayed.size
        val newOrder = displayed.toMutableList().apply {
            val draggedAt = indexOf(appId(dragged))
            remove(appId(dragged))
            remove(appId(target))
            add((if (draggedAt in 0 until position) position - 1 else position).coerceIn(0, size), folderId(id))
        }
        return base.copy(folders = base.folders + AppFolder(id, name, listOf(target, dragged)), order = newOrder, sort = AppSort.CUSTOM)
    }

    fun sanitized(): AppsScreenConfig {
        val seen = HashSet<AppKey>()
        val distinct = folders.distinctBy { it.id }.take(MAX_FOLDERS)
        val ids = distinct.mapTo(HashSet()) { it.id }
        val cleanFolders = distinct.map { f ->
            // An app belongs to at most one folder (the first one that lists it).
            f.copy(name = f.name.replace('\n', ' ').trim().take(MAX_FOLDER_NAME).ifEmpty { DEFAULT_FOLDER_NAME }, apps = f.apps.filter { seen.add(it) },
                parent = f.parent?.takeIf { it in ids && it != f.id })
        }.let { list ->
            // No loops and no deeper than MAX_FOLDER_DEPTH: such a folder goes back to the top level.
            val byId = list.associateBy { it.id }
            list.map { f -> if (f.parent != null && chainDepth(f.id, byId) == null) f.copy(parent = null) else f }
        }
        return copy(
            columns = if (columns == 0) 0 else columns.coerceIn(MIN_COLUMNS, MAX_COLUMNS),
            rows = if (rows == 0) 0 else rows.coerceIn(MIN_ROWS, MAX_ROWS),
            iconSizeDp = iconSizeDp.clampTo(40f, 64f, 52f),
            hiddenApps = hiddenApps.distinct().take(MAX_HIDDEN),
            folders = cleanFolders,
            order = order.distinct().take(MAX_ORDER),
            markedGames = markedGames.distinct().take(MAX_HIDDEN),
            unmarkedGames = unmarkedGames.distinct().take(MAX_HIDDEN),
        )
    }

    fun toggleHidden(key: AppKey) = copy(hiddenApps = if (key in hiddenApps) hiddenApps - key else hiddenApps + key)

    fun folderOf(key: AppKey): AppFolder? = folders.firstOrNull { key in it.apps }

    fun folder(id: String): AppFolder? = folders.firstOrNull { it.id == id }

    /** The folders directly inside [id]. */
    fun subfolders(id: String): List<AppFolder> = folders.filter { it.parent == id }

    /** [id] and every folder above it, top-level last. */
    fun pathOf(id: String): List<AppFolder> {
        val out = ArrayList<AppFolder>()
        var next: AppFolder? = folder(id)
        while (next != null && out.size <= MAX_FOLDER_DEPTH) {
            val f: AppFolder = next
            if (out.any { it.id == f.id }) break
            out += f
            next = f.parent?.let { p -> folder(p) }
        }
        return out
    }

    /** How many levels of folders lie under [id] (0 = none). */
    private fun height(id: String, guard: Int = 0): Int =
        if (guard > MAX_FOLDER_DEPTH) 0 else subfolders(id).maxOfOrNull { 1 + height(it.id, guard + 1) } ?: 0

    private fun isUnder(id: String, ancestor: String): Boolean = pathOf(id).drop(1).any { it.id == ancestor }

    /** Whether folder [child] may go inside [into] (no loop, at most [MAX_FOLDER_DEPTH] levels in all). */
    fun canNest(child: String, into: String): Boolean {
        if (child == into || folder(child) == null || folder(into) == null || isUnder(into, child)) return false
        return pathOf(into).size + 1 + height(child) <= MAX_FOLDER_DEPTH
    }

    /** Puts folder [child] (with everything in it) inside [into]; it leaves the grid. */
    fun nestFolder(child: String, into: String): AppsScreenConfig {
        if (!canNest(child, into)) return this
        return copy(folders = folders.map { if (it.id == child) it.copy(parent = into) else it }, order = order - folderId(child))
    }

    /** Takes folder [id] out to the top level, right after the top-level folder it was in. */
    fun unnestFolder(id: String): AppsScreenConfig {
        val f = folder(id) ?: return this
        if (f.parent == null) return this
        val top = pathOf(id).last()
        val at = order.indexOf(folderId(top.id))
        val newOrder = (order - folderId(id)).toMutableList().apply { if (at >= 0) add((at + 1).coerceAtMost(size), folderId(id)) else add(folderId(id)) }
        return copy(folders = folders.map { if (it.id == id) it.copy(parent = null) else it }, order = newOrder)
    }

    /** A new, empty folder inside [parent] (kept while empty, so it can be filled). */
    fun createSubfolder(parent: String, id: String, name: String): AppsScreenConfig {
        if (folder(parent) == null || folders.size >= MAX_FOLDERS || pathOf(parent).size >= MAX_FOLDER_DEPTH) return this
        return copy(folders = folders + AppFolder(id, name.trim().take(MAX_FOLDER_NAME).ifEmpty { DEFAULT_FOLDER_NAME }, parent = parent))
    }

    /**
     * Moves the item [id] to [toIndex] within [displayed] (the ids in the order currently shown)
     * and switches to the custom arrangement, so what the user sees is exactly what is kept.
     */
    fun moveItem(displayed: List<String>, id: String, toIndex: Int): AppsScreenConfig {
        val from = displayed.indexOf(id)
        if (from < 0) return this
        val list = displayed.toMutableList().apply { removeAt(from) }
        list.add(toIndex.coerceIn(0, list.size), id)
        return copy(order = list, sort = AppSort.CUSTOM)
    }

    /** Creates folder [id] named [name] holding [first], placed where [first] was. */
    fun createFolder(id: String, name: String, first: AppKey, displayed: List<String>): AppsScreenConfig {
        val base = withoutInFolders(first)
        val position = displayed.indexOf(appId(first)).takeIf { it >= 0 } ?: displayed.size
        val newOrder = displayed.toMutableList().apply {
            remove(appId(first))
            add(position.coerceAtMost(size), folderId(id))
        }
        return base.copy(folders = base.folders + AppFolder(id, name, listOf(first)), order = newOrder)
    }

    fun addToFolder(id: String, key: AppKey): AppsScreenConfig {
        if (folders.none { it.id == id }) return this
        val base = withoutInFolders(key)
        return base.copy(
            folders = base.folders.map { if (it.id == id) it.copy(apps = it.apps + key) else it },
            order = base.order - appId(key),
        )
    }

    /**
     * Takes [key] out of its folder and places it right after the folder. An emptied folder is deleted. From a folder
     * inside another one, the app goes up one level, into that one.
     */
    fun removeFromFolder(key: AppKey): AppsScreenConfig {
        val folder = folderOf(key) ?: return this
        folder.parent?.let { up -> if (folder(up) != null) return copy(folders = folders.map { f ->
            when (f.id) { folder.id -> f.copy(apps = f.apps - key); up -> f.copy(apps = f.apps + key); else -> f }
        }) }
        val rest = folder.apps - key
        val at = order.indexOf(folderId(folder.id))
        val newOrder = order.toMutableList().apply { if (at >= 0) add(at + 1, appId(key)) else add(appId(key)) }
        return if (rest.isEmpty() && subfolders(folder.id).isEmpty()) {
            copy(folders = folders - folder, order = newOrder - folderId(folder.id))
        } else {
            copy(folders = folders.map { if (it.id == folder.id) it.copy(apps = rest) else it }, order = newOrder)
        }
    }

    /** Inside folder [id]: [key] takes [target]'s place (drag-and-drop in the open folder). */
    fun moveInFolder(id: String, key: AppKey, target: AppKey): AppsScreenConfig = copy(
        folders = folders.map { f ->
            if (f.id != id) f else with(IconMoves) { f.copy(apps = f.apps.placedAt(key, target)) }
        },
    )

    fun renameFolder(id: String, name: String) = copy(folders = folders.map { if (it.id == id) it.copy(name = name) else it })

    /**
     * Deletes the folder; its apps return to the grid in its place. Nothing is uninstalled. A folder inside another one
     * gives its apps and folders to that one; the folders inside a top-level folder become top-level folders.
     */
    fun deleteFolder(id: String): AppsScreenConfig {
        val folder = folders.firstOrNull { it.id == id } ?: return this
        val up = folder.parent?.let(::folder)
        if (up != null) return copy(folders = (folders - folder).map { f ->
            when {
                f.id == up.id -> f.copy(apps = f.apps + folder.apps)
                f.parent == id -> f.copy(parent = up.id)
                else -> f
            }
        })
        val children = subfolders(id)
        if (children.isNotEmpty()) {
            val at = order.indexOf(folderId(id))
            val newOrder = order.toMutableList().apply {
                if (at >= 0) { removeAt(at); addAll(at, folder.apps.map(::appId) + children.map { folderId(it.id) }) }
            }
            return copy(folders = (folders - folder).map { if (it.parent == id) it.copy(parent = null) else it }, order = newOrder)
        }
        val at = order.indexOf(folderId(id))
        val newOrder = order.toMutableList().apply {
            if (at >= 0) { removeAt(at); addAll(at, folder.apps.map(::appId)) }
        }
        return copy(folders = folders - folder, order = newOrder)
    }

    internal fun withoutInFolders(key: AppKey) = copy(
        // A folder emptied of apps goes, unless folders sit inside it or it sits inside one (those are kept to be filled).
        folders = folders.mapNotNull { f ->
            if (key !in f.apps) f else f.copy(apps = f.apps - key).takeIf { it.apps.isNotEmpty() || it.parent != null || folders.any { c -> c.parent == f.id } }
        },
    ).let { c -> c.copy(order = c.order.filter { !it.startsWith(FOLDER_PREFIX) || c.folders.any { f -> folderId(f.id) == it } }) }

    companion object {
        const val MIN_COLUMNS = 3
        const val MAX_COLUMNS = 6
        const val MIN_ROWS = 3
        const val MAX_ROWS = 8
        const val MAX_FOLDER_NAME = 40
        /** Folders inside folders: at most this many levels, the top-level folder included. */
        const val MAX_FOLDER_DEPTH = 3

        /** Levels from [id] up to its top-level folder (1 = top level), or null on a loop or past [MAX_FOLDER_DEPTH]. */
        internal fun chainDepth(id: String, byId: Map<String, AppFolder>): Int? {
            var depth = 1
            var f = byId[id] ?: return null
            val seen = HashSet<String>()
            while (true) {
                if (!seen.add(f.id) || depth > MAX_FOLDER_DEPTH) return null
                val p = f.parent ?: return depth
                f = byId[p] ?: return depth
                depth++
            }
        }
        const val DEFAULT_FOLDER_NAME = "Folder"
        private const val MAX_HIDDEN = 300
        private const val MAX_FOLDERS = 100
        private const val MAX_ORDER = 2000
        private const val APP_PREFIX = "a:"
        private const val FOLDER_PREFIX = "f:"
        /** The Games tile's id in the grid and in [order]. */
        const val GAMES_ID = "g:games"
        /** `ApplicationInfo.CATEGORY_GAME` (kept here so this file stays pure Kotlin). */
        const val CATEGORY_GAME = 0

        fun appId(key: AppKey) = APP_PREFIX + key.encode()
        fun folderId(id: String) = FOLDER_PREFIX + id
        fun isFolderId(id: String) = id.startsWith(FOLDER_PREFIX)
        fun folderIdOf(itemId: String) = itemId.removePrefix(FOLDER_PREFIX)
    }
}

// ---------------------------------------------------------------------------------------------
// Row distribution (dock and any wrapping row of items)
// ---------------------------------------------------------------------------------------------

/**
 * Distributes items into balanced rows. Item size is never part of the calculation's output:
 * the caller keeps the configured icon size, and when items don't fit, rows are added.
 *
 * Preferred distribution in [DockRowMode.AUTO] (when the width allows):
 * 1–5 → one row, 6 → 3+3, 7 → 4+3, 8 → 4+4, 9 → 5+4, 10 → 5+5.
 */
object DockRows {
    const val PREFERRED_PER_ROW = 5

    /** How many cells of [cellWidthDp] fit in [availableWidthDp] (at least 1). */
    fun perRow(availableWidthDp: Float, cellWidthDp: Float): Int =
        if (cellWidthDp <= 0f || availableWidthDp.isNaN()) 1 else (availableWidthDp / cellWidthDp).toInt().coerceAtLeast(1)

    /** Number of rows for [itemCount] items when at most [maxFit] fit on one row. */
    fun rowCount(itemCount: Int, maxFit: Int, mode: DockRowMode): Int {
        if (itemCount <= 0) return 0
        val fit = maxFit.coerceAtLeast(1)
        val minimum = ceilDiv(itemCount, fit)
        val wanted = when (mode) {
            DockRowMode.AUTO -> ceilDiv(itemCount, minOf(PREFERRED_PER_ROW, fit))
            DockRowMode.ONE_ROW -> 1
            DockRowMode.TWO_ROWS -> minOf(2, itemCount)
        }
        return maxOf(wanted, minimum)
    }

    /** Splits [itemCount] items into [rows] rows whose sizes differ by at most one (larger rows first). */
    fun balanced(itemCount: Int, rows: Int): List<IntRange> {
        if (itemCount <= 0 || rows <= 0) return emptyList()
        val r = minOf(rows, itemCount)
        val base = itemCount / r
        val extra = itemCount % r
        var start = 0
        return List(r) { i ->
            val size = base + if (i < extra) 1 else 0
            (start until start + size).also { start += size }
        }
    }

    /** Balanced rows of at most [perRow] items (e.g. 10 items, 7 per row → 5 + 5). */
    fun split(itemCount: Int, perRow: Int): List<IntRange> =
        balanced(itemCount, ceilDiv(itemCount, perRow.coerceAtLeast(1)))

    fun layout(itemCount: Int, availableWidthDp: Float, cellWidthDp: Float, mode: DockRowMode): List<IntRange> =
        balanced(itemCount, rowCount(itemCount, perRow(availableWidthDp, cellWidthDp), mode))

    /**
     * One row, as on One UI: the icon size that lets [itemCount] items share [availableWidthDp]. Never larger than
     * the chosen [iconDp]; shrinks as apps are added, down to [MIN_ONE_ROW_ICON_DP]. [cellExtraDp] is the space each
     * item needs around its icon (touch padding + spacing).
     */
    fun oneRowIconDp(itemCount: Int, availableWidthDp: Float, iconDp: Float, cellExtraDp: Float): Float {
        if (itemCount <= 0 || availableWidthDp.isNaN() || availableWidthDp <= 0f) return iconDp
        val fit = availableWidthDp / itemCount - cellExtraDp
        return minOf(iconDp, fit).coerceAtLeast(MIN_ONE_ROW_ICON_DP)
    }

    const val MIN_ONE_ROW_ICON_DP = 24f

    private fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b
}
