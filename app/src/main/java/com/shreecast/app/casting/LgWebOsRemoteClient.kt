package com.shreecast.app.casting

import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight RFC 6455 WebSocket + LG webOS SSAP (port 3000) remote control client.
 * Allows real hardware remote commands (Power, D-Pad, Back, Home, Channel, Input, Keyboard)
 * on compatible LG webOS Smart TVs over the local WiFi LAN without requiring extra libraries.
 */
class LgWebOsRemoteClient {

    private val mutex = Mutex()
    private val msgCounter = AtomicInteger(1)

    @Volatile
    private var connectedHost: String? = null

    @Volatile
    private var ssapSocket: Socket? = null

    @Volatile
    private var ssapInput: BufferedInputStream? = null

    @Volatile
    private var ssapOutput: OutputStream? = null

    @Volatile
    private var pointerSocket: Socket? = null

    @Volatile
    private var pointerOutput: OutputStream? = null

    @Volatile
    private var clientKey: String? = null

    @Volatile
    var isPaired: Boolean = false
        private set

    suspend fun connectAndRegister(ipAddress: String, savedClientKey: String? = null): AppResult<String> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    if (isPaired && connectedHost == ipAddress && ssapSocket?.isConnected == true && ssapSocket?.isClosed == false) {
                        return@withLock AppResult.Success(clientKey.orEmpty())
                    }
                    disconnectLocked()

                    val socket = Socket()
                    socket.connect(InetSocketAddress(ipAddress, 3000), 3_500)
                    socket.soTimeout = 10_000
                    val input = BufferedInputStream(socket.getInputStream())
                    val output = socket.getOutputStream()

                    performWebSocketHandshake(ipAddress, 3000, "/", input, output)

                    ssapSocket = socket
                    ssapInput = input
                    ssapOutput = output
                    connectedHost = ipAddress

                    val keyToUse = savedClientKey ?: clientKey
                    val regPayload = buildRegisterPayload(keyToUse)
                    sendWebSocketText(output, regPayload.toString())

                    // Read registration response (tv may show Accept prompt first)
                    val deadline = System.currentTimeMillis() + 12_000L
                    while (System.currentTimeMillis() < deadline) {
                        val frame = readWebSocketText(input) ?: break
                        val json = runCatching { JSONObject(frame) }.getOrNull() ?: continue
                        val type = json.optString("type")
                        if (type == "registered") {
                            val newKey = json.optJSONObject("payload")?.optString("client-key").orEmpty()
                            if (newKey.isNotBlank()) clientKey = newKey
                            isPaired = true
                            // Try opening pointer input socket for D-Pad navigation
                            openPointerInputSocketLocked(ipAddress, input, output)
                            return@withLock AppResult.Success(clientKey.orEmpty())
                        } else if (type == "error") {
                            val errMsg = json.optString("error", "LG TV refused pairing")
                            disconnectLocked()
                            return@withLock AppResult.Error(errMsg, errorCode = "LG_PAIR_REJECTED")
                        }
                    }
                    disconnectLocked()
                    AppResult.Error(
                        "Timed out waiting for TV pairing acceptance on $ipAddress.",
                        errorCode = "LG_PAIR_TIMEOUT"
                    )
                } catch (e: Exception) {
                    AppLogger.w("LgWebOsClient", "SSAP connection failed for $ipAddress", e)
                    disconnectLocked()
                    AppResult.Error(
                        "LG TV control port (3000) not reachable on $ipAddress.",
                        e,
                        "LG_UNREACHABLE"
                    )
                }
            }
        }

    suspend fun sendCommand(uri: String, payload: JSONObject = JSONObject()): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val out = ssapOutput
                val inp = ssapInput
                if (!isPaired || out == null || inp == null || ssapSocket?.isClosed != false) {
                    return@withLock AppResult.Error("LG TV remote not paired.", errorCode = "NOT_PAIRED")
                }
                return@withLock try {
                    val reqId = "cmd_${msgCounter.getAndIncrement()}"
                    val req = JSONObject().apply {
                        put("id", reqId)
                        put("type", "request")
                        put("uri", uri)
                        put("payload", payload)
                    }
                    sendWebSocketText(out, req.toString())
                    val rawResp = readWebSocketText(inp)
                        ?: return@withLock AppResult.Error("LG TV closed the control connection.", errorCode = "LG_CLOSED")
                    val json = runCatching { JSONObject(rawResp) }.getOrNull()
                    if (json != null) {
                        val type = json.optString("type")
                        if (type == "error") {
                            val errMsg = json.optString("error", "LG TV rejected command")
                            return@withLock AppResult.Error(errMsg, errorCode = "LG_CMD_ERROR")
                        }
                        val payloadObj = json.optJSONObject("payload")
                        if (payloadObj != null && payloadObj.has("returnValue") && !payloadObj.optBoolean("returnValue", true)) {
                            val errorText = payloadObj.optString("errorText", "Command not supported by LG TV")
                            return@withLock AppResult.Error(errorText, errorCode = "LG_CMD_REJECTED")
                        }
                    }
                    AppResult.Success(Unit)
                } catch (e: Exception) {
                    AppLogger.w("LgWebOsClient", "SSAP command failed: $uri", e)
                    disconnectLocked()
                    AppResult.Error("Failed sending command to LG TV.", e, "LG_CMD_FAILED")
                }
            }
        }

    suspend fun sendButton(buttonName: String): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val out = pointerOutput
                if (!isPaired || out == null || pointerSocket?.isClosed != false) {
                    return@withLock AppResult.Error(
                        "Pointer navigation socket not active. Pair with an LG webOS TV first.",
                        errorCode = "POINTER_NOT_READY"
                    )
                }
                return@withLock try {
                    val frameText = "type:button\nname:$buttonName\n\n"
                    sendWebSocketText(out, frameText)
                    AppResult.Success(Unit)
                } catch (e: Exception) {
                    AppLogger.w("LgWebOsClient", "Pointer button $buttonName failed", e)
                    AppResult.Error("Failed sending remote key $buttonName.", e, "POINTER_FAILED")
                }
            }
        }

    suspend fun sendTextInput(text: String): AppResult<Unit> =
        sendCommand(
            uri = "ssap://com.webos.service.ime/insertText",
            payload = JSONObject().put("text", text).put("replace", 0)
        )

    suspend fun disconnect() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                disconnectLocked()
            }
        }
    }

    private fun openPointerInputSocketLocked(
        ipAddress: String,
        ssapIn: BufferedInputStream,
        ssapOut: OutputStream
    ) {
        try {
            val req = JSONObject().apply {
                put("id", "ptr_${msgCounter.getAndIncrement()}")
                put("type", "request")
                put("uri", "ssap://com.webos.service.networkinput/getPointerInputSocket")
            }
            sendWebSocketText(ssapOut, req.toString())
            val respRaw = readWebSocketText(ssapIn) ?: return
            val resp = JSONObject(respRaw)
            val socketPath = resp.optJSONObject("payload")?.optString("socketPath").orEmpty()
            if (socketPath.isBlank()) return

            val pathOnly = socketPath.substringAfter("://$ipAddress:3000", "/resources/pointer")
                .let { if (it.startsWith("/")) it else "/$it" }
            val pSocket = Socket()
            pSocket.connect(InetSocketAddress(ipAddress, 3000), 3_000)
            pSocket.soTimeout = 10_000
            val pIn = BufferedInputStream(pSocket.getInputStream())
            val pOut = pSocket.getOutputStream()
            performWebSocketHandshake(ipAddress, 3000, pathOnly, pIn, pOut)
            pointerSocket = pSocket
            pointerOutput = pOut
        } catch (e: Exception) {
            AppLogger.w("LgWebOsClient", "Pointer socket setup skipped", e)
        }
    }

    private fun disconnectLocked() {
        isPaired = false
        connectedHost = null
        runCatching { pointerSocket?.close() }
        runCatching { ssapSocket?.close() }
        pointerSocket = null
        pointerOutput = null
        ssapSocket = null
        ssapInput = null
        ssapOutput = null
    }

    private fun buildRegisterPayload(existingKey: String?): JSONObject {
        val permissions = JSONArray(
            listOf(
                "LAUNCH",
                "LAUNCH_WEBAPP",
                "CONTROL_AUDIO",
                "CONTROL_DISPLAY",
                "CONTROL_INPUT_JOYSTICK",
                "CONTROL_INPUT_MEDIA_PLAYBACK",
                "CONTROL_INPUT_TV",
                "CONTROL_POWER",
                "READ_INSTALLED_APPS",
                "CONTROL_INPUT_TEXT",
                "CONTROL_MOUSE_AND_KEYBOARD"
            )
        )
        val manifest = JSONObject().apply {
            put("manifestVersion", 1)
            put("appVersion", "1.0.0")
            put("permissions", permissions)
        }
        val payload = JSONObject().apply {
            put("forcePairing", false)
            put("pairingType", "PROMPT")
            put("manifest", manifest)
            if (!existingKey.isNullOrBlank()) {
                put("client-key", existingKey)
            }
        }
        return JSONObject().apply {
            put("id", "reg_${msgCounter.getAndIncrement()}")
            put("type", "register")
            put("payload", payload)
        }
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
            ?: throw IllegalStateException("Empty WebSocket handshake response")
        if (!status.contains("101")) {
            throw IllegalStateException("WebSocket upgrade failed: $status")
        }
        var acceptHeader: String? = null
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Sec-WebSocket-Accept:", ignoreCase = true)) {
                acceptHeader = line.substringAfter(':').trim()
            }
        }
        val expectedAccept = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1")
                .digest((wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(StandardCharsets.US_ASCII))
        )
        if (acceptHeader != null && acceptHeader != expectedAccept) {
            throw IllegalStateException("Invalid Sec-WebSocket-Accept header")
        }
    }

    private fun sendWebSocketText(output: OutputStream, text: String) {
        val payload = text.toByteArray(StandardCharsets.UTF_8)
        val mask = ByteArray(4)
        SecureRandom().nextBytes(mask)
        val header = ByteArrayOutputStream()
        header.write(0x81) // FIN + text frame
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

    private fun readWebSocketText(input: BufferedInputStream): String? {
        while (true) {
            val b0 = input.read()
            if (b0 == -1) return null
            val b1 = input.read()
            if (b1 == -1) return null

            val opcode = b0 and 0x0F
            val isMasked = (b1 and 0x80) != 0
            var length = (b1 and 0x7F).toLong()
            if (length == 126L) {
                length = ((input.read() shl 8) or input.read()).toLong()
            } else if (length == 127L) {
                var l = 0L
                repeat(8) {
                    l = (l shl 8) or (input.read().toLong() and 0xFFL)
                }
                length = l
            }
            val mask = if (isMasked) {
                ByteArray(4).also { readExact(input, it) }
            } else null

            val payload = ByteArray(length.toInt().coerceAtLeast(0))
            readExact(input, payload)
            if (mask != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                }
            }
            when (opcode) {
                0x8 -> return null // Close
                0x9, 0xA -> continue // Ping/Pong
                else -> return String(payload, StandardCharsets.UTF_8)
            }
        }
    }

    private fun readExact(input: InputStream, dest: ByteArray) {
        var offset = 0
        while (offset < dest.size) {
            val n = input.read(dest, offset, dest.size - offset)
            if (n <= 0) break
            offset += n
        }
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
