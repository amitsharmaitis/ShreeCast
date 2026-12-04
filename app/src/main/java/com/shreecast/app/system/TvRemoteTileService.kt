package com.shreecast.app.system

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.shreecast.app.MainActivity
import com.shreecast.app.R
import com.shreecast.app.ShreeCastApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile ("TV Remote") accessible from the notification shade & lock screen.
 * Shows connected TV state and launches ShreeCast directly onto the Remote screen.
 */
class TvRemoteTileService : TileService() {

    private var listenerScope: CoroutineScope? = null
    private var collectorJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
        val container = (application as? ShreeCastApplication)?.container ?: return
        listenerScope?.cancel()
        listenerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        collectorJob = listenerScope?.launch {
            container.deviceRepository.connectedDevice.collect {
                syncTileState()
            }
        }
    }

    override fun onStopListening() {
        collectorJob?.cancel()
        collectorJob = null
        listenerScope?.cancel()
        listenerScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val connectedDevice = (application as? ShreeCastApplication)?.container?.deviceRepository?.connectedDevice?.value
        val targetRoute = if (connectedDevice != null) {
            MainActivity.ROUTE_REMOTE
        } else {
            MainActivity.ROUTE_CONNECT
        }
        val intent = MainActivity.createRouteIntent(this, targetRoute)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                301,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        val device = (application as? ShreeCastApplication)?.container?.deviceRepository?.connectedDevice?.value

        tile.icon = Icon.createWithResource(this, R.drawable.ic_tv_remote_tile)
        tile.label = getString(R.string.tile_tv_remote_label)

        if (device != null) {
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = device.friendlyName
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "No TV Connected"
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, TvRemoteTileService::class.java)
                )
            }
        }
    }
}
