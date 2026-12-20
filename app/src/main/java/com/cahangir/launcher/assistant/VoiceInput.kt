package com.cahangir.launcher.assistant

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** Why there is no transcript. Each one is said plainly in the UI; nothing is guessed. */
enum class VoiceProblem { NO_RECOGNIZER, CANCELLED, NOTHING_HEARD }

/** What the microphone is doing while Cahangir listens in the panel. [level] 0..1 (loudness), [heard] the words so far. */
data class Listening(val level: Float = 0f, val heard: String = "", val ending: Boolean = false)

/**
 * Speech input. Tapping the mic starts listening at once inside the panel (the phone's SpeechRecognizer, Azerbaijani
 * first): Cahangir stops by itself when you stop talking, or as soon as a command is complete ("WhatsApp-ı aç"), and runs
 * it; nothing more to press (asked 2026-12-20). Without the microphone permission, or when the phone's recognizer can't
 * run in an app, it falls back to the phone's own speech screen (RecognizerIntent), as before.
 * The transcript goes through exactly the same command pipeline as typed text. Accuracy depends on the phone's recognizer.
 */
class VoiceInput internal constructor(private val start: () -> Unit, private val finish: () -> Unit, private val cancel: () -> Unit,
                                      internal val listening: MutableState<Listening?>) : () -> Unit {
    /** Starts listening (or the fallback). */
    override fun invoke() = start()
    /** While listening: stop now and use what was heard. */
    fun done() = finish()
    /** While listening: stop and drop it. */
    fun stop() = cancel()
    /** Null when not listening. */
    val state: Listening? get() = listening.value
}

/**
 * [earlyFinish] is asked with the words heard so far; when it returns true (it ran a complete command, e.g. opened an
 * app) listening ends at once and [onText] is not called.
 */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit, onProblem: (VoiceProblem) -> Unit, earlyFinish: (String) -> Boolean = { false }): VoiceInput {
    val context = LocalContext.current
    val text by rememberUpdatedState(onText)
    val problem by rememberUpdatedState(onProblem)
    val early by rememberUpdatedState(earlyFinish)
    val listening = remember { mutableStateOf<Listening?>(null) }
    val session = remember { LiveSession(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { session.destroy(); listening.value = null } }

    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        when {
            r.resultCode != Activity.RESULT_OK -> problem(VoiceProblem.CANCELLED)
            heard.isNullOrEmpty() -> problem(VoiceProblem.NOTHING_HEARD)
            else -> text(heard)
        }
    }
    val fallback: () -> Unit = {
        listening.value = null
        try { system.launch(intent(inApp = false)) } catch (_: ActivityNotFoundException) { problem(VoiceProblem.NO_RECOGNIZER) }
    }
    val live: () -> Unit = {
        listening.value = Listening()
        session.start(intent(inApp = true), object : LiveSession.Events {
            override fun level(v: Float) { listening.value = listening.value?.copy(level = v) }
            override fun partial(s: String) {
                listening.value = listening.value?.copy(heard = s)
                if (s.isNotBlank() && CommandEnd.looksComplete(s) && early(s)) { session.cancel(); listening.value = null }
            }
            override fun ending() { listening.value = listening.value?.copy(ending = true) }
            override fun result(s: String?) {
                listening.value = null
                if (s.isNullOrBlank()) problem(VoiceProblem.NOTHING_HEARD) else text(s.trim())
            }
            override fun nothingHeard() { listening.value = null; problem(VoiceProblem.NOTHING_HEARD) }
            override fun failed() = fallback()
        })
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) live() else fallback() }
    val startRef by rememberUpdatedState {
        when {
            listening.value != null -> session.finish()
            !SpeechRecognizer.isRecognitionAvailable(context) -> fallback()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> live()
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    return remember {
        VoiceInput(
            start = { startRef() },
            finish = { session.finish() },
            cancel = { session.cancel(); listening.value = null },
            listening = listening,
        )
    }
}

private fun intent(inApp: Boolean): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "az-AZ")
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "az-AZ")
    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    .apply {
        if (inApp) {
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // End of speech: about a second of quiet after the words (a hint; the recognizer also ends by itself).
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        }
    }

/** A command that is complete as soon as its last word is heard ("…-ı aç", "open …"), so listening can end at once. */
object CommandEnd {
    private val END = Regex("""(?:^|\s)(?:aç|ac|açın|open|başlat|baslat)$""", RegexOption.IGNORE_CASE)
    fun looksComplete(s: String): Boolean = END.containsMatchIn(s.trim().trimEnd('.', '!', '?', ','))
}

/** One SpeechRecognizer for the panel, made on the main thread, used for one utterance at a time. */
private class LiveSession(private val context: Context) {
    interface Events {
        fun level(v: Float)
        fun partial(s: String)
        fun ending()
        fun result(s: String?)
        fun nothingHeard()
        fun failed()
    }

    private var recognizer: SpeechRecognizer? = null
    private var events: Events? = null
    private var lastPartial = ""
    private var done = false

    fun start(intent: Intent, e: Events) {
        cancel()
        events = e; lastPartial = ""; done = false
        val r = try { SpeechRecognizer.createSpeechRecognizer(context) } catch (_: Exception) { null }
        if (r == null) { e.failed(); return }
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { if (!done) events?.level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { if (!done) events?.ending() }
            override fun onError(error: Int) {
                if (done) return
                done = true
                val ev = events
                release()
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        if (lastPartial.isNotBlank()) ev?.result(lastPartial) else ev?.nothingHeard()
                    SpeechRecognizer.ERROR_CLIENT -> {} // our own cancel
                    else -> if (lastPartial.isNotBlank()) ev?.result(lastPartial) else ev?.failed()
                }
            }
            override fun onResults(results: Bundle?) {
                if (done) return
                done = true
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() } ?: lastPartial
                val ev = events
                release()
                ev?.result(heard)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                if (done) return
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                    lastPartial = it; events?.partial(it)
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        try { r.startListening(intent) } catch (_: Exception) { done = true; release(); e.failed() }
    }

    /** Stop now: the recognizer gives its result for what was said so far. */
    fun finish() { try { recognizer?.stopListening() } catch (_: Exception) {} }

    fun cancel() { done = true; release() }

    private fun release() {
        val r = recognizer ?: return
        recognizer = null
        try { r.cancel() } catch (_: Exception) {}
        try { r.destroy() } catch (_: Exception) {}
    }

    fun destroy() = cancel()
}
