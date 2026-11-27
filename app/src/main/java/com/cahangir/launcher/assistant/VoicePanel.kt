package com.cahangir.launcher.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip

/**
 * Voice-unavailable state. Voice interaction is not connected yet, and this panel says exactly that.
 * It never records audio, never asks for the microphone permission (the app doesn't declare it) and
 * never shows a "listening" look: the microphone icon is static and muted.
 */
@Composable
fun VoicePanel(onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(Spacing.m)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}, // keep taps inside
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(Spacing.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).border(1.5.dp, CahangirColors.TextMuted.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(CahangirIcons.Mic, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(Spacing.m))
                Text(
                    stringResource(R.string.voice_title), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconAction(CahangirIcons.Close, stringResource(R.string.close), onDismiss, size = 40.dp)
            }
            Spacer(Modifier.height(Spacing.m))
            StatusChip(stringResource(R.string.voice_status))
            Spacer(Modifier.height(Spacing.s))
            Text(
                stringResource(R.string.voice_body),
                style = MaterialTheme.typography.bodyLarge,
                color = CahangirColors.TextSecondary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(Spacing.l))
            PillButton(stringResource(R.string.close), onDismiss, primary = false)
        }
    }
}
