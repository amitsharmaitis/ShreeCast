package com.shreecast.app.domain.model

data class CastSession(
    val sessionId: String,
    val device: CastDevice,
    val mediaItems: List<MediaItem>,
    val currentIndex: Int = 0,
    val mediaUrl: String,
    val startedAtMs: Long = System.currentTimeMillis(),
    val isSlideshowActive: Boolean = false
) {
    val currentMedia: MediaItem?
        get() = mediaItems.getOrNull(currentIndex)
}
