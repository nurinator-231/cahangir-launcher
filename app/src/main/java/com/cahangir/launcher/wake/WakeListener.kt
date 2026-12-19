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
    /** Set on the worker thread once the microphone is open; read on the main thread by [stop] and [isListening]. */
    @Volatile private var mic: MicCapture? = null
    @Volatile private var closed = false

    /** True from [start] (even while the engine and microphone are still being opened) until [stop]. */
    val isListening: Boolean get() = listening || mic?.isRunning == true

    /**
     * Starts listening with the voice profile as it is saved now (so a new sensitivity or a voice taught again is used
     * from the next start). Returns false if voice wake is off or not allowed.
     *
     * Only cheap checks run here, on the caller's (main) thread. Reading the voice profile, loading the engine and
     * opening the microphone (AudioRecord) all happen on the worker thread: they used to run on the launcher's main
     * thread right when you came back to the home screen, which made the next tap on an icon wait.
     */
    fun start(): Boolean {
        if (closed) return false
        if (isListening) return true
        if (!store.enabled || !WakeService.hasMicPermission(app)) {
            WakeBus.state(WakeState.OFF)
            return false
        }
        listening = true
        val withVoiceCheck = store.speakerModelReady()
        workerHandler.post {
            if (!listening || closed) return@post
            val profile = store.profile()
            if (profile == null) {
                listening = false
                WakeBus.state(WakeState.OFF)
                return@post
            }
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
            openMic()
        }
        return true
    }

    /** On the worker thread. */
    private fun openMic() {
        if (!listening || closed || mic?.isRunning == true) return
        if (engine == null) { WakeBus.state(WakeState.NO_MICROPHONE); return }
        val m = MicCapture { chunk -> workerHandler.post { onChunk(chunk) } }
        if (!m.start()) { WakeBus.state(WakeState.NO_MICROPHONE); return }
        mic = m
        // stop() may have run on the main thread while the microphone was opening: it could not see this capture yet.
        if (!listening || closed) { m.stop(wait = false); mic = null; return }
        WakeBus.state(WakeState.LISTENING)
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
