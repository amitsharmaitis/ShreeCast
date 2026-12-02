package com.shreecast.app

import com.shreecast.app.casting.DeviceDeduplicator
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.DeviceCapabilities
import com.shreecast.app.domain.model.DeviceConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceDeduplicationTest {

    private fun sampleDevice(
        udn: String,
        name: String,
        status: DeviceConnectionStatus = DeviceConnectionStatus.DISCOVERED
    ) = CastDevice(
        udn = udn,
        friendlyName = name,
        ipAddress = "192.168.1.45",
        capabilities = DeviceCapabilities(hasAvTransport = true),
        connectionStatus = status
    )

    @Test
    fun `mergeDevice prevents duplicate UDN advertisements and sorts alphabetically`() {
        val initial = listOf(
            sampleDevice("uuid:tv-2", "Samsung 7 Series"),
            sampleDevice("uuid:tv-1", "LG WebOS TV")
        )
        val duplicateSamsung = sampleDevice("uuid:tv-2", "Samsung 7 Series")

        val merged = DeviceDeduplicator.mergeDevice(initial, duplicateSamsung)

        assertEquals(2, merged.size)
        assertEquals("LG WebOS TV", merged[0].friendlyName)
        assertEquals("Samsung 7 Series", merged[1].friendlyName)
    }

    @Test
    fun `mergeDevice preserves CONNECTED status on re-advertisement`() {
        val connected = sampleDevice("uuid:tv-1", "Living Room TV", DeviceConnectionStatus.CONNECTED)
        val reAdvertised = sampleDevice("uuid:tv-1", "Living Room TV", DeviceConnectionStatus.DISCOVERED)

        val merged = DeviceDeduplicator.mergeDevice(listOf(connected), reAdvertised)

        assertEquals(1, merged.size)
        assertEquals(DeviceConnectionStatus.CONNECTED, merged.first().connectionStatus)
    }

    @Test
    fun `removeDevice removes matching UDN only`() {
        val list = listOf(
            sampleDevice("uuid:tv-1", "TV One"),
            sampleDevice("uuid:tv-2", "TV Two")
        )

        val updated = DeviceDeduplicator.removeDevice(list, "uuid:tv-1")

        assertEquals(1, updated.size)
        assertEquals("uuid:tv-2", updated.first().udn)
    }
}
