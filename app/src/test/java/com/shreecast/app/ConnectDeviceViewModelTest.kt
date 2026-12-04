package com.shreecast.app

import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.NetworkMonitor
import com.shreecast.app.core.network.NetworkStatus
import com.shreecast.app.data.local.AppSettings
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.domain.model.AppUiState
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.domain.model.DeviceCapabilities
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.domain.usecase.ConnectDeviceUseCase
import com.shreecast.app.domain.usecase.DiscoverDevicesUseCase
import com.shreecast.app.viewmodel.ConnectDeviceViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectDeviceViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var deviceRepository: DeviceRepository
    private lateinit var discoverDevicesUseCase: DiscoverDevicesUseCase
    private lateinit var connectDeviceUseCase: ConnectDeviceUseCase
    private lateinit var networkMonitor: NetworkMonitor
    private lateinit var dataStoreManager: DataStoreManager
    private lateinit var networkFlow: MutableStateFlow<NetworkStatus>
    private lateinit var devicesFlow: MutableStateFlow<List<CastDevice>>
    private lateinit var viewModel: ConnectDeviceViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        devicesFlow = MutableStateFlow(emptyList())
        deviceRepository = mockk(relaxed = true)
        every { deviceRepository.discoveredDevices } returns devicesFlow
        every { deviceRepository.isScanning } returns MutableStateFlow(false)
        every { deviceRepository.savedDevice } returns MutableStateFlow(null)

        discoverDevicesUseCase = mockk(relaxed = true)
        connectDeviceUseCase = mockk(relaxed = true)

        networkFlow = MutableStateFlow(NetworkStatus(isWifiConnected = true, localIpAddress = "192.168.1.12"))
        networkMonitor = mockk(relaxed = true)
        every { networkMonitor.networkStatus } returns networkFlow

        dataStoreManager = mockk(relaxed = true)
        every { dataStoreManager.settingsFlow } returns flowOf(AppSettings())

        viewModel = ConnectDeviceViewModel(
            deviceRepository = deviceRepository,
            discoverDevicesUseCase = discoverDevicesUseCase,
            connectDeviceUseCase = connectDeviceUseCase,
            networkMonitor = networkMonitor,
            dataStoreManager = dataStoreManager
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `startScan enters CheckingPermissions when local permission missing`() {
        viewModel.setLocalPermissionGranted(false)
        viewModel.startScan()
        assertEquals(AppUiState.CheckingPermissions, viewModel.uiState.value)
    }

    @Test
    fun `startScan emits WifiDisconnected error when Wi-Fi offline`() {
        networkFlow.value = NetworkStatus(isWifiConnected = false, troubleshootingHint = "Connect to WiFi")
        viewModel.startScan()
        assertEquals(AppUiState.Error(CastError.WifiDisconnected), viewModel.uiState.value)
    }

    @Test
    fun `connectByIpAddress rejects invalid IPv4 addresses`() {
        viewModel.connectByIpAddress("not-an-ip") {}
        assertTrue(viewModel.qrErrorMessage.value?.contains("IPv4") == true)
    }

    @Test
    fun `connectSelected emits UnsupportedTv error for renderers missing AVTransport`() = runTest {
        val unsupported = CastDevice(
            udn = "uuid:unsup-1",
            friendlyName = "Office Printer",
            ipAddress = "192.168.1.88",
            capabilities = DeviceCapabilities(hasAvTransport = false)
        )
        devicesFlow.value = listOf(unsupported)
        viewModel.selectDevice(unsupported)
        viewModel.connectSelected {}

        assertEquals(AppUiState.Error(CastError.UnsupportedTv("Office Printer")), viewModel.uiState.value)
    }

    @Test
    fun `successful scan transitions to DevicesFound`() = runTest {
        val tv = CastDevice(
            udn = "uuid:tv-1",
            friendlyName = "Studio TV",
            ipAddress = "192.168.1.60",
            capabilities = DeviceCapabilities(hasAvTransport = true)
        )
        coEvery { discoverDevicesUseCase(any()) } returns AppResult.Success(listOf(tv))
        viewModel.startScan()
        assertEquals(AppUiState.DevicesFound(listOf(tv)), viewModel.uiState.value)
    }
}
