package com.cahangir.launcher.assistant

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** Why there is no transcript. Each one is said plainly in the UI; nothing is guessed. */
enum class VoiceProblem { NO_RECOGNIZER, CANCELLED, NOTHING_HEARD }

/**
 * Speech through the phone's own speech recognition (RecognizerIntent, Azerbaijani first, English understood).
 * The recognizer app records and transcribes; this launcher never touches the microphone and declares no
 * RECORD_AUDIO permission. The transcript then goes through exactly the same command pipeline as typed text.
 * Accuracy depends on the recognizer installed on the phone; it is not measured or claimed here.
 */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit, onProblem: (VoiceProblem) -> Unit): () -> Unit {
    val text by rememberUpdatedState(onText)
    val problem by rememberUpdatedState(onProblem)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        when {
            r.resultCode != Activity.RESULT_OK -> problem(VoiceProblem.CANCELLED)
            heard.isNullOrEmpty() -> problem(VoiceProblem.NOTHING_HEARD)
            else -> text(heard)
        }
    }
    return {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "az-AZ")
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "az-AZ")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        try { launcher.launch(intent) } catch (_: ActivityNotFoundException) { problem(VoiceProblem.NO_RECOGNIZER) }
    }
}
