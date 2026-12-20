package com.cahangir.launcher.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.HomeGlance
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.RibbonSpan
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.TimeRibbon
import kotlin.math.cos
import kotlin.math.sin

/*
 * The two Cahangir home widgets. They read today's plan (the same day ribbon the Calendar shows), never invent
 * numbers, and stay still: no looping animation, only the numbers change as the day moves. Both adapt to their
 * grid size: 1 cell = the essential figure; wider = words beside it; two rows = the day's ribbon or what follows.
 */

/** "2 h 5 min", "45 min", "3 h". */
@Composable
internal fun durationText(minutes: Int): String {
    val (h, m) = HomeGlance.split(minutes)
    return when {
        h == 0 -> stringResource(R.string.duration_m, m)
        m == 0 -> stringResource(R.string.duration_h, h)
        else -> stringResource(R.string.duration_h_m, h, m)
    }
}

internal fun clock(min: Int): String = "%02d:%02d".format((min / 60).coerceIn(0, 24), min % 60)

@Composable
internal fun kindColor(kind: String): Color = if (kind == "work") CahangirColors.Accent else CahangirColors.TextSecondary

/** Time left today and how much of it is free: a ring for the day, the numbers beside it. */
@Composable
internal fun DayTimeModule(
    glance: HomeGlance?,
    onOpen: (() -> Unit)?,
    /** "Start" for a block picked on the ribbon (null = not offered for it). */
    startFor: (DayRibbon.Span) -> (() -> Unit)? = { null },
) {
    // The block picked on the ribbon (index into glance.spans); it lets go by itself after a few seconds.
    var pick by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(glance?.spans) { if (pick != null && pick !in glance?.spans.orEmpty().indices) pick = null }
    LaunchedEffect(pick) { if (pick != null) { delay(PEEK_MS); pick = null } }
    GlassCard(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val boxW = maxWidth
            val boxH = maxHeight
            val narrow = boxW < 150.dp
            val tall = boxH > 120.dp
            when {
                glance == null -> EmptyGlance(narrow)
                glance.dayOff -> GlanceWords(stringResource(R.string.glance_today), stringResource(R.string.glance_day_off), null, narrow)
                narrow -> DayRing(glance, minOf(boxW, boxH), showFigure = true)
                else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DayRing(glance, minOf(if (tall) 72.dp else boxH, 72.dp), showFigure = false)
                        Spacer(Modifier.width(Spacing.m))
                        val picked = pick?.let { glance.spans.getOrNull(it) }
                        if (picked != null) {
                            SpanPeek(picked, glance.nowMin, Modifier.weight(1f), startFor(picked)?.let { start -> { pick = null; start() } })
                        } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.glance_today).uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, maxLines = 1)
                            FitText(
                                if (glance.leftMin > 0) stringResource(R.string.glance_left, durationText(glance.leftMin)) else stringResource(R.string.glance_day_done),
                                MaterialTheme.typography.titleMedium, CahangirColors.TextPrimary,
                            )
                            if (glance.leftMin > 0) FitText(
                                stringResource(R.string.glance_free, durationText(glance.freeLeftMin)),
                                MaterialTheme.typography.bodyMedium, CahangirColors.TextSecondary,
                            )
                        }
                    }
                    if (tall) {
                        Spacer(Modifier.height(Spacing.s))
                        val freeLabel = stringResource(R.string.glance_free_block)
                        TimeRibbon(
                            glance.wakeMin, glance.sleepMin,
                            glance.spans.map { RibbonSpan(it.startMin, it.endMin, it.kind, it.title.ifBlank { if (it.kind == "free") freeLabel else "" }) },
                            nowMin = glance.nowMin,
                            description = stringResource(R.string.glance_ribbon_description),
                            selectedIndex = pick,
                            // Tap a block to see what it is; tap it again (or off the blocks) to go back to the day's totals.
                            onSpanTap = if (onOpen == null) null else { i -> pick = if (i == pick) null else i },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The day as a ring: the faint track is the whole waking day, the bright arc is what is left of it (it shortens
 * clockwise as the day goes), and the small bead marks now. Inside, when there is room, the hours left.
 */
@Composable
private fun DayRing(glance: HomeGlance, size: Dp, showFigure: Boolean) {
    val track = CahangirColors.SurfaceMuted
    val accent = CahangirColors.Accent
    val bead = CahangirColors.TextPrimary
    val shadow = CahangirColors.Shadow
    val label = stringResource(R.string.glance_left, durationText(glance.leftMin))
    Box(Modifier.size(size).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = (this.size.minDimension * 0.09f).coerceIn(4.dp.toPx(), 7.dp.toPx())
            val inset = stroke / 2 + 1.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            // Recessed channel: a slightly darker, shadowed track.
            drawArc(shadow.copy(alpha = 0.25f), -90f, 360f, false, topLeft.copy(y = topLeft.y + 1.dp.toPx()), arcSize, style = Stroke(stroke))
            drawArc(track.copy(alpha = 0.7f), -90f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            val done = glance.progress
            if (done < 1f) drawArc(accent, -90f + 360f * done, 360f * (1f - done), false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (done in 0f..1f && glance.leftMin > 0) {
                val angle = Math.toRadians((-90.0 + 360.0 * done))
                val r = arcSize.width / 2
                val c = Offset(this.size.width / 2, this.size.height / 2)
                drawCircle(bead, stroke * 0.42f, Offset(c.x + r * cos(angle).toFloat(), c.y + r * sin(angle).toFloat()))
            }
        }
        if (showFigure) {
            val (h, m) = HomeGlance.split(glance.leftMin)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (h > 0) "${h}h" else "${m}m",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Light), color = CahangirColors.TextPrimary, maxLines = 1,
                )
                if (h > 0 && size > 72.dp) Text("%02d".format(m) + "m", style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, maxLines = 1)
            }
        }
    }
}

/** How long a tapped ribbon block stays described before the totals come back. */
private const val PEEK_MS = 6_000L

/** One ribbon block, described in place of the day's totals: what it is, when, and whether it is now, later or done. */
@Composable
private fun SpanPeek(span: DayRibbon.Span, nowMin: Int, modifier: Modifier = Modifier, onStart: (() -> Unit)? = null) {
    val free = span.kind == "free"
    val status = when {
        nowMin >= span.endMin -> stringResource(R.string.glance_peek_done)
        nowMin >= span.startMin -> stringResource(R.string.glance_peek_now, durationText(span.endMin - nowMin))
        else -> stringResource(R.string.glance_in, durationText(span.startMin - nowMin))
    }
    val title = when {
        span.title.isNotBlank() -> span.title
        free -> stringResource(R.string.glance_free_block)
        else -> stringResource(R.string.glance_untitled)
    }
    val detail = "${clock(span.startMin)}–${clock(span.endMin)} · ${durationText(span.endMin - span.startMin)}"
    Row(modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(if (free) CahangirColors.TextMuted else kindColor(span.kind)))
        Spacer(Modifier.width(Spacing.s))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(status.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, maxLines = 1)
            Text(title, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onStart != null) {
            Spacer(Modifier.width(Spacing.s))
            StartBlockPill(onStart)
        }
    }
}

/** What is on now, or the nearest thing next today, with how long until it starts or ends. */
@Composable
internal fun NextUpModule(
    glance: HomeGlance?,
    onOpen: (() -> Unit)?,
    /** "Start" for the block shown (null = not offered for it). */
    startFor: (DayRibbon.Span) -> (() -> Unit)? = { null },
) {
    GlassCard(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(Spacing.m), onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            val narrow = maxWidth < 150.dp
            val tall = maxHeight > 120.dp
            if (glance == null) EmptyGlance(narrow)
            else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                val now = glance.current
                val next = glance.next
                when {
                    now != null -> SpanLine(
                        eyebrow = stringResource(R.string.glance_now),
                        span = now,
                        detail = stringResource(R.string.glance_until, clock(now.endMin), durationText(now.endMin - glance.nowMin)),
                        narrow = narrow,
                        onStart = startFor(now),
                    )
                    next != null -> SpanLine(
                        eyebrow = stringResource(R.string.glance_next_at, clock(next.startMin)),
                        span = next,
                        detail = stringResource(R.string.glance_in, durationText(next.startMin - glance.nowMin)),
                        narrow = narrow,
                        onStart = startFor(next),
                    )
                    else -> GlanceWords(
                        stringResource(R.string.glance_next),
                        stringResource(R.string.glance_nothing_next),
                        if (glance.leftMin > 0) stringResource(R.string.glance_free_until, clock(glance.sleepMin)) else null,
                        narrow,
                    )
                }
                // Two rows: what follows, quietly.
                if (tall && !narrow) {
                    val after = glance.upcoming.filter { it != next || now != null }.take(2)
                    if (after.isNotEmpty()) Spacer(Modifier.height(Spacing.s))
                    after.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(22.dp)) {
                            Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(kindColor(s.kind)))
                            Spacer(Modifier.width(Spacing.s))
                            Text(clock(s.startMin), style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextSecondary, maxLines = 1)
                            Spacer(Modifier.width(Spacing.s))
                            Text(s.title.ifBlank { stringResource(R.string.glance_untitled) }, style = MaterialTheme.typography.bodyMedium,
                                color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** One item with a coloured edge: commitments in the text tone, planned sessions in the accent. */
@Composable
private fun SpanLine(eyebrow: String, span: DayRibbon.Span, detail: String, narrow: Boolean, onStart: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().height(if (narrow) 64.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(kindColor(span.kind)))
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(eyebrow.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, maxLines = 1)
            Text(span.title.ifBlank { stringResource(R.string.glance_untitled) }, style = MaterialTheme.typography.titleMedium,
                color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Too narrow for words and a button: the card's own tap still opens the plan.
        if (onStart != null && !narrow) {
            Spacer(Modifier.width(Spacing.s))
            StartBlockPill(onStart)
        }
    }
}

/**
 * One line that always shows in full: in a narrow widget the text gets smaller (down to [minScale] of its size) instead
 * of ending in "…", so figures like "6 h 12 min left" are never cut.
 */
@Composable
internal fun FitText(text: String, style: androidx.compose.ui.text.TextStyle, color: Color, modifier: Modifier = Modifier, minScale: Float = 0.7f) {
    var scale by remember(text, style) { mutableStateOf(1f) }
    // Drawn once it fits (the shrinking steps happen before the first frame shows, so nothing flickers).
    var ready by remember(text, style) { mutableStateOf(false) }
    Text(
        text, style = style.copy(fontSize = style.fontSize * scale), color = color, maxLines = 1, softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.then(Modifier.drawWithContent { if (ready) drawContent() }),
        onTextLayout = { r ->
            if (r.hasVisualOverflow && scale > minScale) scale = (scale - 0.06f).coerceAtLeast(minScale) else ready = true
        },
    )
}

@Composable
internal fun GlanceWords(eyebrow: String, title: String, detail: String?, narrow: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(eyebrow.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, maxLines = 1)
        Text(title, style = if (narrow) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            color = CahangirColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null && !narrow) Text(detail, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary, maxLines = 1)
    }
}

/** Before the plan has loaded (or when Cahangir has nothing for today yet). */
@Composable
internal fun EmptyGlance(narrow: Boolean) =
    GlanceWords(stringResource(R.string.glance_today), stringResource(R.string.glance_loading), if (narrow) null else stringResource(R.string.glance_open_plan), narrow)
