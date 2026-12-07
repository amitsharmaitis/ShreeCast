package com.shreecast.app.viewmodel

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.TranscodeState
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.NetworkMonitor
import com.shreecast.app.core.network.NetworkStatus
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.data.repository.MediaSearchMatcher
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.PlaybackBookmark
import com.shreecast.app.domain.model.RecentDevice
import com.shreecast.app.domain.model.UserHistoryReducer
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.domain.repository.MediaRepository
import com.shreecast.app.domain.repository.SavedDeviceSummary
import com.shreecast.app.domain.usecase.CastMediaUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val deviceRepository: DeviceRepository,
    private val mediaRepository: MediaRepository,
    private val castMediaUseCase: CastMediaUseCase,
    private val castManager: CastManager,
    networkMonitor: NetworkMonitor,
    private val dataStoreManager: DataStoreManager? = null
) : ViewModel() {

    val connectedDevice: StateFlow<CastDevice?> = deviceRepository.connectedDevice
    val savedDevice: StateFlow<SavedDeviceSummary?> = deviceRepository.savedDevice
    val recentDevices: StateFlow<List<RecentDevice>> = deviceRepository.recentDevices
    val castingHistory: StateFlow<List<CastingHistoryEntry>> = deviceRepository.castingHistory
    val networkStatus: StateFlow<NetworkStatus> = networkMonitor.networkStatus
    val activeSession = castManager.activeSession
    val transcodeState: StateFlow<TranscodeState> = castManager.transcodeState

    private val _selectedMedia = MutableStateFlow<List<MediaItem>>(emptyList())
    val selectedMedia: StateFlow<List<MediaItem>> = _selectedMedia.asStateFlow()

    private val _deviceVideos = MutableStateFlow<List<MediaItem>>(emptyList())
    private val _pickedVideos = MutableStateFlow<List<MediaItem>>(emptyList())

    private val _videoSearchQuery = MutableStateFlow("")
    val videoSearchQuery: StateFlow<String> = _videoSearchQuery.asStateFlow()

    val allLibraryVideos: StateFlow<List<MediaItem>> = combine(
        _pickedVideos,
        _deviceVideos
    ) { picked, scanned ->
        val seenUris = HashSet<String>()
        buildList {
            for (item in picked) {
                if (seenUris.add(item.uri.toString())) add(item)
            }
            for (item in scanned) {
                if (seenUris.add(item.uri.toString())) add(item)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val filteredVideos: StateFlow<List<MediaItem>> = combine(
        allLibraryVideos,
        _videoSearchQuery
    ) { videos, query ->
        MediaSearchMatcher.search(videos, query)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val playbackBookmarksByKey: StateFlow<Map<String, PlaybackBookmark>> =
        (dataStoreManager?.playbackBookmarksFlow ?: MutableStateFlow(emptyList()))
            .map { list ->
                buildMap {
                    for (b in list) {
                        put(b.mediaKey, b)
                        put(b.uriString, b)
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _activeLocalPlayerMedia = MutableStateFlow<MediaItem?>(null)
    val activeLocalPlayerMedia: StateFlow<MediaItem?> = _activeLocalPlayerMedia.asStateFlow()

    private val _isScanningLibrary = MutableStateFlow(false)
    val isScanningLibrary: StateFlow<Boolean> = _isScanningLibrary.asStateFlow()

    private val _libraryMessage = MutableStateFlow<String?>(null)
    val libraryMessage: StateFlow<String?> = _libraryMessage.asStateFlow()

    private val _isResolvingMedia = MutableStateFlow(false)
    val isResolvingMedia: StateFlow<Boolean> = _isResolvingMedia.asStateFlow()

    private val _isStartingCast = MutableStateFlow(false)
    val isStartingCast: StateFlow<Boolean> = _isStartingCast.asStateFlow()

    private val _homeError = MutableStateFlow<CastError?>(null)
    val homeError: StateFlow<CastError?> = _homeError.asStateFlow()

    private val _pickerMessage = MutableStateFlow<String?>(null)
    val pickerMessage: StateFlow<String?> = _pickerMessage.asStateFlow()

    fun updateVideoSearchQuery(query: String) {
        _videoSearchQuery.value = query
    }

    fun searchVideosByQuery(query: String): List<MediaItem> {
        return MediaSearchMatcher.search(allLibraryVideos.value, query)
    }

    fun refreshDeviceVideoLibrary() {
        viewModelScope.launch {
            _isScanningLibrary.value = true
            _libraryMessage.value = null
            when (val res = mediaRepository.queryDeviceVideos()) {
                is AppResult.Success -> {
                    _deviceVideos.value = res.data
                }
                is AppResult.Error -> {
                    _libraryMessage.value = res.message
                }
            }
            _isScanningLibrary.value = false
        }
    }

    fun onDocumentVideosPicked(
        uris: List<Uri>,
        contentResolver: ContentResolver,
        onCompleted: (List<MediaItem>) -> Unit = {}
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isResolvingMedia.value = true
            _pickerMessage.value = null
            uris.forEach { uri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            val resolved = mediaRepository.resolveMultipleMedia(uris)
            val validItems = resolved.mapNotNull { (it as? AppResult.Success)?.data }
                .filter { it.mediaType == MediaType.VIDEO }
            val firstError = resolved.firstOrNull { it is AppResult.Error } as? AppResult.Error

            _isResolvingMedia.value = false
            if (validItems.isEmpty()) {
                _pickerMessage.value = firstError?.message ?: "Selected file is not a supported video format."
            } else {
                val existing = _pickedVideos.value
                val merged = (validItems + existing).distinctBy { it.uri.toString() }
                _pickedVideos.value = merged
                _selectedMedia.value = validItems
                onCompleted(validItems)
            }
        }
    }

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
                if (expectedType == MediaType.VIDEO) {
                    _pickedVideos.value = (validItems + _pickedVideos.value).distinctBy { it.uri.toString() }
                }
                _selectedMedia.value = validItems
                onReadyToPickPreview()
            }
        }
    }

    fun openLocalVideoPlayer(media: MediaItem, onNavigateToPlayer: () -> Unit) {
        _activeLocalPlayerMedia.value = media
        onNavigateToPlayer()
    }

    fun getBookmarkFor(media: MediaItem): PlaybackBookmark? {
        val map = playbackBookmarksByKey.value
        val key = UserHistoryReducer.buildBookmarkKey(media.uri.toString(), media.displayName, media.sizeBytes)
        return map[key] ?: map[media.uri.toString()]
    }

    suspend fun getSavedPositionMs(media: MediaItem): Long {
        return dataStoreManager?.getPlaybackPositionMs(
            uriString = media.uri.toString(),
            displayName = media.displayName,
            sizeBytes = media.sizeBytes
        ) ?: 0L
    }

    fun saveLocalPlaybackPosition(media: MediaItem, positionMs: Long, durationMs: Long) {
        val mgr = dataStoreManager ?: return
        viewModelScope.launch {
            mgr.savePlaybackPosition(
                uriString = media.uri.toString(),
                displayName = media.displayName,
                sizeBytes = media.sizeBytes,
                positionMs = positionMs,
                durationMs = maxOf(durationMs, media.durationMs)
            )
        }
    }

    fun castVideoItem(
        media: MediaItem,
        onCastStarted: () -> Unit,
        onRequireDeviceConnection: () -> Unit
    ) {
        val device = connectedDevice.value
        if (device == null) {
            onRequireDeviceConnection()
            return
        }
        if (_isStartingCast.value) return

        val list = allLibraryVideos.value.ifEmpty { listOf(media) }
        val startIdx = list.indexOfFirst { it.uri == media.uri }.let { if (it >= 0) it else 0 }
        val items = if (list.any { it.uri == media.uri }) list else listOf(media) + list

        viewModelScope.launch {
            _isStartingCast.value = true
            _homeError.value = null
            when (val res = castMediaUseCase(device, items, startIdx, isSlideshow = false)) {
                is AppResult.Success -> onCastStarted()
                is AppResult.Error -> {
                    _homeError.value = castManager.castError.value
                        ?: CastError.PlaybackFailed(res.message)
                }
            }
            _isStartingCast.value = false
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
        private val networkMonitor: NetworkMonitor,
        private val dataStoreManager: DataStoreManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(
                deviceRepository,
                mediaRepository,
                castMediaUseCase,
                castManager,
                networkMonitor,
                dataStoreManager
            ) as T
        }
    }
}
