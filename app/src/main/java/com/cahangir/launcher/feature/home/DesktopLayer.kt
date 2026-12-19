package com.cahangir.launcher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.Desktop
import com.cahangir.launcher.core.config.DesktopIcon
import com.cahangir.launcher.core.config.HomeLayout
import com.cahangir.launcher.feature.cahangir.GlassDialogHeading
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.HomeFolders
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppDrag
import com.cahangir.launcher.ui.AppItem
import com.cahangir.launcher.ui.AppMembership
import com.cahangir.launcher.ui.LongPressClaim
import kotlin.math.roundToInt

/** What the desktop can do (wired to the view model in LauncherApp). */
class DesktopActions(
    val entryOf: (AppKey) -> AppEntry?,
    val folderName: (String) -> String?,
    val move: (ids: Set<String>, dx: Float, dy: Float) -> Unit,
    val remove: (ids: Set<String>) -> Unit,
    val openFile: (DesktopIcon) -> Unit,
    /** An app icon dropped on a folder icon: the app goes into that folder (and leaves the desktop). */
    val dropOnFolder: (iconId: String, folderId: String) -> Unit,
    val addFile: (uri: String, name: String, mime: String?) -> Unit,
    val newFolder: () -> Unit,
    val tidy: () -> Unit,
    val setSnap: (Boolean) -> Unit,
    val wallpaper: () -> Unit,
)

/** Selecting several desktop icons (from the desktop menu): a lasso on empty space, taps toggle, a drag moves them all. */
@Stable
class DesktopSelection {
    var active by mutableStateOf(false)
    var ids by mutableStateOf(emptySet<String>())
    fun toggle(id: String) { ids = if (id in ids) ids - id else ids + id }
    fun end() { active = false; ids = emptySet() }
}

/**
 * The desktop icons of home screen [page], over its module grid. In normal use an icon opens on a tap, gives its card on
 * a long press, and moves on a long press and drag (dropped on a folder icon, an app goes into the folder). While
 * selecting, a drag on empty space draws a glass lasso, a tap toggles an icon, and a drag on a selected icon moves them
 * all. Inert (dimmed) while the home is being edited.
 */
@Composable
internal fun DesktopLayer(
    layout: HomeLayout,
    page: Int,
    membership: AppMembership,
    actions: AppActions,
    desktop: DesktopActions,
    selection: DesktopSelection,
    claim: LongPressClaim?,
    interactive: Boolean,
) {
    val icons = layout.desktop.filter { it.page == page }
    if (icons.isEmpty() && !selection.active) return
    val cells = Desktop.Cells(layout.gridColumns, layout.gridRows)
    val latestDesktop by rememberUpdatedState(desktop)
    val latestLayout by rememberUpdatedState(layout)
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = if (interactive) 1f else 0.45f }) {
        val dens = LocalDensity.current
        val wPx = with(dens) { maxWidth.toPx() }
        val hPx = with(dens) { maxHeight.toPx() }
        val cellW = maxWidth * cells.w
        val cellH = maxHeight * cells.h
        // The drag in progress: which icons, and how far the finger has gone (px).
        var dragIds by remember { mutableStateOf(emptySet<String>()) }
        var dragBy by remember { mutableStateOf(Offset.Zero) }
        var dragStart by remember { mutableStateOf(Offset.Unspecified) }
        val folderBounds = remember { HashMap<String, androidx.compose.ui.geometry.Rect>() }
        var pointer by remember { mutableStateOf(Offset.Unspecified) }
        fun finish(commit: Boolean) {
            if (commit && dragIds.isNotEmpty()) {
                val single = dragIds.singleOrNull()
                val ontoFolder = single?.let { id ->
                    val p = pointer
                    if (!p.isSpecified) null else folderBounds.entries.firstOrNull { (fid, r) -> fid != id && r.contains(p) }?.key
                }
                val folderId = ontoFolder?.let { fi -> latestLayout.desktop.firstOrNull { it.id == fi }?.app?.let(HomeFolders::idOf) }
                val dragged = single?.let { id -> latestLayout.desktop.firstOrNull { it.id == id } }
                if (folderId != null && dragged?.kind == Desktop.APP) latestDesktop.dropOnFolder(dragged.id, folderId)
                else latestDesktop.move(dragIds, dragBy.x / wPx, dragBy.y / hPx)
            }
            dragIds = emptySet(); dragBy = Offset.Zero; dragStart = Offset.Unspecified; pointer = Offset.Unspecified
        }

        // The lasso (selecting only): a drag on empty space.
        if (selection.active && interactive) {
            var from by remember { mutableStateOf(Offset.Unspecified) }
            var to by remember { mutableStateOf(Offset.Unspecified) }
            Box(
                Modifier.fillMaxSize().pointerInput(icons, wPx, hPx) {
                    detectDragGestures(
                        onDragStart = { from = it; to = it },
                        onDrag = { change, amount -> change.consume(); to += amount },
                        onDragEnd = {
                            if (from.isSpecified && to.isSpecified) {
                                val picked = Desktop.inBox(layout.desktop, page, from.x / wPx, from.y / hPx, to.x / wPx, to.y / hPx, cells)
                                selection.ids = selection.ids + picked
                            }
                            from = Offset.Unspecified; to = Offset.Unspecified
                        },
                        onDragCancel = { from = Offset.Unspecified; to = Offset.Unspecified },
                    )
                },
            )
            if (from.isSpecified && to.isSpecified) {
                val l = minOf(from.x, to.x); val t = minOf(from.y, to.y)
                val shape = RoundedCornerShape(14.dp)
                Box(
                    Modifier.offset { IntOffset(l.roundToInt(), t.roundToInt()) }
                        .size(with(dens) { kotlin.math.abs(to.x - from.x).toDp() }, with(dens) { kotlin.math.abs(to.y - from.y).toDp() })
                        .glass(shape, opacity = 0.5f, level = GlassLevel.Raised, shadow = false)
                        .border(1.5.dp, CahangirColors.Accent.copy(alpha = 0.85f), shape),
                )
            }
        }

        icons.forEach { icon -> key(icon.id) {
            val moving = icon.id in dragIds
            val selected = icon.id in selection.ids
            Box(
                Modifier
                    .offset {
                        val base = IntOffset((icon.x * wPx).roundToInt(), (icon.y * hPx).roundToInt())
                        if (moving) base + IntOffset(dragBy.x.roundToInt(), dragBy.y.roundToInt()) else base
                    }
                    .size(cellW, cellH)
                    .graphicsLayer { if (moving) { scaleX = 1.08f; scaleY = 1.08f; shadowElevation = 16f } }
                    .then(if (icon.app?.let(HomeFolders::isFolder) == true) Modifier.onGloballyPositioned { folderBounds[icon.id] = it.boundsInWindow() } else Modifier)
                    .then(if (claim != null && interactive) Modifier.claimsPress(claim) else Modifier),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (selected) {
                    val shape = RoundedCornerShape(18.dp)
                    Box(Modifier.fillMaxSize().padding(2.dp).glass(shape, opacity = 0.6f, level = GlassLevel.Raised, shadow = false)
                        .border(1.5.dp, CahangirColors.Accent, shape))
                }
                val iconDp = minOf(cellW, cellH) * 0.58f
                val drag = remember(icon.id) {
                    AppDrag(
                        onStart = { p -> dragIds = if (selection.active && icon.id in selection.ids) selection.ids else setOf(icon.id); dragStart = p; pointer = p },
                        onMove = { p -> if (dragStart.isSpecified) { dragBy = p - dragStart; pointer = p } },
                        onEnd = { finish(true) },
                        onCancel = { finish(false) },
                    )
                }
                when (icon.kind) {
                    Desktop.FILE -> FileIcon(icon, iconDp, interactive && !selection.active, latestDesktop, onDrag = drag)
                    else -> {
                        val key = icon.app
                        val entry = key?.let(desktop.entryOf) ?: key?.let { k -> HomeFolders.idOf(k)?.let { fid ->
                            AppEntry(k, desktop.folderName(fid) ?: icon.name, android.os.Process.myUserHandle())
                        } }
                        if (entry != null) AppItem(
                            entry = entry, iconSize = iconDp, showLabel = true, membership = membership, actions = actions,
                            enabled = interactive && !selection.active, drag = drag,
                        )
                    }
                }
                // While selecting, the whole cell is one target: a tap toggles it, a drag moves the selection.
                if (selection.active && interactive) {
                    Box(Modifier.fillMaxSize().pointerInput(icon.id) {
                        detectTapGestures(onTap = { selection.toggle(icon.id) })
                    }.pointerInput(icon.id, "drag") {
                        detectDragGestures(
                            onDragStart = { if (icon.id !in selection.ids) selection.toggle(icon.id); dragIds = selection.ids; dragBy = Offset.Zero },
                            onDrag = { change, amount -> change.consume(); dragBy += amount },
                            onDragEnd = { latestDesktop.move(dragIds, dragBy.x / wPx, dragBy.y / hPx); dragIds = emptySet(); dragBy = Offset.Zero },
                            onDragCancel = { dragIds = emptySet(); dragBy = Offset.Zero },
                        )
                    })
                }
            }
        } }
    }
}

/** A file on the desktop: a raised glass sheet with the file glyph and its type, the name under it. */
@Composable
private fun FileIcon(icon: DesktopIcon, size: androidx.compose.ui.unit.Dp, enabled: Boolean, desktop: DesktopActions, onDrag: AppDrag) {
    var menu by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(size * 0.28f)
    val ext = icon.name.substringAfterLast('.', "").take(4).uppercase()
    val label = icon.name.ifBlank { stringResource(R.string.desktop_file) }
    Column(
        Modifier.padding(top = 6.dp).semantics { contentDescription = label }
            .then(if (!enabled) Modifier else Modifier
                .pointerInput(icon.id) { detectTapGestures(onTap = { desktop.openFile(icon) }, onLongPress = {}) }
                .pointerInput(icon.id, "hold") {
                    var moved = false
                    detectDragGesturesAfterLongPress(
                        onDragStart = { p -> moved = false; start = p; onDrag.onStart(p) },
                        onDrag = { change, amount -> change.consume(); moved = true; start += amount; onDrag.onMove(start) },
                        onDragEnd = { if (moved) onDrag.onEnd() else { onDrag.onCancel(); menu = true } },
                        onDragCancel = { onDrag.onCancel() },
                    )
                }),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(size).glass(shape, level = GlassLevel.Raised).clip(shape), contentAlignment = Alignment.Center) {
            Icon(CahangirIcons.File, null, tint = CahangirColors.Accent, modifier = Modifier.size(size * 0.5f))
            if (ext.isNotEmpty()) Text(ext, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextPrimary,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = CahangirColors.WallpaperText, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = CahangirColors.SurfaceRaised) {
            DropdownMenuItem(text = { Text(stringResource(R.string.desktop_open), color = CahangirColors.TextPrimary) },
                onClick = { menu = false; desktop.openFile(icon) })
            DropdownMenuItem(text = { Text(stringResource(R.string.desktop_remove), color = CahangirColors.TextPrimary) },
                onClick = { menu = false; desktop.remove(setOf(icon.id)) })
        }
    }
}

/**
 * The desktop menu (a long press on empty home space), in the launcher's glass popup: select icons, a new folder, a
 * file from the phone, tidy the icons, snap to the grid, the wallpaper, and the home editor.
 */
@Composable
internal fun DesktopMenu(
    visible: Boolean,
    snap: Boolean,
    desktop: DesktopActions,
    onDismiss: () -> Unit,
    onSelect: () -> Unit,
    onEditHome: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val latest by rememberUpdatedState(desktop)
    // Android's own file picker: the file stays where it is; Cahangir keeps a lasting right to open it.
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val cr = context.contentResolver
            runCatching { cr.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = runCatching {
                cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: uri.lastPathSegment.orEmpty()
            latest.addFile(uri.toString(), name, runCatching { cr.getType(uri) }.getOrNull())
        }
    }
    val title = stringResource(R.string.desktop_menu_title)
    com.cahangir.launcher.feature.cahangir.GlassPopup(visible, title, onDismiss, "desktop-menu", "desktop-menu-scrim") { accent, companion ->
        GlassDialogHeading(title, stringResource(R.string.desktop_menu_body))
        @Composable
        fun row(icon: androidx.compose.ui.graphics.vector.ImageVector, text: Int, onClick: () -> Unit) {
            com.cahangir.launcher.designsystem.Keycap(stringResource(text), onClick, Modifier.padding(vertical = 3.dp).fillMaxWidth(), icon = icon, fill = true)
        }
        row(CahangirIcons.Select, R.string.desktop_select, onSelect)
        row(CahangirIcons.Folder, R.string.desktop_new_folder) { onDismiss(); latest.newFolder() }
        row(CahangirIcons.File, R.string.desktop_add_file) { onDismiss(); pickFile.launch(arrayOf("*/*")) }
        row(CahangirIcons.Sort, R.string.desktop_tidy) { onDismiss(); latest.tidy() }
        row(CahangirIcons.Apps, if (snap) R.string.desktop_snap_on else R.string.desktop_snap_off) { latest.setSnap(!snap) }
        row(CahangirIcons.Desktop, R.string.desktop_wallpaper) { onDismiss(); latest.wallpaper() }
        Spacer(Modifier.height(8.dp))
        com.cahangir.launcher.feature.cahangir.LitKey(stringResource(R.string.desktop_edit_home), onEditHome, accent, companion, icon = CahangirIcons.Edit)
    }
}

