package com.cahangir.launcher.wake

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure tests of the wake-word maths with synthetic "phrases": a phrase is a sequence of tones, a different phrase is
 * a different sequence. Real speech is checked on the phone; this only guards the maths from regressions.
 */
class WakeMatchTest {
    private val rate = Mfcc.SAMPLE_RATE

    /** Tones of [freqs], each [partMs] long, slightly varied by [seed] like a person never says a word twice the same. */
    private fun phrase(freqs: List<Double>, partMs: Int = 150, stretch: Double = 1.0, seed: Int = 0, noise: Double = 0.01): FloatArray {
        val rnd = Random(seed)
        val out = ArrayList<Float>()
        for (f in freqs) {
            val n = (rate * partMs / 1000.0 * stretch).toInt()
            val jitter = 1.0 + (rnd.nextDouble() - 0.5) * 0.04
            for (i in 0 until n) {
                val t = i.toDouble() / rate
                val v = 0.4 * sin(2 * PI * f * jitter * t) + 0.2 * sin(2 * PI * 2 * f * jitter * t) + noise * (rnd.nextDouble() * 2 - 1)
                out += v.toFloat()
            }
        }
        return out.toFloatArray()
    }

    private val hey = listOf(300.0, 700.0, 450.0, 1200.0, 500.0)
    private val other = listOf(900.0, 250.0, 1500.0, 350.0, 800.0)

    @Test
    fun mfccShapeAndShortInput() {
        val f = Mfcc.compute(phrase(hey))
        assertTrue(f.isNotEmpty())
        assertEquals(Mfcc.CEPSTRA, f[0].size)
        // 750 ms at a 10 ms hop: (12000 - 400) / 160 + 1 frames.
        assertEquals((12000 - 400) / 160 + 1, f.size)
        assertEquals(0, Mfcc.compute(FloatArray(100)).size)
    }

    @Test
    fun fftOfASineHasItsPeakAtTheRightBin() {
        val n = 512
        val re = DoubleArray(n) { sin(2 * PI * 32 * it / n) }
        val im = DoubleArray(n)
        Mfcc.fft(re, im)
        val mag = DoubleArray(n / 2) { re[it] * re[it] + im[it] * im[it] }
        assertEquals(32, mag.indices.maxBy { mag[it] })
    }

    @Test
    fun samePhraseIsCloserThanAnotherPhraseEvenSaidSlowerOrFollowedByMore() {
        val template = Mfcc.compute(phrase(hey, seed = 1))
        val again = Mfcc.compute(phrase(hey, seed = 2))
        val slower = Mfcc.compute(phrase(hey, stretch = 1.3, seed = 3))
        val withCommand = Mfcc.compute(phrase(hey, seed = 4) + phrase(other, seed = 5))
        val different = Mfcc.compute(phrase(other, seed = 6))
        val dAgain = Dtw.prefixDistance(template, again)
        val dSlow = Dtw.prefixDistance(template, slower)
        val dCmd = Dtw.prefixDistance(template, withCommand)
        val dOther = Dtw.prefixDistance(template, different)
        assertTrue("again $dAgain vs other $dOther", dAgain < dOther / 2)
        assertTrue("slower $dSlow vs other $dOther", dSlow < dOther / 2)
        assertTrue("with command $dCmd vs other $dOther", dCmd < dOther / 2)
        assertEquals(Float.MAX_VALUE, Dtw.prefixDistance(emptyArray(), again))
    }

    private fun enrol(): WakeProfile {
        val recs = (0 until 3).map { WakeCalibration.Recording(0, Mfcc.compute(phrase(hey, seed = 10 + it, stretch = 1.0 + it * 0.05))) }
        val outcome = WakeCalibration.build(recs, listOf("Hey Cahangir"), now = 1L)
        assertTrue(outcome is WakeCalibration.Outcome.Ready)
        return (outcome as WakeCalibration.Outcome.Ready).profile
    }

    @Test
    fun matcherAcceptsTheEnrolledPhraseAndRejectsAnother() {
        val matcher = WakeMatcher(enrol())
        assertTrue(matcher.match(Mfcc.compute(phrase(hey, seed = 99, stretch = 0.95))).accepted)
        assertTrue(!matcher.match(Mfcc.compute(phrase(other, seed = 98))).accepted)
    }

    @Test
    fun calibrationAsksToRepeatAnOddRecording() {
        val good = (0 until 3).map { WakeCalibration.Recording(0, Mfcc.compute(phrase(hey, seed = 20 + it))) }
        val odd = WakeCalibration.Recording(0, Mfcc.compute(phrase(other, seed = 30)))
        val outcome = WakeCalibration.build(good + odd, listOf("Hey Cahangir"), now = 1L)
        assertEquals(WakeCalibration.Outcome.Repeat(listOf(3)), outcome)
    }

    @Test
    fun voiceCheckUsesTheVoiceprintAndSensitivity() {
        val base = FloatArray(16) { if (it < 8) 1f else 0f }
        fun near(seed: Int) = FloatArray(16) { base[it] + Random(seed + it).nextFloat() * 0.3f }
        val recs = (0 until 3).map { WakeCalibration.Recording(0, Mfcc.compute(phrase(hey, seed = 40 + it)), near(it * 7)) }
        val profile = (WakeCalibration.build(recs, listOf("Hey Cahangir"), 1L) as WakeCalibration.Outcome.Ready).profile
        val matcher = WakeMatcher(profile)
        assertTrue(profile.voiceprint != null)
        assertTrue(matcher.voiceAccepted(matcher.voiceSimilarity(near(500))))
        val stranger = FloatArray(16) { if (it >= 8) 1f else 0f }
        assertTrue(!matcher.voiceAccepted(matcher.voiceSimilarity(stranger)))
        assertTrue(profile.copy(sensitivity = WakeSensitivity.HIGH).voiceThreshold() < profile.copy(sensitivity = WakeSensitivity.LOW).voiceThreshold())
        assertTrue(profile.copy(sensitivity = WakeSensitivity.HIGH).phraseThreshold() > profile.copy(sensitivity = WakeSensitivity.LOW).phraseThreshold())
    }

    @Test
    fun withoutAVoiceprintEveryVoicePasses() {
        val matcher = WakeMatcher(enrol())
        assertTrue(matcher.voiceAccepted(matcher.voiceSimilarity(FloatArray(4) { 1f })))
    }
}
