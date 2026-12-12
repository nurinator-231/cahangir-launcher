package com.cahangir.launcher.feature.cahangir

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.QrMatrix
import com.cahangir.launcher.core.cahangir.SelfPairing
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.cahangir.CahangirViewModel.InviteView
import kotlinx.coroutines.delay

/*
 * Devices › Add a device › Invite a phone, on a connected phone: after the owner signed in, this phone shows a QR code
 * with the server address and a single-use invite. The new phone scans it (Devices › Scan invite) and joins: one scan,
 * nothing to type there. Same glass shell as the other two popups.
 */

object InvitePromptTags {
    const val POPUP = "invite-prompt"
    const val SCRIM = "invite-prompt-scrim"
}

@Composable
fun InvitePromptPopup(
    invite: InviteView?,
    onNewInvite: () -> Unit,
    onScanItsCode: () -> Unit,
    onClose: () -> Unit,
) {
    val title = when {
        invite == null -> stringResource(R.string.invite_title)
        invite.joinedName != null -> if (invite.joinedName.isBlank()) stringResource(R.string.invite_joined_plain) else stringResource(R.string.invite_joined, invite.joinedName)
        invite.ended -> stringResource(R.string.invite_expired_title)
        else -> stringResource(R.string.invite_title)
    }
    // Keeps the last invite while the popup animates out, so the card does not empty itself on the way.
    val shown = remember { mutableStateOf(invite) }
    if (invite != null) shown.value = invite
    GlassPopup(invite != null, title, onClose, InvitePromptTags.POPUP, InvitePromptTags.SCRIM) { accent, companion ->
        val inv = shown.value ?: return@GlassPopup
        val code = remember(inv.qr) { QrMatrix.encode(inv.qr) }
        when {
            inv.joinedName != null -> Viewfinder(accent, companion, done = true)
            else -> Viewfinder(accent, companion, code = code, dim = if (inv.ended) 1f else 0f, side = 236.dp)
        }
        Spacer(Modifier.height(Spacing.xl))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Spacer(Modifier.height(Spacing.s))
        when {
            inv.joinedName != null -> {
                Body(stringResource(R.string.invite_joined_body))
                Spacer(Modifier.height(Spacing.xl))
                LitKey(stringResource(R.string.join_done), onClose, accent, companion, icon = null)
            }
            inv.ended -> {
                Body(stringResource(R.string.invite_expired_body))
                Spacer(Modifier.height(Spacing.xl))
                LitKey(stringResource(R.string.invite_new), onNewInvite, accent, companion, icon = null)
                Spacer(Modifier.height(Spacing.m))
                Keycap(stringResource(R.string.approve_close), onClose, Modifier.fillMaxWidth(), fill = true)
            }
            inv.inviteId == null -> { // server older than 4.3: two scans, still nothing to type
                Body(stringResource(R.string.invite_address_only_body))
                Spacer(Modifier.height(Spacing.xl))
                LitKey(stringResource(R.string.invite_scan_its_code), onScanItsCode, accent, companion)
                Spacer(Modifier.height(Spacing.m))
                Keycap(stringResource(R.string.approve_close), onClose, Modifier.fillMaxWidth(), fill = true)
            }
            else -> {
                val expiresAt = inv.expiresAt ?: 0L
                val left by produceState(SelfPairing.secondsLeft(expiresAt, System.currentTimeMillis()), inv.inviteId) {
                    while (value > 0) { delay(1_000); value = SelfPairing.secondsLeft(expiresAt, System.currentTimeMillis()) }
                }
                Body(stringResource(R.string.invite_body))
                Spacer(Modifier.height(Spacing.m))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.invite_waiting), style = MaterialTheme.typography.bodySmall, color = CahangirColors.Accent)
                    Spacer(Modifier.width(Spacing.m))
                    Text(stringResource(R.string.join_expires_in, SelfPairing.clock(left)), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                }
                Spacer(Modifier.height(Spacing.s))
                Text(stringResource(R.string.invite_trust), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(Spacing.xl))
                Keycap(stringResource(R.string.approve_cancel), onClose, Modifier.fillMaxWidth(), fill = true)
            }
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
