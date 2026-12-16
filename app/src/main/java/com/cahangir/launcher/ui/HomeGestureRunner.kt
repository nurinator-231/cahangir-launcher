package com.cahangir.launcher.ui

import android.accessibilityservice.AccessibilityService
import android.content.Context
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.GestureAction
import com.cahangir.launcher.core.config.GestureSetup
import com.cahangir.launcher.core.system.HomeActionsService
import com.cahangir.launcher.core.system.SystemActions

/**
 * Runs what a home gesture is set to do. Actions that need the optional home actions service say so when it is
 * off, rather than failing silently; nothing here asks for a permission by itself.
 */
internal fun runHomeGesture(setup: GestureSetup, context: Context, vm: LauncherViewModel, openApps: () -> Unit) {
    fun service(action: Int) {
        if (!HomeActionsService.perform(action)) vm.say(R.string.gesture_needs_service)
    }
    when (setup.action) {
        GestureAction.NONE -> Unit
        GestureAction.LOCK_SCREEN -> service(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        GestureAction.RECENTS -> service(AccessibilityService.GLOBAL_ACTION_RECENTS)
        GestureAction.SCREENSHOT -> service(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        GestureAction.NOTIFICATIONS ->
            if (!SystemActions.expandNotifications(context) && !HomeActionsService.perform(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) {
                vm.say(R.string.gesture_not_available)
            }
        GestureAction.QUICK_SETTINGS ->
            if (!HomeActionsService.perform(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS) && !SystemActions.expandQuickSettings(context)) {
                vm.say(R.string.gesture_not_available)
            }
        GestureAction.ALL_APPS -> openApps()
        GestureAction.SEARCH -> { vm.requestSearch(); openApps() }
        GestureAction.ASSISTANT -> vm.openAssistant()
        GestureAction.VOICE -> vm.openVoice()
        GestureAction.FOCUS -> vm.navigate(Screen.Focus)
        GestureAction.PLAN -> vm.openPlan()
        GestureAction.TOOLS -> vm.openTools()
        GestureAction.OPEN_APP -> setup.app?.let(vm::launchKey) ?: vm.say(R.string.gesture_app_missing)
    }
}
