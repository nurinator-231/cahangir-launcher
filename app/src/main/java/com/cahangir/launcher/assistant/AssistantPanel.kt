package com.cahangir.launcher.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.data.cahangir.CahangirRepository.ChatOutcome
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.cahangir.CahangirViewModel

/**
 * Text chat with Cahangir through the server's free-tier AI router. Privacy: the conversation lives in
 * memory only (not stored, cleared on unpair or Clear), and is sent only when the user presses Send.
 * When no free provider is available the panel says so; deterministic features never depend on it.
 */
@Composable
fun AssistantPanel(vm: CahangirViewModel, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { vm.onPageOpened() }
    val chat by vm.chat.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    var prompt by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(chat.messages.size) { if (chat.messages.isNotEmpty()) listState.animateScrollToItem(chat.messages.size - 1) }
    val send = { if (prompt.isNotBlank() && !chat.sending) { vm.send(prompt); prompt = "" } }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassCard(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(Spacing.m)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            shape = RoundedCornerShape(28.dp),
            contentPadding = PaddingValues(Spacing.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CahangirIcons.Sparkle, null, tint = CahangirColors.Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(Spacing.m))
                Text(stringResource(R.string.assistant_title), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary, modifier = Modifier.weight(1f))
                if (chat.messages.isNotEmpty()) IconAction(CahangirIcons.Trash, stringResource(R.string.chat_clear), vm::clearChat, size = 40.dp)
                IconAction(CahangirIcons.Close, stringResource(R.string.close), onDismiss, size = 40.dp)
            }
            if (chat.messages.isNotEmpty()) {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(vertical = Spacing.s), state = listState, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    items(chat.messages) { m ->
                        Text(
                            m.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (m.fromUser) CahangirColors.TextSecondary else CahangirColors.TextPrimary,
                            modifier = Modifier.fillMaxWidth().padding(start = if (m.fromUser) Spacing.xl else 0.dp, end = if (m.fromUser) 0.dp else Spacing.xl),
                        )
                    }
                }
            }
            val status = when {
                chat.sending -> stringResource(R.string.chat_thinking)
                connection !is Connection.Paired -> stringResource(R.string.chat_not_paired)
                else -> when (val p = chat.problem) {
                    null -> if (chat.messages.isEmpty()) stringResource(R.string.chat_privacy) else null
                    ChatOutcome.Offline -> stringResource(R.string.chat_offline)
                    is ChatOutcome.AiUnavailable -> stringResource(R.string.chat_ai_unavailable)
                    ChatOutcome.RateLimited -> stringResource(R.string.chat_rate_limited)
                    ChatOutcome.NotPaired -> stringResource(R.string.chat_not_paired)
                    else -> stringResource(R.string.chat_failed)
                }
            }
            status?.let {
                Spacer(Modifier.height(Spacing.s))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            Spacer(Modifier.height(Spacing.l))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirTextField(
                    value = prompt, onValueChange = { prompt = it }, placeholder = stringResource(R.string.assistant_placeholder),
                    leadingIcon = CahangirIcons.Chat, imeAction = ImeAction.Send, onImeAction = send, modifier = Modifier.weight(1f),
                )
                IconAction(CahangirIcons.Send, stringResource(R.string.assistant_send), send, tint = CahangirColors.OnAccent, background = CahangirColors.Accent,
                    enabled = connection is Connection.Paired && !chat.sending)
            }
        }
    }
}
