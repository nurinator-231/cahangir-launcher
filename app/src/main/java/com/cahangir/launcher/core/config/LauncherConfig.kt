package com.cahangir.launcher.core.config

import com.cahangir.launcher.core.model.AppKey
import kotlinx.serialization.Serializable

/**
 * Schema history:
 *  - 1: 0.1.0 flat Preferences keys (`home_modules`, `dock_apps`, ...). Imported by [LegacyImport].
 *  - 2: first structured JSON document (this file).
 *  - 3: Applications Panel module added to existing home layouts (see [ConfigMigrations]).
 *  - 4: home section titles ("Your applications" + Edit, "Dock") hidden by default; existing documents are
 *       switched off once. Both stay switchable in Settings.
 * Bump when a change needs a data transformation, and add a step to [ConfigMigrations].
 * Adding a field with a default value does NOT need a version bump.
 */
const val CURRENT_SCHEMA_VERSION = 4

/**
 * The complete user customization of the launcher, as one versioned document.
 * It is also the future export/import format. It must never contain secrets.
 * Runtime state (e.g. a running focus session) does not belong here.
 */
@Serializable
data class LauncherConfig(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    /** Internal: whether 0.1.0 preferences have been imported. */
    val legacyImported: Boolean = false,
    val theme: ThemeConfig = ThemeConfig(),
    val clock: ClockConfig = ClockConfig(),
    val dock: DockConfig = DockConfig(),
    val home: HomeLayout = HomeLayout(),
    val appsPanel: AppsPanelConfig = AppsPanelConfig(),
    val applications: AppsScreenConfig = AppsScreenConfig(),
    /** The Apps panel follows the day's plan (class, focus session, evening); "Start" on plan blocks. */
    val modes: ModesConfig = ModesConfig(),
    /** A short breath before a distracting app opens from this launcher during Focus or a plan block. */
    val pause: PauseConfig = PauseConfig(),
    val gestures: GesturesConfig = GesturesConfig(),
    /** Home layout lock: icons and widgets on home can't be added, moved or removed by accident (Settings still can). */
    val lockLayout: Boolean = false,
    /** What the All apps search finds besides apps (calculator, settings, contacts, plan, web). */
    val search: SearchConfig = SearchConfig(),
    /** The evening wrap-up on home and the warm dim over the launcher. */
    val evening: EveningConfig = EveningConfig(),
    /** Notification dots and previews on icons, and batched delivery (needs Notification access, off until allowed). */
    val notifications: NotificationsConfig = NotificationsConfig(),
    /** Icon shape, icon pack, monochrome and depth for every app icon. */
    val icons: IconsConfig = IconsConfig(),
    /** The one-line home: its pages, colours and options ([LineConfig]). */
    val line: LineConfig = LineConfig(),
) {
    /** Clamps every value into its valid range and repairs structural problems. Idempotent. */
    fun sanitized(): LauncherConfig = copy(
        schemaVersion = CURRENT_SCHEMA_VERSION,
        theme = theme.sanitized(),
        clock = clock.sanitized(),
        dock = dock.sanitized(),
        home = home.sanitized(),
        appsPanel = appsPanel.sanitized(),
        applications = applications.sanitized(),
        modes = modes.sanitized(),
        pause = pause.sanitized(),
        evening = evening.sanitized(),
        notifications = notifications.sanitized(),
        icons = icons.sanitized(),
        line = line.sanitized(),
    )

    /**
     * Whether a visible control on home opens All apps (the panel's tile or the dock button).
     * When false the home screen shows a fallback All apps button: access to installed apps
     * must never depend on a gesture or on the dock being visible.
     */
    fun hasVisibleAllAppsEntry(): Boolean =
        home.modules.any { it.type == ModuleType.APPS_PANEL.key && it.visible } ||
            (dock.visible && dock.showAllAppsButton)
}

internal fun Float.clampTo(min: Float, max: Float, fallback: Float): Float =
    if (isNaN() || isInfinite()) fallback else coerceIn(min, max)

/** Forces an opaque ARGB color (user colors never carry their own alpha). */
internal fun Long?.opaqueColor(): Long? = this?.let { (it and 0xFFFFFFL) or 0xFF000000L }

@Serializable
enum class HorizontalAlign { START, CENTER, END }

// ---------------------------------------------------------------------------------------------
// Theme
// ---------------------------------------------------------------------------------------------

@Serializable
enum class ThemePreset { MIDNIGHT_NAVY, DEEP_GRAPHITE, OCEAN_BLUE, FROSTED_GLASS, MINIMAL_DARK, LIGHT_MIST, ADAPTIVE_WALLPAPER }

@Serializable
enum class UiDensity(val scale: Float) { COMPACT(0.8f), COMFORTABLE(1f), SPACIOUS(1.2f) }

/** A preset plus user adjustments. Presets are starting points; every adjustment applies on top. */
@Serializable
data class ThemeConfig(
    val preset: ThemePreset = ThemePreset.MIDNIGHT_NAVY,
    /** ARGB; null = the preset's accent. */
    val accent: Long? = null,
    /** Multiplier on the preset's surface opacity. */
    val surfaceOpacity: Float = 1f,
    /** Multiplier on every corner radius. 0 = square corners. */
    val cornerScale: Float = 1f,
    /** Multiplier on the preset's elevation. */
    val shadowStrength: Float = 1f,
    val density: UiDensity = UiDensity.COMFORTABLE,
    val strongTextContrast: Boolean = false,
    /** Multiplier on the wallpaper scrims behind the clock and dock (readability vs. wallpaper visibility). */
    val wallpaperDim: Float = 1f,
    /** Strength of the 3D glass material: specular sheen, bevelled rim and contact shadow. 0 = flat. */
    val glassDepth: Float = 1f,
    /** Cahangir Liquid: the light-bending glass (Android 13+, needs the launcher's own wallpaper). */
    val liquid: LiquidConfig = LiquidConfig(),
) {
    fun sanitized() = copy(
        accent = accent.opaqueColor(),
        surfaceOpacity = surfaceOpacity.clampTo(0.4f, 1.4f, 1f),
        cornerScale = cornerScale.clampTo(0f, 1.6f, 1f),
        shadowStrength = shadowStrength.clampTo(0f, 2f, 1f),
        wallpaperDim = wallpaperDim.clampTo(0f, 2.5f, 1f),
        glassDepth = glassDepth.clampTo(0f, 1.5f, 1f),
        liquid = liquid.sanitized(),
    )
}

/** REGULAR: glass controls, readable tinted cards. CLEAR: the most see-through. SOLID: no bending, no blur (old phones too). */
@Serializable
enum class GlassMode { REGULAR, CLEAR, SOLID }

/**
 * Cahangir Liquid glass. The defaults are the values the user picked on 2026-12-19 in the theme lab
 * (refraction 1.00, edge 23 px, frost 1 px, colour split 0.04, height 1.00).
 */
@Serializable
data class LiquidConfig(
    val mode: GlassMode = GlassMode.REGULAR,
    /** How far light bends at the edge, 0..2. */
    val refraction: Float = 1f,
    /** Width of the bending edge in dp. */
    val bezel: Float = 23f,
    /** Blur behind the glass in dp. */
    val frost: Float = 1f,
    /** Colour split at the edge (red and blue bend a little differently), 0..0.3. */
    val dispersion: Float = 0.04f,
    /** Multiplier on the neutral shadow under glass, 0..2. */
    val elevation: Float = 1f,
    /** True when the user picked a picture for the launcher to draw itself (the glass can only bend pixels it owns). */
    val ownWallpaper: Boolean = false,
    /** Changes every time a new picture is saved, so the screen reloads it. */
    val wallpaperStamp: Long = 0L,
    /** Where the own wallpaper sits ([WallpaperFrame]): its size relative to "fill", and the picture point at the screen's middle. */
    val wallpaperZoom: Float = 1f,
    val wallpaperX: Float = 0.5f,
    val wallpaperY: Float = 0.5f,
) {
    fun sanitized() = copy(
        refraction = refraction.clampTo(0f, 2f, 1f),
        bezel = bezel.clampTo(6f, 40f, 23f),
        frost = frost.clampTo(0f, 24f, 1f),
        dispersion = dispersion.clampTo(0f, 0.3f, 0.04f),
        elevation = elevation.clampTo(0f, 2f, 1f),
        wallpaperZoom = wallpaperZoom.clampTo(0.05f, WallpaperFrame.MAX_ZOOM, 1f),
        wallpaperX = wallpaperX.clampTo(0f, 1f, 0.5f),
        wallpaperY = wallpaperY.clampTo(0f, 1f, 0.5f),
    )
}

// ---------------------------------------------------------------------------------------------
// Clock
// ---------------------------------------------------------------------------------------------

@Serializable
enum class ClockStylePreset { MINIMAL, ELEGANT, DIGITAL, EDITORIAL, FUTURISTIC, CLASSIC, MONOSPACED, CUSTOM }

/** System font families only: zero APK cost, no licensing questions. */
@Serializable
enum class ClockFont { SANS, SANS_CONDENSED, SERIF, MONO, SERIF_MONO }

@Serializable
enum class HourFormat { SYSTEM, H12, H24 }

@Serializable
enum class DateStyle { LONG, MEDIUM, SHORT, NUMERIC }

@Serializable
enum class ClockBackground { NONE, GLASS }

@Serializable
enum class DatePosition { ABOVE, BELOW }

@Serializable
data class ClockConfig(
    val preset: ClockStylePreset = ClockStylePreset.MINIMAL,
    val font: ClockFont = ClockFont.SANS,
    val sizeSp: Float = 76f,
    val weight: Int = 300,
    val letterSpacingEm: Float = -0.02f,
    val lineHeightScale: Float = 1.05f,
    val align: HorizontalAlign = HorizontalAlign.START,
    /** ARGB; null = theme text color. */
    val color: Long? = null,
    val accentDate: Boolean = true,
    val opacity: Float = 1f,
    val shadow: Boolean = true,
    val background: ClockBackground = ClockBackground.NONE,
    val hourFormat: HourFormat = HourFormat.SYSTEM,
    /** Costs one recomposition per second while the home screen is visible. Off by default. */
    val showSeconds: Boolean = false,
    val showDate: Boolean = true,
    val showWeekday: Boolean = true,
    val dateStyle: DateStyle = DateStyle.LONG,
    val dateSizeSp: Float = 14f,
    /** The date as a small label above the time (signature layout) or as a line below it. */
    val datePosition: DatePosition = DatePosition.ABOVE,
    val dateAllCaps: Boolean = true,
    /** Optional short line of the user's own text under the clock. Empty = hidden. */
    val caption: String = "",
    /** Time and date on one line. */
    val compact: Boolean = false,
    val widthFraction: Float = 1f,
    /** Vertical offset from the top of the home content. */
    val topOffsetDp: Float = 24f,
) {
    fun sanitized() = copy(
        sizeSp = sizeSp.clampTo(32f, 140f, 76f),
        weight = ((weight.coerceIn(100, 900) + 50) / 100) * 100,
        letterSpacingEm = letterSpacingEm.clampTo(-0.1f, 0.3f, 0f),
        lineHeightScale = lineHeightScale.clampTo(0.8f, 1.6f, 1.05f),
        color = color.opaqueColor(),
        opacity = opacity.clampTo(0.3f, 1f, 1f),
        dateSizeSp = dateSizeSp.clampTo(11f, 32f, 14f),
        caption = caption.replace('\n', ' ').take(MAX_CAPTION),
        widthFraction = widthFraction.clampTo(0.4f, 1f, 1f),
        topOffsetDp = topOffsetDp.clampTo(0f, 240f, 24f),
    )

    /** Applies a typographic preset, keeping the user's non-typographic choices (format, colors, date...). */
    fun withPreset(preset: ClockStylePreset): ClockConfig = when (preset) {
        ClockStylePreset.MINIMAL -> copy(font = ClockFont.SANS, sizeSp = 76f, weight = 300, letterSpacingEm = -0.02f, lineHeightScale = 1.05f)
        ClockStylePreset.ELEGANT -> copy(font = ClockFont.SERIF, sizeSp = 80f, weight = 300, letterSpacingEm = 0f, lineHeightScale = 1.1f)
        ClockStylePreset.DIGITAL -> copy(font = ClockFont.MONO, sizeSp = 64f, weight = 500, letterSpacingEm = 0.02f, lineHeightScale = 1f)
        ClockStylePreset.EDITORIAL -> copy(font = ClockFont.SERIF, sizeSp = 104f, weight = 700, letterSpacingEm = -0.04f, lineHeightScale = 0.95f)
        ClockStylePreset.FUTURISTIC -> copy(font = ClockFont.SANS_CONDENSED, sizeSp = 88f, weight = 200, letterSpacingEm = 0.12f, lineHeightScale = 1f)
        ClockStylePreset.CLASSIC -> copy(font = ClockFont.SANS, sizeSp = 68f, weight = 500, letterSpacingEm = 0f, lineHeightScale = 1.05f)
        ClockStylePreset.MONOSPACED -> copy(font = ClockFont.SERIF_MONO, sizeSp = 60f, weight = 400, letterSpacingEm = 0f, lineHeightScale = 1f)
        ClockStylePreset.CUSTOM -> this
    }.copy(preset = preset)

    companion object {
        const val MAX_CAPTION = 60
    }
}

// ---------------------------------------------------------------------------------------------
// Dock
// ---------------------------------------------------------------------------------------------

@Serializable
enum class SurfaceStyle { GLASS, SOLID, NONE }

@Serializable
enum class DockAlign { SPREAD, CENTER, START, END }

/**
 * How the dock distributes its items. Icons never shrink to make items fit: when the chosen
 * mode does not fit the available width, more rows are added (see [DockRows]).
 */
@Serializable
enum class DockRowMode { AUTO, ONE_ROW, TWO_ROWS }

@Serializable
data class DockConfig(
    val visible: Boolean = true,
    /** Ordered. May contain apps that are currently uninstalled; those are hidden, not deleted. */
    val apps: List<AppKey> = emptyList(),
    /** Whether the first-run dock suggestion has happened. */
    val initialized: Boolean = false,
    val maxApps: Int = DEFAULT_MAX_APPS,
    val iconSizeDp: Float = 50f,
    val itemSpacingDp: Float = 8f,
    val verticalPaddingDp: Float = 6f,
    val widthFraction: Float = 1f,
    val cornerRadiusDp: Float = 30f,
    val background: SurfaceStyle = SurfaceStyle.GLASS,
    val backgroundOpacity: Float = 1f,
    val elevationDp: Float = 0f,
    val showLabels: Boolean = false,
    val labelSizeSp: Float = 11f,
    val align: DockAlign = DockAlign.SPREAD,
    val rowMode: DockRowMode = DockRowMode.AUTO,
    val rowSpacingDp: Float = 4f,
    /** An All apps button inside the dock. Off by default: the Applications Panel has the All apps tile. */
    val showAllAppsButton: Boolean = false,
    /** One extra dock spot for the app usually opened at this time of the week (learned on the phone). */
    val smartSlot: Boolean = true,
    /** A "›" key at the dock's end that slides out today's recently opened apps over the dock. */
    val recentStrip: Boolean = true,
) {
    fun sanitized() = copy(
        apps = apps.distinct().take(MAX_STORED_APPS),
        rowSpacingDp = rowSpacingDp.clampTo(0f, 24f, 4f),
        maxApps = maxApps.coerceIn(MIN_APPS, MAX_APPS),
        iconSizeDp = iconSizeDp.clampTo(36f, 68f, 50f),
        itemSpacingDp = itemSpacingDp.clampTo(0f, 24f, 8f),
        verticalPaddingDp = verticalPaddingDp.clampTo(0f, 24f, 6f),
        widthFraction = widthFraction.clampTo(0.5f, 1f, 1f),
        cornerRadiusDp = cornerRadiusDp.clampTo(0f, 40f, 30f),
        backgroundOpacity = backgroundOpacity.clampTo(0f, 1f, 1f),
        elevationDp = elevationDp.clampTo(0f, 16f, 0f),
        labelSizeSp = labelSizeSp.clampTo(9f, 14f, 11f),
    )

    /**
     * Height of one dock row, in dp: the icon, its 2 × 8 dp item padding (scaled by the UI density, [spacingScale]),
     * the label line when labels are shown, and the dock's own top and bottom padding ([verticalPaddingDp], the
     * "Dock height" control). It can never be smaller than the icon, so the control can't clip icons.
     * Label height is an estimate (it also depends on the system font scale).
     */
    fun rowHeightDp(spacingScale: Float = 1f): Float {
        val item = iconSizeDp + ITEM_PADDING_DP * spacingScale + if (showLabels) LABEL_GAP_DP + labelSizeSp * LABEL_LINE_FACTOR else 0f
        return item + 2 * verticalPaddingDp
    }

    /** Dock entries that resolve to installed apps, in order, limited to [maxApps]. */
    fun visibleApps(installed: Set<AppKey>): List<AppKey> = apps.filter { it in installed }.take(maxApps)

    sealed interface AddResult {
        data class Added(val dock: DockConfig) : AddResult
        data object AlreadyInDock : AddResult
        data object Full : AddResult
    }

    fun add(key: AppKey, installed: Set<AppKey>): AddResult = when {
        key in apps -> AddResult.AlreadyInDock
        visibleApps(installed).size >= maxApps -> AddResult.Full
        else -> AddResult.Added(copy(apps = apps + key, initialized = true))
    }

    fun remove(key: AppKey) = copy(apps = apps - key, initialized = true)

    /** Moves [key] by [delta] positions among the *visible* entries; hidden entries keep their slots. */
    fun move(key: AppKey, delta: Int, installed: Set<AppKey>): DockConfig =
        copy(apps = apps.movedAmongVisible(key, delta, visibleApps(installed)))

    companion object {
        const val MIN_APPS = 1
        const val MAX_APPS = 10
        const val DEFAULT_MAX_APPS = 5
        private const val MAX_STORED_APPS = 20
        private const val ITEM_PADDING_DP = 16f // AppItem: Spacing.s above and below the icon
        private const val LABEL_GAP_DP = 6f
        private const val LABEL_LINE_FACTOR = 4f / 3f
    }
}

// ---------------------------------------------------------------------------------------------
// Home layout and modules
// ---------------------------------------------------------------------------------------------

/**
 * Module types. [key] is persisted (as a string, so that a config written by a newer version
 * with unknown module types still loads; unknown modules are skipped, not fatal).
 */
enum class ModuleType(
    val key: String, val sizeable: Boolean, val alignable: Boolean,
    /** A Cahangir widget: listed in the widget picker's Cahangir group (Tools keeps the launcher's own items). */
    val cahangir: Boolean = false,
) {
    CLOCK("clock", sizeable = false, alignable = false), // has its own detailed config
    FOCUS("focus", sizeable = true, alignable = true),
    ASSISTANT("assistant", sizeable = true, alignable = true),
    APPS_PANEL("apps_panel", sizeable = false, alignable = false), // has its own detailed config
    /** Cahangir: how much of today is left and how much of it is free (sized on the grid). */
    DAY_TIME("day_time", sizeable = false, alignable = false, cahangir = true),
    /** Cahangir: what is on now, or the nearest thing next today, with a countdown (sized on the grid). */
    NEXT_UP("next_up", sizeable = false, alignable = false, cahangir = true),
    /** Cahangir: what is left today, in order (now first), as many rows as fit. */
    AGENDA("agenda", sizeable = false, alignable = false, cahangir = true),
    /** Cahangir: the next timetable lesson (or the one going on), with its room and when it starts. */
    NEXT_LESSON("next_lesson", sizeable = false, alignable = false, cahangir = true),
    /** Cahangir: open tasks, the most urgent first, with when each is due. */
    TASKS("tasks", sizeable = false, alignable = false, cahangir = true),
    /** Cahangir: the coming birthdays and holidays, with how many days are left. */
    OCCASIONS("occasions", sizeable = false, alignable = false, cahangir = true);

    companion object {
        fun fromKey(key: String): ModuleType? = entries.firstOrNull { it.key == key }
    }
}

@Serializable
enum class ModuleSize { SMALL, MEDIUM, LARGE }

@Serializable
data class ModuleInstance(
    /** Stable identity; never derived from list position. */
    val id: String,
    val type: String,
    val visible: Boolean = true,
    val size: ModuleSize = ModuleSize.MEDIUM,
    val align: HorizontalAlign = HorizontalAlign.START,
    /** Position and size on the home grid (cells). col < 0 = not placed yet ([HomeGrid.place] places it). */
    val col: Int = -1,
    val row: Int = -1,
    val colSpan: Int = 0,
    val rowSpan: Int = 0,
) {
    val moduleType: ModuleType? get() = ModuleType.fromKey(type)
    val isPlaced: Boolean get() = col >= 0 && row >= 0 && colSpan > 0 && rowSpan > 0
    val rect: GridRect get() = GridRect(col, row, colSpan, rowSpan)
}

/**
 * A native app widget on home. [id] is the AppWidgetHost id on this device (the config is never backed up, so it
 * never travels to another device); [provider] is the flattened component, kept to tell the user what was there.
 */
@Serializable
data class HomeWidget(
    val id: Int,
    val provider: String,
    /** Height of the old stacked widgets (before they were on the grid); only used to place an old config once. */
    val heightDp: Float = 180f,
    /** Position and size on the home grid (cells), like a module. col < 0 = not placed yet ([HomeGrid.place]). */
    val col: Int = -1,
    val row: Int = -1,
    val colSpan: Int = 0,
    val rowSpan: Int = 0,
    /**
     * The sizes the widget's own app allows, in cells (from its AppWidgetProviderInfo: minimum / minimum resize,
     * maximum resize, resizable directions, preferred cells; see [WidgetSpans]). 0 = not known (older config).
     */
    val minCols: Int = 0,
    val minRows: Int = 0,
    val maxCols: Int = 0,
    val maxRows: Int = 0,
    val defCols: Int = 0,
    val defRows: Int = 0,
) {
    val gridId: String get() = gridId(id)
    val isPlaced: Boolean get() = col >= 0 && row >= 0 && colSpan > 0 && rowSpan > 0
    val rect: GridRect get() = GridRect(col, row, colSpan, rowSpan)

    /** The allowed spans on a [columns]×[rows] grid: the app's limits where known, never larger than one screen. */
    fun spec(columns: Int, rows: Int): SpanSpec {
        val minC = (if (minCols > 0) minCols else 1).coerceIn(1, columns)
        val minR = (if (minRows > 0) minRows else 1).coerceIn(1, rows)
        val maxC = (if (maxCols > 0) maxCols else columns).coerceIn(minC, columns)
        val maxR = (if (maxRows > 0) maxRows else rows).coerceIn(minR, rows)
        val legacyRows = kotlin.math.max(1, kotlin.math.round(heightDp / 110f).toInt())
        val defC = (if (defCols > 0) defCols else columns).coerceIn(minC, maxC)
        val defR = (if (defRows > 0) defRows else legacyRows).coerceIn(minR, maxR)
        return SpanSpec(minC, minR, maxC, maxR, defC, defR)
    }

    fun sanitized() = copy(
        heightDp = heightDp.clampTo(80f, 480f, 180f),
        minCols = minCols.coerceIn(0, HomeGrid.MAX_COLUMNS), minRows = minRows.coerceIn(0, HomeGrid.MAX_ROWS),
        maxCols = maxCols.coerceIn(0, HomeGrid.MAX_COLUMNS), maxRows = maxRows.coerceIn(0, HomeGrid.MAX_ROWS),
        defCols = defCols.coerceIn(0, HomeGrid.MAX_COLUMNS), defRows = defRows.coerceIn(0, HomeGrid.MAX_ROWS),
    )

    companion object {
        const val GRID_PREFIX = "w:"
        fun gridId(id: Int) = "$GRID_PREFIX$id"
        fun idOf(gridId: String): Int? = if (gridId.startsWith(GRID_PREFIX)) gridId.removePrefix(GRID_PREFIX).toIntOrNull() else null
    }
}

@Serializable
data class HomeLayout(
    val modules: List<ModuleInstance> = defaultModules(),
    val moduleSpacingDp: Float = 16f,
    val horizontalPaddingDp: Float = 16f,
    /** Small uppercase "Dock" label above the dock. Off by default (schema 4); switchable in Settings. */
    val showSectionLabels: Boolean = false,
    /** The free-layout home grid (modules are placed and resized on it, One UI style). */
    val gridColumns: Int = HomeGrid.DEFAULT_COLUMNS,
    val gridRows: Int = HomeGrid.DEFAULT_ROWS,
    /** Home screens stacked vertically (1–3). The dock stays fixed; the module grid scrolls when there is more than one. */
    val pages: Int = 1,
    /** Native widgets, on the home grid like modules (Tools → Widgets adds them; edit mode moves and resizes them). */
    val widgets: List<HomeWidget> = emptyList(),
    /** With 2–3 home screens: each is a named section (empty = the default names), see [HomeSections]. */
    val sectionNames: List<String> = emptyList(),
    /** Each section sits on its own glass panel. */
    val sectionPanels: Boolean = true,
    /** The scroll settles at the start of a section, like pages. */
    val sectionSnap: Boolean = true,
    /** Sections folded to a one-line bar (indexes). */
    val collapsedSections: List<Int> = emptyList(),
    /** The roll: sections bend around a drum as they scroll (off by default, to try out). */
    val rollEffect: Boolean = false,
    /** Icons lying freely on the home screens, like a computer desktop ([Desktop]). */
    val desktop: List<DesktopIcon> = emptyList(),
    /** Desktop icons settle on an even grid of cells (off = they stay exactly where they are dropped). */
    val desktopSnap: Boolean = true,
) {
    /** Rows of the whole scrollable grid: [gridRows] per screen. */
    val totalRows: Int get() = gridRows * pages

    fun sanitized(): HomeLayout {
        val base = copy(
            // One instance per type for now (each type has a single config); unknown types are kept
            // so a downgrade does not destroy them, but never rendered.
            modules = modules.distinctBy { it.id }.distinctBy { it.type },
            moduleSpacingDp = moduleSpacingDp.clampTo(0f, 48f, 16f),
            horizontalPaddingDp = horizontalPaddingDp.clampTo(0f, 48f, 16f),
            gridColumns = gridColumns.coerceIn(HomeGrid.MIN_COLUMNS, HomeGrid.MAX_COLUMNS),
            gridRows = gridRows.coerceIn(HomeGrid.MIN_ROWS, HomeGrid.MAX_ROWS),
            pages = pages.coerceIn(1, HomeGrid.MAX_PAGES),
            widgets = widgets.distinctBy { it.id }.take(MAX_WIDGETS).map { it.sanitized() },
            sectionNames = sectionNames.take(HomeGrid.MAX_PAGES).map { it.replace('\n', ' ').take(HomeSections.MAX_NAME) },
            collapsedSections = collapsedSections.distinct().filter { it in 0 until HomeGrid.MAX_PAGES },
            desktop = Desktop.sanitized(desktop, pages.coerceIn(1, HomeGrid.MAX_PAGES)),
        )
        // Icons after modules and widgets: an icon never lies on one (it moves aside, to the nearest free cell).
        return HomeGrid.place(base).let { placed -> placed.copy(desktop = Desktop.settled(placed)) }
    }

    fun update(id: String, transform: (ModuleInstance) -> ModuleInstance) =
        copy(modules = modules.map { if (it.id == id) transform(it) else it })

    fun updateWidget(gridId: String, transform: (HomeWidget) -> HomeWidget) =
        copy(widgets = widgets.map { if (it.gridId == gridId) transform(it) else it })

    fun move(id: String, delta: Int): HomeLayout {
        val from = modules.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in modules.indices) return this
        return copy(modules = modules.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun remove(id: String) = copy(modules = modules.filterNot { it.id == id })

    /** Types that can still be added (one instance per type). */
    fun addableTypes(): List<ModuleType> = ModuleType.entries.filter { t -> modules.none { it.type == t.key } }

    /** Adds [type] in the first free grid space (or unplaced if the grid is full; it then waits for space). */
    fun add(type: ModuleType) =
        if (type !in addableTypes()) this else HomeGrid.place(copy(modules = modules + ModuleInstance(id = type.key, type = type.key)))

    companion object {
        const val MAX_WIDGETS = 12

        fun defaultModules() = listOf(
            ModuleInstance(id = "clock", type = ModuleType.CLOCK.key),
            ModuleInstance(id = "focus", type = ModuleType.FOCUS.key, size = ModuleSize.LARGE),
            ModuleInstance(id = "assistant", type = ModuleType.ASSISTANT.key, size = ModuleSize.LARGE),
            ModuleInstance(id = ModuleType.APPS_PANEL.key, type = ModuleType.APPS_PANEL.key),
        )
    }
}
