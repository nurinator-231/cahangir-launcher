package com.cahangir.launcher.feature.wake

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import com.cahangir.launcher.wake.WakeBus
import com.cahangir.launcher.wake.WakeMode
import com.cahangir.launcher.wake.WakeCalibration
import com.cahangir.launcher.wake.WakeMatcher
import com.cahangir.launcher.wake.WakePhrase
import com.cahangir.launcher.wake.WakeProfile
import com.cahangir.launcher.wake.WakeRecorder
import com.cahangir.launcher.wake.WakeSensitivity
import com.cahangir.launcher.wake.WakeService
import com.cahangir.launcher.wake.WakeState
import com.cahangir.launcher.wake.WakeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TOTAL = WakePhrase.entries.size * WakeCalibration.REPEATS

/**
 * "Hey Cahangir": teach the phone the three wake phrases (3 takes each, like Gemini's voice match), optionally
 * with a voiceprint so only your voice wakes it, test it, and turn listening on or off.
 * The microphone of the listening service is released while this page is open (see LauncherApp).
 */
@Composable
fun WakeSetupPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { WakeStore(context) }
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf(store.profile()) }
    var enabled by remember { mutableStateOf(store.enabled) }
    var micGranted by remember { mutableStateOf(WakeService.hasMicPermission(context)) }
    var modelReady by remember { mutableStateOf(store.speakerModelReady()) }
    var skipVoiceCheck by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<Float?>(null) }
    var downloadFailed by remember { mutableStateOf(false) }
    val takes = remember { mutableStateListOf<WakeCalibration.Recording?>().apply { repeat(TOTAL) { add(null) } } }
    var recording by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }
    var message by remember { mutableStateOf<String?>(null) }
    var enrolling by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val state by WakeBus.state.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(store.mode) }
    // Re-read when you come back from Android's settings.
    var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleResumeEffect(Unit) {
        canOverlay = Settings.canDrawOverlays(context)
        micGranted = WakeService.hasMicPermission(context)
        onPauseOrDispose { }
    }

    // Rebuilt when the voice model arrives, so new takes carry a voiceprint.
    val recorder = remember(modelReady) { WakeRecorder(context, store.speakerModel.takeIf { modelReady }) }
    DisposableEffect(recorder) { onDispose { recorder.close() } }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val sMsgShort = stringResource(R.string.wake_msg_length)
    val sMsgNothing = stringResource(R.string.wake_msg_nothing)
    val sMsgNoMic = stringResource(R.string.wake_msg_no_mic)
    val sMsgEngine = stringResource(R.string.wake_msg_engine)
    val sMsgRepeat = stringResource(R.string.wake_msg_repeat)
    val sTestYes = stringResource(R.string.wake_test_yes)
    val sTestNoPhrase = stringResource(R.string.wake_test_no_phrase)
    val sTestNoVoice = stringResource(R.string.wake_test_no_voice)

    fun problem(r: WakeRecorder.Result): String = when (r) {
        WakeRecorder.Result.NoMicrophone -> sMsgNoMic
        WakeRecorder.Result.EngineFailed -> sMsgEngine
        else -> sMsgNothing
    }

    fun recordNext() {
        val index = takes.indexOfFirst { it == null }
        if (index < 0 || recording) return
        recording = true
        message = null
        recorder.listen(onLevel = { level = it }) { r ->
            recording = false
            level = 0f
            if (r !is WakeRecorder.Result.Got) { message = problem(r); return@listen }
            if (!WakeCalibration.lengthOk(r.heard.seconds)) { message = sMsgShort; return@listen }
            takes[index] = WakeCalibration.Recording(index / WakeCalibration.REPEATS, r.heard.features, r.heard.embedding)
            if (takes.all { it != null }) {
                when (val out = WakeCalibration.build(takes.filterNotNull(), WakePhrase.entries.map { it.text }, System.currentTimeMillis(),
                    profile?.sensitivity ?: WakeSensitivity.NORMAL)) {
                    is WakeCalibration.Outcome.Ready -> {
                        store.save(out.profile)
                        profile = out.profile
                        enrolling = false
                        for (i in takes.indices) takes[i] = null
                    }
                    is WakeCalibration.Outcome.Repeat -> {
                        out.indexes.forEach { takes[it] = null }
                        message = sMsgRepeat
                    }
                }
            }
        }
    }

    fun chooseMode(m: WakeMode) {
        store.mode = m
        mode = m
        if (m == WakeMode.BACKGROUND && Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        // In front now, so Android lets the microphone service start; in home-screen mode this stops it.
        if (enabled) WakeService.startIfEnabled(context, reload = true) else WakeService.stop(context)
    }

    fun setEnabled(on: Boolean) {
        store.enabled = on
        enabled = store.enabled
        if (enabled) {
            // Only background listening (groundwork, not offered yet) shows notifications; the home screen needs none.
            if (mode == WakeMode.BACKGROUND && Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
            WakeService.startIfEnabled(context, reload = true)
        } else {
            WakeService.stop(context)
        }
    }

    OverlaySurface {
        PanelHeader(stringResource(R.string.wake_title), onBack, stringResource(R.string.back))
        LazyColumn(
            Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_status))
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.wake_intro), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.m))
                    val stateText = when {
                        profile == null -> stringResource(R.string.wake_state_not_set_up)
                        !enabled -> stringResource(R.string.wake_state_off)
                        mode == WakeMode.HOME_SCREEN && state == WakeState.NO_MICROPHONE -> stringResource(R.string.wake_state_no_mic)
                        mode == WakeMode.HOME_SCREEN -> stringResource(R.string.wake_state_home)
                        state == WakeState.LISTENING -> stringResource(R.string.wake_state_listening)
                        state == WakeState.NO_MICROPHONE -> stringResource(R.string.wake_state_no_mic)
                        else -> stringResource(R.string.wake_state_paused)
                    }
                    StatusChip(stateText, emphasized = enabled && profile != null)
                    if (profile != null) {
                        Spacer(Modifier.height(Spacing.m))
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            if (enabled) OutlinePill(stringResource(R.string.wake_turn_off), onClick = { setEnabled(false) })
                            else PillButton(stringResource(R.string.wake_turn_on), onClick = { setEnabled(true) })
                        }
                    }
                }
            }
            if (profile != null && !enrolling) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_where))
                    Spacer(Modifier.height(Spacing.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        ChoiceChip(stringResource(R.string.wake_where_everywhere), selected = mode == WakeMode.BACKGROUND, onClick = { chooseMode(WakeMode.BACKGROUND) })
                        ChoiceChip(stringResource(R.string.wake_where_home), selected = mode == WakeMode.HOME_SCREEN, onClick = { chooseMode(WakeMode.HOME_SCREEN) })
                    }
                    Spacer(Modifier.height(Spacing.m))
                    Text(
                        stringResource(if (mode == WakeMode.BACKGROUND) R.string.wake_where_everywhere_why else R.string.wake_where_home_why),
                        style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary,
                    )
                    if (mode == WakeMode.BACKGROUND && !canOverlay) {
                        Spacer(Modifier.height(Spacing.m))
                        Text(stringResource(R.string.wake_overlay_why), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                        Spacer(Modifier.height(Spacing.s))
                        OutlinePill(stringResource(R.string.wake_overlay_open), onClick = {
                            runCatching {
                                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))) } // not every phone has this settings page
                            }
                        })
                    }
                }
            }
            if (!micGranted) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_mic))
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.wake_mic_why), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.m))
                    PillButton(stringResource(R.string.wake_mic_allow), onClick = { askMic.launch(Manifest.permission.RECORD_AUDIO) })
                }
            }
            if (micGranted && (profile == null || enrolling)) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_voice_check))
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.wake_voice_check_why), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.m))
                    when {
                        modelReady -> StatusChip(stringResource(R.string.wake_voice_check_ready), emphasized = true)
                        downloading != null -> {
                            Text(stringResource(R.string.wake_downloading, ((downloading ?: 0f) * 100).toInt()), color = CahangirColors.TextPrimary)
                            Spacer(Modifier.height(Spacing.s))
                            LevelBar(downloading ?: 0f)
                        }
                        skipVoiceCheck -> StatusChip(stringResource(R.string.wake_voice_check_skipped))
                        else -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            PillButton(stringResource(R.string.wake_download), onClick = {
                                downloadFailed = false
                                downloading = 0f
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        runCatching { store.downloadSpeakerModel { p -> scope.launch { downloading = p } } }.isSuccess
                                    }
                                    downloading = null
                                    downloadFailed = !ok
                                    modelReady = store.speakerModelReady()
                                }
                            })
                            OutlinePill(stringResource(R.string.wake_skip), onClick = { skipVoiceCheck = true })
                        }
                    }
                    if (downloadFailed) {
                        Spacer(Modifier.height(Spacing.s))
                        Text(stringResource(R.string.wake_download_failed), color = CahangirColors.TextSecondary)
                    }
                }
            }
            if (micGranted && (profile == null || enrolling) && (modelReady || skipVoiceCheck)) item {
                val index = takes.indexOfFirst { it == null }.coerceAtLeast(0)
                val phrase = WakePhrase.entries[index / WakeCalibration.REPEATS]
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_teach, takes.count { it != null }, TOTAL))
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.wake_say, phrase.text), style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary)
                    Text(stringResource(R.string.wake_take, index % WakeCalibration.REPEATS + 1, WakeCalibration.REPEATS),
                        style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.m))
                    LevelBar(level)
                    Spacer(Modifier.height(Spacing.m))
                    if (recording) Text(stringResource(R.string.wake_listening_now), color = CahangirColors.Accent)
                    else PillButton(stringResource(R.string.wake_record), onClick = { recordNext() })
                    message?.let {
                        Spacer(Modifier.height(Spacing.s))
                        Text(it, color = CahangirColors.TextSecondary)
                    }
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.wake_teach_tip), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                }
            }
            val p = profile
            if (micGranted && p != null && !enrolling) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_test))
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.wake_test_why), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.m))
                    LevelBar(level)
                    Spacer(Modifier.height(Spacing.m))
                    if (recording) Text(stringResource(R.string.wake_listening_now), color = CahangirColors.Accent)
                    else PillButton(stringResource(R.string.wake_test), onClick = {
                        recording = true
                        testResult = null
                        val matcher = WakeMatcher(p)
                        recorder.listen(onLevel = { level = it }) { r ->
                            recording = false
                            level = 0f
                            testResult = if (r !is WakeRecorder.Result.Got) problem(r) else {
                                val m = matcher.match(r.heard.features)
                                val voice = r.heard.embedding?.let { matcher.voiceSimilarity(it) }
                                when {
                                    !m.accepted -> sTestNoPhrase
                                    voice != null && !matcher.voiceAccepted(voice) -> sTestNoVoice
                                    else -> sTestYes.format(WakePhrase.entries.getOrNull(m.phrase)?.text ?: "")
                                }
                            }
                        }
                    })
                    testResult?.let {
                        Spacer(Modifier.height(Spacing.s))
                        Text(it, color = CahangirColors.TextPrimary)
                    }
                }
            }
            if (p != null && !enrolling) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_sensitivity))
                    Spacer(Modifier.height(Spacing.s))
                    Text(stringResource(R.string.wake_sensitivity_why), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary)
                    Spacer(Modifier.height(Spacing.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        WakeSensitivity.entries.forEach { s ->
                            ChoiceChip(stringResource(s.label()), selected = p.sensitivity == s, onClick = {
                                val updated = p.copy(sensitivity = s)
                                store.save(updated)
                                profile = updated
                                if (enabled) WakeService.startIfEnabled(context, reload = true)
                            })
                        }
                    }
                    Spacer(Modifier.height(Spacing.m))
                    Text(
                        if (p.voiceprint != null) stringResource(R.string.wake_voiceprint_on) else stringResource(R.string.wake_voiceprint_off),
                        style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted,
                    )
                }
            }
            if (p != null && !enrolling) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionLabel(stringResource(R.string.wake_section_manage))
                    Spacer(Modifier.height(Spacing.m))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        OutlinePill(stringResource(R.string.wake_teach_again), onClick = {
                            for (i in takes.indices) takes[i] = null
                            skipVoiceCheck = false
                            message = null
                            enrolling = true
                        })
                        OutlinePill(stringResource(R.string.wake_forget), onClick = {
                            WakeService.stop(context)
                            store.delete()
                            profile = null
                            enabled = false
                            testResult = null
                        })
                    }
                    if (mode == WakeMode.BACKGROUND && Build.VERSION.SDK_INT >= 34 && !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
                        Spacer(Modifier.height(Spacing.m))
                        Text(stringResource(R.string.wake_full_screen_why), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
                        Spacer(Modifier.height(Spacing.s))
                        OutlinePill(stringResource(R.string.wake_full_screen_open), onClick = {
                            runCatching {
                                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + context.packageName))) } // not every phone has this settings page
                            }
                        })
                    }
                }
            }
        }
    }
}

private fun WakeSensitivity.label(): Int = when (this) {
    WakeSensitivity.LOW -> R.string.wake_sensitivity_low
    WakeSensitivity.NORMAL -> R.string.wake_sensitivity_normal
    WakeSensitivity.HIGH -> R.string.wake_sensitivity_high
}

@Composable
private fun LevelBar(value: Float) {
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(shape).background(CahangirColors.SurfaceMuted)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(8.dp).clip(shape).background(CahangirColors.Accent))
    }
}
