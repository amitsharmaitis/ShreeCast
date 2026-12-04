package com.shreecast.app.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.shreecast.app.MainActivity
import com.shreecast.app.R
import com.shreecast.app.ShreeCastApplication
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.domain.model.CastDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Optional persistent notification ("TV Remote Connected") visible on the lock screen
 * when enabled in Settings and while a TV is actively connected.
 * Cancels immediately on disconnect or when disabled by the user.
 */
object OngoingRemoteNotifier {

    private const val CHANNEL_ID = "shreecast_remote_controls"
    private const val NOTIFICATION_ID = 4103

    fun sync(
        context: Context,
        connectedDevice: CastDevice?,
        enabledByUser: Boolean,
        isSmartRemotePaired: Boolean,
        pairedBrand: String?
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (connectedDevice == null || !enabledByUser || !PermissionManager.hasNotificationPermission(context)) {
            manager.cancel(NOTIFICATION_ID)
            return
        }

        ensureChannel(manager)

        val openRemoteIntent = PendingIntent.getActivity(
            context,
            200,
            MainActivity.createRouteIntent(context, MainActivity.ROUTE_REMOTE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusLine = when {
            isSmartRemotePaired -> "${pairedBrand ?: "Smart TV"} paired · Remote ready"
            connectedDevice.capabilities.hasRenderingControl -> "Connected · Volume & Mute ready"
            else -> "Connected · Tap to open TV Remote"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tv_remote_tile)
            .setContentTitle("TV Remote Connected · ${connectedDevice.friendlyName}")
            .setContentText(statusLine)
            .setContentIntent(openRemoteIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)

        val supportsVolumeOrMute = isSmartRemotePaired || connectedDevice.capabilities.hasRenderingControl
        if (isSmartRemotePaired) {
            builder.addAction(
                0,
                "Power",
                actionPendingIntent(context, RemoteNotificationReceiver.ACTION_POWER, 201)
            )
        }
        if (supportsVolumeOrMute) {
            builder.addAction(
                0,
                "Vol -",
                actionPendingIntent(context, RemoteNotificationReceiver.ACTION_VOL_DOWN, 202)
            )
            builder.addAction(
                0,
                "Vol +",
                actionPendingIntent(context, RemoteNotificationReceiver.ACTION_VOL_UP, 203)
            )
            builder.addAction(
                0,
                "Mute",
                actionPendingIntent(context, RemoteNotificationReceiver.ACTION_MUTE, 204)
            )
        }
        builder.addAction(
            0,
            "Disconnect",
            actionPendingIntent(context, RemoteNotificationReceiver.ACTION_DISCONNECT, 205)
        )

        manager.notify(NOTIFICATION_ID, builder.build())
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(NOTIFICATION_ID)
    }

    private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, RemoteNotificationReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TV Remote Quick Access",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent TV remote controls while connected to a Smart TV."
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }
}

class RemoteNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as? ShreeCastApplication ?: return
        val container = app.container
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val feedback: String? = when (action) {
                    ACTION_POWER -> {
                        when (val res = container.smartRemoteController.togglePower()) {
                            is AppResult.Success -> null
                            is AppResult.Error -> res.message
                        }
                    }
                    ACTION_VOL_UP -> {
                        when (val res = container.smartRemoteController.stepVolume(5)) {
                            is AppResult.Success -> null
                            is AppResult.Error -> res.message
                        }
                    }
                    ACTION_VOL_DOWN -> {
                        when (val res = container.smartRemoteController.stepVolume(-5)) {
                            is AppResult.Success -> null
                            is AppResult.Error -> res.message
                        }
                    }
                    ACTION_MUTE -> {
                        when (val res = container.smartRemoteController.toggleMute()) {
                            is AppResult.Success -> null
                            is AppResult.Error -> res.message
                        }
                    }
                    ACTION_DISCONNECT -> {
                        container.castManager.stopCasting()
                        container.smartRemoteController.disconnectSmartClients()
                        container.deviceRepository.disconnectDevice()
                        OngoingRemoteNotifier.cancel(context)
                        null
                    }
                    else -> null
                }

                if (!feedback.isNullOrBlank() && feedback != "Ignored duplicate tap") {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context.applicationContext, feedback, Toast.LENGTH_SHORT).show()
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_POWER = "com.shreecast.app.action.NOTIF_POWER"
        const val ACTION_VOL_UP = "com.shreecast.app.action.NOTIF_VOL_UP"
        const val ACTION_VOL_DOWN = "com.shreecast.app.action.NOTIF_VOL_DOWN"
        const val ACTION_MUTE = "com.shreecast.app.action.NOTIF_MUTE"
        const val ACTION_DISCONNECT = "com.shreecast.app.action.NOTIF_DISCONNECT"
    }
}
