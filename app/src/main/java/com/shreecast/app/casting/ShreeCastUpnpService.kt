package com.shreecast.app.casting

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.shreecast.app.core.common.AppLogger
import org.jupnp.DefaultUpnpServiceConfiguration
import org.jupnp.UpnpService
import org.jupnp.UpnpServiceConfiguration
import org.jupnp.android.AndroidUpnpService
import org.jupnp.android.AndroidUpnpServiceImpl
import org.jupnp.binding.xml.DeviceDescriptorBinder
import org.jupnp.binding.xml.RecoveringUDA10DeviceDescriptorBinderImpl
import org.jupnp.binding.xml.RecoveringUDA10ServiceDescriptorBinderSAXImpl
import org.jupnp.binding.xml.ServiceDescriptorBinder
import org.jupnp.controlpoint.ControlPoint
import org.jupnp.model.Namespace
import org.jupnp.model.ServerClientTokens
import org.jupnp.model.message.Connection
import org.jupnp.model.message.StreamRequestMessage
import org.jupnp.model.message.StreamResponseMessage
import org.jupnp.model.message.UpnpHeaders
import org.jupnp.model.message.UpnpMessage
import org.jupnp.model.message.UpnpRequest
import org.jupnp.model.message.UpnpResponse
import org.jupnp.protocol.ProtocolFactory
import org.jupnp.registry.Registry
import org.jupnp.transport.Router
import org.jupnp.transport.impl.GENAEventProcessorImpl
import org.jupnp.transport.impl.NetworkAddressFactoryImpl
import org.jupnp.transport.impl.SOAPActionProcessorImpl
import org.jupnp.transport.spi.AbstractStreamClient
import org.jupnp.transport.spi.AbstractStreamClientConfiguration
import org.jupnp.transport.spi.GENAEventProcessor
import org.jupnp.transport.spi.InitializationException
import org.jupnp.transport.spi.NetworkAddressFactory
import org.jupnp.transport.spi.SOAPActionProcessor
import org.jupnp.transport.spi.StreamClient
import org.jupnp.transport.spi.StreamServer
import org.jupnp.transport.spi.StreamServerConfiguration
import org.jupnp.transport.spi.UpnpStream
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Android-safe UPnP Service for jUPnP 3.0.3:
 * 1. Explicitly invokes upnpService.startup() on a background thread (jUPnP 3.0.3's AndroidUpnpServiceImpl
 *    leaves registry/controlPoint/router null because UpnpServiceImpl constructor no longer calls startup()).
 * 2. Replaces missing Jetty HTTP client/server classes with pure Android HttpURLConnection + ServerSocket.
 * 3. Replaces AndroidNetworkAddressFactory's broken InetAddress.holder reflection with safe IPv4 LAN filtering.
 */
class ShreeCastUpnpService : AndroidUpnpServiceImpl() {

    private val startupExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ShreeCast-UPnP-Startup").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val readyLock = Any()
    private val readyCallbacks = mutableListOf<(AndroidUpnpService) -> Unit>()

    @Volatile
    private var isServiceReady = false

    @Volatile
    private var isDestroyed = false

    private var serviceMulticastLock: WifiManager.MulticastLock? = null

    private val shreeBinder = ShreeCastBinder()

    inner class ShreeCastBinder : android.os.Binder(), AndroidUpnpService {
        override fun get(): UpnpService = upnpService

        override fun getConfiguration(): UpnpServiceConfiguration = upnpService.configuration

        override fun getRegistry(): Registry? = upnpService?.registry

        override fun getControlPoint(): ControlPoint? = upnpService?.controlPoint

        fun whenReady(callback: (AndroidUpnpService) -> Unit) {
            synchronized(readyLock) {
                if (isServiceReady && upnpService?.registry != null && upnpService?.controlPoint != null) {
                    mainHandler.post { callback(this) }
                } else if (!isDestroyed) {
                    readyCallbacks.add(callback)
                }
            }
        }

        fun ensureRouterEnabled(onDone: (() -> Unit)? = null) {
            if (isDestroyed) return
            startupExecutor.execute {
                if (isDestroyed) return@execute
                try {
                    acquireMulticastLock()
                    if (!isServiceReady) {
                        upnpService.startup()
                        synchronized(readyLock) { isServiceReady = true }
                    }
                    val router = upnpService?.router
                    if (router != null && !router.isEnabled) {
                        AppLogger.d("ShreeCastUpnp", "Router disabled; re-enabling for current WiFi network")
                        router.enable()
                    }
                } catch (e: Throwable) {
                    AppLogger.w("ShreeCastUpnp", "Error ensuring UPnP router ready", e)
                } finally {
                    if (onDone != null) {
                        mainHandler.post { onDone() }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        System.setProperty("org.xml.sax.driver", "org.xmlpull.v1.sax2.Driver")
        super.onCreate()
        acquireMulticastLock()
        startupExecutor.execute {
            if (isDestroyed) return@execute
            try {
                upnpService.startup()
                val pending: List<(AndroidUpnpService) -> Unit>
                synchronized(readyLock) {
                    isServiceReady = true
                    pending = readyCallbacks.toList()
                    readyCallbacks.clear()
                }
                AppLogger.d("ShreeCastUpnp", "jUPnP 3.0.3 service started cleanly")
                mainHandler.post {
                    pending.forEach { cb -> cb(shreeBinder) }
                }
            } catch (e: Throwable) {
                AppLogger.e("ShreeCastUpnp", "Failed to start jUPnP service", e)
            }
        }
    }

    override fun createConfiguration(): UpnpServiceConfiguration {
        return ShreeCastUpnpConfiguration()
    }

    override fun onBind(intent: Intent?): IBinder = shreeBinder

    override fun onDestroy() {
        isDestroyed = true
        startupExecutor.shutdownNow()
        synchronized(readyLock) {
            readyCallbacks.clear()
        }
        try {
            if (upnpService?.router != null) {
                super.onDestroy()
            } else {
                stopSelf()
            }
        } catch (e: Exception) {
            AppLogger.w("ShreeCastUpnp", "Error shutting down ShreeCastUpnpService", e)
        } finally {
            releaseMulticastLock()
        }
    }

    @Synchronized
    private fun acquireMulticastLock() {
        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val lock = serviceMulticastLock ?: wifiManager.createMulticastLock("ShreeCast_Service_SSDP_Lock").apply {
                setReferenceCounted(false)
                serviceMulticastLock = this
            }
            if (!lock.isHeld) {
                lock.acquire()
                AppLogger.d("ShreeCastUpnp", "Acquired service WifiManager.MulticastLock")
            }
        } catch (e: SecurityException) {
            AppLogger.w("ShreeCastUpnp", "CHANGE_WIFI_MULTICAST_STATE missing for MulticastLock", e)
        } catch (e: Exception) {
            AppLogger.w("ShreeCastUpnp", "Failed acquiring service MulticastLock", e)
        }
    }

    @Synchronized
    private fun releaseMulticastLock() {
        try {
            val lock = serviceMulticastLock
            if (lock != null && lock.isHeld) {
                lock.release()
                AppLogger.d("ShreeCastUpnp", "Released service WifiManager.MulticastLock")
            }
        } catch (e: Exception) {
            AppLogger.w("ShreeCastUpnp", "Error releasing service MulticastLock", e)
        }
    }
}

class ShreeCastUpnpConfiguration : DefaultUpnpServiceConfiguration(0, 0, false) {

    companion object {
        init {
            System.setProperty("org.xml.sax.driver", "org.xmlpull.v1.sax2.Driver")
        }
    }

    override fun createNetworkAddressFactory(
        streamListenPort: Int,
        multicastResponsePort: Int
    ): NetworkAddressFactory {
        return SafeAndroidNetworkAddressFactory(streamListenPort, multicastResponsePort)
    }

    override fun createNamespace(): Namespace = Namespace("/upnp")

    override fun createStreamClient(): StreamClient<*> {
        return AndroidHttpStreamClient(
            AndroidStreamClientConfiguration(
                requestExecutorService = syncProtocolExecutorService,
                timeoutSeconds = 8,
                logWarningSeconds = 5,
                retryAfterSeconds = 2,
                retryIterations = 3
            )
        )
    }

    override fun createStreamServer(networkAddressFactory: NetworkAddressFactory): StreamServer<*> {
        return AndroidSocketStreamServer(
            AndroidStreamServerConfiguration(networkAddressFactory.streamListenPort)
        )
    }

    override fun createDeviceDescriptorBinderUDA10(): DeviceDescriptorBinder {
        return RecoveringUDA10DeviceDescriptorBinderImpl()
    }

    override fun createServiceDescriptorBinderUDA10(): ServiceDescriptorBinder {
        return RecoveringUDA10ServiceDescriptorBinderSAXImpl()
    }

    override fun createSOAPActionProcessor(): SOAPActionProcessor = SOAPActionProcessorImpl()

    override fun createGENAEventProcessor(): GENAEventProcessor = GENAEventProcessorImpl()

    override fun getRegistryMaintenanceIntervalMillis(): Int = 3000
}

class SafeAndroidNetworkAddressFactory(
    streamListenPort: Int,
    multicastResponsePort: Int
) : NetworkAddressFactoryImpl(streamListenPort, multicastResponsePort) {

    override fun requiresNetworkInterface(): Boolean = false

    override fun isUsableNetworkInterface(iface: NetworkInterface): Boolean {
        if (!super.isUsableNetworkInterface(iface)) return false
        val name = iface.name?.lowercase(Locale.US).orEmpty()
        val nonLanPrefixes = listOf(
            "rmnet", "r_rmnet", "ccmni", "pdp", "clat", "v4-",
            "tun", "tap", "ppp", "dummy", "ipsec", "lo"
        )
        return nonLanPrefixes.none { name.startsWith(it) }
    }

    override fun isUsableAddress(networkInterface: NetworkInterface, address: InetAddress): Boolean {
        if (!super.isUsableAddress(networkInterface, address)) return false
        if (address.isLinkLocalAddress) return false
        return true
    }

    override fun getLocalAddress(
        networkInterface: NetworkInterface,
        isIPv6: Boolean,
        remoteAddress: InetAddress
    ): InetAddress {
        for (localAddress in getInetAddresses(networkInterface)) {
            if (isIPv6 && localAddress is Inet6Address) return localAddress
            if (!isIPv6 && localAddress is Inet4Address) return localAddress
        }
        throw IllegalStateException(
            "Can't find IPv4 or IPv6 address on interface: ${networkInterface.displayName}"
        )
    }
}

class AndroidStreamClientConfiguration(
    requestExecutorService: ExecutorService,
    timeoutSeconds: Int = 8,
    logWarningSeconds: Int = 5,
    retryAfterSeconds: Int = 2,
    retryIterations: Int = 3
) : AbstractStreamClientConfiguration(
    requestExecutorService,
    timeoutSeconds,
    logWarningSeconds,
    retryAfterSeconds,
    retryIterations
) {
    override fun getUserAgentValue(majorVersion: Int, minorVersion: Int): String {
        val tokens = ServerClientTokens(majorVersion, minorVersion)
        tokens.osName = "Android"
        tokens.osVersion = Build.VERSION.RELEASE ?: "14"
        return tokens.toString()
    }
}

class AndroidStreamServerConfiguration(
    private val listenPort: Int
) : StreamServerConfiguration {
    override fun getListenPort(): Int = listenPort
}

class AndroidHttpStreamClient(
    private val clientConfig: AndroidStreamClientConfiguration
) : AbstractStreamClient<AndroidStreamClientConfiguration, AndroidHttpStreamClient.ActiveRequest>() {

    class ActiveRequest {
        @Volatile var conn: HttpURLConnection? = null
        @Volatile var socket: Socket? = null
        @Volatile var aborted: Boolean = false
    }

    override fun getConfiguration(): AndroidStreamClientConfiguration = clientConfig

    override fun createRequest(requestMessage: StreamRequestMessage): ActiveRequest = ActiveRequest()

    override fun createCallable(
        requestMessage: StreamRequestMessage,
        request: ActiveRequest
    ): Callable<StreamResponseMessage> {
        return Callable {
            if (request.aborted) return@Callable null
            val method = requestMessage.operation.httpMethodName.uppercase(Locale.US)
            if (method in STANDARD_HTTP_METHODS) {
                executeViaHttpUrlConnection(requestMessage, request, method)
            } else {
                executeViaRawSocket(requestMessage, request, method)
            }
        }
    }

    override fun abort(request: ActiveRequest) {
        request.aborted = true
        try {
            request.conn?.disconnect()
        } catch (_: Exception) {
        }
        try {
            request.socket?.close()
        } catch (_: Exception) {
        }
    }

    override fun logExecutionException(t: Throwable): Boolean = false

    override fun stop() {
        // Executor lifecycle is owned by UpnpServiceConfiguration
    }

    private fun executeViaHttpUrlConnection(
        requestMessage: StreamRequestMessage,
        request: ActiveRequest,
        method: String
    ): StreamResponseMessage? {
        val url = requestMessage.uri.toURL()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = clientConfig.timeoutSeconds * 1000
            readTimeout = clientConfig.timeoutSeconds * 1000
            useCaches = false
            instanceFollowRedirects = true
        }
        request.conn = conn

        return try {
            var hasUserAgent = false
            for ((key, values) in requestMessage.headers.entries) {
                if (key == null || values == null) continue
                if (key.equals("Host", ignoreCase = true) || key.equals("Content-Length", ignoreCase = true)) {
                    continue
                }
                if (key.equals("User-Agent", ignoreCase = true)) {
                    hasUserAgent = true
                }
                for (value in values) {
                    if (value != null) {
                        conn.addRequestProperty(key, value)
                    }
                }
            }
            if (!hasUserAgent) {
                conn.setRequestProperty(
                    "User-Agent",
                    clientConfig.getUserAgentValue(
                        requestMessage.udaMajorVersion,
                        requestMessage.udaMinorVersion
                    )
                )
            }

            if (requestMessage.hasBody()) {
                val bodyBytes = requestMessage.bodyBytes ?: ByteArray(0)
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(bodyBytes.size)
                conn.outputStream.use { out ->
                    out.write(bodyBytes)
                    out.flush()
                }
            }

            val statusCode = conn.responseCode
            val statusMsg = conn.responseMessage ?: ""
            val responseMsg = StreamResponseMessage(UpnpResponse(statusCode, statusMsg))

            val headers = UpnpHeaders()
            for ((key, values) in conn.headerFields) {
                if (key != null && values != null) {
                    for (value in values) {
                        if (value != null) {
                            headers.add(key, value)
                        }
                    }
                }
            }
            responseMsg.headers = headers

            val stream: InputStream? = if (statusCode >= 400) conn.errorStream else conn.inputStream
            val bodyBytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (bodyBytes.isNotEmpty()) {
                if (responseMsg.isContentTypeMissingOrText) {
                    responseMsg.setBodyCharacters(bodyBytes)
                } else {
                    responseMsg.setBody(UpnpMessage.BodyType.BYTES, bodyBytes)
                }
            }
            responseMsg
        } finally {
            try {
                conn.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun executeViaRawSocket(
        requestMessage: StreamRequestMessage,
        request: ActiveRequest,
        method: String
    ): StreamResponseMessage? {
        val uri = requestMessage.uri
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 80
        val path = buildString {
            append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
            uri.rawQuery?.let { append("?").append(it) }
        }
        val timeoutMs = clientConfig.timeoutSeconds * 1000
        val socket = Socket()
        request.socket = socket

        return try {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs

            val bodyBytes = if (requestMessage.hasBody()) (requestMessage.bodyBytes ?: ByteArray(0)) else ByteArray(0)
            val headerBuilder = StringBuilder()
            headerBuilder.append("$method $path HTTP/1.1\r\n")
            if (!requestMessage.hasHostHeader()) {
                headerBuilder.append("Host: $host:$port\r\n")
            }
            var hasUserAgent = false
            for ((key, values) in requestMessage.headers.entries) {
                if (key == null || values == null) continue
                if (key.equals("Connection", ignoreCase = true) || key.equals("Content-Length", ignoreCase = true)) {
                    continue
                }
                if (key.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
                for (value in values) {
                    if (value != null) headerBuilder.append("$key: $value\r\n")
                }
            }
            if (!hasUserAgent) {
                headerBuilder.append(
                    "User-Agent: ${
                        clientConfig.getUserAgentValue(
                            requestMessage.udaMajorVersion,
                            requestMessage.udaMinorVersion
                        )
                    }\r\n"
                )
            }
            if (bodyBytes.isNotEmpty()) {
                headerBuilder.append("Content-Length: ${bodyBytes.size}\r\n")
            }
            headerBuilder.append("Connection: close\r\n\r\n")

            val out = socket.getOutputStream()
            out.write(headerBuilder.toString().toByteArray(StandardCharsets.ISO_8859_1))
            if (bodyBytes.isNotEmpty()) {
                out.write(bodyBytes)
            }
            out.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val statusLine = readAsciiLine(input) ?: return null
            val parts = statusLine.split(" ", limit = 3)
            val statusCode = parts.getOrNull(1)?.toIntOrNull() ?: return null
            val statusReason = parts.getOrNull(2) ?: ""

            val respHeaders = UpnpHeaders()
            var contentLength = -1
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim()
                    val value = line.substring(colon + 1).trim()
                    respHeaders.add(name, value)
                    if (name.equals("Content-Length", ignoreCase = true)) {
                        contentLength = value.toIntOrNull() ?: -1
                    }
                }
            }

            val respBody = when {
                contentLength == 0 -> ByteArray(0)
                contentLength > 0 -> readExactBytes(input, contentLength)
                else -> input.readBytes()
            }

            val responseMsg = StreamResponseMessage(UpnpResponse(statusCode, statusReason))
            responseMsg.headers = respHeaders
            if (respBody.isNotEmpty()) {
                if (responseMsg.isContentTypeMissingOrText) {
                    responseMsg.setBodyCharacters(respBody)
                } else {
                    responseMsg.setBody(UpnpMessage.BodyType.BYTES, respBody)
                }
            }
            responseMsg
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private val STANDARD_HTTP_METHODS = setOf("GET", "POST", "HEAD", "PUT", "DELETE")
    }
}

class AndroidSocketStreamServer(
    private val serverConfig: AndroidStreamServerConfiguration
) : StreamServer<AndroidStreamServerConfiguration> {

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var router: Router? = null

    @Volatile
    private var bindAddress: InetAddress? = null

    @Volatile
    private var stopped = false

    override fun init(bindAddress: InetAddress, router: Router) {
        this.bindAddress = bindAddress
        this.router = router
        this.stopped = false
        try {
            serverSocket = ServerSocket(serverConfig.listenPort, 16, bindAddress)
        } catch (e: Exception) {
            throw InitializationException("Failed to initialize UPnP StreamServer on $bindAddress", e)
        }
    }

    override fun getPort(): Int = serverSocket?.localPort ?: serverConfig.listenPort

    override fun stop() {
        stopped = true
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
    }

    override fun getConfiguration(): AndroidStreamServerConfiguration = serverConfig

    override fun run() {
        val activeSocket = serverSocket ?: return
        val activeRouter = router ?: return
        val localBind = bindAddress ?: return

        while (!stopped && !activeSocket.isClosed) {
            try {
                val clientSocket = activeSocket.accept()
                activeRouter.received(
                    AndroidSocketUpnpStream(
                        protocolFactory = activeRouter.protocolFactory,
                        socket = clientSocket,
                        localAddress = localBind
                    )
                )
            } catch (e: Exception) {
                if (!stopped && !activeSocket.isClosed) {
                    AppLogger.w("ShreeCastUpnp", "Error accepting UPnP stream connection", e)
                }
            }
        }
    }
}

private class AndroidSocketUpnpStream(
    protocolFactory: ProtocolFactory,
    private val socket: Socket,
    private val localAddress: InetAddress
) : UpnpStream(protocolFactory) {

    override fun run() {
        try {
            socket.soTimeout = 10_000
            val input = BufferedInputStream(socket.getInputStream())
            val requestLine = readAsciiLine(input) ?: return
            val tokens = requestLine.split(" ")
            if (tokens.size < 2) return

            val method = UpnpRequest.Method.getByHttpName(tokens[0])
            if (method == UpnpRequest.Method.UNKNOWN) {
                writeStatusOnly(socket, 405, "Method Not Supported")
                return
            }

            val requestMessage = StreamRequestMessage(method, URI.create(tokens[1]))
            val version = tokens.getOrNull(2)?.uppercase(Locale.US).orEmpty()
            requestMessage.operation.httpMinorVersion = if (version == "HTTP/1.1") 1 else 0

            val remoteAddr = socket.inetAddress
            requestMessage.connection = object : Connection {
                override fun isOpen(): Boolean = !socket.isClosed
                override fun getRemoteAddress(): InetAddress = remoteAddr
                override fun getLocalAddress(): InetAddress = localAddress
            }

            val headers = UpnpHeaders()
            var contentLength = 0
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim()
                    val value = line.substring(colon + 1).trim()
                    headers.add(name, value)
                    if (name.equals("Content-Length", ignoreCase = true)) {
                        contentLength = value.toIntOrNull() ?: 0
                    }
                }
            }
            requestMessage.headers = headers

            if (contentLength > 0) {
                val bodyBytes = readExactBytes(input, contentLength)
                if (requestMessage.isContentTypeMissingOrText) {
                    requestMessage.setBodyCharacters(bodyBytes)
                } else {
                    requestMessage.setBody(UpnpMessage.BodyType.BYTES, bodyBytes)
                }
            }

            val responseMessage = process(requestMessage)
            if (responseMessage != null) {
                val respBody = if (responseMessage.hasBody()) (responseMessage.bodyBytes ?: ByteArray(0)) else ByteArray(0)
                val outHeader = StringBuilder()
                outHeader.append(
                    "HTTP/1.1 ${responseMessage.operation.statusCode} ${responseMessage.operation.statusMessage}\r\n"
                )
                for ((key, values) in responseMessage.headers.entries) {
                    if (key == null || values == null) continue
                    for (value in values) {
                        if (value != null) outHeader.append("$key: $value\r\n")
                    }
                }
                outHeader.append("Content-Length: ${respBody.size}\r\n")
                outHeader.append("Connection: close\r\n\r\n")

                val out = socket.getOutputStream()
                out.write(outHeader.toString().toByteArray(StandardCharsets.ISO_8859_1))
                if (respBody.isNotEmpty()) {
                    out.write(respBody)
                }
                out.flush()
            } else {
                writeStatusOnly(socket, 404, "Not Found")
            }
            responseSent(responseMessage)
        } catch (e: Exception) {
            try {
                writeStatusOnly(socket, 500, "Internal Server Error")
            } catch (_: Exception) {
            }
            responseException(e)
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun writeStatusOnly(socket: Socket, code: Int, message: String) {
        val resp = "HTTP/1.1 $code $message\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().write(resp.toByteArray(StandardCharsets.ISO_8859_1))
        socket.getOutputStream().flush()
    }
}

private fun readAsciiLine(input: InputStream): String? {
    val buffer = ByteArrayOutputStream()
    var prev = -1
    var readAny = false
    while (true) {
        val b = input.read()
        if (b == -1) {
            return if (readAny) buffer.toString(StandardCharsets.ISO_8859_1.name()) else null
        }
        readAny = true
        if (b == '\n'.code) {
            val bytes = buffer.toByteArray()
            val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
            return String(bytes, 0, len, StandardCharsets.ISO_8859_1)
        }
        buffer.write(b)
        prev = b
    }
}

private fun readExactBytes(input: InputStream, length: Int): ByteArray {
    val result = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val count = input.read(result, offset, length - offset)
        if (count <= 0) break
        offset += count
    }
    return if (offset == length) result else result.copyOf(offset)
}
