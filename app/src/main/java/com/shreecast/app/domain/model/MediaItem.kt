package com.shreecast.app.domain.model

import android.net.Uri

enum class MediaType {
    VIDEO,
    PHOTO,
    AUDIO
}

data class MediaItem(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val mediaType: MediaType,
    val durationMs: Long = 0L,
    val width: Int? = null,
    val height: Int? = null,
    val extension: String = ""
) {
    val resolutionLabel: String?
        get() = if (width != null && height != null && width > 0 && height > 0) {
            "${width}×${height}"
        } else null
}
