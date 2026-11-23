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
) {
    fun isActive(nowMillis: Long): Boolean = activeUntilMillis > nowMillis

    /** Whole minutes remaining, rounded up; 0 when inactive. */
    fun remainingMinutes(nowMillis: Long): Int =
        if (!isActive(nowMillis)) 0 else ((activeUntilMillis - nowMillis + 59_999L) / 60_000L).toInt()

    fun shouldConfirmLaunch(packageName: String, nowMillis: Long): Boolean =
        isActive(nowMillis) && packageName in distractingPackages

    companion object {
        val presetsMinutes = listOf(15, 25, 50, 90)
    }
}
