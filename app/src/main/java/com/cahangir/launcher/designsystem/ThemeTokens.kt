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
    /** Text drawn directly on the wallpaper (clock, labels). */
    val wallpaperText: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val hairline: Color,
    val surfaceRaised: Color,
    val surfaceMuted: Color,
    val overlayTop: Color,
    val overlayBottom: Color,
    /** Base color and alpha of the gradient scrims behind clock and dock. */
    val scrim: Color,
    val cornerScale: Float,
    val spacingScale: Float,
    val elevation: Dp,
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

    fun resolve(config: ThemeConfig, wallpaperPrimary: Int?): ThemeTokens {
        val p = base(config.preset, wallpaperPrimary)
        val accent = config.accent?.let { Color(it) } ?: p.accent
        val (text, secondary, muted) = if (p.isLight) lightText else darkText
        val glass = (p.glassAlpha * config.surfaceOpacity).coerceIn(0.15f, 1f)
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
            wallpaperText = if (p.isLight) Color(0xFF0E1622) else Color(0xFFF5F7FA),
            glassTop = p.top.copy(alpha = glass),
            glassBottom = p.base.copy(alpha = (glass * 0.94f).coerceAtMost(1f)),
            hairline = hairline,
            surfaceRaised = p.top.copy(alpha = 0.97f),
            surfaceMuted = lerp(p.top, text, 0.10f).copy(alpha = 0.85f),
            overlayTop = p.base.copy(alpha = (0.84f * config.surfaceOpacity).coerceIn(0.6f, 0.98f)),
            overlayBottom = lerp(p.base, if (p.isLight) Color.White else Color.Black, 0.35f)
                .copy(alpha = (0.93f * config.surfaceOpacity).coerceIn(0.7f, 0.99f)),
            scrim = (if (p.isLight) Color.White else Color.Black).copy(alpha = (0.27f * config.wallpaperDim).coerceIn(0f, 0.8f)),
            cornerScale = config.cornerScale,
            spacingScale = config.density.scale,
            elevation = (p.elevationDp * config.shadowStrength + if (config.shadowStrength > 1f) 2f else 0f).dp,
        )
    }

    /** Swatch colors (base, top, accent) for the preset picker. */
    fun previewColors(preset: ThemePreset, wallpaperPrimary: Int?): List<Color> =
        base(preset, wallpaperPrimary).let { listOf(it.base, it.top, it.accent) }
}
