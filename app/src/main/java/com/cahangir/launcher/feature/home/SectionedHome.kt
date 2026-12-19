package com.cahangir.launcher.feature.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.HomeLayout
import com.cahangir.launcher.core.config.HomeSections
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The default name of section [i] (the user can rename it in the editor). */
@Composable
internal fun sectionName(layout: HomeLayout, i: Int): String = HomeSections.name(layout, i, stringResource(
    when (i) { 0 -> R.string.home_section_1; 1 -> R.string.home_section_2; else -> R.string.home_section_3 },
))

/**
 * The roll's frame, for items drawn inside a section: where the section starts in the scrolling column and how far the
 * column has scrolled. An item reads it in its draw phase ([rollLayer]), so the roll costs no recomposition.
 */
@Stable
class RollFrame(val scroll: ScrollState, val sectionTopPx: Float, val viewportPx: Float)

/** The roll's frame of the section being drawn, or null when the roll is off (or outside sections). */
val LocalRollFrame = androidx.compose.runtime.staticCompositionLocalOf<RollFrame?> { null }

/** Bends this item on the roll, given its top within its section and its height (px); nothing when the roll is off. */
internal fun Modifier.rollLayer(frame: RollFrame?, topInSection: () -> Float, heightPx: () -> Float): Modifier =
    if (frame == null) this else graphicsLayer {
        val top = frame.sectionTopPx + topInSection() - frame.scroll.value
        val pose = HomeSections.rollPose(top, heightPx(), frame.viewportPx)
        rotationX = pose.rotationX
        scaleX = pose.scale; scaleY = pose.scale
        alpha = pose.alpha
        transformOrigin = TransformOrigin(0.5f, pose.pivotY)
        cameraDistance = 12f * density
    }

/**
 * A home of 2–3 screens shown as sections (normal mode only; the editor keeps the plain grid):
 * - while you scroll, each section shows its glass panel (a little deeper the further down) and the strip at the top
 *   names the section on screen, with one dot per section; both fade once the home is still, so at rest only your
 *   items show;
 * - a tap on the strip folds that section to a one-line bar; a tap on a dot goes to that section;
 * - the scroll settles at a section's start ([HomeLayout.sectionSnap]);
 * - with the roll on, the home is a sheet between two rollers: items wind onto the top roller and unwind off the bottom
 *   one as they pass the screen's edges ([HomeLayout.rollEffect], [rollLayer]).
 * [page] draws section i's items (already shifted to the section's own rows). Items never run over a section's edge
 * ([com.cahangir.launcher.core.config.HomeGrid.onOnePage]), so a section never cuts a widget in two.
 */
@Composable
internal fun SectionedHome(
    layout: HomeLayout,
    pageHeight: Dp,
    viewportHeight: Dp,
    scroll: ScrollState,
    onToggleCollapsed: (Int) -> Unit,
    page: @Composable (Int) -> Unit,
) {
    val dens = LocalDensity.current
    val pagePx = with(dens) { pageHeight.toPx() }
    val viewPx = with(dens) { viewportHeight.toPx() }
    val barPx = with(dens) { BAR_HEIGHT.toPx() }
    val heights = HomeSections.heights(layout.pages, layout.collapsedSections, pagePx, barPx)
    val starts = HomeSections.starts(heights)
    val scope = rememberCoroutineScope()
    val snap by rememberUpdatedState(layout.sectionSnap)
    val latestStarts by rememberUpdatedState(starts)
    val flingPx = with(dens) { 900.dp.toPx() }
    // Settling at a section: what the scroll's own fling left is taken over and turned into a glide to a section start.
    val settle = remember(scroll) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!snap || scroll.maxValue == 0) return Velocity.Zero
                val target = HomeSections.snapTarget(scroll.value.toFloat(), -available.y, latestStarts, scroll.maxValue.toFloat(), flingPx)
                // At the very top or bottom, leave the fling to the home (up → All apps, down → the shade).
                val atEdge = (scroll.value == 0 && available.y > 0f) || (scroll.value == scroll.maxValue && available.y < 0f)
                if (atEdge) return Velocity.Zero
                scope.launch { scroll.animateScrollTo(target.toInt(), Motion.surfaceSpring()) }
                return available
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = Offset.Zero
        }
    }
    val current by remember(heights, viewPx) { derivedStateOf { HomeSections.current(scroll.value.toFloat(), starts, heights, viewPx) } }
    // The frames (panels, strip, dots) show only while the home moves, and leave a moment after it rests.
    val moving = scroll.isScrollInProgress
    var showFrames by remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(moving) {
        if (moving) { showFrames = true } else { kotlinx.coroutines.delay(FRAME_HOLD_MS); showFrames = false }
    }
    val frames by animateFloatAsState(if (showFrames) 1f else 0f, tween(if (showFrames) Motion.SHORT else Motion.EXPAND), label = "section-frames")

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().nestedScroll(settle).verticalScroll(scroll)) {
            for (i in 0 until layout.pages) {
                val collapsed = i in layout.collapsedSections
                val name = sectionName(layout, i)
                Box(Modifier.fillMaxWidth().height(if (collapsed) BAR_HEIGHT else pageHeight)) {
                    if (collapsed) {
                        CollapsedBar(name, onClick = { onToggleCollapsed(i) })
                    } else {
                        if (layout.sectionPanels) {
                            // Panels a little deeper the further down: the stack reads as layers (only while moving).
                            val shape = RoundedCornerShape(30.dp)
                            Box(Modifier.fillMaxSize().padding(vertical = 5.dp).graphicsLayer { alpha = frames }
                                .glass(shape, opacity = 0.22f + 0.10f * i, level = if (i == 0) GlassLevel.Card else GlassLevel.Raised, shadow = i > 0))
                        }
                        val frame = if (layout.rollEffect) remember(scroll, starts[i], viewPx) { RollFrame(scroll, starts[i], viewPx) } else null
                        androidx.compose.runtime.CompositionLocalProvider(LocalRollFrame provides frame) { page(i) }
                    }
                }
            }
        }
        if (frames > 0.01f) {
            SectionStrip(
                name = sectionName(layout, current),
                index = current,
                count = layout.pages,
                collapsed = layout.collapsedSections,
                names = List(layout.pages) { sectionName(layout, it) },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = Spacing.xs).graphicsLayer { alpha = frames },
                onFold = { if (current !in layout.collapsedSections) onToggleCollapsed(current) },
                onGo = { i ->
                    if (i in layout.collapsedSections) onToggleCollapsed(i)
                    scope.launch { scroll.animateScrollTo(starts.getOrElse(i) { 0f }.toInt().coerceAtMost(scroll.maxValue), Motion.surfaceSpring()) }
                },
            )
        }
    }
}

/** The thin glass strip: the section's name, a fold key, and one dot per section (a tap on a dot goes there). */
@Composable
private fun SectionStrip(
    name: String, index: Int, count: Int, collapsed: List<Int>, names: List<String>,
    modifier: Modifier, onFold: () -> Unit, onGo: (Int) -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val fold = stringResource(R.string.home_section_fold, name)
    Row(
        modifier.glass(shape, opacity = 1.1f, level = GlassLevel.Raised).clip(shape)
            .padding(start = Spacing.xs, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(shape).clickable(onClick = onFold, role = Role.Button).semantics { contentDescription = fold }
                .padding(start = Spacing.s, end = Spacing.s, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(6.dp))
            Icon(CahangirIcons.ChevronUp, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(14.dp))
        }
        for (i in 0 until count) {
            val on = i == index
            val w by animateFloatAsState(if (on) 16f else 6f, tween(Motion.MEDIUM, easing = Motion.Emphasized), label = "dot$i")
            val go = stringResource(R.string.home_section_go, names.getOrElse(i) { "" })
            Box(
                Modifier.size(width = (w + 12f).dp, height = 32.dp).clip(CircleShape)
                    .clickable(onClick = { onGo(i) }, role = Role.Button)
                    .semantics { contentDescription = go },
                contentAlignment = Alignment.Center,
            ) {
                val dot = Modifier.size(width = w.dp, height = 6.dp).clip(CircleShape)
                Box(dot.background(when {
                    on -> CahangirColors.Accent
                    i in collapsed -> CahangirColors.TextMuted.copy(alpha = 0.35f)
                    else -> CahangirColors.TextMuted
                }))
            }
        }
    }
}

/** A folded section: a one-line glass bar with its name; a tap opens it again. */
@Composable
private fun CollapsedBar(name: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val open = stringResource(R.string.home_section_unfold, name)
    Box(Modifier.fillMaxSize().padding(horizontal = Spacing.s, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().fillMaxSize().glass(shape, level = GlassLevel.Raised).clip(shape)
                .clickable(onClick = onClick, role = Role.Button)
                .semantics { contentDescription = open }
                .padding(horizontal = Spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
            Text(stringResource(R.string.home_section_folded), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted)
            Spacer(Modifier.width(Spacing.s))
            Icon(CahangirIcons.ChevronDown, null, tint = CahangirColors.Accent, modifier = Modifier.size(16.dp))
        }
    }
}

private val BAR_HEIGHT = 56.dp
private const val FRAME_HOLD_MS = 900L
