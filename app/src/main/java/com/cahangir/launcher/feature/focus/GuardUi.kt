package com.cahangir.launcher.feature.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.guard.GuardRules
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.guard.GuardBus
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.feature.cahangir.GlassPopup
import com.cahangir.launcher.feature.cahangir.LitKey
import com.cahangir.launcher.feature.cahangir.companionOf
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.ui.AppIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Focus guard screens in the launcher's popup language (the same GlassPopup as the QR popups: scrim, a deck of two
 * plates, the lit glass card): the block card, the daily-limit picker and the chat picker. Inside them: a ring carved
 * into the glass with a lit arc for the time, LitKey for the safe answer, Keycaps for choices, and the emergency exit as
 * a key sunk into the glass that fills while it is held.
 */

private const val DOUBLE_TAP_MS = 450L
private const val HOLD_MS = 2_000

/**
 * A ring carved into the glass: dark well, a lit arc (accent to the Cahangir green) for [fraction], and [content]
 * (an app icon, a lock) in the middle.
 */
@Composable
fun TimeRing(fraction: Float, modifier: Modifier = Modifier, side: Dp = 120.dp, content: @Composable () -> Unit) {
    val accent = CahangirColors.Accent
    val companion = remember(accent) { companionOf(accent) }
    val shadow = CahangirColors.Shadow
    val edge = CahangirColors.EdgeLight
    val flat = CahangirColors.Flat
    val track = CahangirColors.SurfaceMuted
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(700), label = "ring")
    Box(modifier.size(side), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.075f
            val inset = stroke
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val tl = Offset(inset, inset)
            // The well: darker inside, a light lip at the bottom edge (light comes from the top left).
            if (flat) drawArc(track, 0f, 360f, false, tl, arcSize, style = Stroke(stroke)) else {
            drawCircle(shadow.copy(alpha = 0.32f), radius = size.minDimension / 2f)
            drawArc(edge.copy(alpha = 0.35f), 20f, 140f, false, Offset(1f, 1f), Size(size.width - 2f, size.height - 2f), style = Stroke(1.5f))
            drawArc(shadow.copy(alpha = 0.55f), 0f, 360f, false, tl, arcSize, style = Stroke(stroke))
            }
            if (shown > 0f) {
                // One solid accent arc: no halo, no colour sweep.
                drawArc(accent, -90f, 360f * shown, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/**
 * The emergency exit of a locked session: tap once, then press again and hold for two seconds (asked for: "double tap,
 * then hold"). It is a key sunk into the glass (not raised: it is not the answer the screen suggests); a warm fill
 * grows while it is held and letting go early cancels it. TalkBack offers the same as an action.
 */
@Composable
fun EmergencyExit(onTrigger: () -> Unit, modifier: Modifier = Modifier) {
    var armed by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val fill = remember { Animatable(0f) }
    LaunchedEffect(holding) {
        if (holding) fill.animateTo(1f, tween(HOLD_MS, easing = LinearEasing)) else fill.snapTo(0f)
    }
    val label = stringResource(R.string.guard_emergency)
    val warm = CahangirColors.Danger
    val shadow = CahangirColors.Shadow
    val edge = CahangirColors.EdgeLight
    val shape = RoundedCornerShape(50)
    val well = CahangirColors.SurfaceMuted
    val flat = CahangirColors.Flat
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .drawBehind {
                val r = CornerRadius(size.height / 2f)
                // Sunk: a dark well with its shadow along the top and a light lip along the bottom.
                if (flat) drawRoundRect(well, cornerRadius = r) else {
                drawRoundRect(shadow.copy(alpha = 0.42f), cornerRadius = r)
                drawRoundRect(Brush.verticalGradient(0f to shadow.copy(alpha = 0.45f), 0.35f to Color.Transparent), cornerRadius = r)
                drawRoundRect(Brush.verticalGradient(0.7f to Color.Transparent, 1f to edge.copy(alpha = 0.22f)), cornerRadius = r)
                }
                if (fill.value > 0f) {
                    drawRoundRect(warm.copy(alpha = 0.45f), size = Size(size.width * fill.value, size.height), cornerRadius = r)
                }
            }
            .semantics {
                contentDescription = label
                customActions = listOf(CustomAccessibilityAction(label) { onTrigger(); true })
            }
            .pointerInput(onTrigger) {
                awaitEachGesture {
                    awaitFirstDown()
                    waitForUpOrCancellation() ?: return@awaitEachGesture
                    armed = true
                    val second = withTimeoutOrNull(DOUBLE_TAP_MS) { awaitFirstDown(requireUnconsumed = false) }
                    if (second == null) { armed = false; return@awaitEachGesture }
                    holding = true
                    val released = withTimeoutOrNull(HOLD_MS.toLong()) { waitForUpOrCancellation(); true }
                    holding = false
                    armed = false
                    if (released == null) onTrigger()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(when {
                holding -> R.string.guard_emergency_holding
                armed -> R.string.guard_emergency_armed
                else -> R.string.guard_emergency
            }),
            style = MaterialTheme.typography.labelLarge,
            color = if (armed || holding) CahangirColors.TextPrimary else CahangirColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
        )
    }
}

private class BlockText(val eyebrow: String, val headline: String, val body: String, val fraction: Float)

/**
 * Why an app does not open: a locked Focus session or its daily limit, in the popup language. "Back" is the lit key
 * (the safe answer); the emergency exit opens the app for a short while, then Focus and the limit are back by themselves.
 */
@Composable
fun GuardBlockPopup(
    block: GuardBus.Block?,
    entryOf: (String) -> AppEntry?,
    passMinutes: Int,
    focusFraction: Float,
    onBack: () -> Unit,
    onEmergency: () -> Unit,
) {
    var last by remember { mutableStateOf(block) }
    if (block != null) last = block
    val title = stringResource(R.string.guard_block_title)
    GlassPopup(block != null, title, onBack, "guard-block", "guard-block-scrim") { accent, companion ->
        val b = last
        if (b != null) {
            val app = entryOf(b.pkg)
            val name = app?.label ?: b.pkg
            val t = when (val v = b.verdict) {
                is GuardRules.Verdict.Focus -> BlockText(
                    stringResource(R.string.guard_block_focus_eyebrow),
                    stringResource(R.string.pause_left, durationText(v.minutesLeft.coerceAtLeast(1))),
                    stringResource(R.string.guard_block_focus_body, name),
                    focusFraction,
                )
                is GuardRules.Verdict.Limit -> BlockText(
                    stringResource(R.string.guard_block_limit_eyebrow),
                    stringResource(R.string.guard_block_limit_title, durationText(v.limitMinutes)),
                    stringResource(R.string.guard_block_limit_body, name),
                    1f,
                )
                GuardRules.Verdict.Allow -> BlockText("", name, "", 0f)
            }
            TimeRing(t.fraction) {
                if (app != null) AppIcon(app, 56.dp)
                else Icon(CahangirIcons.Lock, null, tint = CahangirColors.Accent, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(Spacing.l))
            Text(t.eyebrow.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.xs))
            Text(t.headline, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(Spacing.s))
            Text(t.body, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.xl))
            LitKey(stringResource(R.string.guard_block_back), onBack, accent, companion, icon = CahangirIcons.Lock)
            Spacer(Modifier.height(Spacing.l))
            EmergencyExit(onEmergency)
            Spacer(Modifier.height(Spacing.s))
            Text(stringResource(R.string.guard_emergency_note, passMinutes), style = MaterialTheme.typography.bodySmall,
                color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
        }
    }
}

/** The daily limit for one app, in the popup language: today's use in the ring, the choices as keys. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LimitPopup(
    entry: AppEntry?,
    currentMinutes: Int,
    usedMinutes: Int,
    nextMinutes: Int?,
    usageAccess: Boolean,
    onSet: (Int) -> Unit,
    onClose: () -> Unit,
) {
    var last by remember { mutableStateOf(entry) }
    if (entry != null) last = entry
    val title = stringResource(R.string.guard_limit_title, last?.label.orEmpty())
    GlassPopup(entry != null, title, onClose, "guard-limit", "guard-limit-scrim") { accent, companion ->
        val app = last
        if (app != null) {
            TimeRing(if (currentMinutes > 0) usedMinutes.toFloat() / currentMinutes else 0f, side = 104.dp) { AppIcon(app, 48.dp) }
            Spacer(Modifier.height(Spacing.l))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.xs))
            Text(
                if (currentMinutes > 0) stringResource(R.string.guard_limit_status, durationText(currentMinutes), durationText(usedMinutes))
                else stringResource(R.string.guard_limit_used_only, durationText(usedMinutes)),
                style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Spacing.l))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Keycap(stringResource(R.string.guard_limit_off), { onSet(0) }, selected = currentMinutes == 0)
                GuardRules.limitChoices.forEach { m -> Keycap(durationText(m), { onSet(m) }, selected = currentMinutes == m) }
            }
            Spacer(Modifier.height(Spacing.m))
            Text(stringResource(R.string.guard_limit_rule), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
            if (nextMinutes != null) {
                Spacer(Modifier.height(Spacing.xs))
                Text(if (nextMinutes == 0) stringResource(R.string.guard_limit_tomorrow_off) else stringResource(R.string.guard_limit_tomorrow, durationText(nextMinutes)),
                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
            }
            if (!usageAccess) {
                Spacer(Modifier.height(Spacing.s))
                Text(stringResource(R.string.guard_usage_subtitle), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.close), onClose, accent, companion, icon = null)
        }
    }
}

/** Pick a chat or group that may still notify during a locked session: the app's chats, or one typed by name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatPopup(
    visible: Boolean,
    apps: List<AppEntry>,
    loadChats: () -> List<GuardRules.AllowedChat>,
    onAdd: (GuardRules.AllowedChat) -> Unit,
    onClose: () -> Unit,
) {
    val title = stringResource(R.string.guard_chat_add)
    GlassPopup(visible, title, onClose, "guard-chats", "guard-chats-scrim") { accent, companion ->
        val candidates by produceState(emptyList<GuardRules.AllowedChat>(), visible) {
            if (visible) value = withContext(Dispatchers.IO) { runCatching { loadChats() }.getOrDefault(emptyList()) }
        }
        var name by remember(visible) { mutableStateOf("") }
        var app by remember(visible, apps) { mutableStateOf(apps.firstOrNull { it.key.packageName == "com.whatsapp" } ?: apps.firstOrNull()) }
        TimeRing(0f, side = 88.dp) { Icon(CahangirIcons.Chat, null, tint = CahangirColors.Accent, modifier = Modifier.size(32.dp)) }
        Spacer(Modifier.height(Spacing.l))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(R.string.guard_chat_intro), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.l))
        if (apps.isEmpty()) {
            Text(stringResource(R.string.guard_chat_no_apps), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.close), onClose, accent, companion, icon = null)
        } else {
            if (candidates.isNotEmpty()) {
                Text(stringResource(R.string.guard_chat_from_apps).uppercase(), style = CahangirType.eyebrow, color = CahangirColors.TextMuted)
                Spacer(Modifier.height(Spacing.s))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    candidates.take(12).forEach { c ->
                        Keycap(c.title + " · " + (apps.firstOrNull { it.key.packageName == c.pkg }?.label ?: c.pkg), { onAdd(c); onClose() },
                            Modifier.fillMaxWidth(), icon = CahangirIcons.Chat, fill = true)
                    }
                }
                Spacer(Modifier.height(Spacing.l))
            }
            Text(stringResource(R.string.guard_chat_by_name), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.s))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                apps.forEach { a -> Keycap(a.label, { app = a }, selected = app == a) }
            }
            Spacer(Modifier.height(Spacing.s))
            CahangirTextField(name, { name = it }, stringResource(R.string.guard_chat_name_hint), leadingIcon = CahangirIcons.Chat)
            Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.guard_chat_add_named), {
                val a = app
                if (a != null && name.isNotBlank()) { onAdd(GuardRules.AllowedChat(a.key.packageName, "", name.trim().take(80))); onClose() }
            }, accent, companion, icon = CahangirIcons.Plus)
            Spacer(Modifier.height(Spacing.s))
            Keycap(stringResource(R.string.cancel), onClose, Modifier.fillMaxWidth(), fill = true)
        }
    }
}

/** A panel raised a little out of a page's glass (rows on the Focus page). */
@Composable
fun RaisedPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(modifier.fillMaxWidth().glass(shape, opacity = 1.1f, level = GlassLevel.Raised).clip(shape).padding(Spacing.m)) { content() }
}
