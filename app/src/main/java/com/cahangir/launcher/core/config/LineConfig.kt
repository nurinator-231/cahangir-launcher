package com.cahangir.launcher.core.config

import kotlinx.serialization.Serializable

/*
 * "One line" home (approved 2026-12-26): the whole launcher is a column of pages and one line that bends into each
 * page's instrument. Everything here is the user's own choice and part of the saved setup. All fields have defaults, so
 * an older setup simply gets the new home, and nothing of the old one is changed: the old home grid is the Board.
 */

/** Persisted by name: never rename constants (the same for every enum below). */
@Serializable
enum class LinePalette { NIGHT, PAPER, BLACK }

/** The shape of the day dial on Home. */
@Serializable
enum class LineDial { ARC, RING, LINE }

/** What a page is. [PANEL] is a page the user added; it shows its [LinePage.centre]. */
@Serializable
enum class LinePageKind { HOME, APPS, FOCUS, FLIGHT, CAHANGIR, PANEL }

/** What a screen beside a page (or in the middle of a user's own page) shows. */
@Serializable
enum class LineSide { NONE, BOARD, TASKS, TODAY, FOLDERS, SEARCH, LIMITS, MODES, DEVICES, AIR, EVERYTHING }

@Serializable
data class LinePage(
    /** Stable identity; built-in pages use their kind's name. */
    val id: String = "",
    val kind: LinePageKind = LinePageKind.PANEL,
    val centre: LineSide = LineSide.NONE,
    val left: LineSide = LineSide.NONE,
    val right: LineSide = LineSide.NONE,
    val visible: Boolean = true,
    /** The user's own name; empty = the built-in one. */
    val name: String = "",
    /** ARGB; null = the page's own colour. */
    val accent: Long? = null,
    /** ARGB background; null = from the palette. */
    val ground: Long? = null,
) {
    fun sanitized() = copy(
        accent = accent.opaqueColor(), ground = ground.opaqueColor(),
        name = name.replace('\n', ' ').trimStart().take(MAX_NAME),
    )

    companion object { const val MAX_NAME = 24 }
}

@Serializable
data class LineConfig(
    /** Off = the classic home, exactly as it was. */
    val enabled: Boolean = true,
    val palette: LinePalette = LinePalette.NIGHT,
    /** Glass surfaces over the wallpaper. Off: flat colours, no wallpaper picture kept in memory. */
    val glass: Boolean = false,
    /** 0 fine, 1 thin, 2 medium, 3 bold. */
    val weight: Int = 2,
    val dial: LineDial = LineDial.ARC,
    /** The dial covers the waking day; off = all 24 hours. */
    val dialWaking: Boolean = true,
    val dialHours: Boolean = true,
    val clockSizeSp: Float = 118f,
    val clockWeight: Int = 290,
    val showDate: Boolean = true,
    /** What is on now or next, under the clock. */
    val showNext: Boolean = true,
    /** Charging, a low battery, the next alarm in the evening: one quiet line, only when it matters. */
    val showHint: Boolean = true,
    val showApps: Boolean = true,
    val iconSizeDp: Float = 54f,
    val iconLabels: Boolean = false,
    /** The key that turns the arc's apps into today's recent ones. */
    val recentKey: Boolean = true,
    /** The dock stays on the Board too (its apps are also on the arc). */
    val boardDock: Boolean = true,
    /** The letters along the line on Apps. */
    val letters: Boolean = true,
    /** The keyboard comes up by itself on Search. */
    val searchKeyboard: Boolean = true,
    /** The horizon on Flight follows the phone while no Copilot data is there. */
    val tiltHorizon: Boolean = true,
    /** The line tells small things by itself: the battery when the charger is connected, the way to what begins soon, letters with a new app, how long the user was away. */
    val alive: Boolean = true,
    val haptics: Boolean = true,
    /** A page was turned once: the first hint is no longer needed. */
    val swiped: Boolean = false,
    /** The page the Home key goes to. */
    val startPage: String = "home",
    /** With [startPage] home: 0 = the dial, -1 = its left screen, 1 = its right screen. */
    val startSide: Int = 0,
    val pages: List<LinePage> = defaultPages(),
) {
    val shown: List<LinePage> get() = pages.filter { it.visible }

    fun page(id: String): LinePage? = pages.firstOrNull { it.id == id }

    fun update(id: String, change: (LinePage) -> LinePage) = copy(pages = pages.map { if (it.id == id) change(it) else it })

    /** Moves a page one place up or down among the visible ones; Home can move too. */
    fun move(id: String, delta: Int): LineConfig {
        val list = shown.map { it.id }
        val from = list.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in list.indices) return this
        val other = list[to]
        val a = pages.indexOfFirst { it.id == id }
        val b = pages.indexOfFirst { it.id == other }
        return copy(pages = pages.toMutableList().apply { val t = this[a]; this[a] = this[b]; this[b] = t })
    }

    /** Before the last page, so Cahangir's own page stays the last one. */
    fun add(centre: LineSide): LineConfig {
        if (pages.size >= MAX_PAGES) return this
        val n = generateSequence(1) { it + 1 }.first { k -> pages.none { it.id == "own$k" } }
        val at = if (pages.lastOrNull()?.kind == LinePageKind.CAHANGIR) pages.size - 1 else pages.size
        return copy(pages = pages.toMutableList().apply { add(at, LinePage(id = "own$n", kind = LinePageKind.PANEL, centre = centre)) })
    }

    fun remove(id: String) = copy(pages = pages.filterNot { it.id == id && it.kind == LinePageKind.PANEL })

    fun sanitized(): LineConfig {
        val defaults = defaultPages()
        val kept = ArrayList<LinePage>()
        for (p in pages.map { it.sanitized() }) {
            if (p.kind == LinePageKind.PANEL) {
                if (p.id.isNotBlank() && kept.none { it.id == p.id }) kept += p
            } else if (kept.none { it.kind == p.kind }) {
                // Home and Apps can't be hidden: the installed apps must always be reachable.
                val always = p.kind == LinePageKind.HOME || p.kind == LinePageKind.APPS
                kept += p.copy(id = p.kind.name.lowercase(), visible = p.visible || always)
            }
        }
        // A built-in page missing from the list (an older or damaged setup) comes back in its usual order.
        for (d in defaults) if (kept.none { it.kind == d.kind }) {
            val before = defaults.drop(defaults.indexOf(d) + 1).firstNotNullOfOrNull { n -> kept.indexOfFirst { it.kind == n.kind }.takeIf { it >= 0 } }
            if (before != null) kept.add(before, d) else kept += d
        }
        val list = if (kept.size <= MAX_PAGES) kept else kept.filter { it.kind != LinePageKind.PANEL } + kept.filter { it.kind == LinePageKind.PANEL }.take(MAX_PAGES - defaults.size)
        return copy(
            weight = weight.coerceIn(0, 3),
            clockSizeSp = clockSizeSp.clampTo(64f, 140f, 118f),
            clockWeight = clockWeight.coerceIn(100, 800),
            iconSizeDp = iconSizeDp.clampTo(40f, 64f, 54f),
            startSide = startSide.coerceIn(-1, 1),
            startPage = startPage.takeIf { s -> list.any { it.id == s && it.visible } } ?: "home",
            pages = list,
        )
    }

    companion object {
        const val MAX_PAGES = 9

        fun defaultPages() = listOf(
            LinePage("home", LinePageKind.HOME, left = LineSide.BOARD, right = LineSide.TASKS),
            LinePage("apps", LinePageKind.APPS, left = LineSide.FOLDERS, right = LineSide.SEARCH),
            LinePage("focus", LinePageKind.FOCUS, left = LineSide.LIMITS, right = LineSide.MODES),
            LinePage("flight", LinePageKind.FLIGHT, left = LineSide.DEVICES, right = LineSide.AIR),
            LinePage("cahangir", LinePageKind.CAHANGIR, left = LineSide.TODAY, right = LineSide.EVERYTHING),
        )
    }
}
