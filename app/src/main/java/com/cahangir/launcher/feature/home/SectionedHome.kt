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
 * A home of 2–3 screens shown as sections (normal mode only; the editor keeps the plain grid):
 * - each section on its own glass panel, a little deeper the further down it is;
 * - a thin glass strip at the top names the section on screen; a tap on it folds that section to a one-line bar;
 * - the scroll settles at a section's start ([HomeLayout.sectionSnap]);
 * - dots on the right show the sections and where you are; a tap goes there;
 * - with the roll on, sections bend around a drum as they pass ([HomeLayout.rollEffect]).
 * [page] draws section i's items (already shifted to the section's own rows).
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

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().nestedScroll(settle).verticalScroll(scroll)) {
            for (i in 0 until layout.pages) {
                val collapsed = i in layout.collapsedSections
                val name = sectionName(layout, i)
                Box(
                    Modifier.fillMaxWidth()
                        .height(if (collapsed) BAR_HEIGHT else pageHeight)
                        .graphicsLayer {
                            if (layout.rollEffect) {
                                val d = HomeSections.rollOffset(i, scroll.value.toFloat(), starts, heights, viewPx)
                                // The drum: a section above the middle tips back at its top, one below at its bottom.
                                rotationX = (-d * ROLL_DEGREES).coerceIn(-70f, 70f)
                                val s = 1f - 0.10f * abs(d).coerceAtMost(1f)
                                scaleX = s; scaleY = s
                                alpha = 1f - 0.45f * abs(d).coerceAtMost(1f)
                                transformOrigin = TransformOrigin(0.5f, if (d < 0f) 1f else 0f)
                                cameraDistance = 14f * dens.density
                            }
                        },
                ) {
                    if (collapsed) {
                        CollapsedBar(name, onClick = { onToggleCollapsed(i) })
                    } else {
                        if (layout.sectionPanels) {
                            // Panels a little deeper the further down: the stack reads as layers.
                            val shape = RoundedCornerShape(30.dp)
                            Box(Modifier.fillMaxSize().padding(vertical = 5.dp)
                                .glass(shape, opacity = 0.22f + 0.10f * i, level = if (i == 0) GlassLevel.Card else GlassLevel.Raised, shadow = i > 0))
                        }
                        page(i)
                    }
                }
            }
        }
        // The strip: shows once the home has scrolled, names the section on screen; a tap folds it.
        val scrolled = scroll.value > 0
        val stripAlpha by animateFloatAsState(if (scrolled) 1f else 0f, tween(Motion.MEDIUM), label = "section-strip")
        if (stripAlpha > 0.01f) {
            SectionStrip(
                name = sectionName(layout, current),
                index = current,
                count = layout.pages,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = Spacing.xs).graphicsLayer { alpha = stripAlpha },
                onFold = { if (current !in layout.collapsedSections) onToggleCollapsed(current) },
            )
        }
        SectionDots(
            count = layout.pages,
            current = current,
            collapsed = layout.collapsedSections,
            names = List(layout.pages) { sectionName(layout, it) },
            modifier = Modifier.align(Alignment.CenterEnd),
            onGo = { i ->
                if (i in layout.collapsedSections) onToggleCollapsed(i)
                scope.launch { scroll.animateScrollTo(starts.getOrElse(i) { 0f }.toInt().coerceAtMost(scroll.maxValue), Motion.surfaceSpring()) }
            },
        )
    }
}

/** The thin glass strip with the section's name; a tap on its fold key folds the section. */
@Composable
private fun SectionStrip(name: String, index: Int, count: Int, modifier: Modifier, onFold: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val fold = stringResource(R.string.home_section_fold, name)
    Row(
        modifier.glass(shape, opacity = 1.1f, level = GlassLevel.Raised).clip(shape)
            .clickable(onClick = onFold, role = Role.Button)
            .semantics { contentDescription = fold }
            .padding(start = Spacing.m, end = Spacing.s, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${index + 1}/$count", style = CahangirType.eyebrow, color = CahangirColors.Accent)
        Spacer(Modifier.width(Spacing.s))
        Text(name, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(Spacing.s))
        Icon(CahangirIcons.ChevronUp, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(14.dp))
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

/** Dots on the right: one per section (hollow when folded), the current one long and lit. A tap goes there. */
@Composable
private fun SectionDots(count: Int, current: Int, collapsed: List<Int>, names: List<String>, modifier: Modifier, onGo: (Int) -> Unit) {
    Column(modifier.padding(end = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        for (i in 0 until count) {
            val on = i == current
            val h by animateFloatAsState(if (on) 18f else 6f, tween(Motion.MEDIUM, easing = Motion.Emphasized), label = "dot$i")
            val go = stringResource(R.string.home_section_go, names.getOrElse(i) { "" })
            Box(
                Modifier.size(width = 24.dp, height = (h + 14f).dp).clip(CircleShape)
                    .clickable(onClick = { onGo(i) }, role = Role.Button)
                    .semantics { contentDescription = go },
                contentAlignment = Alignment.Center,
            ) {
                val dot = Modifier.size(width = 6.dp, height = h.dp).clip(CircleShape)
                Box(
                    if (i in collapsed) dot.background(CahangirColors.WallpaperText.copy(alpha = 0.25f))
                    else dot.background(if (on) CahangirColors.Accent else CahangirColors.WallpaperText.copy(alpha = 0.55f)),
                )
            }
        }
    }
}

private val BAR_HEIGHT = 56.dp
private const val ROLL_DEGREES = 38f
