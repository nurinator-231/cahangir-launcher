package com.cahangir.launcher.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.Command
import com.cahangir.launcher.core.cahangir.Proposals
import com.cahangir.launcher.data.cahangir.CahangirRepository.ChatOutcome
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.KeyRow
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.SavedMark
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.feature.cahangir.ChatMessage
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import java.text.DateFormat
import java.util.Date

/**
 * The universal command input: one conversation for typed text and speech. A command is understood
 * (server pipeline when paired, the shared planner on this phone otherwise), questions are asked one at a time,
 * deletions, duplicates and time conflicts wait for a yes, and every reply says where the result is stored.
 * The conversation lives in memory only. [startWithVoice] opens straight into speech recognition.
 */
@Composable
fun AssistantPanel(
    vm: CahangirViewModel,
    onDismiss: () -> Unit,
    startWithVoice: Boolean = false,
    /** "WhatsApp-ı aç": opens the app on the phone at once; true when the words named an app (nothing is sent). */
    openApp: (String) -> Boolean = { false },
    /** The chat as a page of its own (its own card in Recents) instead of a card over another page. */
    asPage: Boolean = false,
) {
    LaunchedEffect(Unit) { vm.onPageOpened() }
    val chat by vm.chat.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    var prompt by rememberSaveable { mutableStateOf("") }
    var voiceProblem by remember { mutableStateOf<VoiceProblem?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(chat.messages.size) { if (chat.messages.isNotEmpty()) listState.animateScrollToItem(chat.messages.size - 1) }
    // A spoken question gets a spoken answer (the phone's TTS); typed questions stay silent.
    val speech = rememberSpeechOutput()
    LaunchedEffect(chat.messages.size) {
        val msgs = chat.messages
        val answer = msgs.lastOrNull()?.takeIf { !it.fromUser } ?: return@LaunchedEffect
        val asked = msgs.getOrNull(msgs.lastIndex - 1)
        if (asked?.fromUser == true && asked.voice) speech.speak(answer.text)
    }
    val send = { if (prompt.isNotBlank() && !chat.sending) { if (openApp(prompt)) onDismiss() else vm.send(prompt); prompt = "" } }
    val listen = rememberVoiceInput(
        onText = { voiceProblem = null; if (openApp(it)) onDismiss() else vm.send(it, Command.Channel.VOICE) },
        onProblem = { voiceProblem = it },
        // "WhatsApp-ı aç": as soon as the command is complete the app opens; no waiting for the silence.
        earlyFinish = { heard -> openApp(heard).also { opened -> if (opened) onDismiss() } },
    )
    val listening = listen.state
    var voiceStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(startWithVoice) { if (startWithVoice && !voiceStarted) { voiceStarted = true; listen() } }
    val pending = chat.pending
    val savedPhone = stringResource(R.string.command_saved_phone)
    val discarded = stringResource(R.string.command_discarded)

    Box(
        if (asPage) Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(CahangirColors.OverlayTop, CahangirColors.OverlayBottom)))
        else Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassCard(
            modifier = if (asPage) Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(Spacing.m)
            else Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(Spacing.m)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            shape = RoundedCornerShape(28.dp),
            // As a page of its own the conversation stands on the page's ground, not on a card.
            opacity = if (asPage && CahangirColors.Flat) 0f else 1f,
            contentPadding = PaddingValues(Spacing.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.command_title), style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() })
                if (chat.messages.isNotEmpty()) IconAction(CahangirIcons.Trash, stringResource(R.string.chat_clear), vm::clearChat, size = 40.dp)
                IconAction(CahangirIcons.Close, stringResource(R.string.close), onDismiss, size = 40.dp)
            }
            if (chat.messages.isEmpty()) {
                Spacer(Modifier.height(Spacing.s))
                Text(stringResource(R.string.command_hint), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                if (asPage) Spacer(Modifier.weight(1f))
            } else {
                LazyColumn((if (asPage) Modifier.weight(1f) else Modifier.heightIn(max = 420.dp)).fillMaxWidth().padding(vertical = Spacing.s), state = listState,
                    verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                    itemsIndexed(chat.messages) { i, m ->
                        val last = i == chat.messages.lastIndex
                        if (m.fromUser) UserLine(m) else ReplyBlock(m, interactive = last && !chat.sending, vm = vm,
                            paired = connection is Connection.Paired, savedPhone = savedPhone, discarded = discarded)
                    }
                }
            }
            val status = when {
                chat.sending -> stringResource(R.string.command_working)
                voiceProblem == VoiceProblem.NO_RECOGNIZER -> stringResource(R.string.voice_no_recognizer)
                voiceProblem == VoiceProblem.NOTHING_HEARD -> stringResource(R.string.voice_nothing_heard)
                chat.problem is ChatOutcome.AiUnavailable -> stringResource(R.string.chat_ai_unavailable)
                chat.problem == ChatOutcome.Offline -> stringResource(R.string.chat_offline)
                chat.problem == ChatOutcome.RateLimited -> stringResource(R.string.chat_rate_limited)
                chat.problem != null -> stringResource(R.string.chat_failed)
                pending?.status == Command.Status.CLARIFY -> stringResource(R.string.command_answer_hint)
                else -> null
            }
            listening?.let { l ->
                Spacer(Modifier.height(Spacing.s))
                ListeningRow(l, onDone = listen::done, onStop = listen::stop)
            }
            status?.takeIf { listening == null }?.let {
                Spacer(Modifier.height(Spacing.s))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            Spacer(Modifier.height(Spacing.l))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirTextField(
                    value = prompt, onValueChange = { prompt = it },
                    placeholder = stringResource(if (pending?.status == Command.Status.CLARIFY) R.string.command_placeholder_answer else R.string.command_placeholder),
                    leadingIcon = CahangirIcons.Chat, imeAction = ImeAction.Send, onImeAction = send, modifier = Modifier.weight(1f),
                )
                if (prompt.isBlank()) IconAction(CahangirIcons.Mic, stringResource(R.string.command_speak), { voiceProblem = null; listen() }, enabled = !chat.sending,
                    tint = CahangirColors.OnAccent, background = CahangirColors.Accent)
                else IconAction(CahangirIcons.Send, stringResource(R.string.assistant_send), send, tint = CahangirColors.OnAccent, background = CahangirColors.Accent,
                    enabled = !chat.sending)
            }
        }
    }
}

/**
 * While Cahangir listens: the words heard so far, a quiet level meter (five bars, the theme accent, no glow) and two
 * keys. Listening ends by itself when you stop talking; "Done" ends it now, "Stop" drops it.
 */
@Composable
private fun ListeningRow(l: Listening, onDone: () -> Unit, onStop: () -> Unit) {
    Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(24.dp)) {
            val heights = listOf(0.45f, 0.75f, 1f, 0.75f, 0.45f)
            heights.forEach { h ->
                Box(Modifier.size(width = 4.dp, height = (6f + 18f * h * l.level.coerceIn(0.15f, 1f)).dp)
                    .background(CahangirColors.Accent, RoundedCornerShape(2.dp)))
            }
        }
        Text(l.heard.ifBlank { stringResource(if (l.ending) R.string.voice_understanding else R.string.voice_listening) },
            style = MaterialTheme.typography.bodyMedium, color = if (l.heard.isBlank()) CahangirColors.TextSecondary else CahangirColors.TextPrimary,
            maxLines = 2, modifier = Modifier.weight(1f))
        if (l.heard.isNotBlank()) com.cahangir.launcher.designsystem.OutlinePill(stringResource(R.string.voice_done), onDone)
        IconAction(CahangirIcons.Close, stringResource(R.string.voice_stop), onStop, size = 40.dp)
    }
}

@Composable
private fun UserLine(m: ChatMessage) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (m.voice) {
            Icon(CahangirIcons.Mic, stringResource(R.string.command_spoken), tint = CahangirColors.TextMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(Spacing.xs))
        }
        Text(m.text, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary, modifier = Modifier.widthIn(max = 280.dp))
    }
}

/** Cahangir's answer: the sentence, then (when something was made or is proposed) a raised slip with the facts. */
@Composable
private fun ReplyBlock(m: ChatMessage, interactive: Boolean, vm: CahangirViewModel, paired: Boolean, savedPhone: String, discarded: String) {
    val r = m.reply
    Column(Modifier.fillMaxWidth().padding(end = Spacing.xl)) {
        Text(m.text, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary)
        if (m.ai) Text(stringResource(R.string.command_ai_note), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextMuted)
        if (r == null) return@Column
        r.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted) }
        val offline = r.offline
        // Several things from one message: shown (and editable) before saving, tappable after.
        var edited by remember(r) { mutableStateOf(r.items) }
        if (r.items.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.s))
            val editable = interactive && r.status == Command.Status.CONFIRM
            ItemsCard(if (editable) edited else r.items, editable,
                onEdit = { i, item -> edited = edited.toMutableList().also { it[i] = item } },
                onOpen = { item -> item.id?.let { vm.openItem(item.entity, it) } })
        } else if (r.title != null || offline != null || r.preview.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.s))
            // A created task or reminder opens on tap (its edit dialog); a meeting opens the plan.
            val open = r.id?.takeIf { r.saved != Command.Saved.NONE && r.entity in OPENABLE }?.let { id -> { vm.openItem(r.entity!!, id) } }
            Slip(r, offline, open)
        }
        when (r.saved) {
            Command.Saved.SERVER -> { Spacer(Modifier.height(Spacing.s)); SavedMark(true, stringResource(R.string.command_saved_server)) }
            Command.Saved.PHONE -> { Spacer(Modifier.height(Spacing.s)); SavedMark(false, stringResource(R.string.command_saved_phone_mark)) }
            Command.Saved.NONE -> {}
        }
        if (!interactive) return@Column
        when (r.status) {
            Command.Status.CLARIFY -> if (r.options.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.s))
                KeyRow { r.options.forEach { o -> Keycap(o, onClick = { vm.answer(o) }) } }
            }
            Command.Status.CONFIRM -> {
                Spacer(Modifier.height(Spacing.m))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    if (r.items.isNotEmpty()) PillButton(stringResource(R.string.command_items_yes),
                        { vm.confirmItems(edited) }, enabled = edited.all { it.complete })
                    else PillButton(stringResource(R.string.command_yes), { vm.answer(Command.YES) })
                    PillButton(stringResource(R.string.cancel), { vm.discardPending(discarded) }, primary = false)
                }
            }
            Command.Status.OFFLINE_PREVIEW -> {
                Spacer(Modifier.height(Spacing.m))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    PillButton(stringResource(R.string.command_save_phone), { vm.saveOfflinePreview(true, savedPhone) })
                    PillButton(stringResource(R.string.cancel), { vm.discardPending(discarded) }, primary = false)
                }
            }
            Command.Status.REJECTED -> if (paired) {
                Spacer(Modifier.height(Spacing.s))
                val asked = vm.chat.value.messages.lastOrNull { it.fromUser }?.text
                if (asked != null) OutlinePill(stringResource(R.string.command_ask_ai), { vm.askAi(asked) }, icon = CahangirIcons.Sparkle)
            }
            else -> {}
        }
    }
}

/**
 * The slip: a raised glass card with the item's name set large and its facts as aligned label/value lines.
 * The category sits as a quiet word on the right of the title, not as a coloured badge.
 */
private val OPENABLE = setOf("tasks", "reminders", "events")

@Composable
private fun Slip(r: Command.Reply, offline: Proposals.Result?, onOpen: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(Radii.small)
    Column(Modifier.fillMaxWidth().glass(shape, level = GlassLevel.Raised).clip(shape)
        .then(if (onOpen != null) Modifier.clickable(onClickLabel = stringResource(R.string.command_open_item), onClick = onOpen) else Modifier)
        .padding(horizontal = Spacing.l, vertical = Spacing.m)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(r.title ?: "", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = CahangirColors.TextPrimary,
                modifier = Modifier.weight(1f))
            r.category?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = CahangirColors.Accent) }
            if (onOpen != null) Icon(CahangirIcons.ChevronRight, null, tint = CahangirColors.TextMuted, modifier = Modifier.padding(start = Spacing.xs).size(18.dp))
        }
        val lines = if (offline != null) offline.items.map { (if (it is Proposals.TaskProposal) "task" else "reminder") to describe(it) }
        else r.preview.map { it.key to it.value }
        if (lines.isNotEmpty()) Spacer(Modifier.height(Spacing.s))
        lines.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(previewLabel(k), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, modifier = Modifier.width(92.dp))
                Text(v, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun previewLabel(key: String): String = stringResource(when (key) {
    "date" -> R.string.preview_date
    "time" -> R.string.preview_time
    "duration" -> R.string.preview_duration
    "status" -> R.string.preview_status
    "notify" -> R.string.preview_notify
    "task" -> R.string.preview_task
    "reminder" -> R.string.preview_reminder
    "count" -> R.string.preview_count
    else -> R.string.preview_also
})

private fun describe(item: Proposals.Item): String = when (item) {
    is Proposals.TaskProposal -> item.title + (item.deadline?.let { " · " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) } ?: "")
    is Proposals.ReminderProposal -> item.title + " · " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.due))
}
