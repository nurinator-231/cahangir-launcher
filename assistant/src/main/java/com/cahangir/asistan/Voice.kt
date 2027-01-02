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
                override fun onDone(id: String?) { main.post { if (id == "$count") finished() else if (id == "f$count") { left--; check() } } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { if (id == "$count") finished() else if (id == "f$count") { left--; check() } } }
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
        val words = heard(text)
        if (!usable || tts.speak(words, TextToSpeech.QUEUE_FLUSH, null, "$n") != TextToSpeech.SUCCESS) main.post { if (n == count) finished() }
    }

    // ---- an answer that is still being written: each sentence is said as soon as it is whole ----
    private var rest = StringBuilder(); private var flowing = false; private var left = 0; private var over: (() -> Unit)? = null; private var written = false
    /** Begins an answer that will come in pieces. */
    fun flow() { stop(); flowing = true; rest = StringBuilder(); left = 0; written = false; over = null }
    fun more(piece: String) { if (!flowing) return; rest.append(piece)
        while (true) { val m = Regex("[.!?…](\\s|\\n)|\\n").find(rest) ?: break; if (m.range.first < 12 && rest.length < 40) break; val s = rest.substring(0, m.range.last + 1).trim(); rest.delete(0, m.range.last + 1); if (s.isNotEmpty()) add(s) } }
    /** The last piece has come; [then] runs when everything has been said. */
    fun end(then: () -> Unit) { if (!flowing) { then(); return }; val s = rest.toString().trim(); written = true; over = then; if (s.isNotEmpty()) add(s); val n = count; main.postDelayed({ if (n == count && flowing) { flowing = false; over?.also { over = null }?.invoke() } }, 4000L + left * 9000L); check() }
    private fun add(s: String) { if (!ready || !usable) return; left++; if (tts.speak(heard(s), TextToSpeech.QUEUE_ADD, null, "f$count") != TextToSpeech.SUCCESS) { left--; check() } }
    private fun check() { if (flowing && written && left <= 0) { flowing = false; val f = over; over = null; main.post { f?.invoke() } } }
    private fun heard(text: String) = if (turkish) text.map { c -> when (c) { 'ə' -> 'e'; 'Ə' -> 'E'; 'x' -> 'h'; 'X' -> 'H'; 'q' -> 'g'; 'Q' -> 'G'; else -> c } }.joinToString("") else text

    private fun finished() { waiting = null; val f = after; after = null; f?.invoke() }

    fun stop() { count++; flowing = false; over = null; after = null; waiting = null; if (ready) tts.stop() }
    fun release() { stop(); tts.shutdown() }
}
