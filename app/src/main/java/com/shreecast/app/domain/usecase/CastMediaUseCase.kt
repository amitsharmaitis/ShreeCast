package com.shreecast.app.domain.usecase

import com.shreecast.app.casting.CastManager
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastSession
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.repository.MediaRepository

class CastMediaUseCase(
    private val castManager: CastManager,
    private val mediaRepository: MediaRepository
) {
    suspend operator fun invoke(
        device: CastDevice,
        mediaItems: List<MediaItem>,
        startIndex: Int = 0,
        isSlideshow: Boolean = false
    ): AppResult<CastSession> {
        val target = mediaItems.getOrNull(startIndex)
            ?: return AppResult.Error("No media file selected.", errorCode = "EMPTY_SELECTION")

        val validation = mediaRepository.validateCompatibility(target, device)
        if (validation is AppResult.Error) {
            return validation
        }
        return castManager.startCasting(
            device = device,
            mediaItems = mediaItems,
            startIndex = startIndex,
            isSlideshow = isSlideshow
        )
    }
}
