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
import androidx.compose.foundation.gestures.draggable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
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
import com.cahangir.launcher.core.config.DockRowMode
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.DisposableEffect
import com.cahangir.launcher.core.config.IconZone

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
    /** The day mode chip, beside the header (or at the top of the card without one). */
    modeChip: (@Composable () -> Unit)? = null,
) {
    // Hold an icon and move it to reorder (or drag it into the dock). Only on the live home screen.
    val iconDrag = LocalHomeIconDrag.current?.takeIf { enabled }
    val dropTarget = iconDrag?.target()
    Column(modifier.fillMaxWidth()) {
        if (config.showHeader) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    SectionHeader(
                        stringResource(R.string.panel_title),
                        action = stringResource(R.string.panel_edit).takeIf { onEdit != null },
                        onAction = onEdit,
                        onWallpaper = true,
                    )
                }
                if (modeChip != null) { Spacer(Modifier.width(Spacing.s)); modeChip() }
            }
            Spacer(Modifier.height(Spacing.xs))
        } else if (modeChip != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { modeChip() }
            Spacer(Modifier.height(Spacing.xs))
        }
        GlassCard(
            modifier = surfaceModifier.fillMaxWidth()
                .then(if (iconDrag != null) Modifier.onGloballyPositioned { iconDrag.zones[IconZone.PANEL] = it.boundsInWindow() } else Modifier)
                .then(if (dropTarget?.first == IconZone.PANEL && iconDrag?.dragged?.first == IconZone.DOCK) Modifier.border(1.5.dp, CahangirColors.Accent.copy(alpha = 0.7f), RoundedCornerShape(config.cornerRadiusDp.dp)) else Modifier),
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
                                        modifier = Modifier.dragSlot(iconDrag, IconZone.PANEL, entry, dropTarget),
                                        drag = iconDrag?.dragFor(IconZone.PANEL, entry, config.iconSizeDp.dp),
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
 * The All apps tile: drawn and touched like an app icon (a raised glass key the size of the icons, its name under it),
 * so it is as big as its neighbours and no bigger; it expands into the full Applications screen.
 */
@Composable
fun AllAppsTile(onClick: () -> Unit, enabled: Boolean, iconSize: Dp, showLabel: Boolean, labelSizeSp: Float) {
    val shape = RoundedCornerShape(iconSize * 0.3f)
    val label = stringResource(R.string.open_app_drawer)
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier
            .clip(RoundedCornerShape(Radii.small))
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label }
            .padding(horizontal = Spacing.xs, vertical = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(iconSize).pressDepth(interaction).glass(shape, level = GlassLevel.Raised).clip(shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(CahangirIcons.Expand, null, tint = CahangirColors.Accent, modifier = Modifier.size(iconSize * 0.42f))
        }
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = labelSizeSp.sp,
                color = CahangirColors.TextSecondary,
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
    suggestion: AppEntry? = null,
    /** Today's recently opened apps behind the "›" key (null = no key). */
    recent: RecentStrip? = null,
    recentState: RecentStripState? = null,
) {
    val strip = recentState?.takeIf { recent != null && enabled && dock.recentStrip }
    val labelWidth = if (dock.showLabels) 64f else 0f
    val cellDp = maxOf(dock.iconSizeDp + 8f, labelWidth) + dock.itemSpacingDp
    val iconDrag = LocalHomeIconDrag.current?.takeIf { enabled }
    val dropTarget = iconDrag?.target()
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      // A swipe to the right on the dock pulls the recent apps out too (as from its key); taps on the dock's icons stay theirs.
      val stripScope = androidx.compose.runtime.rememberCoroutineScope()
      val dockPull = androidx.compose.foundation.gestures.rememberDraggableState { dx -> strip?.dragBy(dx, stripScope) }
      Box(Modifier.fillMaxWidth(dock.widthFraction).then(
          if (strip != null && recent != null && enabled) Modifier.draggable(dockPull, androidx.compose.foundation.gestures.Orientation.Horizontal,
              onDragStopped = { strip.settle() }) else Modifier,
      )) {
        GlassCard(
            modifier = Modifier.fillMaxWidth()
                .then(if (iconDrag != null) Modifier.onGloballyPositioned { iconDrag.zones[IconZone.DOCK] = it.boundsInWindow() } else Modifier)
                .then(if (dropTarget?.first == IconZone.DOCK && iconDrag?.dragged?.first == IconZone.PANEL) Modifier.border(1.5.dp, CahangirColors.Accent.copy(alpha = 0.7f), RoundedCornerShape(Radii.scaled(dock.cornerRadiusDp.dp, 1f))) else Modifier),
            shape = RoundedCornerShape(Radii.scaled(dock.cornerRadiusDp.dp, 1f)),
            contentPadding = PaddingValues(horizontal = Spacing.s, vertical = dock.verticalPaddingDp.dp),
            style = dock.background,
            opacity = dock.backgroundOpacity,
            elevation = dock.elevationDp.dp,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer {
                // The strip rolls over the dock: the dock's own icons fade as it covers them.
                alpha = if (strip == null) 1f else (1f - strip.reveal.value / (size.width * 0.6f).coerceAtLeast(1f)).coerceIn(0f, 1f)
            }) {
            if (strip != null) RecentKey(open = strip.open, onClick = { if (!strip.open) recent?.onOpen(); strip.open = !strip.open })
            BoxWithConstraints(Modifier.weight(1f)) {
                val smart = suggestion?.takeIf { s -> enabled && apps.none { it.key == s.key } }
                val itemCount = apps.size + (if (smart != null) 1 else 0) + if (dock.showAllAppsButton) 1 else 0
                // Automatic and One row: always one row, icons shrink to fit (One UI). Two rows keeps the old split.
                val oneRow = dock.rowMode != DockRowMode.TWO_ROWS
                val iconDp = if (oneRow) DockRows.oneRowIconDp(itemCount, maxWidth.value, dock.iconSizeDp, 8f + if (dock.align == DockAlign.SPREAD) 0f else dock.itemSpacingDp) else dock.iconSizeDp
                val cellLabel = if (oneRow && dock.showLabels) minOf(labelWidth, (maxWidth.value / itemCount.coerceAtLeast(1)) - 2f) else labelWidth
                val rows = if (oneRow) listOf(0 until itemCount) else DockRows.layout(itemCount, maxWidth.value, cellDp, dock.rowMode)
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
                            range.forEach { index -> key(apps.getOrNull(index)?.key ?: (if (index == apps.size && smart != null) SMART_SLOT_KEY else ALL_APPS_TILE_KEY)) {
                                if (index < apps.size) {
                                    val entry = apps[index]
                                    AppItem(
                                        entry = entry,
                                        iconSize = iconDp.dp,
                                        showLabel = dock.showLabels,
                                        membership = membership,
                                        actions = actions,
                                        enabled = enabled,
                                        labelSize = dock.labelSizeSp.sp,
                                        modifier = (if (dock.showLabels) Modifier.width(cellLabel.dp) else Modifier)
                                            .dragSlot(iconDrag, IconZone.DOCK, entry, dropTarget)
                                            .then(if (iconDrag != null) Modifier.claimsPress(iconDrag.claim) else Modifier),
                                        drag = iconDrag?.dragFor(IconZone.DOCK, entry, iconDp.dp),
                                    )
                                } else if (index == apps.size && smart != null) {
                                    SmartSlotItem(smart, dock, iconDp, cellLabel, membership, actions)
                                } else {
                                    Box(Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s)) {
                                        AllAppsButton(onOpenAll, enabled, iconDp.dp)
                                    }
                                }
                            } }
                        }
                    }
                }
            }
            }
        }
        if (strip != null && recent != null) RecentStripLayer(strip, recent, dock, membership, actions)
      }
    }
}

private const val SMART_SLOT_KEY = "smart-slot"

/** The smart dock spot: a normal app (tap, long-press menu with Add to dock), marked by a small dot under it. */
@Composable
private fun SmartSlotItem(entry: AppEntry, dock: DockConfig, iconDp: Float, labelWidth: Float, membership: AppMembership, actions: AppActions) {
    Box(contentAlignment = Alignment.BottomCenter) {
        AppItem(
            entry = entry,
            iconSize = iconDp.dp,
            showLabel = dock.showLabels,
            membership = membership,
            actions = actions,
            enabled = true,
            labelSize = dock.labelSizeSp.sp,
            modifier = if (dock.showLabels) Modifier.width(labelWidth.dp) else Modifier,
        )
        Box(Modifier.size(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(CahangirColors.Accent.copy(alpha = 0.8f)))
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

/**
 * An icon's slot while home drag-and-drop is on: registers its bounds, fades the icon that is being dragged, and
 * outlines the icon the dragged one would take the place of.
 */
@Composable
internal fun Modifier.dragSlot(drag: HomeIconDrag?, zone: IconZone, entry: AppEntry, target: Pair<IconZone, com.cahangir.launcher.core.model.AppKey?>?): Modifier {
    if (drag == null) return this
    DisposableEffect(drag, zone, entry.key) { onDispose { drag.bounds.remove(zone to entry.key) } }
    val lifted = drag.dragged?.let { it.first == zone && it.second.key == entry.key } == true
    val isTarget = target?.first == zone && target.second == entry.key
    val shape = RoundedCornerShape(Radii.small)
    return this
        .onGloballyPositioned { drag.bounds[zone to entry.key] = it.boundsInWindow() }
        .graphicsLayer { alpha = if (lifted) 0.25f else 1f }
        .then(if (isTarget) Modifier.border(1.5.dp, CahangirColors.Accent.copy(alpha = 0.75f), shape) else Modifier)
}

/** Composition key of the All apps tile/button, distinct from every app key. */
private const val ALL_APPS_TILE_KEY = "__all_apps_tile__"
