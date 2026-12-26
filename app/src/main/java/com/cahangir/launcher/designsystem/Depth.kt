package com.cahangir.launcher.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Depth pieces built on the glass material: things you press are keys with a visible skirt (the key's side),
 * time is a ribbon where commitments stand up and free time is carved in. Draw-phase only, no blur, no
 * continuous animation: a press is one 140 ms move.
 */

/** Height of a key's visible side. Pressing pushes the cap down by this much, so the side disappears. */
private val KEY_TRAVEL = 3.dp

/**
 * A raised key: a glass cap over a darker skirt. Pressed, the cap travels down onto the skirt; [selected] keys
 * stay down and carry an accent rim (used for options, section tabs and the device deck).
 */
@Composable
fun Keycap(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    minHeight: Dp = 44.dp,
    role: Role = Role.Button,
    /** The cap fills the key's width (for keys given a width or weight); off by default, so existing keys are unchanged. */
    fill: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // A key that can't be pressed now sits sunk flush with no side showing, so it never looks pressable.
    val down by animateFloatAsState(if (pressed || selected || !enabled) 1f else 0f, if (pressed) Motion.pressSpring() else Motion.releaseSpring(), label = "key")
    val shape = RoundedCornerShape(Radii.small)
    val skirt = CahangirColors.Shadow
    val accent = CahangirColors.Accent
    val flat = LocalThemeTokens.current.flat
    Box(
        modifier
            .semantics { this.selected = selected }
            .heightIn(min = minHeight + KEY_TRAVEL)
            .drawBehind {
                // The skirt: the key's side, visible below the cap while the key is up.
                val r = CornerRadius(14.dp.toPx())
                if (enabled && !flat) drawRoundRect(skirt.copy(alpha = 0.55f), topLeft = Offset(0f, KEY_TRAVEL.toPx()), size = Size(size.width, size.height - KEY_TRAVEL.toPx()), cornerRadius = r)
            },
    ) {
        Box(
            Modifier
                .graphicsLayer { translationY = (if (flat) down * 0.4f else down) * KEY_TRAVEL.toPx() }
                .then(if (fill) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = minHeight)
                .glass(shape, opacity = if (enabled) 1f else 0.5f, level = if (enabled) GlassLevel.Raised else GlassLevel.Card, shadow = false)
                .then(if (selected) Modifier.border(1.5.dp, accent.copy(alpha = 0.85f), shape) else Modifier)
                .clip(shape)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = role, onClick = onClick)
                .padding(horizontal = Spacing.l, vertical = Spacing.s),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, null, tint = if (selected) accent else CahangirColors.TextSecondary, modifier = Modifier.size(Sizes.iconSmall))
                    Spacer(Modifier.width(Spacing.s))
                }
                Text(
                    text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = when { !enabled -> CahangirColors.TextMuted; selected -> CahangirColors.TextPrimary; else -> CahangirColors.TextSecondary },
                )
            }
        }
    }
}

/** Where something is stored, said precisely: a filled dot = on the server; a ring = only on this phone. */
@Composable
fun SavedMark(onServer: Boolean, text: String, modifier: Modifier = Modifier) {
    val accent = CahangirColors.Accent
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(9.dp).then(
                if (onServer) Modifier.background(accent, CircleShape) else Modifier.border(1.5.dp, CahangirColors.TextSecondary, CircleShape),
            ),
        )
        Spacer(Modifier.width(Spacing.s))
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (onServer) CahangirColors.TextPrimary else CahangirColors.TextSecondary)
    }
}

/** One stretch of a day on the [TimeRibbon]. [kind]: busy | work | free. Times are minutes from midnight. */
data class RibbonSpan(val startMin: Int, val endMin: Int, val kind: String, val label: String = "")

/** All-day information shown above the ribbon (birthday, holiday): it never takes space on the bar. */
data class RibbonFlag(val label: String)

/**
 * The day as a glass ribbon from waking to sleep. Commitments are raised slabs standing on the bar, planned work
 * is an accent slab, free time is carved into the bar (an inner shadow): you see where the day has room. All-day
 * information hangs above as small flags, never on the bar, because it does not occupy time.
 */
@Composable
fun TimeRibbon(
    wakeMin: Int,
    sleepMin: Int,
    spans: List<RibbonSpan>,
    modifier: Modifier = Modifier,
    nowMin: Int? = null,
    description: String,
    /** Index into [spans] of the block that is picked (outlined), if any. */
    selectedIndex: Int? = null,
    /** When set, a tap on a block reports its index (null = a tap off every block); also offered to TalkBack. */
    onSpanTap: ((Int?) -> Unit)? = null,
) {
    val bar = CahangirColors.SurfaceMuted
    // Commitments are solid, light-bodied blocks: occupied time must look fuller than free time, not hollow.
    val busyTop = CahangirColors.TextSecondary.copy(alpha = 0.62f)
    val busyBottom = CahangirColors.TextSecondary.copy(alpha = 0.40f)
    val edge = CahangirColors.EdgeLight
    val shadow = CahangirColors.Shadow
    val accent = CahangirColors.Accent
    val accentMuted = CahangirColors.AccentMuted
    val nowColor = CahangirColors.TextPrimary
    val ring = CahangirColors.TextPrimary
    val tap by rememberUpdatedState(onSpanTap)
    val latestSpans by rememberUpdatedState(spans)
    val interactive = onSpanTap != null
    Canvas(
        modifier.fillMaxWidth().height(44.dp)
            .then(
                if (!interactive) Modifier else Modifier.pointerInput(wakeMin, sleepMin) {
                    detectTapGestures { p ->
                        val total = (sleepMin - wakeMin).coerceAtLeast(1)
                        fun x(m: Int) = ((m - wakeMin).coerceIn(0, total).toFloat() / total) * size.width
                        // A small block is hard to hit: the nearest one within a finger's width counts, busy before free.
                        val slop = 12.dp.toPx()
                        val hit = latestSpans.withIndex()
                            .filter { (_, s) -> p.x >= x(s.startMin) - slop && p.x <= x(s.endMin) + slop }
                            .minWithOrNull(
                                compareBy<IndexedValue<RibbonSpan>> { if (it.value.kind == "free") 1 else 0 }
                                    .thenBy { (_, s) -> if (p.x in x(s.startMin)..x(s.endMin)) 0f else minOf(kotlin.math.abs(p.x - x(s.startMin)), kotlin.math.abs(p.x - x(s.endMin))) },
                            )
                        tap?.invoke(hit?.index)
                    }
                },
            )
            .semantics {
                contentDescription = description
                if (interactive) {
                    customActions = spans.mapIndexed { i, s ->
                        CustomAccessibilityAction(s.label.ifBlank { "%02d:%02d".format(s.startMin / 60, s.startMin % 60) }) { tap?.invoke(i); true }
                    }
                }
            },
    ) {
        val total = (sleepMin - wakeMin).coerceAtLeast(1)
        fun x(m: Int) = ((m - wakeMin).coerceIn(0, total).toFloat() / total) * size.width
        val barTop = size.height * 0.42f
        val barH = size.height * 0.40f
        val r = CornerRadius(barH / 2)
        // The bar itself: a recessed channel (dark top edge = it is cut into the surface).
        drawRoundRect(bar.copy(alpha = 0.55f), Offset(0f, barTop), Size(size.width, barH), r)
        if (shadow != Color.Transparent) drawRoundRect(Brush.verticalGradient(listOf(shadow.copy(alpha = 0.35f), Color.Transparent), startY = barTop, endY = barTop + barH * 0.6f),
            Offset(0f, barTop), Size(size.width, barH), r)
        for (s in spans.sortedBy { if (it.kind == "free") 0 else 1 }) {
            val x0 = x(s.startMin)
            val w = (x(s.endMin) - x0).coerceAtLeast(2.dp.toPx())
            when (s.kind) {
                "free" -> drawWell(x0, barTop, w, barH, shadow)
                "work" -> drawSlab(x0, barTop - 6.dp.toPx(), w, barH + 6.dp.toPx(), accent.copy(alpha = 0.9f), accentMuted.copy(alpha = 0.9f), edge, shadow)
                else -> drawSlab(x0, barTop - 10.dp.toPx(), w, barH + 10.dp.toPx(), busyTop, busyBottom, edge, shadow)
            }
        }
        // The picked block gets a clear outline, so it is obvious which one the text above describes.
        selectedIndex?.let { spans.getOrNull(it) }?.let { s ->
            val x0 = x(s.startMin)
            val w = (x(s.endMin) - x0).coerceAtLeast(2.dp.toPx())
            val lift = when (s.kind) { "free" -> 0f; "work" -> 6.dp.toPx(); else -> 10.dp.toPx() }
            val pad = 2.dp.toPx()
            drawRoundRect(
                ring.copy(alpha = 0.9f), Offset(x0 - pad, barTop - lift - pad), Size(w + pad * 2, barH + lift + pad * 2),
                CornerRadius(if (s.kind == "free") (barH + pad * 2) / 2 else 6.dp.toPx()), style = Stroke(1.5.dp.toPx()),
            )
        }
        nowMin?.takeIf { it in wakeMin..sleepMin }?.let { m ->
            val nx = x(m)
            drawLine(nowColor, Offset(nx, 2.dp.toPx()), Offset(nx, size.height), strokeWidth = 1.5.dp.toPx())
            drawCircle(nowColor, 3.dp.toPx(), Offset(nx, 2.dp.toPx()))
        }
    }
}

private fun DrawScope.drawSlab(x: Float, y: Float, w: Float, h: Float, top: Color, bottom: Color, edge: Color, shadow: Color) {
    val r = CornerRadius(5.dp.toPx())
    if (shadow == Color.Transparent) { drawRoundRect(top, Offset(x, y), Size(w, h), r); return } // flat look
    // contact shadow on the bar, then the slab body, then a lit top edge
    drawRoundRect(shadow.copy(alpha = 0.35f), Offset(x + 1.dp.toPx(), y + 3.dp.toPx()), Size(w, h), r)
    drawRoundRect(Brush.verticalGradient(listOf(top, bottom), startY = y, endY = y + h), Offset(x, y), Size(w, h), r)
    drawRoundRect(edge.copy(alpha = 0.7f), Offset(x, y), Size(w, h), r, style = Stroke(1.dp.toPx()))
}

private fun DrawScope.drawWell(x: Float, y: Float, w: Float, h: Float, shadow: Color) {
    if (shadow == Color.Transparent) return
    val r = CornerRadius(h / 2)
    drawRoundRect(Brush.verticalGradient(listOf(shadow.copy(alpha = 0.55f), shadow.copy(alpha = 0.05f)), startY = y, endY = y + h), Offset(x, y), Size(w, h), r)
}

/** A small pennant for all-day information, laid out in a row above the ribbon. */
@Composable
fun RibbonFlagChip(flag: RibbonFlag, modifier: Modifier = Modifier) {
    val accent = CahangirColors.Accent
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 8.dp, height = 14.dp)) {
            drawLine(accent, Offset(1.dp.toPx(), 0f), Offset(1.dp.toPx(), size.height), strokeWidth = 1.5.dp.toPx())
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(1.dp.toPx(), 0f); lineTo(size.width, size.height * 0.28f); lineTo(1.dp.toPx(), size.height * 0.56f); close()
            }
            drawPath(p, accent)
        }
        Spacer(Modifier.width(Spacing.xs))
        Text(flag.label, style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Thin spacer line between quiet blocks; never decorative chrome. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(CahangirColors.Hairline))
}

/** Minimal padding helper for rows of keys. */
@Composable
fun KeyRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier.fillMaxWidth().padding(vertical = Spacing.xs),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.s),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.s),
    ) { content() }
}
