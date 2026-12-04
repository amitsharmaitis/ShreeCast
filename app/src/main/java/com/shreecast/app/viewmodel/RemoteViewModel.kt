package com.shreecast.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.SmartRemoteController
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.PlaybackState
import com.shreecast.app.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class RemoteInputMode {
    DPAD,
    TOUCHPAD,
    NUMPAD
}

class RemoteViewModel(
    deviceRepository: DeviceRepository,
    private val castManager: CastManager,
    private val remoteController: SmartRemoteController = SmartRemoteController(deviceRepository, castManager)
) : ViewModel() {

    val connectedDevice: StateFlow<CastDevice?> = deviceRepository.connectedDevice
    val playbackState: StateFlow<PlaybackState> = castManager.playbackState
    val activeSession = castManager.activeSession

    private val _inputMode = MutableStateFlow(RemoteInputMode.DPAD)
    val inputMode: StateFlow<RemoteInputMode> = _inputMode.asStateFlow()

    val isLgPaired: StateFlow<Boolean> = remoteController.isSmartRemotePaired
    val isPairing: StateFlow<Boolean> = remoteController.isPairing
    val pairedBrand: StateFlow<String?> = remoteController.pairedBrand

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    fun setInputMode(mode: RemoteInputMode) {
        _inputMode.value = mode
    }

    fun pairLgWebOsTv() {
        viewModelScope.launch {
            if (connectedDevice.value != null) {
                showFeedback("Check your TV screen to accept remote pairing...")
            }
            when (val res = remoteController.pairSmartTv()) {
                is AppResult.Success -> showFeedback(res.data)
                is AppResult.Error -> showFeedback(res.message)
            }
        }
    }

    fun togglePower() {
        launchFeedbackCommand { remoteController.togglePower() }
    }

    fun sendDpadDirection(direction: String) {
        launchFeedbackCommand { remoteController.sendDpadDirection(direction) }
    }

    fun sendOkOrPlayPause() {
        launchFeedbackCommand { remoteController.sendOkOrPlayPause() }
    }

    fun togglePlayPause() {
        launchFeedbackCommand { remoteController.togglePlayPause() }
    }

    fun seekRelative(deltaMs: Long) {
        val current = playbackState.value
        val target = (current.positionMs + deltaMs).coerceIn(0L, current.durationMs.coerceAtLeast(0L))
        viewModelScope.launch {
            when (val res = castManager.seekTo(target)) {
                is AppResult.Success -> showFeedback(if (deltaMs >= 0) "Seek +10s" else "Seek -10s")
                is AppResult.Error -> showFeedback(res.message)
            }
        }
    }

    fun stepVolume(delta: Int) {
        launchFeedbackCommand { remoteController.stepVolume(delta) }
    }

    fun stepChannel(delta: Int) {
        launchFeedbackCommand { remoteController.stepChannel(delta) }
    }

    fun toggleMute() {
        launchFeedbackCommand { remoteController.toggleMute() }
    }

    fun sendFunctionKey(action: String) {
        launchFeedbackCommand { remoteController.sendFunctionKey(action) }
    }

    fun sendNumpadKey(key: String) {
        launchFeedbackCommand { remoteController.sendNumpadKey(key) }
    }

    fun sendKeyboardText(text: String) {
        if (text.isBlank()) return
        launchFeedbackCommand { remoteController.sendKeyboardText(text) }
    }

    fun stopPlayback() {
        viewModelScope.launch {
            castManager.stopCasting()
            showFeedback("Casting stopped")
        }
    }

    fun showFeedback(reason: String) {
        _feedbackMessage.value = reason
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    private fun launchFeedbackCommand(block: suspend () -> AppResult<String>) {
        viewModelScope.launch {
            when (val res = block()) {
                is AppResult.Success -> showFeedback(res.data)
                is AppResult.Error -> {
                    if (res.message != "Ignored duplicate tap") {
                        showFeedback(res.message)
                    }
                }
            }
        }
    }

    class Factory(
        private val deviceRepository: DeviceRepository,
        private val castManager: CastManager,
        private val remoteController: SmartRemoteController
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RemoteViewModel(deviceRepository, castManager, remoteController) as T
        }
    }
}
