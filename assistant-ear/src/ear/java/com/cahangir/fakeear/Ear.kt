package com.cahangir.fakeear

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log

/** What it does is chosen with `setprop debug.ear <mode>`; a new mode starts counting listenings from 0. */
class Ear : RecognitionService() {
    private val main = Handler(Looper.getMainLooper())
    private val said = listOf(500L to "Mamama", 900L to "Mamama zəng", 1300L to "Mamama zəng elə")

    override fun onStartListening(intent: Intent, c: Callback) {
        main.removeCallbacksAndMessages(null)
        // Tells Android that the caller is looked after here; otherwise it stops us for not using the microphone ourselves.
        try { createContext(android.content.ContextParams.Builder().setNextAttributionSource(c.callingAttributionSource).build()) } catch (e: Exception) { Log.i("FakeEar", "$e") }
        val mode = Runtime.getRuntime().exec(arrayOf("getprop", "debug.ear")).inputStream.bufferedReader().readText().trim()
        if (mode != last) { last = mode; count = 0 }
        val n = count++
        Log.i("FakeEar", "listening $n as $mode")
        fun at(ms: Long, f: () -> Unit) = main.postDelayed({ try { f() } catch (e: Exception) { Log.i("FakeEar", "$e") } }, ms)
        fun words(key: String) = said.forEach { (ms, t) -> at(ms) { c.partialResults(Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(if (key == SpeechRecognizer.RESULTS_RECOGNITION) t else ""))
            if (key != SpeechRecognizer.RESULTS_RECOGNITION) putStringArrayList(key, arrayListOf(t))
        }) } }
        at(50) { c.readyForSpeech(Bundle()) }
        when (mode) {
            // Hears everything and never says that it is over.
            "hang" -> words(SpeechRecognizer.RESULTS_RECOGNITION)
            "unstable" -> words("android.speech.extra.UNSTABLE_TEXT")
            // Leaves before the first word, hears the second time.
            "deaf" -> if (n == 0) at(1500) { c.error(SpeechRecognizer.ERROR_NO_MATCH) } else words(SpeechRecognizer.RESULTS_RECOGNITION)
            "broken" -> if (n == 0) at(300) { c.error(SpeechRecognizer.ERROR_CLIENT) } else words(SpeechRecognizer.RESULTS_RECOGNITION)
            "none" -> at(1500) { c.error(SpeechRecognizer.ERROR_NO_MATCH) }
            // The right reading is the second one.
            "readings" -> at(1500) { c.results(result("mama zanbaq gələ", "mamama zəng elə")) }
            // Wrong the first time.
            "wrong" -> at(1500) { c.results(if (n == 0) result("mama zanbaq gələ") else result("Mamama zəng elə")) }
        }
    }

    private fun result(vararg t: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(*t)) }
    override fun onCancel(c: Callback) = main.removeCallbacksAndMessages(null)
    override fun onStopListening(c: Callback) { Log.i("FakeEar", "told to stop") }

    private companion object { var last = ""; var count = 0 }
}
