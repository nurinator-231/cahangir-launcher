package com.cahangir.launcher.core.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * "Cahangir home actions": an optional accessibility service the user turns on themselves, only so home gestures
 * can lock the screen, show recent apps or take a screenshot (Android offers these to no other kind of app).
 *
 * It reads nothing: it asks for no window content, ignores every event, and acts only when the launcher calls
 * [perform] after a home gesture. It never blocks or watches apps.
 */
class HomeActionsService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: HomeActionsService? = null

        /** Runs a global action (AccessibilityService.GLOBAL_ACTION_*); false when the service is off. */
        fun perform(action: Int): Boolean = instance?.performGlobalAction(action) ?: false

        /** The service is connected now (turned on in Android's settings and running). */
        val isRunning: Boolean get() = instance != null

        /** Turned on in Android's accessibility settings (it may take a moment to connect). */
        fun isEnabled(context: Context): Boolean {
            if (isRunning) return true
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = ComponentName(context, HomeActionsService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
