package com.cahangir.launcher.wake

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

/**
 * The personal wake-word matcher. Why templates and not a ready-made wake-word model: the open English keyword
 * spotter we tried (sherpa-onnx, GigaSpeech) did not reliably hear "Cahangir" said the Azerbaijani way, and the
 * paid engines need a key. Comparing what you say with your own recordings (dynamic time warping over MFCC) needs
 * no training and no network, and it learns exactly your voice and accent. A separate voiceprint check
 * ([Voiceprint]) keeps other people from waking it.
 *
 * Everything here is pure Kotlin and unit-tested; the microphone and the neural models live in [WakeEngine].
 */
object Dtw {
    /**
     * Distance between a [template] (fully used) and the start of a [segment] whose end is free, so
     * "Hey Cahangir, saat 4-də boşammı?" still matches the template "Hey Cahangir". Frame distance is the cosine
     * distance between MFCC rows; the result is the mean distance along the best path (0 = identical).
     * Returns [Float.MAX_VALUE] when either side is empty.
     */
    fun prefixDistance(template: Array<FloatArray>, segment: Array<FloatArray>): Float {
        val t = template.size
        if (t == 0 || segment.isEmpty()) return Float.MAX_VALUE
        val s = min(segment.size, 2 * t) // a wake phrase is never said more than twice as slowly
        val tn = Array(t) { normalized(template[it]) }
        val sn = Array(s) { normalized(segment[it]) }
        val cost = Array(t + 1) { FloatArray(s + 1) { Float.MAX_VALUE } }
        val steps = Array(t + 1) { IntArray(s + 1) }
        cost[0][0] = 0f
        // Sakoe-Chiba style band around the diagonal stretched to the segment length.
        val band = max(8, t / 2)
        for (i in 1..t) {
            val centre = i
            val from = max(1, centre - band)
            val to = min(s, centre * 2 + band)
            for (j in from..to) {
                var best = Float.MAX_VALUE; var bestSteps = 0
                fun consider(c: Float, n: Int) {
                    if (c == Float.MAX_VALUE) return
                    if (best == Float.MAX_VALUE || c / max(n, 1) < best / max(bestSteps, 1)) { best = c; bestSteps = n }
                }
                consider(cost[i - 1][j - 1], steps[i - 1][j - 1])
                consider(cost[i - 1][j], steps[i - 1][j])
                consider(cost[i][j - 1], steps[i][j - 1])
                if (best == Float.MAX_VALUE) continue
                cost[i][j] = best + (1f - dot(tn[i - 1], sn[j - 1]))
                steps[i][j] = bestSteps + 1
            }
        }
        var result = Float.MAX_VALUE
        for (j in max(1, t / 2)..s) {
            val c = cost[t][j]
            if (c != Float.MAX_VALUE) result = min(result, c / steps[t][j])
        }
        return result
    }

    private fun normalized(v: FloatArray): FloatArray {
        var n = 0.0
        for (x in v) n += x * x
        val inv = (1.0 / (sqrt(n) + 1e-9)).toFloat()
        return FloatArray(v.size) { v[it] * inv }
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var d = 0f
        for (i in a.indices) d += a[i] * b[i]
        return d
    }
}

/** How easily Cahangir wakes. Higher = wakes from farther away and in more noise, but more false wake-ups. */
enum class WakeSensitivity(val phraseFactor: Float, val voiceFactor: Float) {
    LOW(1.0f, 1.1f),
    NORMAL(1.15f, 1.0f),
    HIGH(1.35f, 0.85f),
}

/** The three wake phrases the user asked for. Each is recorded [WakeCalibration.REPEATS] times. */
enum class WakePhrase(val text: String) {
    HEY("Hey Cahangir"),
    AY("Ay Cahangir"),
    AE("Ae Cahangir"),
}

/**
 * What the phone remembers about the user's voice: MFCC templates of their wake phrases and, if the voice model
 * was available, a voiceprint (an average speaker embedding). No audio is kept.
 */
@Serializable
data class WakeProfile(
    val version: Int = 1,
    val phrases: List<String>,
    /** templates[i] belongs to phrases[templatePhrase[i]]; each template is frames × 13 MFCC. */
    val templates: List<List<List<Float>>>,
    val templatePhrase: List<Int>,
    /** Distance a phrase must stay under at NORMAL sensitivity, before [WakeSensitivity.phraseFactor]. */
    val phraseBase: Float,
    /** Unit-length speaker embedding, or null when the voice check was skipped. */
    val voiceprint: List<Float>? = null,
    /** Cosine similarity the voice must reach at NORMAL sensitivity, before [WakeSensitivity.voiceFactor]. */
    val voiceBase: Float = 0f,
    val sensitivity: WakeSensitivity = WakeSensitivity.NORMAL,
    val createdAt: Long = 0,
) {
    fun phraseThreshold(): Float = phraseBase * sensitivity.phraseFactor
    fun voiceThreshold(): Float = (voiceBase * sensitivity.voiceFactor).coerceIn(0.2f, 0.85f)
    fun templateArrays(): List<Array<FloatArray>> = templates.map { t -> Array(t.size) { r -> t[r].toFloatArray() } }
}

/** The result of comparing one stretch of speech with the profile. */
data class PhraseMatch(val distance: Float, val phrase: Int, val accepted: Boolean)

class WakeMatcher(private val profile: WakeProfile) {
    private val templates = profile.templateArrays()

    fun match(features: Array<FloatArray>): PhraseMatch {
        var best = Float.MAX_VALUE
        var phrase = -1
        templates.forEachIndexed { i, t ->
            val d = Dtw.prefixDistance(t, features)
            if (d < best) { best = d; phrase = profile.templatePhrase[i] }
        }
        return PhraseMatch(best, phrase, phrase >= 0 && best < profile.phraseThreshold())
    }

    /** Cosine similarity of a unit-length [embedding] with the voiceprint; 1 when there is no voiceprint. */
    fun voiceSimilarity(embedding: FloatArray): Float {
        val vp = profile.voiceprint ?: return 1f
        return Voiceprint.cosine(vp.toFloatArray(), embedding)
    }

    fun voiceAccepted(similarity: Float): Boolean = profile.voiceprint == null || similarity >= profile.voiceThreshold()
    val phraseLimit: Float get() = profile.phraseThreshold()
    val voiceLimit: Float get() = if (profile.voiceprint == null) 0f else profile.voiceThreshold()
}

object Voiceprint {
    fun unit(v: FloatArray): FloatArray {
        var n = 0.0
        for (x in v) n += x * x
        val inv = (1.0 / (sqrt(n) + 1e-9)).toFloat()
        return FloatArray(v.size) { v[it] * inv }
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        val ua = unit(a); val ub = unit(b)
        var d = 0f
        for (i in ua.indices) d += ua[i] * ub[i]
        return d
    }

    fun average(embeddings: List<FloatArray>): FloatArray {
        val dim = embeddings.first().size
        val sum = FloatArray(dim)
        for (e in embeddings) { val u = unit(e); for (i in 0 until dim) sum[i] += u[i] }
        return unit(sum)
    }
}

/**
 * Turns the enrolment recordings into a [WakeProfile], or says which recordings to repeat.
 *
 * Phrase threshold: the 90th percentile of distances between recordings of the SAME phrase (how much the user's
 * own repetitions differ), with a floor so a very consistent speaker is not made impossible to match.
 * Voice threshold: 80 % of the lowest leave-one-out similarity of the user's own recordings to their voiceprint.
 */
object WakeCalibration {
    const val REPEATS = 3
    const val MIN_SECONDS = 0.35f
    const val MAX_SECONDS = 2.5f
    private const val PHRASE_FLOOR = 0.12f
    private const val PHRASE_CEILING = 0.30f
    private const val OUTLIER_FLOOR = 0.2f

    class Recording(val phrase: Int, val features: Array<FloatArray>, val embedding: FloatArray? = null)

    sealed interface Outcome {
        data class Ready(val profile: WakeProfile) : Outcome
        /** Indexes (into the recordings list) that differ too much from the other takes of the same phrase. */
        data class Repeat(val indexes: List<Int>) : Outcome
    }

    fun lengthOk(seconds: Float): Boolean = seconds in MIN_SECONDS..MAX_SECONDS

    fun build(recordings: List<Recording>, phrases: List<String>, now: Long, sensitivity: WakeSensitivity = WakeSensitivity.NORMAL): Outcome {
        require(recordings.isNotEmpty())
        val same = mutableListOf<Float>()
        // For each take, how close its NEAREST other take of the same phrase is. One bad take stays far from all the
        // others, while a good take always has a near twin, so a single bad take cannot hide among the good ones.
        val nearest = FloatArray(recordings.size)
        for ((i, a) in recordings.withIndex()) {
            val ds = recordings.withIndex()
                .filter { (j, b) -> j != i && b.phrase == a.phrase }
                .map { (_, b) -> Dtw.prefixDistance(a.features, b.features) }
            same += ds
            nearest[i] = ds.minOrNull() ?: 0f
        }
        val typical = nearest.sorted().let { it[(it.size - 1) / 2] }
        val outliers = nearest.indices.filter { nearest[it] > max(1.8f * typical, OUTLIER_FLOOR) }
        if (outliers.isNotEmpty()) return Outcome.Repeat(outliers)
        val p90 = same.sorted().let { if (it.isEmpty()) PHRASE_FLOOR else it[min(it.size - 1, (it.size * 9) / 10)] }
        val phraseBase = p90.coerceIn(PHRASE_FLOOR, PHRASE_CEILING)

        val embeddings = recordings.mapNotNull { it.embedding }
        var voiceprint: List<Float>? = null
        var voiceBase = 0f
        if (embeddings.size == recordings.size && embeddings.size >= 2) {
            val vp = Voiceprint.average(embeddings)
            val loo = embeddings.indices.map { i -> Voiceprint.cosine(Voiceprint.average(embeddings.filterIndexed { j, _ -> j != i }), embeddings[i]) }
            voiceprint = vp.toList()
            voiceBase = (0.8f * loo.min()).coerceIn(0.25f, 0.7f)
        }
        return Outcome.Ready(
            WakeProfile(
                phrases = phrases,
                templates = recordings.map { r -> r.features.map { it.toList() } },
                templatePhrase = recordings.map { it.phrase },
                phraseBase = phraseBase,
                voiceprint = voiceprint,
                voiceBase = voiceBase,
                sensitivity = sensitivity,
                createdAt = now,
            ),
        )
    }
}
