package com.cahangir.launcher.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Semantic color access for components. Values come from the active [ThemeTokens], so a theme
 * change updates the whole interface immediately.
 */
object CahangirColors {
    private val t: ThemeTokens @Composable @ReadOnlyComposable get() = LocalThemeTokens.current
    /** The one-line look: plain fills, no gradients, gloss or carved edges. */
    val Flat: Boolean @Composable @ReadOnlyComposable get() = t.flat
    val Accent: Color @Composable @ReadOnlyComposable get() = t.accent
    val AccentMuted: Color @Composable @ReadOnlyComposable get() = t.accentMuted
    val AccentContainer: Color @Composable @ReadOnlyComposable get() = t.accentContainer
    val OnAccent: Color @Composable @ReadOnlyComposable get() = t.onAccent
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = t.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = t.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = t.textMuted
    val Danger: Color @Composable @ReadOnlyComposable get() = t.danger
    val WallpaperText: Color @Composable @ReadOnlyComposable get() = t.wallpaperText
    val WallpaperAccent: Color @Composable @ReadOnlyComposable get() = t.wallpaperAccent
    val SurfaceRaised: Color @Composable @ReadOnlyComposable get() = t.surfaceRaised
    val SurfaceMuted: Color @Composable @ReadOnlyComposable get() = t.surfaceMuted
    val GlassTop: Color @Composable @ReadOnlyComposable get() = t.glassTop
    val GlassBottom: Color @Composable @ReadOnlyComposable get() = t.glassBottom
    val Hairline: Color @Composable @ReadOnlyComposable get() = t.hairline
    val EdgeLight: Color @Composable @ReadOnlyComposable get() = t.edgeLight
    val RaisedTop: Color @Composable @ReadOnlyComposable get() = t.raisedTop
    val RaisedBottom: Color @Composable @ReadOnlyComposable get() = t.raisedBottom
    val Shadow: Color @Composable @ReadOnlyComposable get() = t.shadow
    val OverlayTop: Color @Composable @ReadOnlyComposable get() = t.overlayTop
    val OverlayBottom: Color @Composable @ReadOnlyComposable get() = t.overlayBottom
    val Scrim: Color @Composable @ReadOnlyComposable get() = t.scrim
}

/** Spacing scale (4/8/12/16/24/32 at comfortable density), scaled by the theme's density. */
object Spacing {
    private val k: Float @Composable @ReadOnlyComposable get() = LocalThemeTokens.current.spacingScale
    val xs: Dp @Composable @ReadOnlyComposable get() = 4.dp * k
    val s: Dp @Composable @ReadOnlyComposable get() = 8.dp * k
    val m: Dp @Composable @ReadOnlyComposable get() = 12.dp * k
    val l: Dp @Composable @ReadOnlyComposable get() = 16.dp * k
    val xl: Dp @Composable @ReadOnlyComposable get() = 24.dp * k
    val xxl: Dp @Composable @ReadOnlyComposable get() = 32.dp * k
}

/** Corner radii, scaled by the theme's corner scale. */
object Radii {
    private val k: Float @Composable @ReadOnlyComposable get() = LocalThemeTokens.current.cornerScale
    val small: Dp @Composable @ReadOnlyComposable get() = 14.dp * k
    val card: Dp @Composable @ReadOnlyComposable get() = 24.dp * k
    val dock: Dp @Composable @ReadOnlyComposable get() = 30.dp * k
    val sheet: Dp @Composable @ReadOnlyComposable get() = 28.dp * k
    fun scaled(base: Dp, scale: Float): Dp = base * scale
}

/** Component sizes shared across screens (touch targets stay >= 48 dp). */
object Sizes {
    val touch = 48.dp
    val iconSmall = 18.dp
    val icon = 22.dp
    val tile = 48.dp
    val avatar = 52.dp
}

/**
 * Motion tokens. Transitions are short and one-shot; nothing animates continuously.
 * Compose scales these with the system animator duration scale ("Remove animations").
 */
object Motion {
    const val SHORT = 140
    const val MEDIUM = 220
    const val EXPAND = 300
    /** Decelerating curve for surfaces that grow toward the user. */
    val Emphasized = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Standard = androidx.compose.animation.core.FastOutSlowInEasing

    /**
     * Springs: they start from wherever a surface is and from its current speed, so a touch that comes back mid-way
     * reverses the motion smoothly instead of restarting it (every press, sheet and page uses these).
     */
    fun <T> pressSpring() = androidx.compose.animation.core.spring<T>(dampingRatio = 0.55f, stiffness = 900f)
    fun <T> releaseSpring() = androidx.compose.animation.core.spring<T>(dampingRatio = 0.45f, stiffness = 420f)
    fun <T> surfaceSpring() = androidx.compose.animation.core.spring<T>(dampingRatio = 0.86f, stiffness = 380f)
    fun <T> settleSpring() = androidx.compose.animation.core.spring<T>(dampingRatio = 0.78f, stiffness = 520f)
}

/** Soft shadow so text stays legible on bright wallpapers without an opaque backdrop. */
val WallpaperTextShadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 10f)

/** Text style for content drawn directly on the wallpaper. */
val TextStyle.onWallpaper: TextStyle @Composable @ReadOnlyComposable get() = if (LocalThemeTokens.current.flat) this else copy(shadow = WallpaperTextShadow)

private val base = Typography().let { d ->
    fun TextStyle.a() = copy(fontFamily = CahangirFont)
    Typography(
        d.displayLarge.a(), d.displayMedium.a(), d.displaySmall.a(), d.headlineLarge.a(), d.headlineMedium.a(), d.headlineSmall.a(),
        d.titleLarge.a(), d.titleMedium.a(), d.titleSmall.a(), d.bodyLarge.a(), d.bodyMedium.a(), d.bodySmall.a(),
        d.labelLarge.a(), d.labelMedium.a(), d.labelSmall.a(),
    )
}

/** Typography roles beyond Material's scale. */
object CahangirType {
    /** Small uppercase section labels ("YOUR APPLICATIONS"). Apply `.uppercase()` to the text. */
    val eyebrow = TextStyle(fontFamily = CahangirFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 1.2.sp)
    /** Numeric readouts (timers): tabular figures so digits don't jump. */
    val numeric = TextStyle(fontFamily = CahangirFont, fontWeight = FontWeight.Medium, fontSize = 20.sp, fontFeatureSettings = "tnum")
}

val CahangirTypography = base.copy(
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    // Albert Sans is spaced for text already; Material's extra letter spacing only makes it loose.
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    titleSmall = base.titleSmall.copy(letterSpacing = 0.sp),
    bodyLarge = base.bodyLarge.copy(letterSpacing = 0.sp),
    bodyMedium = base.bodyMedium.copy(letterSpacing = 0.sp),
    bodySmall = base.bodySmall.copy(letterSpacing = 0.1.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
    labelMedium = base.labelMedium.copy(letterSpacing = 0.2.sp),
    labelSmall = base.labelSmall.copy(fontSize = 12.sp, letterSpacing = 0.sp),
)

private fun colorScheme(t: ThemeTokens): ColorScheme {
    val scheme = if (t.isLight) lightColorScheme() else darkColorScheme()
    val opaqueBase = t.overlayBottom.copy(alpha = 1f)
    val raised = t.surfaceRaised.copy(alpha = 1f)
    return scheme.copy(
        primary = t.accent,
        onPrimary = t.onAccent,
        primaryContainer = t.accentContainer,
        onPrimaryContainer = t.textPrimary,
        secondary = t.accentMuted,
        onSecondary = t.onAccent,
        background = opaqueBase,
        onBackground = t.textPrimary,
        surface = raised,
        onSurface = t.textPrimary,
        surfaceVariant = raised,
        onSurfaceVariant = t.textSecondary,
        surfaceContainerLowest = opaqueBase,
        surfaceContainerLow = opaqueBase,
        surfaceContainer = raised,
        surfaceContainerHigh = raised,
        surfaceContainerHighest = t.surfaceMuted.copy(alpha = 1f),
        outline = t.textMuted,
        outlineVariant = t.surfaceMuted,
        error = t.danger,
    )
}

@Composable
fun CahangirTheme(tokens: ThemeTokens, content: @Composable () -> Unit) {
    val scheme = remember(tokens) { colorScheme(tokens) }
    val shapes = remember(tokens.cornerScale) {
        Shapes(
            small = RoundedCornerShape(12.dp * tokens.cornerScale),
            medium = RoundedCornerShape(18.dp * tokens.cornerScale),
            large = RoundedCornerShape(24.dp * tokens.cornerScale),
            extraLarge = RoundedCornerShape(28.dp * tokens.cornerScale),
        )
    }
    CompositionLocalProvider(LocalThemeTokens provides tokens) {
        MaterialTheme(colorScheme = scheme, typography = CahangirTypography, shapes = shapes, content = content)
    }
}
