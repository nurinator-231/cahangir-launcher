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
import kotlinx.coroutines.delay

/** Display data for a menu entry. */
private data class EntryUi(val icon: ImageVector, @StringRes val title: Int, @StringRes val subtitle: Int, @StringRes val info: Int)

private fun CahangirEntry.ui(): EntryUi = when (this) {
    CahangirEntry.FLIGHT_MODE -> EntryUi(CahangirIcons.Plane, R.string.cahangir_flight, R.string.cahangir_flight_sub, R.string.cahangir_flight_info)
    CahangirEntry.AI_ASSISTANT -> EntryUi(CahangirIcons.Sparkle, R.string.cahangir_ai, R.string.cahangir_ai_sub, R.string.cahangir_ai_sub)
    CahangirEntry.MEMORY -> EntryUi(CahangirIcons.Memory, R.string.cahangir_memory, R.string.cahangir_memory_sub, R.string.cahangir_memory_sub)
    CahangirEntry.TASKS_REMINDERS -> EntryUi(CahangirIcons.Checklist, R.string.cahangir_tasks, R.string.cahangir_tasks_sub, R.string.cahangir_tasks_sub)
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

/**
 * The Cahangir menu (C logo of the assistant capsule): quick Chat and Voice actions, then the
 * seven sections. Sections without a screen in this launcher open an honest explanation page.
 */
@Composable
fun CahangirMenuSheet(connected: Boolean, onDestination: (CahangirDestination) -> Unit, onClose: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(topStart = Radii.sheet, topEnd = Radii.sheet)
        Column(
            Modifier
                .fillMaxWidth()
                .glass(shape, level = GlassLevel.Solid)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {} // keep taps inside
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.l, end = Spacing.l, top = Spacing.m, bottom = Spacing.l),
        ) {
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
            // Quick actions: the same two functions as the capsule's label and microphone.
            Row(Modifier.staggeredEntrance(0), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                QuickAction(CahangirIcons.Chat, stringResource(R.string.cahangir_quick_chat), Modifier.weight(1f)) { onDestination(CahangirMenu.quickChat) }
                QuickAction(CahangirIcons.Mic, stringResource(R.string.cahangir_quick_voice), Modifier.weight(1f)) { onDestination(CahangirMenu.quickVoice) }
            }
            Spacer(Modifier.height(Spacing.m))
            CahangirMenu.entries.forEachIndexed { i, entry ->
                val ui = entry.ui()
                val availability = CahangirMenu.availability(entry, connected)
                MenuRow(
                    icon = ui.icon,
                    title = stringResource(ui.title),
                    subtitle = stringResource(ui.subtitle),
                    status = availability.label()?.let { stringResource(it) },
                    onClick = { onDestination(CahangirMenu.destination(entry)) },
                    modifier = Modifier.staggeredEntrance(i + 1),
                )
                Spacer(Modifier.height(Spacing.s))
            }
        }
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
