package com.shreecast.app.domain.model

enum class TransportState {
    IDLE,
    TRANSITIONING,
    PLAYING,
    PAUSED,
    STOPPED,
    UNKNOWN
}

data class PlaybackState(
    val transportState: TransportState = TransportState.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volumePercent: Int? = null,
    val isMuted: Boolean = false,
    val canSeek: Boolean = true,
    val canControlVolume: Boolean = false,
    val activeMediaIndex: Int = 0,
    val totalPlaylistCount: Int = 1
)
