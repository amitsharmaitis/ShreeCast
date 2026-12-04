package com.shreecast.app

import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.SmartRemoteController
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.PlaybackState
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.viewmodel.RemoteInputMode
import com.shreecast.app.viewmodel.RemoteViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var deviceRepository: DeviceRepository
    private lateinit var castManager: CastManager
    private lateinit var remoteController: SmartRemoteController
    private lateinit var viewModel: RemoteViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        deviceRepository = mockk(relaxed = true)
        every { deviceRepository.connectedDevice } returns MutableStateFlow<CastDevice?>(null)

        castManager = mockk(relaxed = true)
        every { castManager.playbackState } returns MutableStateFlow(
            PlaybackState(positionMs = 15_000L, durationMs = 120_000L, canSeek = true)
        )
        every { castManager.activeSession } returns MutableStateFlow(null)

        remoteController = mockk(relaxed = true)
        every { remoteController.isSmartRemotePaired } returns MutableStateFlow(false)
        every { remoteController.isPairing } returns MutableStateFlow(false)
        every { remoteController.pairedBrand } returns MutableStateFlow(null)

        viewModel = RemoteViewModel(deviceRepository, castManager, remoteController)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `inputMode switches between DPAD TOUCHPAD and NUMPAD`() {
        assertEquals(RemoteInputMode.DPAD, viewModel.inputMode.value)
        viewModel.setInputMode(RemoteInputMode.TOUCHPAD)
        assertEquals(RemoteInputMode.TOUCHPAD, viewModel.inputMode.value)
        viewModel.setInputMode(RemoteInputMode.NUMPAD)
        assertEquals(RemoteInputMode.NUMPAD, viewModel.inputMode.value)
    }

    @Test
    fun `seekRelative clamps target within 0 and durationMs`() = runTest {
        coEvery { castManager.seekTo(any()) } returns AppResult.Success(Unit)

        viewModel.seekRelative(10_000L)
        coVerify { castManager.seekTo(25_000L) }
        assertEquals("Seek +10s", viewModel.feedbackMessage.value)

        viewModel.seekRelative(-30_000L)
        coVerify { castManager.seekTo(0L) }
    }

    @Test
    fun `ignores blank keyboard submission without dispatching`() = runTest {
        viewModel.sendKeyboardText("   ")
        coVerify(exactly = 0) { remoteController.sendKeyboardText(any()) }
    }

    @Test
    fun `propagates controller feedback message cleanly`() = runTest {
        coEvery { remoteController.togglePower() } returns AppResult.Error("No TV connected.")
        viewModel.togglePower()
        assertEquals("No TV connected.", viewModel.feedbackMessage.value)

        viewModel.clearFeedback()
        assertEquals(null, viewModel.feedbackMessage.value)
    }
}
