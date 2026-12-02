package com.shreecast.app.casting

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.DeviceCapabilities
import com.shreecast.app.domain.model.DeviceConnectionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jupnp.android.AndroidUpnpService
import org.jupnp.android.AndroidUpnpServiceImpl
import org.jupnp.model.message.header.STAllHeader
import org.jupnp.model.meta.RemoteDevice
import org.jupnp.model.types.ServiceType
import org.jupnp.registry.DefaultRegistryListener
import org.jupnp.registry.Registry
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure deduplication helper kept separate for deterministic unit testing.
 */
object DeviceDeduplicator {
    fun mergeDevice(existing: List<CastDevice>, incoming: CastDevice): List<CastDevice> {
        val map = LinkedHashMap<String, CastDevice>()
        for (item in existing) {
            map[item.udn] = item
        }
        val previous = map[incoming.udn]
        map[incoming.udn] = if (previous != null && previous.connectionStatus == DeviceConnectionStatus.CONNECTED) {
            incoming.copy(connectionStatus = DeviceConnectionStatus.CONNECTED)
        } else {
            incoming
        }
        return map.values.sortedBy { it.friendlyName.lowercase() }
    }

    fun removeDevice(existing: List<CastDevice>, udn: String): List<CastDevice> {
        return existing.filterNot { it.udn == udn }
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

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private val remoteDeviceMap = ConcurrentHashMap<String, RemoteDevice>()

    @Volatile
    private var upnpService: AndroidUpnpService? = null

    @Volatile
    private var isBound = false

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
            val binder = service as? AndroidUpnpService ?: return
            upnpService = binder
            val registry = binder.registry
            if (registry == null) {
                AppLogger.w("Discovery", "AndroidUpnpService registry is null onServiceConnected")
                return
            }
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
            triggerSearch()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            upnpService = null
        }
    }

    fun bind() {
        if (isBound) return
        val intent = Intent(context, AndroidUpnpServiceImpl::class.java)
        isBound = context.applicationContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    fun triggerSearch() {
        multicastLockManager.acquire()
        if (!isBound) {
            bind()
        }
        try {
            upnpService?.controlPoint?.search(STAllHeader())
        } catch (e: Exception) {
            AppLogger.w("Discovery", "SSDP search invocation failed", e)
        }
    }

    fun stopSearch() {
        multicastLockManager.release()
    }

    fun clearDiscoveredDevices() {
        remoteDeviceMap.clear()
        _devices.value = emptyList()
    }

    fun unbind() {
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

    private fun isMediaRenderer(device: RemoteDevice): Boolean {
        val typeMatch = device.type?.type.equals("MediaRenderer", ignoreCase = true)
        val hasAvTransport = device.findService(AV_TRANSPORT_TYPE) != null
        return typeMatch || hasAvTransport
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
