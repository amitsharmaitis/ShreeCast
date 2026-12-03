package com.shreecast.app.domain.repository

import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.CastSessionResult
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.QrScanResult
import com.shreecast.app.domain.model.RecentDevice
import kotlinx.coroutines.flow.StateFlow

data class SavedDeviceSummary(
    val udn: String,
    val friendlyName: String,
    val lastConnectedAtMs: Long
)

interface DeviceRepository {
    val discoveredDevices: StateFlow<List<CastDevice>>
    val connectedDevice: StateFlow<CastDevice?>
    val isScanning: StateFlow<Boolean>
    val savedDevice: StateFlow<SavedDeviceSummary?>
    val recentDevices: StateFlow<List<RecentDevice>>
    val castingHistory: StateFlow<List<CastingHistoryEntry>>

    suspend fun startDiscovery(timeoutMs: Long = 10_000L): AppResult<List<CastDevice>>
    fun stopDiscovery()
    suspend fun pairDirectTv(pairing: QrScanResult.TvPairing): AppResult<CastDevice>
    suspend fun connectToDevice(device: CastDevice): AppResult<CastDevice>
    suspend fun disconnectDevice()
    suspend fun revalidateSavedDevice(): AppResult<CastDevice>?
    suspend fun clearSavedDevice()
    suspend fun recordCastHistory(entry: CastingHistoryEntry)
    suspend fun updateCastHistoryResult(sessionId: String, result: CastSessionResult)
    suspend fun clearAllUserData()
}
