package com.cahangir.launcher.wake

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the listening service is doing, for the setup page. */
enum class WakeState { OFF, LISTENING, PAUSED, NO_MICROPHONE }

/**
 * In-process signals between [WakeService] and the launcher UI.
 * The UI says when the microphone must be left alone (the voice panel or the setup page is open on screen), and the
 * service says when it heard the wake phrase.
 */
object WakeBus {
    private val _wakes = MutableSharedFlow<Long>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val wakes: SharedFlow<Long> = _wakes.asSharedFlow()

    private val _state = MutableStateFlow(WakeState.OFF)
    val state: StateFlow<WakeState> = _state.asStateFlow()

    /** True while the launcher is on screen AND a panel that uses the microphone (voice, chat, voice setup) is open. */
    private val _holdMic = MutableStateFlow(false)
    val holdMic: StateFlow<Boolean> = _holdMic.asStateFlow()

    private var launcherVisible = false
    private var panelUsesMic = false

    fun launcherVisible(visible: Boolean) { launcherVisible = visible; update() }
    fun panelUsesMic(open: Boolean) { panelUsesMic = open; update() }
    private fun update() { _holdMic.value = launcherVisible && panelUsesMic }

    val isLauncherVisible: Boolean get() = launcherVisible

    internal fun woke() { _wakes.tryEmit(System.currentTimeMillis()) }
    internal fun state(s: WakeState) { _state.value = s }
}
