package com.shreecast.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.ShreeCastApplication
import com.shreecast.app.casting.LiveCameraEncoder
import com.shreecast.app.casting.LiveStreamEndpoints
import com.shreecast.app.casting.MpegTsMuxer
import com.shreecast.app.casting.ScreenMirrorService
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.TransportState
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.GradCameraFrom
import com.shreecast.app.ui.theme.IconAmber
import com.shreecast.app.ui.theme.MirrorBlueBright
import com.shreecast.app.ui.theme.RemoteRed
import com.shreecast.app.ui.theme.StatusGreen
import com.shreecast.app.ui.theme.SurfaceBlack
import com.shreecast.app.ui.theme.SurfaceCard
import com.shreecast.app.ui.theme.TextMuted
import com.shreecast.app.viewmodel.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private enum class CameraCastStage {
    IDLE,
    PREPARING,
    CONNECTING_TO_TV,
    WAITING_FOR_TV_STREAM,
    LIVE_ON_TV,
    BROWSER_FALLBACK,
    NETWORK_LOST,
    ERROR
}

private data class LiveFormatCandidate(
    val url: String,
    val mimeType: String,
    val label: String,
    val isHls: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraCastScreen(
    homeViewModel: HomeViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val appContainer = (context.applicationContext as ShreeCastApplication).container
    val scope = rememberCoroutineScope()

    val connectedDevice by homeViewModel.connectedDevice.collectAsStateWithLifecycle()
    val networkStatus by homeViewModel.networkStatus.collectAsStateWithLifecycle()
    val liveStats by appContainer.localMediaHttpServer.liveStats.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var useFrontCamera by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    var stage by remember { mutableStateOf(CameraCastStage.IDLE) }
    var isBroadcasting by remember { mutableStateOf(false) }
    val broadcastingFlag = remember { AtomicBoolean(false) }
    var endpoints by remember { mutableStateOf<LiveStreamEndpoints?>(null) }
    var activeCodecMode by remember { mutableStateOf<String?>(null) }
    var activeProtocolLabel by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var castTargetUdn by remember { mutableStateOf<String?>(null) }
    var broadcastJob by remember { mutableStateOf<Job?>(null) }

    val muxer = remember { MpegTsMuxer() }
    val encoderRef = remember { mutableStateOf<LiveCameraEncoder?>(null) }
    val cleanupScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            statusMessage = "Camera permission is required to capture and cast live video."
        }
    }

    // Refresh permission state when returning from system App Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Keep phone screen awake while live camera streaming is active
    DisposableEffect(isBroadcasting) {
        view.keepScreenOn = isBroadcasting
        onDispose { view.keepScreenOn = false }
    }

    fun releaseStreamingPipeline(
        nextStage: CameraCastStage = CameraCastStage.IDLE,
        message: String? = null,
        sendTvStop: Boolean = true
    ) {
        broadcastJob?.cancel()
        broadcastJob = null
        broadcastingFlag.set(false)
        isBroadcasting = false
        endpoints = null
        activeCodecMode = null
        activeProtocolLabel = null
        stage = nextStage
        statusMessage = message

        if (torchEnabled) {
            torchEnabled = false
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
        }

        encoderRef.value?.stop()
        encoderRef.value = null
        muxer.reset()
        appContainer.localMediaHttpServer.stop()

        val targetUdn = castTargetUdn
        castTargetUdn = null
        if (sendTvStop && targetUdn != null) {
            cleanupScope.launch {
                runCatching { appContainer.dlnaController.stop(targetUdn) }
            }
        }
    }

    // Stop streaming immediately if Wi-Fi disconnects mid-broadcast
    LaunchedEffect(isBroadcasting, networkStatus.isWifiConnected) {
        if (isBroadcasting && !networkStatus.isWifiConnected) {
            releaseStreamingPipeline(
                nextStage = CameraCastStage.NETWORK_LOST,
                message = "Wi-Fi connection lost. Live camera stream stopped.",
                sendTvStop = false
            )
        }
    }

    // Stop DLNA TV state cleanly if the connected TV disappears mid-stream
    LaunchedEffect(isBroadcasting, connectedDevice?.udn, castTargetUdn) {
        val target = castTargetUdn
        if (isBroadcasting && target != null && connectedDevice == null) {
            releaseStreamingPipeline(
                nextStage = CameraCastStage.ERROR,
                message = "TV disconnected. Live camera broadcast stopped.",
                sendTvStop = false
            )
        }
    }

    // Monitor live TV playback state while LIVE_ON_TV to reflect external stops honestly
    LaunchedEffect(stage, castTargetUdn) {
        val udn = castTargetUdn ?: return@LaunchedEffect
        if (stage != CameraCastStage.LIVE_ON_TV) return@LaunchedEffect
        var idleTicks = 0
        while (stage == CameraCastStage.LIVE_ON_TV && broadcastingFlag.get()) {
            delay(3_000L)
            val stats = appContainer.localMediaHttpServer.liveStats.value
            val transport = appContainer.dlnaController.getTransportState(udn)
            val stopped = transport is AppResult.Success &&
                transport.data == TransportState.STOPPED &&
                stats.activeVideoClients == 0
            if (stopped) {
                idleTicks++
                if (idleTicks >= 2) {
                    releaseStreamingPipeline(
                        nextStage = CameraCastStage.IDLE,
                        message = "Playback was stopped on the TV.",
                        sendTvStop = false
                    )
                    break
                }
            } else {
                idleTicks = 0
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (broadcastingFlag.getAndSet(false)) {
                broadcastJob?.cancel()
                runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                encoderRef.value?.stop()
                encoderRef.value = null
                muxer.reset()
                appContainer.localMediaHttpServer.stop()
                val targetUdn = castTargetUdn
                if (targetUdn != null) {
                    cleanupScope.launch {
                        runCatching { appContainer.dlnaController.stop(targetUdn) }
                    }
                }
            }
        }
    }

    fun startBroadcast() {
        if (isBroadcasting) return
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }
        if (!networkStatus.isWifiConnected) {
            stage = CameraCastStage.NETWORK_LOST
            statusMessage = "Connect to the same Wi-Fi network as your TV to cast live camera."
            return
        }

        broadcastJob?.cancel()
        broadcastJob = scope.launch {
            stage = CameraCastStage.PREPARING
            statusMessage = "Initializing live H.264 camera encoder..."

            // Stop any competing active cast or screen mirroring session first
            appContainer.castManager.stopCasting(recordHistoryStop = false)
            if (ScreenMirrorService.state.value.isMirroring) {
                context.startService(ScreenMirrorService.createStopIntent(context))
                delay(250L)
            }

            var encoderNotice: String? = null
            val encoder = LiveCameraEncoder(
                muxer = muxer,
                onJpegFrame = { jpeg ->
                    appContainer.localMediaHttpServer.pushLiveJpegFrame(jpeg)
                },
                onEncoderError = { msg ->
                    encoderNotice = msg
                }
            )
            val codecOk = withContext(Dispatchers.Default) { encoder.start() }
            encoderRef.value = encoder
            activeCodecMode = if (codecOk) "H.264 + MJPEG" else "MJPEG Fallback"

            when (
                val res = appContainer.localMediaHttpServer.startLiveVideoServer(
                    streamTitle = "ShreeCast Live Camera",
                    muxer = muxer,
                    onTsClientConnected = { encoder.requestSyncFrame() }
                )
            ) {
                is AppResult.Error -> {
                    encoder.stop()
                    encoderRef.value = null
                    stage = CameraCastStage.ERROR
                    statusMessage = res.message
                }

                is AppResult.Success -> {
                    val live = res.data
                    endpoints = live
                    isBroadcasting = true
                    broadcastingFlag.set(true)

                    val dev = connectedDevice
                    if (dev == null) {
                        stage = CameraCastStage.BROWSER_FALLBACK
                        statusMessage = "No DLNA TV connected. Open the Wi-Fi Viewer URL or scan the QR code below on your TV."
                        return@launch
                    }

                    castTargetUdn = dev.udn
                    val candidates = buildOrderedCandidates(dev, live, codecOk)

                    var verifiedCandidate: LiveFormatCandidate? = null
                    var lastFailureReason: String? = null

                    for (candidate in candidates) {
                        if (!broadcastingFlag.get()) return@launch

                        stage = CameraCastStage.CONNECTING_TO_TV
                        statusMessage = "Sending ${candidate.label} live stream to ${dev.friendlyName}..."

                        if (candidate.isHls) {
                            // Wait briefly for the first 1.1s HLS segment so TV doesn't hit 503 immediately
                            val waitStart = System.currentTimeMillis()
                            while (broadcastingFlag.get() &&
                                muxer.getHlsPlaylist() == null &&
                                System.currentTimeMillis() - waitStart < 1_800L
                            ) {
                                delay(150L)
                            }
                            if (muxer.getHlsPlaylist() == null) {
                                lastFailureReason = "HLS segment not ready in time."
                                continue
                            }
                        }

                        val item = MediaItem(
                            id = "live-camera",
                            uri = Uri.parse(candidate.url),
                            displayName = "ShreeCast Live Camera",
                            mimeType = candidate.mimeType,
                            sizeBytes = 0L,
                            mediaType = MediaType.VIDEO
                        )

                        val uriRes = appContainer.dlnaController.setAvTransportUri(
                            dev.udn,
                            candidate.url,
                            item
                        )
                        if (uriRes is AppResult.Error) {
                            lastFailureReason = uriRes.message
                            continue
                        }

                        val playRes = appContainer.dlnaController.play(dev.udn)
                        if (playRes is AppResult.Error) {
                            lastFailureReason = playRes.message
                            continue
                        }

                        encoder.requestSyncFrame()
                        val attemptStartMs = System.currentTimeMillis()
                        val baselineBytes = appContainer.localMediaHttpServer.liveStats.value.totalBytesServed

                        stage = CameraCastStage.WAITING_FOR_TV_STREAM
                        statusMessage = "Waiting for ${dev.friendlyName} to buffer ${candidate.label} stream..."

                        var confirmed = false
                        var sawStopped = false
                        while (broadcastingFlag.get() &&
                            System.currentTimeMillis() - attemptStartMs < 4_200L
                        ) {
                            delay(350L)
                            val stats = appContainer.localMediaHttpServer.liveStats.value
                            val tvPulledBytes = stats.totalBytesServed > baselineBytes &&
                                stats.lastClientAccessMs >= attemptStartMs
                            val activeStreamClient = stats.activeVideoClients > 0 &&
                                stats.lastClientAccessMs >= attemptStartMs

                            val stateRes = appContainer.dlnaController.getTransportState(dev.udn)
                            val tvState = (stateRes as? AppResult.Success)?.data ?: TransportState.UNKNOWN

                            if (tvPulledBytes || activeStreamClient) {
                                confirmed = true
                                break
                            }
                            if (tvState == TransportState.PLAYING && stats.lastClientAccessMs >= attemptStartMs) {
                                confirmed = true
                                break
                            }
                            if (tvState == TransportState.STOPPED &&
                                System.currentTimeMillis() - attemptStartMs >= 1_100L
                            ) {
                                sawStopped = true
                                break
                            }
                        }

                        if (confirmed) {
                            verifiedCandidate = candidate
                            break
                        } else {
                            lastFailureReason = if (sawStopped) {
                                "${dev.friendlyName} stopped ${candidate.label} playback."
                            } else {
                                "${dev.friendlyName} did not pull ${candidate.label} video stream."
                            }
                            runCatching { appContainer.dlnaController.stop(dev.udn) }
                        }
                    }

                    if (!broadcastingFlag.get()) return@launch

                    if (verifiedCandidate != null) {
                        stage = CameraCastStage.LIVE_ON_TV
                        activeProtocolLabel = verifiedCandidate.label
                        statusMessage = "Live camera streaming to ${dev.friendlyName} (${verifiedCandidate.label})."
                    } else {
                        stage = CameraCastStage.BROWSER_FALLBACK
                        activeProtocolLabel = "Wi-Fi Browser"
                        val baseNote = "${dev.friendlyName} did not start DLNA live video playback. " +
                            "Open the Wi-Fi Viewer URL or scan the QR code below on your TV browser."
                        statusMessage = listOfNotNull(baseNote, encoderNotice ?: lastFailureReason)
                            .joinToString(" ")
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isBroadcasting) releaseStreamingPipeline()
                            onBack()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Camera Broadcast", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (hasCameraPermission && hasFlashUnit && !useFrontCamera) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                val cam = boundCamera
                                if (cam != null && cam.cameraInfo.hasFlashUnit()) {
                                    cam.cameraControl.enableTorch(next)
                                    torchEnabled = next
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                contentDescription = if (torchEnabled) "Turn Flash Off" else "Turn Flash On",
                                tint = if (torchEnabled) IconAmber else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (hasCameraPermission) {
                        IconButton(
                            onClick = {
                                if (torchEnabled) {
                                    torchEnabled = false
                                    runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                                }
                                useFrontCamera = !useFrontCamera
                                encoderRef.value?.requestSyncFrame()
                            }
                        ) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceBlack),
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPermission) {
                    val previewView = remember { PreviewView(context) }
                    val executor = remember { Executors.newSingleThreadExecutor() }

                    DisposableEffect(lifecycleOwner, useFrontCamera) {
                        val future = ProcessCameraProvider.getInstance(context)
                        val mainExecutor = ContextCompat.getMainExecutor(context)
                        var providerRef: ProcessCameraProvider? = null

                        future.addListener({
                            runCatching {
                                val provider = future.get()
                                providerRef = provider
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()

                                analysis.setAnalyzer(executor) { imageProxy ->
                                    try {
                                        if (broadcastingFlag.get()) {
                                            encoderRef.value?.submitCameraFrame(
                                                imageProxy = imageProxy,
                                                mirrorHorizontal = useFrontCamera,
                                                emitJpeg = true
                                            )
                                        }
                                    } finally {
                                        imageProxy.close()
                                    }
                                }

                                provider.unbindAll()
                                val selector = if (useFrontCamera) {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                }
                                val camera = provider.bindToLifecycle(
                                    lifecycleOwner,
                                    selector,
                                    preview,
                                    analysis
                                )
                                boundCamera = camera
                                hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                                if (!hasFlashUnit || useFrontCamera) {
                                    torchEnabled = false
                                }
                            }.onFailure { err ->
                                stage = CameraCastStage.ERROR
                                statusMessage = err.message ?: "Unable to initialize camera preview."
                            }
                        }, mainExecutor)

                        onDispose {
                            boundCamera = null
                            hasFlashUnit = false
                            runCatching { providerRef?.unbindAll() }
                        }
                    }

                    DisposableEffect(Unit) {
                        onDispose {
                            executor.shutdownNow()
                        }
                    }

                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Live overlay badges (Camera Lens + Live Telemetry)
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val badgeColor = when (stage) {
                            CameraCastStage.LIVE_ON_TV -> StatusGreen
                            CameraCastStage.CONNECTING_TO_TV,
                            CameraCastStage.WAITING_FOR_TV_STREAM,
                            CameraCastStage.PREPARING -> IconAmber
                            CameraCastStage.BROWSER_FALLBACK -> MirrorBlueBright
                            CameraCastStage.ERROR,
                            CameraCastStage.NETWORK_LOST -> RemoteRed
                            CameraCastStage.IDLE -> Color.White.copy(alpha = 0.6f)
                        }
                        val badgeText = when (stage) {
                            CameraCastStage.LIVE_ON_TV -> "LIVE ON TV"
                            CameraCastStage.CONNECTING_TO_TV,
                            CameraCastStage.WAITING_FOR_TV_STREAM -> "CONNECTING"
                            CameraCastStage.PREPARING -> "STARTING"
                            CameraCastStage.BROWSER_FALLBACK -> "WI-FI LIVE"
                            CameraCastStage.NETWORK_LOST -> "NO WI-FI"
                            CameraCastStage.ERROR -> "ERROR"
                            CameraCastStage.IDLE -> if (useFrontCamera) "FRONT CAM" else "REAR CAM"
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceBlack.copy(alpha = 0.72f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Camera permission is required to preview and cast live video.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        ShreePrimaryButton(
                            text = "Grant Camera Permission",
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                context.startActivity(PermissionManager.createAppSettingsIntent(context))
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                        ) {
                            Text("Open App Settings")
                        }
                    }
                }
            }

            if (!networkStatus.isWifiConnected) {
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = RemoteRed
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Wi-Fi is disconnected. Connect to your local Wi-Fi network to stream live video to a TV.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            statusMessage?.let { msg ->
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isBroadcasting) {
                            val streamedLabel = formatBytesCompact(liveStats.totalBytesServed)
                            val camLabel = if (useFrontCamera) "Front" else "Rear"
                            val details = listOfNotNull(
                                activeProtocolLabel?.let { "Protocol: $it" },
                                activeCodecMode?.let { "Encoder: $it" },
                                "Camera: $camLabel",
                                "Clients: ${liveStats.activeVideoClients}",
                                "Sent: $streamedLabel"
                            ).joinToString("  •  ")
                            Text(
                                text = details,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }
                }
            }

            val activeEndpoints = endpoints
            if (isBroadcasting && activeEndpoints != null) {
                val qrBmp = remember(activeEndpoints.browserViewerUrl) {
                    generateQrBitmap(activeEndpoints.browserViewerUrl, 360)
                }
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("TV Browser Live Stream URL", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = activeEndpoints.browserViewerUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MirrorBlueBright,
                            textAlign = TextAlign.Center
                        )
                        if (activeEndpoints.tsUrl.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Direct H.264 Stream: ${activeEndpoints.tsUrl}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                        if (qrBmp != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceCard)
                                    .padding(6.dp)
                            ) {
                                Image(
                                    bitmap = qrBmp.asImageBitmap(),
                                    contentDescription = "Live Camera QR Code",
                                    modifier = Modifier
                                        .size(160.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val buttonLabel = when {
                stage == CameraCastStage.PREPARING ||
                    stage == CameraCastStage.CONNECTING_TO_TV ||
                    stage == CameraCastStage.WAITING_FOR_TV_STREAM -> "Stop & Cancel Broadcast"
                isBroadcasting -> "Stop Camera Broadcast"
                connectedDevice != null -> "Cast Live Camera to ${connectedDevice?.friendlyName}"
                else -> "Start Live Wi-Fi Camera Stream"
            }

            ShreePrimaryButton(
                text = buttonLabel,
                containerColor = if (isBroadcasting || stage == CameraCastStage.PREPARING) {
                    RemoteRed
                } else {
                    GradCameraFrom
                },
                enabled = hasCameraPermission && networkStatus.isWifiConnected,
                onClick = {
                    if (isBroadcasting || stage == CameraCastStage.PREPARING) {
                        releaseStreamingPipeline(
                            nextStage = CameraCastStage.IDLE,
                            message = "Live camera broadcast stopped."
                        )
                    } else {
                        startBroadcast()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun buildOrderedCandidates(
    device: CastDevice,
    live: LiveStreamEndpoints,
    h264Active: Boolean
): List<LiveFormatCandidate> {
    val all = buildList {
        if (h264Active && live.tsUrl.isNotBlank()) {
            add(LiveFormatCandidate(live.tsUrl, "video/mp2t", "MPEG-TS H.264"))
        }
        if (h264Active && live.hlsUrl.isNotBlank()) {
            add(LiveFormatCandidate(live.hlsUrl, "application/vnd.apple.mpegurl", "HLS H.264", isHls = true))
        }
        add(LiveFormatCandidate(live.mjpegUrl, "video/x-motion-jpeg", "MJPEG"))
    }
    val supported = device.capabilities.supportedMimeTypes
    if (supported.isEmpty()) return all

    val preferred = all.filter { candidate ->
        val m = candidate.mimeType.lowercase(Locale.US)
        supported.any { s ->
            s == m ||
                (m == "video/mp2t" && (s.contains("mp2t") || s.contains("mpegts") || s.contains("vnd.dlna.mpeg-tts"))) ||
                (m == "application/vnd.apple.mpegurl" && s.contains("mpegurl")) ||
                (m == "video/x-motion-jpeg" && s.contains("mjpeg"))
        }
    }
    val remaining = all.filterNot { it in preferred }
    return preferred + remaining
}

private fun formatBytesCompact(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
