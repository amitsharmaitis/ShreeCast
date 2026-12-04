package com.shreecast.app.system

import android.content.Context
import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.SmartRemoteController
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.domain.repository.DeviceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Coordinates system-level integrations (MediaSession foreground service during active cast,
 * Quick Settings Tile sync, optional Ongoing Remote Notification, and Home Screen Widget updates)
 * strictly based on active app state with zero idle polling.
 */
class SystemIntegrationCoordinator(
    private val context: Context,
    private val deviceRepository: DeviceRepository,
    private val castManager: CastManager,
    private val smartRemoteController: SmartRemoteController,
    private val dataStoreManager: DataStoreManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaServiceRunning = false

    fun start() {
        // Feature A: Manage CastMediaPlaybackService only while an active CastSession exists
        scope.launch {
            castManager.activeSession
                .map { it != null }
                .distinctUntilChanged()
                .collect { hasActiveSession ->
                    if (hasActiveSession) {
                        mediaServiceRunning = true
                        CastMediaPlaybackService.start(context)
                    } else if (mediaServiceRunning) {
                        mediaServiceRunning = false
                        CastMediaPlaybackService.stop(context)
                    }
                }
        }

        // Features B, C, D: Sync Quick Settings Tile, Persistent Remote Notification, and Widget
        scope.launch {
            combine(
                deviceRepository.connectedDevice,
                dataStoreManager.settingsFlow,
                smartRemoteController.isSmartRemotePaired,
                smartRemoteController.pairedBrand
            ) { device, settings, isPaired, brand ->
                RemoteSurfaceSnapshot(
                    device = device,
                    ongoingNotificationEnabled = settings.ongoingRemoteNotificationEnabled,
                    isSmartPaired = isPaired,
                    pairedBrand = brand
                )
            }.distinctUntilChanged().collect { snap ->
                OngoingRemoteNotifier.sync(
                    context = context,
                    connectedDevice = snap.device,
                    enabledByUser = snap.ongoingNotificationEnabled,
                    isSmartRemotePaired = snap.isSmartPaired,
                    pairedBrand = snap.pairedBrand
                )
                TvRemoteWidgetProvider.updateAllWidgets(context)
                TvRemoteTileService.requestTileUpdate(context)
            }
        }
    }

    private data class RemoteSurfaceSnapshot(
        val device: com.shreecast.app.domain.model.CastDevice?,
        val ongoingNotificationEnabled: Boolean,
        val isSmartPaired: Boolean,
        val pairedBrand: String?
    )
}
