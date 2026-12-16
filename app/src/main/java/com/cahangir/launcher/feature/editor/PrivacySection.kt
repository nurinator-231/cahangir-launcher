package com.cahangir.launcher.feature.editor

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing

/** Where each of Android's own privacy switches for Cahangir stands right now (read again whenever the page shows). */
data class PrivacyStatus(
    val notificationAccess: Boolean,
    val homeActions: Boolean,
    val contacts: Boolean,
    val wake: Boolean,
    val exactAlarms: Boolean,
) {
    companion object {
        fun read(context: Context) = PrivacyStatus(
            notificationAccess = com.cahangir.launcher.core.system.NotificationHub.isAllowed(context),
            homeActions = com.cahangir.launcher.core.system.HomeActionsService.isEnabled(context),
            contacts = com.cahangir.launcher.data.search.ContactsSearch.allowed(context),
            wake = runCatching { com.cahangir.launcher.wake.WakeStore(context).enabled }.getOrDefault(false),
            exactAlarms = com.cahangir.launcher.data.cahangir.ReminderAlarms.canExact(context),
        )
    }
}

/** The Android pages where the user changes those switches. Cahangir never changes them itself. */
class PrivacyLinks(
    val notifications: () -> Unit,
    val accessibility: () -> Unit,
    val appInfo: () -> Unit,
    val alarms: () -> Unit,
)

/**
 * Settings › Privacy: what each permission is used for, where it stands, and what Cahangir keeps where.
 * Every sentence here describes what the code does; nothing is claimed that the app does not do.
 */
fun LazyListScope.privacySection(status: PrivacyStatus, links: PrivacyLinks) {
    item(key = "privacy-switches") {
        EditorGroup(stringResource(R.string.privacy_group_switches)) {
            HintText(stringResource(R.string.privacy_switches_hint))
            PermissionRow(CahangirIcons.Bell, R.string.privacy_row_notifications, R.string.privacy_row_notifications_sum, status.notificationAccess, links.notifications)
            PermissionRow(CahangirIcons.Pulse, R.string.privacy_row_actions, R.string.privacy_row_actions_sum, status.homeActions, links.accessibility)
            PermissionRow(CahangirIcons.Search, R.string.privacy_row_contacts, R.string.privacy_row_contacts_sum, status.contacts, links.appInfo)
            PermissionRow(CahangirIcons.Mic, R.string.privacy_row_wake, R.string.privacy_row_wake_sum, status.wake, links.appInfo)
            PermissionRow(CahangirIcons.Timer, R.string.privacy_row_alarms, R.string.privacy_row_alarms_sum, status.exactAlarms, links.alarms)
        }
    }
    item(key = "privacy-local") {
        EditorGroup(stringResource(R.string.privacy_group_local)) {
            Fact(R.string.privacy_local_layout_title, R.string.privacy_local_layout)
            Fact(R.string.privacy_local_notifications_title, R.string.privacy_local_notifications)
            Fact(R.string.privacy_local_voice_title, R.string.privacy_local_voice)
            Fact(R.string.privacy_local_contacts_title, R.string.privacy_local_contacts)
        }
    }
    item(key = "privacy-server") {
        EditorGroup(stringResource(R.string.privacy_group_server)) {
            Fact(R.string.privacy_server_sync_title, R.string.privacy_server_sync)
            Fact(R.string.privacy_server_model_title, R.string.privacy_server_model)
            Fact(R.string.privacy_web_title, R.string.privacy_web)
        }
    }
    item(key = "privacy-mic") {
        EditorGroup(stringResource(R.string.privacy_group_mic)) {
            Fact(R.string.privacy_mic_button_title, R.string.privacy_mic_button)
            Fact(R.string.privacy_mic_wake_title, R.string.privacy_mic_wake)
        }
    }
    item(key = "privacy-never") {
        EditorGroup(stringResource(R.string.privacy_group_never)) {
            Fact(R.string.privacy_never_title, R.string.privacy_never)
        }
    }
}

/** One switch: its icon on a raised bead, what it is for, its state, and a way to Android's page for it. */
@Composable
private fun PermissionRow(icon: ImageVector, title: Int, summary: Int, on: Boolean, open: () -> Unit) {
    val state = stringResource(if (on) R.string.privacy_on else R.string.privacy_off)
    val titleText = stringResource(title)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$titleText, $state" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).shadow(if (on) 4.dp else 0.dp, CircleShape, clip = false).clip(CircleShape)
                .background(if (on) CahangirColors.AccentContainer else CahangirColors.SurfaceMuted),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (on) CahangirColors.Accent else CahangirColors.TextMuted, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(titleText, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(Spacing.s))
                Text(
                    state, style = MaterialTheme.typography.labelMedium,
                    color = if (on) CahangirColors.Accent else CahangirColors.TextMuted,
                )
            }
            Text(stringResource(summary), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
        }
        Spacer(Modifier.width(Spacing.s))
        PillButton(stringResource(R.string.privacy_change), open)
    }
}

@Composable
private fun Fact(title: Int, text: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = CahangirColors.TextPrimary)
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
    }
}
