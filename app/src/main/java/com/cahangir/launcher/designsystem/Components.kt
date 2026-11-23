package com.cahangir.launcher.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import com.cahangir.launcher.core.config.SurfaceStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Layered, softly translucent card. The core surface of the design system. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radii.card),
    contentPadding: PaddingValues = PaddingValues(Spacing.l),
    onClick: (() -> Unit)? = null,
    style: SurfaceStyle = SurfaceStyle.GLASS,
    /** Multiplier on the theme's surface alpha (0 = invisible surface, content only). */
    opacity: Float = 1f,
    elevation: Dp = LocalThemeTokens.current.elevation,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top = CahangirColors.GlassTop
    val bottom = CahangirColors.GlassBottom
    val raised = CahangirColors.SurfaceRaised
    val surface: Modifier = when (style) {
        SurfaceStyle.GLASS -> Modifier
            .background(Brush.verticalGradient(listOf(top.copy(alpha = top.alpha * opacity), bottom.copy(alpha = bottom.alpha * opacity))))
            .border(0.5.dp, CahangirColors.Hairline.copy(alpha = CahangirColors.Hairline.alpha * opacity.coerceAtMost(1f)), shape)
        SurfaceStyle.SOLID -> Modifier.background(raised.copy(alpha = raised.alpha * opacity))
        SurfaceStyle.NONE -> Modifier
    }
    Column(
        modifier = modifier
            .then(if (elevation > 0.dp && style != SurfaceStyle.NONE) Modifier.shadow(elevation, shape, clip = false) else Modifier)
            .clip(shape)
            .then(surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/** Full-screen panel over the wallpaper (drawer, settings): dims it but keeps a hint visible. */
@Composable
fun OverlaySurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CahangirColors.OverlayTop, CahangirColors.OverlayBottom))),
        content = content,
    )
}

/** Circular icon button with a 48dp touch target. */
@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = CahangirColors.TextSecondary,
    background: Color = Color.Transparent,
    size: Dp = 48.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = if (enabled) tint else tint.copy(alpha = 0.3f), modifier = Modifier.size(22.dp))
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (primary) CahangirColors.Accent else CahangirColors.SurfaceMuted.copy(alpha = 0.8f))
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (primary) CahangirColors.OnAccent else CahangirColors.TextPrimary,
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = CahangirColors.AccentMuted,
        modifier = modifier.padding(start = Spacing.xs, bottom = Spacing.s),
    )
}

/** Title bar for full-screen panels. */
@Composable
fun PanelHeader(title: String, onBack: () -> Unit, backDescription: String) {
    Row(
        modifier = Modifier.statusBarsPadding().padding(horizontal = Spacing.s, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(CahangirIcons.Back, backDescription, onBack, tint = CahangirColors.TextPrimary)
        Spacer(Modifier.width(Spacing.xs))
        Text(title, style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary)
    }
}

/** Pill-shaped single-line input used for search and the assistant prompt. */
@Composable
fun CahangirTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leadingIcon: ImageVector,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
    clearDescription: String? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = CahangirColors.TextPrimary),
        cursorBrush = SolidColor(CahangirColors.Accent),
        keyboardOptions = KeyboardOptions(imeAction = imeAction, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(CahangirColors.SurfaceRaised.copy(alpha = 0.85f))
                    .padding(start = Spacing.l, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                Icon(leadingIcon, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextMuted)
                    inner()
                }
                if (value.isNotEmpty() && clearDescription != null) {
                    IconAction(CahangirIcons.Close, clearDescription, { onValueChange("") }, size = 40.dp)
                } else {
                    Spacer(Modifier.size(40.dp))
                }
            }
        },
    )
}
