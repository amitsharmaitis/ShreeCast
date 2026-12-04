package com.shreecast.app.casting

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.DeviceCapabilities
import com.shreecast.app.domain.model.DeviceConnectionStatus
import com.shreecast.app.domain.model.QrScanResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jupnp.android.AndroidUpnpService
import org.jupnp.model.message.header.RootDeviceHeader
import org.jupnp.model.message.header.STAllHeader
import org.jupnp.model.message.header.UDADeviceTypeHeader
import org.jupnp.model.message.header.UDAServiceTypeHeader
import org.jupnp.model.meta.RemoteDevice
import org.jupnp.model.meta.RemoteDeviceIdentity
import org.jupnp.model.types.ServiceType
import org.jupnp.model.types.UDADeviceType
import org.jupnp.model.types.UDAServiceType
import org.jupnp.model.types.UDN
import org.jupnp.protocol.RetrieveRemoteDescriptors
import org.jupnp.registry.DefaultRegistryListener
import org.jupnp.registry.Registry
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure deduplication helper kept separate for deterministic unit testing.
 */
object DeviceDeduplicator {
    fun mergeDevice(existing: List<CastDevice>, incoming: CastDevice): List<CastDevice> {
        val byUdn = LinkedHashMap<String, CastDevice>()
        for (item in existing) {
            byUdn[item.udn] = item
        }
        val previous = byUdn[incoming.udn]
        val mergedIncoming = if (previous != null && previous.connectionStatus == DeviceConnectionStatus.CONNECTED) {
            incoming.copy(connectionStatus = DeviceConnectionStatus.CONNECTED)
        } else {
            incoming
        }
        byUdn[incoming.udn] = mergedIncoming

        // Collapse multi-NIC or multi-UDN UPnP advertisements representing the same physical device
        val byPhysical = LinkedHashMap<String, CastDevice>()
        for (candidate in byUdn.values) {
            val key = physicalKey(candidate)
            val current = byPhysical[key]
            if (current == null) {
                byPhysical[key] = candidate
            } else {
                byPhysical[key] = pickBetterDevice(current, candidate)
            }
        }
        return byPhysical.values.sortedBy { it.friendlyName.lowercase() }
    }

    fun removeDevice(existing: List<CastDevice>, udn: String): List<CastDevice> {
        return existing.filterNot { it.udn == udn }
    }

    private fun physicalKey(device: CastDevice): String {
        val normName = device.friendlyName.trim().lowercase()
        val normMfg = device.manufacturer.orEmpty().trim().lowercase()
        return if (normMfg.isNotBlank()) {
            "$normName|$normMfg"
        } else {
            "$normName|${device.ipAddress.trim().lowercase()}"
        }
    }

    private fun pickBetterDevice(first: CastDevice, second: CastDevice): CastDevice {
        if (first.connectionStatus == DeviceConnectionStatus.CONNECTED) return first
        if (second.connectionStatus == DeviceConnectionStatus.CONNECTED) return second
        val firstScore = capabilityScore(first)
        val secondScore = capabilityScore(second)
        return if (secondScore > firstScore) second else first
    }

    private fun capabilityScore(device: CastDevice): Int {
        var score = 0
        if (device.capabilities.hasAvTransport) score += 100
        if (device.capabilities.hasRenderingControl) score += 20
        if (device.capabilities.hasConnectionManager) score += 10
        if (device.ipAddress.startsWith("192.168.") ||
            device.ipAddress.startsWith("10.") ||
            device.ipAddress.startsWith("172.")
        ) {
            score += 5
        }
        return score
    }
}

class DeviceDiscoveryService(
    private val context: Context,
    private val multicastLockManager: MulticastLockManager
) {
    companion object {
        private val AV_TRANSPORT_TYPE = ServiceType("schemas-upnp-org", "AVTransport")
        private val RENDERING_CONTROL_TYPE = ServiceType("schemas-upnp-org", "RenderingControl")
        private val CONNECTION_MANAGER_TYPE = ServiceType("schemas-upnp-org", "ConnectionManager")
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private val remoteDeviceMap = ConcurrentHashMap<String, RemoteDevice>()

    @Volatile
    private var upnpService: AndroidUpnpService? = null

    @Volatile
    private var isBound = false

    @Volatile
    private var pendingSearch = false

    private var searchBurstJob: Job? = null

    private val registryListener = object : DefaultRegistryListener() {
        override fun remoteDeviceAdded(registry: Registry, device: RemoteDevice) {
            if (!isMediaRenderer(device)) return
            val udn = device.identity?.udn?.identifierString ?: return
            remoteDeviceMap[udn] = device
            val mapped = mapRemoteDevice(device)
            _devices.value = DeviceDeduplicator.mergeDevice(_devices.value, mapped)
            AppLogger.d("Discovery", "Added MediaRenderer: ${mapped.friendlyName} (${mapped.ipAddress})")
        }

        override fun remoteDeviceUpdated(registry: Registry, device: RemoteDevice) {
            if (!isMediaRenderer(device)) return
            val udn = device.identity?.udn?.identifierString ?: return
            remoteDeviceMap[udn] = device
            val mapped = mapRemoteDevice(device)
            _devices.value = DeviceDeduplicator.mergeDevice(_devices.value, mapped)
        }

        override fun remoteDeviceRemoved(registry: Registry, device: RemoteDevice) {
            val udn = device.identity?.udn?.identifierString ?: return
            remoteDeviceMap.remove(udn)
            _devices.value = DeviceDeduplicator.removeDevice(_devices.value, udn)
            AppLogger.d("Discovery", "Removed MediaRenderer UDN=$udn")
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            val shreeBinder = service as? ShreeCastUpnpService.ShreeCastBinder
            val binder = shreeBinder ?: (service as? AndroidUpnpService) ?: return
            upnpService = binder

            val attachAndSearch: (AndroidUpnpService) -> Unit = { ready ->
                val registry = ready.registry
                if (registry == null) {
                    AppLogger.w("Discovery", "AndroidUpnpService registry is null after startup")
                } else {
                    registry.removeListener(registryListener)
                    registry.addListener(registryListener)
                    // Populate already-cached renderers immediately
                    registry.remoteDevices
                        .filter(::isMediaRenderer)
                        .forEach { dev ->
                            dev.identity?.udn?.identifierString?.let { udn ->
                                remoteDeviceMap[udn] = dev
                                _devices.value = DeviceDeduplicator.mergeDevice(_devices.value, mapRemoteDevice(dev))
                            }
                        }
                    if (pendingSearch) {
                        executeSearchBurst(ready)
                    }
                }
            }

            if (shreeBinder != null) {
                shreeBinder.whenReady(attachAndSearch)
            } else {
                attachAndSearch(binder)
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            upnpService = null
        }
    }

    fun bind() {
        if (isBound) return
        val intent = Intent(context, ShreeCastUpnpService::class.java)
        isBound = context.applicationContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun triggerSearch() {
        multicastLockManager.acquire()
        pendingSearch = true
        if (!isBound) {
            bind()
        }
        val binder = upnpService
        if (binder is ShreeCastUpnpService.ShreeCastBinder) {
            binder.ensureRouterEnabled {
                if (binder.controlPoint != null) {
                    executeSearchBurst(binder)
                }
            }
        } else if (binder?.controlPoint != null) {
            executeSearchBurst(binder)
        }
    }

    private fun executeSearchBurst(service: AndroidUpnpService) {
        searchBurstJob?.cancel()
        searchBurstJob = ioScope.launch {
            sendDiscoveryProbes(service)
            delay(1_200L)
            if (pendingSearch) {
                sendDiscoveryProbes(service)
            }
            delay(1_800L)
            if (pendingSearch) {
                sendDiscoveryProbes(service)
            }
        }
    }

    private fun sendDiscoveryProbes(service: AndroidUpnpService) {
        val cp = service.controlPoint ?: return
        try {
            // Probe MediaRenderer + AVTransport specifically (fast response on LG webOS / Samsung TVs)
            cp.search(UDADeviceTypeHeader(UDADeviceType("MediaRenderer")), 3)
            cp.search(UDAServiceTypeHeader(UDAServiceType("AVTransport")), 3)
            cp.search(RootDeviceHeader(), 3)
            cp.search(STAllHeader(), 3)
        } catch (e: Exception) {
            AppLogger.w("Discovery", "SSDP search invocation failed", e)
        }
    }

    fun stopSearch() {
        pendingSearch = false
        searchBurstJob?.cancel()
        searchBurstJob = null
        multicastLockManager.release()
    }

    fun clearDiscoveredDevices() {
        remoteDeviceMap.clear()
        _devices.value = emptyList()
    }

    fun unbind() {
        stopSearch()
        multicastLockManager.forceRelease()
        try {
            upnpService?.registry?.removeListener(registryListener)
        } catch (_: Exception) {
        }
        if (isBound) {
            try {
                context.applicationContext.unbindService(serviceConnection)
            } catch (_: IllegalArgumentException) {
            }
            isBound = false
        }
        upnpService = null
    }

    fun getControlPoint() = upnpService?.controlPoint

    fun getRemoteDevice(udn: String): RemoteDevice? = remoteDeviceMap[udn]

    suspend fun pairDirectTv(pairing: QrScanResult.TvPairing): AppResult<CastDevice> {
        multicastLockManager.acquire()
        bind()

        val readyService = ensureServiceReady()
            ?: return AppResult.Error(
                message = "UPnP discovery service is still starting. Please try scanning again.",
                errorCode = "UPNP_NOT_READY"
            )

        findMatchingDiscoveredDevice(pairing)?.let { existing ->
            return AppResult.Success(existing)
        }

        val resolvedEndpoint = withContext(Dispatchers.IO) {
            val directDesc = pairing.descriptorUrl?.takeIf { it.isNotBlank() }
            if (directDesc != null) {
                SsdpLocationResult(locationUrl = directDesc, usnUdn = pairing.udn)
            } else {
                queryUnicastSsdpLocation(pairing.ipAddress)
            }
        }

        if (resolvedEndpoint != null) {
            withContext(Dispatchers.IO) {
                try {
                    val rawUdn = pairing.udn?.takeIf { it.isNotBlank() }
                        ?: resolvedEndpoint.usnUdn?.takeIf { it.isNotBlank() }
                        ?: "uuid:${
                            UUID.nameUUIDFromBytes(
                                "shreecast-qr-${pairing.ipAddress}-${resolvedEndpoint.locationUrl}"
                                    .toByteArray(StandardCharsets.UTF_8)
                            )
                        }"
                    val normalizedUdn = if (rawUdn.startsWith("uuid:", ignoreCase = true)) {
                        UDN.valueOf(rawUdn)
                    } else {
                        UDN(rawUdn)
                    }
                    val identity = RemoteDeviceIdentity(
                        normalizedUdn,
                        1800,
                        URL(resolvedEndpoint.locationUrl),
                        null,
                        null
                    )
                    val stubDevice = RemoteDevice(identity)
                    RetrieveRemoteDescriptors(readyService.get(), stubDevice).run()
                } catch (e: Exception) {
                    AppLogger.w(
                        "Discovery",
                        "Direct descriptor hydration failed for ${resolvedEndpoint.locationUrl}",
                        e
                    )
                }
            }
            findMatchingDiscoveredDevice(pairing)?.let { hydrated ->
                return AppResult.Success(hydrated)
            }
        }

        // Fall back to standard multicast SSDP burst in case TV only answers 239.255.255.250
        pendingSearch = true
        sendDiscoveryProbes(readyService)
        delay(2_500L)
        pendingSearch = false

        findMatchingDiscoveredDevice(pairing)?.let { discovered ->
            return AppResult.Success(discovered)
        }

        val label = pairing.friendlyName?.let { "$it (${pairing.ipAddress})" } ?: pairing.ipAddress
        return AppResult.Error(
            message = "No DLNA MediaRenderer TV responded at $label. Make sure the TV is turned on and connected to the same WiFi network.",
            errorCode = "PAIR_TV_NOT_REACHABLE"
        )
    }

    private suspend fun ensureServiceReady(): AndroidUpnpService? {
        val current = upnpService
        if (current?.registry != null && current.controlPoint != null) {
            if (current is ShreeCastUpnpService.ShreeCastBinder) {
                val readyDeferred = CompletableDeferred<Unit>()
                current.ensureRouterEnabled { readyDeferred.complete(Unit) }
                withTimeoutOrNull(3_000L) { readyDeferred.await() }
            }
            return current
        }

        val deferred = CompletableDeferred<AndroidUpnpService?>()
        val deadline = System.currentTimeMillis() + 4_000L
        while (System.currentTimeMillis() < deadline) {
            val svc = upnpService
            if (svc is ShreeCastUpnpService.ShreeCastBinder) {
                svc.whenReady { ready ->
                    if (!deferred.isCompleted) deferred.complete(ready)
                }
                break
            } else if (svc?.registry != null && svc.controlPoint != null) {
                deferred.complete(svc)
                break
            }
            delay(150L)
        }
        return withTimeoutOrNull(4_000L) { deferred.await() } ?: upnpService
    }

    private fun findMatchingDiscoveredDevice(pairing: QrScanResult.TvPairing): CastDevice? {
        val currentDevices = _devices.value
        if (!pairing.udn.isNullOrBlank()) {
            currentDevices.firstOrNull { it.udn.equals(pairing.udn, ignoreCase = true) }
                ?.let { return it }
        }
        return currentDevices.firstOrNull { it.ipAddress == pairing.ipAddress }
    }

    private data class SsdpLocationResult(
        val locationUrl: String,
        val usnUdn: String?
    )

    private fun queryUnicastSsdpLocation(ipAddress: String): SsdpLocationResult? {
        val searchTargets = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "upnp:rootdevice"
        )
        return try {
            val targetAddr = InetAddress.getByName(ipAddress)
            DatagramSocket().use { socket ->
                socket.soTimeout = 1_400
                for (st in searchTargets) {
                    val payload = buildString {
                        append("M-SEARCH * HTTP/1.1\r\n")
                        append("HOST: ").append(ipAddress).append(":1900\r\n")
                        append("MAN: \"ssdp:discover\"\r\n")
                        append("MX: 2\r\n")
                        append("ST: ").append(st).append("\r\n\r\n")
                    }.toByteArray(StandardCharsets.US_ASCII)
                    socket.send(DatagramPacket(payload, payload.size, targetAddr, 1900))

                    val recvBuf = ByteArray(4096)
                    val packet = DatagramPacket(recvBuf, recvBuf.size)
                    try {
                        socket.receive(packet)
                        val responseText = String(
                            packet.data,
                            0,
                            packet.length,
                            StandardCharsets.ISO_8859_1
                        )
                        val location = extractSsdpHeader(responseText, "LOCATION")
                        if (!location.isNullOrBlank()) {
                            val usnRaw = extractSsdpHeader(responseText, "USN")
                            val udnPart = usnRaw?.substringBefore("::")?.trim()
                            return SsdpLocationResult(locationUrl = location, usnUdn = udnPart)
                        }
                    } catch (_: Exception) {
                        // Try next ST target if timed out
                    }
                }
            }
            null
        } catch (e: Exception) {
            AppLogger.w("Discovery", "Unicast SSDP query failed for $ipAddress", e)
            null
        }
    }

    private fun extractSsdpHeader(rawResponse: String, headerName: String): String? {
        for (line in rawResponse.split("\r\n", "\n")) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim()
                if (key.equals(headerName, ignoreCase = true)) {
                    return line.substring(colon + 1).trim()
                }
            }
        }
        return null
    }

    private fun isMediaRenderer(device: RemoteDevice): Boolean {
        val hasAvTransport = device.findService(AV_TRANSPORT_TYPE) != null
        if (!hasAvTransport) return false
        val host = device.identity?.descriptorURL?.host.orEmpty()
        return isValidLanHost(host)
    }

    private fun isValidLanHost(host: String): Boolean {
        if (host.isBlank()) return false
        if (host == "127.0.0.1" || host == "::1" || host.startsWith("169.254.")) return false
        return true
    }

    private fun mapRemoteDevice(device: RemoteDevice): CastDevice {
        val udn = device.identity?.udn?.identifierString.orEmpty()
        val details = device.details
        val descriptorUrl = device.identity?.descriptorURL
        val avTransport = device.findService(AV_TRANSPORT_TYPE)
        val renderingControl = device.findService(RENDERING_CONTROL_TYPE)
        val connectionManager = device.findService(CONNECTION_MANAGER_TYPE)

        return CastDevice(
            udn = udn,
            friendlyName = details?.friendlyName?.takeIf { it.isNotBlank() } ?: "DLNA Smart TV",
            manufacturer = details?.manufacturerDetails?.manufacturer,
            modelName = details?.modelDetails?.modelName,
            ipAddress = descriptorUrl?.host ?: "Unknown IP",
            controlPort = descriptorUrl?.port?.takeIf { it > 0 },
            avTransportControlUrl = avTransport?.controlURI?.toString(),
            renderingControlUrl = renderingControl?.controlURI?.toString(),
            connectionManagerUrl = connectionManager?.controlURI?.toString(),
            capabilities = DeviceCapabilities(
                hasAvTransport = avTransport != null,
                hasRenderingControl = renderingControl != null,
                hasConnectionManager = connectionManager != null,
                supportsVolumeControl = renderingControl != null,
                supportsMute = renderingControl != null,
                supportsSeek = avTransport != null,
                // Standard DLNA MediaRenderer profile does not expose TV Power, Channel, or D-Pad navigation
                supportsPowerControl = false,
                supportsChannelControl = false,
                supportsDpadNavigation = false
            ),
            lastSeenTimestampMs = System.currentTimeMillis(),
            connectionStatus = if (avTransport != null) {
                DeviceConnectionStatus.DISCOVERED
            } else {
                DeviceConnectionStatus.UNSUPPORTED
            }
        )
    }
}
