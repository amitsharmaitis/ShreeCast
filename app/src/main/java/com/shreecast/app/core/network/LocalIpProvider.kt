package com.shreecast.app.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.shreecast.app.core.common.AppLogger
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

class LocalIpProvider(private val context: Context) {

    fun getWifiLanIpAddress(): Inet4Address? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return fallbackInterfaceIp()

        // Prefer active WiFi network LinkProperties so we never pick cellular or VPN interfaces
        val networks = cm.allNetworks
        for (network in networks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) {
                val linkProps = cm.getLinkProperties(network) ?: continue
                for (linkAddr in linkProps.linkAddresses) {
                    val addr = linkAddr.address
                    if (addr is Inet4Address && isUsableLanIpv4(addr)) {
                        return addr
                    }
                }
            }
        }
        return fallbackInterfaceIp()
    }

    private fun fallbackInterfaceIp(): Inet4Address? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, Inet4Address>>()

            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isPointToPoint) continue
                val name = iface.name.lowercase()
                // Skip VPN tunnels and cellular interfaces
                if (name.startsWith("tun") || name.startsWith("tap") ||
                    name.startsWith("ppp") || name.startsWith("rmnet") ||
                    name.startsWith("ccmni") || name.startsWith("dummy")
                ) continue

                val priority = when {
                    name.startsWith("wlan") || name.startsWith("wifi") -> 0
                    name.startsWith("ap") || name.startsWith("eth") -> 1
                    else -> 2
                }

                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && isUsableLanIpv4(addr)) {
                        candidates.add(priority to addr)
                    }
                }
            }

            candidates.minByOrNull { it.first }?.second
        } catch (e: Exception) {
            AppLogger.w("LocalIpProvider", "Failed enumerating network interfaces", e)
            null
        }
    }

    private fun isUsableLanIpv4(address: InetAddress): Boolean {
        return !address.isLoopbackAddress &&
            !address.isLinkLocalAddress &&
            !address.isMulticastAddress &&
            address.isSiteLocalAddress
    }
}
