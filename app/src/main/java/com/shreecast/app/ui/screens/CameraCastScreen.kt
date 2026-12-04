package com.shreecast.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.ShreeCastApplication
import com.shreecast.app.casting.LiveStreamEndpoints
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.GradCameraFrom
import com.shreecast.app.ui.theme.MirrorBlueBright
import com.shreecast.app.ui.theme.RemoteRed
import com.shreecast.app.ui.theme.SurfaceBlack
import com.shreecast.app.viewmodel.HomeViewModel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraCastScreen(
    homeViewModel: HomeViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val appContainer = (context.applicationContext as ShreeCastApplication).container
    val scope = rememberCoroutineScope()
    val connectedDevice by homeViewModel.connectedDevice.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var useFrontCamera by remember { mutableStateOf(false) }
    var isBroadcasting by remember { mutableStateOf(false) }
    val broadcastingFlag = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    var endpoints by remember { mutableStateOf<LiveStreamEndpoints?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun stopBroadcast() {
        isBroadcasting = false
        broadcastingFlag.set(false)
        endpoints = null
        appContainer.localMediaHttpServer.stop()
        val dev = connectedDevice
        if (dev != null) {
            scope.launch {
                appContainer.dlnaController.stop(dev.udn)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (broadcastingFlag.getAndSet(false)) {
                appContainer.localMediaHttpServer.stop()
            }
        }
    }

    fun startBroadcast() {
        scope.launch {
            appContainer.castManager.stopCasting(recordHistoryStop = false)
            when (val res = appContainer.localMediaHttpServer.startLiveMjpegServer("ShreeCast Live Camera")) {
                is AppResult.Error -> {
                    statusMessage = res.message
                }
                is AppResult.Success -> {
                    val live = res.data
                    endpoints = live
                    isBroadcasting = true
                    broadcastingFlag.set(true)
                    val dev = connectedDevice
                    if (dev != null) {
                        val item = MediaItem(
                            id = "live-camera",
                            uri = Uri.parse(live.mjpegUrl),
                            displayName = "Phone Live Camera",
                            mimeType = "video/x-motion-jpeg",
                            sizeBytes = 0L,
                            mediaType = MediaType.VIDEO
                        )
                        val uriRes = appContainer.dlnaController.setAvTransportUri(dev.udn, live.mjpegUrl, item)
                        if (uriRes is AppResult.Success) {
                            appContainer.dlnaController.play(dev.udn)
                            statusMessage = "Broadcasting live camera to ${dev.friendlyName}."
                        } else {
                            statusMessage = "TV browser URL ready below for live camera viewing."
                        }
                    } else {
                        statusMessage = "Live Wi-Fi camera stream ready. Open the URL below on your TV."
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
                            if (isBroadcasting) stopBroadcast()
                            onBack()
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Camera Broadcast", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (hasCameraPermission) {
                        IconButton(onClick = { useFrontCamera = !useFrontCamera }) {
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
                    val lastPushMs = remember { AtomicLong(0L) }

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
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()

                                analysis.setAnalyzer(executor) { imageProxy ->
                                    try {
                                        if (broadcastingFlag.get()) {
                                            val now = System.currentTimeMillis()
                                            if (now - lastPushMs.get() >= 80L) {
                                                lastPushMs.set(now)
                                                imageProxyToJpeg(imageProxy, quality = 68)?.let { jpeg ->
                                                    appContainer.localMediaHttpServer.pushLiveJpegFrame(jpeg)
                                                }
                                            }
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
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                            }.onFailure { err ->
                                statusMessage = err.message ?: "Unable to start camera preview."
                            }
                        }, mainExecutor)

                        onDispose {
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
                            text = "Camera permission is required to broadcast live video.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        ShreePrimaryButton(
                            text = "Open App Settings",
                            onClick = {
                                context.startActivity(PermissionManager.createAppSettingsIntent(context))
                            }
                        )
                    }
                }
            }

            statusMessage?.let { msg ->
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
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
                        if (qrBmp != null) {
                            Spacer(modifier = Modifier.height(12.dp))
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

            Spacer(modifier = Modifier.height(4.dp))

            ShreePrimaryButton(
                text = if (isBroadcasting) "Stop Camera Broadcast" else "Start Camera Broadcast",
                containerColor = if (isBroadcasting) RemoteRed else GradCameraFrom,
                enabled = hasCameraPermission,
                onClick = {
                    if (isBroadcasting) stopBroadcast() else startBroadcast()
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun imageProxyToJpeg(imageProxy: ImageProxy, quality: Int = 70): ByteArray? {
    if (imageProxy.planes.size < 3) return null
    val width = imageProxy.width
    val height = imageProxy.height
    if (width <= 0 || height <= 0) return null

    val nv21 = yuv420888ToNv21(imageProxy)
    val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
    val out = ByteArrayOutputStream(width * height / 4)
    return if (yuvImage.compressToJpeg(Rect(0, 0, width, height), quality, out)) {
        out.toByteArray()
    } else {
        null
    }
}

private fun yuv420888ToNv21(image: ImageProxy): ByteArray {
    val width = image.width
    val height = image.height
    val ySize = width * height
    val uvSize = width * height / 4
    val nv21 = ByteArray(ySize + uvSize * 2)

    val yPlane = image.planes[0]
    val uPlane = image.planes[1]
    val vPlane = image.planes[2]

    val yBuffer = yPlane.buffer.apply { rewind() }
    val yRowStride = yPlane.rowStride
    var pos = 0
    if (yRowStride == width) {
        yBuffer.get(nv21, 0, minOf(ySize, yBuffer.remaining()))
        pos = ySize
    } else {
        val rowBytes = ByteArray(yRowStride)
        for (row in 0 until height) {
            val toRead = minOf(yRowStride, yBuffer.remaining())
            if (toRead <= 0) break
            yBuffer.get(rowBytes, 0, toRead)
            System.arraycopy(rowBytes, 0, nv21, pos, minOf(width, toRead))
            pos += width
        }
    }

    val vBuffer = vPlane.buffer.apply { rewind() }
    val uBuffer = uPlane.buffer.apply { rewind() }
    val vRowStride = vPlane.rowStride
    val vPixelStride = vPlane.pixelStride
    val uRowStride = uPlane.rowStride
    val uPixelStride = uPlane.pixelStride

    val chromaHeight = height / 2
    val chromaWidth = width / 2
    for (row in 0 until chromaHeight) {
        for (col in 0 until chromaWidth) {
            val vIdx = row * vRowStride + col * vPixelStride
            val uIdx = row * uRowStride + col * uPixelStride
            if (vIdx < vBuffer.limit() && uIdx < uBuffer.limit() && pos + 1 < nv21.size) {
                nv21[pos++] = vBuffer.get(vIdx)
                nv21[pos++] = uBuffer.get(uIdx)
            }
        }
    }
    return nv21
}
