package com.cahangir.launcher.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.LineConfig
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LinePalette
import com.cahangir.launcher.core.config.ThemeConfig

private fun albert(weight: Int) = Font(
    R.font.albert_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Albert Sans (SIL Open Font License, assets/licenses): one variable file, every weight, with ə ğ ı ş. */
val CahangirFont: FontFamily = FontFamily(albert(300), albert(400), albert(500), albert(600), albert(700))

/** A face of an exact weight, for the big clock. */
fun albertFamily(weight: Int): FontFamily = FontFamily(albert(weight.coerceIn(100, 900)))

/**
 * [a] with [t] of [b], mixed in sRGB as in the approved design. Compose's own lerp works in Oklab, where the first
 * steps up from black are too small to see.
 */
fun blend(a: Color, b: Color, t: Float): Color = Color(
    a.red + (b.red - a.red) * t.coerceIn(0f, 1f), a.green + (b.green - a.green) * t.coerceIn(0f, 1f),
    a.blue + (b.blue - a.blue) * t.coerceIn(0f, 1f), a.alpha + (b.alpha - a.alpha) * t.coerceIn(0f, 1f),
)

/** Colours of the one-line launcher: every page has a ground and an accent, and all surfaces come from those two. */
object LineTheme {
    val swatches: List<Long> = listOf(
        0xFFFF5A3C, 0xFFFF8A2A, 0xFFFFC63C, 0xFF3FCF7F, 0xFF2FC8B4, 0xFF35B4FF, 0xFF5B86FF, 0xFF9B7BFF, 0xFFE05BA5, 0xFFFFFFFF,
    )

    /** Grounds offered in Customise, darkest first. */
    val grounds: List<Long> = listOf(
        0xFF000000, 0xFF191B20, 0xFF0E2A22, 0xFF0B2B2C, 0xFF0A2C4E, 0xFF121D42, 0xFF1E1B33, 0xFF2A1624, 0xFF28170A, 0xFF2B2010,
        0xFFECE8E0, 0xFFCFE0D3, 0xFFC4D8EA, 0xFFD0D7F1, 0xFFEAD3D8, 0xFFF4DCC3, 0xFFFFFFFF,
    )

    fun ground(line: LineConfig, page: LinePage): Color {
        page.ground?.let { return Color(it) }
        // A page given another colour takes its ground from that colour, so the whole page changes and not only its line.
        // Home stays as the palette has it: it is the dark (or the paper) everything else opens from.
        val own = page.accent
        if (own != null && page.kind != LinePageKind.HOME && line.palette != LinePalette.BLACK) return groundOf(Color(own), line.palette == LinePalette.PAPER)
        val i = when (page.kind) {
            LinePageKind.HOME -> 0
            LinePageKind.APPS -> 1
            LinePageKind.FOCUS -> 2
            LinePageKind.FLIGHT -> 3
            LinePageKind.CAHANGIR -> 4
            LinePageKind.PANEL -> 5
        }
        return Color(
            when (line.palette) {
                LinePalette.NIGHT -> longArrayOf(0xFF000000, 0xFF191B20, 0xFF121D42, 0xFF0A2C4E, 0xFF28170A, 0xFF0B2B2C)[i]
                LinePalette.PAPER -> longArrayOf(0xFFFBF9F4, 0xFFE8E3D8, 0xFFD0D7F1, 0xFFC4DDEA, 0xFFF4DCC3, 0xFFC9E2DD)[i]
                LinePalette.BLACK -> if (i == 0) 0xFF000000 else 0xFF0D0D0F
            },
        )
    }

    /** The ground that belongs to a colour: deep and of the same hue at night, a pale one on paper. */
    fun groundOf(accent: Color, paper: Boolean): Color =
        if (paper) blend(Color(0xFFF7F3EA), accent, 0.24f) else blend(Color(0xFF07090D), accent, 0.2f)

    fun accent(page: LinePage): Color = Color(
        page.accent ?: when (page.kind) {
            LinePageKind.HOME -> 0xFFFF5A3C
            LinePageKind.APPS -> 0xFFFFFFFF
            LinePageKind.FOCUS -> 0xFF5B86FF
            LinePageKind.FLIGHT -> 0xFF35B4FF
            LinePageKind.CAHANGIR -> 0xFFFF8A2A
            LinePageKind.PANEL -> 0xFF2FC8B4
        },
    )

    fun isLight(ground: Color) = ground.luminance() > 0.42f

    /** What is written and drawn on [ground]. */
    fun ink(ground: Color): Color = if (isLight(ground)) Color(0xFF111214) else Color.White

    /** The accent as it can be seen on [ground]: pale colours go dark on paper. */
    fun accentOn(accent: Color, ground: Color): Color {
        if (!isLight(ground)) return if (accent.luminance() < 0.06f) blend(accent, Color.White, 0.5f) else accent
        val l = accent.luminance()
        return when {
            l > 0.85f -> Color(0xFF111214)
            l > 0.16f -> blend(accent, Color.Black, ((l - 0.16f) * 0.9f + 0.18f).coerceAtMost(0.62f))
            else -> accent
        }
    }

    /** The accent for the line's own marks, which carry no text: it may stay nearer to the colour that was chosen. */
    fun markOn(accent: Color, ground: Color): Color {
        val l = accent.luminance()
        return if (!isLight(ground) || l > 0.85f || l <= 0.16f) accentOn(accent, ground) else blend(accent, Color.Black, (0.08f + (l - 0.16f) * 0.45f).coerceAtMost(0.35f))
    }

    /**
     * All design tokens for a page. The user's own adjustments (corners, density, stronger text) come from [theme]; its
     * preset and accent belong to the classic look and stay untouched there.
     */
    fun tokens(line: LineConfig, theme: ThemeConfig, ground: Color, accentRaw: Color): ThemeTokens {
        val base = ThemeResolver.resolve(theme.copy(accent = null), null, null)
        val light = isLight(ground)
        val accent = accentOn(accentRaw, ground)
        val glass = line.glass
        fun lift(t: Float) = blend(ground, Color.White, t)
        // Back to front, darkest to lightest: page, card, key, window.
        val card = if (light) lift(0.46f) else lift(0.085f)
        val key = if (light) lift(0.78f) else lift(0.135f)
        val window = if (light) lift(0.94f) else lift(0.155f)
        val text = if (light) Color(0xFF111214) else Color(0xFFF6F7F9)
        val second = if (light) Color(0xFF3B3E44) else blend(ground, Color.White, 0.72f)
        val muted = if (light) Color(0xFF5C5F66) else blend(ground, Color.White, 0.54f)
        fun see(c: Color, a: Float) = if (glass) c.copy(alpha = a) else c
        return base.copy(
            isLight = light,
            flat = !glass,
            accent = accent,
            accentMuted = blend(accent, ground, 0.35f),
            accentContainer = blend(ground, accent, if (light) 0.18f else 0.22f),
            onAccent = if (accent.luminance() > 0.36f) Color(0xFF111214) else Color.White,
            textPrimary = text,
            textSecondary = if (theme.strongTextContrast) text.copy(alpha = 0.92f) else second,
            textMuted = if (theme.strongTextContrast) second else muted,
            danger = if (light) Color(0xFFB3261E) else Color(0xFFFF8A7A),
            wallpaperText = text,
            wallpaperAccent = accent,
            glassTop = see(card, 0.62f),
            glassBottom = see(card, 0.58f),
            raisedTop = see(key, 0.78f),
            raisedBottom = see(key, 0.74f),
            surfaceRaised = see(window, 0.98f),
            surfaceRaisedBottom = see(window, 0.98f),
            surfaceMuted = if (light) blend(ground, Color.Black, 0.09f) else lift(0.17f),
            hairline = if (glass) base.hairline else (if (light) Color.Black.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.08f)),
            edgeLight = if (glass) base.edgeLight else (if (light) Color.Black.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.08f)),
            sheen = if (glass) base.sheen else Color.Transparent,
            rimShadow = if (glass) base.rimShadow else Color.Transparent,
            shadow = if (glass) base.shadow else Color.Transparent,
            glassDepth = if (glass) base.glassDepth else 0f,
            overlayTop = see(ground, 0.9f),
            overlayBottom = see(ground, 0.94f),
            scrim = Color.Black.copy(alpha = 0.5f),
            elevation = androidx.compose.ui.unit.Dp(0f),
        )
    }

    fun tokens(line: LineConfig, theme: ThemeConfig, page: LinePage): ThemeTokens = tokens(line, theme, ground(line, page), accent(page))

    /** Windows and sheets that belong to no page: a neutral ground with the page's accent. */
    fun shell(line: LineConfig, theme: ThemeConfig, kind: LinePageKind): ThemeTokens {
        val page = line.pages.firstOrNull { it.kind == kind } ?: LinePage(kind = kind)
        val g = ground(line, page)
        return tokens(line, theme, if (kind == LinePageKind.HOME) blend(g, if (isLight(g)) Color.White else Color(0xFF9AA0AE), 0.085f) else g, accent(page))
    }
}
