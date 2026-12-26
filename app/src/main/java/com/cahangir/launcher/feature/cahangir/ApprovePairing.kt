package com.cahangir.launcher.feature.cahangir

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.ApprovalProblem
import com.cahangir.launcher.core.cahangir.CahangirApi
import com.cahangir.launcher.core.cahangir.OwnerProblem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.MenuRow
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.delay

/**
 * Starts Google's code scanner (ML Kit, runs in Google Play services: the launcher needs no CAMERA permission and
 * never sees camera frames). Only QR codes; the camera is open only while the scanner screen is shown.
 */
fun scanPairingCode(context: Context, onCode: (String?) -> Unit, onUnavailable: () -> Unit) {
    // Whatever goes wrong inside Google's scanner stays there: the code can always be pasted instead, and home goes on.
    runCatching {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        val scanner = GmsBarcodeScanning.getClient(context, options)
        scanner.startScan()
            .addOnSuccessListener { onCode(it.rawValue) }
            .addOnFailureListener {
                android.util.Log.w("CahangirScan", "scanner failed", it)
                onUnavailable()
                // Ask Play services to fetch the scanner module so the next attempt works.
                runCatching { ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(scanner).build()) }
            }
    }.onFailure { android.util.Log.e("CahangirScan", "scanner could not start", it); onUnavailable() }
}

/** Entry point on the Devices page (only when this phone is paired): "Add a device" opens the glass scan popup. */
@Composable
fun AddDeviceCard(vm: CahangirViewModel) {
    MenuRow(CahangirIcons.Scan, stringResource(R.string.approve_add_title), vm::showScanPrompt, subtitle = stringResource(R.string.approve_add_sub))
}

/** Replaces the Devices list while a pairing request is being reviewed. */
@Composable
fun ApprovalPanel(vm: CahangirViewModel) {
    val s by vm.approval.collectAsStateWithLifecycle()
    val context = LocalContext.current
    BackHandler(enabled = s.active) { vm.closeApproval() }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        val d = s.details
        when {
            // Invite a phone: sign-in and problems here; the invite itself is the glass popup (InvitePrompt.kt).
            s.inviting && s.problem != null -> ProblemCard(s.problem!!, onAgain = vm::startInvite, onClose = vm::closeApproval)
            s.inviting && s.signIn -> OwnerSignInCard(vm, s.mfa, s.busy, s.signInProblem)
            s.inviting -> GlassCard { Text(stringResource(R.string.invite_preparing), color = CahangirColors.TextSecondary) }
            s.decided != null -> DecidedCard(s.decided == true, d?.deviceName ?: "", onAgain = {
                vm.openApproval(); scanPairingCode(context, vm::onPairingCode, vm::scannerUnavailable)
            }, onClose = vm::closeApproval)
            s.problem != null -> ProblemCard(s.problem!!, onAgain = {
                vm.openApproval(); scanPairingCode(context, vm::onPairingCode, vm::scannerUnavailable)
            }, onClose = vm::closeApproval)
            s.ref == null -> PasteCard(vm, s.notACahangirCode, s.scannerUnavailable)
            s.signIn -> OwnerSignInCard(vm, s.mfa, s.busy, s.signInProblem)
            d != null -> ReviewCards(vm, d, s.busy)
            else -> GlassCard { Text(stringResource(R.string.approve_checking), color = CahangirColors.TextSecondary) }
        }
    }
}

@Composable
private fun PasteCard(vm: CahangirViewModel, notCahangir: Boolean, unavailable: Boolean) {
    var text by remember { mutableStateOf("") }
    val context = LocalContext.current
    GlassCard {
        Text(stringResource(R.string.approve_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        if (notCahangir || unavailable) {
            Spacer(Modifier.height(Spacing.s))
            Text(stringResource(if (notCahangir) R.string.approve_not_cahangir else R.string.approve_scanner_unavailable),
                color = CahangirColors.Danger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Spacer(Modifier.height(Spacing.m))
        CahangirField(text, { text = it }, stringResource(R.string.approve_paste_hint), uri = true)
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(R.string.approve_paste_go), { vm.onPairingCode(text) })
            OutlinePill(stringResource(R.string.approve_scan), { scanPairingCode(context, vm::onPairingCode, vm::scannerUnavailable) }, icon = CahangirIcons.Scan)
            OutlinePill(stringResource(R.string.approve_cancel), vm::closeApproval)
        }
    }
}

@Composable
private fun OwnerSignInCard(vm: CahangirViewModel, mfa: Boolean, busy: Boolean, problem: OwnerProblem?) {
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // never saved in instance state
    var code by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf(false) }
    GlassCard {
        Text(stringResource(R.string.approve_sign_in_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        Spacer(Modifier.height(Spacing.s))
        Text(stringResource(if (mfa) R.string.approve_s_mfa else R.string.approve_sign_in_body), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        Spacer(Modifier.height(Spacing.m))
        CahangirField(user, { user = it }, stringResource(R.string.approve_username))
        Spacer(Modifier.height(Spacing.s))
        CahangirField(password, { password = it }, stringResource(R.string.approve_password), secret = true)
        if (mfa) {
            Spacer(Modifier.height(Spacing.s))
            CahangirField(code, { code = it }, stringResource(if (recovery) R.string.approve_recovery else R.string.approve_code), secret = recovery)
            Text(stringResource(if (recovery) R.string.approve_use_code else R.string.approve_use_recovery), color = CahangirColors.Accent,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { recovery = !recovery; code = "" }.padding(vertical = Spacing.m))
        }
        problem?.let {
            Spacer(Modifier.height(Spacing.s))
            Text(ownerProblemText(it), color = CahangirColors.Danger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(if (busy) R.string.approve_checking else R.string.approve_sign_in), {
                if (!busy && user.isNotBlank() && password.isNotEmpty()) {
                    vm.ownerSignIn(user, password, if (mfa && !recovery) code else null, if (mfa && recovery) code else null)
                }
            })
            OutlinePill(stringResource(R.string.approve_cancel), vm::closeApproval)
        }
    }
}

@Composable
private fun ReviewCards(vm: CahangirViewModel, d: CahangirApi.PairingDetails, busy: Boolean) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(d.requestId) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    var chosen by remember(d.requestId) { mutableStateOf(d.scopes.map { it.scope }.toSet()) }
    var name by remember(d.requestId) { mutableStateOf(d.deviceName) }
    val left = ((d.expiresAt - now) / 1000).coerceAtLeast(0)
    val expired = left == 0L
    GlassCard {
        Text(stringResource(R.string.approve_wants_to_join).uppercase(), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted)
        Spacer(Modifier.height(Spacing.xs))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.deviceName, style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
            StatusChip(stringResource(R.string.approve_expires, "%d:%02d".format(left / 60, left % 60)), emphasized = left > 30)
        }
        Spacer(Modifier.height(Spacing.m))
        Detail(stringResource(R.string.approve_fingerprint), d.fingerprintShort, mono = true, hint = stringResource(R.string.approve_fingerprint_hint))
        Detail(stringResource(R.string.approve_app), listOf(d.appId, d.appVersion).filter { it.isNotBlank() }.joinToString(" · "))
        Detail(stringResource(R.string.approve_platform), d.platform.ifBlank { "—" })
        Detail(stringResource(R.string.approve_device_id), d.deviceId, mono = true)
        Detail(stringResource(R.string.approve_from), d.requesterIp, mono = true)
        d.existing?.let {
            Spacer(Modifier.height(Spacing.s))
            Text(stringResource(if (it.sameKey) R.string.approve_existing_same else R.string.approve_existing, it.name),
                color = CahangirColors.Danger, style = MaterialTheme.typography.bodyMedium)
        }
    }
    GlassCard {
        SectionLabel(stringResource(R.string.approve_permissions))
        if (d.scopes.isEmpty()) Text(stringResource(R.string.approve_no_permissions), color = CahangirColors.TextSecondary)
        d.scopes.forEach { sc ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(enabled = !busy && !expired, role = Role.Checkbox) { chosen = if (sc.scope in chosen) chosen - sc.scope else chosen + sc.scope }) {
                Checkbox(sc.scope in chosen, null, colors = CheckboxDefaults.colors(checkedColor = CahangirColors.Accent))
                Column(Modifier.weight(1f)) {
                    Text(scopeLabel(sc.scope), color = CahangirColors.TextPrimary, style = MaterialTheme.typography.bodyLarge)
                    Text(sc.description, color = CahangirColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(Spacing.m))
        Text(stringResource(R.string.approve_name), color = CahangirColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(Spacing.xs))
        CahangirField(name, { name = it.take(80) }, d.deviceName)
        Spacer(Modifier.height(Spacing.l))
        if (expired) {
            Text(stringResource(R.string.approve_p_expired), color = CahangirColors.Danger)
            Spacer(Modifier.height(Spacing.s))
            OutlinePill(stringResource(R.string.approve_close), vm::closeApproval)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PillButton(stringResource(if (busy) R.string.approve_checking else R.string.approve_approve), { if (!busy) vm.decide(true, chosen, name) })
                OutlinePill(stringResource(R.string.approve_reject), { if (!busy) vm.decide(false, emptyList(), null) }, icon = CahangirIcons.Close, enabled = !busy)
            }
            Spacer(Modifier.height(Spacing.s))
            OutlinePill(stringResource(R.string.approve_cancel), vm::closeApproval, enabled = !busy)
        }
    }
}

@Composable
private fun Detail(label: String, value: String, mono: Boolean = false, hint: String? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.xs).semantics(mergeDescendants = true) { contentDescription = "$label: $value" }) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
        Text(value, style = MaterialTheme.typography.bodyLarge.let { if (mono) it.copy(fontFamily = FontFamily.Monospace) else it },
            color = if (mono && hint != null) CahangirColors.Accent else CahangirColors.TextPrimary)
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary) }
    }
}

@Composable
private fun DecidedCard(approved: Boolean, name: String, onAgain: () -> Unit, onClose: () -> Unit) {
    GlassCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(stringResource(if (approved) R.string.approve_done_title else R.string.approve_rejected_title), style = MaterialTheme.typography.titleLarge,
            color = if (approved) CahangirColors.Accent else CahangirColors.TextPrimary)
        Spacer(Modifier.height(Spacing.s))
        Text(stringResource(if (approved) R.string.approve_done_body else R.string.approve_rejected_body, name), color = CahangirColors.TextSecondary)
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(R.string.approve_close), onClose)
            OutlinePill(stringResource(R.string.approve_again), onAgain, icon = CahangirIcons.Scan)
        }
    }
}

@Composable
private fun ProblemCard(p: ApprovalProblem, onAgain: () -> Unit, onClose: () -> Unit) {
    GlassCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
        Text(approvalProblemText(p), color = if (p == ApprovalProblem.FINGERPRINT_MISMATCH) CahangirColors.Danger else CahangirColors.TextPrimary,
            style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(R.string.approve_again), onAgain)
            OutlinePill(stringResource(R.string.approve_close), onClose)
        }
    }
}

@Composable
private fun scopeLabel(scope: String): String = when (scope) {
    "sync" -> stringResource(R.string.scope_sync)
    "ai" -> stringResource(R.string.scope_ai)
    "devices.read" -> stringResource(R.string.scope_devices_read)
    "p2p" -> stringResource(R.string.scope_p2p)
    else -> scope
}

@Composable
private fun ownerProblemText(p: OwnerProblem): String = stringResource(when (p) {
    OwnerProblem.WRONG_CREDENTIALS -> R.string.approve_s_wrong
    OwnerProblem.MFA_REQUIRED -> R.string.approve_s_mfa
    OwnerProblem.WRONG_CODE -> R.string.approve_s_code
    OwnerProblem.THROTTLED -> R.string.approve_p_throttled
    OwnerProblem.OFFLINE -> R.string.approve_p_offline
    OwnerProblem.NOT_PAIRED -> R.string.approve_p_not_paired
    OwnerProblem.OLD_SERVER -> R.string.approve_p_old_server
    OwnerProblem.FAILED -> R.string.approve_p_failed
})

@Composable
private fun approvalProblemText(p: ApprovalProblem): String = stringResource(when (p) {
    ApprovalProblem.EXPIRED -> R.string.approve_p_expired
    ApprovalProblem.INVALID -> R.string.approve_p_invalid
    ApprovalProblem.ALREADY_DECIDED -> R.string.approve_p_decided
    ApprovalProblem.FINGERPRINT_MISMATCH -> R.string.approve_p_fingerprint
    ApprovalProblem.OFFLINE -> R.string.approve_p_offline
    ApprovalProblem.THROTTLED -> R.string.approve_p_throttled
    ApprovalProblem.NOT_PAIRED -> R.string.approve_p_not_paired
    ApprovalProblem.OLD_SERVER -> R.string.approve_p_old_server
    ApprovalProblem.SIGN_IN_NEEDED, ApprovalProblem.FAILED -> R.string.approve_p_failed
})
