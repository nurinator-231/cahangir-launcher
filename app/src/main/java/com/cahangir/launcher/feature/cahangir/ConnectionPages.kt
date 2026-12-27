package com.cahangir.launcher.feature.cahangir

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.blur
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.designsystem.Motion
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.ServerAddress
import com.cahangir.launcher.data.cahangir.CahangirRepository.PairResult
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.data.cahangir.ReminderAlarms
import com.cahangir.launcher.data.cahangir.SyncProblem
import com.cahangir.launcher.core.system.FrameMeter
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.EmptyState
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import kotlinx.coroutines.launch

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary)
    }
}

/** Pairing with the user's own CahangirAI server, this device, other devices, token rotation and unpairing. */
@Composable
fun DevicesPage(vm: CahangirViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.onPageOpened() }
    val connection by vm.connection.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val busy by vm.pairBusy.collectAsStateWithLifecycle()
    val result by vm.pairing.collectAsStateWithLifecycle()
    val approval by vm.approval.collectAsStateWithLifecycle()
    val caps by vm.capabilities.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(connection) { if (connection is Connection.Paired) vm.loadDevices() }
    var address by rememberSaveable { mutableStateOf("") }
    var secret by remember { mutableStateOf("") } // never saved in instance state
    var lan by rememberSaveable { mutableStateOf(false) }
    var confirmUnpair by remember { mutableStateOf(false) }
    val rotatedOk = stringResource(R.string.devices_rotated)
    val rotatedFail = stringResource(R.string.devices_rotate_failed)

    val scanPrompt by vm.scanPrompt.collectAsStateWithLifecycle()
    val promptShown = scanPrompt && connection is Connection.Paired && !approval.active
    val join by vm.join.collectAsStateWithLifecycle()
    val deviceName = remember { "${Build.MANUFACTURER} ${Build.MODEL} (Launcher)" }
    val appVersion = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" }
    // Not connected yet: Devices opens with this phone's own QR code (once per visit; "Show QR code" reopens it).
    var joinOffered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(connection is Connection.Paired) {
        if (connection !is Connection.Paired && !joinOffered) { joinOffered = true; vm.showJoin() }
    }
    DisposableEffect(Unit) { onDispose { vm.hideScanPrompt(); vm.hideJoin(); vm.closeAdmin() } } // leaving Devices never leaves a popup armed
    val inviteShown = approval.inviting && approval.invite != null && connection is Connection.Paired
    val anyPopup = promptShown || join.visible || inviteShown
    // The page sinks behind a popup: a soft blur (Android 12+, ignored before) and no TalkBack focus.
    val blur by animateDpAsState(if (anyPopup) 12.dp else 0.dp, tween(Motion.MEDIUM), label = "devicesBlur")
    Box(Modifier.fillMaxSize()) {
    OverlaySurface(
        Modifier
            .imePadding()
            .then(if (blur > 0.dp) Modifier.blur(blur) else Modifier)
            .then(if (anyPopup) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
        PanelHeader(stringResource(R.string.cahangir_devices), onBack, stringResource(R.string.back))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            when (val c = connection) {
                is Connection.Paired -> if (approval.active) {
                    item { ApprovalPanel(vm) }
                } else {
                    item {
                        GlassCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.devices_connected), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                                StatusChip(stringResource(if (c.encryptedTransport) R.string.devices_encrypted else R.string.devices_unencrypted), emphasized = c.encryptedTransport)
                            }
                            Spacer(Modifier.height(Spacing.s))
                            Line(stringResource(R.string.devices_server), c.serverUrl)
                            Line(stringResource(R.string.devices_this_device), vm.deviceId)
                            Line(stringResource(R.string.status_last_sync), if (sync.lastSuccessAt > 0) formatAgo(sync.lastSuccessAt) else stringResource(R.string.status_never))
                            Spacer(Modifier.height(Spacing.m))
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                PillButton(stringResource(if (sync.running) R.string.status_syncing else R.string.status_sync_now), { vm.syncNow() })
                                OutlinePill(stringResource(R.string.devices_rotate), { vm.rotateToken { ok -> Toast.makeText(context, if (ok) rotatedOk else rotatedFail, Toast.LENGTH_SHORT).show() } })
                            }
                            Spacer(Modifier.height(Spacing.s))
                            OutlinePill(stringResource(R.string.devices_unpair), { confirmUnpair = true }, icon = CahangirIcons.Close)
                        }
                    }
                    // Shown unless the server reports it cannot do QR pairing (backend older than 4.2).
                    if (caps?.features?.get("qr_pairing") != false) item { AddDeviceCard(vm) }
                    // Admin mode (server 4.5+): the only way to remove a device from this phone.
                    if (caps?.features?.get("admin_mode") == true) item { AdminModeCard(vm) }
                    item { SectionLabel(stringResource(R.string.devices_others)) }
                    val list = devices
                    if (list == null) item { Text(stringResource(R.string.devices_loading), color = CahangirColors.TextSecondary) }
                    else items(list, key = { it.id }) { d ->
                        GlassCard(contentPadding = PaddingValues(Spacing.m)) {
                            Text(d.name + if (d.id == vm.deviceId) " · " + stringResource(R.string.devices_this_one) else "", style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                            Text(listOf(d.platform.ifEmpty { "?" }, if (d.lastSyncAt > 0) stringResource(R.string.devices_synced_ago, formatAgo(d.lastSyncAt)) else stringResource(R.string.status_never)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                        }
                    }
                }
                else -> {
                    if (c is Connection.AuthLost) item {
                        GlassCard { Text(stringResource(R.string.devices_auth_lost), color = CahangirColors.TextPrimary) }
                    }
                    item {
                        GlassCard {
                            Text(stringResource(R.string.devices_pair_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                            Text(stringResource(R.string.devices_pair_body), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                            Spacer(Modifier.height(Spacing.m))
                            CahangirField(address, { address = it; vm.clearPairResult() }, stringResource(R.string.devices_address_hint), uri = true)
                            Spacer(Modifier.height(Spacing.s))
                            CahangirField(secret, { secret = it; vm.clearPairResult() }, stringResource(R.string.devices_secret_hint), secret = true)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(lan, { lan = it }, colors = CheckboxDefaults.colors(checkedColor = CahangirColors.Accent))
                                Text(stringResource(R.string.devices_lan_consent), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                            }
                            result?.let { Text(pairMessage(it), style = MaterialTheme.typography.bodyMedium, color = if (it == PairResult.Ok) CahangirColors.Accent else CahangirColors.TextPrimary) }
                            Spacer(Modifier.height(Spacing.s))
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                PillButton(stringResource(if (busy) R.string.devices_pairing else R.string.devices_pair), {
                                    vm.pair(address, lan, secret, deviceName)
                                    secret = ""
                                })
                                OutlinePill(stringResource(R.string.join_open), { vm.showJoin() }, icon = CahangirIcons.Scan)
                            }
                        }
                    }
                }
            }
        }
    }
    ScanPromptPopup(
        visible = promptShown,
        onScan = {
            vm.hideScanPrompt()
            vm.openApproval()
            scanPairingCode(context, vm::onPairingCode, vm::scannerUnavailable)
        },
        onPaste = { vm.hideScanPrompt(); vm.openApproval() },
        onDismiss = vm::hideScanPrompt,
        onInvite = { vm.hideScanPrompt(); vm.startInvite() },
    )
    InvitePromptPopup(
        invite = if (inviteShown) approval.invite else null,
        onNewInvite = vm::startInvite,
        // Older server: the new phone now shows its own code; this phone scans it as before.
        onScanItsCode = { vm.closeApproval(); vm.openApproval(); scanPairingCode(context, vm::onPairingCode, vm::scannerUnavailable) },
        onClose = vm::closeApproval,
    )
    JoinPromptPopup(
        ui = join,
        onStart = { address, lan -> vm.startJoin(address, lan, deviceName, appVersion) },
        onChangeServer = vm::editJoinAddress,
        onUseCode = vm::hideJoin, // the pairing-code form is right behind the popup
        onDismiss = vm::hideJoin,
        onScanInvite = { scanPairingCode(context, { vm.onJoinScanned(it, deviceName, appVersion) }, vm::joinScannerUnavailable) },
        onConfirm = { vm.confirmJoin(deviceName, appVersion) },
        onRestart = vm::restartJoin,
    )
    }
    if (confirmUnpair) {
        AlertDialog(
            onDismissRequest = { confirmUnpair = false },
            containerColor = CahangirColors.SurfaceRaised,
            title = { Text(stringResource(R.string.devices_unpair_title)) },
            text = { Text(stringResource(R.string.devices_unpair_body) + if (sync.pending > 0) "\n\n" + stringResource(R.string.devices_unpair_pending, sync.pending) else "") },
            confirmButton = { TextButton(onClick = { confirmUnpair = false; vm.unpair(wipe = true) }) { Text(stringResource(R.string.devices_unpair_wipe)) } },
            dismissButton = { TextButton(onClick = { confirmUnpair = false; vm.unpair(wipe = false) }) { Text(stringResource(R.string.devices_unpair_keep)) } },
        )
    }
}

@Composable
private fun pairMessage(r: PairResult): String = when (r) {
    PairResult.Ok -> stringResource(R.string.pair_ok)
    PairResult.WrongSecret -> stringResource(R.string.pair_wrong_secret)
    PairResult.Unreachable -> stringResource(R.string.pair_unreachable)
    PairResult.Throttled -> stringResource(R.string.pair_throttled)
    PairResult.IncompatibleServer -> stringResource(R.string.pair_incompatible)
    is PairResult.BadAddress -> stringResource(when (r.problem) {
        ServerAddress.Problem.EMPTY, ServerAddress.Problem.INVALID, ServerAddress.Problem.UNSUPPORTED_SCHEME -> R.string.pair_bad_address
        ServerAddress.Problem.CREDENTIALS_IN_URL -> R.string.pair_credentials_in_url
        ServerAddress.Problem.PUBLIC_HTTP -> R.string.pair_public_http
        ServerAddress.Problem.LAN_HTTP_NEEDS_CONSENT -> R.string.pair_lan_consent
    })
}

/** Sync, server and alarm status. Everything shown is measured state, nothing is simulated. */
@Composable
fun StatusPage(vm: CahangirViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.onPageOpened(); vm.refreshStatus() }
    val connection by vm.connection.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val caps by vm.capabilities.collectAsStateWithLifecycle()
    val context = LocalContext.current
    OverlaySurface {
        PanelHeader(stringResource(R.string.cahangir_status), onBack, stringResource(R.string.back))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            item {
                GlassCard {
                    SectionLabel(stringResource(R.string.status_sync))
                    Line(stringResource(R.string.status_connection), stringResource(when (connection) {
                        is Connection.Paired -> R.string.status_paired
                        is Connection.AuthLost -> R.string.status_auth_lost
                        Connection.Local -> R.string.status_local
                    }))
                    Line(stringResource(R.string.status_last_sync), if (sync.lastSuccessAt > 0) formatAgo(sync.lastSuccessAt) else stringResource(R.string.status_never))
                    Line(stringResource(R.string.status_pending), sync.pending.toString())
                    if (sync.parked > 0) Line(stringResource(R.string.status_rejected), sync.parked.toString())
                    if (sync.lastConflicts > 0) Line(stringResource(R.string.status_conflicts), sync.lastConflicts.toString())
                    sync.lastProblem?.let { Line(stringResource(R.string.status_problem), stringResource(when (it) {
                        SyncProblem.OFFLINE -> R.string.problem_offline
                        SyncProblem.SERVER_ERROR -> R.string.problem_server
                        SyncProblem.RATE_LIMITED -> R.string.problem_rate
                        SyncProblem.OLD_SERVER -> R.string.problem_old_server
                        SyncProblem.AUTH_LOST -> R.string.status_auth_lost
                    })) }
                }
            }
            item {
                GlassCard {
                    SectionLabel(stringResource(R.string.status_reminders))
                    val notif = ReminderAlarms.notificationsAllowed(context)
                    val exact = ReminderAlarms.canExact(context)
                    Line(stringResource(R.string.status_notifications), stringResource(if (notif) R.string.status_allowed else R.string.status_blocked))
                    Line(stringResource(R.string.status_exact), stringResource(if (exact) R.string.status_exact_on else R.string.status_exact_off))
                    if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(Modifier.height(Spacing.s))
                        OutlinePill(stringResource(R.string.status_allow_exact), {
                            runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } // not every phone has this settings page
                        })
                    }
                    if (!notif) {
                        Spacer(Modifier.height(Spacing.s))
                        OutlinePill(stringResource(R.string.status_open_notification_settings), {
                            runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } // not every phone has this settings page
                        })
                    }
                }
            }
            item { PerformanceCard() }
            caps?.let { cp ->
                item {
                    GlassCard {
                        SectionLabel(stringResource(R.string.status_server))
                        Line(stringResource(R.string.status_server_version), cp.serverVersion)
                        Line(stringResource(R.string.status_contract), "v${cp.apiContract} · sync v${cp.syncProtocol} · schema ${cp.schemaVersion}")
                        Spacer(Modifier.height(Spacing.s))
                        for ((key, label) in listOf("ai_chat" to R.string.feature_ai, "google_calendar" to R.string.feature_calendar, "gmail" to R.string.feature_gmail, "speech_to_text" to R.string.feature_stt)) {
                            Line(stringResource(label), stringResource(if (cp.features[key] == true) R.string.status_available else R.string.status_not_available))
                        }
                    }
                }
            }
        }
    }
}

/** Memory and smoothness of the launcher as measured on this phone, ready to be copied and sent. */
@Composable
private fun PerformanceCard() {
    val context = LocalContext.current
    var again by remember { mutableStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val r by androidx.compose.runtime.produceState<FrameMeter.Reading?>(null, again) {
        while (true) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { FrameMeter.read() }
            kotlinx.coroutines.delay(3000)
        }
    }
    GlassCard {
        SectionLabel(stringResource(R.string.perf_title))
        val now = r
        if (now == null) Text(stringResource(R.string.perf_measuring), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
        else {
            Line(stringResource(R.string.perf_memory), stringResource(R.string.perf_mb, now.memory.total))
            Line(stringResource(R.string.perf_memory_parts), "${now.memory.java} / ${now.memory.native} / ${now.memory.graphics}")
            val probe = com.cahangir.launcher.core.system.MemoryProbe
            if (probe.atHome > 0) Line(stringResource(R.string.perf_memory_home), stringResource(R.string.perf_mb, probe.atHome))
            if (probe.away > 0) Line(stringResource(R.string.perf_memory_away), stringResource(R.string.perf_mb, probe.away))
            val use = com.cahangir.launcher.core.system.UseLog
            val front = use[com.cahangir.launcher.core.system.UseLog.What.FRONT_MS]
            if (front > 0) {
                Line(stringResource(R.string.perf_front), stringResource(R.string.perf_front_of, use.time(front), use[com.cahangir.launcher.core.system.UseLog.What.VISITS].toInt()))
                Line(stringResource(R.string.perf_still), use.time(use[com.cahangir.launcher.core.system.UseLog.What.STILL_MS]))
                Line(stringResource(R.string.perf_processor), use.time(use[com.cahangir.launcher.core.system.UseLog.What.CPU_FRONT_MS]) + " / " + use.time(use[com.cahangir.launcher.core.system.UseLog.What.CPU_BEHIND_MS]))
                if (use.currentInFront > 0) Line(stringResource(R.string.perf_current), stringResource(R.string.perf_ma, use.currentInFront))
                Line(stringResource(R.string.perf_anew), "${use[com.cahangir.launcher.core.system.UseLog.What.STARTS]} / ${use[com.cahangir.launcher.core.system.UseLog.What.SCREENS]}")
            }
            if (now.all.frames == 0) Text(stringResource(R.string.perf_no_frames), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted)
            else {
                Line(stringResource(R.string.perf_late), stringResource(R.string.perf_late_of, now.all.latePercent, now.all.frames))
                now.places.filter { it.second.frames >= 30 }.take(6).forEach { (k, s) -> Line(k.replaceFirstChar { it.uppercase() }, "%.1f%%".format(s.latePercent)) }
            }
            Spacer(Modifier.height(Spacing.m))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PillButton(stringResource(if (copied) R.string.perf_copied else R.string.perf_copy), {
                    scope.launch {
                        val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { FrameMeter.report(context, now) }
                        context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Cahangir", text))
                        copied = true
                    }
                })
                OutlinePill(stringResource(R.string.perf_reset), { FrameMeter.reset(); com.cahangir.launcher.core.system.UseLog.reset(); copied = false; again++ })
            }
            Spacer(Modifier.height(Spacing.s))
            Text(stringResource(R.string.perf_hint), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        }
    }
}

/** Memories synchronised from the server. Read-only on this device. */
@Composable
fun MemoryPage(vm: CahangirViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.onPageOpened() }
    val memories by vm.memories.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    OverlaySurface {
        PanelHeader(stringResource(R.string.cahangir_memory), onBack, stringResource(R.string.back))
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (memories.isEmpty()) item {
                EmptyState(CahangirIcons.Memory, stringResource(R.string.memory_empty),
                    stringResource(if (connection is Connection.Paired) R.string.memory_empty_paired else R.string.memory_empty_local))
            }
            items(memories, key = { it.id }) { m ->
                GlassCard(contentPadding = PaddingValues(Spacing.m)) {
                    Text(m.category, style = MaterialTheme.typography.labelMedium, color = CahangirColors.Accent)
                    Text(m.text, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                }
            }
        }
    }
}
