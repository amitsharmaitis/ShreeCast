package com.shreecast.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.DeviceDiscoveryService
import com.shreecast.app.casting.DlnaController
import com.shreecast.app.casting.LocalMediaHttpServer
import com.shreecast.app.casting.MediaStreamHandler
import com.shreecast.app.casting.MulticastLockManager
import com.shreecast.app.casting.SmartRemoteController
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.LocalIpProvider
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastError
import com.shreecast.app.domain.model.CastSessionResult
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.DeviceCapabilities
import com.shreecast.app.domain.model.QrScanResult
import com.shreecast.app.domain.model.RecentDevice
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.domain.repository.SavedDeviceSummary
import com.shreecast.app.ui.screens.ErrorScreen
import com.shreecast.app.ui.screens.RemoteScreen
import com.shreecast.app.ui.theme.ShreeCastTheme
import com.shreecast.app.viewmodel.RemoteViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.Test

class ShreeCastUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun errorScreenDisplaysClearRecoveryActions() {
        composeTestRule.setContent {
            ShreeCastTheme {
                ErrorScreen(
                    error = CastError.NoTvFound,
                    onPrimaryAction = {},
                    onSecondaryAction = {}
                )
            }
        }

        composeTestRule.onNodeWithText("No TV Found").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rescan").assertIsDisplayed()
        composeTestRule.onNodeWithText("WiFi Troubleshooting").assertIsDisplayed()
    }

    @Test
    fun remoteScreenSwitchesBetweenDpadTouchpadAndNumpadModes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeRepo = FakeDeviceRepository()
        val ipProvider = LocalIpProvider(context)
        val discovery = DeviceDiscoveryService(context, MulticastLockManager(context))
        val dlna = DlnaController(discovery)
        val httpServer = LocalMediaHttpServer(ipProvider, MediaStreamHandler(context.contentResolver))
        val castManager = CastManager(dlna, httpServer, DataStoreManager(context))
        val smartRemote = SmartRemoteController(fakeRepo, castManager)
        val viewModel = RemoteViewModel(fakeRepo, castManager, smartRemote)

        composeTestRule.setContent {
            ShreeCastTheme {
                RemoteScreen(
                    viewModel = viewModel,
                    onBackToApps = {},
                    onOpenConnectDevice = {}
                )
            }
        }

        composeTestRule.onNodeWithText("No TV Connected").assertIsDisplayed()
        composeTestRule.onNodeWithText("OK").assertIsDisplayed()

        composeTestRule.onNodeWithContentDescription("Touchpad mode").performClick()
        composeTestRule.onNodeWithText("Swipe to navigate, tap to select").assertIsDisplayed()

        composeTestRule.onNodeWithText("123").performClick()
        composeTestRule.onNodeWithText("LIST").assertIsDisplayed()
    }

    private class FakeDeviceRepository : DeviceRepository {
        override val discoveredDevices: StateFlow<List<CastDevice>> = MutableStateFlow(
            listOf(
                CastDevice(
                    udn = "uuid:test-tv",
                    friendlyName = "Test Living Room TV",
                    ipAddress = "192.168.1.55",
                    capabilities = DeviceCapabilities(hasAvTransport = true, hasRenderingControl = true)
                )
            )
        )
        override val connectedDevice: StateFlow<CastDevice?> = MutableStateFlow(null)
        override val isScanning: StateFlow<Boolean> = MutableStateFlow(false)
        override val savedDevice: StateFlow<SavedDeviceSummary?> = MutableStateFlow(null)
        override val recentDevices: StateFlow<List<RecentDevice>> = MutableStateFlow(emptyList())
        override val castingHistory: StateFlow<List<CastingHistoryEntry>> = MutableStateFlow(emptyList())

        override suspend fun startDiscovery(timeoutMs: Long) = AppResult.Success(discoveredDevices.value)
        override fun stopDiscovery() = Unit
        override suspend fun pairDirectTv(pairing: QrScanResult.TvPairing) = AppResult.Error("Not connected")
        override suspend fun connectToDevice(device: CastDevice) = AppResult.Success(device)
        override suspend fun disconnectDevice() = Unit
        override suspend fun revalidateSavedDevice(): AppResult<CastDevice>? = null
        override suspend fun clearSavedDevice() = Unit
        override suspend fun recordCastHistory(entry: CastingHistoryEntry) = Unit
        override suspend fun updateCastHistoryResult(sessionId: String, result: CastSessionResult) = Unit
        override suspend fun clearAllUserData() = Unit
    }
}
