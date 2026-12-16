package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.BadgeStyle
import com.cahangir.launcher.core.config.NotificationsConfig
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.KeyRow
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.ui.AppIcon

/** What the notifications page needs from Android: whether access is on, what is waiting, and the system pages. */
data class NotificationsUi(
    val accessOn: Boolean,
    val waiting: Int,
    val openAccess: () -> Unit,
    val openAppNotifications: (String) -> Unit,
    val deliverNow: () -> Unit,
)

/** Delivery times offered as keys; any other saved time is shown beside them. */
private val PRESET_TIMES = listOf(8 * 60, 10 * 60, 12 * 60 + 30, 15 * 60, 18 * 60, 21 * 60)

fun LazyListScope.notificationsSection(n: NotificationsConfig, apps: List<AppEntry>, ui: NotificationsUi, edit: ConfigEdit) {
    val set: (String?, (NotificationsConfig) -> NotificationsConfig) -> Unit = { key, f -> edit(key) { it.copy(notifications = f(it.notifications)) } }
    item(key = "notif-access") {
        EditorGroup(stringResource(R.string.notif_group_access)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ui.accessOn) CahangirIcons.Checklist else CahangirIcons.Info, null,
                    tint = if (ui.accessOn) CahangirColors.Accent else CahangirColors.TextMuted, modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(Spacing.m))
                Text(
                    stringResource(if (ui.accessOn) R.string.notif_access_on else R.string.notif_access_off),
                    style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary,
                )
            }
            HintText(stringResource(R.string.notif_access_explainer))
            PillButton(
                stringResource(if (ui.accessOn) R.string.notif_access_manage else R.string.notif_access_turn_on),
                ui.openAccess, Modifier.fillMaxWidth(), primary = !ui.accessOn,
            )
        }
    }
    item(key = "notif-dots") {
        EditorGroup(stringResource(R.string.notif_group_dots)) {
            SwitchRow(stringResource(R.string.notif_dots), n.dots, { on -> set(null) { it.copy(dots = on) } }, stringResource(R.string.notif_dots_hint))
            if (n.dots) {
                ChoiceRow(stringResource(R.string.notif_badge_style), BadgeStyle.entries, n.badgeStyle, { s ->
                    stringResource(if (s == BadgeStyle.DOT) R.string.notif_badge_dot else R.string.notif_badge_count)
                }) { s -> set(null) { it.copy(badgeStyle = s) } }
            }
            SwitchRow(stringResource(R.string.notif_preview), n.preview, { on -> set(null) { it.copy(preview = on) } }, stringResource(R.string.notif_preview_hint))
            if (!ui.accessOn && (n.dots || n.preview)) HintText(stringResource(R.string.notif_needs_access))
        }
    }
    item(key = "notif-batch") {
        EditorGroup(stringResource(R.string.notif_group_batch)) {
            SwitchRow(stringResource(R.string.notif_batching), n.batching, { on -> set(null) { it.copy(batching = on) } }, stringResource(R.string.notif_batching_hint))
            if (n.batching) {
                if (!ui.accessOn) HintText(stringResource(R.string.notif_needs_access))
                Text(stringResource(R.string.notif_delivery_times), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                KeyRow {
                    (PRESET_TIMES + n.deliveryTimes).distinct().sorted().forEach { t ->
                        val on = t in n.deliveryTimes
                        Keycap(clockText(t), {
                            set(null) { c ->
                                val next = if (on) c.deliveryTimes - t else c.deliveryTimes + t
                                // At least one delivery time always stays, so nothing is held for good.
                                if (next.isEmpty()) c else c.copy(deliveryTimes = next.sorted())
                            }
                        }, selected = on, minHeight = 40.dp)
                    }
                }
                HintText(stringResource(R.string.notif_delivery_hint))
                Text(stringResource(R.string.notif_batched_apps), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                val byPkg = apps.associateBy { it.key.packageName }
                if (n.batchedApps.isEmpty()) HintText(stringResource(R.string.notif_batched_none))
                n.batchedApps.forEach { pkg ->
                    val entry = byPkg[pkg]
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (entry != null) AppIcon(entry, 30.dp) else Spacer(Modifier.size(30.dp))
                        Spacer(Modifier.width(Spacing.m))
                        Text(
                            entry?.label ?: pkg, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        Keycap(stringResource(R.string.notif_make_silent), { ui.openAppNotifications(pkg) }, minHeight = 36.dp)
                        IconAction(CahangirIcons.Close, stringResource(R.string.notif_batched_remove, entry?.label ?: pkg), {
                            set(null) { it.copy(batchedApps = it.batchedApps - pkg) }
                        })
                    }
                }
                val chosen = n.batchedApps.toSet()
                if (n.batchedApps.size < NotificationsConfig.MAX_BATCHED) AppPicker(
                    apps = apps.filter { it.key.packageName !in chosen },
                    full = false,
                    label = stringResource(R.string.notif_batched_add),
                ) { e -> set(null) { it.copy(batchedApps = (it.batchedApps + e.key.packageName).distinct()) } }
                HintText(stringResource(R.string.notif_batching_honest))
            }
            if (ui.waiting > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text(stringResource(R.string.notif_waiting, ui.waiting), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                    PillButton(stringResource(R.string.notif_deliver_now), ui.deliverNow, Modifier.fillMaxWidth(), primary = false)
                }
            }
        }
    }
    item(key = "notif-privacy") {
        EditorGroup(stringResource(R.string.notif_group_privacy)) { HintText(stringResource(R.string.notif_privacy)) }
    }
}

private fun clockText(min: Int) = "%02d:%02d".format(min / 60, min % 60)
