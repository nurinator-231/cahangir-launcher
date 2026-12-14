package com.cahangir.launcher.wake

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * MFCC features for the "Hey Cahangir" matcher: 16 kHz mono, 25 ms Hamming windows every 10 ms, 26 mel bands
 * (20–7600 Hz), 13 cepstra (c1..c13, c0 dropped so loudness does not matter), cepstral mean removed per utterance.
 *
 * Pure Kotlin, no Android: the same maths as the Python prototype the thresholds were tried with, and unit-tested.
 */
object Mfcc {
    const val SAMPLE_RATE = 16_000
    const val WINDOW = 400
    const val HOP = 160
    const val FFT = 512
    const val MELS = 26
    const val CEPSTRA = 13

    private val hamming = FloatArray(WINDOW) { (0.54 - 0.46 * cos(2 * PI * it / (WINDOW - 1))).toFloat() }
    private val filters: Array<FloatArray> = melFilters()
    private val dct: Array<FloatArray> = Array(CEPSTRA) { q ->
        FloatArray(MELS) { m -> cos(PI * (q + 1) * (m + 0.5) / MELS).toFloat() }
    }

    /** One row per 10 ms frame, [CEPSTRA] values each. Empty when [samples] is shorter than one window. */
    fun compute(samples: FloatArray): Array<FloatArray> {
        if (samples.size < WINDOW) return emptyArray()
        val x = FloatArray(samples.size)
        x[0] = samples[0]
        for (i in 1 until samples.size) x[i] = samples[i] - 0.97f * samples[i - 1]
        val frames = 1 + (x.size - WINDOW) / HOP
        val re = DoubleArray(FFT)
        val im = DoubleArray(FFT)
        val power = DoubleArray(FFT / 2 + 1)
        val out = Array(frames) { FloatArray(CEPSTRA) }
        val logMel = DoubleArray(MELS)
        for (f in 0 until frames) {
            val start = f * HOP
            for (i in 0 until FFT) {
                re[i] = if (i < WINDOW) (x[start + i] * hamming[i]).toDouble() else 0.0
                im[i] = 0.0
            }
            fft(re, im)
            for (k in power.indices) power[k] = (re[k] * re[k] + im[k] * im[k]) / FFT
            for (m in 0 until MELS) {
                var e = 0.0
                val w = filters[m]
                for (k in w.indices) if (w[k] != 0f) e += w[k] * power[k]
                logMel[m] = ln(max(e, 1e-10))
            }
            for (q in 0 until CEPSTRA) {
                var c = 0.0
                val d = dct[q]
                for (m in 0 until MELS) c += d[m] * logMel[m]
                out[f][q] = c.toFloat()
            }
        }
        for (q in 0 until CEPSTRA) {
            var mean = 0.0
            for (f in 0 until frames) mean += out[f][q]
            mean /= frames
            for (f in 0 until frames) out[f][q] = (out[f][q] - mean).toFloat()
        }
        return out
    }

    private fun mel(hz: Double) = 2595 * log10(1 + hz / 700)
    private fun hz(mel: Double) = 700 * (10.0.pow(mel / 2595) - 1)

    private fun melFilters(): Array<FloatArray> {
        val lo = mel(20.0)
        val hi = mel(7600.0)
        val bins = IntArray(MELS + 2) { i -> floor((FFT + 1) * hz(lo + (hi - lo) * i / (MELS + 1)) / SAMPLE_RATE).toInt() }
        return Array(MELS) { m ->
            val w = FloatArray(FFT / 2 + 1)
            val l = bins[m]; val c = bins[m + 1]; val r = bins[m + 2]
            for (k in l until c) w[k] = (k - l).toFloat() / max(c - l, 1)
            for (k in c until r) w[k] = (r - k).toFloat() / max(r - c, 1)
            w
        }
    }

    /** In-place iterative radix-2 FFT (size must be a power of two). */
    internal fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
