package com.cahangir.launcher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.DayMode
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.designsystem.pressDepth

/** The day mode as home shows it: [mode] null = the usual panel; [manual] = chosen by hand on the chip. */
@Immutable
data class DayModeUi(val mode: DayMode?, val manual: Boolean, val showChip: Boolean) {
    /** The chip shows while a mode is on (or one was chosen by hand), so a plain day keeps a plain panel. */
    val chipVisible: Boolean get() = showChip && (mode != null || manual)
}

@Composable
fun dayModeLabel(mode: DayMode?): String = stringResource(
    when (mode) {
        DayMode.CLASS -> R.string.mode_class
        DayMode.FOCUS -> R.string.mode_focus
        DayMode.EVENING -> R.string.mode_evening
        null -> R.string.mode_normal
    },
)

fun dayModeIcon(mode: DayMode?): ImageVector = when (mode) {
    DayMode.CLASS -> CahangirIcons.Calendar
    DayMode.FOCUS -> CahangirIcons.Target
    DayMode.EVENING -> CahangirIcons.Eye
    null -> CahangirIcons.Apps
}

@Composable
fun dayModeTint(mode: DayMode?): Color = when (mode) {
    DayMode.FOCUS -> CahangirColors.Accent
    DayMode.CLASS -> CahangirColors.TextPrimary
    DayMode.EVENING -> Color(0xFFFFC48A) // warm, like the evening dim
    null -> CahangirColors.TextSecondary
}

/**
 * The small raised pill on the Apps panel: which day mode is on. A tap opens the choice: follow the plan (Auto),
 * Normal, Class, Focus or Evening for the rest of today, or the mode settings.
 */
@Composable
fun DayModeChip(
    ui: DayModeUi,
    enabled: Boolean,
    onChoose: (mode: DayMode?, auto: Boolean) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val label = dayModeLabel(ui.mode)
    val description = stringResource(R.string.mode_chip_description, label)
    Box(modifier) {
        Row(
            Modifier
                .heightIn(min = 28.dp)
                .pressDepth(interaction)
                .glass(shape, level = GlassLevel.Raised)
                .clip(shape)
                .clickable(interactionSource = interaction, indication = ripple(), enabled = enabled, role = Role.Button) { open = true }
                .semantics { contentDescription = description }
                .padding(horizontal = Spacing.s + 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dayModeTint(ui.mode)))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = CahangirColors.TextPrimary, maxLines = 1)
            if (ui.manual) {
                Spacer(Modifier.width(4.dp))
                Icon(CahangirIcons.Pin, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(12.dp))
            }
            Spacer(Modifier.width(2.dp))
            Icon(CahangirIcons.ChevronDown, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(14.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(Radii.card), containerColor = CahangirColors.SurfaceRaised) {
            ModeMenuItem(stringResource(R.string.mode_auto), CahangirIcons.Sparkle, selected = !ui.manual) { open = false; onChoose(null, true) }
            HorizontalDivider(color = CahangirColors.Hairline)
            listOf<DayMode?>(null, DayMode.CLASS, DayMode.FOCUS, DayMode.EVENING).forEach { m ->
                ModeMenuItem(dayModeLabel(m), dayModeIcon(m), selected = ui.manual && ui.mode == m) { open = false; onChoose(m, false) }
            }
            HorizontalDivider(color = CahangirColors.Hairline)
            ModeMenuItem(stringResource(R.string.mode_settings), CahangirIcons.Tune, selected = false) { open = false; onSettings() }
        }
    }
}

@Composable
private fun ModeMenuItem(text: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = if (selected) CahangirColors.Accent else CahangirColors.TextPrimary, fontWeight = if (selected) FontWeight.SemiBold else null) },
        leadingIcon = { Icon(icon, null, tint = if (selected) CahangirColors.Accent else CahangirColors.TextSecondary, modifier = Modifier.size(18.dp)) },
        onClick = onClick,
    )
}

/** "Start" on a plan block: a compact accent pill with a play mark, raised like every button on home. */
@Composable
fun StartBlockPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    val label = stringResource(R.string.start_block)
    Row(
        modifier
            .heightIn(min = 32.dp)
            .pressDepth(interaction)
            .glass(shape, level = GlassLevel.Raised)
            .clip(shape)
            .background(CahangirColors.Accent.copy(alpha = 0.18f))
            .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = Spacing.m, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CahangirIcons.Play, null, tint = CahangirColors.Accent, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = CahangirColors.Accent, maxLines = 1)
    }
}
