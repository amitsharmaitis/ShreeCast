package com.shreecast.app.domain.model

/**
 * Single source of truth for application-wide casting and discovery states.
 * Avoids conflicting Boolean flags.
 */
sealed interface AppUiState {
    data object Disconnected : AppUiState
    data object CheckingPermissions : AppUiState
    data object Scanning : AppUiState
    data class DevicesFound(val devices: List<CastDevice>) : AppUiState
    data object NoDevicesFound : AppUiState
    data class Connecting(val device: CastDevice) : AppUiState
    data class Connected(val device: CastDevice) : AppUiState
    data class MediaSelected(val device: CastDevice, val items: List<MediaItem>) : AppUiState
    data class PreparingMediaServer(val device: CastDevice, val media: MediaItem) : AppUiState
    data class SendingMedia(val device: CastDevice, val media: MediaItem) : AppUiState
    data class Casting(val session: CastSession, val playbackState: PlaybackState) : AppUiState
    data class Paused(val session: CastSession, val playbackState: PlaybackState) : AppUiState
    data class Stopping(val device: CastDevice?) : AppUiState
    data class ConnectionLost(val lastDevice: CastDevice?, val preservedMedia: List<MediaItem>) : AppUiState
    data class Error(val error: CastError, val preservedMedia: List<MediaItem> = emptyList()) : AppUiState

    fun statusLabel(): String = when (this) {
        is Disconnected -> "Not Connected"
        is CheckingPermissions -> "Checking Network"
        is Scanning -> "Scanning"
        is DevicesFound -> "Devices Found"
        is NoDevicesFound -> "Not Connected"
        is Connecting -> "Connecting"
        is Connected, is MediaSelected -> "Connected"
        is PreparingMediaServer, is SendingMedia -> "Preparing Media"
        is Casting -> "Casting"
        is Paused -> "Paused"
        is Stopping -> "Not Connected"
        is ConnectionLost -> "Connection Lost"
        is Error -> "Error"
    }
}
