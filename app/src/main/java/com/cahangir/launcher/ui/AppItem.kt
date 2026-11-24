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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.graphics.Color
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
import com.cahangir.launcher.core.model.AppKey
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
    val addToPanel: (AppEntry) -> Unit,
    val removeFromPanel: (AppEntry) -> Unit,
    val toggleHidden: (AppEntry) -> Unit,
    /** Asks for a name, then creates a folder holding this app. */
    val createFolder: (AppEntry) -> Unit,
    /** Lets the user pick an existing folder (or a new one) for this app. */
    val chooseFolder: (AppEntry) -> Unit,
    val removeFromFolder: (AppEntry) -> Unit,
    /** Opens All apps in arrange mode. */
    val arrange: () -> Unit,
    val toggleDistracting: (AppEntry) -> Unit,
    val openInfo: (AppEntry) -> Unit,
)

/** Where an app currently is, so its long-press menu offers the right actions. */
@Immutable
data class AppMembership(
    val dock: Set<AppKey> = emptySet(),
    val panel: Set<AppKey> = emptySet(),
    val hidden: Set<AppKey> = emptySet(),
    val distracting: Set<String> = emptySet(),
    /** App → name of the folder it is in. */
    val folderOf: Map<AppKey, String> = emptyMap(),
    val hasFolders: Boolean = false,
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
        // Missing or still-loading icon: a quiet placeholder of the same size (no layout jump).
        Box(modifier.size(size).clip(RoundedCornerShape(size / 3)).background(CahangirColors.SurfaceMuted.copy(alpha = 0.5f)))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppItem(
    entry: AppEntry,
    iconSize: Dp,
    showLabel: Boolean,
    membership: AppMembership,
    actions: AppActions,
    modifier: Modifier = Modifier,
    /** False while the Home Editor is open: no launching, no menus. */
    enabled: Boolean = true,
    labelSize: TextUnit = TextUnit.Unspecified,
    /** Labels drawn on the wallpaper get a soft shadow; labels on opaque surfaces don't need it. */
    onWallpaper: Boolean = true,
    labelColor: Color = CahangirColors.WallpaperText,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(Radii.small))
                .combinedClickable(
                    enabled = enabled,
                    onClickLabel = stringResource(R.string.action_open),
                    onLongClickLabel = stringResource(R.string.action_more),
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
                val style = MaterialTheme.typography.labelSmall
                Text(
                    entry.label,
                    style = if (onWallpaper) style.onWallpaper else style,
                    fontSize = labelSize,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        AppMenu(entry, membership, actions, menuOpen) { menuOpen = false }
    }
}

@Composable
private fun AppMenu(entry: AppEntry, m: AppMembership, actions: AppActions, open: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss, containerColor = CahangirColors.SurfaceRaised) {
        @Composable
        fun item(text: Int, action: (AppEntry) -> Unit) = DropdownMenuItem(
            text = { Text(stringResource(text), color = CahangirColors.TextPrimary) },
            onClick = { onDismiss(); action(entry) },
        )
        val inPanel = entry.key in m.panel
        val inDock = entry.key in m.dock
        item(if (inPanel) R.string.action_remove_from_panel else R.string.action_add_to_panel, if (inPanel) actions.removeFromPanel else actions.addToPanel)
        item(if (inDock) R.string.action_remove_from_dock else R.string.action_add_to_dock, if (inDock) actions.removeFromDock else actions.addToDock)
        if (entry.key in m.folderOf) {
            item(R.string.action_remove_from_folder, actions.removeFromFolder)
        } else {
            item(R.string.action_create_folder, actions.createFolder)
            if (m.hasFolders) item(R.string.action_add_to_folder, actions.chooseFolder)
        }
        item(R.string.action_arrange) { actions.arrange() }
        item(if (entry.key in m.hidden) R.string.action_unhide else R.string.action_hide, actions.toggleHidden)
        item(
            if (entry.key.packageName in m.distracting) R.string.action_unmark_distracting else R.string.action_mark_distracting,
            actions.toggleDistracting,
        )
        item(R.string.action_app_info, actions.openInfo)
    }
}
