package com.cahangir.launcher.feature.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.ui.AppIcon

@Composable
fun FocusScreen(
    focus: FocusState,
    nowMillis: Long,
    apps: List<AppEntry>,
    onStart: (Int) -> Unit,
    onStop: () -> Unit,
    onToggleDistracting: (String) -> Unit,
    onBack: () -> Unit,
) {
    var minutes by rememberSaveable { mutableIntStateOf(25) }
    val active = focus.isActive(nowMillis)
    // One row per package: distraction marks apply to the whole app.
    val packages = remember(apps) { apps.distinctBy { it.key.packageName } }

    OverlaySurface {
        PanelHeader(stringResource(R.string.focus_title), onBack, stringResource(R.string.back))
        LazyColumn(
            modifier = Modifier.navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = Spacing.l, vertical = Spacing.s),
        ) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    if (active) {
                        Text(
                            stringResource(R.string.focus_minutes_left, focus.remainingMinutes(nowMillis)),
                            style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                        )
                        Spacer(Modifier.height(Spacing.m))
                        PillButton(stringResource(R.string.focus_stop), onStop, primary = false)
                    } else {
                        Text(stringResource(R.string.focus_choose_length), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                        Spacer(Modifier.height(Spacing.m))
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            FocusState.presetsMinutes.forEach { preset ->
                                val selected = preset == minutes
                                Box(
                                    Modifier.clip(CircleShape)
                                        .background(if (selected) CahangirColors.AccentContainer else CahangirColors.SurfaceMuted.copy(alpha = 0.5f))
                                        .clickable { minutes = preset }
                                        .padding(horizontal = Spacing.l, vertical = Spacing.m),
                                ) {
                                    Text(
                                        stringResource(R.string.focus_minutes_short, preset),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) CahangirColors.Accent else CahangirColors.TextSecondary,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(Spacing.l))
                        PillButton(stringResource(R.string.focus_start), { onStart(minutes) })
                    }
                }
                Spacer(Modifier.height(Spacing.m))
                Text(
                    stringResource(R.string.focus_limitation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CahangirColors.TextMuted,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
                Spacer(Modifier.height(Spacing.xl))
                SectionLabel(stringResource(R.string.focus_distracting_apps))
            }
            items(packages, key = { it.key.packageName }) { entry ->
                val checked = entry.key.packageName in focus.distractingPackages
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onToggleDistracting(entry.key.packageName) }
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(entry, 36.dp)
                    Spacer(Modifier.width(Spacing.m))
                    Column(Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                    }
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { onToggleDistracting(entry.key.packageName) },
                        colors = CheckboxDefaults.colors(checkedColor = CahangirColors.Accent, checkmarkColor = CahangirColors.OnAccent),
                    )
                }
            }
        }
    }
}
