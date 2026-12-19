package com.cahangir.launcher.ui

import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.core.graphics.drawable.toBitmap
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.IconAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.apps.IconCache
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.onWallpaper

val LocalIconCache = staticCompositionLocalOf<IconCache> { error("IconCache not provided") }

/** How icons are drawn (shape, pack, monochrome, depth); the apps' own icons until the user changes it. */
val LocalIconStyle = staticCompositionLocalOf { com.cahangir.launcher.data.apps.IconStyle() }

/** All per-app actions, passed down once instead of many separate lambdas. */
@Stable
class AppActions(
    val launch: (AppEntry) -> Unit,
    /** Launch from a pressed icon: the app opens out of it ([LaunchFrom]). */
    val launchFrom: (AppEntry, LaunchFrom?) -> Unit = { entry, _ -> launch(entry) },
    /** True when a tap opens the app right away (no pause question), so the opening card may play. */
    val launchesAtOnce: (AppEntry) -> Boolean = { false },
    val addToDock: (AppEntry) -> Unit,
    val removeFromDock: (AppEntry) -> Unit,
    val addToPanel: (AppEntry) -> Unit,
    val removeFromPanel: (AppEntry) -> Unit,
    /** Puts the app (or folder) on the home desktop, or takes it off. */
    val addToDesktop: (AppEntry) -> Unit = {},
    val removeFromDesktop: (AppEntry) -> Unit = {},
    val toggleHidden: (AppEntry) -> Unit,
    /** Asks for a name, then creates a folder holding this app. */
    val createFolder: (AppEntry) -> Unit,
    /** Lets the user pick an existing folder (or a new one) for this app. */
    val chooseFolder: (AppEntry) -> Unit,
    val removeFromFolder: (AppEntry) -> Unit,
    /** From a folder opened on home: rename it, and take one app out of it. */
    val renameFolder: (folderId: String, name: String) -> Unit = { _, _ -> },
    val takeOutOfFolder: (folderId: String, AppEntry) -> Unit = { _, app -> removeFromFolder(app) },
    /** Opens All apps in arrange mode. */
    val arrange: () -> Unit,
    val toggleDistracting: (AppEntry) -> Unit,
    val openInfo: (AppEntry) -> Unit,
    /** The app's own shortcuts; called off the main thread. Empty unless Cahangir is the default home app. */
    val loadShortcuts: (AppEntry) -> List<ShortcutInfo> = { emptyList() },
    val shortcutIcon: (ShortcutInfo, Int) -> Drawable? = { _, _ -> null },
    val startShortcut: (ShortcutInfo) -> Unit = {},
    /** Called off the main thread. False for system apps. */
    val canUninstall: (AppEntry) -> Boolean = { false },
    /** Opens the system uninstall confirmation. */
    val uninstall: (AppEntry) -> Unit = {},
    /** Moves the app into / out of the separate Games place. */
    val toggleGame: (AppEntry) -> Unit = {},
    /** Long-press menu: make this shortcut what a swipe up on the icon opens (again = back to normal). */
    val toggleSwipeShortcut: (AppEntry, ShortcutInfo) -> Unit = { _, _ -> },
    /** A quick swipe up on an icon that has a chosen shortcut. */
    val openSwipeShortcut: (AppEntry) -> Unit = {},
    /** "Swipe up opens…": this app's shortcuts incl. pinned ones (off the main thread), and the choice itself. */
    val swipeChoices: (AppEntry) -> List<ShortcutInfo> = { emptyList() },
    val setSwipeAction: (AppEntry, com.cahangir.launcher.core.model.SwipeAction?) -> Unit = { _, _ -> },
    val otherApps: () -> List<AppEntry> = { emptyList() },
    /** Installed WhatsApp package, or null. */
    val whatsApp: () -> String? = { null },
)

/** App id → shortcut id that a swipe up on its icon opens ([com.cahangir.launcher.data.apps.SwipeShortcuts]). */
val LocalSwipeShortcuts = androidx.compose.runtime.staticCompositionLocalOf<Map<String, String>> { emptyMap() }

/**
 * Catches a quick upward swipe that starts on the icon (only for apps with a chosen swipe shortcut). It claims the
 * swipe the moment it is clearly upward, before the home screen's own swipe-up (All apps) can take it.
 */
internal fun Modifier.swipeUpOpens(onSwipe: (() -> Unit)?): Modifier = if (onSwipe == null) this else pointerInput(onSwipe) {
    val slop = viewConfiguration.touchSlop
    val needed = 24.dp.toPx()
    val tooLong = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var dx = 0f
        var dy = 0f
        var claimed = false
        var fired = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (!claimed && change.isConsumed) break
            val d = change.position - change.previousPosition
            dx += d.x
            dy += d.y
            if (!claimed) {
                if (change.uptimeMillis - down.uptimeMillis > tooLong) break
                if (-dy > slop && -dy > kotlin.math.abs(dx) * 1.5f) claimed = true
                else if (kotlin.math.abs(dx) > slop || dy > slop) break
            }
            if (claimed) {
                change.consume()
                if (!fired && -dy > needed) { fired = true; onSwipe() }
            }
        }
    }
}

/**
 * Drag-and-drop hooks. Positions are in window coordinates. A drag starts when the finger moves
 * after a long-press (the menu that the long-press opened is then closed), as on One UI.
 */
@Stable
class AppDrag(
    val onStart: (windowPosition: Offset) -> Unit,
    val onMove: (windowPosition: Offset) -> Unit,
    val onEnd: () -> Unit,
    val onCancel: () -> Unit,
    /**
     * The dragged app's page left the screen mid-drag (dragging to another page disposes it). The finger is still down:
     * the grid keeps tracking it and drops on release, instead of the drag being cancelled.
     */
    val onDetach: () -> Unit = onCancel,
)

/** Tap → [onTap]; long-press → [onLongPress]; long-press then move → drag via [drag]. */
internal fun Modifier.tapHoldDrag(
    key: Any,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDragBegins: () -> Unit,
    drag: AppDrag,
    coordinates: () -> LayoutCoordinates?,
): Modifier = pointerInput(key, drag) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var released = false
        val result = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull Unit
                // A real lift-off opens the app. A cancelled press (the system took the finger for its back or home
                // gesture) arrives as an already-consumed "up": that is not a tap, so nothing opens.
                if (!change.pressed) { released = !change.isConsumed; return@withTimeoutOrNull Unit }
                if (change.isConsumed || (change.position - down.position).getDistance() > slop) return@withTimeoutOrNull Unit
            }
        }
        if (result != null) { // finished before the long-press timeout
            if (released) onTap()
            return@awaitEachGesture // moved away: let the pager scroll
        }
        onLongPress()
        var dragging = false
        try {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (change.isConsumed && dragging) { drag.onCancel(); return@awaitEachGesture } // cancelled: no drop
                    break
                }
                val window = coordinates()?.takeIf { it.isAttached }?.localToWindow(change.position)
                if (window == null) { if (dragging) { drag.onDetach(); return@awaitEachGesture } else break }
                if (!dragging && (change.position - down.position).getDistance() > slop) {
                    dragging = true
                    onDragBegins()
                    drag.onStart(window)
                }
                if (dragging) {
                    change.consume()
                    drag.onMove(window)
                }
            }
        } catch (e: CancellationException) {
            if (dragging) drag.onDetach()
            throw e
        }
        if (dragging) drag.onEnd()
    }
}

/**
 * One UI-style press feedback: the icon sinks the moment the finger lands (before the app is even asked to open), and
 * the touch times go to [LaunchTrace]. It only watches the press (Initial pass, nothing consumed), so taps, long-presses,
 * drags and the pager behave exactly as before. A finger that starts moving (a scroll) lifts the icon back at once.
 */
internal fun Modifier.pressFeedback(enabled: Boolean, scale: Animatable<Float, AnimationVector1D>, scope: CoroutineScope): Modifier =
    if (!enabled) this else this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                LaunchTrace.down(down.uptimeMillis)
                scope.launch { scale.animateTo(PRESSED_SCALE, tween(PRESS_MS)) }
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) { LaunchTrace.up(change.uptimeMillis); break }
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                } finally {
                    scope.launch { scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)) }
                }
            }
        }
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }

private const val PRESSED_SCALE = 0.9f
private const val PRESS_MS = 80

/** Where an app currently is, so its long-press menu offers the right actions. */
@Immutable
data class AppMembership(
    val dock: Set<AppKey> = emptySet(),
    val panel: Set<AppKey> = emptySet(),
    val hidden: Set<AppKey> = emptySet(),
    val distracting: Set<String> = emptySet(),
    /** App → name of the folder it is in. */
    val folderOf: Map<AppKey, String> = emptyMap(),
    val hasFolders: Boolean = false,
    /** Apps that count as games (system category + the user's own marks). */
    val games: Set<AppKey> = emptySet(),
    /** Apps and folders lying on the home desktop. */
    val desktop: Set<AppKey> = emptySet(),
)

/**
 * The value that belongs to [key]: the cached one immediately (in the same frame), else null until [load] finishes.
 *
 * Regression guard for the "icon and name get mixed up after moving apps" bug: the old code used
 * `produceState(initial, key) { if (value == null) value = load() }`. produceState keeps ONE state holder across key
 * changes, so when a composition slot was reused for another app the previous app's icon stayed (it was not null, so
 * the new one was never loaded). Here the state itself is scoped to the key.
 */
@Composable
internal fun <K, V : Any> rememberLoadedFor(key: K, cached: (K) -> V?, load: suspend () -> V?): V? {
    val state = remember(key) { mutableStateOf(cached(key)) }
    LaunchedEffect(key) { if (state.value == null) state.value = load() }
    return state.value
}

@Composable
fun AppIcon(entry: AppEntry, size: Dp, modifier: Modifier = Modifier) {
    val cache = LocalIconCache.current
    val style = LocalIconStyle.current
    val loaded: ImageBitmap? = rememberLoadedFor(entry.key to style, { (k, st) -> cache.cached(k, st) }) { cache.load(entry, style) }
    // While a new icon style is drawn, keep showing the previous picture of this app (no blank flash).
    val last = remember(entry.key) { arrayOfNulls<ImageBitmap>(1) }
    if (loaded != null) last[0] = loaded
    val icon = loaded ?: last[0]
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = modifier.size(size), filterQuality = FilterQuality.Medium)
    } else {
        // Missing or still-loading icon: a quiet placeholder of the same size (no layout jump).
        Box(modifier.size(size).clip(RoundedCornerShape(size / 3)).background(CahangirColors.SurfaceMuted.copy(alpha = 0.5f)))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppItem(
    entry: AppEntry,
    iconSize: Dp,
    showLabel: Boolean,
    membership: AppMembership,
    actions: AppActions,
    modifier: Modifier = Modifier,
    /** False while the Home Editor is open: no launching, no menus. */
    enabled: Boolean = true,
    labelSize: TextUnit = TextUnit.Unspecified,
    /** Labels drawn on the wallpaper get a soft shadow; labels on opaque surfaces don't need it. */
    onWallpaper: Boolean = true,
    labelColor: Color = CahangirColors.WallpaperText,
    /** When set (and [enabled]), long-press-and-move drags the app (All apps). */
    drag: AppDrag? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    // A folder placed on the panel or dock: same place, gestures and drag as an app; a tap opens it instead.
    val folderId = com.cahangir.launcher.core.model.HomeFolders.idOf(entry.key)
    val folderApps = if (folderId != null) LocalHomeFolders.current[folderId].orEmpty() else emptyList()
    var folderOpen by remember { mutableStateOf(false) }
    var folderRenaming by remember { mutableStateOf(false) }
    var swipeChooserOpen by remember { mutableStateOf(false) }
    // The icon's place, kept outside Compose state (read only at the moment of a tap, so moving icons cost nothing).
    val view = LocalView.current
    val iconPlace = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val pressScale = remember { Animatable(1f) }
    val pressScope = rememberCoroutineScope()
    val launchCard = LocalLaunchCard.current
    val iconCache = LocalIconCache.current
    val iconStyle = LocalIconStyle.current
    val tap: () -> Unit = if (folderId != null) ({ folderOpen = true }) else ({
        val place = iconPlace[0]?.takeIf { it.isAttached }
        if (launchCard != null && place != null && actions.launchesAtOnce(entry)) {
            // The launcher's own card grows out of the icon; the app opens over it.
            LaunchTrace.opening(card = true)
            val from = launchOverCard(view, place)
            launchCard.open(place, iconCache.cached(entry.key, iconStyle)) { actions.launchFrom(entry, from) }
        } else {
            LaunchTrace.opening(card = false)
            actions.launchFrom(entry, launchFrom(view, place))
        }
    })
    val haptics = LocalHapticFeedback.current
    val swipeSet = folderId == null && enabled && com.cahangir.launcher.core.model.AppUsage.idOf(entry.key) in LocalSwipeShortcuts.current
    val swipe: (() -> Unit)? = if (swipeSet) ({ haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); actions.openSwipeShortcut(entry) }) else null
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val openLabel = stringResource(R.string.action_open)
    val moreLabel = stringResource(R.string.action_more)
    val folderLabel = if (folderId != null) stringResource(R.string.folder_description, entry.label, folderApps.size) else null
    val longPressClaim = LocalLongPressClaim.current
    val openMenu = {
        longPressClaim?.claim()
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        menuOpen = true
    }
    val gesture = if (drag != null && enabled) {
        Modifier
            .onGloballyPositioned { coords = it }
            .semantics {
                onClick(openLabel) { tap(); true }
                onLongClick(moreLabel) { openMenu(); true }
            }
            .tapHoldDrag(entry.key, tap, openMenu, { menuOpen = false }, drag) { coords }
    } else {
        Modifier.combinedClickable(
            enabled = enabled,
            onClickLabel = openLabel,
            onLongClickLabel = moreLabel,
            onClick = tap,
            onLongClick = openMenu,
        )
    }
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .pressFeedback(enabled, pressScale, pressScope)
                .clip(RoundedCornerShape(Radii.small))
                .then(gesture)
                .swipeUpOpens(swipe)
                .then(if (showLabel && folderId == null) Modifier else Modifier.semantics { contentDescription = folderLabel ?: entry.label })
                .padding(horizontal = Spacing.xs, vertical = Spacing.s),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.onPlaced { iconPlace[0] = it }) {
                if (folderId != null) HomeFolderFace(folderApps, iconSize) else BadgedAppIcon(entry, iconSize)
            }
            if (showLabel) {
                Spacer(Modifier.height(6.dp))
                val style = MaterialTheme.typography.labelSmall
                Text(
                    entry.label,
                    style = if (onWallpaper) style.onWallpaper else style,
                    fontSize = labelSize,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (folderId != null) {
            HomeFolderMenu(entry, membership, actions, menuOpen, onOpenFolder = { folderRenaming = false; folderOpen = true },
                onRename = { folderRenaming = true; folderOpen = true }) { menuOpen = false }
            if (folderOpen) HomeFolderSheet(folderId, entry.label, folderApps, actions, startEditing = folderRenaming) { folderOpen = false; folderRenaming = false }
        } else {
            AppMenu(entry, membership, actions, menuOpen, onSwipeChooser = { swipeChooserOpen = true }) { menuOpen = false }
            if (swipeChooserOpen) SwipeChooser(entry, actions) { swipeChooserOpen = false }
        }
    }
}

/** What the menu loads in the background when it opens. */
private data class MenuExtras(
    val shortcuts: List<Pair<ShortcutInfo, ImageBitmap?>> = emptyList(),
    val canUninstall: Boolean = false,
)

/**
 * Long-press menu, modelled on the observed One UI 9 card (device audit 2026-11-24):
 * a header with the app name and ⓘ, the app's own shortcuts first, then placement actions,
 * and a bottom icon row (Hide, Uninstall). Anchored to the pressed icon.
 */
@Composable
private fun AppMenu(entry: AppEntry, m: AppMembership, actions: AppActions, open: Boolean, onSwipeChooser: () -> Unit, onDismiss: () -> Unit) {
    val dpi = LocalDensity.current.density * 160
    val iconPx = with(LocalDensity.current) { 24.dp.roundToPx() }
    val extras by produceState(MenuExtras(), open, entry.key) {
        if (!open) return@produceState
        value = withContext(Dispatchers.IO) {
            MenuExtras(
                shortcuts = actions.loadShortcuts(entry).map { info ->
                    info to actions.shortcutIcon(info, dpi.toInt())?.let { runCatching { it.toBitmap(iconPx, iconPx).asImageBitmap() }.getOrNull() }
                },
                canUninstall = actions.canUninstall(entry),
            )
        }
    }
    DropdownMenu(
        expanded = open,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Radii.card),
        containerColor = CahangirColors.SurfaceRaised,
        border = BorderStroke(0.5.dp, CahangirColors.Hairline),
        modifier = Modifier.widthIn(min = 240.dp, max = 300.dp),
    ) {
        // Header: name + app info.
        Row(Modifier.padding(start = Spacing.l, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.label, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() },
            )
            IconAction(CahangirIcons.Info, stringResource(R.string.action_app_info), { onDismiss(); actions.openInfo(entry) }, size = 44.dp)
        }
        // Its newest notifications (only while Notification access is on and previews are turned on).
        val notes = LocalAppBadges.current.latest(entry.key.packageName)
        if (notes.isNotEmpty()) {
            HorizontalDivider(color = CahangirColors.Hairline)
            NotificationPreview(notes) { n ->
                onDismiss()
                if (!com.cahangir.launcher.core.system.NotificationHub.open(n.key)) actions.launch(entry)
            }
        } else {
            // "Press and peek": without Notification access the card cannot show what came in, so it says how.
            val context = androidx.compose.ui.platform.LocalContext.current
            val connected by com.cahangir.launcher.core.system.NotificationHub.connected.collectAsState()
            if (!connected && !com.cahangir.launcher.core.system.NotificationHub.isAllowed(context)) {
                HorizontalDivider(color = CahangirColors.Hairline)
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.peek_allow), color = CahangirColors.TextSecondary, style = MaterialTheme.typography.bodySmall) },
                    onClick = { onDismiss(); com.cahangir.launcher.core.system.SystemActions.openNotificationAccess(context) },
                )
            }
        }
        // The app's own shortcuts (only available while Cahangir is the default home app).
        if (extras.shortcuts.isNotEmpty()) {
            HorizontalDivider(color = CahangirColors.Hairline)
            extras.shortcuts.forEach { (info, icon) ->
                DropdownMenuItem(
                    text = { Text((info.shortLabel ?: info.longLabel ?: "").toString(), color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(24.dp))
                        else Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(CahangirColors.SurfaceMuted))
                    },
                    trailingIcon = {
                        val on = LocalSwipeShortcuts.current[com.cahangir.launcher.core.model.AppUsage.idOf(entry.key)] == info.id
                        val label = stringResource(R.string.swipe_pin)
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(Radii.small))
                                .clickable(onClickLabel = label) { onDismiss(); actions.toggleSwipeShortcut(entry, info) }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(CahangirIcons.ChevronUp, null, tint = if (on) CahangirColors.Accent else CahangirColors.TextSecondary.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                        }
                    },
                    onClick = { onDismiss(); actions.startShortcut(info) },
                )
            }
        }
        HorizontalDivider(color = CahangirColors.Hairline)
        // What a quick swipe up on this icon does (the user's own choice: a shortcut, an app, a contact or a link).
        val swipeNow = com.cahangir.launcher.core.model.SwipeAction.decode(LocalSwipeShortcuts.current[com.cahangir.launcher.core.model.AppUsage.idOf(entry.key)])
        DropdownMenuItem(
            text = {
                Column {
                    Text(stringResource(R.string.swipe_menu), color = CahangirColors.TextPrimary)
                    Text(
                        swipeSummary(swipeNow, extras.shortcuts.map { it.first }),
                        style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            leadingIcon = { Icon(CahangirIcons.ChevronUp, null, tint = if (swipeNow != null) CahangirColors.Accent else CahangirColors.TextSecondary, modifier = Modifier.size(22.dp)) },
            onClick = { onDismiss(); onSwipeChooser() },
        )
        @Composable
        fun item(text: Int, action: (AppEntry) -> Unit) = DropdownMenuItem(
            text = { Text(stringResource(text), color = CahangirColors.TextPrimary) },
            onClick = { onDismiss(); action(entry) },
        )
        val inPanel = entry.key in m.panel
        val inDock = entry.key in m.dock
        item(if (inPanel) R.string.action_remove_from_panel else R.string.action_add_to_panel, if (inPanel) actions.removeFromPanel else actions.addToPanel)
        item(if (inDock) R.string.action_remove_from_dock else R.string.action_add_to_dock, if (inDock) actions.removeFromDock else actions.addToDock)
        val onDesktop = entry.key in m.desktop
        item(if (onDesktop) R.string.action_remove_from_desktop else R.string.action_add_to_desktop, if (onDesktop) actions.removeFromDesktop else actions.addToDesktop)
        if (entry.key in m.folderOf) {
            item(R.string.action_remove_from_folder, actions.removeFromFolder)
        } else {
            item(R.string.action_create_folder, actions.createFolder)
            if (m.hasFolders) item(R.string.action_add_to_folder, actions.chooseFolder)
        }
        item(R.string.action_arrange) { actions.arrange() }
        item(if (entry.key in m.games) R.string.action_remove_from_games else R.string.action_move_to_games, actions.toggleGame)
        item(
            if (entry.key.packageName in m.distracting) R.string.action_unmark_distracting else R.string.action_mark_distracting,
            actions.toggleDistracting,
        )
        // Bottom icon row, as on One UI: quick, labelled, thumb-sized.
        HorizontalDivider(color = CahangirColors.Hairline)
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.s, vertical = Spacing.xs), horizontalArrangement = Arrangement.SpaceEvenly) {
            val hidden = entry.key in m.hidden
            MenuIconButton(
                if (hidden) CahangirIcons.Eye else CahangirIcons.EyeOff,
                stringResource(if (hidden) R.string.action_unhide_short else R.string.action_hide_short),
            ) { onDismiss(); actions.toggleHidden(entry) }
            if (extras.canUninstall) {
                MenuIconButton(CahangirIcons.Trash, stringResource(R.string.action_uninstall)) { onDismiss(); actions.uninstall(entry) }
            }
        }
    }
}

@Composable
private fun swipeSummary(a: com.cahangir.launcher.core.model.SwipeAction?, shortcuts: List<ShortcutInfo>): String = when (a) {
    null -> stringResource(R.string.swipe_summary_none)
    is com.cahangir.launcher.core.model.SwipeAction.Shortcut ->
        shortcuts.firstOrNull { it.id == a.id }?.let { (it.shortLabel ?: it.longLabel ?: "").toString() } ?: stringResource(R.string.swipe_summary_shortcut)
    is com.cahangir.launcher.core.model.SwipeAction.OpenApp -> a.label
    is com.cahangir.launcher.core.model.SwipeAction.Contact -> stringResource(
        when (a.how) {
            com.cahangir.launcher.core.model.SwipeAction.How.CALL -> R.string.swipe_summary_call
            com.cahangir.launcher.core.model.SwipeAction.How.SMS -> R.string.swipe_summary_sms
            com.cahangir.launcher.core.model.SwipeAction.How.WHATSAPP -> R.string.swipe_summary_whatsapp
        }, a.name,
    )
    is com.cahangir.launcher.core.model.SwipeAction.Link -> a.url.substringAfter("://")
}

@Composable
private fun MenuIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(Radii.small)).clickable(onClick = onClick).padding(horizontal = Spacing.m, vertical = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = CahangirColors.TextPrimary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextSecondary)
    }
}
