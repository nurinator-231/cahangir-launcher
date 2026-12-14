package com.cahangir.launcher.feature.cahangir

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.AdminMode
import com.cahangir.launcher.core.cahangir.AdminProblem
import com.cahangir.launcher.core.cahangir.CahangirApi
import com.cahangir.launcher.core.cahangir.OwnerProblem
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import kotlinx.coroutines.delay

/**
 * Devices page, admin mode (server 4.5+, capability `admin_mode`). Removing a device needs the owner sign-in AND admin
 * mode: the password again plus a single-use admin code made on the server (`python -m app.admin_code create`), or a
 * 2FA code. The server enforces every rule (admin mode, ≈5 min, bound to this phone's sign-in, never this phone itself);
 * this card only collects the proof and shows what the server answers.
 */
@Composable
fun AdminModeCard(vm: CahangirViewModel) {
    val ui by vm.admin.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) { when (ui.stage) {
        CahangirViewModel.AdminStage.OFF -> GlassCard {
            Text(stringResource(R.string.admin_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
            Spacer(Modifier.height(Spacing.xs))
            Text(stringResource(R.string.admin_off_body), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
            Spacer(Modifier.height(Spacing.m))
            OutlinePill(stringResource(R.string.admin_open), vm::openAdmin)
        }
        CahangirViewModel.AdminStage.SIGN_IN -> AdminSignIn(vm, ui)
        CahangirViewModel.AdminStage.PROOF -> AdminProof(vm, ui)
        CahangirViewModel.AdminStage.ON -> AdminOn(vm, ui)
    } }
}

@Composable
private fun AdminSignIn(vm: CahangirViewModel, ui: CahangirViewModel.AdminUi) {
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // never saved in instance state
    var code by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf(false) }
    GlassCard {
        Text(stringResource(R.string.admin_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(if (ui.mfa) R.string.approve_s_mfa else R.string.admin_sign_in_body), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        Spacer(Modifier.height(Spacing.m))
        CahangirField(user, { user = it }, stringResource(R.string.approve_username))
        Spacer(Modifier.height(Spacing.s))
        CahangirField(password, { password = it }, stringResource(R.string.approve_password), secret = true)
        if (ui.mfa) {
            Spacer(Modifier.height(Spacing.s))
            CahangirField(code, { code = it }, stringResource(if (recovery) R.string.approve_recovery else R.string.approve_code), secret = recovery)
            Text(stringResource(if (recovery) R.string.approve_use_code else R.string.approve_use_recovery), color = CahangirColors.Accent,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { recovery = !recovery; code = "" }.padding(vertical = Spacing.m))
        }
        (ui.signInProblem?.let { signInProblemText(it) } ?: ui.problem?.let { adminProblemText(it) })?.let { ProblemLine(it) }
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(if (ui.busy) R.string.approve_checking else R.string.approve_sign_in), {
                if (!ui.busy && user.isNotBlank() && password.isNotEmpty()) {
                    vm.adminSignIn(user, password, if (ui.mfa && !recovery) code else null, if (ui.mfa && recovery) code else null)
                }
            })
            OutlinePill(stringResource(R.string.approve_cancel), vm::closeAdmin)
        }
    }
}

@Composable
private fun AdminProof(vm: CahangirViewModel, ui: CahangirViewModel.AdminUi) {
    var password by remember { mutableStateOf("") } // never saved in instance state
    var code by remember { mutableStateOf("") }
    GlassCard {
        Text(stringResource(R.string.admin_proof_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(R.string.admin_proof_body), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        Spacer(Modifier.height(Spacing.m))
        CahangirField(password, { password = it }, stringResource(R.string.approve_password), secret = true)
        Spacer(Modifier.height(Spacing.s))
        CahangirField(code, { code = it }, stringResource(R.string.admin_code_field), secret = true)
        ui.problem?.let { ProblemLine(adminProblemText(it)) }
        Spacer(Modifier.height(Spacing.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            PillButton(stringResource(if (ui.busy) R.string.approve_checking else R.string.admin_turn_on), {
                if (!ui.busy && password.isNotEmpty() && code.isNotBlank()) {
                    vm.adminElevate(password, code)
                    password = ""; code = ""
                }
            })
            OutlinePill(stringResource(R.string.approve_cancel), vm::closeAdmin)
        }
    }
}

@Composable
private fun AdminOn(vm: CahangirViewModel, ui: CahangirViewModel.AdminUi) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ui.adminUntil) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val left = AdminMode.secondsLeft(ui.adminUntil, now)
    var confirm by remember { mutableStateOf<CahangirApi.RegistryDevice?>(null) }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.admin_on_title), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
            StatusChip(stringResource(R.string.admin_left, "%d:%02d".format(left / 60, left % 60)), emphasized = left > 30)
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(R.string.admin_on_body), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
        ui.removedName?.let {
            Spacer(Modifier.height(Spacing.s))
            Text(stringResource(R.string.admin_removed, it), color = CahangirColors.TextPrimary, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        ui.problem?.let { ProblemLine(adminProblemText(it)) }
        Spacer(Modifier.height(Spacing.m))
        OutlinePill(stringResource(R.string.admin_exit), vm::closeAdmin, icon = CahangirIcons.Close)
    }
    val list = ui.registry
    if (list == null) Text(stringResource(R.string.devices_loading), color = CahangirColors.TextSecondary)
    else list.forEach { d ->
        val mine = d.id == vm.deviceId
        GlassCard(contentPadding = PaddingValues(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name.ifBlank { d.id } + if (mine) " · " + stringResource(R.string.devices_this_one) else "",
                        style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
                    Text(listOf(d.platform.ifEmpty { "?" }, stringResource(if (d.revoked) R.string.admin_status_revoked else R.string.admin_status_active),
                        if (d.lastSeenAt > 0) formatAgo(d.lastSeenAt) else stringResource(R.string.status_never)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                }
                // The server refuses this phone anyway (409); here it is simply not offered.
                if (!mine) OutlinePill(stringResource(if (ui.removing == d.id) R.string.admin_removing else R.string.admin_remove),
                    { confirm = d }, icon = CahangirIcons.Trash, enabled = ui.removing == null)
            }
        }
    }
    confirm?.let { d ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = CahangirColors.SurfaceRaised,
            title = { Text(stringResource(R.string.admin_remove_title, d.name.ifBlank { d.id })) },
            text = { Text(stringResource(R.string.admin_remove_body)) },
            confirmButton = { TextButton(onClick = { confirm = null; vm.removeDevice(d) }) { Text(stringResource(R.string.admin_remove), color = CahangirColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.approve_cancel)) } },
        )
    }
}

@Composable
private fun ProblemLine(text: String) {
    Spacer(Modifier.height(Spacing.s))
    Text(text, color = CahangirColors.Danger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun signInProblemText(p: OwnerProblem): String = stringResource(when (p) {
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
private fun adminProblemText(p: AdminProblem): String = stringResource(when (p) {
    AdminProblem.WRONG_PROOF -> R.string.admin_p_wrong
    AdminProblem.SIGN_IN_NEEDED -> R.string.admin_p_sign_in
    AdminProblem.ADMIN_ENDED -> R.string.admin_p_ended
    AdminProblem.OWN_DEVICE -> R.string.admin_p_own
    AdminProblem.NOT_FOUND -> R.string.admin_p_gone
    AdminProblem.THROTTLED -> R.string.approve_p_throttled
    AdminProblem.OFFLINE -> R.string.approve_p_offline
    AdminProblem.NOT_PAIRED -> R.string.approve_p_not_paired
    AdminProblem.OLD_SERVER -> R.string.admin_p_old_server
    AdminProblem.FAILED -> R.string.approve_p_failed
})
