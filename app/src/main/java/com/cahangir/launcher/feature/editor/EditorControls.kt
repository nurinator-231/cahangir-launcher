package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing

/** Applies an edit to the editor draft. Edits sharing a non-null key coalesce into one undo step. */
typealias ConfigEdit = (coalesceKey: String?, transform: (LauncherConfig) -> LauncherConfig) -> Unit

/** Curated swatches: restrained blues, neutrals and a few soft accents. */
val SwatchColors: List<Long> = listOf(
    0xFF9CC3F0, 0xFF7FC4E8, 0xFF6F93BD, 0xFF2F5E93, 0xFFBFD8F5,
    0xFFF5F7FA, 0xFFB7C1CE, 0xFF7F8B9B, 0xFFA9B8CC, 0xFF101826,
    0xFFE6C79C, 0xFFA8D5BA, 0xFFE6A3A3, 0xFFC5B3E6,
)

@Composable
fun EditorGroup(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = Spacing.l)) {
        SectionLabel(title)
        GlassCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) { content() }
        }
    }
}

@Composable
fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
    steps: Int = 0,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextSecondary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.semantics { contentDescription = label; stateDescription = valueText },
            colors = SliderDefaults.colors(
                thumbColor = CahangirColors.Accent,
                activeTrackColor = CahangirColors.Accent,
                inactiveTrackColor = CahangirColors.SurfaceMuted,
                activeTickColor = CahangirColors.OnAccent.copy(alpha = 0.4f),
                inactiveTickColor = CahangirColors.TextMuted.copy(alpha = 0.4f),
            ),
        )
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, description: String? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
            if (description != null) Text(description, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = null, // the whole row is the toggle target
            colors = SwitchDefaults.colors(
                checkedTrackColor = CahangirColors.Accent,
                checkedThumbColor = CahangirColors.OnAccent,
                uncheckedTrackColor = CahangirColors.SurfaceMuted,
                uncheckedThumbColor = CahangirColors.TextSecondary,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun <T> ChoiceRow(label: String?, options: List<T>, selected: T, optionLabel: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        if (label != null) Text(label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            options.forEach { option ->
                val isSelected = option == selected
                Box(
                    Modifier
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) CahangirColors.AccentContainer else CahangirColors.SurfaceMuted)
                        .then(if (isSelected) Modifier.border(1.dp, CahangirColors.Accent, CircleShape) else Modifier)
                        .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(option) }
                        .padding(horizontal = Spacing.l, vertical = Spacing.s),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        optionLabel(option),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) CahangirColors.Accent else CahangirColors.TextSecondary,
                    )
                }
            }
        }
    }
}

/** Color swatches; the first swatch means "theme default" (null). */
@Composable
fun ColorRow(label: String, selected: Long?, onSelect: (Long?) -> Unit, defaultColor: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Swatch(defaultColor, selected == null, stringResource(R.string.editor_color_default)) { onSelect(null) }
            SwatchColors.forEach { argb ->
                Swatch(Color(argb), selected == argb, stringResource(R.string.editor_color_swatch, String.format("#%06X", argb and 0xFFFFFF))) { onSelect(argb) }
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .border(if (selected) 2.dp else 1.dp, if (selected) CahangirColors.Accent else CahangirColors.Hairline, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(6.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun HintText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
}
