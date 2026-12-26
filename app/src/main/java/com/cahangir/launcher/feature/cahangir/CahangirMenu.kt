package com.cahangir.launcher.feature.cahangir

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.model.CahangirDestination
import com.cahangir.launcher.core.model.CahangirEntry
import com.cahangir.launcher.core.model.CahangirMenu
import com.cahangir.launcher.core.model.EntryAvailability
import com.cahangir.launcher.designsystem.sheetGlass
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconTile
import com.cahangir.launcher.designsystem.MenuRow
import com.cahangir.launcher.designsystem.Monogram
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Sizes
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.designsystem.pressDepth
import com.cahangir.launcher.designsystem.rememberSheetDrag
import com.cahangir.launcher.designsystem.sheetDrag
import kotlinx.coroutines.delay

/** Display data for a menu entry. */
private data class EntryUi(val icon: ImageVector, @StringRes val title: Int, @StringRes val subtitle: Int, @StringRes val info: Int)

private fun CahangirEntry.ui(): EntryUi = when (this) {
    CahangirEntry.CALENDAR -> EntryUi(CahangirIcons.Calendar, R.string.cahangir_calendar, R.string.cahangir_calendar_sub, R.string.cahangir_calendar_sub)
    CahangirEntry.FLIGHT_MODE -> EntryUi(CahangirIcons.Plane, R.string.cahangir_flight, R.string.cahangir_flight_sub, R.string.cahangir_flight_info)
    CahangirEntry.VOICE_WAKE -> EntryUi(CahangirIcons.Mic, R.string.wake_title, R.string.wake_menu_sub, R.string.wake_menu_sub)
    CahangirEntry.MEMORY -> EntryUi(CahangirIcons.Memory, R.string.cahangir_memory, R.string.cahangir_memory_sub, R.string.cahangir_memory_sub)
    CahangirEntry.DEVICES -> EntryUi(CahangirIcons.Devices, R.string.cahangir_devices, R.string.cahangir_devices_sub, R.string.cahangir_devices_sub)
    CahangirEntry.SYSTEM_STATUS -> EntryUi(CahangirIcons.Pulse, R.string.cahangir_status, R.string.cahangir_status_sub, R.string.cahangir_status_sub)
    CahangirEntry.SETTINGS -> EntryUi(CahangirIcons.Settings, R.string.settings_title, R.string.cahangir_settings_sub, R.string.cahangir_settings_sub)
}

@StringRes
private fun EntryAvailability.label(): Int? = when (this) {
    EntryAvailability.AVAILABLE -> null
    EntryAvailability.OFFLINE -> R.string.cahangir_status_offline
    EntryAvailability.NOT_AVAILABLE -> R.string.cahangir_status_unavailable
}

/** Fades and lifts a row in after [index] × 30 ms; one short, one-shot animation per row (draw phase only). */
@Composable
private fun Modifier.staggeredEntrance(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * STAGGER_MS)
        progress.animateTo(1f, tween(Motion.SHORT, easing = Motion.Emphasized))
    }
    val lift = with(LocalDensity.current) { 12.dp.toPx() }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * lift
    }
}

private const val STAGGER_MS = 30L

/** What the Calendar card shows about today; null fields are simply left out. */
data class CalendarGlance(val freeMinutes: Int? = null, val next: String? = null, val dayOff: Boolean = false)

/**
 * The Cahangir menu (C logo of the assistant capsule), a glass sheet that follows the finger:
 * Chat and Voice keys, then Calendar as the one large card (today, plan, tasks and reminders, timetable, alarms,
 * goals), then Flight Mode, Memory, Devices, System status and Settings. Pull it down (or flick) to close it; a pull
 * that stops short springs back. Every entry opens a working screen.
 */
@Composable
fun CahangirMenuSheet(
    connected: Boolean,
    glance: CalendarGlance?,
    onDestination: (CahangirDestination) -> Unit,
    onClose: () -> Unit,
) {
    val drag = rememberSheetDrag(onClose)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = drag.scrim }
                .background(Color.Black.copy(alpha = 0.38f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        )
        val shape = RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet)
        Column(
            Modifier
                .fillMaxWidth()
                .sheetDrag(drag)
                .sheetGlass(shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} // keep taps inside
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.l, end = Spacing.l, top = Spacing.s, bottom = Spacing.l),
        ) {
            // Grab handle: says "this moves", and is the easiest place to start the pull.
            Box(Modifier.fillMaxWidth().padding(bottom = Spacing.s), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(CahangirColors.TextMuted.copy(alpha = 0.6f)))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Monogram(stringResource(R.string.assistant_monogram), size = 40.dp)
                Spacer(Modifier.width(Spacing.m))
                Text(
                    stringResource(R.string.cahangir_menu_title), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconTile(CahangirIcons.Close, stringResource(R.string.close), onClose, size = 44.dp)
            }
            Spacer(Modifier.height(Spacing.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.staggeredEntrance(0)) {
                QuickAction(CahangirIcons.Chat, stringResource(R.string.cahangir_quick_chat), Modifier.weight(1f)) { onDestination(CahangirMenu.quickChat) }
                QuickAction(CahangirIcons.Mic, stringResource(R.string.cahangir_quick_voice), Modifier.weight(1f)) { onDestination(CahangirMenu.quickVoice) }
            }
            Spacer(Modifier.height(Spacing.m))
            CalendarCard(glance, Modifier.staggeredEntrance(1)) { onDestination(CahangirMenu.destination(CahangirMenu.featured)) }
            Spacer(Modifier.height(Spacing.m))
            CahangirMenu.rows.forEachIndexed { i, entry ->
                val ui = entry.ui()
                val availability = CahangirMenu.availability(entry, connected)
                MenuRow(
                    icon = ui.icon,
                    title = stringResource(ui.title),
                    subtitle = stringResource(ui.subtitle),
                    status = availability.label()?.let { stringResource(it) },
                    onClick = { onDestination(CahangirMenu.destination(entry)) },
                    modifier = Modifier.staggeredEntrance(i + 2),
                )
                Spacer(Modifier.height(Spacing.s))
            }
        }
    }
}

/**
 * Calendar, the menu's one large card: a raised glass slab with a faint accent light from the top-left corner,
 * today's free time as the one figure, and what comes next. Everything about time is behind it.
 */
@Composable
private fun CalendarCard(glance: CalendarGlance?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radii.card)
    val interaction = remember { MutableInteractionSource() }
    val accent = CahangirColors.Accent
    Column(
        modifier
            .fillMaxWidth()
            .pressDepth(interaction)
            .glass(shape, level = GlassLevel.Raised)
            .clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = if (CahangirColors.Flat) 0f else 0.18f), Color.Transparent), end = androidx.compose.ui.geometry.Offset(700f, 500f)))
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick, role = Role.Button)
            .padding(Spacing.l),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).glass(RoundedCornerShape(Radii.small), level = GlassLevel.Raised, shadow = false),
                contentAlignment = Alignment.Center,
            ) { Icon(CahangirIcons.Calendar, null, tint = accent, modifier = Modifier.size(26.dp)) }
            Spacer(Modifier.width(Spacing.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cahangir_calendar), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary)
                Text(stringResource(R.string.cahangir_calendar_sub), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary, maxLines = 2)
            }
            Icon(CahangirIcons.ChevronRight, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(Sizes.iconSmall))
        }
        val line = when {
            glance == null -> null
            glance.dayOff -> stringResource(R.string.workspace_no_waking)
            glance.freeMinutes != null && glance.freeMinutes > 0 -> stringResource(R.string.cahangir_calendar_free, glanceDuration(glance.freeMinutes))
            glance.freeMinutes != null -> stringResource(R.string.workspace_no_free)
            else -> null
        }
        if (line != null || glance?.next != null) Spacer(Modifier.height(Spacing.m))
        line?.let { Text(it, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary) }
        glance?.next?.let { Text(stringResource(R.string.cahangir_calendar_next, it), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 1) }
    }
}

@Composable
private fun glanceDuration(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> stringResource(R.string.duration_h_m, h, m)
        h > 0 -> stringResource(R.string.duration_h, h)
        else -> stringResource(R.string.duration_m, m)
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = Sizes.touch + 4.dp)
            .pressDepth(interaction)
            .glass(shape, level = GlassLevel.Raised, shadow = false)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick, role = Role.Button)
            .padding(horizontal = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(Sizes.icon))
        Spacer(Modifier.width(Spacing.s))
        Text(label, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1)
    }
}

/** Explanation page for a menu entry that has no screen yet. It shows nothing simulated. */
@Composable
fun CahangirInfoPage(entry: CahangirEntry, onBack: () -> Unit) {
    val ui = entry.ui()
    OverlaySurface {
        PanelHeader(stringResource(ui.title), onBack, stringResource(R.string.back))
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl, vertical = Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(64.dp).glass(RoundedCornerShape(Radii.small), level = GlassLevel.Raised),
                contentAlignment = Alignment.Center,
            ) { Icon(ui.icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.height(Spacing.l))
            StatusChip(stringResource(R.string.cahangir_status_unavailable))
            Spacer(Modifier.height(Spacing.m))
            Text(
                stringResource(R.string.cahangir_info_title, stringResource(ui.title)),
                style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(Spacing.s))
            Text(stringResource(ui.info), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.m))
            Text(stringResource(R.string.cahangir_info_note), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
        }
    }
}
