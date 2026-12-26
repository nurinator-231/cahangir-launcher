package com.cahangir.launcher.feature.line

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirFont
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.sidesPadding

/** Page titles: large, light and set on the left, the same on every screen. */
internal val LineTitle = TextStyle(fontFamily = CahangirFont, fontWeight = FontWeight(330), fontSize = 38.sp, lineHeight = 44.sp, letterSpacing = (-0.6).sp)
internal val LineNumber = TextStyle(fontFamily = CahangirFont, fontWeight = FontWeight(300), fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-1).sp)

/** Puts the content's anchor (its middle, [anchorY] from its top or its middle) at a point given in pixels. */
internal fun Modifier.centredAt(x: Float, y: Float, anchorY: Dp? = null): Modifier = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
    layout(p.width, p.height) { p.place((x - p.width / 2f).toInt(), (y - (anchorY?.toPx() ?: (p.height / 2f))).toInt()) }
}

/** A side screen: its title, a quiet line under it, and its content above the small mark at the bottom. */
@Composable
internal fun SideScreen(
    title: String,
    note: String? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().sidesPadding().padding(bottom = if (low) 26.dp else 40.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = Spacing.xl, end = Spacing.l, top = if (low) Spacing.m else Spacing.xl), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = LineTitle, color = CahangirColors.TextPrimary, maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
            action?.invoke(this)
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted,
            modifier = Modifier.padding(start = Spacing.xl, end = Spacing.xl, top = 2.dp), maxLines = 2)
        Spacer(Modifier.padding(top = if (low) Spacing.s else Spacing.l))
        // On its side the screen is much wider than a line of text should be.
        Box(Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth()) { content() }
    }
}

/** One row of a side screen: a mark or icon, a name, a quiet second line, something at the end. */
@Composable
internal fun LineRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    note: String? = null,
    icon: ImageVector? = null,
    tint: Color = CahangirColors.TextSecondary,
    selected: Boolean = false,
    lead: (@Composable () -> Unit)? = null,
    end: (@Composable RowScope.() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(Radii.small)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
            .then(if (selected) Modifier.background(CahangirColors.AccentContainer) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick, role = Role.Button) else Modifier)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) { lead(); Spacer(Modifier.width(Spacing.m)) }
        else if (icon != null) { Icon(icon, null, tint = if (selected) CahangirColors.Accent else tint, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(Spacing.l)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        end?.invoke(this)
    }
}

/** An icon on nothing: used beside the line, where a plate would be one shape too many. */
@Composable
internal fun BareKey(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = CahangirColors.TextSecondary, size: Dp = 48.dp) {
    Box(
        modifier.size(size).clip(CircleShape).clickable(onClick = onClick, role = Role.Button).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** The one main action of a page: a plain filled pill. */
@Composable
internal fun LineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, filled: Boolean = true) {
    Row(
        modifier.heightIn(min = 52.dp).clip(CircleShape)
            .background(if (filled) CahangirColors.Accent else CahangirColors.SurfaceMuted)
            .clickable(onClick = onClick, role = Role.Button).padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        val c = if (filled) CahangirColors.OnAccent else CahangirColors.TextPrimary
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(Spacing.s)) }
        Text(text, style = MaterialTheme.typography.titleMedium, color = c, maxLines = 1)
    }
}

/** One line to type on, with a hairline under it instead of a box around it. */
@Composable
internal fun LineField(
    value: String, onValue: (String) -> Unit, placeholder: String, onGo: () -> Unit, modifier: Modifier = Modifier,
    icon: ImageVector? = null, ime: ImeAction = ImeAction.Done, goIcon: ImageVector = CahangirIcons.Plus, goLabel: String = "", clear: (() -> Unit)? = null,
    ground: Color = CahangirColors.GlassTop,
) {
    BasicTextField(
        value = value, onValueChange = onValue, singleLine = true, modifier = modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.titleLarge.copy(color = CahangirColors.TextPrimary, fontWeight = FontWeight.Normal),
        cursorBrush = SolidColor(CahangirColors.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ime),
        keyboardActions = KeyboardActions(onAny = { onGo() }),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(Radii.small)).background(ground).padding(start = Spacing.l, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) { Icon(icon, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(Spacing.m)) }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal), color = CahangirColors.TextMuted, maxLines = 1)
                    inner()
                }
                if (value.isNotEmpty()) {
                    if (clear != null) BareKey(CahangirIcons.Close, goLabel, clear) else BareKey(goIcon, goLabel, onGo, tint = CahangirColors.Accent)
                }
            }
        },
    )
}

/** Cahangir's own sign (logo v3): an open C with its dot, drawn from two numbers so it is sharp at any size. */
@Composable
internal fun CahangirSign(size: Dp, color: Color, dot: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 48f
        drawArc(color, 42f, 276f, false, Offset(9f * k, 9f * k), Size(30f * k, 30f * k), style = Stroke(5f * k, cap = StrokeCap.Round))
        drawCircle(dot, 3f * k, Offset(37.5f * k, 24f * k))
    }
}

/** A thin share of something: how much of a limit is used, of the day gone. */
@Composable
internal fun ShareBar(part: Float, color: Color, modifier: Modifier = Modifier) {
    val back = CahangirColors.SurfaceMuted
    Canvas(modifier.fillMaxWidth().heightIn(min = 4.dp).padding(top = 1.dp)) {
        val h = 4.dp.toPx()
        drawLine(back, Offset(h / 2, h / 2), Offset(size.width - h / 2, h / 2), h, StrokeCap.Round)
        if (part > 0f) drawLine(color, Offset(h / 2, h / 2), Offset(h / 2 + (size.width - h) * part.coerceIn(0f, 1f), h / 2), h, StrokeCap.Round)
    }
}
