package com.shreecast.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.LgWebOsRemoteClient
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
    private val deviceRepository: DeviceRepository,
    private val castManager: CastManager,
    private val lgWebOsClient: LgWebOsRemoteClient = LgWebOsRemoteClient()
) : ViewModel() {

    val connectedDevice: StateFlow<CastDevice?> = deviceRepository.connectedDevice
    val playbackState: StateFlow<PlaybackState> = castManager.playbackState
    val activeSession = castManager.activeSession

    private val _inputMode = MutableStateFlow(RemoteInputMode.DPAD)
    val inputMode: StateFlow<RemoteInputMode> = _inputMode.asStateFlow()

    private val _isLgPaired = MutableStateFlow(false)
    val isLgPaired: StateFlow<Boolean> = _isLgPaired.asStateFlow()

    private val _isPairing = MutableStateFlow(false)
    val isPairing: StateFlow<Boolean> = _isPairing.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    fun setInputMode(mode: RemoteInputMode) {
        _inputMode.value = mode
    }

    fun pairLgWebOsTv() {
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("Connect a TV first before pairing remote controls.")
            return
        }
        viewModelScope.launch {
            _isPairing.value = true
            showFeedback("Check your TV screen to accept pairing...")
            when (val res = lgWebOsClient.connectAndRegister(dev.ipAddress)) {
                is AppResult.Success -> {
                    _isLgPaired.value = true
                    showFeedback("Smart TV remote paired with ${dev.friendlyName}")
                }
                is AppResult.Error -> {
                    _isLgPaired.value = false
                    showFeedback(res.message)
                }
            }
            _isPairing.value = false
        }
    }

    fun togglePower() {
        executeSmartRemoteOrExplain(
            actionName = "Power",
            ssapUri = "ssap://system/turnOff",
            unsupportedMsg = "TV Power requires LG webOS pairing or proprietary TV remote support; standard DLNA cannot power off TVs."
        )
    }

    fun sendDpadDirection(direction: String) {
        val buttonName = when (direction.uppercase()) {
            "UP" -> "UP"
            "DOWN" -> "DOWN"
            "LEFT" -> "LEFT"
            "RIGHT" -> "RIGHT"
            else -> "ENTER"
        }
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("No TV connected.")
            return
        }
        viewModelScope.launch {
            if (lgWebOsClient.isPaired) {
                when (val res = lgWebOsClient.sendButton(buttonName)) {
                    is AppResult.Success -> showFeedback("Navigate $direction")
                    is AppResult.Error -> showFeedback(res.message)
                }
            } else {
                showFeedback("D-Pad navigation requires Smart TV pairing (standard DLNA only controls media playback).")
            }
        }
    }

    fun sendOkOrPlayPause() {
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("No TV connected.")
            return
        }
        viewModelScope.launch {
            if (lgWebOsClient.isPaired) {
                when (val res = lgWebOsClient.sendButton("ENTER")) {
                    is AppResult.Success -> showFeedback("OK sent")
                    is AppResult.Error -> showFeedback(res.message)
                }
            } else if (activeSession.value != null) {
                castManager.togglePlayPause()
                showFeedback("Toggled media Play/Pause")
            } else {
                showFeedback("OK button requires Smart TV pairing or an active media cast.")
            }
        }
    }

    fun togglePlayPause() {
        viewModelScope.launch {
            if (activeSession.value != null) {
                castManager.togglePlayPause()
            } else if (lgWebOsClient.isPaired) {
                lgWebOsClient.sendCommand("ssap://media.controls/play")
            } else {
                showFeedback("Start casting media to use Play/Pause.")
            }
        }
    }

    fun seekRelative(deltaMs: Long) {
        val current = playbackState.value
        val target = (current.positionMs + deltaMs).coerceIn(0L, current.durationMs.coerceAtLeast(0L))
        viewModelScope.launch { castManager.seekTo(target) }
    }

    fun stepVolume(delta: Int) {
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("No TV connected.")
            return
        }
        viewModelScope.launch {
            if (lgWebOsClient.isPaired) {
                val uri = if (delta >= 0) "ssap://audio/volumeUp" else "ssap://audio/volumeDown"
                when (val res = lgWebOsClient.sendCommand(uri)) {
                    is AppResult.Success -> showFeedback(if (delta >= 0) "Volume +" else "Volume -")
                    is AppResult.Error -> showFeedback(res.message)
                }
                return@launch
            }
            val currentVol = playbackState.value.volumePercent
            if (!dev.capabilities.supportsVolumeControl || currentVol == null) {
                showFeedback("Volume control requires DLNA RenderingControl or Smart TV pairing.")
                return@launch
            }
            val next = (currentVol + delta).coerceIn(0, 100)
            castManager.setVolume(next)
            showFeedback("Volume $next%")
        }
    }

    fun stepChannel(delta: Int) {
        val uri = if (delta >= 0) "ssap://tv/channelUp" else "ssap://tv/channelDown"
        executeSmartRemoteOrExplain(
            actionName = if (delta >= 0) "Channel +" else "Channel -",
            ssapUri = uri,
            unsupportedMsg = "Channel switching requires Smart TV pairing; DLNA renderers do not expose TV tuner controls."
        )
    }

    fun toggleMute() {
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("No TV connected.")
            return
        }
        viewModelScope.launch {
            if (lgWebOsClient.isPaired) {
                val nextMute = !playbackState.value.isMuted
                lgWebOsClient.sendCommand(
                    uri = "ssap://audio/setMute",
                    payload = org.json.JSONObject().put("mute", nextMute)
                )
                showFeedback(if (nextMute) "Muted" else "Unmuted")
                return@launch
            }
            if (!dev.capabilities.supportsMute) {
                showFeedback("Mute requires DLNA RenderingControl, which this TV did not expose.")
                return@launch
            }
            castManager.toggleMute()
        }
    }

    fun sendFunctionKey(action: String) {
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("No TV connected.")
            return
        }
        viewModelScope.launch {
            if (!lgWebOsClient.isPaired) {
                showFeedback("$action requires Smart TV pairing (standard DLNA supports Play/Pause, Seek, Stop, Volume, Mute).")
                return@launch
            }
            val res = when (action) {
                "Back" -> lgWebOsClient.sendButton("BACK")
                "Home" -> lgWebOsClient.sendButton("HOME")
                "TV Menu" -> lgWebOsClient.sendButton("MENU")
                "Input Source" -> lgWebOsClient.sendCommand("ssap://tv/getExternalInputList")
                "Color Options" -> lgWebOsClient.sendButton("RED")
                "Voice Search" -> lgWebOsClient.sendButton("DASH")
                else -> lgWebOsClient.sendButton(action.uppercase())
            }
            when (res) {
                is AppResult.Success -> showFeedback("$action sent")
                is AppResult.Error -> showFeedback(res.message)
            }
        }
    }

    fun sendNumpadKey(key: String) {
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("No TV connected.")
            return
        }
        viewModelScope.launch {
            if (!lgWebOsClient.isPaired) {
                showFeedback("Keypad '$key' requires Smart TV pairing.")
                return@launch
            }
            val mapped = when (key) {
                "-" -> "DASH"
                "List" -> "LIST"
                else -> key
            }
            when (val res = lgWebOsClient.sendButton(mapped)) {
                is AppResult.Success -> showFeedback("Key $key sent")
                is AppResult.Error -> showFeedback(res.message)
            }
        }
    }

    fun sendKeyboardText(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            if (!lgWebOsClient.isPaired) {
                showFeedback("On-screen keyboard input requires Smart TV pairing.")
                return@launch
            }
            when (val res = lgWebOsClient.sendTextInput(text)) {
                is AppResult.Success -> showFeedback("Sent text to TV")
                is AppResult.Error -> showFeedback(res.message)
            }
        }
    }

    fun stopPlayback() {
        viewModelScope.launch { castManager.stopCasting() }
    }

    fun showFeedback(reason: String) {
        _feedbackMessage.value = reason
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    private fun executeSmartRemoteOrExplain(
        actionName: String,
        ssapUri: String,
        unsupportedMsg: String
    ) {
        val dev = connectedDevice.value
        if (dev == null) {
            showFeedback("No TV connected.")
            return
        }
        viewModelScope.launch {
            if (lgWebOsClient.isPaired) {
                when (val res = lgWebOsClient.sendCommand(ssapUri)) {
                    is AppResult.Success -> showFeedback("$actionName sent")
                    is AppResult.Error -> showFeedback(res.message)
                }
            } else {
                showFeedback(unsupportedMsg)
            }
        }
    }

    override fun onCleared() {
        viewModelScope.launch { lgWebOsClient.disconnect() }
        super.onCleared()
    }

    class Factory(
        private val deviceRepository: DeviceRepository,
        private val castManager: CastManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RemoteViewModel(deviceRepository, castManager) as T
        }
    }
}
