package com.cahangir.launcher.wake

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import java.io.Closeable
import java.io.File
import kotlin.math.sqrt

/**
 * Voice setup and the test button: opens the microphone until one stretch of speech has been heard (or [listen]'s
 * time runs out) and returns it as [Heard]. The audio stays in memory and is dropped after its features are taken.
 */
class WakeRecorder(context: Context, private val speakerModel: File?) : Closeable {
    private val app = context.applicationContext
    private val thread = HandlerThread("cahangir-wake-setup").also { it.start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private var engine: WakeEngine? = null // worker thread only
    private var mic: MicCapture? = null
    private var callback: ((Result) -> Unit)? = null
    private val timeout = Runnable { finish(Result.NothingHeard) }

    sealed interface Result {
        data class Got(val heard: Heard) : Result
        data object NothingHeard : Result
        data object NoMicrophone : Result
        data object EngineFailed : Result
    }

    /** [onLevel] gets 0..1 loudness about 30 times a second; [onResult] is called once, on the main thread. */
    fun listen(seconds: Int = 6, onLevel: (Float) -> Unit, onResult: (Result) -> Unit) {
        cancel()
        callback = onResult
        worker.post {
            if (engine == null) {
                engine = runCatching { WakeEngine(app, speakerModel?.takeIf { it.isFile }) }
                    .onFailure { Log.e("CahangirWake", "Wake engine failed", it) }.getOrNull()
            }
            val e = engine
            if (e == null) { finish(Result.EngineFailed); return@post }
            e.reset()
            main.post {
                if (callback == null) return@post
                val m = MicCapture { chunk -> worker.post { onChunk(chunk, onLevel) } }
                mic = m
                if (!m.start()) finish(Result.NoMicrophone) else main.postDelayed(timeout, seconds * 1000L)
            }
        }
    }

    private fun onChunk(chunk: FloatArray, onLevel: (Float) -> Unit) {
        val e = engine ?: return
        var sum = 0.0
        for (x in chunk) sum += x * x
        val level = (sqrt(sum / chunk.size) * 8).toFloat().coerceIn(0f, 1f)
        main.post { onLevel(level) }
        for (heard in e.accept(chunk)) {
            if (heard.seconds >= WakeCalibration.MIN_SECONDS * 0.8f) { finish(Result.Got(heard)); return }
        }
    }

    private fun finish(result: Result) {
        main.post {
            val cb = callback ?: return@post
            callback = null
            main.removeCallbacks(timeout)
            mic?.stop(); mic = null
            cb(result)
        }
    }

    fun cancel() {
        callback = null
        main.removeCallbacks(timeout)
        mic?.stop(); mic = null
    }

    override fun close() {
        cancel()
        worker.post { engine?.close(); engine = null; thread.quitSafely() }
    }
}
