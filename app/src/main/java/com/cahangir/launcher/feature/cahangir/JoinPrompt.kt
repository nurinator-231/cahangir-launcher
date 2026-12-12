package com.cahangir.launcher.feature.cahangir

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.JoinProblem
import com.cahangir.launcher.core.cahangir.QrMatrix
import com.cahangir.launcher.core.cahangir.SelfPairing
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.cahangir.CahangirViewModel.JoinStage
import com.cahangir.launcher.feature.cahangir.CahangirViewModel.JoinUi
import kotlinx.coroutines.delay

/*
 * The other half of QR pairing: this phone is not connected yet, so Devices opens this popup and the phone shows
 * ITS OWN QR code. A connected device (Devices › Add a device) scans it and approves; this phone waits, signed, and
 * receives its credential. Same glass shell as the scan popup (ScanPrompt.kt). Protocol: core/cahangir/SelfPairing.kt.
 */

object JoinPromptTags {
    const val POPUP = "join-prompt"
    const val SCRIM = "join-prompt-scrim"
}

@Composable
fun JoinPromptPopup(
    ui: JoinUi,
    onStart: (address: String, lan: Boolean) -> Unit,
    onChangeServer: () -> Unit,
    onUseCode: () -> Unit,
    onDismiss: () -> Unit,
    onScanInvite: () -> Unit = {},
    onConfirm: () -> Unit = {},
    onRestart: () -> Unit = {},
) {
    val title = stringResource(
        when (ui.stage) {
            JoinStage.CONFIRM -> R.string.join_confirm_title
            JoinStage.CONNECTING -> R.string.join_connecting
            JoinStage.WAITING -> R.string.join_scan_title
            JoinStage.EXPIRED -> R.string.join_expired_title
            JoinStage.REJECTED -> R.string.join_rejected_title
            JoinStage.CONNECTED -> R.string.join_connected_title
            else -> R.string.join_title
        },
    )
    // A connected phone closes the popup on its own after a moment; Back and "Done" close it at once.
    if (ui.visible && ui.stage == JoinStage.CONNECTED) LaunchedEffect(Unit) { delay(2_400); onDismiss() }

    GlassPopup(ui.visible, title, onDismiss, JoinPromptTags.POPUP, JoinPromptTags.SCRIM) { accent, companion ->
        val code = remember(ui.request?.requestId) { ui.request?.let { QrMatrix.encode(it.qrPayload) } }
        when (ui.stage) {
            JoinStage.WAITING, JoinStage.EXPIRED -> Viewfinder(accent, companion, code = code, dim = if (ui.stage == JoinStage.EXPIRED) 1f else 0f, side = 236.dp)
            JoinStage.CONNECTED -> Viewfinder(accent, companion, done = true)
            else -> Viewfinder(accent, companion)
        }
        Spacer(Modifier.height(Spacing.xl))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Spacer(Modifier.height(Spacing.s))
        when (ui.stage) {
            JoinStage.START -> {
                Body(stringResource(R.string.join_start_body))
                ui.problem?.let { Problem(it) }
                Spacer(Modifier.height(Spacing.xl))
                LitKey(stringResource(R.string.join_scan_invite), onScanInvite, accent, companion)
                Spacer(Modifier.height(Spacing.m))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Keycap(stringResource(R.string.join_enter_address), onChangeServer, Modifier.weight(1f), fill = true)
                    Keycap(stringResource(R.string.scan_prompt_later), onDismiss, Modifier.weight(1f), fill = true)
                }
            }
            JoinStage.CONFIRM, JoinStage.CONNECTING -> {
                val connecting = ui.stage == JoinStage.CONNECTING
                Body(stringResource(R.string.join_confirm_body))
                Spacer(Modifier.height(Spacing.m))
                // The address the code points at, shown before anything is sent to it.
                Text(ui.link?.serverUrl ?: "", style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                    color = CahangirColors.TextPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Spacing.xl))
                LitKey(stringResource(if (connecting) R.string.join_connecting else R.string.join_join), { if (!connecting) onConfirm() }, accent, companion, icon = null)
                Spacer(Modifier.height(Spacing.m))
                Keycap(stringResource(R.string.approve_cancel), onRestart, Modifier.fillMaxWidth(), fill = true, enabled = !connecting)
            }
            JoinStage.ADDRESS -> AddressStage(ui, accent, companion, onStart, onUseCode, onDismiss)
            JoinStage.PREPARING -> {
                Body(stringResource(R.string.join_preparing))
                Spacer(Modifier.height(Spacing.xl))
                Keycap(stringResource(R.string.scan_prompt_later), onDismiss, Modifier.fillMaxWidth(), fill = true)
            }
            JoinStage.WAITING -> WaitingStage(ui, onChangeServer, onDismiss)
            JoinStage.EXPIRED -> Retry(R.string.join_expired_body, R.string.join_new_code, accent, companion, { onStart(ui.address, ui.lan) }, onDismiss)
            JoinStage.REJECTED -> Retry(R.string.join_rejected_body, R.string.join_try_again, accent, companion, { onStart(ui.address, ui.lan) }, onDismiss)
            JoinStage.CONNECTED -> {
                Body(stringResource(R.string.join_connected_body))
                Spacer(Modifier.height(Spacing.xl))
                LitKey(stringResource(R.string.join_done), onDismiss, accent, companion, icon = null)
            }
        }
    }
}

@Composable
private fun Problem(p: JoinProblem) {
    Spacer(Modifier.height(Spacing.s))
    Text(joinProblemText(p), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger, textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)

@Composable
private fun ColumnScope.AddressStage(
    ui: JoinUi, accent: Color, companion: Color,
    onStart: (String, Boolean) -> Unit, onUseCode: () -> Unit, onDismiss: () -> Unit,
) {
    var address by remember(ui.address) { mutableStateOf(ui.address) }
    var lan by remember(ui.lan) { mutableStateOf(ui.lan) }
    var needAddress by remember { mutableStateOf(false) } // "Show QR code" with an empty field says so, never nothing
    Body(stringResource(R.string.join_address_body))
    Spacer(Modifier.height(Spacing.l))
    CahangirField(address, { address = it; needAddress = false }, stringResource(R.string.devices_address_hint), Modifier.fillMaxWidth(), uri = true)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(lan, { lan = it }, colors = CheckboxDefaults.colors(checkedColor = CahangirColors.Accent))
        Text(stringResource(R.string.devices_lan_consent), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
    }
    if (needAddress) {
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(R.string.join_need_address), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    } else ui.problem?.let {
        Spacer(Modifier.height(Spacing.xs))
        Text(joinProblemText(it), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Spacer(Modifier.height(Spacing.l))
    LitKey(stringResource(R.string.join_show_code), { if (address.isBlank()) needAddress = true else onStart(address.trim(), lan) }, accent, companion)
    Spacer(Modifier.height(Spacing.m))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Keycap(stringResource(R.string.join_use_code), onUseCode, Modifier.weight(1f), fill = true)
        Keycap(stringResource(R.string.scan_prompt_later), onDismiss, Modifier.weight(1f), fill = true)
    }
}

@Composable
private fun WaitingStage(ui: JoinUi, onChangeServer: () -> Unit, onDismiss: () -> Unit) {
    val request = ui.request ?: return
    // Ticks once a second while the code is on screen (the popup is the only thing animating then).
    val secondsLeft by produceState(SelfPairing.secondsLeft(request.expiresAt, System.currentTimeMillis()), request.requestId) {
        while (value > 0) { delay(1_000); value = SelfPairing.secondsLeft(request.expiresAt, System.currentTimeMillis()) }
    }
    Body(stringResource(R.string.join_scan_body))
    if (request.fingerprintShort.isNotBlank()) {
        Spacer(Modifier.height(Spacing.l))
        Text(stringResource(R.string.join_key_label), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextMuted)
        Spacer(Modifier.height(Spacing.xs))
        // The approving device shows the same four groups: the owner compares them before approving.
        Text(request.fingerprintShort, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 1.5.sp),
            color = CahangirColors.TextPrimary)
    }
    Spacer(Modifier.height(Spacing.m))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.join_waiting), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
        Spacer(Modifier.width(Spacing.m))
        Text(stringResource(R.string.join_expires_in, SelfPairing.clock(secondsLeft)), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
    }
    Spacer(Modifier.height(Spacing.xl))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Keycap(stringResource(R.string.join_change_server), onChangeServer, Modifier.weight(1f), fill = true)
        Keycap(stringResource(R.string.scan_prompt_later), onDismiss, Modifier.weight(1f), fill = true)
    }
}

@Composable
private fun Retry(body: Int, action: Int, accent: Color, companion: Color, onRetry: () -> Unit, onDismiss: () -> Unit) {
    Body(stringResource(body))
    Spacer(Modifier.height(Spacing.xl))
    LitKey(stringResource(action), onRetry, accent, companion, icon = null)
    Spacer(Modifier.height(Spacing.m))
    Keycap(stringResource(R.string.scan_prompt_later), onDismiss, Modifier.fillMaxWidth(), fill = true)
}

@Composable
private fun joinProblemText(p: JoinProblem): String = stringResource(when (p) {
    JoinProblem.BAD_ADDRESS -> R.string.pair_bad_address
    JoinProblem.LAN_CONSENT -> R.string.pair_lan_consent
    JoinProblem.OFFLINE -> R.string.join_p_offline
    JoinProblem.THROTTLED -> R.string.pair_throttled
    JoinProblem.OLD_SERVER -> R.string.join_p_old_server
    JoinProblem.CLOCK -> R.string.join_p_clock
    JoinProblem.KEY_UNAVAILABLE -> R.string.join_p_key
    JoinProblem.FAILED -> R.string.join_p_failed
    JoinProblem.NOT_AN_INVITE -> R.string.join_p_not_invite
    JoinProblem.APPROVAL_CODE -> R.string.join_p_approval_code
    JoinProblem.SCANNER_UNAVAILABLE -> R.string.approve_scanner_unavailable
    JoinProblem.INVITE_INVALID -> R.string.join_p_invite_invalid
    JoinProblem.INVITE_USED -> R.string.join_p_invite_used
    JoinProblem.INVITE_EXPIRED -> R.string.join_p_invite_expired
    JoinProblem.DEVICE_EXISTS -> R.string.join_p_device_exists
})
