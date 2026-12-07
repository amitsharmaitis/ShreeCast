package com.shreecast.app.casting

import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.LocalIpProvider
import com.shreecast.app.domain.model.MediaItem
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LiveStreamEndpoints(
    val mjpegUrl: String,
    val snapshotUrl: String,
    val browserViewerUrl: String,
    val tsUrl: String = "",
    val hlsUrl: String = ""
)

data class LiveStreamStats(
    val activeVideoClients: Int = 0,
    val totalBytesServed: Long = 0L,
    val lastClientAccessMs: Long = 0L,
    val lastServedPath: String? = null
)

/**
 * Lightweight, LAN-only temporary HTTP/1.1 media server for DLNA TV streaming.
 * - Binds strictly to the active WiFi LAN interface (never localhost-only or cellular/VPN).
 * - Exposes only the single currently selected media under an unpredictable 128-bit token path.
 * - Supports file URI byte-range streaming, cached byte payloads, and live MPEG-TS/HLS/MJPEG/HTML streams.
 */
class LocalMediaHttpServer(
    private val localIpProvider: LocalIpProvider,
    private val streamHandler: MediaStreamHandler
) {
    private enum class ServerMode {
        NONE,
        MEDIA_URI,
        RAW_BYTES,
        LOCAL_FILE,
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
    private var activeLocalFile: File? = null

    @Volatile
    private var activeLocalFileMime: String = "video/mp4"

    @Volatile
    private var liveToken: String? = null

    @Volatile
    private var liveStreamTitle: String = "ShreeCast Live"

    @Volatile
    private var latestLiveFrame: ByteArray? = null

    @Volatile
    private var liveFrameSeq: Long = 0L

    @Volatile
    private var liveMuxer: MpegTsMuxer? = null

    @Volatile
    private var onLiveClientJoined: (() -> Unit)? = null

    private val liveFrameLock = Object()

    private val activeClientCount = AtomicInteger(0)
    private val bytesServedCounter = AtomicLong(0L)
    private val lastAccessCounter = AtomicLong(0L)
    private val _liveStats = MutableStateFlow(LiveStreamStats())
    val liveStats: StateFlow<LiveStreamStats> = _liveStats.asStateFlow()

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

    fun startForFile(
        file: File,
        mimeType: String = "video/mp4",
        extension: String = "mp4"
    ): AppResult<String> {
        stop()

        if (!file.exists() || file.length() <= 0L) {
            return AppResult.Error(
                message = "Converted media file is unavailable.",
                errorCode = "FILE_UNAVAILABLE"
            )
        }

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
            mode = ServerMode.LOCAL_FILE
            activeLocalFile = file
            activeLocalFileMime = mimeType
            activeTokenPath = tokenPath
            isRunning.set(true)

            startAcceptLoop(socket)

            val url = "http://${lanAddress.hostAddress}:${socket.localPort}$tokenPath"
            AppLogger.i("LocalMediaHttpServer", "Started LAN transcoded file server on port ${socket.localPort}")
            AppResult.Success(url)
        } catch (e: Exception) {
            AppLogger.e("LocalMediaHttpServer", "Failed to start file HTTP server", e)
            stop()
            AppResult.Error("Unable to bind local file server.", e, "MEDIA_SERVER_START_FAILED")
        }
    }

    fun startLiveMjpegServer(streamTitle: String = "ShreeCast Live"): AppResult<LiveStreamEndpoints> =
        startLiveStreamServer(streamTitle = streamTitle, muxer = null, onTsClientConnected = null)

    fun startLiveVideoServer(
        streamTitle: String = "ShreeCast Live",
        muxer: MpegTsMuxer,
        onTsClientConnected: () -> Unit = {}
    ): AppResult<LiveStreamEndpoints> =
        startLiveStreamServer(
            streamTitle = streamTitle,
            muxer = muxer,
            onTsClientConnected = onTsClientConnected
        )

    private fun startLiveStreamServer(
        streamTitle: String,
        muxer: MpegTsMuxer?,
        onTsClientConnected: (() -> Unit)?
    ): AppResult<LiveStreamEndpoints> {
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
            liveMuxer = muxer
            onLiveClientJoined = onTsClientConnected
            resetLiveStats()
            isRunning.set(true)

            startAcceptLoop(socket)

            val base = "http://${lanAddress.hostAddress}:${socket.localPort}"
            AppLogger.i(
                "LocalMediaHttpServer",
                "Started live server (muxer=${muxer != null}) on port ${socket.localPort}"
            )
            AppResult.Success(
                LiveStreamEndpoints(
                    mjpegUrl = "$base/live/$token.mjpg",
                    snapshotUrl = "$base/live/$token.jpg",
                    browserViewerUrl = "$base/watch/$token",
                    tsUrl = if (muxer != null) "$base/live/$token.ts" else "",
                    hlsUrl = if (muxer != null) "$base/live/$token.m3u8" else ""
                )
            )
        } catch (e: Exception) {
            AppLogger.e("LocalMediaHttpServer", "Failed to start live stream server", e)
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

                ServerMode.LOCAL_FILE -> {
                    val file = activeLocalFile ?: return
                    val expectedPath = activeTokenPath ?: return
                    serveLocalFile(
                        method = method,
                        requestPath = path,
                        rangeHeader = rangeHeader,
                        expectedPath = expectedPath,
                        file = file,
                        mimeType = activeLocalFileMime,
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

    private fun serveLocalFile(
        method: String,
        requestPath: String,
        rangeHeader: String?,
        expectedPath: String,
        file: File,
        mimeType: String,
        outputStream: OutputStream
    ) {
        val out = BufferedOutputStream(outputStream, 64 * 1024)
        if (method != "GET" && method != "HEAD") {
            writeSimpleResponse(out, 405, "Method Not Allowed", "text/plain", "405 Method Not Allowed".toByteArray())
            return
        }
        val cleanPath = requestPath.substringBefore('?')
        if (cleanPath != expectedPath || !file.exists()) {
            writeSimpleResponse(out, 404, "Not Found", "text/plain", "404 Not Found".toByteArray())
            return
        }

        val total = file.length()
        val range = HttpRangeParser.parse(rangeHeader, total)
        when (range) {
            ByteRangeResult.Unsatisfiable -> {
                val headers = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nAccept-Ranges: bytes\r\nConnection: close\r\n\r\n"
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                out.flush()
            }
            is ByteRangeResult.Valid -> {
                val startOffset = range.start
                val length = range.contentLength
                val headers = buildString {
                    append("HTTP/1.1 206 Partial Content\r\n")
                    append("Content-Type: $mimeType\r\n")
                    append("Content-Length: $length\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    append("Content-Range: bytes $startOffset-${range.endInclusive}/$total\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                out.flush()
                if (method != "HEAD") {
                    streamFileRegion(file, startOffset, length, out)
                }
            }
            ByteRangeResult.FullContent -> {
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mimeType\r\n")
                    append("Content-Length: $total\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                out.flush()
                if (method != "HEAD") {
                    streamFileRegion(file, 0L, total, out)
                }
            }
        }
    }

    private fun streamFileRegion(
        file: File,
        startOffset: Long,
        bytesToWrite: Long,
        out: BufferedOutputStream
    ) {
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            var skipRemaining = startOffset
            while (skipRemaining > 0L) {
                val skipped = fis.skip(skipRemaining)
                if (skipped > 0L) {
                    skipRemaining -= skipped
                } else {
                    val read = fis.read(buf, 0, minOf(buf.size.toLong(), skipRemaining).toInt())
                    if (read == -1) break
                    skipRemaining -= read
                }
            }
            var remaining = bytesToWrite
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = fis.read(buf, 0, toRead)
                if (read == -1) break
                out.write(buf, 0, read)
                remaining -= read
            }
            out.flush()
        }
    }

    private fun handleLiveRequest(
        method: String,
        requestPath: String,
        token: String,
        outputStream: OutputStream
    ) {
        val out = BufferedOutputStream(outputStream, 64 * 1024)
        if (method != "GET" && method != "HEAD") {
            writeSimpleResponse(out, 405, "Method Not Allowed", "text/plain", "405 Method Not Allowed".toByteArray())
            return
        }
        val cleanPath = requestPath.substringBefore('?')
        val hlsSegPrefix = "/live/$token/seg_"

        when {
            cleanPath == "/live/$token.ts" -> {
                val muxer = liveMuxer
                if (muxer == null) {
                    writeSimpleResponse(out, 404, "Not Found", "text/plain", "TS stream inactive".toByteArray())
                    return
                }
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: video/mp2t\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("Pragma: no-cache\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                out.flush()
                markClientAccess(cleanPath)
                if (method == "HEAD") return

                val chunkQueue = LinkedBlockingQueue<ByteArray>(96)
                val listener = MpegTsMuxer.LiveTsListener { chunk, _ ->
                    while (!chunkQueue.offer(chunk)) {
                        chunkQueue.poll()
                    }
                }
                muxer.addListener(listener)
                recordClientConnected(cleanPath)
                try {
                    onLiveClientJoined?.invoke()
                    val burst = muxer.getInitialBurstForNewClient()
                    if (burst != null && burst.isNotEmpty()) {
                        out.write(burst)
                        out.flush()
                        recordBytesServed(burst.size.toLong(), cleanPath)
                    }
                    while (isRunning.get() && mode == ServerMode.LIVE_STREAM && liveToken == token) {
                        val chunk = chunkQueue.poll(400L, TimeUnit.MILLISECONDS) ?: continue
                        out.write(chunk)
                        out.flush()
                        recordBytesServed(chunk.size.toLong(), cleanPath)
                    }
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                } finally {
                    muxer.removeListener(listener)
                    recordClientDisconnected()
                }
            }

            cleanPath == "/live/$token.m3u8" -> {
                val muxer = liveMuxer
                if (muxer == null) {
                    writeSimpleResponse(out, 404, "Not Found", "text/plain", "HLS stream inactive".toByteArray())
                    return
                }
                val playlist = muxer.getHlsPlaylist()
                if (playlist == null) {
                    val body = "Buffering live stream".toByteArray(StandardCharsets.US_ASCII)
                    val headers = buildString {
                        append("HTTP/1.1 503 Service Unavailable\r\n")
                        append("Retry-After: 1\r\n")
                        append("Content-Type: text/plain\r\n")
                        append("Content-Length: ${body.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                    if (method != "HEAD") out.write(body)
                    out.flush()
                    return
                }
                val bytes = playlist.toByteArray(StandardCharsets.UTF_8)
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/vnd.apple.mpegurl\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                if (method != "HEAD") {
                    out.write(bytes)
                    recordBytesServed(bytes.size.toLong(), cleanPath)
                } else {
                    markClientAccess(cleanPath)
                }
                out.flush()
            }

            cleanPath.startsWith(hlsSegPrefix) && cleanPath.endsWith(".ts") -> {
                val muxer = liveMuxer
                val seq = cleanPath.removePrefix(hlsSegPrefix).removeSuffix(".ts").toIntOrNull()
                val segBytes = if (muxer != null && seq != null) muxer.getHlsSegment(seq) else null
                if (segBytes == null) {
                    writeSimpleResponse(out, 404, "Not Found", "text/plain", "Segment unavailable".toByteArray())
                    return
                }
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: video/mp2t\r\n")
                    append("Content-Length: ${segBytes.size}\r\n")
                    append("Cache-Control: no-store, no-cache\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                if (method != "HEAD") {
                    out.write(segBytes)
                    recordBytesServed(segBytes.size.toLong(), cleanPath)
                } else {
                    markClientAccess(cleanPath)
                }
                out.flush()
            }

            cleanPath == "/live/$token.jpg" -> {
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
                    recordBytesServed(frame.size.toLong(), cleanPath)
                } else {
                    markClientAccess(cleanPath)
                }
                out.flush()
            }

            cleanPath == "/live/$token.mjpg" -> {
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: multipart/x-mixed-replace; boundary=shreecastframe\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("Pragma: no-cache\r\n")
                    append("transferMode.dlna.org: Streaming\r\n")
                    append("contentFeatures.dlna.org: DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(StandardCharsets.US_ASCII))
                out.flush()
                markClientAccess(cleanPath)
                if (method == "HEAD") return

                recordClientConnected(cleanPath)
                try {
                    var lastSentSeq = -1L
                    while (isRunning.get() && mode == ServerMode.LIVE_STREAM && liveToken == token) {
                        var frameToSend: ByteArray? = null
                        synchronized(liveFrameLock) {
                            while (isRunning.get() &&
                                mode == ServerMode.LIVE_STREAM &&
                                liveToken == token &&
                                (latestLiveFrame == null || liveFrameSeq == lastSentSeq)
                            ) {
                                try {
                                    liveFrameLock.wait(500L)
                                } catch (_: InterruptedException) {
                                    return
                                }
                            }
                            if (isRunning.get() && mode == ServerMode.LIVE_STREAM && liveToken == token) {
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
                        val headerBytes = partHeader.toByteArray(StandardCharsets.US_ASCII)
                        out.write(headerBytes)
                        out.write(frame)
                        out.write("\r\n".toByteArray(StandardCharsets.US_ASCII))
                        out.flush()
                        recordBytesServed((headerBytes.size + frame.size + 2).toLong(), cleanPath)
                    }
                } finally {
                    recordClientDisconnected()
                }
            }

            cleanPath == "/watch/$token" -> {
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
                          max-width: 100vw; max-height: 100vh; width: 100%; height: 100%;
                          object-fit: contain;
                        }
                        .badge {
                          position: fixed; top: 14px; left: 16px;
                          background: rgba(14,18,27,0.78); border: 1px solid rgba(255,255,255,0.14);
                          padding: 6px 12px; border-radius: 10px; font-size: 13px; color: #E5E7EB;
                          display: flex; align-items: center; gap: 8px;
                        }
                        .dot {
                          width: 8px; height: 8px; border-radius: 50%; background: #EF4444;
                        }
                      </style>
                    </head>
                    <body>
                      <div class="badge"><span class="dot"></span><span>$escapedTitle</span></div>
                      <img id="liveImg" src="/live/$token.mjpg" alt="$escapedTitle" />
                      <script>
                        var img = document.getElementById('liveImg');
                        function reconnect() {
                          setTimeout(function () {
                            img.src = '/live/$token.mjpg?_t=' + Date.now();
                          }, 800);
                        }
                        img.onerror = reconnect;
                      </script>
                    </body>
                    </html>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                writeSimpleResponse(out, 200, "OK", "text/html; charset=utf-8", html)
                markClientAccess(cleanPath)
            }

            else -> {
                writeSimpleResponse(out, 404, "Not Found", "text/plain", "404 Not Found".toByteArray())
            }
        }
    }

    private fun markClientAccess(path: String) {
        val now = System.currentTimeMillis()
        lastAccessCounter.set(now)
        _liveStats.value = LiveStreamStats(
            activeVideoClients = activeClientCount.get(),
            totalBytesServed = bytesServedCounter.get(),
            lastClientAccessMs = now,
            lastServedPath = path
        )
    }

    private fun recordClientConnected(path: String) {
        val count = activeClientCount.incrementAndGet()
        val now = System.currentTimeMillis()
        lastAccessCounter.set(now)
        _liveStats.value = LiveStreamStats(
            activeVideoClients = count,
            totalBytesServed = bytesServedCounter.get(),
            lastClientAccessMs = now,
            lastServedPath = path
        )
    }

    private fun recordClientDisconnected() {
        val count = activeClientCount.decrementAndGet().coerceAtLeast(0)
        _liveStats.value = _liveStats.value.copy(activeVideoClients = count)
    }

    private fun recordBytesServed(delta: Long, path: String) {
        val total = bytesServedCounter.addAndGet(delta)
        val now = System.currentTimeMillis()
        lastAccessCounter.set(now)
        _liveStats.value = LiveStreamStats(
            activeVideoClients = activeClientCount.get(),
            totalBytesServed = total,
            lastClientAccessMs = now,
            lastServedPath = path
        )
    }

    private fun resetLiveStats() {
        activeClientCount.set(0)
        bytesServedCounter.set(0L)
        lastAccessCounter.set(0L)
        _liveStats.value = LiveStreamStats()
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
        activeLocalFile = null
        liveToken = null
        latestLiveFrame = null
        liveMuxer = null
        onLiveClientJoined = null
        boundHostAddress = null
        boundPort = -1
        resetLiveStats()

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
