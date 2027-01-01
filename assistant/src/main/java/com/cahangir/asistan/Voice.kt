package com.cahangir.asistan

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Speaks with the phone's own engine: an Azerbaijani voice when there is one, otherwise a Turkish one reading ə as e,
 * x as h and q as g (the closest sounds). With neither it stays silent, and the words are on the screen anyway.
 */
class Voice(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var turkish = false
    private var usable = false
    private var waiting: Pair<String, () -> Unit>? = null
    private var after: (() -> Unit)? = null
    private var count = 0

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> main.post { started(status == TextToSpeech.SUCCESS) } }

    private fun started(ok: Boolean) {
        ready = true
        if (ok) {
            val az = Locale.forLanguageTag("az-AZ"); val tr = Locale.forLanguageTag("tr-TR")
            if (tts.isLanguageAvailable(az) >= TextToSpeech.LANG_AVAILABLE) { tts.language = az; usable = true }
            else if (tts.isLanguageAvailable(tr) >= TextToSpeech.LANG_AVAILABLE) { tts.language = tr; turkish = true; usable = true }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { main.post { if (id == "$count") finished() } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { if (id == "$count") finished() } }
            })
        }
        waiting?.let { (t, f) -> waiting = null; say(t, f) }
    }

    /** Says [text]; [then] runs once: when it is said, or after a while if the engine never answers. */
    fun say(text: String, then: () -> Unit = {}) {
        stop()
        after = then
        val n = ++count
        main.postDelayed({ if (n == count) finished() }, 2500L + text.length * 90L)
        if (!ready) { waiting = text to then; return }
        val words = if (turkish) text.map { c -> when (c) { 'ə' -> 'e'; 'Ə' -> 'E'; 'x' -> 'h'; 'X' -> 'H'; 'q' -> 'g'; 'Q' -> 'G'; else -> c } }.joinToString("") else text
        if (!usable || tts.speak(words, TextToSpeech.QUEUE_FLUSH, null, "$n") != TextToSpeech.SUCCESS) main.post { if (n == count) finished() }
    }

    private fun finished() { waiting = null; val f = after; after = null; f?.invoke() }

    fun stop() { count++; after = null; waiting = null; if (ready) tts.stop() }
    fun release() { stop(); tts.shutdown() }
}
