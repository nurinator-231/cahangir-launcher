package com.cahangir.launcher.wake

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** What listening is doing, for the setup page. */
enum class WakeState { OFF, LISTENING, PAUSED, NO_MICROPHONE }

/**
 * In-process signals between the listeners ([HomeWake], [WakeService]) and the launcher UI.
 * The UI says whether its bare home screen is in front and when the microphone must be left alone (the voice panel or
 * the setup page is open), and a listener says when it heard the wake phrase.
 */
object WakeBus {
    private val _wakes = MutableSharedFlow<Long>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val wakes: SharedFlow<Long> = _wakes.asSharedFlow()

    private val _state = MutableStateFlow(WakeState.OFF)
    val state: StateFlow<WakeState> = _state.asStateFlow()

    /** True while the launcher is on screen AND a panel that uses the microphone (voice, chat, voice setup) is open. */
    private val _holdMic = MutableStateFlow(false)
    val holdMic: StateFlow<Boolean> = _holdMic.asStateFlow()

    /**
     * True only while the launcher is in front (resumed) and shows its bare home screen: no page, panel, app drawer,
     * Focus screen or editor on top. [HomeWake] listens exactly while this is true.
     */
    private val _homeInFront = MutableStateFlow(false)
    val homeInFront: StateFlow<Boolean> = _homeInFront.asStateFlow()

    private var launcherVisible = false
    private var launcherResumed = false
    private var homeShown = false
    private var panelUsesMic = false

    fun launcherVisible(visible: Boolean) { launcherVisible = visible; update() }
    fun launcherResumed(resumed: Boolean) { launcherResumed = resumed; update() }
    fun homeShown(shown: Boolean) { homeShown = shown; update() }
    fun panelUsesMic(open: Boolean) { panelUsesMic = open; update() }
    private fun update() {
        _holdMic.value = launcherVisible && panelUsesMic
        _homeInFront.value = launcherResumed && homeShown
    }

    val isLauncherVisible: Boolean get() = launcherVisible

    internal fun woke() { _wakes.tryEmit(System.currentTimeMillis()) }
    internal fun state(s: WakeState) { _state.value = s }
}
