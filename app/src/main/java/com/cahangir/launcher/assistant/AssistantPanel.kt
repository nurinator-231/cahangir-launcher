package com.cahangir.launcher.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.Spacing

/** Bottom panel for the Cahangir assistant. Phase 1: UI + offline boundary only. */
@Composable
fun AssistantPanel(replyRes: Int?, onAsk: (String) -> Unit, onDismiss: () -> Unit) {
    var prompt by rememberSaveable { mutableStateOf("") }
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
                .imePadding()
                .padding(Spacing.m)
                // Consume taps so they don't dismiss the panel.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            shape = RoundedCornerShape(28.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CahangirIcons.Sparkle, null, tint = CahangirColors.Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(Spacing.m))
                Text(stringResource(R.string.assistant_title), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                IconAction(CahangirIcons.Close, stringResource(R.string.close), onDismiss, size = 40.dp)
            }
            Spacer(Modifier.height(Spacing.s))
            Text(
                stringResource(replyRes ?: R.string.assistant_status_offline),
                style = MaterialTheme.typography.bodyMedium,
                color = CahangirColors.TextSecondary,
            )
            Spacer(Modifier.height(Spacing.l))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = stringResource(R.string.assistant_placeholder),
                    leadingIcon = CahangirIcons.Mic,
                    imeAction = ImeAction.Send,
                    onImeAction = { onAsk(prompt) },
                    modifier = Modifier.weight(1f),
                )
                IconAction(
                    CahangirIcons.Send, stringResource(R.string.assistant_send), { onAsk(prompt) },
                    tint = CahangirColors.OnAccent, background = CahangirColors.Accent,
                )
            }
        }
    }
}
