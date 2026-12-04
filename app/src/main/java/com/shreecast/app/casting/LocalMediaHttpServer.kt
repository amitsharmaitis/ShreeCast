package com.shreecast.app.casting

import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.LocalIpProvider
import com.shreecast.app.domain.model.MediaItem
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class LiveStreamEndpoints(
    val mjpegUrl: String,
    val snapshotUrl: String,
    val browserViewerUrl: String
)

/**
 * Lightweight, LAN-only temporary HTTP/1.1 media server for DLNA TV streaming.
 * - Binds strictly to the active WiFi LAN interface (never localhost-only or cellular/VPN).
 * - Exposes only the single currently selected media under an unpredictable 128-bit token path.
 * - Supports file URI byte-range streaming, cached byte payloads, and live MJPEG/HTML streams.
 */
class LocalMediaHttpServer(
    private val localIpProvider: LocalIpProvider,
    private val streamHandler: MediaStreamHandler
) {
    private enum class ServerMode {
        NONE,
        MEDIA_URI,
        RAW_BYTES,
        LIVE_STREAM
    }

    private val isRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var clientExecutor: ExecutorService? = null

    @Volatile
    private var mode: ServerMode = ServerMode.NONE

    @Volatile
    private var activeMedia: MediaItem? = null

    @Volatile
    private var activeTokenPath: String? = null

    @Volatile
    private var activeRawBytes: ByteArray? = null

    @Volatile
    private var activeRawMime: String = "image/jpeg"

    @Volatile
    private var liveToken: String? = null

    @Volatile
    private var liveStreamTitle: String = "ShreeCast Live"

    @Volatile
    private var latestLiveFrame: ByteArray? = null

    @Volatile
    private var liveFrameSeq: Long = 0L

    private val liveFrameLock = Object()

    @Volatile
    private var boundHostAddress: String? = null

    @Volatile
    private var boundPort: Int = -1

    fun startForMedia(media: MediaItem): AppResult<String> {
        stop()

        val lanAddress = localIpProvider.getWifiLanIpAddress()
            ?: return AppResult.Error(
                message = "No active WiFi LAN IP address available.",
                errorCode = "NO_LAN_IP"
            )

        val token = generateRandomToken()
        val extSuffix = if (media.extension.isNotBlank()) ".${media.extension}" else ""
        val tokenPath = "/media/$token$extSuffix"

        return try {
            val socket = createLanServerSocket(lanAddress)
            serverSocket = socket
            boundHostAddress = lanAddress.hostAddress
            boundPort = socket.localPort
            mode = ServerMode.MEDIA_URI
            activeMedia = media
            activeTokenPath = tokenPath
            isRunning.set(true)

            startAcceptLoop(socket)

            val url = "http://${lanAddress.hostAddress}:${socket.localPort}$tokenPath"
            AppLogger.i("LocalMediaHttpServer", "Started LAN media server on port ${socket.localPort}")
            AppResult.Success(url)
        } catch (e: Exception) {
            AppLogger.e("LocalMediaHttpServer", "Failed to start HTTP server", e)
            stop()
            AppResult.Error("Unable to bind local HTTP media server.", e, "MEDIA_SERVER_START_FAILED")
        }
    }

    fun startForBytes(
        bytes: ByteArray,
        mimeType: String,
        extension: String = "jpg"
    ): AppResult<String> {
        stop()

        val lanAddress = localIpProvider.getWifiLanIpAddress()
            ?: return AppResult.Error(
                message = "No active WiFi LAN IP address available.",
                errorCode = "NO_LAN_IP"
            )

        val token = generateRandomToken()
        val extSuffix = if (extension.isNotBlank()) ".${extension.trimStart('.')}" else ""
        val tokenPath = "/media/$token$extSuffix"

        return try {
            val socket = createLanServerSocket(lanAddress)
            serverSocket = socket
            boundHostAddress = lanAddress.hostAddress
            boundPort = socket.localPort
            mode = ServerMode.RAW_BYTES
            activeRawBytes = bytes
            activeRawMime = mimeType
            activeTokenPath = tokenPath
            isRunning.set(true)

            startAcceptLoop(socket)

            val url = "http://${lanAddress.hostAddress}:${socket.localPort}$tokenPath"
            AppLogger.i("LocalMediaHttpServer", "Started LAN relay server on port ${socket.localPort}")
            AppResult.Success(url)
        } catch (e: Exception) {
            AppLogger.e("LocalMediaHttpServer", "Failed to start relay HTTP server", e)
            stop()
            AppResult.Error("Unable to bind local HTTP relay server.", e, "MEDIA_SERVER_START_FAILED")
        }
    }

    fun startLiveMjpegServer(streamTitle: String = "ShreeCast Live"): AppResult<LiveStreamEndpoints> {
        stop()

        val lanAddress = localIpProvider.getWifiLanIpAddress()
            ?: return AppResult.Error(
                message = "No active WiFi LAN IP address available.",
                errorCode = "NO_LAN_IP"
            )

        val token = generateRandomToken()

        return try {
            val socket = createLanServerSocket(lanAddress)
            serverSocket = socket
            boundHostAddress = lanAddress.hostAddress
            boundPort = socket.localPort
            mode = ServerMode.LIVE_STREAM
            liveToken = token
            liveStreamTitle = streamTitle
            latestLiveFrame = null
            liveFrameSeq = 0L
            isRunning.set(true)

            startAcceptLoop(socket)

            val base = "http://${lanAddress.hostAddress}:${socket.localPort}"
            AppLogger.i("LocalMediaHttpServer", "Started live MJPEG server on port ${socket.localPort}")
            AppResult.Success(
                LiveStreamEndpoints(
                    mjpegUrl = "$base/live/$token.mjpg",
                    snapshotUrl = "$base/live/$token.jpg",
                    browserViewerUrl = "$base/watch/$token"
                )
            )
        } catch (e: Exception) {
            AppLogger.e("LocalMediaHttpServer", "Failed to start live MJPEG server", e)
            stop()
            AppResult.Error("Unable to bind local live stream server.", e, "LIVE_SERVER_START_FAILED")
        }
    }

    fun pushLiveJpegFrame(jpegBytes: ByteArray) {
        if (!isRunning.get() || mode != ServerMode.LIVE_STREAM) return
        synchronized(liveFrameLock) {
            latestLiveFrame = jpegBytes
            liveFrameSeq++
            liveFrameLock.notifyAll()
        }
    }

    private fun startAcceptLoop(socket: ServerSocket) {
        val executor = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "ShreeCast-HttpWorker").apply { isDaemon = true }
        }
        clientExecutor = executor

        acceptThread = Thread({
            acceptLoop(socket, executor)
        }, "ShreeCast-HttpAccept").apply {
            isDaemon = true
            start()
        }
    }

    private fun createLanServerSocket(lanAddress: InetAddress): ServerSocket {
        // Port 0 asks the OS for an ephemeral free port, eliminating port-conflict failures
        return ServerSocket(0, 16, lanAddress).apply {
            reuseAddress = true
        }
    }

    private fun acceptLoop(server: ServerSocket, executor: ExecutorService) {
        while (isRunning.get() && !server.isClosed) {
            try {
                val client = server.accept()
                executor.execute { handleClientSocket(client) }
            } catch (_: SocketException) {
                // Expected when stop() closes serverSocket
                break
            } catch (e: IOException) {
                if (isRunning.get()) {
                    AppLogger.w("LocalMediaHttpServer", "Accept loop error", e)
                }
            }
        }
    }

    private fun handleClientSocket(client: Socket) {
        try {
            client.soTimeout = if (mode == ServerMode.LIVE_STREAM) 30_000 else 15_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val path = parts[1]

            var rangeHeader: String? = null
            while (true) {
                val headerLine = reader.readLine() ?: break
                if (headerLine.isEmpty()) break
                if (headerLine.startsWith("Range:", ignoreCase = true)) {
                    rangeHeader = headerLine.substringAfter(':').trim()
                }
            }

            when (mode) {
                ServerMode.MEDIA_URI -> {
                    val media = activeMedia ?: return
                    val expectedPath = activeTokenPath ?: return
                    streamHandler.handleRequest(
                        method = method,
                        requestPath = path,
                        rangeHeader = rangeHeader,
                        expectedTokenPath = expectedPath,
                        mediaUri = media.uri,
                        mimeType = media.mimeType,
                        knownSizeBytes = media.sizeBytes,
                        outputStream = client.getOutputStream()
                    )
                }

                ServerMode.RAW_BYTES -> {
                    val bytes = activeRawBytes ?: return
                    val expectedPath = activeTokenPath ?: return
                    serveRawBytes(
                        method = method,
                        requestPath = path,
                        rangeHeader = rangeHeader,
                        expectedPath = expectedPath,
                        bytes = bytes,
                        mimeType = activeRawMime,
                        outputStream = client.getOutputStream()
                    )
                }

                ServerMode.LIVE_STREAM -> {
                    val token = liveToken ?: return
                    handleLiveRequest(method, path, token, client.getOutputStream())
                }

                ServerMode.NONE -> Unit
            }
        } catch (e: IOException) {
            AppLogger.d("LocalMediaHttpServer", "Client socket closed: ${e.message}")
        } finally {
            try {
                client.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun serveRawBytes(
        method: String,
        requestPath: String,
        rangeHeader: String?,
        expectedPath: String,
        bytes: ByteArray,
        mimeType: String,
        outputStream: OutputStream
    ) {
        val out = BufferedOutputStream(outputStream, 64 * 1024)
        if (method != "GET" && method != "HEAD") {
            writeSimpleResponse(out, 405, "Method Not Allowed", "text/plain", "405 Method Not Allowed".toByteArray())
            return
        }
        val cleanPath = requestPath.substringBefore('?')
        if (cleanPath != expectedPath) {
            writeSimpleResponse(out, 404, "Not Found", "text/plain", "404 Not Found".toByteArray())
            return
        }

        val total = bytes.size.toLong()
        val range = HttpRangeParser.parse(rangeHeader, total)
        when (range) {
            ByteRangeResult.Unsatisfiable -> {
                val headers = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nConnection: close\r\n\r\n"
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                out.flush()
            }
            is ByteRangeResult.Valid -> {
                val endIdx = range.endInclusive.toInt()
                val startIdx = range.start.toInt()
                val len = (endIdx - startIdx) + 1
                val headers = buildString {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Type: $mimeType\r\n")
                    append("Content-Length: $len\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Range: bytes $startIdx-$endIdx/$total\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                if (method != "HEAD") {
                    out.write(bytes, startIdx, len)
                }
                out.flush()
            }
            ByteRangeResult.FullContent -> {
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mimeType\r\n")
                    append("Content-Length: $total\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                if (method != "HEAD") {
                    out.write(bytes)
                }
                out.flush()
            }
        }
    }

    private fun handleLiveRequest(
        method: String,
        requestPath: String,
        token: String,
        outputStream: OutputStream
    ) {
        val out = BufferedOutputStream(outputStream, 64 * 1024)
        val cleanPath = requestPath.substringBefore('?')

        when (cleanPath) {
            "/live/$token.jpg" -> {
                val frame = latestLiveFrame
                if (frame == null) {
                    writeSimpleResponse(out, 503, "Service Unavailable", "text/plain", "Waiting for frame".toByteArray())
                    return
                }
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: image/jpeg\r\n")
                    append("Content-Length: ${frame.size}\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                if (method != "HEAD") {
                    out.write(frame)
                }
                out.flush()
            }

            "/live/$token.mjpg" -> {
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: multipart/x-mixed-replace; boundary=shreecastframe\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("Pragma: no-cache\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                out.flush()
                if (method == "HEAD") return

                var lastSentSeq = -1L
                while (isRunning.get() && mode == ServerMode.LIVE_STREAM) {
                    var frameToSend: ByteArray? = null
                    synchronized(liveFrameLock) {
                        while (isRunning.get() &&
                            mode == ServerMode.LIVE_STREAM &&
                            (latestLiveFrame == null || liveFrameSeq == lastSentSeq)
                        ) {
                            try {
                                liveFrameLock.wait(500L)
                            } catch (_: InterruptedException) {
                                return
                            }
                        }
                        if (isRunning.get() && mode == ServerMode.LIVE_STREAM) {
                            frameToSend = latestLiveFrame
                            lastSentSeq = liveFrameSeq
                        }
                    }

                    val frame = frameToSend ?: break
                    val partHeader = buildString {
                        append("--shreecastframe\r\n")
                        append("Content-Type: image/jpeg\r\n")
                        append("Content-Length: ${frame.size}\r\n\r\n")
                    }
                    out.write(partHeader.toByteArray(StandardCharsets.US_ASCII))
                    out.write(frame)
                    out.write("\r\n".toByteArray(StandardCharsets.US_ASCII))
                    out.flush()
                }
            }

            "/watch/$token" -> {
                val escapedTitle = liveStreamTitle
                    .replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                val html = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <title>$escapedTitle</title>
                      <style>
                        html, body {
                          margin: 0; padding: 0; width: 100%; height: 100%;
                          background: #080B12; color: #FFFFFF; font-family: sans-serif;
                          display: flex; align-items: center; justify-content: center;
                          overflow: hidden;
                        }
                        img {
                          max-width: 100vw; max-height: 100vh; object-fit: contain;
                        }
                        .badge {
                          position: fixed; top: 14px; left: 16px;
                          background: rgba(14,18,27,0.75); border: 1px solid rgba(255,255,255,0.12);
                          padding: 6px 12px; border-radius: 10px; font-size: 13px; color: #9CA3AF;
                        }
                      </style>
                    </head>
                    <body>
                      <div class="badge">$escapedTitle</div>
                      <img src="/live/$token.mjpg" alt="$escapedTitle" />
                    </body>
                    </html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                writeSimpleResponse(out, 200, "OK", "text/html; charset=utf-8", html)
            }

            else -> {
                writeSimpleResponse(out, 404, "Not Found", "text/plain", "404 Not Found".toByteArray())
            }
        }
    }

    private fun writeSimpleResponse(
        out: BufferedOutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray
    ) {
        val headers = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    fun isActive(): Boolean = isRunning.get() && serverSocket?.isClosed == false

    fun stop() {
        isRunning.set(false)
        mode = ServerMode.NONE
        activeMedia = null
        activeTokenPath = null
        activeRawBytes = null
        liveToken = null
        latestLiveFrame = null
        boundHostAddress = null
        boundPort = -1

        synchronized(liveFrameLock) {
            liveFrameLock.notifyAll()
        }

        try {
            serverSocket?.close()
        } catch (_: IOException) {
        } finally {
            serverSocket = null
        }

        try {
            clientExecutor?.shutdownNow()
        } catch (_: Exception) {
        } finally {
            clientExecutor = null
        }

        acceptThread = null
        AppLogger.i("LocalMediaHttpServer", "Stopped local HTTP media server")
    }

    private fun generateRandomToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
