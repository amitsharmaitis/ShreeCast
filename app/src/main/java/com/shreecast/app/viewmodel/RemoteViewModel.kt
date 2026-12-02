package com.shreecast.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.casting.CastManager
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.PlaybackState
import com.shreecast.app.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RemoteViewModel(
    private val deviceRepository: DeviceRepository,
    private val castManager: CastManager
) : ViewModel() {

    val connectedDevice: StateFlow<CastDevice?> = deviceRepository.connectedDevice
    val playbackState: StateFlow<PlaybackState> = castManager.playbackState
    val activeSession = castManager.activeSession

    private val _unsupportedNotice = MutableStateFlow<String?>(null)
    val unsupportedNotice: StateFlow<String?> = _unsupportedNotice.asStateFlow()

    fun togglePlayPause() {
        viewModelScope.launch { castManager.togglePlayPause() }
    }

    fun seekRelative(deltaMs: Long) {
        val current = playbackState.value
        val target = (current.positionMs + deltaMs).coerceIn(0L, current.durationMs.coerceAtLeast(0L))
        viewModelScope.launch { castManager.seekTo(target) }
    }

    fun stepVolume(delta: Int) {
        val dev = connectedDevice.value
        val currentVol = playbackState.value.volumePercent
        if (dev == null || !dev.capabilities.supportsVolumeControl || currentVol == null) {
            showUnsupported("Volume control requires DLNA RenderingControl, which this TV did not expose.")
            return
        }
        val next = (currentVol + delta).coerceIn(0, 100)
        viewModelScope.launch { castManager.setVolume(next) }
    }

    fun toggleMute() {
        val dev = connectedDevice.value
        if (dev == null || !dev.capabilities.supportsMute) {
            showUnsupported("Mute requires DLNA RenderingControl, which this TV did not expose.")
            return
        }
        viewModelScope.launch { castManager.toggleMute() }
    }

    fun stopPlayback() {
        viewModelScope.launch { castManager.stopCasting() }
    }

    fun showUnsupported(reason: String) {
        _unsupportedNotice.value = reason
    }

    fun clearUnsupportedNotice() {
        _unsupportedNotice.value = null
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
