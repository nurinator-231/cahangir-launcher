package com.cahangir.launcher.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * A screen's own options (the ⋮ in its top-right corner): a raised glass sheet with one row per action. Only actions that
 * belong to that screen go in here; nothing is repeated from the screen itself.
 */
@Composable
fun OptionsMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Radii.card),
        // The raised tone laid over the opaque base: a menu is always solid, nothing reads through it.
        containerColor = CahangirColors.SurfaceRaised.compositeOver(CahangirColors.OverlayBottom.copy(alpha = 1f)),
        border = BorderStroke(0.5.dp, CahangirColors.Hairline),
        modifier = Modifier.widthIn(min = 220.dp, max = 300.dp),
        content = content,
    )
}

/** One row of an [OptionsMenu]; [detail] is a quiet second value on the right (a count, the current choice). */
@Composable
fun OptionsItem(text: String, onClick: () -> Unit, icon: ImageVector? = null, detail: String? = null, enabled: Boolean = true) {
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyLarge, color = if (enabled) CahangirColors.TextPrimary else CahangirColors.TextMuted) },
        onClick = onClick,
        enabled = enabled,
        leadingIcon = icon?.let { { Icon(it, null, tint = CahangirColors.TextSecondary, modifier = Modifier.size(Sizes.iconSmall)) } },
        trailingIcon = detail?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted) } },
    )
}

/** A quiet line of information at the top of an [OptionsMenu] (for example how many apps there are). */
@Composable
fun OptionsNote(text: String) {
    DropdownMenuItem(text = { Text(text, style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextMuted) }, onClick = {}, enabled = false)
}

@Composable
fun OptionsDivider() = HorizontalDivider(color = CahangirColors.Hairline)
