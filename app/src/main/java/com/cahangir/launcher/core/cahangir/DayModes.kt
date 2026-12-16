package com.cahangir.launcher.core.cahangir

import com.cahangir.launcher.core.config.DayMode
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.ModesConfig
import com.cahangir.launcher.core.config.PauseConfig
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.FocusState

/**
 * The plan-aware parts of home, without any UI (unit-tested): which day mode is on, which panel apps it shows,
 * what "Start" on a block does, and when a distracting app gets a mindful pause.
 */
object DayModes {

    /**
     * A choice made by hand on the mode chip. [mode] null = "Normal" (no mode). It lasts until [untilMillis]
     * (the end of the day, or the end of a block started early); "Auto" removes it.
     */
    data class Override(val mode: DayMode?, val untilMillis: Long) {
        fun encode(): String = "${mode?.name ?: NORMAL}|$untilMillis"

        companion object {
            private const val NORMAL = "NORMAL"

            fun decode(raw: String?): Override? {
                val parts = raw?.split('|') ?: return null
                if (parts.size != 2) return null
                val until = parts[1].toLongOrNull() ?: return null
                val mode = if (parts[0] == NORMAL) null else DayMode.entries.firstOrNull { it.name == parts[0] } ?: return null
                return Override(mode, until)
            }
        }
    }

    /** The mode of one plan block: a keyword in its title first, else its kind (a commitment = class, a session = focus). */
    fun modeOf(cfg: ModesConfig, span: DayRibbon.Span): DayMode? {
        if (span.kind == FREE) return null
        val title = span.title.lowercase()
        if (title.isNotBlank()) {
            // Focus keywords first: "Physics study" with a "physics" class keyword is still study time if the user says so.
            for (mode in KEYWORD_ORDER) {
                val setup = cfg.setup(mode)
                if (setup.keywords.any { it.isNotBlank() && title.contains(it.lowercase()) }) return mode
            }
        }
        return if (span.kind == WORK) DayMode.FOCUS else DayMode.CLASS
    }

    /**
     * The mode on now. A hand-made choice wins until it runs out; then (when automatic modes are on) the current
     * plan block decides; outside blocks, from [ModesConfig.eveningStartMin] on it is evening. A disabled mode is
     * no mode (the usual panel).
     */
    fun resolve(cfg: ModesConfig, nowMin: Int, current: DayRibbon.Span?, override: Override?, nowMillis: Long): DayMode? {
        if (override != null && override.untilMillis > nowMillis) return override.mode?.takeIf { cfg.setup(it).enabled }
        if (!cfg.enabled) return null
        val fromBlock = current?.takeIf { it.kind != FREE && nowMin >= it.startMin && nowMin < it.endMin }?.let { modeOf(cfg, it) }
        val mode = fromBlock ?: if (nowMin >= cfg.eveningStartMin) DayMode.EVENING else null
        return mode?.takeIf { cfg.setup(it).enabled }
    }

    /** The panel apps shown in [mode]: the mode's own set when it has one, else the usual panel apps. */
    fun panelApps(config: LauncherConfig, mode: DayMode?): List<AppKey> {
        val setup = mode?.let { config.modes.setup(it) }
        return if (setup != null && setup.customPanel) setup.apps else config.appsPanel.apps
    }

    /** Writes [apps] where [panelApps] read them from: the mode's own set, or the usual panel. */
    fun withPanelApps(config: LauncherConfig, mode: DayMode?, apps: List<AppKey>): LauncherConfig {
        val setup = mode?.let { config.modes.setup(it) }
        return if (mode != null && setup != null && setup.customPanel) config.copy(modes = config.modes.with(mode, setup.copy(apps = apps)))
        else config.copy(appsPanel = config.appsPanel.copy(apps = apps, initialized = true))
    }

    // --- "Start" on a block -------------------------------------------------------------------

    /** What "Start" does for a block: switch to its [mode], open [app], and/or run Focus for [focusMinutes]. */
    data class StartPlan(val mode: DayMode, val app: AppKey?, val focusMinutes: Int?) {
        val doesSomething: Boolean get() = app != null || focusMinutes != null
    }

    /** Null for a free block or one that has already ended. Starting early runs Focus for the whole block. */
    fun startPlan(cfg: ModesConfig, span: DayRibbon.Span, nowMin: Int): StartPlan? {
        if (span.kind == FREE || nowMin >= span.endMin || span.endMin <= span.startMin) return null
        val mode = modeOf(cfg, span) ?: return null
        val setup = cfg.setup(mode)
        val minutes = (span.endMin - maxOf(nowMin, span.startMin)).coerceIn(1, FocusState.MAX_MINUTES)
        return StartPlan(mode, setup.startApp, minutes.takeIf { setup.startFocus })
    }

    /** Whether "Start" is offered for [span]: the current block, or one still ahead today. */
    fun canStart(cfg: ModesConfig, span: DayRibbon.Span, nowMin: Int): Boolean =
        cfg.startButton && span.kind != FREE && nowMin < span.endMin

    // --- Mindful pause --------------------------------------------------------------------------

    /** Why an app opening from the launcher gets a pause first. */
    sealed interface PauseReason {
        /** A Focus session is running: [minutesLeft] of it remain. */
        data class Focus(val minutesLeft: Int) : PauseReason

        /** Inside a plan block ([title], in [mode]) with [minutesLeft] to go. */
        data class Block(val title: String, val mode: DayMode?, val minutesLeft: Int) : PauseReason
    }

    data class Pause(val reason: PauseReason, val seconds: Int)

    /**
     * Only apps the user marked as distracting are paused. A Focus session always asks first (as it always did);
     * [PauseConfig] adds the countdown and, with [PauseConfig.duringBlocks], the same question during plan blocks.
     */
    fun pauseFor(
        cfg: PauseConfig,
        modes: ModesConfig,
        focus: FocusState,
        packageName: String,
        nowMillis: Long,
        nowMin: Int,
        current: DayRibbon.Span?,
    ): Pause? {
        if (packageName !in focus.distractingPackages) return null
        val seconds = if (cfg.enabled) cfg.seconds else 0
        if (focus.isActive(nowMillis)) return Pause(PauseReason.Focus(focus.remainingMinutes(nowMillis)), seconds)
        if (!cfg.enabled || !cfg.duringBlocks) return null
        val block = current?.takeIf { it.kind != FREE && nowMin >= it.startMin && nowMin < it.endMin } ?: return null
        return Pause(PauseReason.Block(block.title, modeOf(modes, block), block.endMin - nowMin), seconds)
    }

    private val KEYWORD_ORDER = listOf(DayMode.FOCUS, DayMode.CLASS, DayMode.EVENING)
    private const val FREE = "free"
    private const val WORK = "work"
}
