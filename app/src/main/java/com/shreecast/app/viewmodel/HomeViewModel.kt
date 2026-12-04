package com.shreecast.app.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.casting.CastManager
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.NetworkMonitor
import com.shreecast.app.core.network.NetworkStatus
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.RecentDevice
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.domain.repository.MediaRepository
import com.shreecast.app.domain.repository.SavedDeviceSummary
import com.shreecast.app.domain.usecase.CastMediaUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HomeViewModel(
    private val deviceRepository: DeviceRepository,
    private val mediaRepository: MediaRepository,
    private val castMediaUseCase: CastMediaUseCase,
    private val castManager: CastManager,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    val connectedDevice: StateFlow<CastDevice?> = deviceRepository.connectedDevice
    val savedDevice: StateFlow<SavedDeviceSummary?> = deviceRepository.savedDevice
    val recentDevices: StateFlow<List<RecentDevice>> = deviceRepository.recentDevices
    val castingHistory: StateFlow<List<CastingHistoryEntry>> = deviceRepository.castingHistory
    val networkStatus: StateFlow<NetworkStatus> = networkMonitor.networkStatus
    val activeSession = castManager.activeSession

    private val _selectedMedia = MutableStateFlow<List<MediaItem>>(emptyList())
    val selectedMedia: StateFlow<List<MediaItem>> = _selectedMedia.asStateFlow()

    private val _isResolvingMedia = MutableStateFlow(false)
    val isResolvingMedia: StateFlow<Boolean> = _isResolvingMedia.asStateFlow()

    private val _isStartingCast = MutableStateFlow(false)
    val isStartingCast: StateFlow<Boolean> = _isStartingCast.asStateFlow()

    private val _homeError = MutableStateFlow<CastError?>(null)
    val homeError: StateFlow<CastError?> = _homeError.asStateFlow()

    private val _pickerMessage = MutableStateFlow<String?>(null)
    val pickerMessage: StateFlow<String?> = _pickerMessage.asStateFlow()

    fun onMediaUrisPicked(uris: List<Uri>, expectedType: MediaType, onReadyToPickPreview: () -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isResolvingMedia.value = true
            _pickerMessage.value = null
            val resolved = mediaRepository.resolveMultipleMedia(uris)
            val validItems = resolved.mapNotNull { (it as? AppResult.Success)?.data }
                .filter { it.mediaType == expectedType }
            val firstError = resolved.firstOrNull { it is AppResult.Error } as? AppResult.Error

            _isResolvingMedia.value = false
            if (validItems.isEmpty()) {
                _pickerMessage.value = firstError?.message ?: "No compatible media files selected."
            } else {
                _selectedMedia.value = validItems
                onReadyToPickPreview()
            }
        }
    }

    fun castSelectedMedia(
        startIndex: Int = 0,
        isSlideshow: Boolean = false,
        onCastStarted: () -> Unit,
        onRequireDeviceConnection: () -> Unit
    ) {
        val device = connectedDevice.value
        if (device == null) {
            onRequireDeviceConnection()
            return
        }
        val items = _selectedMedia.value
        if (items.isEmpty() || _isStartingCast.value) return

        viewModelScope.launch {
            _isStartingCast.value = true
            _homeError.value = null
            when (val res = castMediaUseCase(device, items, startIndex, isSlideshow = isSlideshow)) {
                is AppResult.Success -> onCastStarted()
                is AppResult.Error -> {
                    _homeError.value = castManager.castError.value
                        ?: CastError.PlaybackFailed(res.message)
                }
            }
            _isStartingCast.value = false
        }
    }

    fun castRemoteUrl(
        remoteUrl: String,
        displayName: String,
        mimeType: String,
        mediaType: MediaType,
        relayBytesFallback: ByteArray? = null,
        onCastStarted: () -> Unit,
        onRequireDeviceConnection: () -> Unit
    ) {
        val device = connectedDevice.value
        if (device == null) {
            onRequireDeviceConnection()
            return
        }
        if (_isStartingCast.value) return

        viewModelScope.launch {
            _isStartingCast.value = true
            _homeError.value = null
            when (
                val res = castManager.startCastingRemoteUrl(
                    device = device,
                    remoteUrl = remoteUrl,
                    displayName = displayName,
                    mimeType = mimeType,
                    mediaType = mediaType,
                    relayBytesFallback = relayBytesFallback
                )
            ) {
                is AppResult.Success -> onCastStarted()
                is AppResult.Error -> {
                    _homeError.value = castManager.castError.value
                        ?: CastError.PlaybackFailed(res.message)
                }
            }
            _isStartingCast.value = false
        }
    }

    fun disconnectTv() {
        viewModelScope.launch {
            castManager.stopCasting()
            deviceRepository.disconnectDevice()
        }
    }

    fun clearSelectedMedia() {
        _selectedMedia.value = emptyList()
        _pickerMessage.value = null
        _homeError.value = null
    }

    fun clearError() {
        _homeError.value = null
        _pickerMessage.value = null
    }

    class Factory(
        private val deviceRepository: DeviceRepository,
        private val mediaRepository: MediaRepository,
        private val castMediaUseCase: CastMediaUseCase,
        private val castManager: CastManager,
        private val networkMonitor: NetworkMonitor
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(
                deviceRepository,
                mediaRepository,
                castMediaUseCase,
                castManager,
                networkMonitor
            ) as T
        }
    }
}
