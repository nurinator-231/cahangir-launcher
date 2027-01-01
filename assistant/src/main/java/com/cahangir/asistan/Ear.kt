package com.cahangir.asistan

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.cahangir.asistan.core.Ending

/**
 * One sentence from the microphone through the phone's own recognizer, in Azerbaijani. Listens only between [start] and the
 * answer. The end of the sentence is decided here ([Ending]), so a recognizer that never finishes can't leave the user waiting.
 */
class Ear(private val context: Context) {
    interface Events {
        fun loud(level: Float)
        fun partly(text: String)
        /** The possible readings, best first; empty when nothing was said. */
        fun heard(all: List<String>)
        /** [why]: the SpeechRecognizer error code. */
        fun failed(why: Int)
    }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var ending = Ending(0)
    private var began = 0L

    val available get() = SpeechRecognizer.isRecognitionAvailable(context)
    val listening get() = recognizer != null

    /** What the recognizer did in the last few listenings, for the user to copy. Kept only while the app is open. */
    val record = StringBuilder()
    private fun write(what: String) { if (record.length < 6000) record.append("%5d ms  ".format(SystemClock.elapsedRealtime() - began)).append(what).append('\n') }

    /** [google]: ask Google's own service instead of the phone's default one. */
    fun start(google: Boolean, events: Events) {
        stop()
        began = SystemClock.elapsedRealtime()
        val e = Ending(began); ending = e
        if (record.length > 4000) record.clear()
        if (record.isEmpty()) record.append("${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${version()}\n")
        val other = if (google) googleService() else if (!emulator && pretendInTheWay()) googleService() ?: services().firstOrNull()?.let { ComponentName(it.packageName, it.name) } else null
        write("start: " + (other?.flattenToShortString() ?: "default ${default()}"))
        val r = try { if (other != null) SpeechRecognizer.createSpeechRecognizer(context, other) else SpeechRecognizer.createSpeechRecognizer(context) }
        catch (x: Exception) { write("$x"); events.failed(-1); return }
        recognizer = r
        fun end(f: () -> Unit) { if (recognizer === r) { stop(); f() } }
        r.setRecognitionListener(object : RecognitionListener {
            private var peak = -100f
            override fun onReadyForSpeech(p: Bundle?) { if (recognizer === r) write("ready") }
            override fun onBeginningOfSpeech() { if (recognizer === r) write("speech") }
            override fun onRmsChanged(db: Float) {
                if (recognizer !== r) return
                if (db > peak + 3) { peak = db; write("level $db") }
                e.level(db, SystemClock.elapsedRealtime()); events.loud(((db + 2f) / 12f).coerceIn(0f, 1f))
            }
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { if (recognizer === r) { write("end of speech"); e.ended(SystemClock.elapsedRealtime()) } }
            override fun onEvent(type: Int, p: Bundle?) {}
            override fun onPartialResults(p: Bundle?) {
                if (recognizer !== r) return
                // Google gives the newest words apart, as "unstable": without them the sentence looks empty or cut.
                val t = ((p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: "") + " " +
                    (p?.getStringArrayList("android.speech.extra.UNSTABLE_TEXT")?.firstOrNull() ?: "")).replace(Regex("\\s+"), " ").trim()
                if (t.isEmpty() || t == e.text) return
                write("words: $t"); e.words(t, SystemClock.elapsedRealtime()); events.partly(t)
            }
            override fun onResults(p: Bundle?) = end {
                val all = p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
                write("result: " + all.joinToString(" / "))
                events.heard((all + e.text).filter { it.isNotEmpty() }.distinct())
            }
            override fun onError(error: Int) = end {
                write("error $error")
                when {
                    e.text.isNotEmpty() -> events.heard(listOf(e.text))
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> events.heard(emptyList())
                    else -> events.failed(error)
                }
            }
        })
        // No "silence length" extras: a recognizer may count them from the moment it opens and leave before the first word.
        try {
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "az-AZ").putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "az-AZ")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
        } catch (x: Exception) { write("$x"); end { events.failed(-1) }; return }
        main.postDelayed(object : Runnable {
            override fun run() {
                if (recognizer !== r) return
                when (e.next(SystemClock.elapsedRealtime())) {
                    Ending.Act.WAIT -> {}
                    Ending.Act.STOP -> finish()
                    Ending.Act.TAKE -> { write("taken as said"); end { events.heard(listOf(e.text)) }; return }
                    Ending.Act.NOTHING -> { write("nothing"); end { events.heard(emptyList()) }; return }
                }
                main.postDelayed(this, 100)
            }
        }, 100)
    }

    /** The sentence is over: the recognizer may still give its final words for a moment. */
    fun finish() {
        val r = recognizer ?: return
        write("stop"); ending.stopped(SystemClock.elapsedRealtime())
        try { r.stopListening() } catch (_: Exception) {}
    }

    val hasWords get() = recognizer != null && ending.text.isNotEmpty()

    fun stop() {
        val r = recognizer ?: return
        recognizer = null
        try { r.cancel(); r.destroy() } catch (_: Exception) {}
    }

    private fun services() = found().filter { it.packageName != PRETEND }
    private fun found() = try { context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map { it.serviceInfo } } catch (_: Exception) { emptyList() }
    private fun googleService() = services().firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" }?.let { ComponentName(it.packageName, it.name) }
    private fun default() = try { Settings.Secure.getString(context.contentResolver, "voice_recognition_service") } catch (_: Exception) { null } ?: "?"
    private fun pretendInTheWay() = default().let { it.startsWith(PRETEND) || (it == "?" && found().any { s -> s.packageName == PRETEND }) }
    private val emulator get() = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"
    private fun version() = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (_: Exception) { "?" }

    private companion object {
        /** The pretend recognizer of the emulator walk; never listened to on a real phone, even when it is installed there. */
        const val PRETEND = "com.cahangir.fakeear"
    }
}
