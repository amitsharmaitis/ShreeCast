package com.shreecast.app.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.shreecast.app.core.common.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkStatus(
    val isWifiConnected: Boolean = false,
    val isVpnActive: Boolean = false,
    val isCellularOnly: Boolean = false,
    val localIpAddress: String? = null,
    val hasInternet: Boolean = false
) {
    val canAttemptLocalCast: Boolean
        get() = isWifiConnected && localIpAddress != null

    val troubleshootingHint: String?
        get() = when {
            !isWifiConnected && isCellularOnly ->
                "Your phone is on mobile data. Connect to the same WiFi network as your TV."
            !isWifiConnected ->
                "WiFi is disconnected. Connect to your home WiFi network."
            isVpnActive ->
                "A VPN is active and may block local network discovery. Pause your VPN if your TV is not found."
            localIpAddress == null ->
                "No local WiFi IP address assigned yet. Check router DHCP or reconnect to WiFi."
            else -> null
        }
}

class NetworkMonitor(
    context: Context,
    private val localIpProvider: LocalIpProvider
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _networkStatus = MutableStateFlow(evaluateCurrentNetwork())
    val networkStatus: StateFlow<NetworkStatus> = _networkStatus.asStateFlow()

    private var isRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refresh()
    }

    fun startMonitoring() {
        if (isRegistered) return
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
            isRegistered = true
            refresh()
        } catch (e: Exception) {
            AppLogger.e("NetworkMonitor", "Unable to register NetworkCallback", e)
        }
    }

    fun stopMonitoring() {
        if (!isRegistered) return
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (e: Exception) {
            AppLogger.w("NetworkMonitor", "Error unregistering NetworkCallback", e)
        } finally {
            isRegistered = false
        }
    }

    fun refresh() {
        _networkStatus.value = evaluateCurrentNetwork()
    }

    private fun evaluateCurrentNetwork(): NetworkStatus {
        val activeNetwork = connectivityManager.activeNetwork
        val activeCaps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }

        var wifiConnected = false
        var vpnActive = false
        var cellularActive = false
        var hasInternet = false

        for (network in connectivityManager.allNetworks) {
            val caps = connectivityManager.getNetworkCapabilities(network) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                wifiConnected = true
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                vpnActive = true
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                cellularActive = true
            }
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) {
                hasInternet = true
            }
        }

        val lanIp = if (wifiConnected) localIpProvider.getWifiLanIpAddress()?.hostAddress else null
        return NetworkStatus(
            isWifiConnected = wifiConnected,
            isVpnActive = vpnActive || (activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true),
            isCellularOnly = !wifiConnected && cellularActive,
            localIpAddress = lanIp,
            hasInternet = hasInternet
        )
    }
}
