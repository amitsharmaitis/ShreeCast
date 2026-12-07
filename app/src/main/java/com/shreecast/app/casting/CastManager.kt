package com.shreecast.app.casting

import android.net.Uri
import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.domain.model.CastSession
import com.shreecast.app.domain.model.CastSessionResult
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.PlaybackState
import com.shreecast.app.domain.model.TransportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Coordinates the end-to-end casting lifecycle:
 * 1. Stops any previous active session cleanly.
 * 2. Validates device + media.
 * 3. Starts LocalMediaHttpServer bound to LAN WiFi IP (or sends remote HTTP/HTTPS URL directly).
 * 4. Sends SetAVTransportURI + Play via DlnaController; if a video format is rejected by the TV,
 *    falls back automatically to Media3 H.264/AAC MP4 transcoding before retrying.
 * 5. Restores saved resume position on video start & saves playback progress continuously.
 * 6. Polls renderer transport & position state until stopped or connection drops.
 */
class CastManager(
    private val dlnaController: DlnaController,
    private val httpServer: LocalMediaHttpServer,
    private val dataStoreManager: DataStoreManager,
    private val videoTranscoder: VideoTranscoder? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    private var pollingJob: Job? = null
    private var slideshowJob: Job? = null

    @Volatile
    private var usesLocalHttpServer: Boolean = true

    private val _activeSession = MutableStateFlow<CastSession?>(null)
    val activeSession: StateFlow<CastSession?> = _activeSession.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _castError = MutableStateFlow<CastError?>(null)
    val castError: StateFlow<CastError?> = _castError.asStateFlow()

    val transcodeState: StateFlow<TranscodeState> =
        videoTranscoder?.state ?: MutableStateFlow(TranscodeState.Idle)

    suspend fun startCasting(
        device: CastDevice,
        mediaItems: List<MediaItem>,
        startIndex: Int = 0,
        isSlideshow: Boolean = false
    ): AppResult<CastSession> = sessionMutex.withLock {
        startCastingInternal(
            device = device,
            mediaItems = mediaItems,
            startIndex = startIndex,
            isSlideshow = isSlideshow
        )
    }

    suspend fun startCastingRemoteUrl(
        device: CastDevice,
        remoteUrl: String,
        displayName: String,
        mimeType: String,
        mediaType: MediaType,
        relayBytesFallback: ByteArray? = null
    ): AppResult<CastSession> = sessionMutex.withLock {
        stopInternal(sendRemoteStop = _activeSession.value != null, finalResult = CastSessionResult.STOPPED)
        _castError.value = null

        if (!device.capabilities.isDlnaCompatible) {
            val err = CastError.UnsupportedTv(device.friendlyName)
            _castError.value = err
            return@withLock AppResult.Error(err.message, errorCode = "UNSUPPORTED_TV")
        }

        val item = MediaItem(
            id = UUID.randomUUID().toString(),
            uri = Uri.parse(remoteUrl),
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = relayBytesFallback?.size?.toLong() ?: 0L,
            mediaType = mediaType,
            extension = remoteUrl.substringAfterLast('.', "").substringBefore('?').take(6)
        )

        var streamUrl = remoteUrl
        usesLocalHttpServer = false

        var setUriResult = dlnaController.setAvTransportUri(device.udn, streamUrl, item)
        if (setUriResult is AppResult.Error && relayBytesFallback != null) {
            val ext = when (mimeType.lowercase()) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "jpg"
            }
            val relayRes = httpServer.startForBytes(relayBytesFallback, mimeType, ext)
            if (relayRes is AppResult.Success) {
                streamUrl = relayRes.data
                usesLocalHttpServer = true
                setUriResult = dlnaController.setAvTransportUri(device.udn, streamUrl, item)
            }
        }

        if (setUriResult is AppResult.Error) {
            if (usesLocalHttpServer) httpServer.stop()
            val mappedError = if (setUriResult.errorCode == "SET_URI_FAILED") {
                CastError.UnsupportedMedia(item.displayName)
            } else {
                CastError.PlaybackFailed(setUriResult.message)
            }
            _castError.value = mappedError
            return@withLock setUriResult
        }

        val playResult = dlnaController.play(device.udn)
        if (playResult is AppResult.Error) {
            if (usesLocalHttpServer) httpServer.stop()
            _castError.value = CastError.PlaybackFailed(playResult.message)
            return@withLock playResult
        }

        finalizeSessionStart(
            device = device,
            mediaItems = listOf(item),
            startIndex = 0,
            mediaUrl = streamUrl,
            targetMedia = item,
            isSlideshowActive = false
        )
    }

    private suspend fun startCastingInternal(
        device: CastDevice,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        isSlideshow: Boolean
    ): AppResult<CastSession> {
        stopInternal(sendRemoteStop = _activeSession.value != null, finalResult = CastSessionResult.STOPPED)
        _castError.value = null

        val targetMedia = mediaItems.getOrNull(startIndex)
            ?: return AppResult.Error("No media selected", errorCode = "EMPTY_MEDIA")

        if (!device.capabilities.isDlnaCompatible) {
            val err = CastError.UnsupportedTv(device.friendlyName)
            _castError.value = err
            return AppResult.Error(err.message, errorCode = "UNSUPPORTED_TV")
        }

        usesLocalHttpServer = true
        val urlResult = httpServer.startForMedia(targetMedia)
        if (urlResult is AppResult.Error) {
            _castError.value = CastError.MediaServerError
            return urlResult
        }
        var mediaUrl = (urlResult as AppResult.Success).data
        var activeTarget = targetMedia

        var setUriResult = dlnaController.setAvTransportUri(device.udn, mediaUrl, activeTarget)
        var playResult: AppResult<Unit> = if (setUriResult is AppResult.Success) {
            dlnaController.play(device.udn)
        } else {
            AppResult.Error(setUriResult.let { (it as AppResult.Error).message }, errorCode = (setUriResult as AppResult.Error).errorCode)
        }

        // Automatic fallback conversion to H.264/AAC MP4 if the TV rejects MKV/AVI/WMV/FLV/WebM/3GP/MPEG/TS
        val shouldTryTranscodeFallback = targetMedia.mediaType == MediaType.VIDEO &&
            videoTranscoder != null &&
            targetMedia.mimeType.lowercase() != "video/mp4" &&
            (setUriResult is AppResult.Error || playResult is AppResult.Error)

        if (shouldTryTranscodeFallback) {
            httpServer.stop()
            AppLogger.i("CastManager", "TV rejected native ${targetMedia.mimeType}; starting Media3 MP4 transcode fallback")
            when (val transcodeRes = videoTranscoder!!.transcodeToCompatibleMp4(targetMedia.uri, targetMedia.displayName)) {
                is AppResult.Success -> {
                    val mp4File = transcodeRes.data
                    val compatMedia = targetMedia.copy(
                        mimeType = "video/mp4",
                        sizeBytes = mp4File.length(),
                        extension = "mp4"
                    )
                    val compatUrlRes = httpServer.startForFile(mp4File, "video/mp4", "mp4")
                    if (compatUrlRes is AppResult.Success) {
                        mediaUrl = compatUrlRes.data
                        activeTarget = compatMedia
                        setUriResult = dlnaController.setAvTransportUri(device.udn, mediaUrl, compatMedia)
                        playResult = if (setUriResult is AppResult.Success) {
                            dlnaController.play(device.udn)
                        } else {
                            setUriResult
                        }
                    } else if (compatUrlRes is AppResult.Error) {
                        _castError.value = CastError.MediaServerError
                        return compatUrlRes
                    }
                }
                is AppResult.Error -> {
                    _castError.value = CastError.UnsupportedMedia("${targetMedia.displayName}: ${transcodeRes.message}")
                    return transcodeRes
                }
            }
        }

        if (setUriResult is AppResult.Error) {
            httpServer.stop()
            val mappedError = if (setUriResult.errorCode == "SET_URI_FAILED") {
                CastError.UnsupportedMedia(targetMedia.displayName)
            } else {
                CastError.PlaybackFailed(setUriResult.message)
            }
            _castError.value = mappedError
            return setUriResult
        }

        if (playResult is AppResult.Error) {
            httpServer.stop()
            _castError.value = CastError.PlaybackFailed(playResult.message)
            return playResult
        }

        // Keep original URI/size for bookmark continuity even when streamed from a transcoded file
        val updatedItems = mediaItems.toMutableList().apply {
            this[startIndex] = targetMedia
        }

        val activeSlideshow = isSlideshow &&
            updatedItems.size > 1 &&
            targetMedia.mediaType == MediaType.PHOTO

        // Best-effort restore saved playback resume position for videos
        var restoredPosMs = 0L
        if (targetMedia.mediaType == MediaType.VIDEO && device.capabilities.supportsSeek) {
            val savedPos = runCatching {
                dataStoreManager.getPlaybackPositionMs(
                    uriString = targetMedia.uri.toString(),
                    displayName = targetMedia.displayName,
                    sizeBytes = targetMedia.sizeBytes
                )
            }.getOrDefault(0L)
            if (savedPos > 4_000L && (targetMedia.durationMs <= 0L || savedPos < targetMedia.durationMs - 8_000L)) {
                delay(350L)
                if (dlnaController.seek(device.udn, savedPos) is AppResult.Success) {
                    restoredPosMs = savedPos
                }
            }
        }

        return finalizeSessionStart(
            device = device,
            mediaItems = updatedItems,
            startIndex = startIndex,
            mediaUrl = mediaUrl,
            targetMedia = activeTarget.copy(uri = targetMedia.uri, sizeBytes = targetMedia.sizeBytes),
            isSlideshowActive = activeSlideshow,
            initialPositionMs = restoredPosMs
        )
    }

    private suspend fun finalizeSessionStart(
        device: CastDevice,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        mediaUrl: String,
        targetMedia: MediaItem,
        isSlideshowActive: Boolean,
        initialPositionMs: Long = 0L
    ): AppResult<CastSession> {
        val observedState = when (val stateRes = dlnaController.getTransportState(device.udn)) {
            is AppResult.Success -> stateRes.data
            is AppResult.Error -> TransportState.PLAYING
        }

        val initialVolume: Int? = if (device.capabilities.supportsVolumeControl) {
            when (val volRes = dlnaController.getVolume(device.udn)) {
                is AppResult.Success -> volRes.data
                is AppResult.Error -> null
            }
        } else null

        val initialMute = if (device.capabilities.supportsMute) {
            when (val muteRes = dlnaController.getMute(device.udn)) {
                is AppResult.Success -> muteRes.data
                is AppResult.Error -> false
            }
        } else false

        val sessionId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val session = CastSession(
            sessionId = sessionId,
            device = device,
            mediaItems = mediaItems,
            currentIndex = startIndex,
            mediaUrl = mediaUrl,
            startedAtMs = now,
            isSlideshowActive = isSlideshowActive
        )
        _activeSession.value = session
        _playbackState.value = PlaybackState(
            transportState = if (isSlideshowActive) TransportState.PLAYING else observedState,
            positionMs = initialPositionMs,
            durationMs = targetMedia.durationMs,
            volumePercent = initialVolume,
            isMuted = initialMute,
            canSeek = targetMedia.mediaType == MediaType.VIDEO && device.capabilities.supportsSeek,
            canControlVolume = device.capabilities.supportsVolumeControl && initialVolume != null,
            activeMediaIndex = startIndex,
            totalPlaylistCount = mediaItems.size
        )

        dataStoreManager.recordCastingSession(
            CastingHistoryEntry(
                id = sessionId,
                mediaDisplayName = targetMedia.displayName,
                mediaType = targetMedia.mediaType,
                connectedTvName = device.friendlyName,
                startedAtMs = now,
                sessionResult = CastSessionResult.ACTIVE
            )
        )

        startStatePolling(device)
        if (isSlideshowActive) {
            startSlideshowLoop()
        }
        AppLogger.i("CastManager", "Casting started on ${device.friendlyName}")
        return AppResult.Success(session)
    }

    suspend fun togglePlayPause(): AppResult<Unit> {
        val session = _activeSession.value ?: return AppResult.Error("No active session")
        val currentState = _playbackState.value.transportState
        if (session.isSlideshowActive) {
            val nextState = if (currentState == TransportState.PAUSED) {
                TransportState.PLAYING
            } else {
                TransportState.PAUSED
            }
            _playbackState.value = _playbackState.value.copy(transportState = nextState)
            return AppResult.Success(Unit)
        }

        return if (currentState == TransportState.PLAYING) {
            val res = dlnaController.pause(session.device.udn)
            if (res is AppResult.Success) {
                _playbackState.value = _playbackState.value.copy(transportState = TransportState.PAUSED)
                persistCurrentPositionIfVideo()
            }
            res
        } else {
            val res = dlnaController.play(session.device.udn)
            if (res is AppResult.Success) {
                _playbackState.value = _playbackState.value.copy(transportState = TransportState.PLAYING)
            }
            res
        }
    }

    suspend fun seekTo(positionMs: Long): AppResult<Unit> {
        val session = _activeSession.value ?: return AppResult.Error("No active session")
        val clamped = positionMs.coerceAtLeast(0L)
        val res = dlnaController.seek(session.device.udn, clamped)
        if (res is AppResult.Success) {
            _playbackState.value = _playbackState.value.copy(positionMs = clamped)
            persistCurrentPositionIfVideo()
        }
        return res
    }

    suspend fun setVolume(volumePercent: Int): AppResult<Unit> {
        val session = _activeSession.value ?: return AppResult.Error("No active session")
        if (!session.device.capabilities.supportsVolumeControl) {
            return AppResult.Error("Volume control unsupported by this renderer")
        }
        val clamped = volumePercent.coerceIn(0, 100)
        val res = dlnaController.setVolume(session.device.udn, clamped)
        if (res is AppResult.Success) {
            _playbackState.value = _playbackState.value.copy(volumePercent = clamped)
        }
        return res
    }

    suspend fun toggleMute(): AppResult<Unit> {
        val session = _activeSession.value ?: return AppResult.Error("No active session")
        if (!session.device.capabilities.supportsMute) {
            return AppResult.Error("Mute unsupported by this renderer")
        }
        val nextMute = !_playbackState.value.isMuted
        val res = dlnaController.setMute(session.device.udn, nextMute)
        if (res is AppResult.Success) {
            _playbackState.value = _playbackState.value.copy(isMuted = nextMute)
        }
        return res
    }

    suspend fun stepDeviceVolume(device: CastDevice, delta: Int): AppResult<Int> {
        if (!device.capabilities.supportsVolumeControl) {
            return AppResult.Error("Volume control unsupported by ${device.friendlyName}")
        }
        val current = _playbackState.value.volumePercent ?: when (val volRes = dlnaController.getVolume(device.udn)) {
            is AppResult.Success -> volRes.data
            is AppResult.Error -> return volRes
        }
        val next = (current + delta).coerceIn(0, 100)
        val res = dlnaController.setVolume(device.udn, next)
        return when (res) {
            is AppResult.Success -> {
                _playbackState.value = _playbackState.value.copy(
                    volumePercent = next,
                    canControlVolume = true
                )
                AppResult.Success(next)
            }
            is AppResult.Error -> res
        }
    }

    suspend fun toggleDeviceMute(device: CastDevice): AppResult<Boolean> {
        if (!device.capabilities.supportsMute) {
            return AppResult.Error("Mute unsupported by ${device.friendlyName}")
        }
        val currentMute = when (val muteRes = dlnaController.getMute(device.udn)) {
            is AppResult.Success -> muteRes.data
            is AppResult.Error -> _playbackState.value.isMuted
        }
        val nextMute = !currentMute
        val res = dlnaController.setMute(device.udn, nextMute)
        return when (res) {
            is AppResult.Success -> {
                _playbackState.value = _playbackState.value.copy(isMuted = nextMute)
                AppResult.Success(nextMute)
            }
            is AppResult.Error -> res
        }
    }

    suspend fun selectPlaylistIndex(index: Int): AppResult<CastSession> {
        val current = _activeSession.value ?: return AppResult.Error("No active session")
        if (index !in current.mediaItems.indices) {
            return AppResult.Error("Index out of bounds")
        }
        return startCasting(
            device = current.device,
            mediaItems = current.mediaItems,
            startIndex = index,
            isSlideshow = current.isSlideshowActive
        )
    }

    suspend fun nextMedia(): AppResult<CastSession> {
        val current = _activeSession.value ?: return AppResult.Error("No active session")
        if (current.mediaItems.size <= 1) {
            return AppResult.Error("No next media item")
        }
        val targetIndex = if (current.isSlideshowActive) {
            (current.currentIndex + 1) % current.mediaItems.size
        } else {
            val next = current.currentIndex + 1
            if (next > current.mediaItems.lastIndex) {
                return AppResult.Error("Already at last media item")
            }
            next
        }
        return selectPlaylistIndex(targetIndex)
    }

    suspend fun previousMedia(): AppResult<CastSession> {
        val current = _activeSession.value ?: return AppResult.Error("No active session")
        if (current.mediaItems.size <= 1) {
            return AppResult.Error("No previous media item")
        }
        val targetIndex = if (current.isSlideshowActive) {
            (current.currentIndex - 1 + current.mediaItems.size) % current.mediaItems.size
        } else {
            val prev = current.currentIndex - 1
            if (prev < 0) {
                return AppResult.Error("Already at first media item")
            }
            prev
        }
        return selectPlaylistIndex(targetIndex)
    }

    suspend fun stopCasting(recordHistoryStop: Boolean = true) = sessionMutex.withLock {
        stopInternal(
            sendRemoteStop = true,
            finalResult = if (recordHistoryStop) CastSessionResult.STOPPED else null
        )
    }

    fun clearError() {
        _castError.value = null
    }

    private suspend fun persistCurrentPositionIfVideo() {
        val media = _activeSession.value?.currentMedia ?: return
        if (media.mediaType != MediaType.VIDEO) return
        val pb = _playbackState.value
        runCatching {
            dataStoreManager.savePlaybackPosition(
                uriString = media.uri.toString(),
                displayName = media.displayName,
                sizeBytes = media.sizeBytes,
                positionMs = pb.positionMs,
                durationMs = maxOf(pb.durationMs, media.durationMs)
            )
        }
    }

    private suspend fun stopInternal(
        sendRemoteStop: Boolean,
        finalResult: CastSessionResult?
    ) {
        slideshowJob?.cancel()
        slideshowJob = null
        pollingJob?.cancel()
        pollingJob = null
        videoTranscoder?.cancelActive()

        persistCurrentPositionIfVideo()

        val current = _activeSession.value
        if (sendRemoteStop && current != null) {
            try {
                dlnaController.stop(current.device.udn)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.w("CastManager", "Remote stop failed; cleaning up locally", e)
            }
        }

        if (current != null && finalResult != null) {
            runCatching {
                dataStoreManager.updateCastingSessionResult(current.sessionId, finalResult)
            }
        }

        httpServer.stop()
        videoTranscoder?.cleanupCache()
        usesLocalHttpServer = true
        _activeSession.value = null
        _playbackState.value = PlaybackState()
    }

    private fun startSlideshowLoop() {
        slideshowJob?.cancel()
        slideshowJob = scope.launch {
            while (isActive) {
                val intervalSec = runCatching {
                    dataStoreManager.settingsFlow.first().slideshowIntervalSeconds
                }.getOrDefault(5).coerceIn(3, 30)

                delay(intervalSec * 1_000L)

                val session = _activeSession.value ?: break
                if (!session.isSlideshowActive || session.mediaItems.size <= 1) break
                if (_playbackState.value.transportState == TransportState.PAUSED) continue

                val nextIdx = (session.currentIndex + 1) % session.mediaItems.size
                scope.launch {
                    selectPlaylistIndex(nextIdx)
                }
                break
            }
        }
    }

    private fun startStatePolling(device: CastDevice) {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            var consecutiveFailures = 0
            var tick = 0
            while (isActive && _activeSession.value != null) {
                delay(1_500L)
                tick++
                if (usesLocalHttpServer && !httpServer.isActive()) {
                    _castError.value = CastError.MediaServerError
                    stopInternal(sendRemoteStop = false, finalResult = CastSessionResult.FAILED)
                    break
                }

                val transportRes = dlnaController.getTransportState(device.udn)
                val posRes = dlnaController.getPositionInfo(device.udn)

                if (transportRes is AppResult.Success) {
                    consecutiveFailures = 0
                    val pos = (posRes as? AppResult.Success)?.data
                    val active = _activeSession.value
                    val nextTransport = if (active?.isSlideshowActive == true &&
                        _playbackState.value.transportState == TransportState.PAUSED
                    ) {
                        TransportState.PAUSED
                    } else {
                        transportRes.data
                    }
                    _playbackState.value = _playbackState.value.copy(
                        transportState = nextTransport,
                        positionMs = pos?.positionMs ?: _playbackState.value.positionMs,
                        durationMs = pos?.durationMs?.takeIf { it > 0L } ?: _playbackState.value.durationMs
                    )
                    if (tick % 4 == 0) {
                        persistCurrentPositionIfVideo()
                    }
                } else {
                    consecutiveFailures++
                    if (consecutiveFailures >= 3) {
                        AppLogger.w("CastManager", "Lost contact with ${device.friendlyName}")
                        _castError.value = CastError.ConnectionLost(device.friendlyName)
                        stopInternal(sendRemoteStop = false, finalResult = CastSessionResult.INTERRUPTED)
                        break
                    }
                }
            }
        }
    }
}
