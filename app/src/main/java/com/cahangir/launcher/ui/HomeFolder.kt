package com.cahangir.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cahangir.launcher.R
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.feature.apps.MiniGrid

/** The installed apps of each All apps folder (id → apps), for folders placed on the Apps panel or the dock. */
val LocalHomeFolders = compositionLocalOf<Map<String, List<AppEntry>>> { emptyMap() }

/** A folder's face on home: its first four apps in a raised glass square, with one bead for all their notifications. */
@Composable
internal fun HomeFolderFace(apps: List<AppEntry>, size: Dp) {
    val badges = LocalAppBadges.current
    val total = apps.sumOf { badges.count(it.key.packageName) }
    BadgedContent(total, size) { MiniGrid(apps, size) }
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

/**
 * An open folder from home: a glass card that rises over a dimmed home, with the folder's apps in a grid.
 * - a tap on an app opens it (through the usual launch, so mindful pause and Focus still apply) and closes the folder;
 * - a tap on the name, or Edit, lets you rename it in place;
 * - in edit mode (Edit, or a long press on an app) each app carries a take-out key: the app leaves the folder (from a
 *   folder on the desktop it lands on the desktop; elsewhere it goes back to All apps). The changes are the same folder's
 *   as in All apps: there is one folder, wherever it is shown.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun HomeFolderSheet(
    folderId: String,
    name: String,
    apps: List<AppEntry>,
    actions: AppActions,
    startEditing: Boolean = false,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) }
        val launchCard = LocalLaunchCard.current
        val iconCache = LocalIconCache.current
        val iconStyle = LocalIconStyle.current
        val sheetView = androidx.compose.ui.platform.LocalView.current
        var editing by remember { mutableStateOf(startEditing) }
        var draft by remember(name) { mutableStateOf(name) }
        fun commitName() {
            val clean = draft.replace('\n', ' ').trim()
            if (clean.isNotEmpty() && clean != name) actions.renameFolder(folderId, clean)
        }
        fun close() { if (editing) commitName(); onDismiss() }
        // The last app taken out empties the folder: nothing is left to show.
        LaunchedEffect(apps.isEmpty()) { if (apps.isEmpty()) onDismiss() }
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = ::close),
            contentAlignment = Alignment.Center,
        ) {
            val shape = RoundedCornerShape(Radii.card)
            Column(
                Modifier
                    .padding(horizontal = Spacing.l)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val v = rise.value
                        alpha = v.coerceIn(0f, 1f)
                        scaleX = 0.9f + 0.1f * v
                        scaleY = 0.9f + 0.1f * v
                        translationY = (1f - v) * 40f
                    }
                    .glass(shape, level = GlassLevel.Raised)
                    .clip(shape)
                    // Taps on the card itself must not close it.
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .imePadding()
                    .padding(Spacing.l),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        if (editing) {
                            FolderNameField(draft, { draft = it.take(40) }, onDone = { commitName(); editing = false })
                        } else {
                            Text(
                                name, style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clip(RoundedCornerShape(Radii.small))
                                    .clickable(onClickLabel = stringResource(R.string.folder_rename)) { editing = true }
                                    .semantics { heading() },
                            )
                        }
                        Text(
                            if (editing) stringResource(R.string.home_folder_edit_hint)
                            else pluralStringResource(R.plurals.home_folder_count, apps.size, apps.size),
                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary,
                        )
                    }
                    Spacer(Modifier.width(Spacing.s))
                    com.cahangir.launcher.designsystem.Keycap(
                        stringResource(if (editing) R.string.folder_edit_done else R.string.folder_edit),
                        { if (editing) { commitName(); editing = false } else { editing = true } },
                        selected = editing,
                        icon = if (editing) com.cahangir.launcher.designsystem.CahangirIcons.Check else com.cahangir.launcher.designsystem.CahangirIcons.Edit,
                        minHeight = 40.dp,
                    )
                }
                Spacer(Modifier.height(Spacing.m))
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    apps.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            row.forEach { app -> androidx.compose.runtime.key(app.key) {
                                // As on the home screen: the app grows out of this icon (LaunchCard), then the sheet closes.
                                val place = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                                val takeOut = stringResource(R.string.folder_take_out, app.label)
                                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(Radii.small))
                                            .combinedClickable(
                                                onLongClick = { editing = true },
                                                onClick = {
                                                    if (editing) { actions.takeOutOfFolder(folderId, app); return@combinedClickable }
                                                    val p = place[0]?.takeIf { it.isAttached }
                                                    if (launchCard != null && p != null && actions.launchesAtOnce(app)) {
                                                        LaunchTrace.opening(card = true)
                                                        val from = launchOverCard(sheetView, p)
                                                        launchCard.open(p, iconCache.cached(app.key, iconStyle)) { actions.launchFrom(app, from) }
                                                        onDismiss()
                                                    } else {
                                                        onDismiss(); actions.launch(app)
                                                    }
                                                },
                                            )
                                            .padding(vertical = Spacing.s),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(Modifier.onPlaced { place[0] = it }) { BadgedAppIcon(app, 52.dp) }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            app.label, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextPrimary,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 2.dp),
                                        )
                                    }
                                    if (editing) {
                                        // The take-out key: a small raised cap on the icon's corner (a solid colour, no glow).
                                        Box(
                                            Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp).size(26.dp)
                                                .clip(CircleShape)
                                                .background(CahangirColors.SurfaceRaised)
                                                .border(1.dp, CahangirColors.Hairline, CircleShape)
                                                .clickable(role = Role.Button) { actions.takeOutOfFolder(folderId, app) }
                                                .semantics { contentDescription = takeOut },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(com.cahangir.launcher.designsystem.CahangirIcons.Minus, null, tint = CahangirColors.TextPrimary, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            } }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** The folder's name while renaming: a carved field, the keyboard's Done keeps it. */
@Composable
private fun FolderNameField(value: String, onValue: (String) -> Unit, onDone: () -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val shape = RoundedCornerShape(Radii.small)
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleLarge.copy(color = CahangirColors.TextPrimary),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(CahangirColors.Accent),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
            .clip(shape).background(CahangirColors.OverlayBottom.copy(alpha = 0.6f))
            .border(1.dp, CahangirColors.Accent.copy(alpha = 0.8f), shape)
            .padding(horizontal = Spacing.s, vertical = 6.dp),
    )
}
