package com.cahangir.launcher.feature.pin

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.LauncherApps
import android.os.Bundle
import com.cahangir.launcher.R

/**
 * An app asks the home screen to keep one of its shortcuts (WhatsApp: a chat or group → ⋮ → Add shortcut; Chrome:
 * Add to home screen). Cahangir keeps it after the user says yes here, and it then shows in that app's long-press menu
 * and in "Swipe up opens…", so a swipe on the icon can open exactly that chat or group.
 */
class ConfirmPinActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = runCatching { getSystemService(LauncherApps::class.java).getPinItemRequest(intent) }.getOrNull()
        val info = request?.shortcutInfo
        if (request == null || request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || info == null || !request.isValid) {
            finish()
            return
        }
        val label = (info.shortLabel ?: info.longLabel ?: "").toString()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.pin_title, label))
            .setMessage(R.string.pin_message)
            .setPositiveButton(R.string.pin_add) { _, _ -> runCatching { if (request.isValid) request.accept() }; finish() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }
}
