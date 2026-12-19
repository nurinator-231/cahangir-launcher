package com.cahangir.launcher.ui

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cahangir.launcher.R
import com.cahangir.launcher.core.model.AppUsage
import com.cahangir.launcher.core.model.SwipeAction
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Swipe up opens…": the user picks what a quick swipe up on this icon does. Any of this app's shortcuts (also ones
 * the app pinned to Cahangir, like a WhatsApp group), another app, a contact (call, text, WhatsApp chat) or a web
 * address they type. Nothing is chosen for them; "Nothing" puts the swipe back to opening All apps.
 */
@Composable
internal fun SwipeChooser(entry: AppEntry, actions: AppActions, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val current = SwipeAction.decode(LocalSwipeShortcuts.current[AppUsage.idOf(entry.key)])
    val shortcuts by produceState<List<ShortcutInfo>?>(null, entry.key) { value = withContext(Dispatchers.IO) { actions.swipeChoices(entry) } }
    var page by rememberSaveable { mutableStateOf(Page.MAIN) }
    var picked by remember { mutableStateOf<Pair<String, String>?>(null) } // number, name
    val whatsApp = remember { actions.whatsApp() }
    val choose: (SwipeAction?) -> Unit = { onDismiss(); actions.setSwipeAction(entry, it) }

    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        val row = runCatching {
            context.contentResolver.query(
                uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME), null, null, null,
            )?.use { c -> if (c.moveToFirst()) (c.getString(0) ?: "") to (c.getString(1) ?: "") else null }
        }.getOrNull() ?: return@rememberLauncherForActivityResult
        val country = runCatching { context.getSystemService(android.telephony.TelephonyManager::class.java).simCountryIso.uppercase() }.getOrNull()
        val e164 = country?.takeIf { it.isNotEmpty() }?.let { PhoneNumberUtils.formatNumberToE164(row.first, it) }
        picked = (e164 ?: row.first) to row.second.ifEmpty { row.first }
        page = Page.CONTACT
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            val shape = RoundedCornerShape(Radii.card)
            Column(
                Modifier.padding(horizontal = Spacing.l).widthIn(max = 400.dp).fillMaxWidth().heightIn(max = 560.dp)
                    .glass(shape, level = GlassLevel.Raised).clip(shape)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .padding(Spacing.l),
            ) {
                Text(
                    stringResource(R.string.swipe_title, entry.label), style = MaterialTheme.typography.titleLarge,
                    color = CahangirColors.TextPrimary, modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(Spacing.s))
                when (page) {
                    Page.MAIN -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(stringResource(R.string.swipe_hint), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                        Spacer(Modifier.height(Spacing.s))
                        ChoiceLine(stringResource(R.string.swipe_nothing), selected = current == null) { choose(null) }
                        Section(stringResource(R.string.swipe_section_shortcuts, entry.label))
                        val list = shortcuts
                        if (list == null) Hint("…")
                        else if (list.isEmpty()) Hint(stringResource(R.string.swipe_no_shortcuts))
                        list?.forEach { info ->
                            val label = (info.shortLabel ?: info.longLabel ?: "").toString()
                            ChoiceLine(label, selected = current == SwipeAction.Shortcut(info.id)) { choose(SwipeAction.Shortcut(info.id)) }
                        }
                        Hint(stringResource(R.string.swipe_pin_hint))
                        Section(stringResource(R.string.swipe_section_other))
                        ChoiceLine(
                            (current as? SwipeAction.OpenApp)?.let { stringResource(R.string.swipe_open_app_named, it.label) } ?: stringResource(R.string.swipe_open_app),
                            selected = current is SwipeAction.OpenApp, more = true,
                        ) { page = Page.APPS }
                        ChoiceLine(
                            (current as? SwipeAction.Contact)?.let { stringResource(R.string.swipe_contact_named, it.name) } ?: stringResource(R.string.swipe_contact),
                            selected = current is SwipeAction.Contact, more = true,
                        ) {
                            runCatching { pickContact.launch(Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE)) }
                        }
                        ChoiceLine(
                            (current as? SwipeAction.Link)?.url ?: stringResource(R.string.swipe_link),
                            selected = current is SwipeAction.Link, more = true,
                        ) { page = Page.LINK }
                    }
                    Page.APPS -> AppPicker(actions.otherApps().filter { it.key != entry.key }, onBack = { page = Page.MAIN }) { app ->
                        choose(SwipeAction.OpenApp(AppUsage.idOf(app.key), app.label))
                    }
                    Page.CONTACT -> {
                        val (number, name) = picked ?: ("" to "")
                        Text(stringResource(R.string.swipe_contact_how, name), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                        Spacer(Modifier.height(Spacing.s))
                        ChoiceLine(stringResource(R.string.swipe_call), selected = false) { choose(SwipeAction.Contact(SwipeAction.How.CALL, number, name)) }
                        ChoiceLine(stringResource(R.string.swipe_sms), selected = false) { choose(SwipeAction.Contact(SwipeAction.How.SMS, number, name)) }
                        if (whatsApp != null) {
                            ChoiceLine(stringResource(R.string.swipe_whatsapp), selected = false) { choose(SwipeAction.Contact(SwipeAction.How.WHATSAPP, number, name)) }
                        }
                        BackLine { page = Page.MAIN }
                    }
                    Page.LINK -> {
                        var text by rememberSaveable { mutableStateOf((current as? SwipeAction.Link)?.url ?: "") }
                        val url = SwipeAction.normalizeUrl(text)
                        OutlinedTextField(
                            value = text, onValueChange = { text = it }, singleLine = true,
                            placeholder = { Text("aztu.edu.az") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Spacing.s))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { page = Page.MAIN }) { Text(stringResource(R.string.swipe_back)) }
                            TextButton(enabled = url != null, onClick = { url?.let { choose(SwipeAction.Link(it)) } }) { Text(stringResource(R.string.swipe_save)) }
                        }
                    }
                }
            }
        }
    }
}

private enum class Page { MAIN, APPS, CONTACT, LINK }

@Composable
private fun AppPicker(apps: List<AppEntry>, onBack: () -> Unit, onPick: (AppEntry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(apps, query) {
        val q = query.trim().lowercase()
        apps.filter { q.isEmpty() || it.label.lowercase().contains(q) }.sortedBy { it.label.lowercase() }
    }
    OutlinedTextField(
        value = query, onValueChange = { query = it }, singleLine = true,
        placeholder = { Text(stringResource(R.string.swipe_search_apps)) }, modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(Spacing.s))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
        items(shown, key = { it.key.toString() }) { app ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.small)).clickable { onPick(app) }.padding(vertical = Spacing.xs, horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(app, 32.dp)
                Spacer(Modifier.size(Spacing.m))
                Text(app.label, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    BackLine(onBack)
}

@Composable
private fun Section(text: String) {
    Spacer(Modifier.height(Spacing.s))
    HorizontalDivider(color = CahangirColors.Hairline)
    Spacer(Modifier.height(Spacing.s))
    Text(text, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextSecondary)
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary.copy(alpha = 0.8f), modifier = Modifier.padding(vertical = Spacing.xs))
}

@Composable
private fun ChoiceLine(text: String, selected: Boolean, more: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(Radii.small)).clickable(onClick = onClick).padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, color = if (selected) CahangirColors.Accent else CahangirColors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (selected) Text("✓", color = CahangirColors.Accent)
        else if (more) Text("›", color = CahangirColors.TextSecondary)
    }
}

@Composable
private fun BackLine(onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.swipe_back)) }
    }
}
