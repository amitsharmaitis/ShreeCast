package com.shreecast.app.casting

import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.network.LocalIpProvider
import com.shreecast.app.domain.model.MediaItem
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight, LAN-only temporary HTTP/1.1 media server for DLNA TV streaming.
 * - Binds strictly to the active WiFi LAN interface (never localhost-only or cellular/VPN).
 * - Exposes only the single currently selected MediaItem under an unpredictable 128-bit token path.
 * - Supports HTTP GET, HEAD, and byte-range requests (206 Partial Content) for seeking.
 */
class LocalMediaHttpServer(
    private val localIpProvider: LocalIpProvider,
    private val streamHandler: MediaStreamHandler
) {
    private val isRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var clientExecutor: ExecutorService? = null

    @Volatile
    private var activeMedia: MediaItem? = null

    @Volatile
    private var activeTokenPath: String? = null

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
            activeMedia = media
            activeTokenPath = tokenPath
            isRunning.set(true)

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

            val url = "http://${lanAddress.hostAddress}:${socket.localPort}$tokenPath"
            AppLogger.i("LocalMediaHttpServer", "Started LAN media server on port ${socket.localPort}")
            AppResult.Success(url)
        } catch (e: Exception) {
            AppLogger.e("LocalMediaHttpServer", "Failed to start HTTP server", e)
            stop()
            AppResult.Error("Unable to bind local HTTP media server.", e, "MEDIA_SERVER_START_FAILED")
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
            client.soTimeout = 15_000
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
        } catch (e: IOException) {
            AppLogger.d("LocalMediaHttpServer", "Client socket closed: ${e.message}")
        } finally {
            try {
                client.close()
            } catch (_: IOException) {
            }
        }
    }

    fun isActive(): Boolean = isRunning.get() && serverSocket?.isClosed == false

    fun stop() {
        isRunning.set(false)
        activeMedia = null
        activeTokenPath = null
        boundHostAddress = null
        boundPort = -1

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
