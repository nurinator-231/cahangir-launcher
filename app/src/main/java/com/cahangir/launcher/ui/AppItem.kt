package com.cahangir.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.apps.IconCache
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.onWallpaper

val LocalIconCache = staticCompositionLocalOf<IconCache> { error("IconCache not provided") }

/** All per-app actions, passed down once instead of many separate lambdas. */
@Stable
class AppActions(
    val launch: (AppEntry) -> Unit,
    val addToDock: (AppEntry) -> Unit,
    val removeFromDock: (AppEntry) -> Unit,
    val toggleDistracting: (AppEntry) -> Unit,
    val openInfo: (AppEntry) -> Unit,
)

@Composable
fun AppIcon(entry: AppEntry, size: Dp, modifier: Modifier = Modifier) {
    val cache = LocalIconCache.current
    val bitmap: ImageBitmap? by produceState(cache.cached(entry.key), entry.key) {
        if (value == null) value = cache.load(entry)
    }
    val icon = bitmap
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = modifier.size(size), filterQuality = FilterQuality.Medium)
    } else {
        Box(modifier.size(size).clip(RoundedCornerShape(size / 3)).background(CahangirColors.SurfaceMuted.copy(alpha = 0.5f)))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppItem(
    entry: AppEntry,
    iconSize: Dp,
    showLabel: Boolean,
    inDock: Boolean,
    distracting: Boolean,
    actions: AppActions,
    modifier: Modifier = Modifier,
    /** False while the Home Editor is open: no launching, no menus. */
    enabled: Boolean = true,
    labelSize: TextUnit = TextUnit.Unspecified,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Box(modifier) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(Radii.small))
                .combinedClickable(
                    enabled = enabled,
                    onClick = { actions.launch(entry) },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                )
                .then(if (showLabel) Modifier else Modifier.semantics { contentDescription = entry.label })
                .padding(horizontal = Spacing.xs, vertical = Spacing.s),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(entry, iconSize)
            if (showLabel) {
                Spacer(Modifier.height(6.dp))
                Text(
                    entry.label,
                    style = MaterialTheme.typography.labelSmall.onWallpaper,
                    fontSize = labelSize,
                    color = CahangirColors.WallpaperText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (inDock) R.string.action_remove_from_dock else R.string.action_add_to_dock)) },
                onClick = {
                    menuOpen = false
                    if (inDock) actions.removeFromDock(entry) else actions.addToDock(entry)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (distracting) R.string.action_unmark_distracting else R.string.action_mark_distracting)) },
                onClick = {
                    menuOpen = false
                    actions.toggleDistracting(entry)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_app_info)) },
                onClick = {
                    menuOpen = false
                    actions.openInfo(entry)
                },
            )
        }
    }
}
