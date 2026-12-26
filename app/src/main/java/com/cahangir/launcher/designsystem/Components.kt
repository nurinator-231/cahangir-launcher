package com.cahangir.launcher.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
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
import androidx.compose.ui.graphics.graphicsLayer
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
    val surface: Modifier = when (style) {
        SurfaceStyle.GLASS -> Modifier.glass(shape, opacity, GlassLevel.Card)
        SurfaceStyle.SOLID -> Modifier.glass(shape, opacity, GlassLevel.Solid)
        SurfaceStyle.NONE -> Modifier
    }
    val shadowColor = CahangirColors.Shadow
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .then(if (onClick != null) Modifier.pressDepth(interaction) else Modifier)
            .then(
                // Extra lift chosen by the user (dock/panel "Shadow depth"); the glass material already has its own contact shadow.
                if (elevation > 0.dp && style != SurfaceStyle.NONE) {
                    Modifier.shadow(elevation, shape, clip = false, ambientColor = shadowColor, spotColor = shadowColor)
                } else Modifier,
            )
            .then(surface)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = ripple(), onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * The edge of every Cahangir surface: light catches the top edge and fades toward the bottom.
 * This (not blur, not glow) is what gives surfaces their layered, slightly raised look.
 */
@Composable
fun litEdge(strength: Float = 1f): Brush {
    val light = CahangirColors.EdgeLight
    val hair = CahangirColors.Hairline
    return Brush.verticalGradient(
        0f to light.copy(alpha = light.alpha * strength),
        0.45f to hair.copy(alpha = hair.alpha * strength),
        1f to hair.copy(alpha = hair.alpha * 0.5f * strength),
    )
}

/** Fill of raised items inside a surface (tiles, the All apps tile, emphasized buttons). */
@Composable
fun raisedFill(): Brush = Brush.verticalGradient(listOf(CahangirColors.RaisedTop, CahangirColors.RaisedBottom))

/**
 * Rounded-square icon button on a raised glass tile (the top-right editor control, card actions).
 * Always a 48 dp touch target.
 */
@Composable
fun IconTile(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = Sizes.tile,
    tint: Color = CahangirColors.TextPrimary,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(Radii.small)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(maxOf(size, Sizes.touch))
            .pressDepth(interaction)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick, role = Role.Button)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            // Disabled: a flat, faint plate (no raised glass), so it never reads as something to press.
            Modifier.size(size).glass(shape, opacity = if (enabled) 1f else 0.45f, level = if (enabled) GlassLevel.Raised else GlassLevel.Card, shadow = enabled).clip(shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(Sizes.icon))
        }
    }
}

/** Uppercase accent label for a home or screen section, with an optional trailing text action. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    onWallpaper: Boolean = false,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title.uppercase(),
            style = if (onWallpaper) CahangirType.eyebrow.onWallpaper else CahangirType.eyebrow,
            color = if (onWallpaper) CahangirColors.WallpaperAccent else CahangirColors.Accent,
            modifier = Modifier.weight(1f).padding(start = Spacing.xs).semantics { heading() },
        )
        if (action != null && onAction != null) {
            Box(
                Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(Radii.small))
                    .clickable(onClick = onAction, role = Role.Button).padding(horizontal = Spacing.m),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    action.uppercase(),
                    style = if (onWallpaper) CahangirType.eyebrow.onWallpaper else CahangirType.eyebrow,
                    color = if (onWallpaper) CahangirColors.WallpaperText else CahangirColors.TextPrimary,
                )
            }
        }
    }
}

/** Selectable chip used for filters, presets and option rows. */
@Composable
fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, role: Role = Role.RadioButton, enabled: Boolean = true) {
    val shape = RoundedCornerShape(Radii.small)
    Box(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .heightIn(min = 40.dp)
            .then(
                if (selected) Modifier.clip(shape).background(CahangirColors.AccentContainer).border(1.dp, CahangirColors.Accent.copy(alpha = 0.7f), shape)
                else Modifier.glass(shape, opacity = 0.85f, level = if (enabled) GlassLevel.Raised else GlassLevel.Card, shadow = enabled).clip(shape),
            )
            .selectable(selected = selected, enabled = enabled, role = role, onClick = onClick)
            .padding(horizontal = Spacing.l, vertical = Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) CahangirColors.Accent else CahangirColors.TextSecondary, maxLines = 1)
    }
}

/** Secondary, outlined action ("Start"): accent text on a faint accent container. */
@Composable
fun OutlinePill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    Row(
        modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(CahangirColors.AccentContainer.copy(alpha = 0.75f))
            .border(1.dp, CahangirColors.Accent.copy(alpha = 0.55f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
            .padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (icon != null) Icon(icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(Sizes.iconSmall))
        Text(text.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent)
    }
}

/** Circular avatar with a letter, on an accent container (the assistant's identity mark). */
@Composable
fun Monogram(letter: String, modifier: Modifier = Modifier, size: Dp = Sizes.avatar) {
    Box(
        modifier.size(size).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(CahangirColors.AccentContainer, CahangirColors.RaisedBottom)))
            .border(1.dp, CahangirColors.Accent.copy(alpha = 0.6f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = MaterialTheme.typography.titleLarge, color = CahangirColors.TextPrimary)
    }
}

/** Empty, loading and error states: what happened, and the one thing to do about it. */
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String?, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(Spacing.xxl), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            // An emblem, not a key: flat glass, so it doesn't invite a tap.
            Modifier.size(56.dp).glass(RoundedCornerShape(Radii.small), level = GlassLevel.Card, shadow = false),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.height(Spacing.l))
        Text(title, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(Spacing.xs))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
        }
        if (action != null && onAction != null) {
            Spacer(Modifier.height(Spacing.l))
            OutlinePill(action, onAction)
        }
    }
}

/** Small rounded status label ("Offline", "Not available yet"). Color is never the only signal: it always has text. */
@Composable
fun StatusChip(text: String, emphasized: Boolean = false, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radii.small)
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = if (emphasized) CahangirColors.Accent else CahangirColors.TextMuted,
        maxLines = 1,
        modifier = modifier
            .clip(shape)
            .background(if (emphasized) CahangirColors.AccentContainer.copy(alpha = 0.6f) else CahangirColors.SurfaceMuted.copy(alpha = 0.45f))
            .padding(horizontal = Spacing.s, vertical = 3.dp),
    )
}

/**
 * A row of a list-style menu (the Cahangir menu): icon tile, title, optional subtitle, optional status chip
 * and a chevron. The whole row is one button of at least 64 dp height.
 */
@Composable
fun MenuRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    status: String? = null,
    statusEmphasized: Boolean = false,
) {
    val shape = RoundedCornerShape(Radii.small)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .pressDepth(interaction)
            .glass(shape, level = GlassLevel.Raised, shadow = false)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick, role = Role.Button)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(Radii.small)).background(CahangirColors.AccentContainer.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(Sizes.icon)) }
        Spacer(Modifier.width(Spacing.m))
        // The status sits under the text, so titles and subtitles get the full row width.
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (status != null) {
                Spacer(Modifier.height(Spacing.xs))
                StatusChip(status, statusEmphasized)
            }
        }
        Spacer(Modifier.width(Spacing.xs))
        Icon(CahangirIcons.ChevronRight, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(Sizes.iconSmall))
    }
}

/** Keeps to the part of the width that the camera and the keys leave free: nothing upright, much with the phone on its side. */
@Composable
fun Modifier.sidesPadding(): Modifier = windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal))

/** Full-screen panel over the wallpaper (drawer, settings): dims it but keeps a hint visible. */
@Composable
fun OverlaySurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CahangirColors.OverlayTop, CahangirColors.OverlayBottom)))
            .sidesPadding(),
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
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button),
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
    /** Off while what it needs is missing (an empty field): it then dims and takes no taps, instead of doing nothing. */
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(CircleShape)
            .heightIn(min = 44.dp)
            .background(if (primary) CahangirColors.Accent else CahangirColors.SurfaceMuted.copy(alpha = 0.8f))
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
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
        style = CahangirType.eyebrow,
        color = CahangirColors.Accent,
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
    leadingIcon: ImageVector = CahangirIcons.Edit,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    modifier: Modifier = Modifier,
    clearDescription: String? = null,
    singleLine: Boolean = true,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = CahangirColors.TextPrimary),
        cursorBrush = SolidColor(CahangirColors.Accent),
        keyboardOptions = KeyboardOptions(imeAction = imeAction, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .glass(RoundedCornerShape(Radii.small + 2.dp), shadow = false)
                    .clip(RoundedCornerShape(Radii.small + 2.dp))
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
