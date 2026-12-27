package com.cahangir.launcher.wake

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log

/**
 * Reads the microphone at 16 kHz mono on its own thread and hands over 32 ms chunks (512 samples, the size the
 * Silero voice detector expects) as floats in -1..1. Audio is never written anywhere.
 */
class MicCapture(private val onChunk: (FloatArray) -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null

    val isRunning: Boolean get() = running

    /** False when the microphone could not be opened (no permission, or another app holds it exclusively). */
    @SuppressLint("MissingPermission") // callers check RECORD_AUDIO first; a SecurityException is caught below
    fun start(): Boolean {
        if (running) return true
        // A capture stopped just before (stop(wait = false)) may still be letting go of the microphone: give it a
        // moment so the two never hold it together. This runs ~0.7 s after the stop (HomeWake), so it rarely waits.
        previous?.takeIf { it.isAlive && it !== Thread.currentThread() }?.join(PREVIOUS_WAIT_MS)
        val min = AudioRecord.getMinBufferSize(Mfcc.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val record = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Mfcc.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, Mfcc.SAMPLE_RATE))
        } catch (e: Exception) {
            Log.w(TAG, "Microphone unavailable", e)
            return false
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) { record.release(); return false }
        running = true
        thread = Thread({
            val buf = ShortArray(CHUNK)
            val since = android.os.SystemClock.elapsedRealtime()
            try {
                record.startRecording()
                while (running) {
                    val n = record.read(buf, 0, CHUNK)
                    if (n < 0) break
                    if (n > 0) onChunk(FloatArray(n) { buf[it] / 32768f })
                }
            } catch (e: Exception) {
                Log.w(TAG, "Microphone stopped", e)
            } finally {
                runCatching { record.stop() }
                record.release()
                running = false
                com.cahangir.launcher.core.system.UseLog.add(com.cahangir.launcher.core.system.UseLog.What.MIC_MS, android.os.SystemClock.elapsedRealtime() - since)
            }
        }, "cahangir-mic").apply { start() }
        previous = thread
        return true
    }

    /**
     * Stops reading. With [wait] (the default) it blocks until the microphone is released (up to 1 s). Without it
     * it returns at once and the capture thread releases the microphone by itself: used on the launcher's main thread
     * when an app is being opened, where every millisecond of waiting delays the app (onPause).
     * At most one chunk already being read may still be delivered after a stop without waiting.
     */
    fun stop(wait: Boolean = true) {
        running = false
        if (wait) thread?.let { if (it !== Thread.currentThread()) it.join(1000) }
        thread = null
    }

    companion object {
        /** The newest capture thread, so a new capture can wait for the previous one to release the microphone. */
        @Volatile private var previous: Thread? = null
        private const val PREVIOUS_WAIT_MS = 300L
        const val CHUNK = 512
        private const val TAG = "CahangirWake"
    }
}
