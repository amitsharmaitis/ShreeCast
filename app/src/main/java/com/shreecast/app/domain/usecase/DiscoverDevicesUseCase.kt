package com.shreecast.app.domain.usecase

import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.repository.DeviceRepository

class DiscoverDevicesUseCase(private val deviceRepository: DeviceRepository) {
    suspend operator fun invoke(timeoutMs: Long = 10_000L): AppResult<List<CastDevice>> {
        return deviceRepository.startDiscovery(timeoutMs)
    }

    fun cancel() {
        deviceRepository.stopDiscovery()
    }
}
