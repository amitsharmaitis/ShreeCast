package com.shreecast.app

import com.shreecast.app.domain.model.QrCodeParser
import com.shreecast.app.domain.model.QrScanResult
import com.shreecast.app.domain.model.WifiSecurity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeParserTest {

    @Test
    fun `parses WPA Wi-Fi QR code with escaped characters`() {
        val result = QrCodeParser.parse("WIFI:T:WPA;S:Office\\;Main;P:pass\\:123\\;;H:true;;")
        assertTrue(result is QrScanResult.WifiConfig)
        val wifi = result as QrScanResult.WifiConfig
        assertEquals("Office;Main", wifi.ssid)
        assertEquals(WifiSecurity.WPA, wifi.security)
        assertEquals("pass:123;", wifi.password)
        assertEquals(true, wifi.hidden)
    }

    @Test
    fun `parses open Wi-Fi QR code without password`() {
        val result = QrCodeParser.parse("WIFI:T:nopass;S:GuestRoom;;")
        assertTrue(result is QrScanResult.WifiConfig)
        val wifi = result as QrScanResult.WifiConfig
        assertEquals("GuestRoom", wifi.ssid)
        assertEquals(WifiSecurity.NOPASS, wifi.security)
        assertEquals("", wifi.password)
    }

    @Test
    fun `parses shreecast pair URI`() {
        val result = QrCodeParser.parse(
            "shreecast://pair?ip=192.168.1.45&port=1932&name=%5BLG%5D%20webOS%20TV&udn=uuid:lg-1234"
        )
        assertTrue(result is QrScanResult.TvPairing)
        val tv = result as QrScanResult.TvPairing
        assertEquals("192.168.1.45", tv.ipAddress)
        assertEquals(1932, tv.port)
        assertEquals("[LG] webOS TV", tv.friendlyName)
        assertEquals("uuid:lg-1234", tv.udn)
    }

    @Test
    fun `parses HTTP UPnP descriptor URL`() {
        val result = QrCodeParser.parse("http://192.168.0.22:1940/MediaRenderer.xml")
        assertTrue(result is QrScanResult.TvPairing)
        val tv = result as QrScanResult.TvPairing
        assertEquals("192.168.0.22", tv.ipAddress)
        assertEquals(1940, tv.port)
        assertEquals("http://192.168.0.22:1940/MediaRenderer.xml", tv.descriptorUrl)
    }

    @Test
    fun `parses JSON and bare IP port payloads`() {
        val jsonRes = QrCodeParser.parse("""{"ip":"10.0.0.15","port":8008,"name":"Studio TV"}""")
        assertTrue(jsonRes is QrScanResult.TvPairing)
        val jsonTv = jsonRes as QrScanResult.TvPairing
        assertEquals("10.0.0.15", jsonTv.ipAddress)
        assertEquals(8008, jsonTv.port)
        assertEquals("Studio TV", jsonTv.friendlyName)

        val bareRes = QrCodeParser.parse("192.168.1.99:1452")
        assertTrue(bareRes is QrScanResult.TvPairing)
        val bareTv = bareRes as QrScanResult.TvPairing
        assertEquals("192.168.1.99", bareTv.ipAddress)
        assertEquals(1452, bareTv.port)
    }

    @Test
    fun `rejects empty and unsupported QR payloads`() {
        assertTrue(QrCodeParser.parse("") is QrScanResult.Invalid)
        assertTrue(QrCodeParser.parse("WIFI:T:WPA;P:secret;;") is QrScanResult.Invalid)
        assertTrue(QrCodeParser.parse("hello world") is QrScanResult.Invalid)
    }
}
