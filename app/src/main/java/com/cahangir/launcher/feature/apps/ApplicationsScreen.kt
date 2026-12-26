package com.cahangir.launcher.feature.apps

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.semantics.onClick
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.config.IconZone
import com.cahangir.launcher.ui.tapHoldDrag
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.OptionsDivider
import com.cahangir.launcher.designsystem.OptionsItem
import com.cahangir.launcher.designsystem.OptionsMenu
import com.cahangir.launcher.designsystem.OptionsNote
import com.cahangir.launcher.feature.editor.ChoiceRow
import com.cahangir.launcher.feature.editor.SettingSlider
import com.cahangir.launcher.feature.editor.SwitchRow
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import com.cahangir.launcher.ui.AppDrag
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.AppSort
import com.cahangir.launcher.core.config.AppsScreenConfig
import com.cahangir.launcher.core.model.AppFilter
import com.cahangir.launcher.core.model.AppGrid
import com.cahangir.launcher.core.model.AppList
import com.cahangir.launcher.core.model.GridCell
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.EmptyState
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconTile
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.sidesPadding
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppIcon
import com.cahangir.launcher.ui.AppItem
import com.cahangir.launcher.ui.AppMembership

/** Screen-level actions of the Applications screen. */
@Stable
class AppsScreenCallbacks(
    val close: () -> Unit,
    val sort: (AppSort) -> Unit,
    val settings: () -> Unit,
    val setArranging: (Boolean) -> Unit,
    /** Moves item [id] to the position of item [targetId] in the current grid. */
    val move: (id: String, targetId: String) -> Unit,
    val renameFolder: (folderId: String) -> Unit,
    val deleteFolder: (folderId: String) -> Unit,
    /** Drag-and-drop merge: app onto app → new folder named [folderName]; onto a folder → joins it; onto Games → marked as a game. */
    val drop: (draggedId: String, targetId: String, folderName: String) -> Unit = { _, _, _ -> },
    /** Changes the Applications settings directly (the ⋮ › Layout sheet); never opens the Home editor. */
    val update: ((AppsScreenConfig) -> AppsScreenConfig) -> Unit = {},
    /** Inside an open folder: app [key] takes [target]'s place (drag-and-drop). */
    val moveInFolder: (folderId: String, key: AppKey, target: AppKey) -> Unit = { _, _, _ -> },
    /** A new, empty folder inside the open one; returns its id (to open it). */
    val createSubfolder: (parentId: String) -> String? = { null },
    /** Takes a folder out of the folder it is in, to the top level. */
    val unnestFolder: (folderId: String) -> Unit = {},
    /** An app dropped on one of the open folder's own folders goes into it. */
    val moveToFolder: (AppEntry, folderId: String) -> Unit = { _, _ -> },
    /** An app dropped on the "Home panel" or "Dock" target that shows at the top while it is dragged. */
    val dropHome: (AppEntry, IconZone) -> Unit = { _, _ -> },
    /** Folder menu › Add to / Remove from the Apps panel or the dock. */
    val folderHome: (folderId: String, IconZone) -> Unit = { _, _ -> },
    /** A plan result in search: opens the Cahangir plan. */
    val openPlan: () -> Unit = {},
    /** A short message (toast). */
    val say: (Int) -> Unit = {},
)

/** The grid as a page of the one-line home: no surface of its own, letters along the line, folders opened from beside it. */
@Stable
class AppsStage {
    /** First letters of the apps in the grid, in order (the line shows them). */
    var letters by mutableStateOf<List<String>>(emptyList())
        internal set
    /**
     * How much an app of letter number i is lit while a finger runs along the letters (1 = fully, also when none does),
     * and where that finger is: between two letters between their numbers, null = nobody chooses. Both are read while
     * drawing or in a flow, never while composing, so the page isn't put together again for every letter.
     */
    var lit: (Int) -> Float = { 1f }
    var finger: () -> Float? = { null }
    /** A folder asked for from the Folders screen. */
    var folder by mutableStateOf<String?>(null)
    /** Room for the letters at the right edge. */
    var edge by mutableStateOf(0.dp)
    /** The Search screen is elsewhere, so the grid needs no field of its own. */
    var searchElsewhere by mutableStateOf(false)

    /** The first letter of the page of apps in front. */
    var pageLetter by mutableStateOf<String?>(null)
        internal set
    /** The page's name, shown where the filters stand while there is nothing to choose there. */
    var title by mutableStateOf("")

    companion object {
        /** Where the pages stand for a finger at [at] along the letters whose apps stand on [spots]. Pure, unit-tested. */
        fun pageAt(spots: List<Int>, at: Float): Float? {
            if (spots.isEmpty()) return null
            val a = at.coerceIn(0f, spots.size - 1f)
            val i = a.toInt()
            val f = ((a - i - 0.2f) / 0.6f).coerceIn(0f, 1f)
            return spots[i] + (spots[minOf(i + 1, spots.size - 1)] - spots[i]) * (f * f * (3f - 2f * f))
        }

        fun letterOf(label: String): String = label.trim().firstOrNull()?.let { if (it.isLetter()) it.uppercase() else "#" } ?: "#"

        /** The letters present, "#" (digits and signs) first. At most [max], so each stays a target of its own. */
        fun lettersOf(labels: List<String>, max: Int = 30): List<String> =
            labels.map(::letterOf).distinct().sortedWith(compareBy<String> { it != "#" }.thenBy(java.text.Collator.getInstance()) { it }).take(max)
    }
}

/**
 * Full-screen Applications, paged horizontally (swipe left/right), revealed by expanding from the
 * home Applications Panel ([expandingReveal]). Only the visible page is composed, so memory stays
 * flat however many apps are installed.
 */
@Composable
fun ApplicationsScreen(
    apps: List<AppEntry>,
    loaded: Boolean,
    config: AppsScreenConfig,
    membership: AppMembership,
    actions: AppActions,
    expansion: AppsExpansion,
    open: Boolean,
    arranging: Boolean,
    callbacks: AppsScreenCallbacks,
    /** Open directly on the Games view (Tools → Games). */
    startInGames: Boolean = false,
    /** Open with the search field focused and the keyboard up (a home gesture). */
    startWithSearch: Boolean = false,
    /** Dragging an app shows "Home panel" / "Dock" drop targets (off while the home layout is locked). */
    homeDrop: Boolean = config.dropToHome,
    /** What search finds besides apps, and the plan items it looks through. */
    search: com.cahangir.launcher.core.config.SearchConfig = com.cahangir.launcher.core.config.SearchConfig(),
    planItems: List<com.cahangir.launcher.core.search.PlanItem> = emptyList(),
    /** Set when this is a page of the one-line home. */
    stage: AppsStage? = null,
) {
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by remember { mutableStateOf<AppFilter>(AppFilter.All) }
    var openFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var layoutOpen by remember { mutableStateOf(false) }
    // Each opening starts clean: no stale search, filter or folder from the last visit.
    LaunchedEffect(open, startInGames) {
        if (open) {
            query = ""
            filter = if (startInGames) AppFilter.Games else AppFilter.All
            openFolder = null
        }
    }
    LaunchedEffect(open, startWithSearch) {
        if (open && startWithSearch) {
            // After the surface has grown in, so the keyboard doesn't fight the opening motion.
            kotlinx.coroutines.delay(SEARCH_FOCUS_DELAY_MS)
            runCatching { searchFocus.requestFocus() }
        }
    }
    LaunchedEffect(arranging) {
        picked = null
        if (arranging) {
            query = ""
            filter = AppFilter.All
        }
    }
    val hidden = membership.hidden
    val games = membership.games
    if (filter == AppFilter.Hidden && hidden.isEmpty()) filter = AppFilter.All
    val browsing = query.isBlank() && filter == AppFilter.All
    val cells: List<GridCell<AppEntry>> = remember(apps, query, filter, config, browsing, games) {
        if (browsing) AppGrid.build(apps, config, { it.key }, { it.label }, { it.installedAt }, { it.key in games })
        else AppList.build(
            apps, query, filter, config.sort, hidden, { it.key }, { it.label }, { it.category }, { it.installedAt },
            isGame = { it.key in games }, separateGames = config.separateGames,
        ).map { GridCell.App(it, AppsScreenConfig.appId(it.key)) }
    }
    val categories = remember(apps, hidden, config.separateGames) {
        AppList.categories(apps, hidden, { it.key }, { it.category }, excludeGames = config.separateGames)
    }
    val gameCount = remember(apps, hidden, games) { apps.count { it.key in games && it.key !in hidden } }
    val visibleCount = remember(apps, hidden) { apps.count { it.key !in hidden } }
    val context = LocalContext.current
    val radiusPx = with(LocalDensity.current) { Radii.card.toPx() }
    // Any folder can be open, also one inside another (its own apps; the folders inside it show as tiles).
    val folderCell = remember(openFolder, config.folders, apps, hidden) {
        openFolder?.let { id -> config.folder(id) }?.let { f ->
            val byKey = apps.associateBy { it.key }
            GridCell.Folder(f, f.apps.filter { it !in hidden }.mapNotNull { byKey[it] })
        }
    }
    if (openFolder != null && folderCell == null && browsing) openFolder = null // deleted
    if (stage != null) {
        LaunchedEffect(cells, browsing) {
            stage.letters = if (!browsing) emptyList() else AppsStage.lettersOf(cells.flatMap { c ->
                when (c) { is GridCell.App -> listOf(c.item.label); is GridCell.Folder -> c.apps.map { it.label }; is GridCell.Games -> c.apps.map { it.label } }
            })
        }
        LaunchedEffect(stage.folder) { stage.folder?.let { query = ""; filter = AppFilter.All; openFolder = it; stage.folder = null } }
    }

    // Back from a folder inside another goes up one level.
    BackHandler(enabled = open && openFolder != null) { openFolder = openFolder?.let { config.folder(it)?.parent?.takeIf { p -> config.folder(p) != null } } }

    // Swipe down OR up → Home (as on One UI), driven by the finger; same release rule and spring as opening.
    // Every grid here pages horizontally, so vertical drags are free; off while a folder is open or apps are arranged.
    val closeDistancePx = with(LocalDensity.current) { 360.dp.toPx() }
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(callbacks.close)
    val swipeDown = remember(expansion, closeDistancePx) { SwipeToHome(expansion, closeDistancePx, scope) { close() } }
    val dragDown = rememberDraggableState { delta -> swipeDown.drag(delta) }

    AppsSurface(
        stage != null,
        if (stage != null) Modifier else Modifier.expandingReveal(expansion, radiusPx)
            .draggable(dragDown, Orientation.Vertical, enabled = open && openFolder == null && !arranging,
                onDragStopped = { velocity -> swipeDown.release(velocity) }),
    ) {
      // A Box, not the surface's Column: the folder sheet must OVERLAY the full-size grid. As a second Column child
      // it was laid out below a fillMaxSize sibling, got 0 px height and folders "did not open" (seen on the S25).
      Box(Modifier.fillMaxSize()) {
        Column(if (stage != null) Modifier.fillMaxSize().sidesPadding() else Modifier.fillMaxSize().revealContent(expansion)) {
            // No title and no back arrow: the screen is closed by swiping it down (or Back). The top holds only what
            // narrows the grid (filters) and this screen's own options (⋮).
            if (arranging) {
                Row(
                    Modifier.statusBarsPadding().padding(start = Spacing.xl, end = Spacing.s, top = Spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(if (picked == null) R.string.apps_arrange_hint else R.string.apps_arrange_hint_picked),
                        style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.weight(1f),
                    )
                    PillButton(stringResource(R.string.apps_arrange_done), { callbacks.setArranging(false) })
                }
            } else {
                Row(Modifier.statusBarsPadding().padding(top = if (stage != null) 18.dp else Spacing.s, end = if (stage != null) (if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480) stage.edge + 14.dp else 14.dp) else Spacing.s, bottom = if (stage != null) Spacing.s else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    val filters = (config.separateGames && gameCount > 0) || (config.showCategories && categories.isNotEmpty()) || hidden.isNotEmpty()
                    if (stage != null && !filters) Text(stage.title, style = com.cahangir.launcher.feature.line.LineTitle, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 26.dp))
                    else Box(Modifier.weight(1f)) {
                        SearchAndFilters(query, { query = it }, filter, { filter = it }, categories, hidden.size, config, callbacks, cells, actions, context, gameCount)
                    }
                    Box {
                        IconAction(CahangirIcons.More, stringResource(R.string.apps_options), { menuOpen = true }, enabled = open)
                        AppsOptionsMenu(menuOpen, { menuOpen = false }, visibleCount, config, hidden.size,
                            onSort = callbacks.sort, onArrange = { callbacks.setArranging(true) }, onHidden = { filter = AppFilter.Hidden },
                            onLayout = { layoutOpen = true })
                    }
                }
                if (filter == AppFilter.Hidden) {
                    Text(
                        stringResource(R.string.apps_hidden_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = CahangirColors.TextMuted,
                        modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.xs),
                    )
                }
            }

            // Search also finds sums, settings pages, contacts, plan items and the web (Settings → Applications → Search).
            val extras = rememberSearchResults(if (arranging) "" else query, search, planItems)
            if (query.isNotBlank() && !extras.isEmpty) {
                SearchExtras(
                    extras, query, search, onOpenPlan = callbacks.openPlan, say = callbacks.say,
                    modifier = if (cells.isEmpty()) Modifier.weight(1f) else Modifier,
                    maxHeight = if (cells.isEmpty()) Dp.Unspecified else 248.dp,
                )
            }
            when {
                !loaded -> EmptyState(CahangirIcons.Apps, stringResource(R.string.apps_loading), null)
                cells.isEmpty() && query.isNotBlank() && !extras.isEmpty -> Unit
                cells.isEmpty() && query.isNotBlank() -> EmptyState(
                    CahangirIcons.Search, stringResource(R.string.no_matching_apps), stringResource(R.string.no_matching_apps_body, query),
                    action = stringResource(R.string.clear_search), onAction = { query = "" },
                )
                cells.isEmpty() -> EmptyState(CahangirIcons.Apps, stringResource(R.string.no_apps), null)
                else -> PagedGrid(
                    cells = cells,
                    config = config,
                    membership = membership,
                    actions = actions,
                    enabled = open && !arranging,
                    arranging = arranging,
                    picked = picked,
                    resetKey = query to filter,
                    onCellTap = { cell ->
                        val p = picked
                        when {
                            !arranging -> when (cell) {
                                is GridCell.Folder -> openFolder = cell.folder.id
                                is GridCell.Games -> filter = AppFilter.Games
                                is GridCell.App -> Unit
                            }
                            p == null -> picked = cell.id
                            p == cell.id -> picked = null
                            else -> { callbacks.move(p, cell.id); picked = null }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    dragEnabled = browsing && open && !arranging,
                    onDropMerge = { draggedId, targetId ->
                        val a = (cells.firstOrNull { it.id == draggedId } as? GridCell.App)?.item
                        val b = (cells.firstOrNull { it.id == targetId } as? GridCell.App)?.item
                        // Name a new folder after the apps' shared system category, as One UI suggests.
                        val shared = if (a != null && b != null && a.category >= 0 && a.category == b.category) {
                            ApplicationInfo.getCategoryTitle(context, a.category)?.toString()
                        } else null
                        callbacks.drop(draggedId, targetId, shared ?: context.getString(R.string.folder_default_name))
                    },
                    onDropMove = { draggedId, targetId -> callbacks.move(draggedId, targetId) },
                    onDropHome = callbacks.dropHome.takeIf { homeDrop },
                    onRenameFolder = callbacks.renameFolder,
                    onDeleteFolder = callbacks.deleteFolder,
                    onFolderHome = callbacks.folderHome,
                    stage = stage?.takeIf { browsing },
                    onPageLetter = { stage?.pageLetter = it },
                    endRoom = stage?.edge ?: 0.dp,
                )
            }
            // Search sits at the bottom, within thumb reach (as on One UI), and rides above the keyboard.
            if (stage?.searchElsewhere == true && query.isEmpty()) {
                Spacer(Modifier.navigationBarsPadding().height(Spacing.l))
            } else if (!arranging) {
                SlimSearch(
                    query = query,
                    onQuery = { query = it },
                    onGo = {
                        val first = cells.firstOrNull() as? GridCell.App
                        when {
                            first != null -> actions.launch(first.item)
                            search.web && search.enterSearchesWeb -> webSearch(context, query, search)
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally).navigationBarsPadding().imePadding()
                        .padding(top = Spacing.xs, bottom = Spacing.m)
                        .focusRequester(searchFocus),
                )
            } else {
                Spacer(Modifier.navigationBarsPadding())
            }
        }

        FolderOverlay(folderCell.takeIf { !arranging }, config, membership, actions, callbacks, onDismiss = { openFolder = null },
            apps = apps, hidden = hidden, onOpenFolder = { openFolder = it })
        AppsLayoutSheet(layoutOpen && open, config, callbacks.update, onDismiss = { layoutOpen = false })
      }
    }
}

/** The classic surface that covers home, or nothing at all when the page itself is the ground. */
@Composable
private fun AppsSurface(bare: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    if (bare) Box(modifier.fillMaxSize()) { content() } else OverlaySurface(modifier) { content() }
}

/** The open folder, drawn over the whole Applications screen (call it inside a Box, never a Column). */
@Composable
private fun FolderOverlay(
    folder: GridCell.Folder<AppEntry>?,
    config: AppsScreenConfig,
    membership: AppMembership,
    actions: AppActions,
    callbacks: AppsScreenCallbacks,
    onDismiss: () -> Unit,
    apps: List<AppEntry> = emptyList(),
    hidden: Set<AppKey> = emptySet(),
    onOpenFolder: (String?) -> Unit = {},
) {
    // Keep the last folder while the exit animation runs.
    var shown by remember { mutableStateOf(folder) }
    if (folder != null) shown = folder
    AnimatedVisibility(
        visible = folder != null,
        enter = fadeIn(tween(Motion.SHORT)) + scaleIn(tween(Motion.MEDIUM, easing = Motion.Emphasized), initialScale = 0.9f),
        exit = fadeOut(tween(Motion.SHORT)) + scaleOut(tween(Motion.SHORT), targetScale = 0.94f),
    ) {
        shown?.let { FolderSheet(it, config, membership, actions, callbacks, onDismiss, apps, hidden, onOpenFolder) }
    }
}

@Composable
private fun SearchAndFilters(
    query: String,
    onQuery: (String) -> Unit,
    filter: AppFilter,
    onFilter: (AppFilter) -> Unit,
    categories: List<Int>,
    hiddenCount: Int,
    config: AppsScreenConfig,
    callbacks: AppsScreenCallbacks,
    cells: List<GridCell<AppEntry>>,
    actions: AppActions,
    context: android.content.Context,
    gameCount: Int = 0,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = Spacing.l, end = Spacing.s, top = Spacing.xs, bottom = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChoiceChip(stringResource(R.string.apps_filter_all), filter == AppFilter.All, { onFilter(AppFilter.All) })
        if (config.separateGames && gameCount > 0) {
            ChoiceChip(stringResource(R.string.games_chip, gameCount), filter == AppFilter.Games, { onFilter(AppFilter.Games) })
        }
        if (config.showCategories) {
            categories.forEach { id ->
                val title = remember(id) { ApplicationInfo.getCategoryTitle(context, id)?.toString() }
                if (title != null) ChoiceChip(title, filter == AppFilter.Category(id), { onFilter(AppFilter.Category(id)) })
            }
        }
        if (hiddenCount > 0) ChoiceChip(stringResource(R.string.apps_filter_hidden, hiddenCount), filter == AppFilter.Hidden, { onFilter(AppFilter.Hidden) })
    }
}

fun sortLabel(sort: AppSort) = when (sort) {
    AppSort.ALPHABETICAL -> R.string.apps_sort_alpha
    AppSort.RECENTLY_INSTALLED -> R.string.apps_sort_newest
    AppSort.CUSTOM -> R.string.apps_sort_custom
}

/** What dropping the dragged item here would do. */
private enum class DropHint { NONE, MERGE, MOVE }

/** Drag-and-drop state of the grid (window coordinates). */
@Stable
private class GridDrag {
    /** Any cell can be dragged: apps, folders and the Games tile (folders and Games only move, they never merge). */
    var dragged by mutableStateOf<GridCell<AppEntry>?>(null)
    var pointer by mutableStateOf(Offset.Unspecified)
    /** The grid (not the dragged app) tracks the finger and drops on release; true for every drag once it started. */
    var detached by mutableStateOf(false)
    /** Visible cells' bounds in window coordinates, by item id (removed when a cell leaves composition). */
    val bounds = mutableMapOf<String, Rect>()
    /** The "Home panel" / "Dock" drop targets' bounds (window coordinates) while they show. */
    val zones = mutableMapOf<IconZone, Rect>()
    var homeTargets = false

    /** The home target under the finger (only for an app, and only while the targets show). */
    fun zone(): IconZone? {
        if (!homeTargets || dragged !is GridCell.App || pointer == Offset.Unspecified) return null
        return zones.entries.firstOrNull { it.value.contains(pointer) }?.key
    }

    /** The cell under the finger, and whether the finger is over its centre (merge) or not (move). */
    fun target(): Pair<String, DropHint>? {
        val d = dragged ?: return null
        if (pointer == Offset.Unspecified) return null
        if (zone() != null) return null // a home target sits over the top row: it wins
        val (id, rect) = bounds.entries.firstOrNull { it.key != d.id && it.value.contains(pointer) } ?: return null
        val inner = Rect(
            rect.left + rect.width * 0.2f, rect.top + rect.height * 0.08f,
            rect.right - rect.width * 0.2f, rect.top + rect.height * 0.72f,
        )
        // An app over an app's centre makes a folder; a folder over a folder's centre goes inside it.
        val merges = d is GridCell.App || (d is GridCell.Folder && AppsScreenConfig.isFolderId(id))
        return id to if (merges && inner.contains(pointer)) DropHint.MERGE else DropHint.MOVE
    }
}

/** Pages of apps kept ready on each side of the one in front (one-line home, only while the grid is in front). */
private const val MAX_AHEAD = 2

/** Pages of `columns × rows` cells, swiped left and right, with a page indicator. */
@Composable
private fun PagedGrid(
    cells: List<GridCell<AppEntry>>,
    config: AppsScreenConfig,
    membership: AppMembership,
    actions: AppActions,
    enabled: Boolean,
    arranging: Boolean,
    picked: String?,
    resetKey: Any,
    onCellTap: (GridCell<AppEntry>) -> Unit,
    modifier: Modifier = Modifier,
    /** Drag-and-drop (only while browsing the full grid). */
    dragEnabled: Boolean = false,
    onDropMerge: (draggedId: String, targetId: String) -> Unit = { _, _ -> },
    onDropMove: (draggedId: String, targetId: String) -> Unit = { _, _ -> },
    onRenameFolder: (folderId: String) -> Unit = {},
    onDeleteFolder: (folderId: String) -> Unit = {},
    onFolderHome: (folderId: String, IconZone) -> Unit = { _, _ -> },
    /** Drop on the "Home panel" / "Dock" targets; null = no targets. */
    onDropHome: ((AppEntry, IconZone) -> Unit)? = null,
    /** On the one-line home: the letters light their apps and move the pages. */
    stage: AppsStage? = null,
    onPageLetter: (String?) -> Unit = {},
    endRoom: Dp = 0.dp,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val drag = remember { GridDrag() }
    drag.homeTargets = onDropHome != null
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Insets are handled by the search field below the grid.
    // Finishes a drag: drop on the target under the finger (if any), then clear. Shared by the app's own gesture and the
    // grid-level tracking that takes over when the app's page leaves the screen.
    val mergeNow by rememberUpdatedState(onDropMerge)
    val moveNow by rememberUpdatedState(onDropMove)
    val homeNow by rememberUpdatedState(onDropHome)
    fun finishDrag(drop: Boolean) {
        val cell = drag.dragged
        val zone = if (drop) drag.zone() else null
        val t = if (drop) drag.target() else null
        if (cell is GridCell.App && zone != null) homeNow?.invoke(cell.item, zone)
        else if (cell != null && t != null) when (t.second) {
            DropHint.MERGE -> mergeNow(cell.id, t.first)
            DropHint.MOVE -> moveNow(cell.id, t.first)
            DropHint.NONE -> Unit
        }
        drag.dragged = null
        drag.pointer = Offset.Unspecified
        drag.detached = false
    }
    BoxWithConstraints(
        modifier.fillMaxWidth().onGloballyPositioned { origin = it.positionInWindow() }
            // An ancestor of every app cell keeps receiving the finger's events after the dragged app's page is disposed.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (!drag.detached || drag.dragged == null) continue
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.pressed) { drag.pointer = origin + change.position; change.consume() } else finishDrag(drop = !change.isConsumed) // a cancelled press drops nothing
                    }
                }
            },
    ) {
        val iconSize = config.iconSizeDp.dp
        val labelHeight = if (config.showLabels) with(density) { 18.sp.toDp() } + 6.dp else 0.dp
        val cellHeight = iconSize + 16.dp + labelHeight + Spacing.s
        val indicatorHeight = 28.dp
        // The chosen columns and rows are for the phone held upright. On its side it takes what fits.
        val wide = maxWidth > maxHeight * 1.5f
        val columns = if (config.columns > 0 && !wide) config.columns
        else ((maxWidth - endRoom - Spacing.l * 2) / (iconSize + if (wide) 40.dp else 32.dp)).toInt().coerceIn(AppsScreenConfig.MIN_COLUMNS, if (wide) 12 else AppsScreenConfig.MAX_COLUMNS)
        val rows = if (config.rows > 0 && !wide) config.rows
        else ((maxHeight - indicatorHeight - Spacing.m) / cellHeight).toInt().coerceIn(1, AppsScreenConfig.MAX_ROWS)
        val pages = remember(cells, columns, rows) { AppGrid.pages(cells, columns * rows) }
        val pager = rememberPagerState { pages.size }
        LaunchedEffect(resetKey) { pager.scrollToPage(0) }
        // The page each letter's first app stands on (an app of its own first; one inside a folder otherwise).
        val letters = stage?.letters.orEmpty()
        val spots = remember(cells, letters, columns, rows) {
            letters.map { l ->
                val at = cells.indexOfFirst { it is GridCell.App && AppsStage.letterOf(it.item.label) == l }.takeIf { it >= 0 } ?: cells.indexOfFirst { it.hasLetter(l) }
                (at.coerceAtLeast(0) / (columns * rows)).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
            }
        }
        // The pages lie under the finger that runs along the letters: between two letters of different pages the grid is
        // between those pages, so it slides and never jumps.
        LaunchedEffect(stage, spots) {
            if (stage == null) return@LaunchedEffect
            snapshotFlow { stage.finger()?.let { AppsStage.pageAt(spots, it) } }.collect { p ->
                if (p != null && pages.size > 1) { val i = p.roundToInt().coerceIn(0, pages.size - 1); pager.requestScrollToPage(i, (p - i).coerceIn(-0.5f, 0.5f)) }
            }
        }
        // While this page is in front the neighbours are put together ahead, one step at a time and only at rest.
        var ahead by remember { mutableIntStateOf(0) }
        LaunchedEffect(stage != null && enabled, pages.size) {
            if (stage == null || !enabled) { ahead = 0; return@LaunchedEffect }
            while (ahead < minOf(MAX_AHEAD, pages.size - 1)) { delay(420); if (stage.finger() == null && !pager.isScrollInProgress) ahead++ }
        }

        val letterNow by rememberUpdatedState(onPageLetter)
        LaunchedEffect(pager.currentPage, pages) {
            letterNow(when (val c = pages.getOrNull(pager.currentPage)?.firstOrNull { it is GridCell.App }) { is GridCell.App -> AppsStage.letterOf(c.item.label); else -> null })
        }

        val target = drag.target()
        // Holding a dragged app at the left/right edge turns the page (repeats while held).
        val widthPx = with(density) { maxWidth.toPx() }
        val edgePx = with(density) { 28.dp.toPx() }
        val edge = when {
            drag.dragged == null || drag.pointer == Offset.Unspecified -> 0
            drag.pointer.x - origin.x < edgePx -> -1
            drag.pointer.x - origin.x > widthPx - edgePx -> 1
            else -> 0
        }
        LaunchedEffect(edge) {
            while (edge != 0) {
                delay(550)
                val next = (pager.currentPage + edge).coerceIn(0, pages.lastIndex)
                if (next == pager.currentPage) break
                pager.animateScrollToPage(next)
            }
        }
        // A gentle tick when the drop target changes.
        LaunchedEffect(target) { if (target != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        val zone = drag.zone()
        LaunchedEffect(zone) { if (zone != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }

        // One stable AppDrag per cell: a new instance would restart the gesture mid-drag.
        val merge by rememberUpdatedState(onDropMerge)
        val move by rememberUpdatedState(onDropMove)
        val dragCache = remember(dragEnabled) { HashMap<String, AppDrag>() }
        val appDrag: ((GridCell<AppEntry>) -> AppDrag)? = if (!dragEnabled) null else { cell ->
            dragCache.getOrPut(cell.id) {
                AppDrag(
                    // From the moment the drag starts, the grid tracks the finger (see the pointerInput above): turning the
                    // page moves or disposes the dragged app, which ends its own gesture early (seen on the S25: the drop
                    // happened at the screen edge). The app's own end/cancel is therefore ignored once the grid has it.
                    onStart = { p -> drag.dragged = cell; drag.pointer = p; drag.detached = true },
                    onMove = { p -> if (!drag.detached) drag.pointer = p },
                    onEnd = { if (!drag.detached) finishDrag(drop = true) },
                    onCancel = { if (!drag.detached) finishDrag(drop = false) },
                    onDetach = { if (drag.dragged != null) drag.detached = true },
                )
            }
        }

        Column(Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                key = { it },
                beyondViewportPageCount = ahead, // the classic panel composes only the visible page (low memory)
                userScrollEnabled = drag.dragged == null,
            ) { index ->
                Column(Modifier.fillMaxSize().padding(start = Spacing.m, end = Spacing.m + endRoom, top = Spacing.s, bottom = Spacing.s)) {
                    pages.getOrNull(index).orEmpty().chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth().height(cellHeight)) {
                            // key(): per-cell state (icon, menu, drag gesture) must follow the app, not the grid position.
                            row.forEach { cell -> key(cell.id) {
                                DisposableEffect(cell.id) { onDispose { drag.bounds.remove(cell.id) } }
                                val mine = remember(cell, letters) { if (letters.isEmpty()) null else letters.indices.filter { cell.hasLetter(letters[it]) }.toIntArray() }
                                Box(
                                    Modifier.weight(1f).height(cellHeight)
                                        .onGloballyPositioned { drag.bounds[cell.id] = it.boundsInWindow() }
                                        .graphicsLayer {
                                            val own = mine ?: return@graphicsLayer
                                            var l = 0f
                                            for (i in own) l = maxOf(l, stage?.lit?.invoke(i) ?: 1f)
                                            alpha = 0.14f + 0.86f * l
                                        },
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    DisposableEffect(cell.id) { onDispose { drag.bounds.remove(cell.id) } }
                                    val hint = if (target?.first == cell.id) target.second else DropHint.NONE
                                    Cell(
                                        cell, iconSize, config, membership, actions, enabled, arranging, picked == cell.id,
                                        drag = appDrag?.invoke(cell),
                                        hint = hint,
                                        isDragged = drag.dragged?.id == cell.id,
                                        onRenameFolder = onRenameFolder,
                                        onDeleteFolder = onDeleteFolder,
                                        onFolderHome = onFolderHome,
                                    ) { onCellTap(cell) }
                                }
                            } }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            PageIndicator(pages.size, pager.currentPage, Modifier.fillMaxWidth().height(indicatorHeight))
        }

        // Dragging an app: "Home panel" and "Dock" targets float in at the top (glass, lifted when the app is over one).
        val draggedApp = (drag.dragged as? GridCell.App)?.item
        AnimatedVisibility(
            visible = draggedApp != null && onDropHome != null,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(Motion.SHORT)) + slideInVertically(tween(Motion.SHORT)) { -it / 2 },
            exit = fadeOut(tween(Motion.SHORT)) + slideOutVertically(tween(Motion.SHORT)) { -it / 2 },
        ) {
            // Keeps the last app while the targets fade out after the drop.
            val last = remember { arrayOfNulls<AppEntry>(1) }
            if (draggedApp != null) last[0] = draggedApp
            val app = last[0]
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                HomeDropTarget(
                    zone = IconZone.PANEL, drag = drag, already = app != null && app.key in membership.panel,
                    modifier = Modifier.weight(1f),
                )
                HomeDropTarget(
                    zone = IconZone.DOCK, drag = drag, already = app != null && app.key in membership.dock,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // The dragged item follows the finger, slightly lifted.
        val dragged = drag.dragged
        if (dragged != null && drag.pointer != Offset.Unspecified) {
            val half = with(density) { (iconSize / 2).toPx() }
            Box(
                Modifier
                    // Read at placement time: the drag may have ended since composition (pointer = Unspecified = NaN).
                    .offset {
                        val p = drag.pointer
                        if (!p.isSpecified) IntOffset.Zero else IntOffset((p.x - origin.x - half).roundToInt(), (p.y - origin.y - half * 1.4f).roundToInt())
                    }
                    .graphicsLayer { scaleX = 1.12f; scaleY = 1.12f; shadowElevation = 18f; shape = RoundedCornerShape(iconSize * 0.3f); clip = false },
            ) {
                when (dragged) {
                    is GridCell.App -> AppIcon(dragged.item, iconSize)
                    is GridCell.Folder -> MiniGrid(dragged.apps, iconSize)
                    is GridCell.Games -> MiniGrid(dragged.apps, iconSize, tint = CahangirColors.AccentContainer.copy(alpha = 0.45f))
                }
            }
        }
    }
}

private fun GridCell<AppEntry>.hasLetter(l: String): Boolean = when (this) {
    is GridCell.App -> AppsStage.letterOf(item.label) == l
    is GridCell.Folder -> apps.any { AppsStage.letterOf(it.label) == l }
    is GridCell.Games -> apps.any { AppsStage.letterOf(it.label) == l }
}

@Composable
private fun Cell(
    cell: GridCell<AppEntry>,
    iconSize: Dp,
    config: AppsScreenConfig,
    membership: AppMembership,
    actions: AppActions,
    enabled: Boolean,
    arranging: Boolean,
    isPicked: Boolean,
    drag: AppDrag? = null,
    hint: DropHint = DropHint.NONE,
    isDragged: Boolean = false,
    onRenameFolder: (folderId: String) -> Unit = {},
    onDeleteFolder: (folderId: String) -> Unit = {},
    onFolderHome: (folderId: String, IconZone) -> Unit = { _, _ -> },
    onTap: () -> Unit,
) {
    val shape = RoundedCornerShape(Radii.small)
    val scale by animateFloatAsState(if (hint == DropHint.MERGE) 1.1f else 1f, tween(Motion.SHORT), label = "dropScale")
    Box(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (isDragged) 0.25f else 1f }
            .then(if (isPicked) Modifier.border(2.dp, CahangirColors.Accent, shape).background(CahangirColors.AccentContainer.copy(alpha = 0.4f), shape) else Modifier)
            .then(
                when (hint) {
                    DropHint.MERGE -> Modifier.border(2.dp, CahangirColors.Accent, shape).background(CahangirColors.AccentContainer.copy(alpha = 0.5f), shape)
                    DropHint.MOVE -> Modifier.border(1.dp, CahangirColors.Accent.copy(alpha = 0.6f), shape)
                    DropHint.NONE -> Modifier
                },
            ),
    ) {
        when (cell) {
            is GridCell.App -> AppItem(
                entry = cell.item,
                iconSize = iconSize,
                showLabel = config.showLabels,
                membership = membership,
                actions = actions,
                enabled = enabled,
                onWallpaper = false,
                labelColor = CahangirColors.TextPrimary,
                drag = drag,
            )
            is GridCell.Folder -> FolderTile(
                cell, iconSize, config.showLabels, enabled = !arranging, onOpen = onTap, drag = drag,
                onRename = { onRenameFolder(cell.folder.id) }, onDelete = { onDeleteFolder(cell.folder.id) },
                homeKey = com.cahangir.launcher.core.model.HomeFolders.key(cell.folder.id), membership = membership,
                onHome = { zone -> onFolderHome(cell.folder.id, zone) },
            )
            is GridCell.Games -> GamesTile(cell, iconSize, config.showLabels, enabled = !arranging, onOpen = onTap, drag = drag)
        }
        if (arranging) {
            // Arrange mode: a layer on top takes every tap, so apps can't launch and the whole cell is the target.
            val label = stringResource(if (isPicked) R.string.apps_arrange_put_back else R.string.apps_arrange_pick)
            Box(Modifier.matchParentSize().clip(shape).clickable(onClickLabel = label, onClick = onTap))
        }
    }
}

/** One drop target at the top of All apps while an app is dragged: Home panel or Dock. */
@Composable
private fun HomeDropTarget(zone: IconZone, drag: GridDrag, already: Boolean, modifier: Modifier = Modifier) {
    val over = drag.zone() == zone
    val shape = RoundedCornerShape(Radii.card)
    val lift by animateFloatAsState(if (over) 1.06f else 1f, tween(Motion.SHORT), label = "dropLift")
    DisposableEffect(zone) { onDispose { drag.zones.remove(zone) } }
    Row(
        modifier
            .onGloballyPositioned { drag.zones[zone] = it.boundsInWindow() }
            .graphicsLayer { scaleX = lift; scaleY = lift; alpha = if (already) 0.55f else 1f }
            .glass(shape, level = GlassLevel.Raised)
            .then(
                if (over) Modifier.border(2.dp, CahangirColors.Accent, shape).background(CahangirColors.AccentContainer.copy(alpha = 0.45f), shape)
                else Modifier.border(1.dp, CahangirColors.Accent.copy(alpha = 0.25f), shape),
            )
            .height(56.dp)
            .padding(horizontal = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            if (zone == IconZone.PANEL) CahangirIcons.Apps else CahangirIcons.Pin, null,
            tint = if (over) CahangirColors.Accent else CahangirColors.TextPrimary, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(Spacing.s))
        Column {
            Text(
                stringResource(if (zone == IconZone.PANEL) R.string.apps_drop_panel else R.string.apps_drop_dock),
                style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1,
            )
            if (already) Text(
                stringResource(R.string.apps_drop_already),
                style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, maxLines = 1,
            )
        }
    }
}

/** The Games place: a tile with up to four games; opens the Games view. Apps can be dropped on it. */
@Composable
private fun GamesTile(
    cell: GridCell.Games<AppEntry>,
    iconSize: Dp,
    showLabel: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    drag: AppDrag? = null,
) {
    val description = stringResource(R.string.games_description, cell.apps.size)
    Column(
        Modifier
            .clip(RoundedCornerShape(Radii.small))
            .tileGesture(cell.id, enabled, onOpen, onLongPress = {}, drag = drag)
            .semantics { contentDescription = description }
            .padding(horizontal = Spacing.xs, vertical = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MiniGrid(cell.apps, iconSize, tint = CahangirColors.AccentContainer.copy(alpha = 0.45f))
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.games_title),
                style = MaterialTheme.typography.labelSmall,
                color = CahangirColors.Accent,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A folder in the grid: a raised glass tile with up to four of its apps, plus its name. */
@Composable
private fun FolderTile(
    cell: GridCell.Folder<AppEntry>,
    iconSize: Dp,
    showLabel: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    drag: AppDrag? = null,
    onRename: () -> Unit = {},
    onDelete: () -> Unit = {},
    homeKey: AppKey? = null,
    membership: AppMembership = AppMembership(),
    onHome: (IconZone) -> Unit = {},
) {
    val description = stringResource(R.string.folder_description, cell.folder.name, cell.apps.size)
    var menuOpen by remember { mutableStateOf(false) }
    Box(contentAlignment = Alignment.TopCenter) {
    Column(
        Modifier
            .clip(RoundedCornerShape(Radii.small))
            .tileGesture(cell.id, enabled, onOpen, onLongPress = { menuOpen = true }, drag = drag, onDragBegins = { menuOpen = false })
            .semantics { contentDescription = description }
            .padding(horizontal = Spacing.xs, vertical = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MiniGrid(cell.apps, iconSize)
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            Text(
                cell.folder.name,
                style = MaterialTheme.typography.labelSmall,
                color = CahangirColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
    // Long-press: a small menu (as on One UI); moving the finger instead picks the folder up and drags it.
    DropdownMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        shape = RoundedCornerShape(Radii.card),
        containerColor = CahangirColors.SurfaceRaised,
    ) {
        DropdownMenuItem(text = { Text(stringResource(R.string.folder_open)) }, onClick = { menuOpen = false; onOpen() })
        if (homeKey != null) {
            val inPanel = homeKey in membership.panel
            val inDock = homeKey in membership.dock
            DropdownMenuItem(
                text = { Text(stringResource(if (inPanel) R.string.action_remove_from_panel else R.string.action_add_to_panel)) },
                onClick = { menuOpen = false; onHome(IconZone.PANEL) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (inDock) R.string.action_remove_from_dock else R.string.action_add_to_dock)) },
                onClick = { menuOpen = false; onHome(IconZone.DOCK) },
            )
        }
        DropdownMenuItem(text = { Text(stringResource(R.string.folder_rename)) }, onClick = { menuOpen = false; onRename() })
        DropdownMenuItem(text = { Text(stringResource(R.string.folder_delete)) }, onClick = { menuOpen = false; onDelete() })
        Text(
            stringResource(R.string.folder_drag_hint),
            style = MaterialTheme.typography.bodySmall,
            color = CahangirColors.TextMuted,
            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs),
        )
    }
    }
}

/** Up to four apps in a raised glass square: the face of a folder or the Games tile (also while dragged). */
@Composable
internal fun MiniGrid(apps: List<AppEntry>, iconSize: Dp, tint: Color? = null) {
    // Always a square: where the cell gives less room than the icon size (a short panel row, a busy home screen) the
    // whole face is drawn at its size and scaled down evenly instead of squashing, so all four apps stay visible.
    // A layout modifier, not BoxWithConstraints: the Apps panel measures its rows by their intrinsic height, which a
    // SubcomposeLayout cannot answer (it threw and closed the launcher in APK #119).
    val shape = RoundedCornerShape(iconSize * 0.28f)
    Box(
        Modifier
            .layout { measurable, constraints ->
                val full = iconSize.roundToPx()
                val side = minOf(full, constraints.maxWidth, constraints.maxHeight).coerceAtLeast(1)
                val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(full, full))
                layout(side, side) {
                    val k = side.toFloat() / full
                    placeable.placeWithLayer((side - full) / 2, (side - full) / 2) { scaleX = k; scaleY = k }
                }
            }
            .size(iconSize).glass(shape, level = GlassLevel.Raised).clip(shape)
            .then(if (tint != null) Modifier.background(tint) else Modifier).padding(iconSize * 0.12f),
    ) {
        val mini = iconSize * 0.34f
        Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxSize()) {
            apps.take(4).chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { key(it.key) { AppIcon(it, mini) } }
                    if (pair.size == 1) Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

/**
 * Tap opens; with [drag] set, long-press then move picks the tile up and drags it (the same gesture as apps), so
 * folders and the Games tile can be moved like everything else. Without [drag], a plain click / long-click.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.tileGesture(
    key: Any,
    enabled: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    drag: AppDrag?,
    onDragBegins: () -> Unit = {},
): Modifier {
    val haptics = LocalHapticFeedback.current
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val openLabel = stringResource(R.string.action_open)
    val longPress = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongPress()
    }
    return if (drag != null && enabled) {
        this.onGloballyPositioned { coords = it }
            .semantics { onClick(openLabel) { onOpen(); true } }
            .tapHoldDrag(key, onOpen, longPress, onDragBegins, drag) { coords }
    } else {
        this.combinedClickable(enabled = enabled, onClickLabel = openLabel, onClick = onOpen, onLongClick = longPress)
    }
}

@Composable
private fun PageIndicator(count: Int, current: Int, modifier: Modifier = Modifier) {
    if (count <= 1) {
        Spacer(modifier)
        return
    }
    val description = stringResource(R.string.apps_page, current + 1, count)
    Row(
        modifier.semantics { stateDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val active = i == current
            Box(
                Modifier.height(6.dp).width(if (active) 18.dp else 6.dp).clip(CircleShape)
                    .background(if (active) CahangirColors.Accent else CahangirColors.TextMuted.copy(alpha = 0.45f)),
            )
        }
    }
}

/** Drag state inside an open folder (window coordinates). */
@Stable
private class FolderDrag {
    var dragged by mutableStateOf<AppEntry?>(null)
    var pointer by mutableStateOf(Offset.Unspecified)
    var card by mutableStateOf(Rect.Zero)
    val bounds = mutableMapOf<AppKey, Rect>()
    /** The tiles of the folders inside the open one. */
    val folderBounds = mutableMapOf<String, Rect>()

    /** The folder tile under the finger: dropping puts the app into that folder. */
    fun targetFolder(): String? {
        if (dragged == null || !pointer.isSpecified) return null
        return folderBounds.entries.firstOrNull { it.value.contains(pointer) }?.key
    }

    /** Out of the card: dropping takes the app out of the folder. */
    val outside: Boolean get() = dragged != null && pointer.isSpecified && card != Rect.Zero && !card.contains(pointer)

    /** The app whose place the dragged one would take. */
    fun target(): AppKey? {
        val d = dragged ?: return null
        if (!pointer.isSpecified || outside) return null
        return bounds.entries.firstOrNull { it.key != d.key && it.value.contains(pointer) }?.key
    }
}

/** A folder inside the open one: a raised glass tile with a 2×2 preview of its apps, its name and what it holds. */
@Composable
private fun SubfolderTile(name: String, apps: List<AppEntry>, inside: Int, lit: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radii.small)
    val glow by animateFloatAsState(if (lit) 1f else 0f, tween(Motion.SHORT), label = "subfolder-lit")
    Column(
        modifier.width(92.dp).glass(shape, level = GlassLevel.Raised).clip(shape)
            .border(1.dp, CahangirColors.Accent.copy(alpha = 0.7f * glow), shape)
            .clickable(onClick = onClick)
            .padding(Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            if (apps.isEmpty()) Icon(CahangirIcons.Folder, null, tint = CahangirColors.Accent, modifier = Modifier.size(28.dp))
            else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                apps.take(4).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { row.forEach { AppIcon(it, 24.dp) } }
                }
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(name, style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (inside > 0) stringResource(R.string.folder_holds_with_folders, apps.size, inside) else stringResource(R.string.folder_holds, apps.size),
            style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, maxLines = 1,
        )
    }
}

/** A small carved key beside the folder tiles (new folder inside, move this folder out). */
@Composable
private fun SubfolderAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    Column(
        Modifier.width(92.dp).clip(shape)
            .border(1.dp, CahangirColors.EdgeLight, shape)
            .background(CahangirColors.SurfaceMuted.copy(alpha = 0.25f))
            .clickable(onClick = onClick, role = androidx.compose.ui.semantics.Role.Button)
            .padding(Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(label, style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary, maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/**
 * An open folder: its apps over a dimmed Applications screen, with rename and delete.
 * Apps can be dragged to a new place inside the folder, or out of the card to take them out (as on One UI and Pixel).
 */
@Composable
private fun FolderSheet(
    cell: GridCell.Folder<AppEntry>,
    config: AppsScreenConfig,
    membership: AppMembership,
    actions: AppActions,
    callbacks: AppsScreenCallbacks,
    onDismiss: () -> Unit,
    allApps: List<AppEntry> = emptyList(),
    hidden: Set<AppKey> = emptySet(),
    onOpenFolder: (String?) -> Unit = {},
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val drag = remember(cell.folder.id) { FolderDrag() }
    val subfolders = config.subfolders(cell.folder.id)
    val path = config.pathOf(cell.folder.id).reversed()
    val nested = cell.folder.parent != null && path.size > 1
    val canAddInside = path.size < AppsScreenConfig.MAX_FOLDER_DEPTH
    var origin by remember { mutableStateOf(Offset.Zero) }
    val iconSize = config.iconSizeDp.dp
    val folderId = cell.folder.id
    val latestCallbacks by rememberUpdatedState(callbacks)
    val latestActions by rememberUpdatedState(actions)
    fun finish(drop: Boolean) {
        val d = drag.dragged
        if (drop && d != null) {
            val target = drag.target()
            val intoFolder = drag.targetFolder()
            when {
                intoFolder != null -> latestCallbacks.moveToFolder(d, intoFolder)
                drag.outside -> latestActions.removeFromFolder(d)
                target != null -> latestCallbacks.moveInFolder(folderId, d.key, target)
            }
        }
        drag.dragged = null
        drag.pointer = Offset.Unspecified
    }
    val dragCache = remember(folderId) { HashMap<AppKey, AppDrag>() }
    fun dragFor(entry: AppEntry) = dragCache.getOrPut(entry.key) {
        AppDrag(
            onStart = { p -> drag.dragged = entry; drag.pointer = p },
            onMove = { p -> drag.pointer = p },
            onEnd = { finish(drop = true) },
            onCancel = { finish(drop = false) },
        )
    }
    val target = drag.target()
    val outside = drag.outside
    LaunchedEffect(target, outside) { if (target != null || outside) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    Box(
        Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        val cardAlpha by animateFloatAsState(if (outside) 0.55f else 1f, tween(Motion.SHORT), label = "folderCardAlpha")
        GlassCard(
            modifier = Modifier.fillMaxWidth(0.9f)
                .onGloballyPositioned { drag.card = it.boundsInWindow() }
                .graphicsLayer { alpha = cardAlpha }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}, // keep taps inside
            shape = RoundedCornerShape(Radii.sheet),
            style = com.cahangir.launcher.core.config.SurfaceStyle.SOLID,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (nested) IconTile(CahangirIcons.Back, stringResource(R.string.folder_up), { onOpenFolder(cell.folder.parent) }, size = 40.dp)
                Column(Modifier.weight(1f).padding(start = Spacing.xs)) {
                    // Where this folder sits, when it is inside another one.
                    if (nested) Text(path.dropLast(1).joinToString("  ›  ") { it.name }, style = MaterialTheme.typography.labelSmall,
                        color = CahangirColors.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        cell.folder.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = CahangirColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                IconTile(CahangirIcons.Edit, stringResource(R.string.folder_rename), { callbacks.renameFolder(folderId) }, size = 40.dp)
                IconTile(CahangirIcons.Trash, stringResource(R.string.folder_delete), { callbacks.deleteFolder(folderId) }, size = 40.dp)
                IconTile(CahangirIcons.Close, stringResource(R.string.close), onDismiss, size = 40.dp)
            }
            Spacer(Modifier.height(Spacing.m))
            // The folders inside this one: raised glass tiles (open on tap; drop an app on one to put it there).
            if (subfolders.isNotEmpty() || canAddInside || nested) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    subfolders.forEach { sub -> key(sub.id) {
                        DisposableEffect(sub.id) { onDispose { drag.folderBounds.remove(sub.id) } }
                        val byKey = remember(allApps) { allApps.associateBy { it.key } }
                        SubfolderTile(
                            name = sub.name,
                            apps = sub.apps.filter { it !in hidden }.mapNotNull { byKey[it] },
                            inside = config.subfolders(sub.id).size,
                            lit = drag.targetFolder() == sub.id,
                            onClick = { onOpenFolder(sub.id) },
                            modifier = Modifier.onGloballyPositioned { drag.folderBounds[sub.id] = it.boundsInWindow() },
                        )
                    } }
                    if (canAddInside) SubfolderAction(CahangirIcons.Plus, stringResource(R.string.folder_new_inside)) {
                        callbacks.createSubfolder(folderId)?.let { onOpenFolder(it) }
                    }
                    if (nested) SubfolderAction(CahangirIcons.ArrowUpRight, stringResource(R.string.folder_move_out)) {
                        callbacks.unnestFolder(folderId)
                    }
                }
                Spacer(Modifier.height(Spacing.m))
            }
            if (cell.apps.isEmpty()) Text(stringResource(R.string.folder_empty_inside), style = MaterialTheme.typography.bodyMedium,
                color = CahangirColors.TextMuted, modifier = Modifier.padding(vertical = Spacing.s))
            val shape = RoundedCornerShape(Radii.small)
            cell.apps.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { entry -> key(entry.key) {
                        DisposableEffect(entry.key) { onDispose { drag.bounds.remove(entry.key) } }
                        val isTarget = target == entry.key
                        Box(
                            Modifier.weight(1f)
                                .onGloballyPositioned { drag.bounds[entry.key] = it.boundsInWindow() }
                                .graphicsLayer { alpha = if (drag.dragged?.key == entry.key) 0.25f else 1f }
                                .then(if (isTarget) Modifier.border(1.dp, CahangirColors.Accent.copy(alpha = 0.6f), shape) else Modifier),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            AppItem(
                                entry = entry, iconSize = iconSize, showLabel = true, membership = membership,
                                actions = actions, onWallpaper = false, labelColor = CahangirColors.TextPrimary,
                                drag = dragFor(entry),
                            )
                        }
                    } }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(Spacing.s))
            Text(
                stringResource(if (outside) R.string.folder_release_out else R.string.folder_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = if (outside) CahangirColors.Accent else CahangirColors.TextMuted,
            )
        }

        // The dragged app follows the finger.
        val dragged = drag.dragged
        if (dragged != null && drag.pointer.isSpecified) {
            val half = with(density) { (iconSize / 2).toPx() }
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        val p = drag.pointer
                        if (!p.isSpecified) IntOffset.Zero else IntOffset((p.x - origin.x - half).roundToInt(), (p.y - origin.y - half * 1.4f).roundToInt())
                    }
                    .graphicsLayer { scaleX = 1.12f; scaleY = 1.12f; shadowElevation = 18f; shape = RoundedCornerShape(iconSize * 0.3f); clip = false },
            ) { AppIcon(dragged, iconSize) }
        }
    }
}

/** Finger-driven Applications → Home collapse. Only downward drags start it; it then follows the finger both ways. */
private class SwipeToHome(
    private val expansion: AppsExpansion,
    private val distancePx: Float,
    private val scope: CoroutineScope,
    private val close: () -> Unit,
) {
    private var pulled = 0f
    private var active = false
    private var direction = 1f // +1 = the gesture started downward, -1 = upward

    fun drag(deltaY: Float) {
        if (!active) {
            if (deltaY == 0f) return
            active = true
            pulled = 0f
            direction = if (deltaY > 0f) 1f else -1f
            expansion.beginClosing(upward = direction < 0f)
        }
        pulled = (pulled + deltaY * direction).coerceIn(0f, distancePx)
        val value = 1f - pulled / distancePx
        scope.launch { expansion.track(value) }
    }

    fun release(velocityY: Float) {
        if (!active) return
        active = false
        // Speed along the closing direction counts as a closing fling (SwipeRelease: positive = towards home).
        if (expansion.shouldOpen(velocityY * direction)) scope.launch { expansion.animateTo(true) } else close()
    }
}


/** This screen's own options: how many apps, the order, arranging, hidden apps, the layout sheet. Nothing from Home. */
@Composable
private fun AppsOptionsMenu(
    open: Boolean, onDismiss: () -> Unit, count: Int, config: AppsScreenConfig, hiddenCount: Int,
    onSort: (AppSort) -> Unit, onArrange: () -> Unit, onHidden: () -> Unit, onLayout: () -> Unit,
) {
    OptionsMenu(open, onDismiss) {
        OptionsNote(pluralStringResource(R.plurals.apps_count, count, count))
        OptionsDivider()
        OptionsNote(stringResource(R.string.apps_order))
        for (sort in AppSort.entries) {
            OptionsItem(stringResource(sortLabel(sort)), { onDismiss(); onSort(sort) }, detail = if (config.sort == sort) "✓" else null)
        }
        OptionsDivider()
        OptionsItem(stringResource(R.string.action_arrange), { onDismiss(); onArrange() }, CahangirIcons.Move)
        if (hiddenCount > 0) OptionsItem(stringResource(R.string.apps_hidden_title), { onDismiss(); onHidden() }, CahangirIcons.EyeOff, detail = hiddenCount.toString())
        OptionsItem(stringResource(R.string.apps_layout), { onDismiss(); onLayout() }, CahangirIcons.Tune)
    }
}

/** Search: a small flat pill within thumb reach (no glow, no gradient), centred under the grid. */
@Composable
private fun SlimSearch(query: String, onQuery: (String) -> Unit, onGo: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(50)
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = CahangirColors.TextPrimary),
        cursorBrush = SolidColor(CahangirColors.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onAny = { onGo() }),
        modifier = modifier.widthIn(max = 280.dp).fillMaxWidth(0.66f),
        decorationBox = { inner ->
            Row(
                Modifier.height(38.dp).clip(shape)
                    .background(CahangirColors.SurfaceMuted.copy(alpha = 0.38f))
                    .border(1.dp, CahangirColors.Hairline, shape)
                    .padding(start = Spacing.m, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(CahangirIcons.Search, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(Spacing.s))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(stringResource(R.string.search_apps), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, maxLines = 1)
                    inner()
                }
                if (query.isNotEmpty()) IconAction(CahangirIcons.Close, stringResource(R.string.clear_search), { onQuery("") }, size = 34.dp)
                else Spacer(Modifier.width(Spacing.s))
            }
        },
    )
}


/** ⋮ › Layout: the Applications grid's own settings in a glass sheet over the grid (changes apply at once). */
@Composable
private fun BoxScope.AppsLayoutSheet(open: Boolean, config: AppsScreenConfig, update: ((AppsScreenConfig) -> AppsScreenConfig) -> Unit, onDismiss: () -> Unit) {
    BackHandler(enabled = open, onBack = onDismiss)
    AnimatedVisibility(open, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(tween(Motion.MEDIUM, easing = Motion.Emphasized)) { it } + fadeIn(),
        exit = slideOutVertically(tween(Motion.SHORT)) { it } + fadeOut()) {
        val shape = RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet)
        Column(
            Modifier.fillMaxWidth().glass(shape, opacity = 1.35f, level = GlassLevel.Solid).clip(shape)
                .navigationBarsPadding().padding(horizontal = Spacing.xl, vertical = Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.apps_layout), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                IconAction(CahangirIcons.Close, stringResource(R.string.close), onDismiss)
            }
            ChoiceRow(stringResource(R.string.apps_layout_columns), listOf(0, 3, 4, 5, 6), config.columns,
                { if (it == 0) stringResource(R.string.apps_layout_auto) else it.toString() }) { c -> update { it.copy(columns = c) } }
            ChoiceRow(stringResource(R.string.apps_layout_rows), listOf(0, 4, 5, 6, 7), config.rows,
                { if (it == 0) stringResource(R.string.apps_layout_auto) else it.toString() }) { r -> update { it.copy(rows = r) } }
            SettingSlider(stringResource(R.string.apps_layout_icon), config.iconSizeDp, 40f..64f, "${config.iconSizeDp.toInt()} dp", { v -> update { it.copy(iconSizeDp = v) } }, steps = 5)
            SwitchRow(stringResource(R.string.apps_layout_labels), config.showLabels, { v -> update { it.copy(showLabels = v) } })
            SwitchRow(stringResource(R.string.apps_layout_games), config.separateGames, { v -> update { it.copy(separateGames = v) } })
            SwitchRow(stringResource(R.string.apps_layout_categories), config.showCategories, { v -> update { it.copy(showCategories = v) } })
        }
    }
}

private const val SEARCH_FOCUS_DELAY_MS = 260L
