package com.shreecast.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shreecast.app.casting.CastManager
import com.shreecast.app.data.local.AppSettings
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.data.local.ThemeMode
import com.shreecast.app.domain.repository.DeviceRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val dataStoreManager: DataStoreManager,
    private val deviceRepository: DeviceRepository,
    private val castManager: CastManager
) : ViewModel() {

    val settings: StateFlow<AppSettings> = dataStoreManager.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val savedDevice = deviceRepository.savedDevice

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { dataStoreManager.updateThemeMode(mode) }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.updateAutoReconnect(enabled) }
    }

    fun setDiscoveryTimeout(seconds: Int) {
        viewModelScope.launch { dataStoreManager.updateDiscoveryTimeout(seconds) }
    }

    fun setSlideshowInterval(seconds: Int) {
        viewModelScope.launch { dataStoreManager.updateSlideshowInterval(seconds) }
    }

    fun setOngoingRemoteNotification(enabled: Boolean) {
        viewModelScope.launch { dataStoreManager.updateOngoingRemoteNotification(enabled) }
    }

    fun clearSavedDevice() {
        viewModelScope.launch { deviceRepository.clearSavedDevice() }
    }

    fun resetAppData(onResetComplete: () -> Unit) {
        viewModelScope.launch {
            castManager.stopCasting(recordHistoryStop = false)
            deviceRepository.clearAllUserData()
            onResetComplete()
        }
    }

    class Factory(
        private val dataStoreManager: DataStoreManager,
        private val deviceRepository: DeviceRepository,
        private val castManager: CastManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(dataStoreManager, deviceRepository, castManager) as T
        }
    }
}
