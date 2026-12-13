package com.cahangir.launcher.feature.flight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.cahangir.launcher.AppContainer
import com.cahangir.launcher.core.flight.FlightState
import com.cahangir.launcher.data.flight.FlightRepository
import com.cahangir.launcher.data.flight.FlightRepository.PairResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PairUi(val working: Boolean = false, val result: PairResult? = null)

/**
 * Flight Mode UI state. Navigation (opening/closing Flight Mode) stays in LauncherViewModel; the Copilot
 * connection lives in [FlightRepository]. The repository is created on first use, so a launcher that never
 * opens Flight Mode does no Flight work at all.
 */
class FlightViewModel(private val repoProvider: () -> FlightRepository) : ViewModel() {
    private val repo by lazy(repoProvider)
    val state: StateFlow<FlightState> get() = repo.state

    private val _pair = MutableStateFlow(PairUi())
    val pair: StateFlow<PairUi> = _pair.asStateFlow()

    val savedAddress: String? get() = repo.savedAddress

    /** Flight Mode visible and the launcher resumed. */
    fun start() = repo.start()

    /** Flight Mode hidden or the launcher paused: no polling. */
    fun stop() = repo.stop()

    fun refresh() = repo.refresh()

    fun pair(host: String, port: String, code: String) {
        if (_pair.value.working) return
        _pair.value = PairUi(working = true)
        viewModelScope.launch { _pair.value = PairUi(result = repo.pair(host, port, code)) }
    }

    fun clearPairResult() { _pair.value = PairUi() }

    fun forget() { viewModelScope.launch { repo.forget(); _pair.value = PairUi() } }

    override fun onCleared() = repo.stop()

    companion object {
        fun factory(container: AppContainer) = viewModelFactory { initializer { FlightViewModel { container.flight } } }
    }
}
