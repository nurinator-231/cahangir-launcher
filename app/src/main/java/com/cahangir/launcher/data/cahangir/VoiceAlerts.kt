package com.cahangir.launcher.data.cahangir

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.cahangir.launcher.assistant.AzSpeech
import java.util.Locale

/**
 * Cahangir says something once ("Riyazi analiz dərsi başlayır, otaq 2-504") with the phone's own text-to-speech: the
 * Voice sound of calendar items and reminders. Never an alarm; the notification that goes with it stays in the shade.
 * On Vibrate it only buzzes once and on Silent nothing is heard, so it never speaks up in class. Sentences due together
 * are said one after another. The engine starts for them and shuts down right after; if the phone has no working
 * voice, the notification sound plays instead, so a moment is never missed in silence.
 */
object VoiceAlerts {
    private const val TAG = "CahangirVoiceAlerts"
    /** Whatever happens (an engine that never answers), everything is let go after this long. */
    private const val LIMIT_MS = 60_000L
    private const val MOST = 5

    private val main = Handler(Looper.getMainLooper())
    // All state is touched on the main thread only.
    private val queue = ArrayDeque<String>()
    private var engine: TextToSpeech? = null
    private var ready = false
    private var turkish = false
    private var speaking = 0
    private var wake: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    fun say(context: Context, sentences: List<String>) {
        if (sentences.isEmpty()) return
        val app = context.applicationContext
        when (app.getSystemService(AudioManager::class.java)?.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> {
                // Held from here, not from the main thread: the receiver may finish (and the phone sleep) before that runs.
                val lock = runCatching {
                    app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cahangir:voice").apply { acquire(LIMIT_MS) }
                }.getOrNull()
                main.post {
                    wake?.let(::release)
                    wake = lock
                    queue += sentences.take(MOST)
                    main.removeCallbacks(timeout)
                    main.postDelayed(timeout, LIMIT_MS)
                    if (engine == null) start(app) else if (ready) drain(app)
                }
            }
            AudioManager.RINGER_MODE_VIBRATE -> runCatching {
                app.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE))
            }
            else -> Unit
        }
    }

    private val timeout = Runnable { stop(null) }

    private fun start(app: Context) {
        ready = false
        engine = TextToSpeech(app) { status -> main.post { started(app, status) } }
    }

    private fun started(app: Context, status: Int) {
        val t = engine ?: return
        if (status != TextToSpeech.SUCCESS) { Log.w(TAG, "No text-to-speech"); fallBack(app); return }
        val az = Locale.forLanguageTag("az-AZ")
        val tr = Locale.forLanguageTag("tr-TR")
        turkish = false
        if (t.isLanguageAvailable(az) >= TextToSpeech.LANG_AVAILABLE) t.language = az
        else if (t.isLanguageAvailable(tr) >= TextToSpeech.LANG_AVAILABLE) { t.language = tr; turkish = true }
        t.setAudioAttributes(attrs)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { main.post { said(app) } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { main.post { said(app) } }
        })
        ready = true
        // Music goes quieter for the sentence instead of covering it.
        val am = app.getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build().also { am?.requestAudioFocus(it) }
        drain(app)
    }

    private fun drain(app: Context) {
        val t = engine ?: return
        while (queue.isNotEmpty()) {
            val sentence = queue.removeFirst()
            val text = if (turkish) AzSpeech.forTurkishVoice(sentence) else sentence
            if (t.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), "alert-" + System.nanoTime()) == TextToSpeech.SUCCESS) speaking++
            else { fallBack(app); return }
        }
        if (speaking == 0) stop(app)
    }

    private fun said(app: Context) {
        if (speaking > 0) speaking--
        if (speaking == 0 && queue.isEmpty()) stop(app)
    }

    /** No voice on this phone right now: the notification sound says that something is due. */
    private fun fallBack(app: Context) {
        runCatching { RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play() }
        stop(app)
    }

    private fun stop(app: Context?) {
        main.removeCallbacks(timeout)
        queue.clear()
        speaking = 0
        ready = false
        engine?.let { t -> runCatching { t.shutdown() }.onFailure { Log.w(TAG, "TTS shutdown failed", it) } }
        engine = null
        val f = focus
        if (app != null && f != null) app.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(f)
        focus = null
        wake?.let(::release)
        wake = null
    }

    private fun release(lock: PowerManager.WakeLock) { runCatching { if (lock.isHeld) lock.release() } }
}
