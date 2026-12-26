package com.cahangir.launcher.feature.line

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.HourFormat
import com.cahangir.launcher.core.config.IconZone
import com.cahangir.launcher.core.config.LineDial
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.albertFamily
import com.cahangir.launcher.feature.home.HomeIconDrag
import com.cahangir.launcher.feature.home.RecentStrip
import com.cahangir.launcher.feature.home.claimsPress
import com.cahangir.launcher.feature.home.dragSlot
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppIcon
import com.cahangir.launcher.ui.AppItem
import com.cahangir.launcher.ui.AppMembership
import com.cahangir.launcher.ui.LongPressClaim
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

class DialActions(
    val plan: () -> Unit,
    val calendar: () -> Unit,
    val alarms: () -> Unit,
    /** Tap on the C: talk. Held: type. */
    val talk: () -> Unit,
    val type: () -> Unit,
    val tools: () -> Unit,
    val hint: () -> Unit,
    /** Something new at this minute of today, where the hand was left. */
    val add: (Int) -> Unit = {},
)

/** Minutes of the day as the user's clock shows them. */
internal fun clockOf(min: Int, h24: Boolean): String {
    val h = (min / 60) % 24
    val m = min % 60
    return if (h24) "%02d:%02d".format(h, m) else "%d:%02d".format(if (h % 12 == 0) 12 else h % 12, m)
}

/** The same inside a sentence or a list, where a 12-hour time needs its half of the day. */
internal fun timeOf(min: Int, h24: Boolean): String = if (h24) clockOf(min, true) else clockOf(min, false) + if ((min / 60) % 24 < 12) " AM" else " PM"

@Composable
internal fun rememberHour24(format: HourFormat): Boolean {
    val context = LocalContext.current
    return when (format) { HourFormat.SYSTEM -> DateFormat.is24HourFormat(context); HourFormat.H12 -> false; HourFormat.H24 -> true }
}

/** Home: the day on the line, the time, what is on or next, the favourite apps around Cahangir's sign. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DialPage(
    line: LineConfig,
    state: LineState,
    space: LineSpace,
    day: LineDay,
    nowMillis: Long,
    nowMin: Int,
    hourFormat: HourFormat,
    apps: List<AppEntry>,
    suggestion: AppEntry?,
    recent: RecentStrip?,
    membership: AppMembership,
    actions: AppActions,
    onDropIcon: ((from: IconZone, key: AppKey, to: IconZone, target: AppKey?) -> Unit)?,
    /** One quiet line, only when it matters (charging, an alarm, the evening's summary). */
    hint: String?,
    /** What is written on the field below the arc, and the dot of the C. */
    fieldInk: Color,
    signDot: Color,
    interactive: Boolean,
    act: DialActions,
) {
    val density = LocalDensity.current
    val h24 = rememberHour24(hourFormat)
    val haptics = LocalHapticFeedback.current
    Box(Modifier.fillMaxSize()) {
        DialWords(line, state, space, day, nowMillis, nowMin, h24, hint, interactive, act)
        // --- apps around the sign
        var recentShown by remember { mutableStateOf(false) }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { recentShown = false }
        androidx.activity.compose.BackHandler(enabled = interactive && recentShown) { recentShown = false }
        val signY = space.signY(line.dial)
        val toolX = space.appsX(line.dial)
        if (line.showApps) {
            val drop by rememberUpdatedState(onDropIcon)
            val claim = remember { LongPressClaim() }
            val drag = remember { HomeIconDrag(claim) { from, key, to, target -> drop?.invoke(from, key, to, target) } }
            var origin by remember { mutableStateOf(Offset.Zero) }
            Box(Modifier.fillMaxSize().onGloballyPositioned {
                origin = it.positionInWindow()
                drag.zones[IconZone.DOCK] = space.appsArea(line.dial).let { Rect(origin.x + it[0], origin.y + it[1], origin.x + it[2], origin.y + it[3]) }
            }) {
                AnimatedContent(
                    targetState = recentShown,
                    transitionSpec = { (fadeIn(tween(180, 60)) + scaleIn(tween(260), 0.9f)) togetherWith (fadeOut(tween(120)) + scaleOut(tween(160), 0.94f)) },
                    label = "arc",
                ) { showRecent ->
                    val list = if (showRecent) recent?.apps.orEmpty().take(maxOf(apps.size, 5).coerceAtMost(9)) else apps
                    val smart = suggestion?.takeIf { s -> !showRecent && apps.none { it.key == s.key } && apps.size < 9 }
                    val all = list + listOfNotNull(smart)
                    val places = remember(all.size, line.dial) { if (line.dial == LineDial.ARC) LineArc.places(all.size) else emptyList() }
                    Box(Modifier.fillMaxSize()) {
                        if (showRecent && list.isEmpty()) Text(
                            stringResource(R.string.recent_empty), style = MaterialTheme.typography.bodyMedium, color = fieldInk.copy(alpha = 0.7f), textAlign = TextAlign.Center,
                            modifier = Modifier.centredAt(toolX, if (line.dial == LineDial.ARC) space.arcY + space.d(92f) else space.gridY(line.dial)).widthIn(max = 210.dp),
                        )
                        val target = drag.target()
                        all.forEachIndexed { i, entry -> key(entry.key) {
                            val (x, y, z) = if (places.isNotEmpty()) {
                                val p = places[i]
                                Triple(toolX + space.d(p.first), space.arcY + space.d(LineSpace.ARC_R + p.second), p.third)
                            } else grid(i, all.size, space, toolX, space.gridY(line.dial))
                            val icon = (line.iconSizeDp * space.dp(1f) * z).dp
                            Box(
                                Modifier.centredAt(x, y, anchorY = 8.dp + icon / 2).graphicsLayer {
                                    val e = smooth(0.3f + i * 0.05f, 0.85f + i * 0.03f, state.enter.value)
                                    alpha = e; translationY = (1f - e) * 40.dp.toPx(); val s = mix(0.7f, 1f, e); scaleX = s; scaleY = s
                                },
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                val own = i < list.size && !showRecent && interactive && onDropIcon != null
                                AppItem(
                                    entry = entry, iconSize = icon, showLabel = line.iconLabels, membership = membership, actions = actions, enabled = interactive,
                                    onWallpaper = false, labelColor = fieldInk, drag = if (own) drag.dragFor(IconZone.DOCK, entry, icon) else null,
                                    modifier = (if (line.iconLabels) Modifier.size(width = icon + 18.dp, height = icon + 38.dp) else Modifier)
                                        .then(if (own) Modifier.dragSlot(drag, IconZone.DOCK, entry, target).claimsPress(claim) else Modifier),
                                )
                                if (i >= list.size) Box(Modifier.size(5.dp).clip(CircleShape).background(CahangirColors.Accent))
                            }
                        } }
                    }
                }
                // The icon being moved follows the finger.
                val lifted = drag.dragged
                val liftedSize = drag.draggedSize
                if (lifted != null && liftedSize != null && drag.pointer.isSpecified) {
                    val half = with(density) { (liftedSize / 2).toPx() }
                    Box(Modifier.offset {
                        val p = drag.pointer
                        if (!p.isSpecified) IntOffset.Zero else IntOffset((p.x - origin.x - half).roundToInt(), (p.y - origin.y - half * 1.4f).roundToInt())
                    }.graphicsLayer { scaleX = 1.14f; scaleY = 1.14f }) { AppIcon(lifted.second, liftedSize) }
                }
            }
        }

        // --- the sign, today's recent apps, tools
        val sign = (68f * space.dp(1f)).dp
        val askLabel = stringResource(R.string.line_talk)
        val typeLabel = stringResource(R.string.line_type)
        Box(
            Modifier.centredAt(toolX, signY).graphicsLayer { alpha = smooth(0.5f, 1f, state.enter.value) }
                .size(sign).clip(CircleShape)
                .combinedClickable(enabled = interactive, onClickLabel = askLabel, onLongClickLabel = typeLabel, onClick = act.talk, onLongClick = {
                    if (line.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    act.type()
                })
                .semantics { contentDescription = askLabel },
            contentAlignment = Alignment.Center,
        ) { CahangirSign(sign * 0.76f, fieldInk, signDot) }
        val keyTint = fieldInk.copy(alpha = 0.62f)
        if (interactive || state.edit.value > 0f) {
            if (line.recentKey && recent != null) BareKey(
                if (recentShown) CahangirIcons.Close else CahangirIcons.History, stringResource(if (recentShown) R.string.recent_close else R.string.recent_open),
                { if (!recentShown) recent.onOpen(); recentShown = !recentShown },
                Modifier.centredAt(toolX - space.d(84f), signY + space.d(8f)), tint = keyTint,
            )
            BareKey(CahangirIcons.Tools, stringResource(R.string.tools_open), act.tools, Modifier.centredAt(toolX + space.d(84f), signY + space.d(8f)), tint = keyTint)
        }
    }
}

/**
 * Everything the dial writes: the time under the hand, what is on then, the quiet line. Apart from the page, because it is
 * written anew for every five minutes the hand passes, and the apps and keys below must not be put together again for that.
 */
@Composable
private fun DialWords(line: LineConfig, state: LineState, space: LineSpace, day: LineDay, nowMillis: Long, nowMin: Int, h24: Boolean, hint: String?, interactive: Boolean, act: DialActions) {
    val density = LocalDensity.current
    // The hand's time in steps of five minutes: the texts change only when it does.
    val shown by remember(nowMin) { derivedStateOf { if (state.scrubbing) (state.time.value / 5f).roundToInt() * 5 else nowMin } }
    val away = day.ahead || abs(shown - nowMin) > 2
    val t = if (away) shown else nowMin
    fun size(design: Float): TextUnit = with(density) { (design * space.dp(1f)).dp.toSp() }
    val ring = line.dial == LineDial.RING
    Box(Modifier.fillMaxSize()) {
        // --- time
        val clockTop = if (ring) 292f else 84f
        // Beside the instrument the figures have half of the screen: five of them are about two and a half times as wide as tall.
        val clockSize = if (ring) minOf(line.clockSizeSp, 84f) else if (space.wide) minOf(line.clockSizeSp, space.wordsWidth / space.d(2.5f)) else line.clockSizeSp
        val column = Modifier.width(with(density) { space.wordsWidth(line.dial).toDp() })
        val left = (space.wordsX(line.dial) - space.wordsWidth(line.dial) / 2f).roundToInt()
        val family = remember(line.clockWeight) { albertFamily(line.clockWeight) }
        val quiet = remember { MutableInteractionSource() }
        Column(
            column.offset { IntOffset(left, space.wordsY(if (ring) 268f else 62f, line.dial).roundToInt()) }
                .graphicsLayer { alpha = smooth(0.3f, 0.95f, state.enter.value) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val locale = LocalConfiguration.current.locales[0]
            val dateText = remember(nowMillis / 3_600_000L, locale) {
                SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEdMMMM"), locale).format(Date(nowMillis))
            }
            val tomorrowName = if (day.ahead) remember(nowMillis / 3_600_000L, locale) { SimpleDateFormat("EEEE", locale).format(Date(nowMillis + 86_400_000L)) } else ""
            val over = when {
                state.edge > 0 -> stringResource(R.string.line_hold_tomorrow)
                state.edge < 0 -> stringResource(R.string.line_hold_today)
                day.ahead -> stringResource(R.string.line_tomorrow) + ", " + tomorrowName
                away && t > nowMin -> stringResource(R.string.line_in, durationText(t - nowMin))
                away -> stringResource(R.string.line_ago, durationText(nowMin - t))
                line.showDate -> dateText
                else -> ""
            }
            Text(over, fontSize = size(17f), style = MaterialTheme.typography.titleMedium, maxLines = 1,
                color = if (away) CahangirColors.Accent else CahangirColors.TextSecondary,
                modifier = Modifier.clickable(quiet, null, enabled = interactive, onClickLabel = stringResource(R.string.cahangir_calendar)) { act.calendar() }.padding(horizontal = 16.dp, vertical = 2.dp))
            BigTime(
                clockOf(t, h24), moving = state.scrubbing,
                style = TextStyle(fontFamily = family, fontSize = size(clockSize), lineHeight = size(clockSize * 1.02f), letterSpacing = size(-3.2f * clockSize / 118f), color = CahangirColors.TextPrimary),
                modifier = Modifier.clickable(quiet, null, enabled = interactive, onClickLabel = stringResource(R.string.alarm_settings_title)) { act.alarms() },
            )
        }
        // --- what is on, or next
        Column(
            column.offset { IntOffset(left, space.wordsY(if (ring) clockTop + 100f else 210f + (clockSize - 118f) * 0.9f, line.dial).roundToInt()) }
                .graphicsLayer { alpha = smooth(0.35f, 1f, state.enter.value) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val (what, about) = whatText(day, t, nowMin, away, h24)
            if (line.showNext || away) Column(
                Modifier.padding(horizontal = if (!ring) 24.dp else if (space.wide) 34.dp else 78.dp).clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = interactive, onClickLabel = stringResource(R.string.plan_title)) { act.plan() }.padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(what, fontSize = size(if (ring) 20f else 25f), lineHeight = size(if (ring) 24f else 30f), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                    maxLines = if (ring) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                if (about.isNotEmpty()) Text(about, fontSize = size(if (ring) 14f else 17f), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextMuted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
            // Left on a free time still to come: something can be put there at once.
            if (away && state.parked && (day.ahead || t > nowMin) && day.at(t) == null) Row(
                Modifier.padding(top = 10.dp).clip(CircleShape).background(CahangirColors.RaisedTop).clickable(enabled = interactive, onClick = { act.add(t) }).padding(start = 12.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Icon(CahangirIcons.Plus, null, tint = CahangirColors.Accent, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.line_add_at, timeOf(t, h24)), fontSize = size(15f), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
            }
            if (hint != null && !away && !ring) Text(
                hint, fontSize = size(15f), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp).clip(CircleShape).clickable(enabled = interactive) { act.hint() }.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * The time in large figures. While the hand moves every figure stands in a place of its own, as wide as the widest one: this
 * face has a narrow 1, and the whole clock would shake from side to side as it runs.
 */
@Composable
private fun BigTime(text: String, moving: Boolean, style: TextStyle, modifier: Modifier) {
    if (!moving) {
        Text(text, style = style, maxLines = 1, softWrap = false, modifier = modifier)
        return
    }
    val measurer = rememberTextMeasurer(12)
    val wide = with(LocalDensity.current) { remember(style, this) { ('0'..'9').maxOf { measurer.measure(it.toString(), style, maxLines = 1, softWrap = false).size.width }.toDp() } }
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { i, c -> key(text.length - i) {
            Text(c.toString(), style = style, maxLines = 1, softWrap = false, textAlign = TextAlign.Center, modifier = if (c.isDigit()) Modifier.width(wide) else Modifier)
        } }
    }
}

/** Rows of icons for the dials without an arc below them. */
private fun grid(i: Int, n: Int, space: LineSpace, x: Float, y: Float): Triple<Float, Float, Float> {
    val cols = if (n <= 5) n else (n + 1) / 2
    val row = i / cols
    val inRow = if (row == 0) minOf(cols, n) else n - cols
    val rows = (n + cols - 1) / cols
    val step = if (cols > 4) 68f else 78f
    return Triple(x + space.d((i % cols - (inRow - 1) / 2f) * step), y + space.d((row - (rows - 1) / 2f) * 80f), if (cols > 4) 0.94f else 1f)
}

/** What the dial says about minute [t]: the main words and the quiet ones under them. */
@Composable
internal fun whatText(day: LineDay, t: Int, now: Int, away: Boolean, h24: Boolean): Pair<String, String> {
    val on = day.at(t)
    val next = day.after(t)
    val untitled = stringResource(R.string.glance_untitled)
    fun title(s: DialSpan) = s.title.ifBlank { untitled }
    if (on != null) {
        val until = stringResource(R.string.line_until, timeOf(on.to, h24))
        return title(on) to listOfNotNull(if (away) until else stringResource(R.string.line_left, durationText((on.to - t).coerceAtLeast(1))), on.room).joinToString(", ")
    }
    if (away) {
        if (next != null) return stringResource(R.string.line_free) to stringResource(R.string.line_until, timeOf(next.from, h24))
        val f = day.first ?: return stringResource(R.string.line_free) to ""
        return title(f) to listOfNotNull(stringResource(R.string.line_tomorrow_at, timeOf(f.from, h24)), f.room).joinToString(", ")
    }
    if (next != null) return title(next) to listOfNotNull(stringResource(R.string.line_in, durationText(next.from - now)), next.room).joinToString(", ")
    val f = day.first
    return when {
        !day.loaded -> "" to ""
        f != null && now >= 17 * 60 -> title(f) to listOfNotNull(stringResource(R.string.line_tomorrow_at, timeOf(f.from, h24)), f.room).joinToString(", ")
        else -> stringResource(R.string.line_free_day) to ""
    }
}

private val LENGTHS = listOf(30 to R.string.line_30, 60 to R.string.line_60, 90 to R.string.line_90, 120 to R.string.line_120)

/** A name and a length, and the time the hand points at is taken. */
@Composable
internal fun AddAtPopup(at: Int?, h24: Boolean, freeUntil: Int?, tomorrow: Boolean, onSave: (title: String, from: Int, minutes: Int) -> Unit, onDismiss: () -> Unit) {
    // What it was asked for stays while the popup fades out.
    var from by remember { mutableStateOf(0) }
    if (at != null) from = at
    val title = (if (tomorrow) stringResource(R.string.line_tomorrow) + ". " else "") + stringResource(R.string.line_add_at, timeOf(from, h24))
    com.cahangir.launcher.feature.cahangir.GlassPopup(at != null, title, onDismiss, "add-at", "add-at-scrim") { accent, companion ->
        var name by remember(from) { mutableStateOf("") }
        var minutes by remember(from) { mutableStateOf(60) }
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        fun save() { if (name.isNotBlank()) onSave(name.trim(), from, minutes) }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary)
        Text(
            if (freeUntil != null) stringResource(R.string.line_add_free, timeOf(freeUntil, h24)) else stringResource(R.string.line_free_day),
            style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
        )
        LineField(name, { name = it }, stringResource(R.string.line_add_what), onGo = ::save, modifier = Modifier.focusRequester(focus), goLabel = stringResource(R.string.line_add_save), ground = CahangirColors.SurfaceMuted)
        androidx.compose.runtime.LaunchedEffect(at) { if (at != null) { kotlinx.coroutines.delay(260); runCatching { focus.requestFocus() } } }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            for ((m, label) in LENGTHS) com.cahangir.launcher.designsystem.Keycap(stringResource(label), { minutes = m }, Modifier.weight(1f), selected = m == minutes, fill = true)
        }
        com.cahangir.launcher.feature.cahangir.LitKey(stringResource(R.string.line_add_save), ::save, accent, companion, icon = CahangirIcons.Plus)
    }
}
