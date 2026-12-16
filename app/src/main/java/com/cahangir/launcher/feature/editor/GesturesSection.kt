package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.GestureAction
import com.cahangir.launcher.core.config.GestureSetup
import com.cahangir.launcher.core.config.GesturesConfig
import com.cahangir.launcher.core.config.HomeGesture
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing

/** What the home actions service can do for the gestures, and how to turn it on. */
data class GestureServiceUi(
    val enabled: Boolean,
    val openAccessibility: () -> Unit,
    val openAppInfo: () -> Unit,
)

fun LazyListScope.gesturesSection(g: GesturesConfig, apps: List<AppEntry>, service: GestureServiceUi, edit: ConfigEdit) {
    val byKey = apps.associateBy { it.key }
    val set: (HomeGesture, (GestureSetup) -> GestureSetup) -> Unit = { gesture, f ->
        edit(null) { it.copy(gestures = it.gestures.with(gesture, f(it.gestures.setup(gesture)))) }
    }
    item {
        EditorGroup(stringResource(R.string.gestures_group_home)) {
            HintText(stringResource(R.string.gestures_explainer))
        }
    }
    HomeGesture.entries.forEach { gesture ->
        item(key = "gesture-$gesture") {
            val setup = g.setup(gesture)
            EditorGroup(gestureLabel(gesture)) {
                ChoiceRow(null, GestureAction.entries, setup.action, { actionLabel(it) }) { a -> set(gesture) { it.copy(action = a) } }
                if (setup.action == GestureAction.OPEN_APP) {
                    val app = setup.app?.let { byKey[it] }
                    Text(
                        app?.label ?: stringResource(if (setup.app != null) R.string.modes_start_app_missing else R.string.gestures_pick_app),
                        style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary,
                    )
                    AppPickerRow(apps, setup.app) { key -> set(gesture) { it.copy(app = key) } }
                }
                if (setup.action.needsService && !service.enabled) HintText(stringResource(R.string.gestures_needs_service_hint))
            }
        }
    }
    item {
        EditorGroup(stringResource(R.string.gestures_group_service)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (service.enabled) CahangirIcons.Checklist else CahangirIcons.Info, null,
                    tint = if (service.enabled) CahangirColors.Accent else CahangirColors.TextMuted, modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(Spacing.m))
                Text(
                    stringResource(if (service.enabled) R.string.gestures_service_on else R.string.gestures_service_off),
                    style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary,
                )
            }
            HintText(stringResource(R.string.gestures_service_explainer))
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PillButton(stringResource(R.string.gestures_open_accessibility), service.openAccessibility, Modifier.fillMaxWidth(), primary = !service.enabled)
                if (!service.enabled) {
                    HintText(stringResource(R.string.gestures_restricted_hint))
                    PillButton(stringResource(R.string.gestures_open_app_info), service.openAppInfo, Modifier.fillMaxWidth(), primary = false)
                }
            }
        }
    }
    item { PillButton(stringResource(R.string.gestures_reset), { edit(null) { it.copy(gestures = GesturesConfig()) } }, primary = false) }
}

@Composable
private fun gestureLabel(g: HomeGesture): String = stringResource(
    when (g) {
        HomeGesture.DOUBLE_TAP -> R.string.gesture_double_tap
        HomeGesture.SWIPE_DOWN -> R.string.gesture_swipe_down
        HomeGesture.SWIPE_LEFT -> R.string.gesture_swipe_left
        HomeGesture.SWIPE_RIGHT -> R.string.gesture_swipe_right
    },
)

@Composable
private fun actionLabel(a: GestureAction): String = stringResource(
    when (a) {
        GestureAction.NONE -> R.string.gesture_action_none
        GestureAction.LOCK_SCREEN -> R.string.gesture_action_lock
        GestureAction.NOTIFICATIONS -> R.string.gesture_action_notifications
        GestureAction.QUICK_SETTINGS -> R.string.gesture_action_quick_settings
        GestureAction.ALL_APPS -> R.string.gesture_action_all_apps
        GestureAction.SEARCH -> R.string.gesture_action_search
        GestureAction.RECENTS -> R.string.gesture_action_recents
        GestureAction.SCREENSHOT -> R.string.gesture_action_screenshot
        GestureAction.ASSISTANT -> R.string.gesture_action_assistant
        GestureAction.VOICE -> R.string.gesture_action_voice
        GestureAction.FOCUS -> R.string.gesture_action_focus
        GestureAction.PLAN -> R.string.gesture_action_plan
        GestureAction.TOOLS -> R.string.gesture_action_tools
        GestureAction.OPEN_APP -> R.string.gesture_action_open_app
    },
)
