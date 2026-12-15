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
        listening = false
        mic?.stop()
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
            if (heard.seconds < WakeCalibration.MIN_SECONDS) continue
            val phrase = m.match(heard.features)
            if (!phrase.accepted) continue
            val voice = heard.embedding?.let { m.voiceSimilarity(it) } ?: 1f
            if (!m.voiceAccepted(voice)) { Log.d(TAG, "Wake phrase heard, but not your voice (%.2f)".format(voice)); continue }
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
