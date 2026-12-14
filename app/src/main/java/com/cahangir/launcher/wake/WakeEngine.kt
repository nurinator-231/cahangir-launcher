package com.cahangir.launcher.wake

import android.content.Context
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.Closeable
import java.io.File

/** One stretch of speech the voice detector cut out, with what the matcher made of it. */
class Heard(
    val samples: FloatArray,
    val features: Array<FloatArray>,
    /** Unit-length speaker embedding of the first [MAX_WAKE_SECONDS], or null without the speaker model. */
    val embedding: FloatArray?,
) {
    val seconds: Float get() = samples.size / Mfcc.SAMPLE_RATE.toFloat()

    companion object { const val MAX_WAKE_SECONDS = 2.5f }
}

/**
 * The listening pipeline, all on the phone: Silero voice activity detection (sherpa-onnx) cuts the microphone stream
 * into stretches of speech; each stretch becomes MFCC features and, when the speaker model is on the phone, a
 * speaker embedding. [WakeMatcher] then decides. Not thread-safe: feed it from one thread.
 */
class WakeEngine(context: Context, speakerModel: File?) : Closeable {
    private val vad = Vad(
        context.assets,
        VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = WakeStore.VAD_ASSET,
                threshold = 0.5f,
                minSilenceDuration = 0.3f,
                minSpeechDuration = 0.25f,
                windowSize = MicCapture.CHUNK,
                maxSpeechDuration = 5.0f,
            ),
            sampleRate = Mfcc.SAMPLE_RATE,
            numThreads = 1,
        ),
    )
    private val speaker: SpeakerEmbeddingExtractor? = speakerModel?.takeIf { it.isFile }?.let {
        runCatching { SpeakerEmbeddingExtractor(null, SpeakerEmbeddingExtractorConfig(model = it.absolutePath, numThreads = 1)) }.getOrNull()
    }

    val hasSpeakerCheck: Boolean get() = speaker != null

    /** Feeds one microphone chunk; returns the stretches of speech that ended in it (usually none). */
    fun accept(chunk: FloatArray): List<Heard> {
        vad.acceptWaveform(chunk)
        if (vad.empty()) return emptyList()
        val out = ArrayList<Heard>(1)
        while (!vad.empty()) {
            val samples = vad.front().samples
            vad.pop()
            out += describe(samples)
        }
        return out
    }

    /** Whether someone is speaking right now (for the level indicator during setup). */
    fun speaking(): Boolean = vad.isSpeechDetected()

    fun reset() = vad.reset()

    fun describe(samples: FloatArray): Heard {
        val maxWake = (Heard.MAX_WAKE_SECONDS * Mfcc.SAMPLE_RATE).toInt()
        // Only the start matters for the wake phrase; a command said in the same breath is cut off here.
        val head = if (samples.size > 2 * maxWake) samples.copyOf(2 * maxWake) else samples
        val features = Mfcc.compute(head)
        val embedding = speaker?.let { ex ->
            val stream = ex.createStream()
            try {
                stream.acceptWaveform(if (samples.size > maxWake) samples.copyOf(maxWake) else samples, Mfcc.SAMPLE_RATE)
                stream.inputFinished()
                if (ex.isReady(stream)) Voiceprint.unit(ex.compute(stream)) else null
            } finally {
                stream.release()
            }
        }
        return Heard(samples, features, embedding)
    }

    override fun close() {
        vad.release()
        speaker?.release()
    }
}
