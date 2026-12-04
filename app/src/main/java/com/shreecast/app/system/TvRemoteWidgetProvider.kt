package com.shreecast.app.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.shreecast.app.MainActivity
import com.shreecast.app.R
import com.shreecast.app.ShreeCastApplication

/**
 * Dark ShreeCast Home Screen & Lock Screen Widget providing quick TV controls
 * (Power, Vol -, Vol +, Mute, and Remote app launch).
 * Button broadcasts are routed exclusively to the non-exported RemoteNotificationReceiver
 * so external apps cannot spoof remote actions.
 */
class TvRemoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val component = ComponentName(context, TvRemoteWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val app = context.applicationContext as? ShreeCastApplication
            val device = app?.container?.deviceRepository?.connectedDevice?.value
            val isSmartPaired = app?.container?.smartRemoteController?.isSmartRemotePaired?.value == true
            val pairedBrand = app?.container?.smartRemoteController?.pairedBrand?.value

            val views = RemoteViews(context.packageName, R.layout.widget_tv_remote)
            views.setTextViewText(R.id.widget_tv_name, device?.friendlyName ?: "No TV Connected")

            val statusText = when {
                device == null -> "Tap Remote to connect TV"
                isSmartPaired -> "${pairedBrand ?: "Smart TV"} paired · Ready"
                device.capabilities.hasRenderingControl -> "Connected · Volume & Mute ready"
                else -> "Connected to ${device.ipAddress}"
            }
            views.setTextViewText(R.id.widget_tv_status, statusText)
            views.setImageViewResource(
                R.id.widget_status_dot,
                if (device != null) R.drawable.widget_dot_green else R.drawable.widget_dot_gray
            )

            val launchRoute = if (device != null) MainActivity.ROUTE_REMOTE else MainActivity.ROUTE_CONNECT
            val openAppIntent = PendingIntent.getActivity(
                context,
                400,
                MainActivity.createRouteIntent(context, launchRoute),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_header, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_open_remote_pill, openAppIntent)
            views.setOnClickPendingIntent(R.id.widget_btn_remote, openAppIntent)

            views.setOnClickPendingIntent(
                R.id.widget_btn_power,
                receiverIntent(context, RemoteNotificationReceiver.ACTION_POWER, 401)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_vol_down,
                receiverIntent(context, RemoteNotificationReceiver.ACTION_VOL_DOWN, 402)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_vol_up,
                receiverIntent(context, RemoteNotificationReceiver.ACTION_VOL_UP, 403)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_mute,
                receiverIntent(context, RemoteNotificationReceiver.ACTION_MUTE, 404)
            )

            manager.updateAppWidget(widgetId, views)
        }

        private fun receiverIntent(context: Context, action: String, requestCode: Int): PendingIntent {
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
    }
}
