package com.shreecast.app.domain.usecase

import com.shreecast.app.casting.CastManager

class StopCastingUseCase(private val castManager: CastManager) {
    suspend operator fun invoke() {
        castManager.stopCasting()
    }
}
