package com.cahangir.launcher.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.DockConfig
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppItem
import com.cahangir.launcher.ui.AppMembership
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the dock's recent strip shows: today's recently opened apps (see core/model/RecentApps). */
class RecentStrip(
    val apps: List<AppEntry>,
    /** Usage access given: apps opened from anywhere count, not only from this launcher. */
    val usageAccess: Boolean,
    /** Called when the strip starts to open (the list is read again then). */
    val onOpen: () -> Unit,
    val onUsageAccess: () -> Unit,
)

/** Whether the strip is out (kept by the home, so a tap on empty home space can put it away). */
@Stable
class RecentStripState {
    var open by mutableStateOf(false)
    /** How far the strip is out, in px (the dock's own icons fade as it covers them). Never below 0. */
    val reveal = Animatable(0f).apply { updateBounds(lowerBound = 0f) }
    // Measures of the strip as last laid out (px), so a drag that starts on the dock itself can pull it out too.
    internal var keyPx = 0f
    internal var cellPx = 1f
    internal var maxPx = 0f
    internal var onOpened: () -> Unit = {}

    /** A drag to the right (on the dock or the strip) feeds the strip out; to the left rolls it back. */
    fun dragBy(dx: Float, scope: kotlinx.coroutines.CoroutineScope) {
        val next = (reveal.value + dx).coerceIn(0f, maxOf(maxPx, keyPx))
        scope.launch { reveal.snapTo(next) }
        if (!open && next > keyPx) { open = true; onOpened() }
    }

    /** At the drag's end: short of one app it rolls back; otherwise it settles so no icon is cut at the front edge. */
    suspend fun settle() {
        val v = reveal.value
        if (v < keyPx + cellPx * 0.6f) { open = false; reveal.animateTo(0f, ROLL_BACK) }
        else {
            val cells = ((v - keyPx) / cellPx).roundToInt().coerceAtLeast(1)
            reveal.animateTo((keyPx + cells * cellPx).coerceAtMost(maxOf(maxPx, keyPx)), UNROLL)
        }
    }

    internal companion object {
        /** Out: a liquid spring with a little give. Back: no bounce, so the edge never overshoots past the dock's start. */
        val UNROLL = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
        val ROLL_BACK = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
    }
}

/** The key at the dock's left end: "›" pulls the strip out to the right; while it is out it reads "‹". */
@Composable
internal fun RecentKey(open: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val turn by animateFloatAsState(if (open) 1f else 0f, tween(Motion.MEDIUM, easing = Motion.Emphasized), label = "recent-key")
    val label = stringResource(if (open) R.string.recent_close else R.string.recent_open)
    Box(
        modifier.size(width = 28.dp, height = 48.dp).clip(RoundedCornerShape(50))
            .clickable(onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(CahangirIcons.ChevronRight, null, tint = CahangirColors.TextSecondary,
            modifier = Modifier.size(18.dp).graphicsLayer { rotationY = 180f * turn })
    }
}

/**
 * The strip: a layer of the dock's own surface that unrolls from the dock's left edge to the right and covers it. The
 * latest app rides at its front edge; the older ones come out from the left behind it. Pulling further right keeps
 * feeding the strip out (past the dock's end the front apps leave on the right and older ones keep coming, like paper
 * from a roll). It rolls back on "‹", a pull to the left, Back, a tap on empty home space, or when an app opens.
 */
@Composable
internal fun BoxScope.RecentStripLayer(
    state: RecentStripState,
    recent: RecentStrip,
    dock: DockConfig,
    membership: AppMembership,
    actions: AppActions,
) {
    val dens = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reveal = state.reveal
    BackHandler(enabled = state.open) { state.open = false }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { state.open = false }
    BoxWithConstraints(Modifier.matchParentSize()) {
        val widthPx = with(dens) { maxWidth.toPx() }
        val keyPx = with(dens) { 34.dp.toPx() }
        val iconDp = (dock.iconSizeDp * 0.9f).dp
        val cellPx = with(dens) { (iconDp + 16.dp).toPx() }
        val count = recent.apps.size + if (recent.usageAccess) 0 else 1
        val fullPx = keyPx + count.coerceAtLeast(3) * cellPx
        // The strip's first stop: the dock's width, or less when there are only a few apps.
        val firstStop = minOf(widthPx, fullPx)
        state.keyPx = keyPx; state.cellPx = cellPx; state.maxPx = maxOf(fullPx, firstStop); state.onOpened = recent.onOpen
        LaunchedEffect(state.open) {
            if (state.open && reveal.value < keyPx) reveal.animateTo(firstStop, RecentStripState.UNROLL)
            if (!state.open && reveal.value > 0f) reveal.animateTo(0f, RecentStripState.ROLL_BACK)
        }
        val drag = rememberDraggableState { dx -> state.dragBy(dx, scope) }
        val r = reveal.value
        if (r > 0.5f) {
        val shape = RoundedCornerShape(Radii.scaled(dock.cornerRadiusDp.dp, 1f))
        val surfaceDp = with(dens) { r.coerceAtMost(widthPx).coerceAtLeast(keyPx).toDp() }
        // Below the key's own width the strip is going home: it fades into the dock instead of squeezing to a sliver.
        val closing = (r / keyPx).coerceIn(0f, 1f)
        Box(
            Modifier.width(surfaceDp).fillMaxHeight().graphicsLayer { alpha = closing }
                .draggable(drag, Orientation.Horizontal, onDragStopped = { _ -> state.settle() }),
        ) {
            // The dock's own surface (same style, opacity and corners), so the strip reads as the dock rolled over itself.
            GlassCard(Modifier.fillMaxSize(), shape = shape, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                style = dock.background, opacity = dock.backgroundOpacity, elevation = (dock.elevationDp + 4f).dp) {}
            Box(Modifier.fillMaxSize().clip(shape)) {
                if (recent.apps.isEmpty()) {
                    Text(stringResource(R.string.recent_empty), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary,
                        maxLines = 2, modifier = Modifier.align(Alignment.CenterStart).padding(start = 40.dp, end = Spacing.s))
                }
                recent.apps.forEachIndexed { i, entry -> key(entry.key.encode()) {
                    // Front = latest. Item i sits i+1 cells behind the front edge; it comes out of the left edge growing in.
                    val x = r - (i + 1) * cellPx
                    if (x > keyPx - cellPx && x < widthPx) {
                        val out = ((x - keyPx + cellPx) / cellPx).coerceIn(0f, 1f)
                        Box(
                            Modifier.align(Alignment.CenterStart)
                                .offset { IntOffset(x.roundToInt(), 0) }
                                .graphicsLayer { val s = 0.55f + 0.45f * out; scaleX = s; scaleY = s; alpha = out },
                        ) {
                            AppItem(entry = entry, iconSize = iconDp, showLabel = false, membership = membership, actions = actions)
                        }
                    }
                } }
                if (!recent.usageAccess) {
                    val x = r - (recent.apps.size + 1) * cellPx
                    if (x > keyPx - cellPx && x < widthPx) {
                        Box(
                            Modifier.align(Alignment.CenterStart).offset { IntOffset(x.roundToInt(), 0) }
                                .size(with(dens) { cellPx.toDp() }, 48.dp).clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = recent.onUsageAccess, role = Role.Button),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(R.string.recent_usage_short), style = MaterialTheme.typography.labelSmall,
                                color = CahangirColors.TextMuted, maxLines = 3, modifier = Modifier.padding(horizontal = 4.dp))
                        }
                    }
                }
                // The key stays at the left edge of the strip.
                RecentKey(open = true, onClick = { state.open = false }, modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
            }
        }
        }
    }
}
