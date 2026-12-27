package com.cahangir.launcher.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.feature.apps.MiniGrid

/** The installed apps of each All apps folder (id → apps), for folders placed on the Apps panel or the dock. */
val LocalHomeFolders = compositionLocalOf<Map<String, List<AppEntry>>> { emptyMap() }

/** A folder's face on home: its first four apps in a raised glass square, with one bead for all their notifications. */
@Composable
internal fun HomeFolderFace(apps: List<AppEntry>, size: Dp, door: FolderDoor? = null) {
    val badges = LocalAppBadges.current
    val total = apps.sumOf { badges.count(it.key.packageName) }
    BadgedContent(total, size) { Box(if (door != null) Modifier.folderDoor(door) else Modifier) { MiniGrid(apps, size) } }
}

/** Long-press menu of a folder on home: open it, rename it, take it off the panel / dock / desktop. */
@Composable
internal fun HomeFolderMenu(
    entry: AppEntry,
    m: AppMembership,
    actions: AppActions,
    open: Boolean,
    onOpenFolder: () -> Unit,
    onRename: () -> Unit,
    onDismiss: () -> Unit,
) {
    DropdownMenu(
        expanded = open,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Radii.card),
        containerColor = CahangirColors.SurfaceRaised,
        border = BorderStroke(0.5.dp, CahangirColors.Hairline),
        modifier = Modifier.widthIn(min = 220.dp, max = 300.dp),
    ) {
        Text(
            entry.label, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s).semantics { heading() },
        )
        HorizontalDivider(color = CahangirColors.Hairline)
        DropdownMenuItem(text = { Text(stringResource(R.string.folder_open), color = CahangirColors.TextPrimary) }, onClick = { onDismiss(); onOpenFolder() })
        DropdownMenuItem(text = { Text(stringResource(R.string.folder_rename), color = CahangirColors.TextPrimary) }, onClick = { onDismiss(); onRename() })
        if (entry.key in m.panel) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_remove_from_panel), color = CahangirColors.TextPrimary) },
                onClick = { onDismiss(); actions.removeFromPanel(entry) },
            )
        }
        if (entry.key in m.dock) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_remove_from_dock), color = CahangirColors.TextPrimary) },
                onClick = { onDismiss(); actions.removeFromDock(entry) },
            )
        }
        if (entry.key in m.desktop) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_remove_from_desktop), color = CahangirColors.TextPrimary) },
                onClick = { onDismiss(); actions.removeFromDesktop(entry) },
            )
        }
    }
}
