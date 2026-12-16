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

// ---------------------------------------------------------------------------------------------
// Home gestures
// ---------------------------------------------------------------------------------------------

/** A gesture on empty home space. Swipe up always opens All apps (the launcher's own spine). */
@Serializable
enum class HomeGesture { DOUBLE_TAP, SWIPE_DOWN, SWIPE_LEFT, SWIPE_RIGHT }

/**
 * What a home gesture does. Persisted by name: never rename constants (unknown names fall back to the default).
 * LOCK_SCREEN, RECENTS and SCREENSHOT need the optional "Cahangir home actions" accessibility service, which the
 * user turns on in Android's settings; without it the launcher says so instead of failing silently.
 */
@Serializable
enum class GestureAction {
    NONE, LOCK_SCREEN, NOTIFICATIONS, QUICK_SETTINGS, ALL_APPS, SEARCH, RECENTS, SCREENSHOT,
    ASSISTANT, VOICE, FOCUS, PLAN, TOOLS, OPEN_APP;

    /** Done through the home actions service (Android offers no other way to a normal app). */
    val needsService: Boolean get() = this == LOCK_SCREEN || this == RECENTS || this == SCREENSHOT
}

@Serializable
data class GestureSetup(
    val action: GestureAction = GestureAction.NONE,
    /** For [GestureAction.OPEN_APP]. */
    val app: AppKey? = null,
) {
    /** Whether the gesture does anything at all (an "open app" with no app does nothing). */
    val active: Boolean get() = action != GestureAction.NONE && (action != GestureAction.OPEN_APP || app != null)
}

@Serializable
data class GesturesConfig(
    val doubleTap: GestureSetup = GestureSetup(GestureAction.LOCK_SCREEN),
    val swipeDown: GestureSetup = GestureSetup(GestureAction.NOTIFICATIONS),
    val swipeLeft: GestureSetup = GestureSetup(),
    val swipeRight: GestureSetup = GestureSetup(),
) {
    fun setup(gesture: HomeGesture): GestureSetup = when (gesture) {
        HomeGesture.DOUBLE_TAP -> doubleTap
        HomeGesture.SWIPE_DOWN -> swipeDown
        HomeGesture.SWIPE_LEFT -> swipeLeft
        HomeGesture.SWIPE_RIGHT -> swipeRight
    }

    fun with(gesture: HomeGesture, setup: GestureSetup): GesturesConfig = when (gesture) {
        HomeGesture.DOUBLE_TAP -> copy(doubleTap = setup)
        HomeGesture.SWIPE_DOWN -> copy(swipeDown = setup)
        HomeGesture.SWIPE_LEFT -> copy(swipeLeft = setup)
        HomeGesture.SWIPE_RIGHT -> copy(swipeRight = setup)
    }

    /** Any gesture that needs the home actions service. */
    val needsService: Boolean get() = HomeGesture.entries.any { setup(it).let { s -> s.active && s.action.needsService } }

    companion object {
        /** A horizontal swipe counts past this distance (dp), and only when clearly sideways. */
        const val SWIPE_DP = 72f

        /** Which sideways gesture a finished drag of [dx] × [dy] px is, if any (pure, unit-tested). */
        fun horizontal(dx: Float, dy: Float, thresholdPx: Float): HomeGesture? = when {
            kotlin.math.abs(dx) < thresholdPx || kotlin.math.abs(dx) < kotlin.math.abs(dy) * 1.5f -> null
            dx < 0 -> HomeGesture.SWIPE_LEFT
            else -> HomeGesture.SWIPE_RIGHT
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Universal search: what the All apps search field finds besides apps
// ---------------------------------------------------------------------------------------------

/** Persisted by name: never rename constants. */
@Serializable
enum class WebEngine(val url: String) {
    GOOGLE("https://www.google.com/search?q="),
    DUCKDUCKGO("https://duckduckgo.com/?q="),
    BING("https://www.bing.com/search?q="),
}

@Serializable
data class SearchConfig(
    val calculator: Boolean = true,
    val settings: Boolean = true,
    /** Off until the user turns it on and allows contacts access. */
    val contacts: Boolean = false,
    /** Blocks and items in the Cahangir plan. */
    val plan: Boolean = true,
    val web: Boolean = true,
    val engine: WebEngine = WebEngine.GOOGLE,
    /** Enter in the search field with no app match searches the web. */
    val enterSearchesWeb: Boolean = true,
)

// ---------------------------------------------------------------------------------------------
// The evening: a short wrap-up of the day on home, and a warm dim over the launcher
// ---------------------------------------------------------------------------------------------

/**
 * Honest limits: the warm dim tints this launcher (home, All apps, its own pages), not other apps. Android's own
 * eye comfort / night light setting covers the whole screen.
 */
@Serializable
data class EveningConfig(
    /** A small "Today" pill on home in the evening; it opens the day's wrap-up (done, still open, tomorrow's first item). */
    val wrapUp: Boolean = true,
    val warmDim: Boolean = true,
    /** Percent of warm shade at full strength. */
    val dimStrength: Int = 28,
    /** The dim grows over this many minutes after the evening starts (0 = at once). */
    val rampMinutes: Int = 60,
    /** Minutes from midnight: the dim ends here in the morning. */
    val dimEndMin: Int = 6 * 60,
) {
    fun sanitized() = copy(
        dimStrength = dimStrength.coerceIn(MIN_STRENGTH, MAX_STRENGTH),
        rampMinutes = rampMinutes.coerceIn(0, MAX_RAMP),
        dimEndMin = (dimEndMin.coerceIn(0, MAX_END) / 15) * 15,
    )

    companion object {
        const val MIN_STRENGTH = 5
        const val MAX_STRENGTH = 60
        const val MAX_RAMP = 180
        const val MAX_END = 12 * 60
    }
}

// ---------------------------------------------------------------------------------------------
// Notifications: dots and previews on icons, and batched delivery (all through an opt-in listener)
// ---------------------------------------------------------------------------------------------

/** Persisted by name: never rename constants. */
@Serializable
enum class BadgeStyle { DOT, COUNT }

/**
 * Everything here needs Android's "Notification access" for Cahangir, which the user turns on themselves. Nothing
 * read from notifications leaves the phone; batched ones are kept on the phone only until they are delivered.
 */
@Serializable
data class NotificationsConfig(
    /** A dot (or number) on app icons that have notifications. */
    val dots: Boolean = true,
    val badgeStyle: BadgeStyle = BadgeStyle.DOT,
    /** The newest notifications of an app at the top of its long-press menu. */
    val preview: Boolean = true,
    /** Hold notifications of [batchedApps] out of the shade and deliver them together at [deliveryTimes]. */
    val batching: Boolean = false,
    /** Package names. */
    val batchedApps: List<String> = emptyList(),
    /** Minutes from midnight, in order. */
    val deliveryTimes: List<Int> = listOf(12 * 60 + 30, 18 * 60, 21 * 60),
) {
    fun sanitized() = copy(
        batchedApps = batchedApps.filter { it.isNotBlank() }.distinct().take(MAX_BATCHED),
        deliveryTimes = deliveryTimes.map { (it.coerceIn(0, 24 * 60 - 1) / 15) * 15 }.distinct().sorted().take(MAX_TIMES)
            .ifEmpty { listOf(18 * 60) },
    )

    companion object {
        const val MAX_BATCHED = 60
        const val MAX_TIMES = 6
    }
}
