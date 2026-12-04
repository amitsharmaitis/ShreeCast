package com.shreecast.app.domain.model

enum class DeviceConnectionStatus {
    DISCOVERED,
    CONNECTING,
    CONNECTED,
    UNSUPPORTED,
    UNREACHABLE
}

data class DeviceCapabilities(
    val hasAvTransport: Boolean = false,
    val hasRenderingControl: Boolean = false,
    val hasConnectionManager: Boolean = false,
    val supportedMimeTypes: Set<String> = emptySet(),
    val supportsSeek: Boolean = true,
    val supportsVolumeControl: Boolean = false,
    val supportsMute: Boolean = false,
    val supportsPowerControl: Boolean = false,
    val supportsChannelControl: Boolean = false,
    val supportsDpadNavigation: Boolean = false
) {
    val isDlnaCompatible: Boolean
        get() = hasAvTransport
}

data class CastDevice(
    val udn: String,
    val friendlyName: String,
    val manufacturer: String? = null,
    val modelName: String? = null,
    val ipAddress: String,
    val controlPort: Int? = null,
    val avTransportControlUrl: String? = null,
    val renderingControlUrl: String? = null,
    val connectionManagerUrl: String? = null,
    val capabilities: DeviceCapabilities = DeviceCapabilities(),
    val lastSeenTimestampMs: Long = System.currentTimeMillis(),
    val connectionStatus: DeviceConnectionStatus = DeviceConnectionStatus.DISCOVERED
) {
    val displaySubtitle: String
        get() {
            val details = listOfNotNull(manufacturer, modelName)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" · ")
            val hasRealIp = ipAddress.isNotBlank() && !ipAddress.equals("Unknown IP", ignoreCase = true)
            return when {
                details.isNotBlank() && hasRealIp -> "$details · $ipAddress"
                details.isNotBlank() -> details
                else -> ipAddress
            }
        }
}
