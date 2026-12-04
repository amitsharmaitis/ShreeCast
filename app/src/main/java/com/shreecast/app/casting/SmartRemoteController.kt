package com.shreecast.app.casting

import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.repository.DeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Authoritative coordinator for Smart TV (LG webOS SSAP + Samsung Tizen WS)
 * and DLNA RenderingControl/AVTransport remote actions.
 * Shared across UI ViewModels, the Ongoing Remote Notification, and Home Screen Widget.
 */
class SmartRemoteController(
    private val deviceRepository: DeviceRepository,
    private val castManager: CastManager,
    private val lgWebOsClient: LgWebOsRemoteClient = LgWebOsRemoteClient(),
    private val samsungClient: SamsungTizenRemoteClient = SamsungTizenRemoteClient()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isSmartRemotePaired = MutableStateFlow(false)
    val isSmartRemotePaired: StateFlow<Boolean> = _isSmartRemotePaired.asStateFlow()

    private val _isPairing = MutableStateFlow(false)
    val isPairing: StateFlow<Boolean> = _isPairing.asStateFlow()

    private val _pairedBrand = MutableStateFlow<String?>(null)
    val pairedBrand: StateFlow<String?> = _pairedBrand.asStateFlow()

    private var lastPairedUdn: String? = null
    private val lastActionTimes = ConcurrentHashMap<String, Long>()

    init {
        scope.launch {
            deviceRepository.connectedDevice.collect { device ->
                if (device == null || (lastPairedUdn != null && lastPairedUdn != device.udn)) {
                    disconnectSmartClients()
                }
            }
        }
    }

    fun isCommandAllowed(actionKey: String, minIntervalMs: Long = 160L): Boolean {
        val now = System.currentTimeMillis()
        val prev = lastActionTimes[actionKey] ?: 0L
        if (now - prev < minIntervalMs) return false
        lastActionTimes[actionKey] = now
        return true
    }

    suspend fun pairSmartTv(): AppResult<String> {
        val dev = deviceRepository.connectedDevice.value
            ?: return AppResult.Error("Connect a TV first before pairing Smart Remote.")

        if (_isPairing.value) {
            return AppResult.Error("Pairing is already in progress.")
        }

        _isPairing.value = true
        return try {
            val isSamsung = dev.manufacturer.orEmpty().contains("samsung", ignoreCase = true) ||
                dev.friendlyName.contains("samsung", ignoreCase = true)

            if (isSamsung) {
                if (samsungClient.connect(dev.ipAddress) is AppResult.Success) {
                    lastPairedUdn = dev.udn
                    _pairedBrand.value = "Samsung"
                    _isSmartRemotePaired.value = true
                    return AppResult.Success("Samsung TV remote connected")
                }
            }

            when (val lgRes = lgWebOsClient.connectAndRegister(dev.ipAddress)) {
                is AppResult.Success -> {
                    lastPairedUdn = dev.udn
                    _pairedBrand.value = "LG webOS"
                    _isSmartRemotePaired.value = true
                    AppResult.Success("Smart TV remote paired with ${dev.friendlyName}")
                }
                is AppResult.Error -> {
                    if (!isSamsung && samsungClient.connect(dev.ipAddress) is AppResult.Success) {
                        lastPairedUdn = dev.udn
                        _pairedBrand.value = "Samsung"
                        _isSmartRemotePaired.value = true
                        AppResult.Success("Samsung Smart TV remote connected")
                    } else {
                        _isSmartRemotePaired.value = false
                        _pairedBrand.value = null
                        AppResult.Error(
                            lgRes.message.ifBlank {
                                "Smart TV remote port unreachable; DLNA Volume, Mute & Playback remain active."
                            }
                        )
                    }
                }
            }
        } finally {
            _isPairing.value = false
        }
    }

    suspend fun togglePower(): AppResult<String> {
        if (!isCommandAllowed("power", 450L)) {
            return AppResult.Error("Please wait a moment before pressing Power again.")
        }
        return executeSmartAction(
            actionName = "Power",
            lgSsapUri = "ssap://system/turnOff",
            samsungKey = "KEY_POWER",
            unsupportedMsg = "TV Power requires LG webOS or Samsung Smart TV pairing."
        )
    }

    suspend fun sendDpadDirection(direction: String): AppResult<String> {
        if (!isCommandAllowed("dpad_$direction", 110L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        val dev = deviceRepository.connectedDevice.value
            ?: return AppResult.Error("No TV connected.")

        val lgKey = when (direction.uppercase()) {
            "UP" -> "UP"
            "DOWN" -> "DOWN"
            "LEFT" -> "LEFT"
            "RIGHT" -> "RIGHT"
            else -> "ENTER"
        }
        val samsungKey = when (direction.uppercase()) {
            "UP" -> "KEY_UP"
            "DOWN" -> "KEY_DOWN"
            "LEFT" -> "KEY_LEFT"
            "RIGHT" -> "KEY_RIGHT"
            else -> "KEY_ENTER"
        }

        return when {
            lgWebOsClient.isPaired -> {
                mapSmartResult(lgWebOsClient.sendButton(lgKey), "Navigate $direction")
            }
            samsungClient.isConnected -> {
                mapSmartResult(samsungClient.sendKey(samsungKey), "Navigate $direction")
            }
            castManager.activeSession.value != null &&
                castManager.playbackState.value.canSeek &&
                (direction.equals("LEFT", true) || direction.equals("RIGHT", true)) -> {
                val delta = if (direction.equals("RIGHT", true)) 10_000L else -10_000L
                val current = castManager.playbackState.value
                val target = (current.positionMs + delta).coerceIn(0L, current.durationMs.coerceAtLeast(0L))
                when (val seekRes = castManager.seekTo(target)) {
                    is AppResult.Success -> AppResult.Success(if (delta > 0) "Seek +10s" else "Seek -10s")
                    is AppResult.Error -> seekRes
                }
            }
            else -> AppResult.Error("Tap TV name above to pair Smart TV D-Pad (${dev.friendlyName}).")
        }
    }

    suspend fun sendOkOrPlayPause(): AppResult<String> {
        if (!isCommandAllowed("ok", 180L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        deviceRepository.connectedDevice.value
            ?: return AppResult.Error("No TV connected.")

        return when {
            lgWebOsClient.isPaired -> mapSmartResult(lgWebOsClient.sendButton("ENTER"), "OK confirmed")
            samsungClient.isConnected -> mapSmartResult(samsungClient.sendKey("KEY_ENTER"), "OK confirmed")
            castManager.activeSession.value != null -> {
                when (val res = castManager.togglePlayPause()) {
                    is AppResult.Success -> AppResult.Success("Playback toggled")
                    is AppResult.Error -> res
                }
            }
            else -> AppResult.Error("Pair Smart TV remote or cast media to use OK.")
        }
    }

    suspend fun togglePlayPause(): AppResult<String> {
        if (!isCommandAllowed("play_pause", 220L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        return when {
            castManager.activeSession.value != null -> {
                when (val res = castManager.togglePlayPause()) {
                    is AppResult.Success -> AppResult.Success("Playback updated")
                    is AppResult.Error -> res
                }
            }
            lgWebOsClient.isPaired -> mapSmartResult(
                lgWebOsClient.sendCommand("ssap://media.controls/play"),
                "Play sent"
            )
            samsungClient.isConnected -> mapSmartResult(samsungClient.sendKey("KEY_PLAY"), "Play sent")
            else -> AppResult.Error("Start casting media to use Play/Pause.")
        }
    }

    suspend fun stepVolume(delta: Int): AppResult<String> {
        if (!isCommandAllowed("vol_${delta >= 0}", 100L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        val dev: CastDevice = deviceRepository.connectedDevice.value
            ?: return AppResult.Error("No TV connected.")

        if (lgWebOsClient.isPaired) {
            val uri = if (delta >= 0) "ssap://audio/volumeUp" else "ssap://audio/volumeDown"
            return mapSmartResult(lgWebOsClient.sendCommand(uri), if (delta >= 0) "Volume +" else "Volume -")
        }
        if (samsungClient.isConnected) {
            val key = if (delta >= 0) "KEY_VOLUP" else "KEY_VOLDOWN"
            return mapSmartResult(samsungClient.sendKey(key), if (delta >= 0) "Volume +" else "Volume -")
        }
        return when (val res = castManager.stepDeviceVolume(dev, delta)) {
            is AppResult.Success -> AppResult.Success("Volume ${res.data}%")
            is AppResult.Error -> res
        }
    }

    suspend fun stepChannel(delta: Int): AppResult<String> {
        if (!isCommandAllowed("ch_${delta >= 0}", 150L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        return executeSmartAction(
            actionName = if (delta >= 0) "Channel +" else "Channel -",
            lgSsapUri = if (delta >= 0) "ssap://tv/channelUp" else "ssap://tv/channelDown",
            samsungKey = if (delta >= 0) "KEY_CHUP" else "KEY_CHDOWN",
            unsupportedMsg = "Channel switching requires LG or Samsung Smart TV pairing."
        )
    }

    suspend fun toggleMute(): AppResult<String> {
        if (!isCommandAllowed("mute", 220L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        val dev = deviceRepository.connectedDevice.value
            ?: return AppResult.Error("No TV connected.")

        if (lgWebOsClient.isPaired) {
            val nextMute = !castManager.playbackState.value.isMuted
            return when (
                val res = lgWebOsClient.sendCommand(
                    uri = "ssap://audio/setMute",
                    payload = JSONObject().put("mute", nextMute)
                )
            ) {
                is AppResult.Success -> AppResult.Success(if (nextMute) "Muted" else "Unmuted")
                is AppResult.Error -> {
                    syncConnectionLostIfNeeded()
                    res
                }
            }
        }
        if (samsungClient.isConnected) {
            return mapSmartResult(samsungClient.sendKey("KEY_MUTE"), "Mute toggled")
        }
        return when (val res = castManager.toggleDeviceMute(dev)) {
            is AppResult.Success -> AppResult.Success(if (res.data) "Muted" else "Unmuted")
            is AppResult.Error -> res
        }
    }

    suspend fun sendFunctionKey(action: String): AppResult<String> {
        if (!isCommandAllowed("fn_$action", 180L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        deviceRepository.connectedDevice.value
            ?: return AppResult.Error("No TV connected.")

        if (!lgWebOsClient.isPaired && !samsungClient.isConnected) {
            return AppResult.Error("$action requires LG or Samsung Smart TV pairing (tap TV name above).")
        }

        if (lgWebOsClient.isPaired) {
            val res = when (action) {
                "Back" -> lgWebOsClient.sendButton("BACK")
                "Home" -> lgWebOsClient.sendButton("HOME")
                "TV Menu" -> lgWebOsClient.sendButton("MENU")
                "Input Source" -> lgWebOsClient.sendCommand("ssap://tv/getExternalInputList")
                "Color Options" -> lgWebOsClient.sendButton("RED")
                "Voice Search" -> lgWebOsClient.sendCommand("ssap://com.webos.service.ime/sendEnterKey")
                else -> lgWebOsClient.sendButton(action.uppercase())
            }
            return mapSmartResult(res, "$action sent")
        }

        val key = when (action) {
            "Back" -> "KEY_RETURN"
            "Home" -> "KEY_HOME"
            "TV Menu" -> "KEY_MENU"
            "Input Source" -> "KEY_SOURCE"
            "Color Options" -> "KEY_RED"
            "Voice Search" -> "KEY_SEARCH"
            else -> "KEY_ENTER"
        }
        return mapSmartResult(samsungClient.sendKey(key), "$action sent")
    }

    suspend fun sendNumpadKey(key: String): AppResult<String> {
        if (!isCommandAllowed("num_$key", 110L)) {
            return AppResult.Error("Ignored duplicate tap")
        }
        deviceRepository.connectedDevice.value
            ?: return AppResult.Error("No TV connected.")

        if (!lgWebOsClient.isPaired && !samsungClient.isConnected) {
            return AppResult.Error("Keypad '$key' requires Smart TV pairing.")
        }

        if (lgWebOsClient.isPaired) {
            val mapped = when (key) {
                "-" -> "DASH"
                "List" -> "LIST"
                else -> key
            }
            return mapSmartResult(lgWebOsClient.sendButton(mapped), "Key $key sent")
        }

        val mapped = when (key) {
            "-" -> "KEY_MINUS"
            "List" -> "KEY_CH_LIST"
            else -> "KEY_$key"
        }
        return mapSmartResult(samsungClient.sendKey(mapped), "Key $key sent")
    }

    suspend fun sendKeyboardText(text: String): AppResult<String> {
        if (text.isBlank()) return AppResult.Error("Enter text to send.")
        if (!lgWebOsClient.isPaired) {
            return AppResult.Error("On-screen text input requires LG webOS Smart TV pairing.")
        }
        return mapSmartResult(lgWebOsClient.sendTextInput(text), "Sent text to TV")
    }

    suspend fun disconnectSmartClients() {
        lgWebOsClient.disconnect()
        samsungClient.disconnect()
        lastPairedUdn = null
        _pairedBrand.value = null
        _isSmartRemotePaired.value = false
    }

    private suspend fun executeSmartAction(
        actionName: String,
        lgSsapUri: String,
        samsungKey: String,
        unsupportedMsg: String
    ): AppResult<String> {
        deviceRepository.connectedDevice.value
            ?: return AppResult.Error("No TV connected.")

        return when {
            lgWebOsClient.isPaired -> mapSmartResult(lgWebOsClient.sendCommand(lgSsapUri), "$actionName sent")
            samsungClient.isConnected -> mapSmartResult(samsungClient.sendKey(samsungKey), "$actionName sent")
            else -> AppResult.Error(unsupportedMsg)
        }
    }

    private fun mapSmartResult(res: AppResult<Unit>, successLabel: String): AppResult<String> {
        return when (res) {
            is AppResult.Success -> AppResult.Success(successLabel)
            is AppResult.Error -> {
                syncConnectionLostIfNeeded()
                res
            }
        }
    }

    private fun syncConnectionLostIfNeeded() {
        val stillConnected = lgWebOsClient.isPaired || samsungClient.isConnected
        _isSmartRemotePaired.value = stillConnected
        if (!stillConnected) {
            _pairedBrand.value = null
        }
    }
}
