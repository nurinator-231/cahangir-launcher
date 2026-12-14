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
            }
        }, "cahangir-mic").apply { start() }
        return true
    }

    fun stop() {
        running = false
        thread?.let { if (it !== Thread.currentThread()) it.join(1000) }
        thread = null
    }

    companion object {
        const val CHUNK = 512
        private const val TAG = "CahangirWake"
    }
}
