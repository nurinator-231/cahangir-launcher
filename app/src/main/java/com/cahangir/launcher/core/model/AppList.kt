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
}

/**
 * Builds the Applications list: hidden apps are excluded (except under [AppFilter.Hidden]),
 * then the filter, then the search (which ranks by match quality), else the chosen sort.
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
    ): List<T> {
        val pool = items.filter { item ->
            val isHidden = key(item) in hidden
            when (filter) {
                AppFilter.Hidden -> isHidden
                AppFilter.All -> !isHidden
                is AppFilter.Category -> !isHidden && category(item) == filter.id
            }
        }
        val sorted = when (sort) {
            AppSort.ALPHABETICAL, AppSort.CUSTOM -> pool // the repository already sorts by label
            AppSort.RECENTLY_INSTALLED -> pool.sortedByDescending(installedAt)
        }
        return AppSearch.filter(sorted, query, label)
    }

    /** Categories that actually occur among the visible apps, most common first. */
    fun <T> categories(items: List<T>, hidden: Set<AppKey>, key: (T) -> AppKey, category: (T) -> Int): List<Int> =
        items.asSequence()
            .filter { key(it) !in hidden && category(it) >= 0 }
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
}

object AppGrid {
    /**
     * The browsing grid (no search, "All" filter): folders as cells, apps in folders only inside
     * them, hidden apps excluded. Order: ALPHABETICAL mixes folders and apps by name, NEWEST lists
     * folders first, CUSTOM follows [AppsScreenConfig.order] and appends anything new alphabetically
     * (e.g. a freshly installed app goes to the end).
     */
    fun <T> build(items: List<T>, config: AppsScreenConfig, key: (T) -> AppKey, label: (T) -> String, installedAt: (T) -> Long): List<GridCell<T>> {
        val hidden = config.hiddenApps.toHashSet()
        val byKey = items.associateBy(key)
        val inFolders = config.folders.flatMapTo(HashSet()) { it.apps }
        val folderCells = config.folders.mapNotNull { f ->
            val apps = f.apps.filter { it !in hidden }.mapNotNull { byKey[it] }
            if (apps.isEmpty()) null else GridCell.Folder(f, apps)
        }
        val appCells = items.filter { key(it) !in hidden && key(it) !in inFolders }.map { GridCell.App(it, AppsScreenConfig.appId(key(it))) }
        fun name(c: GridCell<T>) = when (c) { is GridCell.App -> label(c.item); is GridCell.Folder -> c.folder.name }
        val alpha = (folderCells + appCells).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, ::name))
        return when (config.sort) {
            AppSort.ALPHABETICAL -> alpha
            AppSort.RECENTLY_INSTALLED -> folderCells + appCells.sortedByDescending { installedAt(it.item) }
            AppSort.CUSTOM -> {
                val rank = config.order.withIndex().associate { it.value to it.index }
                alpha.sortedBy { rank[it.id] ?: Int.MAX_VALUE } // stable: unranked keep alphabetical order at the end
            }
        }
    }

    /** Splits cells into pages of [perPage]. Always at least one (possibly empty) page. */
    fun <C> pages(cells: List<C>, perPage: Int): List<List<C>> =
        if (cells.isEmpty()) listOf(emptyList()) else cells.chunked(perPage.coerceAtLeast(1))
}
