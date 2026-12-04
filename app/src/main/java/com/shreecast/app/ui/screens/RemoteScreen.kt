package com.shreecast.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.domain.model.TransportState
import com.shreecast.app.ui.theme.BorderSubtle
import com.shreecast.app.ui.theme.IconAmber
import com.shreecast.app.ui.theme.IconPurple
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.ui.theme.RemoteRed
import com.shreecast.app.ui.theme.StatusGreen
import com.shreecast.app.ui.theme.SurfaceBlack
import com.shreecast.app.ui.theme.SurfaceCard
import com.shreecast.app.ui.theme.SurfaceElevated
import com.shreecast.app.ui.theme.TextMuted
import com.shreecast.app.viewmodel.RemoteInputMode
import com.shreecast.app.viewmodel.RemoteViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun RemoteScreen(
    viewModel: RemoteViewModel,
    onBackToApps: () -> Unit,
    onOpenConnectDevice: () -> Unit
) {
    val connectedDevice by viewModel.connectedDevice.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val inputMode by viewModel.inputMode.collectAsStateWithLifecycle()
    val isLgPaired by viewModel.isLgPaired.collectAsStateWithLifecycle()
    val isPairing by viewModel.isPairing.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    var showKeyboardDialog by remember { mutableStateOf(false) }
    var keyboardText by remember { mutableStateOf("") }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(2_200L)
            viewModel.clearFeedback()
        }
    }

    val hasActiveCast = activeSession != null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                // Top Header matching TVRemote reference
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { viewModel.togglePower() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = "Power",
                            tint = RemoteRed,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = connectedDevice != null && !isPairing) {
                                viewModel.pairLgWebOsTv()
                            }
                    ) {
                        Text(
                            text = connectedDevice?.friendlyName ?: "No TV Connected",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        if (connectedDevice != null) {
                            Text(
                                text = when {
                                    isPairing -> "Pairing on TV..."
                                    isLgPaired -> "Smart Remote Paired"
                                    else -> "Tap to Pair TV Remote"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLgPaired) StatusGreen else RemoteRed
                            )
                        }
                    }

                    Surface(
                        onClick = onOpenConnectDevice,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Podcasts,
                                contentDescription = "Connect TV device",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Three-Option Mode Selector
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModeSelectorCircle(
                            selected = inputMode == RemoteInputMode.DPAD,
                            onClick = { viewModel.setInputMode(RemoteInputMode.DPAD) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Gamepad,
                                contentDescription = "Directional pad mode",
                                tint = if (inputMode == RemoteInputMode.DPAD) Color.White else TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        ModeSelectorCircle(
                            selected = inputMode == RemoteInputMode.TOUCHPAD,
                            onClick = { viewModel.setInputMode(RemoteInputMode.TOUCHPAD) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = "Touchpad mode",
                                tint = if (inputMode == RemoteInputMode.TOUCHPAD) Color.White else TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        ModeSelectorCircle(
                            selected = inputMode == RemoteInputMode.NUMPAD,
                            onClick = { viewModel.setInputMode(RemoteInputMode.NUMPAD) }
                        ) {
                            Text(
                                text = "123",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (inputMode == RemoteInputMode.NUMPAD) Color.White else TextMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Main Center Panel
                when (inputMode) {
                    RemoteInputMode.DPAD -> {
                        HardwareDpadCluster(
                            onUp = { viewModel.sendDpadDirection("UP") },
                            onDown = { viewModel.sendDpadDirection("DOWN") },
                            onLeft = { viewModel.sendDpadDirection("LEFT") },
                            onRight = { viewModel.sendDpadDirection("RIGHT") },
                            onOk = { viewModel.sendOkOrPlayPause() },
                            onVolUp = { viewModel.stepVolume(5) },
                            onVolDown = { viewModel.stepVolume(-5) },
                            onChUp = { viewModel.stepChannel(1) },
                            onChDown = { viewModel.stepChannel(-1) }
                        )
                    }

                    RemoteInputMode.TOUCHPAD -> {
                        TouchpadPanel(
                            onSwipe = { dir -> viewModel.sendDpadDirection(dir) },
                            onTap = { viewModel.sendOkOrPlayPause() }
                        )
                    }

                    RemoteInputMode.NUMPAD -> {
                        NumpadPanel(
                            onKeyPress = { key -> viewModel.sendNumpadKey(key) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Active DLNA Media Transport strip when casting
                if (hasActiveCast) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { viewModel.seekRelative(-10_000L) },
                                enabled = playbackState.canSeek
                            ) {
                                Icon(Icons.Default.FastRewind, contentDescription = "-10s", tint = Color.White)
                            }
                            Surface(
                                onClick = { viewModel.togglePlayPause() },
                                shape = CircleShape,
                                color = MirrorBlue,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (playbackState.transportState == TransportState.PLAYING) {
                                            Icons.Default.Pause
                                        } else {
                                            Icons.Default.PlayArrow
                                        },
                                        contentDescription = "Play or Pause",
                                        tint = Color.White
                                    )
                                }
                            }
                            IconButton(
                                onClick = { viewModel.seekRelative(10_000L) },
                                enabled = playbackState.canSeek
                            ) {
                                Icon(Icons.Default.FastForward, contentDescription = "+10s", tint = Color.White)
                            }
                            IconButton(onClick = { viewModel.stopPlayback() }) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop", tint = RemoteRed)
                            }
                        }
                    }
                }

                // Two Rows of Four Circular Function Buttons
                Column(
                    modifier = Modifier.width(296.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        RemoteFunctionCircle(
                            icon = Icons.Default.Palette,
                            contentDescription = "Color options",
                            iconTint = IconAmber,
                            onClick = { viewModel.sendFunctionKey("Color Options") }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            onClick = { viewModel.sendFunctionKey("Back") }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.Default.Home,
                            contentDescription = "Home Dashboard",
                            onClick = {
                                if (isLgPaired) {
                                    viewModel.sendFunctionKey("Home")
                                } else {
                                    onBackToApps()
                                }
                            }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.Default.Mic,
                            contentDescription = "Voice search",
                            borderColor = IconPurple,
                            onClick = { viewModel.sendFunctionKey("Voice Search") }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        RemoteFunctionCircle(
                            icon = if (playbackState.isMuted) {
                                Icons.AutoMirrored.Filled.VolumeUp
                            } else {
                                Icons.AutoMirrored.Filled.VolumeOff
                            },
                            contentDescription = "Mute audio",
                            onClick = { viewModel.toggleMute() }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.AutoMirrored.Filled.Input,
                            contentDescription = "Input source",
                            onClick = { viewModel.sendFunctionKey("Input Source") }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.Default.Menu,
                            contentDescription = "TV Menu",
                            onClick = { viewModel.sendFunctionKey("TV Menu") }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.Default.Keyboard,
                            contentDescription = "On-screen keyboard",
                            onClick = { showKeyboardDialog = true }
                        )
                    }
                }
            }

            // Feedback Toast Pill
            feedbackMessage?.let { msg ->
                Surface(
                    shape = CircleShape,
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp, start = 20.dp, end = 20.dp)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showKeyboardDialog) {
        AlertDialog(
            onDismissRequest = { showKeyboardDialog = false },
            containerColor = SurfaceCard,
            title = { Text("TV Text Input") },
            text = {
                OutlinedTextField(
                    value = keyboardText,
                    onValueChange = { keyboardText = it },
                    placeholder = { Text("Type text to send to TV...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.sendKeyboardText(keyboardText)
                        keyboardText = ""
                        showKeyboardDialog = false
                    }
                ) {
                    Text("Send", color = RemoteRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showKeyboardDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ModeSelectorCircle(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) SurfaceElevated else Color.Transparent,
        modifier = Modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun HardwareDpadCluster(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit,
    onVolUp: () -> Unit,
    onVolDown: () -> Unit,
    onChUp: () -> Unit,
    onChDown: () -> Unit
) {
    Box(
        modifier = Modifier.size(width = 320.dp, height = 256.dp),
        contentAlignment = Alignment.Center
    ) {
        // Subtle red glow behind D-Pad
        Box(
            modifier = Modifier
                .offset(y = (-16).dp)
                .size(196.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(RemoteRed.copy(alpha = 0.22f), Color.Transparent)
                    )
                )
        )

        // Canvas for Curved VL/CH Rockers + 4-Quadrant Red Ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h * (112f / 256f)

            // Left curved Volume Rocker arc
            val rockerRadius = w * (112f / 320f)
            val rockerStroke = w * (32f / 320f)
            val rockerTopLeft = Offset(cx - rockerRadius, cy - rockerRadius)
            val rockerSize = Size(rockerRadius * 2f, rockerRadius * 2f)

            drawArc(
                color = BorderSubtle,
                startAngle = 122f,
                sweepAngle = 52f,
                useCenter = false,
                topLeft = rockerTopLeft,
                size = rockerSize,
                style = Stroke(width = rockerStroke + 3f, cap = StrokeCap.Butt)
            )
            drawArc(
                color = SurfaceCard,
                startAngle = 122.5f,
                sweepAngle = 51f,
                useCenter = false,
                topLeft = rockerTopLeft,
                size = rockerSize,
                style = Stroke(width = rockerStroke, cap = StrokeCap.Butt)
            )

            // Right curved Channel Rocker arc
            drawArc(
                color = BorderSubtle,
                startAngle = 6f,
                sweepAngle = 52f,
                useCenter = false,
                topLeft = rockerTopLeft,
                size = rockerSize,
                style = Stroke(width = rockerStroke + 3f, cap = StrokeCap.Butt)
            )
            drawArc(
                color = SurfaceCard,
                startAngle = 6.5f,
                sweepAngle = 51f,
                useCenter = false,
                topLeft = rockerTopLeft,
                size = rockerSize,
                style = Stroke(width = rockerStroke, cap = StrokeCap.Butt)
            )

            // Red 4-Quadrant D-Pad ring
            val dpadRadius = w * (66f / 320f)
            val dpadStroke = w * (52f / 320f)
            val dpadTopLeft = Offset(cx - dpadRadius, cy - dpadRadius)
            val dpadSize = Size(dpadRadius * 2f, dpadRadius * 2f)

            val quadrantStarts = listOf(-132f, -42f, 48f, 138f)
            quadrantStarts.forEach { start ->
                drawArc(
                    color = RemoteRed,
                    startAngle = start,
                    sweepAngle = 84f,
                    useCenter = false,
                    topLeft = dpadTopLeft,
                    size = dpadSize,
                    style = Stroke(width = dpadStroke, cap = StrokeCap.Butt)
                )
            }
        }

        // D-Pad Touch Targets
        IconButton(
            onClick = onUp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 22.dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up", tint = Color.White)
        }

        IconButton(
            onClick = onDown,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (-54).dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down", tint = Color.White)
        }

        IconButton(
            onClick = onLeft,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = 70.dp, y = (-16).dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "Left", tint = Color.White)
        }

        IconButton(
            onClick = onRight,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset(x = (-70).dp, y = (-16).dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Right", tint = Color.White)
        }

        // Center OK Button
        Surface(
            onClick = onOk,
            shape = CircleShape,
            color = SurfaceCard,
            border = BorderStroke(4.dp, SurfaceBlack),
            modifier = Modifier
                .offset(y = (-16).dp)
                .size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "OK",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
            }
        }

        // Volume Rocker Labels & Buttons
        IconButton(
            onClick = onVolUp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 20.dp, y = (-80).dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Volume Up", tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Text(
            text = "VL",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 56.dp, y = (-62).dp)
        )
        IconButton(
            onClick = onVolDown,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 64.dp, y = (-16).dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.Remove, contentDescription = "Volume Down", tint = Color.White, modifier = Modifier.size(16.dp))
        }

        // Channel Rocker Labels & Buttons
        IconButton(
            onClick = onChUp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-20).dp, y = (-80).dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Channel Up", tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Text(
            text = "CH",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-56).dp, y = (-62).dp)
        )
        IconButton(
            onClick = onChDown,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-64).dp, y = (-16).dp)
                .size(48.dp)
        ) {
            Icon(Icons.Default.Remove, contentDescription = "Channel Down", tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun TouchpadPanel(
    onSwipe: (String) -> Unit,
    onTap: () -> Unit
) {
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(224.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragEnd = {
                        val threshold = 48f
                        if (abs(dragX) > abs(dragY) && abs(dragX) > threshold) {
                            onSwipe(if (dragX > 0) "RIGHT" else "LEFT")
                        } else if (abs(dragY) > threshold) {
                            onSwipe(if (dragY > 0) "DOWN" else "UP")
                        }
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { _, dragAmount ->
                        dragX += dragAmount.x
                        dragY += dragAmount.y
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.TouchApp,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "Swipe to navigate, tap to select",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun NumpadPanel(
    onKeyPress: (String) -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("-", "0", "List")
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                row.forEach { key ->
                    Surface(
                        onClick = { onKeyPress(key) },
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (key == "List") "LIST" else key,
                                fontFamily = if (key == "List") FontFamily.SansSerif else FontFamily.Monospace,
                                fontSize = if (key == "List") 12.sp else 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteFunctionCircle(
    icon: ImageVector,
    contentDescription: String,
    iconTint: Color = Color.White,
    borderColor: Color = BorderSubtle,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = SurfaceCard,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.size(56.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
