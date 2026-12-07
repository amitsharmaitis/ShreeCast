package com.shreecast.app.core.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class PermissionRequirement {
    LOCAL_NETWORK_DISCOVERY,
    LEGACY_MEDIA_FALLBACK
}

data class PermissionStatus(
    val localNetworkGranted: Boolean,
    val shouldShowLocalNetworkRationale: Boolean = false,
    val requiresNearbyWifiRuntimePrompt: Boolean = false
)

/**
 * Version-aware permission helper:
 * - Prefers Android System Photo Picker (zero storage permissions needed on API 30+).
 * - Handles NEARBY_WIFI_DEVICES on Android 13+ when applicable for local network discovery.
 * - Ready for Android 16/17+ ACCESS_LOCAL_NETWORK runtime permission checks.
 */
object PermissionManager {

    const val ACCESS_LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    fun requiredDiscoveryPermissions(): Array<String> {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        // Android 17 (API 37+) introduces runtime ACCESS_LOCAL_NETWORK; check dynamically if declared by platform
        if (Build.VERSION.SDK_INT >= 37) {
            permissions.add(ACCESS_LOCAL_NETWORK_PERMISSION)
        }
        return permissions.toTypedArray()
    }

    fun hasLocalDiscoveryPermissions(context: Context): Boolean {
        // On Android 8-16, standard LAN UDP multicast & HTTP sockets only require normal install-time permissions.
        // Only API 37+ gates local LAN sockets behind ACCESS_LOCAL_NETWORK.
        if (Build.VERSION.SDK_INT >= 37) {
            return ContextCompat.checkSelfPermission(
                context,
                ACCESS_LOCAL_NETWORK_PERMISSION
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun hasRecordAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredVideoLibraryPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasVideoLibraryPermission(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VIDEO
                ) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                    ) == PackageManager.PERMISSION_GRANTED
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VIDEO
                ) == PackageManager.PERMISSION_GRANTED
            }
            else -> {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
    }

    fun createAppSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createWifiSettingsIntent(): Intent {
        return Intent(Settings.ACTION_WIFI_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
