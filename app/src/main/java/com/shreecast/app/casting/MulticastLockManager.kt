package com.shreecast.app.casting

import android.content.Context
import android.net.wifi.WifiManager
import com.shreecast.app.core.common.AppLogger
import java.util.concurrent.atomic.AtomicInteger

/**
 * Safely manages Android's WifiManager.MulticastLock for SSDP discovery.
 * Uses reference counting and guarantees release when discovery stops or errors out.
 */
class MulticastLockManager(context: Context) {

    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private var multicastLock: WifiManager.MulticastLock? = null
    private val refCount = AtomicInteger(0)

    @Synchronized
    fun acquire(): Boolean {
        val manager = wifiManager ?: return false
        return try {
            val lock = multicastLock ?: manager.createMulticastLock("ShreeCast_SSDP_Lock").apply {
                setReferenceCounted(false)
                multicastLock = this
            }
            if (!lock.isHeld) {
                lock.acquire()
                AppLogger.d("MulticastLock", "Acquired SSDP MulticastLock")
            }
            refCount.incrementAndGet()
            true
        } catch (e: SecurityException) {
            AppLogger.w("MulticastLock", "Missing permission for MulticastLock", e)
            false
        } catch (e: Exception) {
            AppLogger.w("MulticastLock", "Failed acquiring MulticastLock", e)
            false
        }
    }

    @Synchronized
    fun release() {
        val remaining = refCount.decrementAndGet().coerceAtLeast(0)
        refCount.set(remaining)
        if (remaining == 0) {
            forceRelease()
        }
    }

    @Synchronized
    fun forceRelease() {
        refCount.set(0)
        try {
            val lock = multicastLock
            if (lock != null && lock.isHeld) {
                lock.release()
                AppLogger.d("MulticastLock", "Released SSDP MulticastLock")
            }
        } catch (e: Exception) {
            AppLogger.w("MulticastLock", "Error releasing MulticastLock", e)
        }
    }
}
