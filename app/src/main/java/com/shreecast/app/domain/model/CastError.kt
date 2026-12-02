package com.shreecast.app.domain.model

sealed class CastError(
    val title: String,
    val message: String,
    val primaryActionLabel: String,
    val secondaryActionLabel: String? = null
) {
    data object NoTvFound : CastError(
        title = "No TV Found",
        message = "Make sure your TV is switched on and connected to the same WiFi network.",
        primaryActionLabel = "Rescan",
        secondaryActionLabel = "WiFi Troubleshooting"
    )

    data class ConnectionLost(val deviceName: String) : CastError(
        title = "Connection Lost",
        message = "Your connection to $deviceName was interrupted.",
        primaryActionLabel = "Try Again",
        secondaryActionLabel = "Choose Another Device"
    )

    data class UnsupportedTv(val deviceName: String) : CastError(
        title = "Unsupported Device",
        message = "$deviceName does not expose the required DLNA AVTransport playback services.",
        primaryActionLabel = "Choose Another Device",
        secondaryActionLabel = "Compatibility Guide"
    )

    data class UnsupportedMedia(val fileName: String) : CastError(
        title = "Unsupported Media",
        message = "This TV may not support the format or codec used by $fileName.",
        primaryActionLabel = "Pick Another File",
        secondaryActionLabel = "Back to Home"
    )

    data object WifiDisconnected : CastError(
        title = "WiFi Disconnected",
        message = "Connect your phone to the same WiFi network as your TV.",
        primaryActionLabel = "Retry Connection",
        secondaryActionLabel = "Open WiFi Settings"
    )

    data object MediaServerError : CastError(
        title = "Unable to Share Media",
        message = "ShreeCast could not make this file available to your TV over the local network.",
        primaryActionLabel = "Try Again",
        secondaryActionLabel = "Back to Home"
    )

    data class PlaybackFailed(val detail: String? = null) : CastError(
        title = "Playback Failed",
        message = detail ?: "The TV could not start playing this media.",
        primaryActionLabel = "Retry Playback",
        secondaryActionLabel = "Choose Another Device"
    )
}
