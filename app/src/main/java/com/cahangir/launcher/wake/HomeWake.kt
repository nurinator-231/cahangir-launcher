package com.cahangir.launcher.wake

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Hey Cahangir" on the home screen ([WakeMode.HOME_SCREEN]): listens only while the launcher's bare home screen is
 * in front ([WakeBus.homeInFront]) and stops the moment you open an app, a launcher page or a panel, or the screen
 * turns off.
 *
 * It runs inside the launcher while it is in front, which Android allows without a foreground service, so there is no
 * notification; Android still shows its green microphone dot while it listens. A wake opens the voice panel, which
 * takes the home screen out of front, so listening stops by itself and starts again when you are back home.
 *
 * Owned by [com.cahangir.launcher.MainActivity]: [attach] once, [close] in onDestroy.
 */
class HomeWake(context: Context, private val scope: CoroutineScope) {
    private val store = WakeStore(context)
    private val listener = WakeListener(context) { WakeBus.woke() }
    private var pending: Job? = null
    private var job: Job? = null

    fun attach() {
        job = scope.launch {
            WakeBus.homeInFront.collect { inFront ->
                pending?.cancel()
                if (!inFront) {
                    if (listener.isListening) listener.stop()
                    return@collect
                }
                // A short wait: the voice panel or the setup page may still be letting go of the microphone, and a
                // quick swipe through home should not open it at all.
                pending = launch {
                    delay(START_DELAY_MS)
                    if (store.mode == WakeMode.HOME_SCREEN) listener.start()
                }
            }
        }
    }

    fun close() {
        job?.cancel()
        pending?.cancel()
        listener.close()
    }

    private companion object {
        const val START_DELAY_MS = 700L
    }
}
