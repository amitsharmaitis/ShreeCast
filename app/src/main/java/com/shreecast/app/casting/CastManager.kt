package com.shreecast.app.casting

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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Coordinates the end-to-end casting lifecycle:
 * 1. Stops any previous active session cleanly.
 * 2. Validates device + media.
 * 3. Starts LocalMediaHttpServer bound to LAN WiFi IP.
 * 4. Sends SetAVTransportURI + Play via DlnaController.
 * 5. Polls renderer transport & position state until stopped or connection drops.
 */
class CastManager(
    private val dlnaController: DlnaController,
    private val httpServer: LocalMediaHttpServer,
    private val dataStoreManager: DataStoreManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    private var pollingJob: Job? = null

    private val _activeSession = MutableStateFlow<CastSession?>(null)
    val activeSession: StateFlow<CastSession?> = _activeSession.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _castError = MutableStateFlow<CastError?>(null)
    val castError: StateFlow<CastError?> = _castError.asStateFlow()

    suspend fun startCasting(
        device: CastDevice,
        mediaItems: List<MediaItem>,
        startIndex: Int = 0
    ): AppResult<CastSession> = sessionMutex.withLock {
        stopInternal(sendRemoteStop = _activeSession.value != null, finalResult = CastSessionResult.STOPPED)
        _castError.value = null

        val targetMedia = mediaItems.getOrNull(startIndex)
            ?: return@withLock AppResult.Error("No media selected", errorCode = "EMPTY_MEDIA")

        if (!device.capabilities.isDlnaCompatible) {
            val err = CastError.UnsupportedTv(device.friendlyName)
            _castError.value = err
            return@withLock AppResult.Error(err.message, errorCode = "UNSUPPORTED_TV")
        }

        // Start LAN HTTP server for the selected media
        val urlResult = httpServer.startForMedia(targetMedia)
        if (urlResult is AppResult.Error) {
            _castError.value = CastError.MediaServerError
            return@withLock urlResult
        }
        val mediaUrl = (urlResult as AppResult.Success).data

        // Step 5: SetAVTransportURI
        val setUriResult = dlnaController.setAvTransportUri(device.udn, mediaUrl, targetMedia)
        if (setUriResult is AppResult.Error) {
            httpServer.stop()
            val mappedError = if (setUriResult.errorCode == "SET_URI_FAILED") {
                CastError.UnsupportedMedia(targetMedia.displayName)
            } else {
                CastError.PlaybackFailed(setUriResult.message)
            }
            _castError.value = mappedError
            return@withLock setUriResult
        }

        // Step 7: Play
        val playResult = dlnaController.play(device.udn)
        if (playResult is AppResult.Error) {
            httpServer.stop()
            val mappedError = CastError.PlaybackFailed(playResult.message)
            _castError.value = mappedError
            return@withLock playResult
        }

        // Observe actual initial renderer state
        val observedState = when (val stateRes = dlnaController.getTransportState(device.udn)) {
            is AppResult.Success -> stateRes.data
            is AppResult.Error -> TransportState.TRANSITIONING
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
            startedAtMs = now
        )
        _activeSession.value = session
        _playbackState.value = PlaybackState(
            transportState = observedState,
            positionMs = 0L,
            durationMs = targetMedia.durationMs,
            volumePercent = initialVolume,
            isMuted = initialMute,
            canSeek = targetMedia.mediaType == MediaType.VIDEO && device.capabilities.supportsSeek,
            canControlVolume = device.capabilities.supportsVolumeControl && initialVolume != null,
            activeMediaIndex = startIndex,
            totalPlaylistCount = mediaItems.size
        )

        // Persist real casting history entry only after AVTransport Play succeeded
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
        AppLogger.i("CastManager", "Casting started on ${device.friendlyName}")
        AppResult.Success(session)
    }

    suspend fun togglePlayPause(): AppResult<Unit> {
        val session = _activeSession.value ?: return AppResult.Error("No active session")
        val currentState = _playbackState.value.transportState
        return if (currentState == TransportState.PLAYING) {
            val res = dlnaController.pause(session.device.udn)
            if (res is AppResult.Success) {
                _playbackState.value = _playbackState.value.copy(transportState = TransportState.PAUSED)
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

    suspend fun selectPlaylistIndex(index: Int): AppResult<CastSession> {
        val current = _activeSession.value ?: return AppResult.Error("No active session")
        if (index !in current.mediaItems.indices) {
            return AppResult.Error("Index out of bounds")
        }
        return startCasting(current.device, current.mediaItems, index)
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

    private suspend fun stopInternal(
        sendRemoteStop: Boolean,
        finalResult: CastSessionResult?
    ) {
        pollingJob?.cancel()
        pollingJob = null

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

        // Always perform local cleanup regardless of TV reachability
        httpServer.stop()
        _activeSession.value = null
        _playbackState.value = PlaybackState()
    }

    private fun startStatePolling(device: CastDevice) {
        pollingJob?.cancel()
        pollingJob = scope.launch {
            var consecutiveFailures = 0
            while (isActive && _activeSession.value != null) {
                delay(1_500L)
                if (!httpServer.isActive()) {
                    _castError.value = CastError.MediaServerError
                    stopInternal(sendRemoteStop = false, finalResult = CastSessionResult.FAILED)
                    break
                }

                val transportRes = dlnaController.getTransportState(device.udn)
                val posRes = dlnaController.getPositionInfo(device.udn)

                if (transportRes is AppResult.Success) {
                    consecutiveFailures = 0
                    val pos = (posRes as? AppResult.Success)?.data
                    _playbackState.value = _playbackState.value.copy(
                        transportState = transportRes.data,
                        positionMs = pos?.positionMs ?: _playbackState.value.positionMs,
                        durationMs = pos?.durationMs?.takeIf { it > 0L } ?: _playbackState.value.durationMs
                    )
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
