package com.shreecast.app.domain.usecase

import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.repository.DeviceRepository

class ConnectDeviceUseCase(private val deviceRepository: DeviceRepository) {
    suspend operator fun invoke(device: CastDevice): AppResult<CastDevice> {
        if (!device.capabilities.isDlnaCompatible) {
            return AppResult.Error(
                message = "${device.friendlyName} does not expose DLNA AVTransport services.",
                errorCode = "UNSUPPORTED_TV"
            )
        }
        return deviceRepository.connectToDevice(device)
    }
}
