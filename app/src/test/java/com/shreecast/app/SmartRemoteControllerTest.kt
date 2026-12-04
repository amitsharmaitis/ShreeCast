package com.shreecast.app

import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.LgWebOsRemoteClient
import com.shreecast.app.casting.SamsungTizenRemoteClient
import com.shreecast.app.casting.SmartRemoteController
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.DeviceCapabilities
import com.shreecast.app.domain.model.PlaybackState
import com.shreecast.app.domain.repository.DeviceRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmartRemoteControllerTest {

    private lateinit var deviceRepository: DeviceRepository
    private lateinit var castManager: CastManager
    private lateinit var lgClient: LgWebOsRemoteClient
    private lateinit var samsungClient: SamsungTizenRemoteClient
    private lateinit var connectedDeviceFlow: MutableStateFlow<CastDevice?>
    private lateinit var controller: SmartRemoteController

    private val lgTv = CastDevice(
        udn = "uuid:lg-oled-1",
        friendlyName = "Living Room LG",
        manufacturer = "LG Electronics",
        ipAddress = "192.168.1.40",
        capabilities = DeviceCapabilities(hasAvTransport = true, hasRenderingControl = true)
    )

    private val samsungTv = CastDevice(
        udn = "uuid:samsung-1",
        friendlyName = "Bedroom Samsung",
        manufacturer = "Samsung",
        ipAddress = "192.168.1.41",
        capabilities = DeviceCapabilities(hasAvTransport = true, hasRenderingControl = true)
    )

    @Before
    fun setUp() {
        connectedDeviceFlow = MutableStateFlow(lgTv)
        deviceRepository = mockk(relaxed = true)
        every { deviceRepository.connectedDevice } returns connectedDeviceFlow

        castManager = mockk(relaxed = true)
        every { castManager.activeSession } returns MutableStateFlow(null)
        every { castManager.playbackState } returns MutableStateFlow(PlaybackState())

        lgClient = mockk(relaxed = true)
        samsungClient = mockk(relaxed = true)
        every { lgClient.isPaired } returns false
        every { samsungClient.isConnected } returns false

        controller = SmartRemoteController(
            deviceRepository = deviceRepository,
            castManager = castManager,
            lgWebOsClient = lgClient,
            samsungClient = samsungClient
        )
    }

    @Test
    fun `pairSmartTv succeeds for LG webOS and sets paired brand`() = runTest {
        coEvery { lgClient.connectAndRegister("192.168.1.40") } returns AppResult.Success("client-key-1")

        val res = controller.pairSmartTv()
        assertTrue(res is AppResult.Success)
        assertTrue(controller.isSmartRemotePaired.value)
        assertEquals("LG webOS", controller.pairedBrand.value)
    }

    @Test
    fun `pairSmartTv succeeds for Samsung Tizen TVs`() = runTest {
        connectedDeviceFlow.value = samsungTv
        coEvery { samsungClient.connect("192.168.1.41") } returns AppResult.Success(Unit)

        val res = controller.pairSmartTv()
        assertTrue(res is AppResult.Success)
        assertTrue(controller.isSmartRemotePaired.value)
        assertEquals("Samsung", controller.pairedBrand.value)
    }

    @Test
    fun `power D-Pad and channel commands fail clearly when no TV is connected`() = runTest {
        connectedDeviceFlow.value = null

        val powerRes = controller.togglePower()
        val dpadRes = controller.sendDpadDirection("UP")
        val chRes = controller.stepChannel(1)

        assertTrue(powerRes is AppResult.Error)
        assertTrue(dpadRes is AppResult.Error)
        assertTrue(chRes is AppResult.Error)
    }

    @Test
    fun `paired LG TV dispatches real D-Pad Home Back Menu Voice and Power`() = runTest {
        every { lgClient.isPaired } returns true
        coEvery { lgClient.sendButton(any()) } returns AppResult.Success(Unit)
        coEvery { lgClient.sendCommand(any(), any()) } returns AppResult.Success(Unit)

        assertTrue(controller.sendDpadDirection("UP") is AppResult.Success)
        assertTrue(controller.sendDpadDirection("DOWN") is AppResult.Success)
        assertTrue(controller.sendDpadDirection("LEFT") is AppResult.Success)
        assertTrue(controller.sendDpadDirection("RIGHT") is AppResult.Success)
        assertTrue(controller.sendOkOrPlayPause() is AppResult.Success)
        assertTrue(controller.sendFunctionKey("Back") is AppResult.Success)
        assertTrue(controller.sendFunctionKey("Home") is AppResult.Success)
        assertTrue(controller.sendFunctionKey("TV Menu") is AppResult.Success)
        assertTrue(controller.sendFunctionKey("Voice Search") is AppResult.Success)
        assertTrue(controller.togglePower() is AppResult.Success)

        coVerify { lgClient.sendButton("UP") }
        coVerify { lgClient.sendButton("DOWN") }
        coVerify { lgClient.sendButton("LEFT") }
        coVerify { lgClient.sendButton("RIGHT") }
        coVerify { lgClient.sendButton("ENTER") }
        coVerify { lgClient.sendButton("BACK") }
        coVerify { lgClient.sendButton("HOME") }
        coVerify { lgClient.sendButton("MENU") }
        coVerify { lgClient.sendCommand("ssap://system/turnOff", any()) }
    }

    @Test
    fun `volume falls back to DLNA RenderingControl when not Smart-paired`() = runTest {
        every { lgClient.isPaired } returns false
        every { samsungClient.isConnected } returns false
        coEvery { castManager.stepDeviceVolume(lgTv, 5) } returns AppResult.Success(35)

        val res = controller.stepVolume(5)
        assertTrue(res is AppResult.Success)
        assertEquals("Volume 35%", (res as AppResult.Success).data)
    }

    @Test
    fun `protocol rejection updates paired flag cleanly instead of faking success`() = runTest {
        every { lgClient.isPaired } returnsMany listOf(true, false)
        coEvery { lgClient.sendCommand("ssap://system/turnOff", any()) } returns
            AppResult.Error("Command rejected", errorCode = "LG_CMD_REJECTED")

        val res = controller.togglePower()
        assertTrue(res is AppResult.Error)
        assertFalse(controller.isSmartRemotePaired.value)
    }
}
