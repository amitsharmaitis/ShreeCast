package com.shreecast.app.domain.repository

import android.net.Uri
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.MediaItem

interface MediaRepository {
    suspend fun resolveMediaFromUri(uri: Uri): AppResult<MediaItem>
    suspend fun resolveMultipleMedia(uris: List<Uri>): List<AppResult<MediaItem>>
    suspend fun queryDeviceVideos(): AppResult<List<MediaItem>>
    fun validateCompatibility(media: MediaItem, device: CastDevice): AppResult<MediaItem>
}
