package com.cahangir.launcher.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.AppFolder
import com.cahangir.launcher.core.config.AppsScreenConfig
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.LocalThemeTokens
import com.cahangir.launcher.designsystem.OptionsDivider
import com.cahangir.launcher.designsystem.OptionsItem
import com.cahangir.launcher.designsystem.OptionsMenu
import com.cahangir.launcher.designsystem.ThemeTokens
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.feature.apps.FACE_EDGE
import com.cahangir.launcher.feature.apps.MiniGrid
import com.cahangir.launcher.feature.apps.faceColumns
import com.cahangir.launcher.feature.apps.faceIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Open folders. A folder opens where it lies: its own tile grows into the window and its four small icons travel to
 * their places in it, and going back they return. There is one kind of folder window for every place a folder can be
 * (All apps, the Folders screen, the dock, the Board, inside another folder), drawn in the launcher's own window: a
 * dialog would be a second window with its own screen-sized picture buffers.
 */
@Stable
class FolderHost(private val scope: CoroutineScope) {
    internal class Opened(val id: String, val door: FolderDoor?, val from: Rect, val tokens: ThemeTokens, val renaming: Boolean) {
        /** 0 = the tile, 1 = the open window. */
        val rise = Animatable(0f)
        var closing by mutableStateOf(false)
    }

    /** The open folder and, over it, the ones opened inside it. */
    internal val stack = mutableStateListOf<Opened>()
    val isOpen: Boolean get() = stack.any { !it.closing }

    internal fun open(id: String, door: FolderDoor?, tokens: ThemeTokens, renaming: Boolean) {
        if (stack.any { it.id == id && !it.closing }) return
        // Without a place to grow from (a new folder made a moment ago) it opens from where the last one lies.
        val from = door?.rect() ?: stack.lastOrNull()?.from ?: Rect(Offset(400f, 900f), 160f)
        val o = Opened(id, door, from, tokens, renaming)
        stack += o
        scope.launch { o.rise.animateTo(1f, OPEN) }
    }

    /** The one on top goes back into its tile. */
    fun close() { stack.lastOrNull { !it.closing }?.let(::close) }

    internal fun close(o: Opened) {
        if (o.closing) return
        o.closing = true
        scope.launch { o.rise.animateTo(0f, CLOSE); stack.remove(o) }
    }

    /** The back gesture was taken back: open again from where it is. */
    internal fun back(o: Opened) { if (!o.closing) scope.launch { o.rise.animateTo(1f, OPEN) } }

    fun closeAll() = stack.toList().forEach(::close)

    /** At once: the launcher is out of sight, or home is asked for from an app. */
    fun drop() = stack.clear()

    internal fun isOut(door: FolderDoor) = stack.any { it.door === door }

    private companion object {
        val OPEN = spring<Float>(dampingRatio = 0.84f, stiffness = 420f, visibilityThreshold = 0.001f)
        val CLOSE = spring<Float>(dampingRatio = 1f, stiffness = 700f, visibilityThreshold = 0.004f)
    }
}

val LocalFolders = staticCompositionLocalOf<FolderHost?> { null }

/** One tile that stands for a folder: where it is, so the window can grow out of it and hide it meanwhile. */
@Stable
class FolderDoor internal constructor(val id: String, private val host: FolderHost?) {
    internal var place: LayoutCoordinates? = null
    internal var tokens: ThemeTokens? = null

    internal fun rect(): Rect? = place?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    fun open(renaming: Boolean = false) { host?.open(id, this, tokens ?: return, renaming) }
    internal val out: Boolean get() = host?.isOut(this) == true
}

@Composable
fun rememberFolderDoor(id: String): FolderDoor {
    val host = LocalFolders.current
    val door = remember(id, host) { FolderDoor(id, host) }
    door.tokens = LocalThemeTokens.current
    return door
}

/** On the folder's square face itself, not on its label. */
internal fun Modifier.folderDoor(door: FolderDoor): Modifier =
    onPlaced { door.place = it }.graphicsLayer { alpha = if (door.out) 0f else 1f }

/** What an open folder reads and does. */
class FolderActions(
    val rename: (id: String, name: String) -> Unit,
    val delete: (id: String) -> Unit,
    val createInside: (parent: String) -> String?,
    val unnest: (id: String) -> Unit,
    val move: (id: String, key: AppKey, target: AppKey) -> Unit,
    val moveTo: (AppEntry, id: String) -> Unit,
    val takeOut: (id: String, AppEntry) -> Unit,
)

/** Over the pages, under everything else of the launcher window. */
@Composable
internal fun FolderWindows(host: FolderHost, config: AppsScreenConfig, apps: List<AppEntry>, membership: AppMembership, actions: AppActions, folders: FolderActions) {
    LifecycleStartEffect(host) { onStopOrDispose { host.drop() } }
    host.stack.forEachIndexed { i, o -> key(o) {
        val folder = config.folder(o.id)
        // Deleted, emptied, or not made yet: a new one arrives with the next settings.
        LaunchedEffect(folder == null) { if (folder == null) { delay(900); host.close(o) } }
        if (folder != null) CahangirTheme(o.tokens) { FolderWindow(host, o, folder, config, apps, membership, actions, folders, top = i == host.stack.lastIndex) }
    } }
}

/** Where everything in an open folder stands, in pixels. Pure, unit-tested. */
internal class FolderLayout(screenW: Float, screenH: Float, insets: Rect, from: Rect, count: Int, val cellW: Float, val cellH: Float, val head: Float, val foot: Float, val pad: Float, margin: Float) {
    val columns: Int
    val rows: Int
    val pages: Int
    val card: Rect

    init {
        val roomW = screenW - insets.left - insets.right - 2 * margin
        val roomH = screenH - insets.top - insets.bottom - 2 * margin
        val wide = screenW > screenH
        val most = ((roomH - head - pad) / cellH).toInt().coerceIn(1, 4)
        columns = ((roomW - 2 * pad) / cellW).toInt().coerceIn(1, if (wide) 5 else 3).coerceAtMost(maxOf(3, count))
        val need = ((count + columns - 1) / columns).coerceAtLeast(1)
        // Room for the line with the pages is only taken when there are pages.
        val fit = ((roomH - head - foot) / cellH).toInt().coerceIn(1, 4)
        rows = if (need <= most) need else fit
        pages = ((count + columns * rows - 1) / (columns * rows)).coerceAtLeast(1)
        val w = columns * cellW + 2 * pad
        val h = head + rows * cellH + if (pages > 1) foot else pad
        // As far across the window as the tile is across the screen: it always grows around its own tile, to every side
        // that has room, and never has to jump to the middle.
        val x = from.center.x - w * (from.center.x / screenW).coerceIn(0f, 1f)
        val y = from.center.y - h * (from.center.y / screenH).coerceIn(0f, 1f)
        val left = x.coerceIn(insets.left + margin, maxOf(insets.left + margin, screenW - insets.right - margin - w))
        val top = y.coerceIn(insets.top + margin, maxOf(insets.top + margin, screenH - insets.bottom - margin - h))
        card = Rect(left, top, left + w, top + h)
    }

    val perPage: Int get() = columns * rows
}

/** The corners go from the tile's to the window's as the size does. */
private class GrowingShape(val from: Size, val to: Size, val small: Float, val large: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val t = if (to.width == from.width) 1f else ((size.width - from.width) / (to.width - from.width)).coerceIn(0f, 1f)
        return RoundedCornerShape(small + (large - small) * t).createOutline(size, layoutDirection, density)
    }
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun ramp(a: Float, b: Float, t: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

@Composable
private fun FolderWindow(
    host: FolderHost, o: FolderHost.Opened, folder: AppFolder, config: AppsScreenConfig, apps: List<AppEntry>,
    membership: AppMembership, actions: AppActions, folders: FolderActions, top: Boolean,
) {
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val haptics = LocalHapticFeedback.current
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val inside = config.subfolders(folder.id)
    val own = folder.apps.filter { it !in membership.hidden }.mapNotNull { byKey[it] }
    val nested = folder.parent != null && config.folder(folder.parent) != null
    val canAddInside = config.pathOf(folder.id).size < AppsScreenConfig.MAX_FOLDER_DEPTH
    val icon = config.iconSizeDp.dp
    var renaming by remember { mutableStateOf(o.renaming) }
    var draft by remember(folder.name) { mutableStateOf(folder.name) }
    fun keepName() { val n = draft.replace('\n', ' ').trim(); if (n.isNotEmpty() && n != folder.name) folders.rename(folder.id, n); renaming = false }
    fun close() { if (renaming) keepName(); host.close(o) }

    // The gesture of the system pulls the window back towards its tile; let go, it goes all the way or comes back.
    PredictiveBackHandler(enabled = top && !o.closing) { events ->
        try {
            events.collect { e -> o.rise.snapTo(1f - 0.3f * e.progress) }
            close()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            host.back(o)
            throw e
        }
    }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val bars = WindowInsets.safeDrawing
        val label = with(density) { 18.sp.toDp() }
        val insets = Rect(bars.getLeft(density, dir).toFloat(), bars.getTop(density).toFloat(), bars.getRight(density, dir).toFloat(), (bars.getBottom(density) - WindowInsets.ime.getBottom(density)).coerceAtLeast(0).toFloat())
        val count = inside.size + own.size
        val at = remember(maxWidth, maxHeight, insets, count, icon, label) {
            with(density) {
                FolderLayout(maxWidth.toPx(), maxHeight.toPx(), insets, o.from, count, (icon + 24.dp).toPx(), (icon + 22.dp + label).toPx(), 60.dp.toPx(), 34.dp.toPx(), 12.dp.toPx(), 10.dp.toPx())
            }
        }
        val from = remember(o.closing) { o.door?.rect() ?: o.from }
        val card = at.card
        val ime = WindowInsets.ime.getBottom(density)
        // A name is being typed: the window stands clear of the keyboard.
        val lift = if (ime == 0) 0f else (card.top + at.head * 1.2f - (with(density) { maxHeight.toPx() } - ime)).coerceAtLeast(0f)
        val shape = remember(from, card.size) { with(density) { GrowingShape(from.size, card.size, from.width * 0.28f, 26.dp.toPx()) } }
        val drag = remember(folder.id) { WindowDrag() }
        val pager = rememberPagerState { at.pages }

        // The rest of the screen steps back; a press anywhere there closes.
        val scrim = CahangirColors.OverlayTop
        val closeNow by rememberUpdatedState(::close)
        Box(
            Modifier.fillMaxSize()
                .drawBehind { drawRect(scrim, alpha = 0.55f * o.rise.value.coerceIn(0f, 1f)) }
                .pointerInput(o) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }); closeNow() } },
        )

        // The window's ground: the tile, growing.
        Box(
            Modifier.layout { m, _ ->
                val t = o.rise.value
                val w = mix(from.width, card.width, t).roundToInt().coerceAtLeast(1)
                val h = mix(from.height, card.height, t).roundToInt().coerceAtLeast(1)
                val p = m.measure(Constraints.fixed(w, h))
                layout(p.width, p.height) { p.place(mix(from.left, card.left, t).roundToInt(), (mix(from.top, card.top, t) - lift).roundToInt()) }
            }.then(
                if (!o.tokens.flat) Modifier.glass(shape, level = GlassLevel.Solid)
                // Plain: exactly the tile's colour at first, a window's at the end, with its edge.
                else Modifier.drawBehind {
                    val t = o.rise.value.coerceIn(0f, 1f)
                    val r = CornerRadius(mix(from.width * 0.28f, 26.dp.toPx(), t))
                    drawRoundRect(lerp(o.tokens.raisedTop, o.tokens.surfaceRaised, t), cornerRadius = r)
                    drawRoundRect(o.tokens.hairline, cornerRadius = r, style = Stroke(1.dp.toPx()), alpha = t)
                },
            )
                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } },
        )

        fun finish(drop: Boolean) {
            val d = drag.dragged
            if (drop && d != null) {
                val f = drag.folder()
                val k = drag.target()
                when {
                    f != null -> folders.moveTo(d, f)
                    drag.outside -> folders.takeOut(folder.id, d)
                    k != null -> folders.move(folder.id, d.key, k)
                }
            }
            drag.dragged = null; drag.pointer = Offset.Unspecified
        }
        val finishNow by rememberUpdatedState(::finish)
        val drags = remember(folder.id) { HashMap<AppKey, AppDrag>() }
        fun dragFor(e: AppEntry) = drags.getOrPut(e.key) {
            AppDrag(onStart = { p -> drag.dragged = e; drag.pointer = p }, onMove = { p -> drag.pointer = p }, onEnd = { finishNow(true) }, onCancel = { finishNow(false) })
        }
        val target = drag.target()
        val outside = drag.outside
        LaunchedEffect(target, outside) { if (target != null || outside) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        // Held at the edge, a dragged app takes the next page with it.
        val edge = drag.edge(with(density) { 26.dp.toPx() })
        LaunchedEffect(edge) { while (edge != 0) { delay(520); val p = pager.currentPage + edge; if (p !in 0 until at.pages) break; pager.animateScrollToPage(p) } }

        val origin = remember { arrayOf(Offset.Zero) }
        val px = with(density) { 1.dp.toPx() }
        Box(
            Modifier.offset { IntOffset(card.left.roundToInt(), (card.top - lift).roundToInt()) }
                .size(with(density) { card.width.toDp() }, with(density) { card.height.toDp() })
                .onGloballyPositioned { drag.card = it.boundsInWindow() }
                .semantics { paneTitle = folder.name },
        ) {
            HorizontalPager(
                // As large as the window, behind the name: a pager cuts off what stands outside of it, and the icons set out from
                // the tile, which lies where the name will be.
                pager, Modifier.fillMaxSize(),
                // A folder has few pages; all of them together keep a drag from one to the next alive.
                beyondViewportPageCount = at.pages, userScrollEnabled = at.pages > 1,
            ) { page ->
                Box(Modifier.fillMaxSize()) {
                    for (n in page * at.perPage until minOf(count, (page + 1) * at.perPage)) {
                        val i = n - page * at.perPage
                        val x = at.pad + (i % at.columns) * at.cellW
                        val y = (i / at.columns) * at.cellH // below the name
                        val sub = inside.getOrNull(n)
                        val app = own.getOrNull(n - inside.size)
                        val face = if (page == 0 && sub == null) n - inside.size else 99
                        key(sub?.id ?: app?.key ?: n) {
                            Box(
                                Modifier.offset { IntOffset(x.roundToInt(), (at.head + y).roundToInt()) }.size(with(density) { at.cellW.toDp() }, with(density) { at.cellH.toDp() })
                                    .graphicsLayer { travel(o.rise.value, from, card, at, x, y, icon.toPx(), face) },
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                if (sub != null) {
                                    DisposableEffect(sub.id) { onDispose { drag.folders.remove(sub.id) } }
                                    InnerFolder(sub, remember(sub, byKey, membership.hidden) { sub.apps.filter { it !in membership.hidden }.mapNotNull { byKey[it] } }, icon, drag.folder() == sub.id,
                                        Modifier.onGloballyPositioned { drag.folders[sub.id] = it.boundsInWindow() }) { o.rise.value }
                                } else if (app != null) {
                                    DisposableEffect(app.key) { onDispose { drag.cells.remove(app.key) } }
                                    AppItem(
                                        app, icon, showLabel = true, membership = membership, actions = actions, onWallpaper = false, labelColor = CahangirColors.TextPrimary, drag = dragFor(app),
                                        labelShown = { ramp(0.55f, 1f, o.rise.value) },
                                        modifier = Modifier.fillMaxWidth().onGloballyPositioned { drag.cells[app.key] = it.boundsInWindow() }
                                            .graphicsLayer { alpha = if (drag.dragged?.key == app.key) 0.25f else 1f }
                                            .then(if (target == app.key) Modifier.border(1.5.dp, CahangirColors.Accent, RoundedCornerShape(14.dp)) else Modifier),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // --- Name and options
            Row(
                Modifier.fillMaxWidth().height(with(density) { at.head.toDp() }).padding(start = 22.dp, end = 8.dp)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = ramp(0.5f, 0.95f, o.rise.value)
                        // It keeps to the window's top left corner while the window grows.
                        val away = 1f - o.rise.value; translationX = (from.left - card.left) * away; translationY = (from.top - card.top) * away
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (renaming) NameField(draft, { draft = it.take(40) }, ::keepName, Modifier.weight(1f))
                else Text(
                    if (outside) stringResource(R.string.folder_release_out) else folder.name.ifBlank { stringResource(R.string.folder_default_name) },
                    style = MaterialTheme.typography.titleLarge, color = if (outside) CahangirColors.Accent else CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = stringResource(R.string.folder_rename)) { renaming = true }.padding(vertical = 8.dp).semantics { heading() },
                )
                Box {
                    var menu by remember { mutableStateOf(false) }
                    if (renaming) IconAction(CahangirIcons.Check, stringResource(R.string.folder_edit_done), ::keepName)
                    else IconAction(CahangirIcons.More, stringResource(R.string.folder_options), { menu = true })
                    OptionsMenu(menu, { menu = false }) {
                        OptionsItem(stringResource(R.string.folder_rename), { menu = false; renaming = true }, CahangirIcons.Edit)
                        if (canAddInside) OptionsItem(stringResource(R.string.folder_new_inside), { menu = false; folders.createInside(folder.id)?.let { host.open(it, null, o.tokens, true) } }, CahangirIcons.Plus)
                        if (nested) OptionsItem(stringResource(R.string.folder_move_out), { menu = false; folders.unnest(folder.id); host.close(o) }, CahangirIcons.ArrowUpRight)
                        OptionsDivider()
                        OptionsItem(stringResource(R.string.folder_delete), { menu = false; folders.delete(folder.id) }, CahangirIcons.Trash)
                    }
                }
            }

            // --- What is in it
            if (count == 0) Text(stringResource(R.string.folder_empty_inside), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 22.dp).graphicsLayer { alpha = ramp(0.6f, 1f, o.rise.value) })

            // --- The pages: one line, and the dot on it is where you are. Both follow the finger.
            if (at.pages > 1) {
                val ink = CahangirColors.TextMuted
                val dot = CahangirColors.Accent
                Box(
                    Modifier.align(Alignment.BottomCenter).size(with(density) { (at.pages * 26).coerceAtMost(150).dp }, with(density) { at.foot.toDp() }).graphicsLayer {
                        val away = 1f - o.rise.value; translationX = (from.center.x - card.center.x) * away; translationY = (from.bottom - card.bottom) * away
                    }.drawBehind {
                        val t = ramp(0.5f, 1f, o.rise.value)
                        val y = size.height * 0.46f
                        val half = size.width / 2f * t
                        val c = size.width / 2f
                        drawLine(ink, Offset(c - half, y), Offset(c + half, y), 1.6f * px, StrokeCap.Round, alpha = 0.6f * t)
                        val p = (pager.currentPage + pager.currentPageOffsetFraction) / (at.pages - 1)
                        drawCircle(dot, 4f * px * t, Offset(c - half + 2 * half * p.coerceIn(0f, 1f), y))
                    },
                )
            }
        }

        // The dragged app follows the finger, also out of the window.
        val dragged = drag.dragged
        Box(Modifier.fillMaxSize().onGloballyPositioned { origin[0] = it.positionInWindow() }) {
            if (dragged != null && drag.pointer.isSpecified) Box(
                Modifier.offset {
                    val p = drag.pointer
                    val h = icon.toPx() / 2
                    if (!p.isSpecified) IntOffset.Zero else IntOffset((p.x - origin[0].x - h).roundToInt(), (p.y - origin[0].y - h * 1.4f).roundToInt())
                }.graphicsLayer { scaleX = 1.12f; scaleY = 1.12f },
            ) { AppIcon(dragged, icon) }
        }
    }
}

/** One cell on its way: those on the tile's face from their small places on the tile, the others out of its middle, a little later the further they go. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.travel(t: Float, from: Rect, card: Rect, at: FolderLayout, x: Float, y: Float, icon: Float, face: Int) {
    val columns = faceColumns(from.width.toDp())
    val onFace = face < columns * columns
    // The icon's middle in this cell, and where it comes from, both in the window's own measure.
    val ix = x + at.cellW / 2
    val iy = at.head + y + 8.dp.toPx() + icon / 2
    val f = from.width
    val sx = from.left - card.left + if (onFace) f * faceCentre(face % columns, columns) else f / 2
    val sy = from.top - card.top + if (onFace) f * faceCentre(face / columns, columns) else f / 2
    val far = (hypot(ix - sx, iy - sy) / hypot(card.width, card.height)).coerceIn(0f, 1f)
    val late = if (onFace) 0f else 0.2f * far
    val k = if (t >= 1f) t else ((t - late) / (1f - late)).coerceAtLeast(0f)
    val s = mix(if (onFace) f * faceIcon(columns) / icon else 0.24f, 1f, k)
    transformOrigin = TransformOrigin(0.5f, (8.dp.toPx() + icon / 2) / at.cellH)
    scaleX = s; scaleY = s
    translationX = (sx - ix) * (1f - k)
    translationY = (sy - iy) * (1f - k)
    compositingStrategy = CompositingStrategy.ModulateAlpha
    alpha = if (onFace) 1f else ramp(0.1f, 0.6f, k)
}

/** The middle of the small icon number [i] in a row of the face, as a part of the face. */
private fun faceCentre(i: Int, columns: Int): Float = mix(FACE_EDGE + faceIcon(columns) / 2f, 1f - FACE_EDGE - faceIcon(columns) / 2f, i / (columns - 1f))

/** A folder inside the open one: the same tile as everywhere, and it opens from its own place too. */
@Composable
private fun InnerFolder(folder: AppFolder, apps: List<AppEntry>, icon: Dp, lit: Boolean, modifier: Modifier, rise: () -> Float) {
    val door = rememberFolderDoor(folder.id)
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { door.open() }
            .then(if (lit) Modifier.border(1.5.dp, CahangirColors.Accent, RoundedCornerShape(14.dp)) else Modifier).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.folderDoor(door)) { MiniGrid(apps, icon, tint = CahangirColors.TextPrimary.copy(alpha = 0.07f)) }
        Text(folder.name, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).graphicsLayer { alpha = ramp(0.55f, 1f, rise()) })
    }
}

/** What is dragged in an open folder, in window coordinates. */
@Stable
private class WindowDrag {
    var dragged by mutableStateOf<AppEntry?>(null)
    var pointer by mutableStateOf(Offset.Unspecified)
    var card by mutableStateOf(Rect.Zero)
    val cells = HashMap<AppKey, Rect>()
    val folders = HashMap<String, Rect>()

    /** Out of the window: letting go takes the app out of the folder. */
    val outside: Boolean get() = dragged != null && pointer.isSpecified && card != Rect.Zero && !card.contains(pointer)
    fun folder(): String? = if (dragged == null || !pointer.isSpecified || outside) null else folders.entries.firstOrNull { it.value.contains(pointer) }?.key
    /** The app whose place the dragged one would take. */
    fun target(): AppKey? {
        val d = dragged ?: return null
        if (!pointer.isSpecified || outside) return null
        return cells.entries.firstOrNull { it.key != d.key && it.value.contains(pointer) }?.key
    }
    /** -1 at the left edge of the window, 1 at the right one, 0 elsewhere. */
    fun edge(width: Float): Int = if (dragged == null || !pointer.isSpecified || outside) 0 else if (pointer.x < card.left + width) -1 else if (pointer.x > card.right - width) 1 else 0
}

/** The name while it is changed; the keyboard's Done keeps it. */
@Composable
private fun NameField(value: String, onValue: (String) -> Unit, onDone: () -> Unit, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val line = CahangirColors.Accent
    BasicTextField(
        value, onValue, modifier.focusRequester(focus).drawBehind { drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx(), StrokeCap.Round) }.padding(vertical = 8.dp),
        singleLine = true, textStyle = MaterialTheme.typography.titleLarge.copy(color = CahangirColors.TextPrimary), cursorBrush = SolidColor(line),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}
