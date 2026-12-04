package com.shreecast.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.shreecast.app.ShreeCastApplication
import com.shreecast.app.casting.LiveStreamEndpoints
import com.shreecast.app.casting.ScreenMirrorService
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreeOutlinedButton
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.ui.theme.MirrorBlueBright
import com.shreecast.app.ui.theme.MirrorBlueMid
import com.shreecast.app.ui.theme.RemoteRed
import com.shreecast.app.ui.theme.StatusGreen
import com.shreecast.app.ui.theme.TextMuted
import com.shreecast.app.viewmodel.HomeViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenMirrorScreen(
    homeViewModel: HomeViewModel,
    onBack: () -> Unit,
    onOpenConnectDevice: () -> Unit
) {
    val context = LocalContext.current
    val appContainer = (context.applicationContext as ShreeCastApplication).container
    val scope = rememberCoroutineScope()

    val connectedDevice by homeViewModel.connectedDevice.collectAsStateWithLifecycle()
    val mirrorState by ScreenMirrorService.state.collectAsStateWithLifecycle()

    var pendingEndpoints by remember { mutableStateOf<LiveStreamEndpoints?>(null) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val endpoints = pendingEndpoints
        if (result.resultCode == Activity.RESULT_OK && result.data != null && endpoints != null) {
            ContextCompat.startForegroundService(
                context,
                ScreenMirrorService.createStartIntent(
                    context = context,
                    resultCode = result.resultCode,
                    data = result.data!!,
                    endpoints = endpoints
                )
            )
            // Attempt to push live MJPEG stream to connected DLNA TV as well
            val device = connectedDevice
            if (device != null) {
                scope.launch {
                    val liveItem = MediaItem(
                        id = "live-screen-mirror",
                        uri = Uri.parse(endpoints.mjpegUrl),
                        displayName = "Phone Screen Mirror",
                        mimeType = "video/x-motion-jpeg",
                        sizeBytes = 0L,
                        mediaType = MediaType.VIDEO
                    )
                    val pushRes = appContainer.dlnaController.setAvTransportUri(
                        udn = device.udn,
                        mediaUrl = endpoints.mjpegUrl,
                        media = liveItem
                    )
                    if (pushRes is AppResult.Success) {
                        appContainer.dlnaController.play(device.udn)
                        feedbackMessage = "Streaming to ${device.friendlyName}. If TV stays blank, open the browser URL below."
                    } else {
                        feedbackMessage = "${device.friendlyName} does not play live MJPEG over DLNA; open the LAN URL below in your TV browser."
                    }
                }
            }
        } else {
            appContainer.localMediaHttpServer.stop()
            feedbackMessage = "Screen capture permission was cancelled."
        }
        pendingEndpoints = null
    }

    fun startMirrorFlow() {
        scope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }

            appContainer.castManager.stopCasting(recordHistoryStop = false)
            when (val res = appContainer.localMediaHttpServer.startLiveMjpegServer("ShreeCast Screen Mirror")) {
                is AppResult.Error -> {
                    feedbackMessage = res.message
                }
                is AppResult.Success -> {
                    pendingEndpoints = res.data
                    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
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
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Screen Mirroring", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(listOf(MirrorBlue, MirrorBlueMid, MirrorBlueBright))
                    )
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ScreenShare,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = if (mirrorState.isMirroring) "Mirroring Active" else "Live Display Share",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (mirrorState.isMirroring) {
                                "Your screen is broadcasting over local Wi-Fi."
                            } else {
                                "Stream your phone display to your Smart TV over Wi-Fi."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            ShreeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (connectedDevice != null) StatusGreen else TextMuted)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = connectedDevice?.friendlyName ?: "No DLNA TV Selected",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = connectedDevice?.ipAddress ?: "Works with any TV browser or connected DLNA TV",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    if (connectedDevice == null) {
                        ShreeOutlinedButton(
                            text = "Select TV",
                            onClick = onOpenConnectDevice
                        )
                    } else {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = StatusGreen)
                    }
                }
            }

            feedbackMessage?.let { msg ->
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            val activeEndpoints = mirrorState.endpoints
            if (mirrorState.isMirroring && activeEndpoints != null) {
                val qrBitmap = remember(activeEndpoints.browserViewerUrl) {
                    generateQrBitmap(activeEndpoints.browserViewerUrl, 420)
                }
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Smart TV Browser Live URL",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = activeEndpoints.browserViewerUrl,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MirrorBlueBright,
                            textAlign = TextAlign.Center
                        )
                        if (qrBitmap != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Live Mirror QR Code",
                                modifier = Modifier
                                    .size(180.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Open this URL on any TV browser if DLNA live MJPEG is unsupported.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                ShreePrimaryButton(
                    text = "Stop Screen Mirroring",
                    containerColor = RemoteRed,
                    onClick = {
                        context.startService(ScreenMirrorService.createStopIntent(context))
                        feedbackMessage = null
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                ShreePrimaryButton(
                    text = "Start Screen Mirroring",
                    containerColor = MirrorBlue,
                    onClick = { startMirrorFlow() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

internal fun generateQrBitmap(content: String, sizePx: Int): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE)
        }
    }
    bmp
}.getOrNull()
