package com.cahangir.launcher.core.model

import com.cahangir.launcher.core.config.AppFolder
import com.cahangir.launcher.core.config.AppSort
import com.cahangir.launcher.core.config.AppsScreenConfig

/** Which apps the Applications screen lists. */
sealed interface AppFilter {
    data object All : AppFilter
    /** A system app category (`ApplicationInfo.CATEGORY_*`). */
    data class Category(val id: Int) : AppFilter
    /** Only hidden apps, so they can be found and unhidden. */
    data object Hidden : AppFilter
    /** The separate Games place (system game category + the user's own marks). */
    data object Games : AppFilter
}

/**
 * Builds the Applications list: hidden apps are excluded (except under [AppFilter.Hidden]),
 * then the filter, then the search (which ranks by match quality), else the chosen sort.
 * With [separateGames], games are left out of "All" (they live under [AppFilter.Games]);
 * a search still finds them, so nothing becomes unreachable.
 * Generic so it stays a pure, unit-testable function.
 */
object AppList {
    fun <T> build(
        items: List<T>,
        query: String,
        filter: AppFilter,
        sort: AppSort,
        hidden: Set<AppKey>,
        key: (T) -> AppKey,
        label: (T) -> String,
        category: (T) -> Int,
        installedAt: (T) -> Long,
        isGame: (T) -> Boolean = { false },
        separateGames: Boolean = false,
    ): List<T> {
        val searching = query.isNotBlank()
        val pool = items.filter { item ->
            val isHidden = key(item) in hidden
            when (filter) {
                AppFilter.Hidden -> isHidden
                AppFilter.All -> !isHidden && (searching || !separateGames || !isGame(item))
                AppFilter.Games -> !isHidden && isGame(item)
                is AppFilter.Category -> !isHidden && category(item) == filter.id
            }
        }
        val sorted = when (sort) {
            AppSort.ALPHABETICAL, AppSort.CUSTOM -> pool // the repository already sorts by label
            AppSort.RECENTLY_INSTALLED -> pool.sortedByDescending(installedAt)
        }
        return AppSearch.filter(sorted, query, label)
    }

    /**
     * Categories that actually occur among the visible apps, most common first. The game category
     * is left out when games have their own place (the Games chip replaces it).
     */
    fun <T> categories(
        items: List<T>,
        hidden: Set<AppKey>,
        key: (T) -> AppKey,
        category: (T) -> Int,
        excludeGames: Boolean = false,
    ): List<Int> =
        items.asSequence()
            .filter { key(it) !in hidden && category(it) >= 0 && !(excludeGames && category(it) == AppsScreenConfig.CATEGORY_GAME) }
            .groupingBy(category).eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
}

/** One cell of the Applications grid. */
sealed interface GridCell<out T> {
    val id: String
    data class App<T>(val item: T, override val id: String) : GridCell<T>
    /** [apps] are the folder's installed, non-hidden apps, in folder order. */
    data class Folder<T>(val folder: AppFolder, val apps: List<T>) : GridCell<T> {
        override val id: String get() = AppsScreenConfig.folderId(folder.id)
    }
    /** The Games tile (only when games are separated and at least one game exists). */
    data class Games<T>(val apps: List<T>) : GridCell<T> {
        override val id: String get() = AppsScreenConfig.GAMES_ID
    }
}

object AppGrid {
    /**
     * The browsing grid (no search, "All" filter): folders as cells, apps in folders only inside
     * them, hidden apps excluded. Order: ALPHABETICAL mixes folders and apps by name, NEWEST lists
     * folders first, CUSTOM follows [AppsScreenConfig.order] and appends anything new alphabetically
     * (e.g. a freshly installed app goes to the end).
     * With [AppsScreenConfig.separateGames], games that are not in a folder move into a Games tile,
     * which comes first unless the user placed it (CUSTOM order).
     */
    fun <T> build(
        items: List<T>,
        config: AppsScreenConfig,
        key: (T) -> AppKey,
        label: (T) -> String,
        installedAt: (T) -> Long,
        isGame: (T) -> Boolean = { false },
    ): List<GridCell<T>> {
        val hidden = config.hiddenApps.toHashSet()
        val byKey = items.associateBy(key)
        val inFolders = config.folders.flatMapTo(HashSet()) { it.apps }
        // Only top-level folders are cells; a folder with folders inside shows while any of them holds an app.
        val folderIds = config.folders.mapTo(HashSet()) { it.id }
        fun appsUnder(id: String, depth: Int = 0): List<AppKey> = if (depth > AppsScreenConfig.MAX_FOLDER_DEPTH) emptyList() else
            (config.folders.firstOrNull { it.id == id }?.apps.orEmpty()) + config.folders.filter { it.parent == id }.flatMap { appsUnder(it.id, depth + 1) }
        val folderCells = config.folders.filter { it.parent == null || it.parent !in folderIds }.mapNotNull { f ->
            val apps = f.apps.filter { it !in hidden }.mapNotNull { byKey[it] }
            val shown = if (apps.isNotEmpty()) apps else appsUnder(f.id).filter { it !in hidden }.mapNotNull { byKey[it] }
            if (shown.isEmpty()) null else GridCell.Folder(f, apps.ifEmpty { shown })
        }
        val loose = items.filter { key(it) !in hidden && key(it) !in inFolders }
        val games = if (config.separateGames) loose.filter(isGame) else emptyList()
        val appCells = (if (games.isEmpty()) loose else loose - games.toSet()).map { GridCell.App(it, AppsScreenConfig.appId(key(it))) }
        val gamesCell: List<GridCell<T>> = if (games.isEmpty()) emptyList() else listOf(GridCell.Games(games))
        fun name(c: GridCell<T>) = when (c) {
            is GridCell.App -> label(c.item)
            is GridCell.Folder -> c.folder.name
            is GridCell.Games -> ""
        }
        val alpha = (folderCells + appCells).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, ::name))
        return when (config.sort) {
            AppSort.ALPHABETICAL -> gamesCell + alpha
            AppSort.RECENTLY_INSTALLED -> gamesCell + folderCells + appCells.sortedByDescending { installedAt(it.item) }
            AppSort.CUSTOM -> {
                val rank = config.order.withIndex().associate { it.value to it.index }
                // stable: unranked apps keep alphabetical order at the end; an unplaced Games tile stays first
                (gamesCell + alpha).sortedBy { rank[it.id] ?: if (it is GridCell.Games) -1 else Int.MAX_VALUE }
            }
        }
    }

    /** Splits cells into pages of [perPage]. Always at least one (possibly empty) page. */
    fun <C> pages(cells: List<C>, perPage: Int): List<List<C>> =
        if (cells.isEmpty()) listOf(emptyList()) else cells.chunked(perPage.coerceAtLeast(1))
}
