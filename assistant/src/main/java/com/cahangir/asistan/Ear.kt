package com.cahangir.asistan

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** One sentence from the microphone through the phone's own recognizer, in Azerbaijani. Listens only between [start] and the answer. */
class Ear(private val context: Context) {
    interface Events {
        fun loud(level: Float)
        fun partly(text: String)
        /** Null when nothing was said. */
        fun heard(text: String?)
        /** [why]: the SpeechRecognizer error code. */
        fun failed(why: Int)
    }

    private var recognizer: SpeechRecognizer? = null
    private var last = ""

    val available get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(events: Events) {
        stop()
        last = ""
        val r = try { SpeechRecognizer.createSpeechRecognizer(context) } catch (_: Exception) { events.failed(-1); return }
        recognizer = r
        fun end(f: () -> Unit) { if (recognizer === r) { stop(); f() } }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(db: Float) { if (recognizer === r) events.loud(((db + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(type: Int, p: Bundle?) {}
            override fun onPartialResults(p: Bundle?) { if (recognizer === r) first(p)?.let { last = it; events.partly(it) } }
            override fun onResults(p: Bundle?) = end { events.heard(first(p) ?: last.ifBlank { null }) }
            override fun onError(error: Int) = end {
                when {
                    last.isNotBlank() -> events.heard(last)
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> events.heard(null)
                    else -> events.failed(error)
                }
            }
        })
        try {
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "az-AZ").putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "az-AZ")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L))
        } catch (_: Exception) { end { events.failed(-1) } }
    }

    private fun first(p: Bundle?) = p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.ifEmpty { null }

    fun stop() {
        val r = recognizer ?: return
        recognizer = null
        try { r.cancel(); r.destroy() } catch (_: Exception) {}
    }
}
