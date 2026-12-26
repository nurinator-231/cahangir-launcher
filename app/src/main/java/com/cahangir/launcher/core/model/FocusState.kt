package com.cahangir.launcher.core.model

/**
 * Focus Mode data model.
 *
 * A plain session asks before opening apps marked as distracting from this launcher. A [locked] session (the
 * default, asked for: "once Focus is on it must not close until the time is up") can't be paused or ended, and
 * distracting apps are blocked: in the launcher always, and everywhere else while the user has turned on the
 * Cahangir focus guard (an accessibility service, core/guard). The only way out is the emergency exit
 * (core/guard/GuardRules.Pass), after which the same session goes on.
 */
data class FocusState(
    val activeUntilMillis: Long = 0L,
    val distractingPackages: Set<String> = emptySet(),
    /** > 0 while a session is paused: the time that was left when it was paused. */
    val pausedRemainingMillis: Long = 0L,
    /** No pause, no end and distracting apps blocked until the time is up. */
    val locked: Boolean = false,
    /** When the session started (for the ring of time left); 0 for sessions from before it was kept. */
    val startedAtMillis: Long = 0L,
) {
    /** The part of the session still left, 0..1 (for the ring); 1 when the start is unknown. */
    fun remainingFraction(nowMillis: Long): Float {
        val total = when {
            isActive(nowMillis) && startedAtMillis > 0L && startedAtMillis < activeUntilMillis -> activeUntilMillis - startedAtMillis
            isPaused(nowMillis) && startedAtMillis > 0 -> maxOf(pausedRemainingMillis, nowMillis - startedAtMillis)
            else -> return if (hasSession(nowMillis)) 1f else 0f
        }
        return (remainingMillis(nowMillis).toFloat() / total).coerceIn(0f, 1f)
    }

    fun isActive(nowMillis: Long): Boolean = activeUntilMillis > nowMillis

    /** A locked session is running now. */
    fun isLocked(nowMillis: Long): Boolean = locked && isActive(nowMillis)

    /** Paused sessions do not count as active: launches are not confirmed while paused. */
    fun isPaused(nowMillis: Long): Boolean = !isActive(nowMillis) && pausedRemainingMillis > 0L

    /** Running or paused. */
    fun hasSession(nowMillis: Long): Boolean = isActive(nowMillis) || isPaused(nowMillis)

    fun remainingMillis(nowMillis: Long): Long = when {
        isActive(nowMillis) -> activeUntilMillis - nowMillis
        isPaused(nowMillis) -> pausedRemainingMillis
        else -> 0L
    }

    /** Whole minutes remaining, rounded up; 0 without a session. */
    fun remainingMinutes(nowMillis: Long): Int = ((remainingMillis(nowMillis) + 59_999L) / 60_000L).toInt()

    fun shouldConfirmLaunch(packageName: String, nowMillis: Long): Boolean =
        isActive(nowMillis) && packageName in distractingPackages

    /** A locked session already running is never replaced or shortened by a new start. */
    fun started(nowMillis: Long, minutes: Int, lock: Boolean = false) = if (isLocked(nowMillis)) this else
        copy(activeUntilMillis = nowMillis + minutes.coerceIn(1, MAX_MINUTES) * 60_000L, pausedRemainingMillis = 0L, locked = lock, startedAtMillis = nowMillis)

    /** Until [until], for an item of the calendar. A session that is running is only ever made longer. */
    fun startedUntil(nowMillis: Long, until: Long, lock: Boolean): FocusState {
        val end = until.coerceIn(nowMillis, nowMillis + MAX_PLANNED_MS)
        return if (isActive(nowMillis)) copy(activeUntilMillis = maxOf(activeUntilMillis, end), locked = locked || lock)
        else copy(activeUntilMillis = end, pausedRemainingMillis = 0L, locked = lock, startedAtMillis = nowMillis)
    }

    fun paused(nowMillis: Long) =
        if (!isActive(nowMillis) || isLocked(nowMillis)) this else copy(activeUntilMillis = 0L, pausedRemainingMillis = activeUntilMillis - nowMillis)

    fun resumed(nowMillis: Long) =
        if (!isPaused(nowMillis)) this else copy(activeUntilMillis = nowMillis + pausedRemainingMillis, pausedRemainingMillis = 0L)

    /** Ends the session; a locked one runs until its time is up (then it ends by itself). */
    fun ended(nowMillis: Long = Long.MAX_VALUE) =
        if (isLocked(nowMillis)) this else copy(activeUntilMillis = 0L, pausedRemainingMillis = 0L, locked = false)

    companion object {
        val presetsMinutes = listOf(15, 25, 50, 90)
        const val DEFAULT_MINUTES = 25
        const val MAX_MINUTES = 240
        private const val MAX_PLANNED_MS = 12 * 3_600_000L
    }
}
