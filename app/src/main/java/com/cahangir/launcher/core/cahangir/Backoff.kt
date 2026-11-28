package com.cahangir.launcher.core.cahangir

import kotlin.random.Random

/** Retry delays for failed syncs: exponential with "full jitter", so devices never retry in lockstep. */
object Backoff {
    const val BASE_MS = 30_000L
    const val CAP_MS = 6 * 3600_000L
    const val FLOOR_MS = 5_000L

    /** Delay before retry number [attempt] (0 = first retry): uniform in [FLOOR, min(CAP, BASE·2^attempt)]. */
    fun delayMs(attempt: Int, random: Random = Random.Default): Long {
        val exp = BASE_MS shl attempt.coerceIn(0, 20)
        val ceiling = minOf(CAP_MS, if (exp <= 0) CAP_MS else exp)
        return FLOOR_MS + random.nextLong(0, maxOf(1L, ceiling - FLOOR_MS + 1))
    }

    /** A server-provided Retry-After wins over the computed delay (but never below the floor). */
    fun withRetryAfter(computed: Long, retryAfterSeconds: Long?): Long =
        if (retryAfterSeconds != null && retryAfterSeconds > 0) maxOf(FLOOR_MS, retryAfterSeconds * 1000) else computed
}
