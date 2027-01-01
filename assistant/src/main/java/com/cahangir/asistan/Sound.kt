package com.cahangir.asistan

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** The sound of the opening, calculated on the phone. Silent when the phone is on silent or vibrate. */
class Sound(private val context: Context) {
    private var track: AudioTrack? = null

    private class Note(val f: Double, val at: Double, val len: Double, val v: Double)
    private fun chord(t: Double, v: Double) = listOf(146.8 to 1.0, 220.0 to .7, 293.7 to .55, 440.0 to .3, 587.3 to .14)
        .mapIndexed { i, (f, k) -> Note(f, t + i * .045, 2.2 - i * .2, v * k) }
    private fun knock(t: Double, v: Double) = listOf(Note(196.0, t, .14, v), Note(587.0, t, .05, v * .3))

    /** [from]: where in the opening it starts. */
    fun opening(from: Double) = play(((0 until 8).map { Note(660.0 + it * 18, .5 + it * .05, .05, .05) } +
        Note(73.4, 1.45, 1.6, .2) + chord(2.7, .2) + knock(3.05, .14)).map { Note(it.f, it.at - from, it.len, it.v) }.filter { it.at >= 0 })
    fun done() = play(chord(0.0, .16))
    fun tick() = play(knock(0.0, .14))

    private fun play(notes: List<Note>) {
        if (context.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        Thread {
            val rate = 44100
            val out = ShortArray((notes.maxOf { it.at + it.len } * rate).toInt() + 1)
            val sum = FloatArray(out.size)
            for (n in notes) {
                val a = (n.at * rate).toInt(); val count = (n.len * rate).toInt()
                for (i in 0 until min(count, sum.size - a)) {
                    val t = i / rate.toDouble()
                    val env = min(1.0, t / .012) * exp(-5.5 * t / n.len) * min(1.0, (count - i) / 400.0)
                    sum[a + i] += (sin(2 * PI * n.f * t) * env * n.v).toFloat()
                }
            }
            for (i in out.indices) out[i] = (sum[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()
            try {
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(out.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                t.write(out, 0, out.size)
                synchronized(this) { track?.release(); track = t; t.play() }
            } catch (_: Exception) { /* no sound is no reason to stop */ }
        }.start()
    }

    fun release() = synchronized(this) { track?.release(); track = null }
}
