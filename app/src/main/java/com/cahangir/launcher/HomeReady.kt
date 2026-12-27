package com.cahangir.launcher

import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver

/**
 * After Android has ended the launcher's process, home is shown when it is whole and not piece by piece: until its
 * settings, apps, icons and day are there (they are read from this phone, a few tens of milliseconds) nothing is drawn and
 * what was on the screen stays. [LIMIT_MS] is the longest it waits, whatever is missing then comes later.
 */
object HomeReady {
    private const val LIMIT_MS = 700L

    @Volatile var done = false

    fun hold(view: View) {
        if (done) return
        val since = SystemClock.uptimeMillis()
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!done && SystemClock.uptimeMillis() - since < LIMIT_MS) return false
                done = true
                (view.viewTreeObserver.takeIf { it.isAlive } ?: return true).removeOnPreDrawListener(this)
                return true
            }
        })
    }
}
