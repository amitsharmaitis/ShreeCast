package com.shreecast.app.casting

import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64

/**
 * Lightweight RFC 6455 WebSocket remote client for Samsung Smart TVs (Tizen 2016+, port 8001).
 * Sends real ms.remote.control Key events over the local Wi-Fi LAN.
 */
class SamsungTizenRemoteClient {

    private val mutex = Mutex()

    @Volatile
    private var connectedHost: String? = null

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var input: BufferedInputStream? = null

    @Volatile
    private var output: OutputStream? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    suspend fun connect(ipAddress: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                if (isConnected && connectedHost == ipAddress && socket?.isClosed == false) {
                    return@withLock AppResult.Success(Unit)
                }
                disconnectLocked()

                val sock = Socket()
                sock.connect(InetSocketAddress(ipAddress, 8001), 3_000)
                sock.soTimeout = 8_000
                val inp = BufferedInputStream(sock.getInputStream())
                val out = sock.getOutputStream()

                val appNameB64 = Base64.getEncoder().encodeToString("ShreeCast".toByteArray(StandardCharsets.UTF_8))
                val path = "/api/v2/channels/samsung.remote.control?name=$appNameB64"
                performWebSocketHandshake(ipAddress, 8001, path, inp, out)

                socket = sock
                input = inp
                output = out
                connectedHost = ipAddress
                isConnected = true
                AppResult.Success(Unit)
            } catch (e: Exception) {
                AppLogger.w("SamsungTizenClient", "Port 8001 handshake failed for $ipAddress", e)
                disconnectLocked()
                AppResult.Error(
                    "Samsung TV remote port (8001) not reachable on $ipAddress.",
                    e,
                    "SAMSUNG_UNREACHABLE"
                )
            }
        }
    }

    suspend fun sendKey(keyCode: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val out = output
            if (!isConnected || out == null || socket?.isClosed != false) {
                return@withLock AppResult.Error("Samsung TV remote not connected.", errorCode = "NOT_CONNECTED")
            }
            return@withLock try {
                val params = JSONObject().apply {
                    put("Cmd", "Click")
                    put("DataOfCmd", keyCode)
                    put("Option", "false")
                    put("TypeOfRemote", "SendRemoteKey")
                }
                val payload = JSONObject().apply {
                    put("method", "ms.remote.control")
                    put("params", params)
                }
                sendWebSocketText(out, payload.toString())
                AppResult.Success(Unit)
            } catch (e: Exception) {
                AppLogger.w("SamsungTizenClient", "Failed sending Samsung key $keyCode", e)
                disconnectLocked()
                AppResult.Error("Failed sending remote command to Samsung TV.", e, "SAMSUNG_CMD_FAILED")
            }
        }
    }

    suspend fun disconnect() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                disconnectLocked()
            }
        }
    }

    private fun disconnectLocked() {
        isConnected = false
        connectedHost = null
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    private fun performWebSocketHandshake(
        host: String,
        port: Int,
        path: String,
        input: BufferedInputStream,
        output: OutputStream
    ) {
        val keyBytes = ByteArray(16)
        SecureRandom().nextBytes(keyBytes)
        val wsKey = Base64.getEncoder().encodeToString(keyBytes)
        val req = buildString {
            append("GET $path HTTP/1.1\r\n")
            append("Host: $host:$port\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: $wsKey\r\n")
            append("Sec-WebSocket-Version: 13\r\n\r\n")
        }
        output.write(req.toByteArray(StandardCharsets.US_ASCII))
        output.flush()

        val status = readAsciiLine(input)
            ?: throw IllegalStateException("Empty Samsung WebSocket handshake response")
        if (!status.contains("101")) {
            throw IllegalStateException("Samsung WebSocket upgrade failed: $status")
        }
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
        }
    }

    private fun sendWebSocketText(output: OutputStream, text: String) {
        val payload = text.toByteArray(StandardCharsets.UTF_8)
        val mask = ByteArray(4)
        SecureRandom().nextBytes(mask)
        val header = ByteArrayOutputStream()
        header.write(0x81)
        when {
            payload.size <= 125 -> header.write(0x80 or payload.size)
            payload.size <= 65535 -> {
                header.write(0x80 or 126)
                header.write((payload.size ushr 8) and 0xFF)
                header.write(payload.size and 0xFF)
            }
            else -> {
                header.write(0x80 or 127)
                val len = payload.size.toLong()
                for (shift in 56 downTo 0 step 8) {
                    header.write(((len ushr shift) and 0xFFL).toInt())
                }
            }
        }
        header.write(mask)
        val masked = ByteArray(payload.size)
        for (i in payload.indices) {
            masked[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        output.write(header.toByteArray())
        output.write(masked)
        output.flush()
    }

    private fun readAsciiLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var prev = -1
        var any = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (any) buf.toString(StandardCharsets.ISO_8859_1.name()) else null
            any = true
            if (b == '\n'.code) {
                val arr = buf.toByteArray()
                val len = if (prev == '\r'.code && arr.isNotEmpty()) arr.size - 1 else arr.size
                return String(arr, 0, len, StandardCharsets.ISO_8859_1)
            }
            buf.write(b)
            prev = b
        }
    }
}
