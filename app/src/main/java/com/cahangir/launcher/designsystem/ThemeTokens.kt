package com.cahangir.launcher.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.core.config.ThemePreset

/** Fully resolved design tokens. Every component reads these; nothing hardcodes colors. */
@Immutable
data class ThemeTokens(
    val isLight: Boolean,
    val accent: Color,
    val accentMuted: Color,
    val accentContainer: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val danger: Color,
    /** Text drawn directly on the wallpaper (clock, labels): follows the wallpaper, not the theme. */
    val wallpaperText: Color,
    /** Accent for labels drawn directly on the wallpaper (section titles). */
    val wallpaperAccent: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val hairline: Color,
    /** Light catching the top edge of a surface: the main depth cue of the material system. */
    val edgeLight: Color,
    /** Raised items inside a surface (tiles, chips, the All apps tile). */
    val raisedTop: Color,
    val raisedBottom: Color,
    val shadow: Color,
    /** Specular highlight of the glass material (light source: top-left). */
    val sheen: Color,
    /** Dark lower rim that gives glass its thickness. */
    val rimShadow: Color,
    /** 0..1.5: how strongly the 3D glass layers are drawn. */
    val glassDepth: Float,
    /**
     * The top layer: popups, menus, dialogs and sheets. Depth reads back to front as darkest page → lighter keys →
     * lightest windows, so whatever floats over the rest is always the lightest thing on screen.
     */
    val surfaceRaised: Color,
    /** Lower edge of a top-layer surface (slightly deeper than [surfaceRaised], so popups keep their glass bevel). */
    val surfaceRaisedBottom: Color,
    val surfaceMuted: Color,
    val overlayTop: Color,
    val overlayBottom: Color,
    /** Base color and alpha of the gradient scrims behind clock and dock. */
    val scrim: Color,
    val cornerScale: Float,
    val spacingScale: Float,
    val elevation: Dp,
    /** One plain colour per surface: no gradient, rim, sheen or shadow (the one-line look without glass). */
    val flat: Boolean = false,
)

val LocalThemeTokens = staticCompositionLocalOf { ThemeResolver.resolve(ThemeConfig(), null) }

private data class PresetBase(
    val base: Color,
    val top: Color,
    val accent: Color,
    val glassAlpha: Float,
    val hairlineAlpha: Float,
    val elevationDp: Float,
    val isLight: Boolean = false,
)

object ThemeResolver {
    /** Minimum opacity of dark glass on wallpapers that report themselves as bright. */
    const val BRIGHT_WALLPAPER_MIN_GLASS = 0.8f

    private val darkText = Triple(Color(0xFFF5F7FA), Color(0xFFB7C1CE), Color(0xFF7F8B9B))
    private val lightText = Triple(Color(0xFF101826), Color(0xFF3D4A5C), Color(0xFF6A7686))

    private fun base(preset: ThemePreset, wallpaperPrimary: Int?): PresetBase = when (preset) {
        ThemePreset.MIDNIGHT_NAVY -> PresetBase(Color(0xFF111B2E), Color(0xFF1B2638), Color(0xFF9CC3F0), 0.72f, 0.07f, 0f)
        ThemePreset.DEEP_GRAPHITE -> PresetBase(Color(0xFF16181C), Color(0xFF23262C), Color(0xFFA9B8CC), 0.80f, 0.06f, 4f)
        ThemePreset.OCEAN_BLUE -> PresetBase(Color(0xFF0C2234), Color(0xFF143049), Color(0xFF7FC4E8), 0.70f, 0.08f, 0f)
        ThemePreset.FROSTED_GLASS -> PresetBase(Color(0xFF2A3546), Color(0xFF3B4759), Color(0xFFBFD8F5), 0.46f, 0.16f, 0f)
        ThemePreset.MINIMAL_DARK -> PresetBase(Color(0xFF0A0A0B), Color(0xFF141416), Color(0xFFDADDE2), 0.90f, 0f, 0f)
        ThemePreset.LIGHT_MIST -> PresetBase(Color(0xFFE6ECF3), Color(0xFFF7F9FC), Color(0xFF2F5E93), 0.82f, 0.5f, 3f, isLight = true)
        ThemePreset.ADAPTIVE_WALLPAPER -> {
            val fallback = base(ThemePreset.MIDNIGHT_NAVY, null)
            if (wallpaperPrimary == null) fallback else {
                val primary = Color(wallpaperPrimary)
                fallback.copy(
                    base = lerp(primary, Color.Black, 0.78f),
                    top = lerp(primary, Color.Black, 0.64f),
                    accent = lerp(primary, Color.White, 0.55f),
                )
            }
        }
    }

    /**
     * @param wallpaperDarkText the wallpaper's HINT_SUPPORTS_DARK_TEXT, when known. Text drawn on
     *   the wallpaper (and the scrims behind it) follow it, so e.g. Light Mist on a dark wallpaper
     *   keeps light, readable clock text while its cards stay light.
     */
    fun resolve(config: ThemeConfig, wallpaperPrimary: Int?, wallpaperDarkText: Boolean? = null): ThemeTokens {
        val p = base(config.preset, wallpaperPrimary)
        val accent = config.accent?.let { Color(it) } ?: p.accent
        val (text, secondary, muted) = if (p.isLight) lightText else darkText
        val darkOnWallpaper = wallpaperDarkText ?: p.isLight
        // Dark glass over a bright wallpaper turns mid-grey and light text loses contrast, so it gets denser there.
        val minGlass = if (!p.isLight && wallpaperDarkText == true) BRIGHT_WALLPAPER_MIN_GLASS else 0.15f
        val glass = (p.glassAlpha * config.surfaceOpacity).coerceIn(minGlass, 1f)
        // What a layer is lightened towards: white light on dark presets, pure white paper on light ones.
        val lift = Color.White
        val hairline = if (p.isLight) Color.White.copy(alpha = p.hairlineAlpha) else Color.White.copy(alpha = p.hairlineAlpha)
        return ThemeTokens(
            isLight = p.isLight,
            accent = accent,
            accentMuted = lerp(accent, p.base, 0.3f),
            accentContainer = lerp(p.base, accent, if (p.isLight) 0.16f else 0.24f),
            onAccent = if (accent.luminance() > 0.45f) Color(0xFF0A111C) else Color.White,
            textPrimary = text,
            textSecondary = if (config.strongTextContrast) text.copy(alpha = 0.92f) else secondary,
            textMuted = if (config.strongTextContrast) secondary else muted,
            danger = if (p.isLight) Color(0xFFB3261E) else Color(0xFFE6A3A3),
            wallpaperText = if (darkOnWallpaper) Color(0xFF0E1622) else Color(0xFFF5F7FA),
            wallpaperAccent = if (darkOnWallpaper) lerp(accent, Color.Black, 0.35f) else lerp(accent, Color.White, if (p.isLight) 0.55f else 0f),
            glassTop = p.top.copy(alpha = glass),
            glassBottom = p.base.copy(alpha = (glass * 0.94f).coerceAtMost(1f)),
            hairline = hairline,
            edgeLight = if (p.isLight) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = (p.hairlineAlpha * 2.2f).coerceIn(0.10f, 0.30f)),
            // Keys and tiles sit one step lighter than the card or page under them (middle layer).
            raisedTop = lerp(lerp(p.top, lift, if (p.isLight) 0.30f else 0.07f), accent, if (p.isLight) 0.10f else 0.15f).copy(alpha = (glass + 0.16f).coerceAtMost(1f)),
            raisedBottom = lerp(lerp(p.base, lift, if (p.isLight) 0.25f else 0.05f), accent, if (p.isLight) 0.06f else 0.10f).copy(alpha = (glass + 0.12f).coerceAtMost(1f)),
            shadow = if (p.isLight) Color(0xFF243A52) else Color.Black,
            sheen = Color.White.copy(alpha = if (p.isLight) 0.55f else if (config.preset == ThemePreset.FROSTED_GLASS) 0.17f else 0.10f),
            rimShadow = if (p.isLight) Color(0xFF243A52).copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.38f),
            glassDepth = config.glassDepth,
            // Top layer (popups, sheets, dialogs): the lightest tone of the theme, still its own hue.
            surfaceRaised = lerp(p.top, lift, if (p.isLight) 0.75f else 0.13f).copy(alpha = 0.98f),
            surfaceRaisedBottom = lerp(p.top, lift, if (p.isLight) 0.45f else 0.06f).copy(alpha = 0.98f),
            surfaceMuted = lerp(p.top, text, 0.10f).copy(alpha = 0.85f),
            // Bottom layer (full pages): the darkest tone, so cards and keys on it step up into the light.
            overlayTop = lerp(p.base, Color.Black, if (p.isLight) 0.04f else 0.22f).copy(alpha = (0.86f * config.surfaceOpacity).coerceIn(0.6f, 0.98f)),
            overlayBottom = lerp(p.base, Color.Black, if (p.isLight) 0.10f else 0.48f)
                .copy(alpha = (0.94f * config.surfaceOpacity).coerceIn(0.7f, 0.99f)),
            scrim = (if (darkOnWallpaper) Color.White else Color.Black).copy(alpha = (0.27f * config.wallpaperDim).coerceIn(0f, 0.8f)),
            cornerScale = config.cornerScale,
            spacingScale = config.density.scale,
            elevation = (p.elevationDp * config.shadowStrength + if (config.shadowStrength > 1f) 2f else 0f).dp,
        )
    }

    /** Swatch colors (base, top, accent) for the preset picker. */
    fun previewColors(preset: ThemePreset, wallpaperPrimary: Int?): List<Color> =
        base(preset, wallpaperPrimary).let { listOf(it.base, it.top, it.accent) }
}
