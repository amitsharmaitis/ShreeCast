package com.shreecast.app.casting

import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.TransportState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.jupnp.model.action.ActionInvocation
import org.jupnp.model.message.UpnpResponse
import org.jupnp.model.meta.RemoteDevice
import org.jupnp.model.meta.RemoteService
import org.jupnp.model.types.ServiceType
import org.jupnp.model.types.UnsignedIntegerFourBytes
import org.jupnp.support.avtransport.callback.GetPositionInfo
import org.jupnp.support.avtransport.callback.GetTransportInfo
import org.jupnp.support.avtransport.callback.Pause
import org.jupnp.support.avtransport.callback.Play
import org.jupnp.support.avtransport.callback.Seek
import org.jupnp.support.avtransport.callback.SetAVTransportURI
import org.jupnp.support.avtransport.callback.Stop
import org.jupnp.support.connectionmanager.callback.GetProtocolInfo
import org.jupnp.support.model.PositionInfo
import org.jupnp.support.model.ProtocolInfos
import org.jupnp.support.model.SeekMode
import org.jupnp.support.model.TransportInfo
import org.jupnp.support.renderingcontrol.callback.GetMute
import org.jupnp.support.renderingcontrol.callback.GetVolume
import org.jupnp.support.renderingcontrol.callback.SetMute
import org.jupnp.support.renderingcontrol.callback.SetVolume
import java.util.Locale

data class RendererPositionSnapshot(
    val positionMs: Long,
    val durationMs: Long
)

class DlnaController(
    private val discoveryService: DeviceDiscoveryService
) {
    companion object {
        private const val COMMAND_TIMEOUT_MS = 8_000L
        private val AV_TRANSPORT_TYPE = ServiceType("schemas-upnp-org", "AVTransport")
        private val RENDERING_CONTROL_TYPE = ServiceType("schemas-upnp-org", "RenderingControl")
        private val CONNECTION_MANAGER_TYPE = ServiceType("schemas-upnp-org", "ConnectionManager")
    }

    suspend fun verifyAvTransportAvailable(udn: String): AppResult<Boolean> {
        val service = getAvTransportService(udn)
            ?: return AppResult.Error("AVTransport service not found on device.", errorCode = "AVTRANSPORT_MISSING")
        val cp = discoveryService.getControlPoint()
            ?: return AppResult.Error("UPnP control point not initialized.", errorCode = "CONTROL_POINT_DOWN")

        val deferred = CompletableDeferred<AppResult<Boolean>>()
        cp.execute(object : GetTransportInfo(service) {
            override fun received(invocation: ActionInvocation<*>?, transportInfo: TransportInfo?) {
                deferred.complete(AppResult.Success(true))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "TV refused AVTransport status check.", errorCode = "DEVICE_UNREACHABLE"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Timed out verifying TV connection.", errorCode = "CONNECTION_TIMEOUT")
    }

    suspend fun setAvTransportUri(udn: String, mediaUrl: String, media: MediaItem): AppResult<Unit> {
        val service = getAvTransportService(udn)
            ?: return AppResult.Error("AVTransport unavailable on TV.", errorCode = "AVTRANSPORT_MISSING")
        val cp = discoveryService.getControlPoint()
            ?: return AppResult.Error("UPnP service unavailable.", errorCode = "CONTROL_POINT_DOWN")

        val didlMetadata = buildDidlLiteMetadata(mediaUrl, media)
        val deferred = CompletableDeferred<AppResult<Unit>>()

        cp.execute(object : SetAVTransportURI(service, mediaUrl, didlMetadata) {
            override fun success(invocation: ActionInvocation<*>?) {
                deferred.complete(AppResult.Success(Unit))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                AppLogger.e("DlnaController", "SetAVTransportURI failed: $defaultMsg")
                deferred.complete(AppResult.Error(defaultMsg ?: "TV rejected media URI.", errorCode = "SET_URI_FAILED"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Timed out sending media URL to TV.", errorCode = "SET_URI_TIMEOUT")
    }

    suspend fun play(udn: String): AppResult<Unit> {
        val service = getAvTransportService(udn) ?: return AppResult.Error("AVTransport missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<Unit>>()

        cp.execute(object : Play(service) {
            override fun success(invocation: ActionInvocation<*>?) {
                deferred.complete(AppResult.Success(Unit))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "Play command failed", errorCode = "PLAY_FAILED"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Play command timed out", errorCode = "PLAY_TIMEOUT")
    }

    suspend fun pause(udn: String): AppResult<Unit> {
        val service = getAvTransportService(udn) ?: return AppResult.Error("AVTransport missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<Unit>>()

        cp.execute(object : Pause(service) {
            override fun success(invocation: ActionInvocation<*>?) {
                deferred.complete(AppResult.Success(Unit))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "Pause command failed", errorCode = "PAUSE_FAILED"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Pause command timed out", errorCode = "PAUSE_TIMEOUT")
    }

    suspend fun stop(udn: String): AppResult<Unit> {
        val service = getAvTransportService(udn) ?: return AppResult.Error("AVTransport missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<Unit>>()

        cp.execute(object : Stop(service) {
            override fun success(invocation: ActionInvocation<*>?) {
                deferred.complete(AppResult.Success(Unit))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "Stop command failed", errorCode = "STOP_FAILED"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Stop command timed out", errorCode = "STOP_TIMEOUT")
    }

    suspend fun seek(udn: String, targetPositionMs: Long): AppResult<Unit> {
        val service = getAvTransportService(udn) ?: return AppResult.Error("AVTransport missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val formattedTime = formatDlnaTime(targetPositionMs)
        val deferred = CompletableDeferred<AppResult<Unit>>()

        cp.execute(object : Seek(service, SeekMode.REL_TIME, formattedTime) {
            override fun success(invocation: ActionInvocation<*>?) {
                deferred.complete(AppResult.Success(Unit))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "Seek not supported", errorCode = "SEEK_FAILED"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Seek command timed out", errorCode = "SEEK_TIMEOUT")
    }

    suspend fun getTransportState(udn: String): AppResult<TransportState> {
        val service = getAvTransportService(udn) ?: return AppResult.Error("AVTransport missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<TransportState>>()

        cp.execute(object : GetTransportInfo(service) {
            override fun received(invocation: ActionInvocation<*>?, transportInfo: TransportInfo?) {
                val mapped = when (transportInfo?.currentTransportState) {
                    org.jupnp.support.model.TransportState.PLAYING -> TransportState.PLAYING
                    org.jupnp.support.model.TransportState.PAUSED_PLAYBACK -> TransportState.PAUSED
                    org.jupnp.support.model.TransportState.STOPPED -> TransportState.STOPPED
                    org.jupnp.support.model.TransportState.TRANSITIONING -> TransportState.TRANSITIONING
                    else -> TransportState.UNKNOWN
                }
                deferred.complete(AppResult.Success(mapped))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "Failed reading transport state"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Transport info timed out")
    }

    suspend fun getPositionInfo(udn: String): AppResult<RendererPositionSnapshot> {
        val service = getAvTransportService(udn) ?: return AppResult.Error("AVTransport missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<RendererPositionSnapshot>>()

        cp.execute(object : GetPositionInfo(service) {
            override fun received(invocation: ActionInvocation<*>?, positionInfo: PositionInfo?) {
                val posMs = (positionInfo?.trackElapsedSeconds ?: 0L) * 1000L
                val durMs = (positionInfo?.trackDurationSeconds ?: 0L) * 1000L
                deferred.complete(AppResult.Success(RendererPositionSnapshot(posMs, durMs)))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "Failed reading position"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("Position query timed out")
    }

    suspend fun getVolume(udn: String): AppResult<Int> {
        val service = getRenderingControlService(udn) ?: return AppResult.Error("RenderingControl missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<Int>>()

        cp.execute(object : GetVolume(UnsignedIntegerFourBytes(0), service) {
            override fun received(actionInvocation: ActionInvocation<*>?, currentVolume: Int) {
                deferred.complete(AppResult.Success(currentVolume.coerceIn(0, 100)))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "GetVolume failed"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("GetVolume timed out")
    }

    suspend fun setVolume(udn: String, volumePercent: Int): AppResult<Unit> {
        val service = getRenderingControlService(udn) ?: return AppResult.Error("RenderingControl missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val clamped = volumePercent.coerceIn(0, 100).toLong()
        val deferred = CompletableDeferred<AppResult<Unit>>()

        cp.execute(object : SetVolume(UnsignedIntegerFourBytes(0), service, clamped) {
            override fun success(invocation: ActionInvocation<*>?) {
                deferred.complete(AppResult.Success(Unit))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "SetVolume failed"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("SetVolume timed out")
    }

    suspend fun setMute(udn: String, mute: Boolean): AppResult<Unit> {
        val service = getRenderingControlService(udn) ?: return AppResult.Error("RenderingControl missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<Unit>>()

        cp.execute(object : SetMute(UnsignedIntegerFourBytes(0), service, mute) {
            override fun success(invocation: ActionInvocation<*>?) {
                deferred.complete(AppResult.Success(Unit))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "SetMute failed"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("SetMute timed out")
    }

    suspend fun getMute(udn: String): AppResult<Boolean> {
        val service = getRenderingControlService(udn) ?: return AppResult.Error("RenderingControl missing")
        val cp = discoveryService.getControlPoint() ?: return AppResult.Error("ControlPoint missing")
        val deferred = CompletableDeferred<AppResult<Boolean>>()

        cp.execute(object : GetMute(UnsignedIntegerFourBytes(0), service) {
            override fun received(actionInvocation: ActionInvocation<*>?, currentMute: Boolean) {
                deferred.complete(AppResult.Success(currentMute))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "GetMute failed"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("GetMute timed out")
    }

    suspend fun getSupportedSinkMimeTypes(udn: String): AppResult<Set<String>> {
        val device: RemoteDevice = discoveryService.getRemoteDevice(udn)
            ?: return AppResult.Error("Device not found")
        val service = device.findService(CONNECTION_MANAGER_TYPE)
            ?: return AppResult.Success(emptySet())
        val cp = discoveryService.getControlPoint()
            ?: return AppResult.Error("ControlPoint missing")

        val deferred = CompletableDeferred<AppResult<Set<String>>>()
        cp.execute(object : GetProtocolInfo(service) {
            override fun received(
                invocation: ActionInvocation<*>?,
                sinkProtocolInfos: ProtocolInfos?,
                sourceProtocolInfos: ProtocolInfos?
            ) {
                val mimes = sinkProtocolInfos
                    ?.mapNotNull { it.contentFormat?.lowercase(Locale.US)?.takeIf { f -> f.contains("/") } }
                    ?.toSet()
                    .orEmpty()
                deferred.complete(AppResult.Success(mimes))
            }

            override fun failure(invocation: ActionInvocation<*>?, operation: UpnpResponse?, defaultMsg: String?) {
                deferred.complete(AppResult.Error(defaultMsg ?: "GetProtocolInfo failed"))
            }
        })

        return withTimeoutOrNull(COMMAND_TIMEOUT_MS) { deferred.await() }
            ?: AppResult.Error("GetProtocolInfo timed out")
    }

    private fun getAvTransportService(udn: String): RemoteService? {
        val device: RemoteDevice = discoveryService.getRemoteDevice(udn) ?: return null
        return device.findService(AV_TRANSPORT_TYPE)
    }

    private fun getRenderingControlService(udn: String): RemoteService? {
        val device: RemoteDevice = discoveryService.getRemoteDevice(udn) ?: return null
        return device.findService(RENDERING_CONTROL_TYPE)
    }

    private fun formatDlnaTime(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    private fun buildDidlLiteMetadata(mediaUrl: String, media: MediaItem): String {
        val upnpClass = when (media.mediaType) {
            MediaType.VIDEO -> "object.item.videoItem.movie"
            MediaType.PHOTO -> "object.item.imageItem.photo"
            MediaType.AUDIO -> "object.item.audioItem.musicTrack"
        }
        val escapedTitle = escapeXml(media.displayName)
        val escapedUrl = escapeXml(mediaUrl)
        val isLiveStream = media.sizeBytes <= 0L
        val durationAttr = if (!isLiveStream && media.durationMs > 0L) {
            " duration=\"${formatDlnaTime(media.durationMs)}\""
        } else {
            ""
        }
        val sizeAttr = if (!isLiveStream) " size=\"${media.sizeBytes}\"" else ""
        val protocolFeatures = if (isLiveStream) {
            "DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        } else {
            "DLNA.ORG_OP=01;DLNA.ORG_CI=0"
        }
        val protocolMime = dlnaProtocolMime(media)

        return """
            <DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/"
                xmlns:dc="http://purl.org/dc/elements/1.1/"
                xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
                <item id="${escapeXml(media.id)}" parentID="0" restricted="1">
                    <dc:title>$escapedTitle</dc:title>
                    <upnp:class>$upnpClass</upnp:class>
                    <res protocolInfo="http-get:*:$protocolMime:$protocolFeatures"$sizeAttr$durationAttr>$escapedUrl</res>
                </item>
            </DIDL-Lite>
        """.trimIndent()
    }

    private fun dlnaProtocolMime(media: MediaItem): String {
        return when (media.mimeType.lowercase(Locale.US)) {
            "video/mkv", "video/matroska", "application/x-matroska" -> "video/x-matroska"
            "video/avi", "video/msvideo", "video/vnd.avi" -> "video/x-msvideo"
            "video/wmv" -> "video/x-ms-wmv"
            "video/flv", "video/x-flash-video" -> "video/x-flv"
            "video/ts", "application/mp2t" -> "video/mp2t"
            "application/vnd.apple.mpegurl", "application/x-mpegurl" -> "application/vnd.apple.mpegurl"
            else -> media.mimeType
        }
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
