package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------------------------
// Day modes: the Apps panel follows the day's plan (class, focus session, evening)
// ---------------------------------------------------------------------------------------------

/**
 * What part of the day it is, as the plan sees it. No mode = an ordinary free moment: the usual panel.
 * Persisted by name: never rename constants.
 */
@Serializable
enum class DayMode { CLASS, FOCUS, EVENING }

/**
 * How one mode changes home. Every field is optional in effect: a mode with no own apps, no start app and no
 * keywords changes nothing but the small mode label.
 */
@Serializable
data class ModeSetup(
    val enabled: Boolean = true,
    /** This mode has its own panel apps ([apps], even when empty). Off = the usual panel apps. */
    val customPanel: Boolean = false,
    /** Ordered, like the panel's own list. Uninstalled apps are hidden, not deleted. */
    val apps: List<AppKey> = emptyList(),
    /** A plan block whose title contains one of these (any case) is in this mode, whatever its kind. */
    val keywords: List<String> = emptyList(),
    /** Opened by "Start" on a block in this mode. */
    val startApp: AppKey? = null,
    /** "Start" also starts a Focus session for the rest of the block. */
    val startFocus: Boolean = true,
) {
    fun sanitized() = copy(
        apps = apps.distinct().take(MAX_APPS),
        keywords = keywords.map { it.trim().take(MAX_KEYWORD) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX_KEYWORDS),
    )

    companion object {
        const val MAX_APPS = 40
        const val MAX_KEYWORDS = 12
        const val MAX_KEYWORD = 32

        /** "fizika, riyazi" → ["fizika", "riyazi"]. */
        fun parseKeywords(text: String): List<String> =
            text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX_KEYWORDS)
    }
}

@Serializable
data class ModesConfig(
    /** The panel follows the plan. Off = always the usual panel (manual choices still work from the mode chip). */
    val enabled: Boolean = true,
    val classMode: ModeSetup = ModeSetup(),
    val focusMode: ModeSetup = ModeSetup(),
    val eveningMode: ModeSetup = ModeSetup(startFocus = false),
    /** Minutes from midnight: from here until the end of the day it is evening (when no plan block is on). */
    val eveningStartMin: Int = 20 * 60,
    /** The small mode label on the Apps panel while a mode is on. */
    val showChip: Boolean = true,
    /** "Start" on the current or next plan block (Next up widget and the ribbon's block details). */
    val startButton: Boolean = true,
) {
    fun setup(mode: DayMode): ModeSetup = when (mode) {
        DayMode.CLASS -> classMode
        DayMode.FOCUS -> focusMode
        DayMode.EVENING -> eveningMode
    }

    fun with(mode: DayMode, setup: ModeSetup): ModesConfig = when (mode) {
        DayMode.CLASS -> copy(classMode = setup)
        DayMode.FOCUS -> copy(focusMode = setup)
        DayMode.EVENING -> copy(eveningMode = setup)
    }

    fun sanitized() = copy(
        classMode = classMode.sanitized(),
        focusMode = focusMode.sanitized(),
        eveningMode = eveningMode.sanitized(),
        eveningStartMin = (eveningStartMin.coerceIn(MIN_EVENING, MAX_EVENING) / 15) * 15,
    )

    companion object {
        const val MIN_EVENING = 15 * 60
        const val MAX_EVENING = 23 * 60 + 45
    }
}

// ---------------------------------------------------------------------------------------------
// Mindful pause: a short breath before a distracting app, when it opens from this launcher
// ---------------------------------------------------------------------------------------------

/**
 * Honest limits: Android gives a normal app no way to stop other apps from opening. The pause only appears when a
 * distracting app is opened *from this launcher*. Focus sessions always ask first (that is what Focus is); this
 * adds the countdown and the same question during plan blocks.
 */
@Serializable
data class PauseConfig(
    val enabled: Boolean = true,
    /** Countdown before "Open anyway" becomes available. 0 = ask without waiting. */
    val seconds: Int = 5,
    /** Also pause during a class or a planned session of today's plan, without a Focus session. */
    val duringBlocks: Boolean = true,
) {
    fun sanitized() = copy(seconds = seconds.coerceIn(0, MAX_SECONDS))

    companion object {
        const val MAX_SECONDS = 15
    }
}
