package com.kolla.tweaks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TweaksViewModel(
    private val controller: TweaksController = TweaksController(),
) : ViewModel() {

    data class UiState(
        val status: AodStatus = AodStatus(),
        val loading: Boolean = false,
        val busy: Boolean = false,
        val message: String? = null,
        val messageIsError: Boolean = false,
        val log: String = "",
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun refresh() {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val status = controller.readStatus()
            _state.update { it.copy(status = status, loading = false) }
        }
    }

    fun enableFullAod() {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = "Включаю Fullscreen AOD…", messageIsError = false) }
            val outcome = controller.enableFullAod()
            applyOutcome(outcome)
        }
    }

    fun disableFullAod() {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = "Выключаю Fullscreen AOD…", messageIsError = false) }
            val outcome = controller.disableFullAod()
            applyOutcome(outcome)
        }
    }

    private suspend fun applyOutcome(outcome: ActionOutcome) {
        when (outcome) {
            is ActionOutcome.Success -> {
                _state.update {
                    it.copy(
                        busy = false,
                        message = outcome.message,
                        messageIsError = false,
                        log = outcome.output,
                    )
                }
            }
            is ActionOutcome.Failure -> {
                _state.update {
                    it.copy(
                        busy = false,
                        message = outcome.message,
                        messageIsError = true,
                        log = outcome.output,
                    )
                }
            }
        }
        val status = controller.readStatus()
        _state.update { it.copy(status = status) }
    }
}
