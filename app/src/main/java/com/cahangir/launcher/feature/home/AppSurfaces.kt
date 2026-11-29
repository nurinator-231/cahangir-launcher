package com.cahangir.launcher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.designsystem.pressDepth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.AppsPanelConfig
import com.cahangir.launcher.core.config.DockAlign
import com.cahangir.launcher.core.config.DockConfig
import com.cahangir.launcher.core.config.DockRows
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.SectionHeader
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.onWallpaper
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppItem
import com.cahangir.launcher.ui.AppMembership

/**
 * The Applications Panel: chosen apps in a grid that always ends with the All apps tile.
 * The tile is a real grid cell with the same size, spacing and hierarchy as the apps.
 * Used on home and, unchanged, as the editor's live preview.
 */
@Composable
fun AppsPanel(
    config: AppsPanelConfig,
    apps: List<AppEntry>,
    membership: AppMembership,
    actions: AppActions,
    enabled: Boolean,
    onOpenAll: () -> Unit,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        if (config.showHeader) {
            SectionHeader(
                stringResource(R.string.panel_title),
                action = stringResource(R.string.panel_edit).takeIf { onEdit != null },
                onAction = onEdit,
                onWallpaper = true,
            )
            Spacer(Modifier.height(Spacing.xs))
        }
        GlassCard(
            modifier = surfaceModifier.fillMaxWidth(),
            shape = RoundedCornerShape(config.cornerRadiusDp.dp),
            contentPadding = PaddingValues(horizontal = Spacing.s, vertical = Spacing.m),
            style = config.background,
            opacity = config.backgroundOpacity,
            elevation = config.elevationDp.dp,
        ) {
            val chosen = apps.take(config.appSlots)
            val cells: List<AppEntry?> = if (config.tileFirst) listOf(null) + chosen else chosen + null // null = the All apps tile
            Column(verticalArrangement = Arrangement.spacedBy(config.rowSpacingDp.dp)) {
                cells.chunked(config.columns).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
                        row.forEach { entry -> key(entry?.key ?: ALL_APPS_TILE_KEY) {
                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                                if (entry != null) {
                                    AppItem(
                                        entry = entry,
                                        iconSize = config.iconSizeDp.dp,
                                        showLabel = config.showLabels,
                                        membership = membership,
                                        actions = actions,
                                        enabled = enabled,
                                        labelSize = config.labelSizeSp.sp,
                                        onWallpaper = false,
                                        labelColor = CahangirColors.TextSecondary,
                                    )
                                } else {
                                    AllAppsTile(onOpenAll, enabled, config.iconSizeDp.dp, config.showLabels, config.labelSizeSp)
                                }
                            }
                        } }
                        repeat(config.columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            if (apps.isEmpty()) {
                Text(
                    stringResource(R.string.panel_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CahangirColors.TextMuted,
                    modifier = Modifier.padding(horizontal = Spacing.s, vertical = Spacing.s),
                )
            }
        }
    }
}

/**
 * The All apps tile: a raised, accent-tinted cell that expands into the full Applications screen.
 * It fills its grid cell's height so it lines up with the app icons and their labels.
 */
@Composable
fun AllAppsTile(onClick: () -> Unit, enabled: Boolean, iconSize: Dp, showLabel: Boolean, labelSizeSp: Float) {
    val shape = RoundedCornerShape(Radii.small + 4.dp)
    val label = stringResource(R.string.open_app_drawer)
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs)
            .fillMaxWidth()
            .fillMaxHeight()
            .heightIn(min = iconSize + Spacing.s)
            .pressDepth(interaction)
            .glass(shape, level = GlassLevel.Raised)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = ripple(), enabled = enabled, onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(CahangirIcons.Expand, null, tint = CahangirColors.Accent, modifier = Modifier.size(22.dp))
        if (showLabel) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = labelSizeSp.sp,
                color = CahangirColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Responsive dock. Icons keep their configured size; [DockRows] decides the rows from the
 * available width, the item count and the row mode (e.g. 7 apps → 4 + 3), never by shrinking icons.
 */
@Composable
fun Dock(
    dock: DockConfig,
    apps: List<AppEntry>,
    membership: AppMembership,
    actions: AppActions,
    enabled: Boolean,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val labelWidth = if (dock.showLabels) 64f else 0f
    val cellDp = maxOf(dock.iconSizeDp + 8f, labelWidth) + dock.itemSpacingDp
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(dock.widthFraction),
            shape = RoundedCornerShape(Radii.scaled(dock.cornerRadiusDp.dp, 1f)),
            contentPadding = PaddingValues(horizontal = Spacing.s, vertical = dock.verticalPaddingDp.dp),
            style = dock.background,
            opacity = dock.backgroundOpacity,
            elevation = dock.elevationDp.dp,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val itemCount = apps.size + if (dock.showAllAppsButton) 1 else 0
                val rows = DockRows.layout(itemCount, maxWidth.value, cellDp, dock.rowMode)
                val arrangement = when (dock.align) {
                    DockAlign.SPREAD -> Arrangement.SpaceEvenly
                    DockAlign.CENTER -> Arrangement.spacedBy(dock.itemSpacingDp.dp, Alignment.CenterHorizontally)
                    DockAlign.START -> Arrangement.spacedBy(dock.itemSpacingDp.dp, Alignment.Start)
                    DockAlign.END -> Arrangement.spacedBy(dock.itemSpacingDp.dp, Alignment.End)
                }
                Column(verticalArrangement = Arrangement.spacedBy(dock.rowSpacingDp.dp)) {
                    if (apps.isEmpty()) {
                        Text(
                            stringResource(R.string.dock_empty_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = CahangirColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
                        )
                    }
                    rows.forEach { range ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement, verticalAlignment = Alignment.CenterVertically) {
                            range.forEach { index -> key(apps.getOrNull(index)?.key ?: ALL_APPS_TILE_KEY) {
                                if (index < apps.size) {
                                    val entry = apps[index]
                                    AppItem(
                                        entry = entry,
                                        iconSize = dock.iconSizeDp.dp,
                                        showLabel = dock.showLabels,
                                        membership = membership,
                                        actions = actions,
                                        enabled = enabled,
                                        labelSize = dock.labelSizeSp.sp,
                                        modifier = if (dock.showLabels) Modifier.width(labelWidth.dp) else Modifier,
                                    )
                                } else {
                                    Box(Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s)) {
                                        AllAppsButton(onOpenAll, enabled, dock.iconSizeDp.dp)
                                    }
                                }
                            } }
                        }
                    }
                }
            }
        }
    }
}

/** Square All apps button (dock item and the fallback when no other All apps entry is visible). */
@Composable
fun AllAppsButton(onClick: () -> Unit, enabled: Boolean, size: Dp) {
    val shape = RoundedCornerShape(size * 0.3f)
    val label = stringResource(R.string.open_app_drawer)
    Box(
        Modifier.size(maxOf(size, 48.dp)).clip(shape)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).glass(shape, level = GlassLevel.Raised).clip(shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(CahangirIcons.Apps, null, tint = CahangirColors.Accent, modifier = Modifier.size(22.dp))
        }
    }
}

/** Standalone labelled All apps control, shown only when neither the panel tile nor the dock button is visible. */
@Composable
fun FallbackAllApps(onClick: () -> Unit, enabled: Boolean) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.heightIn(min = 48.dp).glass(RoundedCornerShape(Radii.small)).clip(RoundedCornerShape(Radii.small))
                .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
                .padding(horizontal = Spacing.l),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(CahangirIcons.Apps, null, tint = CahangirColors.Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Spacing.s))
            Text(stringResource(R.string.open_app_drawer), style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary)
        }
    }
}

/** Composition key of the All apps tile/button, distinct from every app key. */
private const val ALL_APPS_TILE_KEY = "__all_apps_tile__"
