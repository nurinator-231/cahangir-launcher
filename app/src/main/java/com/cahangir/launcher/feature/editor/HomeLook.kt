package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing

/**
 * The looks the home screen can have, side by side, each drawn small: a choice that goes both ways, shown the same
 * wherever it stands (Settings, Customise, the classic home's own menu). A further look is one more [Look] here.
 */
@Composable
fun HomeLookChoice(line: Boolean, onLine: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Look(stringResource(R.string.look_line), stringResource(R.string.look_line_about), line, { onLine(true) }, Modifier.weight(1f)) { ink, accent -> drawLineHome(ink, accent) }
        Look(stringResource(R.string.look_classic), stringResource(R.string.look_classic_about), !line, { onLine(false) }, Modifier.weight(1f)) { ink, accent -> drawClassicHome(ink, accent) }
    }
}

@Composable
private fun Look(name: String, about: String, on: Boolean, onChoose: () -> Unit, modifier: Modifier, draw: DrawScope.(ink: Color, accent: Color) -> Unit) {
    val shape = RoundedCornerShape(Radii.small)
    val ink = CahangirColors.TextPrimary
    val accent = CahangirColors.Accent
    Column(
        modifier.clip(shape).border(if (on) 2.dp else 1.dp, if (on) accent else CahangirColors.Hairline, shape)
            .selectable(selected = on, role = Role.RadioButton, onClick = { if (!on) onChoose() }),
    ) {
        Canvas(Modifier.fillMaxWidth().height(104.dp).background(CahangirColors.SurfaceMuted.copy(alpha = 0.5f))) { draw(ink, accent) }
        Column(Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = if (on) accent else CahangirColors.TextPrimary, maxLines = 1)
            Text(about, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, minLines = 2, maxLines = 2)
        }
    }
}

private fun DrawScope.drawLineHome(ink: Color, accent: Color) {
    val w = 2.dp.toPx()
    val cx = size.width / 2
    val r = size.height * 0.62f
    val cy = size.height * 0.4f + r
    drawArc(ink, 208f, 124f, false, Offset(cx - r, cy - r), Size(2 * r, 2 * r), 0.9f, Stroke(w, cap = StrokeCap.Round))
    drawLine(accent, Offset(cx, cy - r - 4.dp.toPx()), Offset(cx, cy - r + 9.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
    drawLine(ink, Offset(cx - 17.dp.toPx(), size.height * 0.2f), Offset(cx + 17.dp.toPx(), size.height * 0.2f), 5.dp.toPx(), StrokeCap.Round)
    for (i in -2..2) drawCircle(ink, 4.2.dp.toPx(), Offset(cx + i * 15.dp.toPx(), size.height * 0.71f + i * i * 2.4.dp.toPx()), 0.5f)
}

private fun DrawScope.drawClassicHome(ink: Color, accent: Color) {
    val g = 6.dp.toPx()
    val left = size.width * 0.2f
    val wide = size.width * 0.6f
    val c = CornerRadius(5.dp.toPx())
    val top = size.height * 0.13f
    drawRoundRect(ink, Offset(left, top), Size(wide, size.height * 0.2f), c, alpha = 0.55f)
    drawRoundRect(accent, Offset(left, top + size.height * 0.2f + g), Size((wide - g) / 2, size.height * 0.24f), c)
    drawRoundRect(ink, Offset(left + (wide + g) / 2, top + size.height * 0.2f + g), Size((wide - g) / 2, size.height * 0.24f), c, alpha = 0.35f)
    drawRoundRect(ink, Offset(left, size.height * 0.75f), Size(wide, size.height * 0.15f), CornerRadius(size.height * 0.08f), alpha = 0.8f)
}
