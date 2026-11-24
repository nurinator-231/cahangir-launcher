package com.cahangir.launcher.core.model

/**
 * Focus Mode data model.
 *
 * IMPORTANT: Focus Mode does not block apps. Android provides no public API for a
 * normal app to prevent other apps from launching. While a session is active the
 * launcher only asks for confirmation before opening apps marked as distracting
 * *from this launcher*. Real enforcement is a separate future investigation.
 */
data class FocusState(
    val activeUntilMillis: Long = 0L,
    val distractingPackages: Set<String> = emptySet(),
    /** > 0 while a session is paused: the time that was left when it was paused. */
    val pausedRemainingMillis: Long = 0L,
) {
    fun isActive(nowMillis: Long): Boolean = activeUntilMillis > nowMillis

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

    fun started(nowMillis: Long, minutes: Int) =
        copy(activeUntilMillis = nowMillis + minutes.coerceIn(1, MAX_MINUTES) * 60_000L, pausedRemainingMillis = 0L)

    fun paused(nowMillis: Long) =
        if (!isActive(nowMillis)) this else copy(activeUntilMillis = 0L, pausedRemainingMillis = activeUntilMillis - nowMillis)

    fun resumed(nowMillis: Long) =
        if (!isPaused(nowMillis)) this else copy(activeUntilMillis = nowMillis + pausedRemainingMillis, pausedRemainingMillis = 0L)

    fun ended() = copy(activeUntilMillis = 0L, pausedRemainingMillis = 0L)

    companion object {
        val presetsMinutes = listOf(15, 25, 50, 90)
        const val DEFAULT_MINUTES = 25
        const val MAX_MINUTES = 240
    }
}
