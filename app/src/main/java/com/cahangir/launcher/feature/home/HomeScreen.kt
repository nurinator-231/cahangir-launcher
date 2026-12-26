package com.cahangir.launcher.feature.home

import com.cahangir.launcher.core.config.SpanSpec
import com.cahangir.launcher.core.system.SystemActions
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.ui.LocalLongPressClaim
import com.cahangir.launcher.ui.LongPressClaim
import com.cahangir.launcher.core.cahangir.HomeGlance
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.cahangir.launcher.core.model.HomeSwipe
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.GridRect
import com.cahangir.launcher.core.config.GesturesConfig
import com.cahangir.launcher.core.config.HomeGesture
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import com.cahangir.launcher.core.config.HomeGrid
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModuleInstance
import com.cahangir.launcher.core.config.ModuleSize
import com.cahangir.launcher.core.config.ModuleType
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.IconTile
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.SectionHeader
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.sidesPadding
import com.cahangir.launcher.feature.apps.AppsExpansion
import com.cahangir.launcher.feature.apps.panelHandOff
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppMembership
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.positionInWindow
import com.cahangir.launcher.core.config.IconZone
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.ui.AppIcon

/**
 * Editing state passed to the home screen while the Home Editor is open. In edit mode every
 * module can be moved (drag its body) and resized (drag its corner handle) on the grid.
 */
data class HomeEditing(
    val selected: EditorSection?,
    val onSelect: (EditorSection) -> Unit,
    val onMove: (id: String, col: Int, row: Int) -> Unit = { _, _, _ -> },
    val onResize: (id: String, colSpan: Int, rowSpan: Int) -> Unit = { _, _, _ -> },
    /** Pull the grid up past its end ("+" ring) to add one more screen of space below. */
    val onAddPage: (() -> Unit)? = null,
)

/** Home-level navigation and Focus controls, passed down once. */
@Stable
class HomeCallbacks(
    val openApps: (fromPanel: Boolean) -> Unit,
    val openEditor: (EditorSection) -> Unit,
    val openFocus: () -> Unit,
    /** The assistant capsule's "Assistant" label: text chat. */
    val openAssistant: () -> Unit,
    val startFocus: (Int) -> Unit,
    val pauseFocus: () -> Unit,
    val resumeFocus: () -> Unit,
    val endFocus: () -> Unit,
    /** The top-right Tools hub (add to home, edit layout, settings). */
    val openTools: () -> Unit = {},
    /** The assistant capsule's C logo: the Cahangir menu. */
    val openCahangirMenu: () -> Unit = {},
    /** The assistant capsule's microphone: the voice panel (voice-unavailable for now). */
    val openVoice: () -> Unit = {},
    /** The Cahangir day widgets: today's plan. */
    val openPlan: () -> Unit = {},
    /** The Cahangir list widgets: Tasks & reminders, the Calendar, the Timetable. */
    val openTasks: () -> Unit = {},
    val openCalendar: () -> Unit = {},
    val openTimetable: () -> Unit = {},
    /** "Start" on a plan block: Focus for the rest of it and/or the mode's app. */
    val startBlock: (com.cahangir.launcher.core.cahangir.DayRibbon.Span) -> Unit = {},
    /** The mode chip: a mode by hand for today (null = Normal), or [auto] = follow the plan again. */
    val chooseMode: (mode: com.cahangir.launcher.core.config.DayMode?, auto: Boolean) -> Unit = { _, _ -> },
    /** A gesture on empty home space (double tap, swipe down/left/right), run as the Gestures settings say. */
    val gesture: (com.cahangir.launcher.core.config.HomeGesture) -> Unit = {},
    /** A long-press on empty space while the home layout is locked (says how to unlock). */
    val layoutLocked: () -> Unit = {},
    /** The evening wrap-up: open the plan on tomorrow. */
    val planTomorrow: () -> Unit = {},
    /** The evening wrap-up: propose moving what is still open to tomorrow (a preview in the plan, saved on Confirm). */
    val moveOpenToTomorrow: () -> Unit = {},
    /** Home sections: fold or unfold section [i]. */
    val toggleSection: (Int) -> Unit = {},
)

@Composable
fun HomeScreen(
    config: LauncherConfig,
    focus: FocusState,
    dockApps: List<AppEntry>,
    dockSuggestion: AppEntry? = null,
    panelApps: List<AppEntry>,
    membership: AppMembership,
    nowMillis: Long,
    actions: AppActions,
    callbacks: HomeCallbacks,
    expansion: AppsExpansion,
    editing: HomeEditing?,
    /** Long-press menu on each home item (normal mode only); null = no item menus. */
    itemActions: HomeItemActions? = null,
    /** Today at a glance for the Cahangir day widgets (null until the plan has loaded). */
    glance: HomeGlance? = null,
    /** Drag-and-drop of panel and dock icons (normal mode only); null = icons can't be dragged. */
    onDropIcon: ((from: IconZone, key: AppKey, to: IconZone, target: AppKey?) -> Unit)? = null,
    /** The day mode on now, for the chip on the Apps panel (null = no chip). */
    dayMode: DayModeUi? = null,
    /** Today's wrap-up, shown as a pill (and its card) in the evening when the Evening settings allow it. */
    wrapUp: com.cahangir.launcher.core.cahangir.Evening.WrapUp? = null,
    /** The dock's "›" strip of today's recent apps (null = none). */
    recent: RecentStrip? = null,
    /** Icons lying freely on the home screens, Windows style (null = no desktop). */
    desktop: DesktopActions? = null,
    /** The Board of the one-line home: the page around it turns pages, draws the ground and leads to All apps. */
    embedded: Boolean = false,
) {
    val interactive = editing == null
    val selection = remember { DesktopSelection() }
    val recentState = remember { RecentStripState() }
    var desktopMenu by remember { mutableStateOf(false) }
    // Where the long press that opened the desktop menu was: New puts what it makes there.
    val spots = remember { HomeSpots() }
    var pressSpot by remember { mutableStateOf<com.cahangir.launcher.core.config.HomeSpot?>(null) }
    BackHandler(enabled = selection.active) { selection.end() }
    LaunchedEffect(interactive) { if (!interactive) { selection.end(); desktopMenu = false } }
    val claim = remember { LongPressClaim() }
    val dropIcon by rememberUpdatedState(onDropIcon)
    val iconDrag = remember(claim) { HomeIconDrag(claim) { from, key, to, target -> dropIcon?.invoke(from, key, to, target) } }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val arranging = if (interactive) itemActions?.arranging else null
    val currentItemActions by rememberUpdatedState(itemActions)
    val currentArranging by rememberUpdatedState(arranging)
    // Back (or a tap on empty space) ends arranging one item in place.
    BackHandler(enabled = arranging != null) { itemActions?.onArrange(null) }
    // Swipe up → All apps, driven by the finger: the Applications surface grows with the drag, follows it back down,
    // and on release opens or returns by distance and fling speed (SwipeRelease), settling with a spring.
    val distancePx = with(LocalDensity.current) { SWIPE_DISTANCE.toPx() }
    val openApps by rememberUpdatedState(callbacks.openApps)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val shadePx = with(LocalDensity.current) { SHADE_DISTANCE.toPx() }
    // Swipe down on home → the system notification shade (as on One UI).
    val swipe = remember(expansion, distancePx) {
        SwipeToApps(expansion, distancePx, shadePx, scope, open = { openApps(false) }, openShade = { callbacks.gesture(HomeGesture.SWIPE_DOWN) })
    }
    // Also from a scrolling module, once it can't scroll further (nested scroll, so it never fights the module).
    val swipeUp = remember(swipe) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                // Pulling back down while tracking shrinks the surface before any module scrolls.
                if (source == NestedScrollSource.UserInput && swipe.active && available.y > 0f) Offset(0f, swipe.drag(available.y)) else Offset.Zero

            // What the home scroll (or a module) could not use: up at the bottom → Applications, down at the top → shade.
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && available.y != 0f) Offset(0f, swipe.drag(available.y)) else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                swipe.release(available.y)
                return Velocity.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (swipe.active) { swipe.release(available.y); return available }
                return Velocity.Zero
            }
        }
    }
    val dragState = rememberDraggableState { delta -> swipe.drag(delta) }
    val doubleTap = config.gestures.doubleTap.active
    val sideways = config.gestures.swipeLeft.active || config.gestures.swipeRight.active
    val sidewaysPx = with(LocalDensity.current) { GesturesConfig.SWIPE_DP.dp.toPx() }
    val gestures = if (!interactive || selection.active) Modifier else Modifier
        .then(if (embedded) Modifier else Modifier.nestedScroll(swipeUp))
        // Long-press empty space → edit the home layout (as on One UI). A press on a home item is the item's own.
        // Double tap (when set) runs its gesture; only then does a single tap wait to tell the two apart.
        .pointerInput(doubleTap) {
            detectTapGestures(
                onTap = {
                    if (recentState.open) recentState.open = false
                    else if (currentArranging != null) currentItemActions?.onArrange(null)
                },
                onDoubleTap = if (doubleTap) { _ -> if (currentArranging == null && !claim.onItem) callbacks.gesture(HomeGesture.DOUBLE_TAP) } else null,
                onLongPress = { at ->
                    // Long-press on empty space: the desktop menu (as on a computer), which also leads to the home editor.
                    if (!claim.onItem) {
                        if (desktop != null && currentArranging == null) { pressSpot = spots.at(rootOrigin + at); desktopMenu = true }
                        else if (config.lockLayout) callbacks.layoutLocked() else callbacks.openEditor(EditorSection.MODULES)
                    }
                },
            )
        }
        .then(
            if (!sideways || embedded) Modifier else Modifier.pointerInput(sidewaysPx) {
                // Sideways swipes on empty space: measured over the whole drag, fired once on release.
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = { GesturesConfig.horizontal(dx, 0f, sidewaysPx)?.let(callbacks.gesture) },
                    onDragCancel = { dx = 0f },
                    onHorizontalDrag = { change, amount -> change.consume(); dx += amount },
                )
            },
        )
        .then(if (embedded) Modifier else Modifier.draggable(dragState, Orientation.Vertical, onDragStopped = { velocity -> swipe.release(velocity) }))

    // The evening wrap-up: a pill in the top row, its card over home. "Not tonight" hides it until tomorrow.
    val today = remember(nowMillis / 60_000L) {
        java.time.Instant.ofEpochMilli(nowMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
    }
    var wrapDismissedDay by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(-1L) }
    var wrapOpen by remember { mutableStateOf(false) }
    val showWrap = interactive && arranging == null && config.evening.wrapUp && wrapUp != null && !wrapUp.isEmpty &&
        dayMode?.mode == com.cahangir.launcher.core.config.DayMode.EVENING && wrapDismissedDay != today
    androidx.compose.runtime.LaunchedEffect(showWrap) { if (!showWrap) wrapOpen = false }
    BackHandler(enabled = wrapOpen) { wrapOpen = false }
    Box(Modifier.fillMaxSize().onGloballyPositioned { rootOrigin = it.positionInWindow() }.then(gestures)) {
    CompositionLocalProvider(LocalHomeIconDrag provides iconDrag.takeIf { interactive && onDropIcon != null && arranging == null }) {
        // Gentle scrims only where text and the dock sit; the middle stays pure wallpaper.
        val scrim = CahangirColors.Scrim
        if (!embedded) Box(Modifier.fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(scrim, Color.Transparent))))
        if (!embedded) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(240.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, scrim))),
        )

        Column(Modifier.fillMaxSize().systemBarsPadding().sidesPadding().padding(horizontal = config.home.horizontalPaddingDp.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                if (showWrap && wrapUp != null) WrapUpPill(wrapUp, { wrapOpen = true })
                Spacer(Modifier.weight(1f))
                if (selection.active) {
                    Text(stringResource(R.string.desktop_selected, selection.ids.size), style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        color = CahangirColors.WallpaperText, modifier = Modifier.padding(end = Spacing.s))
                    if (selection.ids.isNotEmpty()) PillButton(stringResource(R.string.desktop_remove), { desktop?.remove(selection.ids); selection.ids = emptySet() }, primary = false)
                    Spacer(Modifier.width(Spacing.s))
                    PillButton(stringResource(R.string.home_item_arrange_done), { selection.end() })
                } else if (arranging != null) {
                    PillButton(stringResource(R.string.home_item_arrange_done), { itemActions?.onArrange(null) })
                } else if (interactive) {
                    IconTile(CahangirIcons.Tools, stringResource(R.string.tools_open), callbacks.openTools)
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }
            CompositionLocalProvider(LocalLongPressClaim provides claim) {
                HomeCanvas(
                    config = config,
                    spots = spots,
                    editing = editing,
                    itemActions = if (interactive) itemActions else null,
                    claim = claim,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onToggleSection = callbacks.toggleSection,
                    desktopLayer = if (desktop == null) null else { p ->
                        DesktopLayer(config.home, p, membership, actions, desktop, selection, claim, interactive = interactive && arranging == null)
                    },
                ) { module, size, live ->
                    ModuleContent(module, size, config, focus, panelApps, membership, nowMillis, actions, callbacks, expansion, live, glance, dayMode)
                }
            }
            Spacer(Modifier.height(Spacing.s))
            if (!embedded && !config.hasVisibleAllAppsEntry()) {
                // The dock and panel can both be hidden, but All apps must stay reachable by a visible control.
                FallbackAllApps({ callbacks.openApps(false) }, enabled = interactive)
                Spacer(Modifier.height(Spacing.m))
            }
            // On its side the room is for the Board itself: the same apps are on the arc, one swipe away.
            val low = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp * 1.12f }
            if (config.dock.visible && (!embedded || config.line.boardDock && !low || editing?.selected == EditorSection.DOCK)) {
                DockEditable(editing) {
                    Column {
                        if (config.home.showSectionLabels) {
                            SectionHeader(stringResource(R.string.dock_title), onWallpaper = true)
                            Spacer(Modifier.height(Spacing.xs))
                        }
                        Dock(config.dock, dockApps, membership, actions, enabled = interactive, onOpenAll = { callbacks.openApps(false) }, suggestion = dockSuggestion, recent = recent, recentState = recentState)
                    }
                }
            }
            Spacer(Modifier.height(if (embedded && low) 26.dp else Spacing.m))
        }
    }
        // The icon being dragged follows the finger, slightly lifted (as in All apps).
        val lifted = iconDrag.dragged
        val liftedSize = iconDrag.draggedSize
        if (lifted != null && liftedSize != null && iconDrag.pointer.isSpecified) {
            val half = with(LocalDensity.current) { (liftedSize / 2).toPx() }
            Box(
                Modifier
                    .offset {
                        val p = iconDrag.pointer
                        if (!p.isSpecified) IntOffset.Zero
                        else IntOffset((p.x - rootOrigin.x - half).roundToInt(), (p.y - rootOrigin.y - half * 1.4f).roundToInt())
                    }
                    .graphicsLayer { scaleX = 1.12f; scaleY = 1.12f; shadowElevation = 18f; shape = RoundedCornerShape(liftedSize * 0.3f); clip = false },
            ) { AppIcon(lifted.second, liftedSize) }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = wrapOpen && wrapUp != null,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(Motion.SHORT)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(Motion.SHORT)),
        ) {
            val w = wrapUp
            // The card settles down into place as the scrim fades in (a fresh start each time it opens).
            val appear = remember { androidx.compose.animation.core.Animatable(0f) }
            androidx.compose.runtime.LaunchedEffect(Unit) { appear.animateTo(1f, androidx.compose.animation.core.tween(Motion.MEDIUM)) }
            Box(
                Modifier.fillMaxSize().background(CahangirColors.Scrim)
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { wrapOpen = false }
                    .systemBarsPadding().padding(horizontal = Spacing.l, vertical = 56.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (w != null) WrapUpCard(
                    w,
                    onPlanTomorrow = { wrapOpen = false; callbacks.planTomorrow() },
                    onMoveOpen = { wrapOpen = false; callbacks.moveOpenToTomorrow() },
                    onNotTonight = { wrapOpen = false; wrapDismissedDay = today },
                    modifier = Modifier.graphicsLayer {
                        val p = appear.value
                        translationY = (1f - p) * -24.dp.toPx()
                        scaleX = 0.96f + 0.04f * p
                        scaleY = 0.96f + 0.04f * p
                    },
                )
            }
        }
        if (desktop != null) DesktopMenu(
            visible = desktopMenu,
            snap = config.home.desktopSnap,
            desktop = desktop,
            at = pressSpot,
            canAddSection = config.home.pages < com.cahangir.launcher.core.config.HomeGrid.MAX_PAGES,
            onDismiss = { desktopMenu = false },
            onSelect = { desktopMenu = false; selection.active = true },
            onEditHome = { desktopMenu = false; if (config.lockLayout) callbacks.layoutLocked() else callbacks.openEditor(EditorSection.MODULES) },
        )
    }
}

/** The free-layout grid: each visible module at its cell rectangle. */
@Composable
private fun HomeCanvas(
    config: LauncherConfig,
    spots: HomeSpots,
    editing: HomeEditing?,
    itemActions: HomeItemActions?,
    claim: LongPressClaim,
    modifier: Modifier,
    onToggleSection: (Int) -> Unit = {},
    /** The desktop icons of home screen p, drawn over its grid. */
    desktopLayer: (@Composable (Int) -> Unit)? = null,
    content: @Composable (ModuleInstance, DpSize, Boolean) -> Unit,
) {
    val arranging = itemActions?.arranging
    // Arranging one item in place: only that item gets the move/resize controls (saved at once, no editor).
    fun editingFor(id: String, section: EditorSection): HomeEditing? = editing
        ?: itemActions?.takeIf { it.arranging == id }?.let { a -> HomeEditing(selected = section, onSelect = {}, onMove = a.onMove, onResize = a.onResize) }
    val layout = config.home
    // One screen of rows fills the space above the fixed dock; more screens continue below it and scroll.
    BoxWithConstraints(modifier) {
        val cols = layout.gridColumns
        val rows = layout.totalRows
        spots.cols = cols
        spots.rows = layout.gridRows
        spots.pages = layout.pages
        val cellW = maxWidth / cols
        // With the phone on its side a screen of rows is higher than the display: the cells keep their size and it scrolls.
        val wide = maxWidth > maxHeight * 1.4f
        val cellH = (maxHeight / layout.gridRows).let { if (wide) maxOf(it, 82.dp) else it }
        val scroll = rememberScrollState()
        // Scrolling down to more screens is for placing widgets: in normal use the home only scrolls when something
        // actually sits below the first screen (so nothing is ever out of reach), and empty extra screens stay hidden.
        val firstScreenOnly = layout.modules.none { it.visible && it.isPlaced && it.rect.bottom > layout.gridRows } &&
            layout.widgets.none { it.isPlaced && it.rect.bottom > layout.gridRows }
        val scrolls = if (wide || editing != null || arranging != null) true else layout.pages > 1 && !firstScreenOnly
        val density = LocalDensity.current
        val haptics = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val canExtend by rememberUpdatedState(editing?.onAddPage != null && layout.pages < HomeGrid.MAX_PAGES)
        val addPage by rememberUpdatedState(editing?.onAddPage)
        val extend = remember(scope) {
            PullToExtend(with(density) { 112.dp.toPx() }, scope, canExtend = { canExtend }, onExtend = { addPage?.invoke() },
                onArmed = { haptics.performHapticFeedback(ArmedHaptic) })
        }
        // A new screen was added: glide down to it.
        var lastPages by remember { mutableIntStateOf(layout.pages) }
        LaunchedEffect(layout.pages) {
            if (editing != null && layout.pages > lastPages) { withFrameNanos { }; scroll.animateScrollTo(scroll.maxValue, Motion.surfaceSpring()) }
            lastPages = layout.pages
        }
        // Items whose top row lies in [rowFrom, rowTo), drawn [shift] rows higher (a section draws its own rows from 0).
        @Composable
        fun drawItems(rowFrom: Int, rowTo: Int, shift: Int) {
                layout.modules.filter { it.visible && it.moduleType != null && it.isPlaced && it.row in rowFrom until rowTo }.forEach { m ->
                    key(m.id) {
                        val section = if (m.moduleType == ModuleType.CLOCK) EditorSection.CLOCK
                            else if (m.moduleType == ModuleType.APPS_PANEL) EditorSection.APPS_PANEL else EditorSection.MODULES
                        val itemEditing = editingFor(m.id, section)
                        PlacedItem(m.id, m.rect, HomeGrid.spec(m.moduleType, cols, layout.gridRows), section, config, cellW, cellH, itemEditing,
                            menu = itemActions?.takeIf { arranging == null }?.let { a ->
                                HomeItemMenuSpec(isWidget = false, onArrange = { a.onArrange(m.id) }, onSettings = { a.onSettings(section) }, onRemove = { a.onRemove(m.id) })
                            }, claim = claim, shift = shift) { size -> content(m, size, itemEditing == null) }
                    }
                }
                // Native widgets on the same grid: placed, moved and resized like modules, within their app's own sizes.
                layout.widgets.filter { it.isPlaced && it.row in rowFrom until rowTo }.forEach { w ->
                    key(w.gridId) {
                        val itemEditing = editingFor(w.gridId, EditorSection.MODULES)
                        PlacedItem(w.gridId, w.rect, w.spec(cols, layout.gridRows), EditorSection.MODULES, config, cellW, cellH, itemEditing,
                            menu = itemActions?.takeIf { arranging == null }?.let { a ->
                                HomeItemMenuSpec(isWidget = true, onArrange = { a.onArrange(w.gridId) }, onSettings = null, onRemove = { a.onRemove(w.gridId) })
                            }, claim = claim, shift = shift) { size ->
                            HomeWidgetView(w, size, interactive = itemEditing == null)
                        }
                    }
                }
        }
        // 2–3 screens in normal use: sections (named, folding, settling, with dots and the optional roll).
        val sectioned = !wide && editing == null && arranging == null && scrolls && layout.pages > 1
        val viewportH = maxHeight
        Box(Modifier.fillMaxSize()) {
        if (sectioned) {
            SectionedHome(layout, pageHeight = cellH * layout.gridRows, viewportHeight = viewportH, scroll = scroll, onToggleCollapsed = onToggleSection) { p ->
                Box(Modifier.fillMaxWidth().height(cellH * layout.gridRows).onGloballyPositioned { spots.page(p, it.positionInWindow(), it.size) }) {
                    drawItems(p * layout.gridRows, (p + 1) * layout.gridRows, p * layout.gridRows)
                    desktopLayer?.invoke(p)
                }
            }
        } else {
        // Moving or resizing an item: other fingers scroll the screens under it, and so does the item at the grid's edge.
        val gridDrag = remember(scroll, scope) { GridDragScroll(scroll, scope) }
        val scroller = remember { ScrollerFinger() }
        gridDrag.pagePx = with(density) { cellH.toPx() } * layout.gridRows
        gridDrag.pages = layout.pages
        val holding = gridDrag.held != null
        LaunchedEffect(holding) {
            if (holding) gridDrag.edgeScroll(with(density) { 56.dp.toPx() }, with(density) { 14.dp.toPx() }) { scroller.id != null }
        }
        Column(Modifier.fillMaxWidth().then(if (editing != null) Modifier.nestedScroll(extend.connection) else Modifier)
            .then(if (editing != null || arranging != null) Modifier.gridDragScroll(gridDrag, scroller) else Modifier)
            .verticalScroll(scroll, enabled = scrolls)) {
            Box(Modifier.fillMaxWidth().height(cellH * rows).onGloballyPositioned { c ->
                // The screens lie one under the other in this column.
                val pageH = c.size.height.toFloat() / layout.pages.coerceAtLeast(1)
                val top = c.positionInWindow()
                for (p in 0 until layout.pages) spots.page(p, top + Offset(0f, pageH * p), androidx.compose.ui.unit.IntSize(c.size.width, pageH.toInt()))
            }) {
                if (editing != null || arranging != null) GridGuides(cols, rows, cellW, cellH)
                CompositionLocalProvider(LocalGridDrag provides gridDrag.takeIf { editing != null || arranging != null }) {
                    drawItems(0, Int.MAX_VALUE, 0)
                }
                if (desktopLayer != null) for (p in 0 until layout.pages) {
                    Box(Modifier.offset(y = cellH * layout.gridRows * p).fillMaxWidth().height(cellH * layout.gridRows)) { desktopLayer(p) }
                }
            }
        }
        }
        if (editing != null) PullToExtendIndicator(extend.progress, extend.pull, extend.settle.value,
            Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s))
        }
    }
}

/** Faint dots at the cell corners, so the grid is visible while arranging. */
@Composable
private fun GridGuides(cols: Int, rows: Int, cellW: Dp, cellH: Dp) {
    val dot = CahangirColors.WallpaperText.copy(alpha = 0.35f)
    for (r in 0..rows) for (c in 0..cols) {
        Box(
            Modifier.offset(cellW * c - 2.dp, cellH * r - 2.dp).size(4.dp).clip(CircleShape).background(dot),
        )
    }
}

/** The long-press menu of one home item. */
private class HomeItemMenuSpec(val isWidget: Boolean, val onArrange: () -> Unit, val onSettings: (() -> Unit)?, val onRemove: () -> Unit)

/** What [PlacedItem] needs of a module or widget: its grid id and rectangle. */
private data class GridItem(val id: String, val rect: GridRect) {
    val col get() = rect.col
    val row get() = rect.row
    val colSpan get() = rect.colSpan
    val rowSpan get() = rect.rowSpan
}

/**
 * One module or widget on the grid. In edit mode: tap selects it, dragging the body moves it, dragging the
 * corner handle resizes it. The snapped target is previewed live (accent = fits, red = blocked);
 * an invalid drop simply snaps back.
 */
@Composable
private fun PlacedItem(
    id: String,
    rect: GridRect,
    spec: SpanSpec,
    section: EditorSection,
    config: LauncherConfig,
    cellW: Dp,
    cellH: Dp,
    editing: HomeEditing?,
    /** Normal mode: what a long-press on this item offers (null = no menu). */
    menu: HomeItemMenuSpec? = null,
    claim: LongPressClaim? = null,
    /** Rows to draw the item higher by (inside a home section, which starts at its own row 0). */
    shift: Int = 0,
    content: @Composable (DpSize) -> Unit,
) {
    val m = GridItem(id, rect)
    var menuOpen by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val cellWpx = with(density) { cellW.toPx() }
    val cellHpx = with(density) { cellH.toPx() }
    var moveBy by remember { mutableStateOf(Offset.Zero) }
    var resizeBy by remember { mutableStateOf(Offset.Zero) }
    var moving by remember { mutableStateOf(false) }
    var resizing by remember { mutableStateOf(false) }
    // Gesture handlers outlive recompositions: they must read the *current* module and layout,
    // not the ones captured when the gesture detector started (e.g. before a resize).
    val currentM by rememberUpdatedState(m)
    val currentLayout by rememberUpdatedState(config.home)
    val currentSpec by rememberUpdatedState(spec)
    // Held while the screens scroll under it (another finger, or the item at the grid's edge): it stays under its finger.
    val gridDrag = LocalGridDrag.current
    val scrolledPx: () -> Float = { gridDrag?.scrolled?.toFloat() ?: 0f }
    val candidate = when {
        moving -> m.rect.copy(col = (m.col + moveBy.x / cellWpx).roundToInt(), row = (m.row + (moveBy.y + scrolledPx()) / cellHpx).roundToInt())
        resizing -> m.rect.copy(
            colSpan = (m.colSpan + resizeBy.x / cellWpx).roundToInt().coerceIn(spec.minCols, spec.maxCols),
            rowSpan = (m.rowSpan + (resizeBy.y + scrolledPx()) / cellHpx).roundToInt().coerceIn(spec.minRows, spec.maxRows),
        )
        else -> m.rect
    }
    val valid = !(moving || resizing) || HomeGrid.canPlace(config.home, m.id, candidate)
    LaunchedEffect(candidate) { if (moving || resizing) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    // While resizing, the module itself takes the new size (if it fits) so the content reflows live.
    val shown: GridRect = if (resizing && valid) candidate else m.rect
    val size = DpSize(cellW * shown.colSpan, cellH * shown.rowSpan)

    // Drop target preview (edit mode, while moving or resizing).
    if (editing != null && (moving || resizing)) {
        val color = if (valid) CahangirColors.Accent else CahangirColors.Danger
        Box(
            Modifier.offset(cellW * candidate.col, cellH * candidate.row)
                .size(cellW * candidate.colSpan, cellH * candidate.rowSpan)
                .padding(3.dp)
                .clip(RoundedCornerShape(Radii.card))
                .background(color.copy(alpha = 0.16f))
                .border(1.5.dp, color.copy(alpha = 0.8f), RoundedCornerShape(Radii.card)),
        )
    }

    val shape = RoundedCornerShape(Radii.card)
    val selected = editing?.selected == section
    val roll = LocalRollFrame.current
    Box(
        Modifier
            .offset { IntOffset((cellWpx * shown.col + if (moving) moveBy.x else 0f).roundToInt(), (cellHpx * (shown.row - shift) + if (moving) moveBy.y + scrolledPx() else 0f).roundToInt()) }
            .size(size)
            .rollLayer(roll, { cellHpx * (shown.row - shift) }, { cellHpx * shown.rowSpan })
            .graphicsLayer { if (moving) { scaleX = 1.03f; scaleY = 1.03f; alpha = 0.92f } }
            .then(
                if (editing == null && menu != null && claim != null) Modifier.homeItemLongPress(claim) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuOpen = true
                } else Modifier,
            )
            .then(
                if (editing == null) Modifier else Modifier
                    .padding(2.dp)
                    .border(if (selected) 1.5.dp else 1.dp, if (selected) CahangirColors.Accent else CahangirColors.WallpaperText.copy(alpha = 0.3f), shape)
                    .clip(shape)
                    .pointerInput(m.id, cellWpx, cellHpx) {
                        detectDragGestures(
                            onDragStart = { moving = true; moveBy = Offset.Zero },
                            onDragEnd = {
                                val cm = currentM
                                val target = cm.rect.copy(col = (cm.col + moveBy.x / cellWpx).roundToInt(), row = (cm.row + (moveBy.y + scrolledPx()) / cellHpx).roundToInt())
                                if (target != cm.rect && HomeGrid.canPlace(currentLayout, cm.id, target)) editing.onMove(cm.id, target.col, target.row)
                                moving = false; moveBy = Offset.Zero; gridDrag?.drop()
                            },
                            onDragCancel = { moving = false; moveBy = Offset.Zero; gridDrag?.drop() },
                        ) { change, amount -> change.consume(); gridDrag?.pickUp(change.id); moveBy += amount }
                    }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { editing.onSelect(section) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        content(size)
        if (menu != null) HomeItemMenu(menuOpen, { menuOpen = false }, menu.isWidget, menu.onArrange, menu.onSettings, menu.onRemove)
        if (editing != null) {
            val handleLabel = stringResource(R.string.layout_resize_handle)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 6.dp)
                    // Near the screen edge, gesture navigation would read this drag as Back.
                    .systemGestureExclusion()
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(CahangirColors.Accent)
                    .semantics { contentDescription = handleLabel }
                    .pointerInput(m.id, cellWpx, cellHpx) {
                        detectDragGestures(
                            onDragStart = { resizing = true; resizeBy = Offset.Zero },
                            onDragEnd = {
                                val cm = currentM
                                val s = currentSpec
                                val target = cm.rect.copy(
                                    colSpan = (cm.colSpan + resizeBy.x / cellWpx).roundToInt().coerceIn(s.minCols, s.maxCols),
                                    rowSpan = (cm.rowSpan + (resizeBy.y + scrolledPx()) / cellHpx).roundToInt().coerceIn(s.minRows, s.maxRows),
                                )
                                if (target != cm.rect && HomeGrid.canPlace(currentLayout, cm.id, target)) editing.onResize(cm.id, target.colSpan, target.rowSpan)
                                resizing = false; resizeBy = Offset.Zero; gridDrag?.drop()
                            },
                            onDragCancel = { resizing = false; resizeBy = Offset.Zero; gridDrag?.drop() },
                        ) { change, amount -> change.consume(); gridDrag?.pickUp(change.id); resizeBy += amount }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(CahangirIcons.Resize, null, tint = CahangirColors.OnAccent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Renders a module's content for its cell area. */
@Composable
private fun ModuleContent(
    module: ModuleInstance,
    size: DpSize,
    config: LauncherConfig,
    focus: FocusState,
    panelApps: List<AppEntry>,
    membership: AppMembership,
    nowMillis: Long,
    actions: AppActions,
    callbacks: HomeCallbacks,
    expansion: AppsExpansion,
    interactive: Boolean,
    glance: HomeGlance?,
    dayMode: DayModeUi?,
) {
    // 1 column → icon form; 2 → compact card; 3+ → the full card filling its area.
    val sized = module.copy(
        size = when {
            module.colSpan <= 1 -> ModuleSize.SMALL
            module.colSpan == 2 -> ModuleSize.MEDIUM
            else -> ModuleSize.LARGE
        },
        align = com.cahangir.launcher.core.config.HorizontalAlign.CENTER,
    )
    when (module.moduleType) {
        ModuleType.CLOCK -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            ClockModule(config.clock, nowMillis, fitInto = size)
        }
        ModuleType.FOCUS -> FocusModule(sized, focus, nowMillis, callbacks, interactive)
        ModuleType.ASSISTANT -> AssistantModule(
            sized,
            AssistantActions(callbacks.openCahangirMenu, callbacks.openAssistant, callbacks.openVoice).takeIf { interactive },
        )
        ModuleType.APPS_PANEL -> {
            // The panel shows as many rows as its grid area holds.
            val p = config.appsPanel
            val chip = dayMode?.takeIf { it.chipVisible && interactive }
            val header = if (p.showHeader) 30f else if (chip != null) 34f else 0f
            val cell = p.iconSizeDp + (if (p.showLabels) 24f else 0f) + 16f
            val fitRows = ((size.height.value - header - 26f + p.rowSpacingDp) / (cell + p.rowSpacingDp)).toInt().coerceAtLeast(1)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                AppsPanel(
                    config = p.copy(rows = minOf(p.rows, fitRows)),
                    apps = panelApps,
                    membership = membership,
                    actions = actions,
                    enabled = interactive,
                    onOpenAll = { callbacks.openApps(true) },
                    onEdit = { callbacks.openEditor(EditorSection.APPS_PANEL) }.takeIf { interactive },
                    modeChip = chip?.let { ui ->
                        @Composable { DayModeChip(ui, enabled = true, onChoose = callbacks.chooseMode, onSettings = { callbacks.openEditor(EditorSection.MODES) }) }
                    },
                    surfaceModifier = Modifier
                        .onGloballyPositioned { expansion.panelBounds = it.boundsInWindow() }
                        .panelHandOff(expansion),
                )
            }
        }
        ModuleType.DAY_TIME -> DayTimeModule(glance, callbacks.openPlan.takeIf { interactive }, startFor(config, glance, callbacks, interactive))
        ModuleType.NEXT_UP -> NextUpModule(glance, callbacks.openPlan.takeIf { interactive }, startFor(config, glance, callbacks, interactive))
        ModuleType.AGENDA -> AgendaModule(glance, callbacks.openPlan.takeIf { interactive })
        ModuleType.NEXT_LESSON -> NextLessonModule(LocalCahangirHome.current, nowMillis, callbacks.openTimetable.takeIf { interactive })
        ModuleType.TASKS -> TasksModule(LocalCahangirHome.current, nowMillis, callbacks.openTasks.takeIf { interactive })
        ModuleType.OCCASIONS -> OccasionsModule(LocalCahangirHome.current, callbacks.openCalendar.takeIf { interactive })
        null -> Unit
    }
}

/** "Start" for a plan block where the settings offer it (never in the editor). */
private fun startFor(
    config: LauncherConfig,
    glance: HomeGlance?,
    callbacks: HomeCallbacks,
    interactive: Boolean,
): (com.cahangir.launcher.core.cahangir.DayRibbon.Span) -> (() -> Unit)? = { span ->
    if (interactive && glance != null && com.cahangir.launcher.core.cahangir.DayModes.canStart(config.modes, span, glance.nowMin)) {
        { callbacks.startBlock(span) }
    } else null
}

/** The dock in edit mode: a tap selects its settings (it isn't moved on the grid). */
@Composable
private fun DockEditable(editing: HomeEditing?, content: @Composable () -> Unit) {
    if (editing == null) {
        content()
        return
    }
    val shape = RoundedCornerShape(Radii.card)
    val selected = editing.selected == EditorSection.DOCK
    Box(
        Modifier
            .clip(shape)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) CahangirColors.Accent else CahangirColors.WallpaperText.copy(alpha = 0.25f), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { editing.onSelect(EditorSection.DOCK) }
            .padding(Spacing.xs),
    ) { content() }
}

/** Distance of a full swipe from home to Applications. */
private val SWIPE_DISTANCE = 360.dp

/** A downward drag on home this long opens the notification shade. */
private val SHADE_DISTANCE = 48.dp

/** Finger-driven Home → Applications expansion; the gesture rules live in [HomeSwipe] (unit-tested). */
private class SwipeToApps(
    private val expansion: AppsExpansion,
    distancePx: Float,
    shadePx: Float,
    private val scope: CoroutineScope,
    private val open: () -> Unit,
    private val openShade: () -> Unit,
) {
    private val model = HomeSwipe(distancePx, shadePx)
    val active: Boolean get() = model.active

    /** [deltaY] in px (negative = up). Returns the part it consumed. */
    fun drag(deltaY: Float): Float {
        val step = model.drag(deltaY)
        when (val e = step.event) {
            is HomeSwipe.Event.Track -> {
                if (e.begin) expansion.beginTracking(fromPanel = false)
                scope.launch { expansion.track(e.progress) }
            }
            HomeSwipe.Event.Shade -> openShade()
            else -> Unit
        }
        return step.consumed
    }

    fun release(velocityY: Float) {
        when (model.release(velocityY, expansion::shouldOpen)) {
            HomeSwipe.Event.Open -> open()
            HomeSwipe.Event.Return -> scope.launch { expansion.animateTo(false) }
            else -> Unit
        }
    }
}
