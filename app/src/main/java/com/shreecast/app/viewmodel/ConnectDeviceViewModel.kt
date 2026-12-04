package com.shreecast.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.NetworkMonitor
import com.shreecast.app.core.network.NetworkStatus
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.domain.model.AppUiState
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.domain.model.QrScanResult
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.domain.usecase.ConnectDeviceUseCase
import com.shreecast.app.domain.usecase.DiscoverDevicesUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ConnectDeviceViewModel(
    private val deviceRepository: DeviceRepository,
    private val discoverDevicesUseCase: DiscoverDevicesUseCase,
    private val connectDeviceUseCase: ConnectDeviceUseCase,
    private val networkMonitor: NetworkMonitor,
    private val dataStoreManager: DataStoreManager
) : ViewModel() {

    val devices: StateFlow<List<CastDevice>> = deviceRepository.discoveredDevices
    val isScanning: StateFlow<Boolean> = deviceRepository.isScanning
    val networkStatus: StateFlow<NetworkStatus> = networkMonitor.networkStatus
    val savedDevice = deviceRepository.savedDevice

    private val _selectedUdn = MutableStateFlow<String?>(null)
    val selectedUdn: StateFlow<String?> = _selectedUdn.asStateFlow()

    private val _uiState = MutableStateFlow<AppUiState>(AppUiState.Disconnected)
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private val _scannedWifi = MutableStateFlow<QrScanResult.WifiConfig?>(null)
    val scannedWifi: StateFlow<QrScanResult.WifiConfig?> = _scannedWifi.asStateFlow()

    private val _qrErrorMessage = MutableStateFlow<String?>(null)
    val qrErrorMessage: StateFlow<String?> = _qrErrorMessage.asStateFlow()

    val hasLocalPermission = MutableStateFlow(true)
    private var scanJob: Job? = null
    private var connectJob: Job? = null
    private var qrPairJob: Job? = null

    fun setLocalPermissionGranted(granted: Boolean) {
        hasLocalPermission.value = granted
        if (!granted) {
            _uiState.value = AppUiState.CheckingPermissions
        } else if (_uiState.value is AppUiState.CheckingPermissions) {
            startScan()
        }
    }

    fun startScan() {
        if (!hasLocalPermission.value) {
            _uiState.value = AppUiState.CheckingPermissions
            return
        }
        val net = networkMonitor.networkStatus.value
        if (!net.isWifiConnected) {
            _uiState.value = AppUiState.Error(CastError.WifiDisconnected)
            return
        }

        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.value = AppUiState.Scanning
            try {
                val timeoutSec = dataStoreManager.settingsFlow.first().discoveryTimeoutSeconds
                val res = discoverDevicesUseCase(timeoutMs = timeoutSec * 1000L)
                when (res) {
                    is AppResult.Success -> {
                        val found = res.data
                        if (found.isEmpty()) {
                            _uiState.value = AppUiState.NoDevicesFound
                        } else {
                            _uiState.value = AppUiState.DevicesFound(found)
                        }
                    }
                    is AppResult.Error -> {
                        val err = if (res.errorCode == "WIFI_DISCONNECTED") {
                            CastError.WifiDisconnected
                        } else {
                            CastError.NoTvFound
                        }
                        _uiState.value = AppUiState.Error(err)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun selectDevice(device: CastDevice) {
        _selectedUdn.value = device.udn
    }

    fun onQrWifiScanned(wifi: QrScanResult.WifiConfig) {
        _qrErrorMessage.value = null
        _scannedWifi.value = wifi
    }

    fun dismissScannedWifi() {
        _scannedWifi.value = null
    }

    fun pairDirectTvFromQr(
        pairing: QrScanResult.TvPairing,
        onConnected: ((CastDevice) -> Unit)? = null
    ) {
        if (qrPairJob?.isActive == true) return
        _qrErrorMessage.value = null
        qrPairJob = viewModelScope.launch {
            _uiState.value = AppUiState.Scanning
            when (val res = deviceRepository.pairDirectTv(pairing)) {
                is AppResult.Success -> {
                    _selectedUdn.value = res.data.udn
                    if (onConnected != null) {
                        connectSelected(onConnected)
                    } else {
                        _uiState.value = AppUiState.DevicesFound(devices.value)
                    }
                }
                is AppResult.Error -> {
                    _qrErrorMessage.value = res.message
                    val current = devices.value
                    _uiState.value = if (current.isNotEmpty()) {
                        AppUiState.DevicesFound(current)
                    } else {
                        AppUiState.NoDevicesFound
                    }
                }
            }
        }
    }

    fun connectByIpAddress(
        rawIp: String,
        onConnected: (CastDevice) -> Unit
    ) {
        val cleanIp = rawIp.trim()
        val ipRegex = Regex("""^(\d{1,3}\.){3}\d{1,3}$""")
        if (!ipRegex.matches(cleanIp)) {
            _qrErrorMessage.value = "Enter a valid local IPv4 address (e.g. 192.168.1.50)."
            return
        }
        pairDirectTvFromQr(
            pairing = QrScanResult.TvPairing(
                ipAddress = cleanIp,
                raw = cleanIp
            ),
            onConnected = onConnected
        )
    }

    fun connectSelected(onConnected: (CastDevice) -> Unit) {
        if (connectJob?.isActive == true) return
        val udn = _selectedUdn.value ?: return
        val device = devices.value.firstOrNull { it.udn == udn } ?: return

        if (!device.capabilities.isDlnaCompatible) {
            _uiState.value = AppUiState.Error(CastError.UnsupportedTv(device.friendlyName))
            return
        }

        connectJob = viewModelScope.launch {
            _uiState.value = AppUiState.Connecting(device)
            when (val res = connectDeviceUseCase(device)) {
                is AppResult.Success -> {
                    _uiState.value = AppUiState.Connected(res.data)
                    onConnected(res.data)
                }
                is AppResult.Error -> {
                    val err = when (res.errorCode) {
                        "UNSUPPORTED_TV", "AVTRANSPORT_MISSING" -> CastError.UnsupportedTv(device.friendlyName)
                        else -> CastError.ConnectionLost(device.friendlyName)
                    }
                    _uiState.value = AppUiState.Error(err)
                }
            }
        }
    }

    override fun onCleared() {
        discoverDevicesUseCase.cancel()
        super.onCleared()
    }

    class Factory(
        private val deviceRepository: DeviceRepository,
        private val discoverDevicesUseCase: DiscoverDevicesUseCase,
        private val connectDeviceUseCase: ConnectDeviceUseCase,
        private val networkMonitor: NetworkMonitor,
        private val dataStoreManager: DataStoreManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ConnectDeviceViewModel(
                deviceRepository,
                discoverDevicesUseCase,
                connectDeviceUseCase,
                networkMonitor,
                dataStoreManager
            ) as T
        }
    }
}
