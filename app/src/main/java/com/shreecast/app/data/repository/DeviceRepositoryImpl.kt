package com.shreecast.app.data.repository

import com.shreecast.app.casting.DeviceDiscoveryService
import com.shreecast.app.casting.DlnaController
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.NetworkMonitor
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastSessionResult
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.DeviceConnectionStatus
import com.shreecast.app.domain.model.QrScanResult
import com.shreecast.app.domain.model.RecentDevice
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.domain.repository.SavedDeviceSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DeviceRepositoryImpl(
    private val discoveryService: DeviceDiscoveryService,
    private val dlnaController: DlnaController,
    private val dataStoreManager: DataStoreManager,
    private val networkMonitor: NetworkMonitor
) : DeviceRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val discoveredDevices: StateFlow<List<CastDevice>> = discoveryService.devices

    private val _connectedDevice = MutableStateFlow<CastDevice?>(null)
    override val connectedDevice: StateFlow<CastDevice?> = _connectedDevice.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    override val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    override val savedDevice: StateFlow<SavedDeviceSummary?> = dataStoreManager.savedDeviceFlow
        .stateIn(scope, SharingStarted.Eagerly, null)

    override val recentDevices: StateFlow<List<RecentDevice>> = dataStoreManager.recentDevicesFlow
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val castingHistory: StateFlow<List<CastingHistoryEntry>> = dataStoreManager.castingHistoryFlow
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private var scanJob: Job? = null
    private var lastAutoReconnectUdn: String? = null

    init {
        scope.launch {
            networkMonitor.networkStatus.collect { status ->
                if (!status.isWifiConnected) {
                    lastAutoReconnectUdn = null
                    if (_connectedDevice.value != null) {
                        _connectedDevice.value = null
                    }
                } else {
                    tryAutoReconnectSavedTv()
                }
            }
        }
        scope.launch {
            discoveredDevices.collect { list ->
                val connected = _connectedDevice.value
                if (connected != null && list.none { it.udn == connected.udn }) {
                    //Keep connected unless offline or explicit disconnect/verify failure
                }
                if (_connectedDevice.value == null && networkMonitor.networkStatus.value.isWifiConnected) {
                    tryAutoReconnectSavedTv()
                }
            }
        }
    }

    private suspend fun tryAutoReconnectSavedTv() {
        if (_connectedDevice.value != null) return
        val settings = runCatching { dataStoreManager.settingsFlow.firstOrNull() }.getOrNull() ?: return
        if (!settings.autoReconnectSavedTv) return
        val saved = dataStoreManager.savedDeviceFlow.firstOrNull() ?: return
        if (lastAutoReconnectUdn == saved.udn) return
        val match = discoveredDevices.value.firstOrNull { it.udn == saved.udn } ?: return
        lastAutoReconnectUdn = saved.udn
        connectToDevice(match)
    }

    override suspend fun startDiscovery(timeoutMs: Long): AppResult<List<CastDevice>> {
        val network = networkMonitor.networkStatus.value
        if (!network.isWifiConnected) {
            return AppResult.Error(
                message = network.troubleshootingHint ?: "WiFi is not connected.",
                errorCode = "WIFI_DISCONNECTED"
            )
        }

        _isScanning.value = true
        return try {
            discoveryService.bind()
            discoveryService.triggerSearch()
            delay(timeoutMs.coerceIn(3_000L, 20_000L))
            AppResult.Success(discoveredDevices.value)
        } finally {
            discoveryService.stopSearch()
            _isScanning.value = false
        }
    }

    override fun stopDiscovery() {
        scanJob?.cancel()
        discoveryService.stopSearch()
        _isScanning.value = false
    }

    override suspend fun pairDirectTv(pairing: QrScanResult.TvPairing): AppResult<CastDevice> {
        val network = networkMonitor.networkStatus.value
        if (!network.isWifiConnected) {
            return AppResult.Error(
                message = network.troubleshootingHint ?: "Connect to WiFi before pairing your TV.",
                errorCode = "WIFI_DISCONNECTED"
            )
        }
        return discoveryService.pairDirectTv(pairing)
    }

    override suspend fun connectToDevice(device: CastDevice): AppResult<CastDevice> {
        if (!device.capabilities.isDlnaCompatible) {
            return AppResult.Error(
                message = "${device.friendlyName} does not support DLNA AVTransport.",
                errorCode = "UNSUPPORTED_TV"
            )
        }

        val verifyResult = dlnaController.verifyAvTransportAvailable(device.udn)
        if (verifyResult is AppResult.Error) {
            return verifyResult
        }

        // Query real ConnectionManager sink MIME types if exposed by the TV
        val protocolMimes = when (val proto = dlnaController.getSupportedSinkMimeTypes(device.udn)) {
            is AppResult.Success -> proto.data
            is AppResult.Error -> emptySet()
        }

        val connected = device.copy(
            capabilities = if (protocolMimes.isNotEmpty()) {
                device.capabilities.copy(supportedMimeTypes = protocolMimes)
            } else {
                device.capabilities
            },
            connectionStatus = DeviceConnectionStatus.CONNECTED
        )
        _connectedDevice.value = connected
        dataStoreManager.saveConnectedDevice(
            udn = connected.udn,
            friendlyName = connected.friendlyName,
            manufacturer = connected.manufacturer,
            modelName = connected.modelName
        )
        return AppResult.Success(connected)
    }

    override suspend fun disconnectDevice() {
        _connectedDevice.value = null
    }

    override suspend fun revalidateSavedDevice(): AppResult<CastDevice>? {
        val saved = dataStoreManager.savedDeviceFlow.firstOrNull() ?: return null
        val match = discoveredDevices.value.firstOrNull { it.udn == saved.udn } ?: return null
        return connectToDevice(match)
    }

    override suspend fun clearSavedDevice() {
        dataStoreManager.clearLastConnectedDevice()
    }

    override suspend fun recordCastHistory(entry: CastingHistoryEntry) {
        dataStoreManager.recordCastingSession(entry)
    }

    override suspend fun updateCastHistoryResult(sessionId: String, result: CastSessionResult) {
        dataStoreManager.updateCastingSessionResult(sessionId, result)
    }

    override suspend fun clearAllUserData() {
        stopDiscovery()
        _connectedDevice.value = null
        discoveryService.clearDiscoveredDevices()
        dataStoreManager.resetAllData()
    }
}
