package com.cahangir.launcher.feature.cahangir

import android.Manifest
import android.content.Context
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.core.cahangir.PlanCalendar
import com.cahangir.launcher.data.cahangir.ReminderAlarms
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass

/** Labelled single-line field (multi-purpose: address, secret, task text). Secrets are masked and not autocorrected. */
@Composable
fun CahangirField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, secret: Boolean = false, uri: Boolean = false,
                  /** More than one: a box for a few sentences. */ lines: Int = 1) {
    val shape = RoundedCornerShape(Radii.small)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = lines == 1,
        minLines = lines,
        maxLines = if (lines == 1) 1 else lines + 3,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = CahangirColors.TextPrimary),
        cursorBrush = SolidColor(CahangirColors.Accent),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = when { secret -> KeyboardType.Password; uri -> KeyboardType.Uri; else -> KeyboardType.Text }),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(Modifier.heightIn(min = 52.dp).glass(shape, shadow = false).clip(shape).padding(horizontal = Spacing.l, vertical = Spacing.m),
                contentAlignment = if (lines == 1) Alignment.CenterStart else Alignment.TopStart) {
                if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextMuted)
                inner()
            }
        },
    )
}

fun formatWhen(context: Context, ms: Long): String = DateUtils.formatDateTime(
    context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
)

/**
 * A task deadline. One given only as a day is stored as 23:59 that day (see planner.js isDayOnly):
 * it is shown as the day alone, never as "23:59".
 */
fun formatDue(context: Context, ms: Long): String =
    if (PlanCalendar.isDayOnly(ms)) DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL)
    else formatWhen(context, ms)

fun formatAgo(ms: Long): String = DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

/**
 * Runs [action] with "notifications allowed" = true/false. On Android 13+ the notification permission
 * is requested here, only when the user chose to be notified on this phone, never in advance.
 */
@Composable
fun rememberNotificationGate(): (action: (Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    val pendingAction = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingAction[0]?.invoke(granted && ReminderAlarms.notificationsAllowed(context))
        pendingAction[0] = null
    }
    return { action ->
        when {
            ReminderAlarms.notificationsAllowed(context) -> action(true)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> { pendingAction[0] = action; launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else -> action(false) // notifications switched off in system settings
        }
    }
}
