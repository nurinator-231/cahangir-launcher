package com.cahangir.launcher.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * Cahangir's answers read aloud with the phone's own text-to-speech engine (TextToSpeech, a platform API: no new
 * dependency, no network of its own, no permission). Azerbaijani when the engine has it, otherwise the phone's
 * language. Used only after a spoken question, so typed chats stay silent. The engine starts on first use and is
 * shut down when the panel closes.
 */
class SpeechOutput(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var queued: String? = null

    fun speak(text: String) {
        val clean = text.replace(Regex("[*_`#>]"), "").trim()
        if (clean.isEmpty()) return
        val engine = tts
        if (engine != null && ready) {
            engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "cahangir-reply")
            return
        }
        queued = clean
        if (engine == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) return@TextToSpeech
                val t = tts ?: return@TextToSpeech
                val az = Locale.forLanguageTag("az-AZ")
                if (t.isLanguageAvailable(az) >= TextToSpeech.LANG_AVAILABLE) t.language = az
                ready = true
                queued?.let { t.speak(it, TextToSpeech.QUEUE_FLUSH, null, "cahangir-reply") }
                queued = null
            }
        }
    }

    fun stop() { tts?.stop() }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
        queued = null
    }
}

@Composable
fun rememberSpeechOutput(): SpeechOutput {
    val context = LocalContext.current
    val speech = remember { SpeechOutput(context) }
    DisposableEffect(speech) { onDispose { speech.shutdown() } }
    return speech
}
