package com.cahangir.launcher.feature.apps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.AppFolder
import com.cahangir.launcher.core.config.AppsScreenConfig
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.data.apps.AppEntry

/** A pending folder dialog. Held by the ViewModel so app menus anywhere can open one. */
sealed interface FolderPrompt {
    data class Create(val entry: AppEntry) : FolderPrompt
    data class Choose(val entry: AppEntry) : FolderPrompt
    data class Rename(val folderId: String, val current: String) : FolderPrompt
    data class Delete(val folderId: String, val name: String) : FolderPrompt
}

@Composable
fun FolderPromptDialog(
    prompt: FolderPrompt,
    folders: List<AppFolder>,
    onCreate: (AppEntry, String) -> Unit,
    onAddTo: (AppEntry, String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onNewFolderFor: (AppEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    when (prompt) {
        is FolderPrompt.Create -> NameDialog(stringResource(R.string.folder_create_title), "", onDismiss) { onCreate(prompt.entry, it) }
        is FolderPrompt.Rename -> NameDialog(stringResource(R.string.folder_rename), prompt.current, onDismiss) { onRename(prompt.folderId, it) }
        is FolderPrompt.Delete -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = CahangirColors.SurfaceRaised,
            title = { Text(stringResource(R.string.folder_delete_title, prompt.name)) },
            text = { Text(stringResource(R.string.folder_delete_body)) },
            confirmButton = { TextButton(onClick = { onDelete(prompt.folderId) }) { Text(stringResource(R.string.folder_delete)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        )
        is FolderPrompt.Choose -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = CahangirColors.SurfaceRaised,
            title = { Text(stringResource(R.string.folder_choose_title, prompt.entry.label)) },
            text = {
                Column {
                    folders.forEach { f ->
                        Text(
                            f.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = CahangirColors.TextPrimary,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                .clickable { onAddTo(prompt.entry, f.id) }.padding(horizontal = Spacing.s, vertical = Spacing.m),
                        )
                    }
                    Text(
                        "+ " + stringResource(R.string.action_create_folder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = CahangirColors.Accent,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                            .clickable { onNewFolderFor(prompt.entry) }.padding(horizontal = Spacing.s, vertical = Spacing.m),
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val fallback = stringResource(R.string.folder_default_name)
    var name by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val confirm = { onConfirm(name.trim().take(AppsScreenConfig.MAX_FOLDER_NAME).ifEmpty { fallback }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(title) },
        text = {
            CahangirTextField(
                value = name,
                onValueChange = { name = it.take(AppsScreenConfig.MAX_FOLDER_NAME) },
                placeholder = fallback,
                leadingIcon = CahangirIcons.Edit,
                imeAction = ImeAction.Done,
                onImeAction = confirm,
                clearDescription = stringResource(R.string.clear_text),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = confirm) { Text(stringResource(R.string.folder_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
