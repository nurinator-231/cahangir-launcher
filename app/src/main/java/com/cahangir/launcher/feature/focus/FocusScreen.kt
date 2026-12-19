package com.cahangir.launcher.feature.focus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cahangir.launcher.R
import com.cahangir.launcher.core.guard.GuardRules
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.core.system.FocusGuardService
import com.cahangir.launcher.core.system.SystemActions
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.guard.UsageClock
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.MenuRow
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.editor.SwitchRow
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.ui.AppIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the Focus page shows about the guard: limits, allowed chats, the emergency exit, today's use. */
class FocusGuardState(
    val settings: GuardRules.Settings,
    val pass: GuardRules.Pass,
    val usageToday: Map<String, Long>,
    val passesToday: Int,
)

class FocusActions(
    val onStart: (minutes: Int, lock: Boolean) -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onStop: () -> Unit,
    val onToggleDistracting: (String) -> Unit,
    val onEmergency: () -> Unit,
    val onEndPass: () -> Unit,
    val onSetLimit: (pkg: String, minutes: Int) -> Unit,
    val onAddChat: (GuardRules.AllowedChat) -> Unit,
    val onRemoveChat: (GuardRules.AllowedChat) -> Unit,
    val onHoldNotifications: (Boolean) -> Unit,
    val onPassMinutes: (Int) -> Unit,
    /** Off the main thread: chats of the distracting apps (their shortcuts and recent notifications). */
    val loadChats: () -> List<GuardRules.AllowedChat>,
    val onRefreshUsage: () -> Unit,
    val onBack: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(focus: FocusState, nowMillis: Long, apps: List<AppEntry>, guard: FocusGuardState, actions: FocusActions) {
    val context = LocalContext.current
    var minutes by rememberSaveable { mutableIntStateOf(25) }
    var lock by rememberSaveable(guard.settings.lockFocus) { mutableStateOf(guard.settings.lockFocus) }
    val active = focus.isActive(nowMillis)
    val paused = focus.isPaused(nowMillis)
    val locked = focus.isLocked(nowMillis)
    val passOn = guard.pass.active(nowMillis)
    // Android settings can change while the page is away (the guard turned on, usage access given): look again on return.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++; actions.onRefreshUsage() }
    val guardOn = remember(resumes) { FocusGuardService.isEnabled(context) }
    val usageAccess = remember(resumes) { UsageClock.hasAccess(context) }
    // One row per package: distraction marks and limits apply to the whole app.
    val packages = remember(apps) { apps.distinctBy { it.key.packageName } }
    var limitFor by remember { mutableStateOf<AppEntry?>(null) }
    var pickingChat by remember { mutableStateOf(false) }

    OverlaySurface {
        PanelHeader(stringResource(R.string.focus_title), actions.onBack, stringResource(R.string.back))
        LazyColumn(
            modifier = Modifier.navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = Spacing.l, vertical = Spacing.s),
        ) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    when {
                        locked -> {
                            Text(stringResource(R.string.focus_minutes_left, focus.remainingMinutes(nowMillis)),
                                style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary)
                            Text(stringResource(R.string.guard_locked_until, clockText(context, focus.activeUntilMillis)),
                                style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                            Spacer(Modifier.height(Spacing.m))
                            if (passOn) {
                                Text(stringResource(R.string.guard_pass_on, clockText(context, guard.pass.until)),
                                    style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger)
                                Spacer(Modifier.height(Spacing.s))
                                PillButton(stringResource(R.string.guard_pass_end), actions.onEndPass)
                            } else {
                                EmergencyExit(actions.onEmergency)
                                Spacer(Modifier.height(Spacing.xs))
                                Text(stringResource(R.string.guard_emergency_note, guard.settings.passMinutes),
                                    style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                            }
                        }
                        active || paused -> {
                            Text(
                                stringResource(if (active) R.string.focus_minutes_left else R.string.focus_paused_left, focus.remainingMinutes(nowMillis)),
                                style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                            )
                            Spacer(Modifier.height(Spacing.m))
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                if (active) PillButton(stringResource(R.string.focus_pause), actions.onPause)
                                else PillButton(stringResource(R.string.focus_resume), actions.onResume)
                                PillButton(stringResource(R.string.focus_stop), actions.onStop, primary = false)
                            }
                            if (paused) {
                                Spacer(Modifier.height(Spacing.s))
                                Text(stringResource(R.string.focus_paused_note), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
                            }
                        }
                        else -> {
                            Text(stringResource(R.string.focus_choose_length), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                            Spacer(Modifier.height(Spacing.m))
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                FocusState.presetsMinutes.forEach { preset ->
                                    ChoiceChip(stringResource(R.string.focus_minutes_short, preset), preset == minutes, { minutes = preset })
                                }
                            }
                            Spacer(Modifier.height(Spacing.s))
                            SwitchRow(stringResource(R.string.guard_lock_label), lock, { lock = it }, stringResource(R.string.guard_lock_description))
                            Spacer(Modifier.height(Spacing.m))
                            PillButton(stringResource(R.string.focus_start), { actions.onStart(minutes, lock) })
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.m))
                if (!guardOn) {
                    MenuRow(CahangirIcons.Shield, stringResource(R.string.guard_turn_on_title), { SystemActions.openAccessibilitySettings(context) },
                        subtitle = stringResource(R.string.guard_turn_on_subtitle))
                    Text(stringResource(R.string.gestures_restricted_hint), style = MaterialTheme.typography.bodySmall,
                        color = CahangirColors.TextMuted, modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs))
                    Spacer(Modifier.height(Spacing.s))
                }
                if (!usageAccess && guard.settings.limits.isNotEmpty()) {
                    MenuRow(CahangirIcons.Timer, stringResource(R.string.guard_usage_title), { UsageClock.openSettings(context) },
                        subtitle = stringResource(R.string.guard_usage_subtitle))
                    Spacer(Modifier.height(Spacing.s))
                }
                Text(
                    stringResource(if (guardOn) R.string.guard_limitation_on else R.string.guard_limitation_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CahangirColors.TextMuted,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
                Spacer(Modifier.height(Spacing.xl))

                // During a locked session: notifications, allowed chats, the emergency exit.
                SectionLabel(stringResource(R.string.guard_session_section))
                GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.m)) {
                    SwitchRow(stringResource(R.string.guard_hold_label), guard.settings.holdNotifications, actions.onHoldNotifications,
                        stringResource(R.string.guard_hold_description))
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.guard_chats_title), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                    if (guard.settings.allowedChats.isEmpty()) {
                        Text(stringResource(R.string.guard_chats_none), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                    }
                    guard.settings.allowedChats.forEach { chat ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text(chat.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                                Text(appName(packages, chat.pkg), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                            }
                            IconAction(CahangirIcons.Close, stringResource(R.string.guard_chat_remove, chat.title), { actions.onRemoveChat(chat) })
                        }
                    }
                    Spacer(Modifier.height(Spacing.s))
                    OutlinePill(stringResource(R.string.guard_chat_add), { pickingChat = true }, enabled = !locked)
                    if (locked) Text(stringResource(R.string.guard_chat_locked), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                    Spacer(Modifier.height(Spacing.m))
                    Text(stringResource(R.string.guard_pass_length), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.xs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        GuardRules.passChoices.forEach { m ->
                            ChoiceChip(stringResource(R.string.focus_minutes_short, m), guard.settings.passMinutes == m, { actions.onPassMinutes(m) },
                                enabled = !locked || m <= guard.settings.passMinutes)
                        }
                    }
                    if (guard.passesToday > 0) {
                        Spacer(Modifier.height(Spacing.xs))
                        Text(stringResource(R.string.guard_passes_today, guard.passesToday), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                    }
                }
                Spacer(Modifier.height(Spacing.xl))
                SectionLabel(stringResource(R.string.guard_apps_section))
                Text(stringResource(R.string.guard_apps_hint), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs))
            }
            items(packages, key = { it.key.packageName }) { entry ->
                val pkg = entry.key.packageName
                val checked = pkg in focus.distractingPackages
                val now = System.currentTimeMillis()
                val limit = guard.settings.limits[pkg]
                val today = limit?.minutesOn(GuardRules.epochDay(now, java.time.ZoneId.systemDefault())) ?: 0
                val used = ((guard.usageToday[pkg] ?: 0L) / 60_000L).toInt()
                val canToggle = !(checked && locked)
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = canToggle) { actions.onToggleDistracting(pkg) }
                        .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(entry, 36.dp)
                    Spacer(Modifier.width(Spacing.m))
                    Column(Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                        if (limit != null) Text(
                            if (today > 0) stringResource(R.string.guard_limit_status, durationText(today), durationText(used.coerceAtLeast(0)))
                            else stringResource(R.string.guard_limit_none_today),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (today > 0 && used >= today) CahangirColors.Danger else CahangirColors.TextSecondary,
                        )
                    }
                    OutlinePill(if (today > 0) durationText(today) else stringResource(R.string.guard_limit_button), { limitFor = entry }, icon = CahangirIcons.Timer)
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { if (canToggle) actions.onToggleDistracting(pkg) },
                        enabled = canToggle,
                        colors = CheckboxDefaults.colors(checkedColor = CahangirColors.Accent, checkmarkColor = CahangirColors.OnAccent),
                    )
                }
            }
        }
    }

    limitFor?.let { entry ->
        val pkg = entry.key.packageName
        val current = guard.settings.limits[pkg]?.minutesOn(GuardRules.epochDay(System.currentTimeMillis(), java.time.ZoneId.systemDefault())) ?: 0
        AlertDialog(
            onDismissRequest = { limitFor = null },
            containerColor = CahangirColors.SurfaceRaised,
            title = { Text(stringResource(R.string.guard_limit_title, entry.label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        ChoiceChip(stringResource(R.string.guard_limit_off), current == 0, { actions.onSetLimit(pkg, 0); limitFor = null })
                        GuardRules.limitChoices.forEach { m ->
                            ChoiceChip(durationText(m), current == m, { actions.onSetLimit(pkg, m); limitFor = null })
                        }
                    }
                    Text(stringResource(R.string.guard_limit_rule), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                    guard.settings.limits[pkg]?.next?.let { n ->
                        Text(if (n == 0) stringResource(R.string.guard_limit_tomorrow_off) else stringResource(R.string.guard_limit_tomorrow, durationText(n)),
                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                    }
                    if (!usageAccess) Text(stringResource(R.string.guard_usage_subtitle), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Danger)
                }
            },
            confirmButton = { TextButton(onClick = { limitFor = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    if (pickingChat) ChatPicker(packages.filter { it.key.packageName in focus.distractingPackages }, actions) { pickingChat = false }
}

/** Pick a chat or group that may still notify during a locked session: from the app's chats, or typed by name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatPicker(apps: List<AppEntry>, actions: FocusActions, onClose: () -> Unit) {
    val candidates by produceState(emptyList<GuardRules.AllowedChat>()) {
        value = withContext(Dispatchers.IO) { runCatching { actions.loadChats() }.getOrDefault(emptyList()) }
    }
    var name by remember { mutableStateOf("") }
    var app by remember { mutableStateOf(apps.firstOrNull { it.key.packageName == "com.whatsapp" } ?: apps.firstOrNull()) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(R.string.guard_chat_add)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                if (apps.isEmpty()) {
                    Text(stringResource(R.string.guard_chat_no_apps), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                } else {
                    if (candidates.isNotEmpty()) Text(stringResource(R.string.guard_chat_from_apps), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                    candidates.forEach { c ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { actions.onAddChat(c); onClose() }
                                .padding(vertical = Spacing.xs, horizontal = Spacing.xs),
                        ) {
                            Text(c.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                            Text(appName(apps, c.pkg), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                        }
                    }
                    Text(stringResource(R.string.guard_chat_by_name), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        apps.forEach { a -> ChoiceChip(a.label, app == a, { app = a }) }
                    }
                    CahangirTextField(name, { name = it }, stringResource(R.string.guard_chat_name_hint))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = app
                if (a != null && name.isNotBlank()) actions.onAddChat(GuardRules.AllowedChat(a.key.packageName, "", name.trim().take(80)))
                onClose()
            }, enabled = app != null && name.isNotBlank()) { Text(stringResource(R.string.guard_chat_add_named)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun appName(apps: List<AppEntry>, pkg: String): String = apps.firstOrNull { it.key.packageName == pkg }?.label ?: pkg

private fun clockText(context: android.content.Context, at: Long): String = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(at))
