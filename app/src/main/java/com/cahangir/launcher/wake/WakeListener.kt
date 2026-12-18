package com.cahangir.launcher.wake

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log

/**
 * The listening core shared by both places that can listen ([HomeWake] on the home screen, [WakeService] in the
 * background): microphone -> voice activity detection -> phrase match -> optional voice check -> [onWake].
 *
 * The heavy work runs on its own thread; [start], [stop] and [close] are called from the main thread, and [onWake] is
 * delivered on the main thread. The microphone is open only between [start] and [stop]: between them Android shows its
 * green microphone dot. Nothing is recorded or kept; each chunk is dropped once it has been looked at.
 */
class WakeListener(context: Context, private val onWake: () -> Unit) {
    private val app = context.applicationContext
    private val store = WakeStore(app)
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("cahangir-wake").also { it.start() }
    private val workerHandler = Handler(worker.looper)

    @Volatile private var engine: WakeEngine? = null
    @Volatile private var engineHasVoiceCheck = false
    @Volatile private var matcher: WakeMatcher? = null
    @Volatile private var listening = false
    private var mic: MicCapture? = null
    private var closed = false

    val isListening: Boolean get() = mic?.isRunning == true

    /**
     * Opens the microphone and listens, with the voice profile as it is saved now (so a new sensitivity or a voice
     * taught again is used from the next start). Returns false if voice wake is off, not set up or not allowed.
     */
    fun start(): Boolean {
        if (closed) return false
        if (isListening) return true
        val profile = store.profile()
        if (!store.enabled || profile == null || !WakeService.hasMicPermission(app)) {
            WakeBus.state(WakeState.OFF)
            return false
        }
        listening = true
        val withVoiceCheck = store.speakerModelReady()
        workerHandler.post {
            if (engine == null || engineHasVoiceCheck != withVoiceCheck) {
                engine?.close()
                engine = runCatching { WakeEngine(app, store.speakerModel.takeIf { withVoiceCheck }) }
                    .onFailure { Log.e(TAG, "Wake engine failed", it) }.getOrNull()
                engineHasVoiceCheck = withVoiceCheck
            } else {
                engine?.reset()
            }
            matcher = WakeMatcher(profile)
            Log.i(TAG, "listening (voice check ${if (withVoiceCheck && profile.voiceprint != null) "on" else "off"})")
            main.post { openMic() }
        }
        return true
    }

    private fun openMic() {
        if (!listening || closed || isListening) return
        if (engine == null) { WakeBus.state(WakeState.NO_MICROPHONE); return }
        val m = MicCapture { chunk -> workerHandler.post { onChunk(chunk) } }
        mic = m
        WakeBus.state(if (m.start()) WakeState.LISTENING else WakeState.NO_MICROPHONE)
    }

    /** Closes the microphone. The engine stays loaded, so the next [start] is quick. */
    fun stop(state: WakeState = WakeState.PAUSED) {
        if (listening || isListening) Log.i(TAG, "stopped")
        listening = false
        mic?.stop(wait = false) // never block the main thread (onPause): the capture thread releases the microphone
        mic = null
        WakeBus.state(state)
    }

    /** Stops and frees the engine and the thread. The listener cannot be started again. */
    fun close() {
        stop(WakeState.OFF)
        closed = true
        workerHandler.post {
            engine?.close()
            engine = null
        }
        worker.quitSafely()
    }

    /** On the worker thread. */
    private fun onChunk(chunk: FloatArray) {
        if (!listening) return
        val e = engine ?: return
        val m = matcher ?: return
        for (heard in e.accept(chunk)) {
            if (heard.seconds < WakeCalibration.MIN_SECONDS) { Log.i(TAG, "speech %.2fs: too short".format(heard.seconds)); continue }
            val phrase = m.match(heard.features)
            val voice = heard.embedding?.let { m.voiceSimilarity(it) } ?: 1f
            // Numbers only (no audio): lets a wake that did not happen be checked with `adb logcat -s CahangirWake`.
            Log.i(TAG, "speech %.2fs: phrase distance %.3f (limit %.3f), voice %.2f (limit %.2f)".format(
                heard.seconds, phrase.distance, m.phraseLimit, voice, m.voiceLimit))
            if (!phrase.accepted) continue
            if (!m.voiceAccepted(voice)) continue
            Log.i(TAG, "wake")
            e.reset()
            listening = false
            main.post {
                stop()
                onWake()
            }
            return
        }
    }

    private companion object {
        const val TAG = "CahangirWake"
    }
}
