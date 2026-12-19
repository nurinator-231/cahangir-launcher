package com.cahangir.launcher.feature.alarm

import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.AlarmPolicy
import com.cahangir.launcher.core.cahangir.ItemAlerts
import com.cahangir.launcher.feature.cahangir.AlertChooser
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.cahangir.launcher.core.cahangir.QuietHours
import com.cahangir.launcher.data.cahangir.AlarmService
import com.cahangir.launcher.data.cahangir.ReminderAlarms
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.MenuRow
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import com.cahangir.launcher.feature.editor.SwitchRow

/** What Android currently allows for alarms on this phone (re-read every time the page resumes). */
data class AlarmReadiness(val notifications: Boolean, val exact: Boolean, val fullScreen: Boolean, val unrestrictedBattery: Boolean) {
    val ready: Boolean get() = notifications && exact && fullScreen
}

fun alarmReadiness(context: Context) = AlarmReadiness(
    notifications = ReminderAlarms.notificationsAllowed(context),
    exact = ReminderAlarms.canExact(context),
    fullScreen = Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent(),
    unrestrictedBattery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
)

/**
 * Alarms page (Part 16): a setup flow for what Android requires, then this phone's alarm defaults.
 * Each permission row opens exactly the system screen where the user can grant it; nothing is granted silently.
 */
@Composable
fun AlarmSettingsPage(vm: CahangirViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by vm.alarmSettings.collectAsStateWithLifecycle()
    val itemDefaults by vm.itemAlertDefaults.collectAsStateWithLifecycle()
    val dayOnly by vm.dayOnlyAlertMinute.collectAsStateWithLifecycle()
    var ready by remember { mutableStateOf(alarmReadiness(context)) }
    LifecycleResumeEffect(Unit) { ready = alarmReadiness(context); onPauseOrDispose { } }
    val pkg = Uri.parse("package:" + context.packageName)
    fun open(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .recover { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    val pickSound = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.let { if (Build.VERSION.SDK_INT >= 33) it.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) else @Suppress("DEPRECATION") it.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) }
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val isDefault = uri == null || uri == Settings.System.DEFAULT_ALARM_ALERT_URI
            vm.updateAlarmSettings { it.copy(soundUri = if (isDefault) null else uri.toString()) }
        }
    }
    val soundTitle = remember(settings.soundUri) {
        settings.soundUri?.let { runCatching { RingtoneManager.getRingtone(context, Uri.parse(it))?.getTitle(context) }.getOrNull() }
    } ?: stringResource(R.string.alarm_sound_default)

    val ok = stringResource(R.string.alarm_ready_ok)
    val fix = stringResource(R.string.alarm_ready_fix)
    OverlaySurface {
        PanelHeader(stringResource(R.string.alarm_settings_title), onBack, stringResource(R.string.back))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            item {
                Text(stringResource(if (ready.ready) R.string.alarm_ready_summary_ok else R.string.alarm_ready_summary_fix),
                    style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
            }
            item { SectionLabel(stringResource(R.string.alarm_setup_section), Modifier.padding(top = Spacing.s)) }
            item {
                GlassCard(contentPadding = PaddingValues(Spacing.xs)) {
                    MenuRow(CahangirIcons.Info, stringResource(R.string.alarm_perm_notifications), {
                        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }, subtitle = stringResource(R.string.alarm_perm_notifications_sub), status = if (ready.notifications) ok else fix, statusEmphasized = !ready.notifications)
                    MenuRow(CahangirIcons.Timer, stringResource(R.string.alarm_perm_exact), {
                        open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg))
                    }, subtitle = stringResource(R.string.alarm_perm_exact_sub), status = if (ready.exact) ok else fix, statusEmphasized = !ready.exact)
                    // Only Android 14+ has a setting to open here; older versions allow full-screen alarms already.
                    if (Build.VERSION.SDK_INT >= 34) MenuRow(CahangirIcons.Expand, stringResource(R.string.alarm_perm_fullscreen), {
                        open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
                    }, subtitle = stringResource(R.string.alarm_perm_fullscreen_sub), status = if (ready.fullScreen) ok else fix, statusEmphasized = !ready.fullScreen)
                    MenuRow(CahangirIcons.Pulse, stringResource(R.string.alarm_perm_battery), {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
                    }, subtitle = stringResource(R.string.alarm_perm_battery_sub),
                        status = stringResource(if (ready.unrestrictedBattery) R.string.alarm_battery_unrestricted else R.string.alarm_battery_optimized))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.padding(top = Spacing.s)) {
                    PillButton(stringResource(R.string.alarm_test), {
                        if (!AlarmService.ring(context, AlarmService.TEST_ID, context.getString(R.string.alarm_test_text))) {
                            android.widget.Toast.makeText(context, R.string.alarm_test_failed, android.widget.Toast.LENGTH_LONG).show()
                        }
                    })
                }
            }
            item { SectionLabel(stringResource(R.string.alarm_defaults_section), Modifier.padding(top = Spacing.m)) }
            item {
                GlassCard(contentPadding = PaddingValues(Spacing.m)) {
                    SwitchRow(stringResource(R.string.alarm_default_ring), settings.defaultAlarm, { on -> vm.updateAlarmSettings { it.copy(defaultAlarm = on) } },
                        description = stringResource(R.string.alarm_default_ring_sub))
                    SwitchRow(stringResource(R.string.alarm_vibrate), settings.vibrate, { on -> vm.updateAlarmSettings { it.copy(vibrate = on) } })
                    MenuRow(CahangirIcons.Play, stringResource(R.string.alarm_sound), {
                        pickSound.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, settings.soundUri?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI))
                    }, subtitle = soundTitle)
                }
            }
            // Calendar items (events and lessons, study sessions, timed deadlines): what alerts when their time comes.
            item { SectionLabel(stringResource(R.string.alert_defaults_title), Modifier.padding(top = Spacing.s)) }
            item {
                GlassCard(contentPadding = PaddingValues(Spacing.m)) {
                    Text(stringResource(R.string.alert_defaults_body), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                    listOf(ItemAlerts.Kind.EVENT to R.string.alert_kind_event, ItemAlerts.Kind.SESSION to R.string.alert_kind_session,
                        ItemAlerts.Kind.DEADLINE to R.string.alert_kind_deadline, ItemAlerts.Kind.REMIND to R.string.alert_kind_remind, ItemAlerts.Kind.LESSON to R.string.alert_kind_lesson).forEach { (kind, label) ->
                        Spacer(Modifier.height(Spacing.m))
                        AlertChooser(itemDefaults[kind] ?: ItemAlerts.DEFAULTS.getValue(kind), default = null,
                            onChange = { r -> vm.setItemAlertDefault(kind, r ?: ItemAlerts.Rule.OFF) }, title = stringResource(label))
                    }
                    // "By Friday" has no hour of its own: the morning it rings on that day.
                    Spacer(Modifier.height(Spacing.m))
                    Text(stringResource(R.string.alert_day_only_title), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.xs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        ChoiceChip(stringResource(R.string.alert_off), dayOnly == null, { vm.setDayOnlyAlertMinute(null) })
                        listOf(7 * 60, 8 * 60, 9 * 60, 10 * 60, 12 * 60, 18 * 60).forEach { m ->
                            ChoiceChip(com.cahangir.launcher.feature.cahangir.minuteText(context, m), dayOnly == m, { vm.setDayOnlyAlertMinute(m) })
                        }
                    }
                }
            }
            item { SectionLabel(stringResource(R.string.alarm_snooze_label)) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    AlarmPolicy.SNOOZE_CHOICES.forEach { m -> ChoiceChip(stringResource(R.string.alarm_minutes, m), settings.snoozeMinutes == m, { vm.updateAlarmSettings { it.copy(snoozeMinutes = m) } }) }
                }
            }
            item { SectionLabel(stringResource(R.string.alarm_auto_silence), Modifier.padding(top = Spacing.s)) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    AlarmPolicy.AUTO_SILENCE_CHOICES.forEach { m ->
                        ChoiceChip(if (m == 0) stringResource(R.string.alarm_auto_silence_never) else stringResource(R.string.alarm_minutes, m),
                            settings.autoSilenceMinutes == m, { vm.updateAlarmSettings { it.copy(autoSilenceMinutes = m) } })
                    }
                }
            }
            item { SectionLabel(stringResource(R.string.alarm_quiet_hours), Modifier.padding(top = Spacing.s)) }
            item {
                GlassCard(contentPadding = PaddingValues(Spacing.m)) {
                    val q = settings.quietHours
                    SwitchRow(stringResource(R.string.alarm_quiet_hours_on), q != null, { on ->
                        vm.updateAlarmSettings { it.copy(quietHours = if (on) QuietHours(22 * 60, 7 * 60) else null) }
                    }, description = stringResource(R.string.alarm_quiet_hours_sub))
                    if (q != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.padding(top = Spacing.s)) {
                            OutlinePill(stringResource(R.string.alarm_quiet_from, hm(q.startMinute)), {
                                TimePickerDialog(context, { _, h, m -> vm.updateAlarmSettings { it.copy(quietHours = q.copy(startMinute = h * 60 + m)) } }, q.startMinute / 60, q.startMinute % 60, true).show()
                            })
                            OutlinePill(stringResource(R.string.alarm_quiet_to, hm(q.endMinute)), {
                                TimePickerDialog(context, { _, h, m -> vm.updateAlarmSettings { it.copy(quietHours = q.copy(endMinute = h * 60 + m)) } }, q.endMinute / 60, q.endMinute % 60, true).show()
                            })
                        }
                    }
                }
            }
            item {
                Text(stringResource(R.string.alarm_limits_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, modifier = Modifier.padding(top = Spacing.m))
            }
        }
    }
}

private fun hm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)
