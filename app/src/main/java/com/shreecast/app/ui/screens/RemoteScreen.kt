package com.shreecast.app.ui.screens

import android.Manifest
import android.app.Activity
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.core.speech.VoiceSearchHelper
import com.shreecast.app.core.speech.VoiceSearchState
import com.shreecast.app.data.repository.MediaSearchMatcher
import com.shreecast.app.domain.model.MediaItem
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
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun RemoteScreen(
    viewModel: RemoteViewModel,
    onBackToApps: () -> Unit,
    onOpenConnectDevice: () -> Unit,
    libraryVideos: List<MediaItem> = emptyList(),
    onRefreshVideoLibrary: () -> Unit = {},
    onPlayMedia: (MediaItem) -> Unit = {},
    onCastMedia: (MediaItem) -> Unit = {}
) {
    val context = LocalContext.current
    val connectedDevice by viewModel.connectedDevice.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val inputMode by viewModel.inputMode.collectAsStateWithLifecycle()
    val isLgPaired by viewModel.isLgPaired.collectAsStateWithLifecycle()
    val isPairing by viewModel.isPairing.collectAsStateWithLifecycle()
    val pairedBrand by viewModel.pairedBrand.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    var showKeyboardDialog by remember { mutableStateOf(false) }
    var keyboardText by remember { mutableStateOf("") }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var voiceQueryText by remember { mutableStateOf("") }
    var micPermissionDenied by remember { mutableStateOf(false) }

    val voiceHelper = remember(context) { VoiceSearchHelper(context) }
    val voiceState by voiceHelper.state.collectAsStateWithLifecycle()

    DisposableEffect(voiceHelper) {
        onDispose { voiceHelper.destroy() }
    }

    val speechFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                voiceQueryText = spoken
                showVoiceDialog = true
            }
        }
    }

    fun startVoiceRecognition() {
        micPermissionDenied = false
        showVoiceDialog = true
        if (PermissionManager.hasVideoLibraryPermission(context)) {
            onRefreshVideoLibrary()
        }
        if (voiceHelper.isInlineRecognitionAvailable()) {
            voiceHelper.startListening { spoken ->
                voiceQueryText = spoken
            }
        } else {
            runCatching {
                speechFallbackLauncher.launch(VoiceSearchHelper.createFallbackRecognizerIntent("Speak video title to search or cast"))
            }.onFailure {
                voiceHelper.startListening { spoken ->
                    voiceQueryText = spoken
                }
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceRecognition()
        } else {
            micPermissionDenied = true
            showVoiceDialog = true
        }
    }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(2_200L)
            viewModel.clearFeedback()
        }
    }

    val hasActiveCast = activeSession != null

    fun triggerHaptic() {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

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
                    .padding(horizontal = 16.dp, vertical = 14.dp),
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
                        onClick = {
                            triggerHaptic()
                            viewModel.togglePower()
                        },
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
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isPairing) {
                                if (connectedDevice == null) {
                                    onOpenConnectDevice()
                                } else {
                                    viewModel.pairLgWebOsTv()
                                }
                            }
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = connectedDevice?.friendlyName ?: "No TV Connected",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                connectedDevice == null -> "Tap to Connect TV"
                                isPairing -> "Pairing on TV..."
                                isLgPaired -> "${pairedBrand ?: "Smart"} Remote Paired"
                                else -> "Tap to Pair Smart Remote"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                connectedDevice == null -> TextMuted
                                isLgPaired -> StatusGreen
                                else -> RemoteRed
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.size(48.dp))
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
                            onClick = {
                                triggerHaptic()
                                viewModel.setInputMode(RemoteInputMode.DPAD)
                            }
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
                            onClick = {
                                triggerHaptic()
                                viewModel.setInputMode(RemoteInputMode.TOUCHPAD)
                            }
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
                            onClick = {
                                triggerHaptic()
                                viewModel.setInputMode(RemoteInputMode.NUMPAD)
                            }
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
                            onUp = {
                                triggerHaptic()
                                viewModel.sendDpadDirection("UP")
                            },
                            onDown = {
                                triggerHaptic()
                                viewModel.sendDpadDirection("DOWN")
                            },
                            onLeft = {
                                triggerHaptic()
                                viewModel.sendDpadDirection("LEFT")
                            },
                            onRight = {
                                triggerHaptic()
                                viewModel.sendDpadDirection("RIGHT")
                            },
                            onOk = {
                                triggerHaptic()
                                viewModel.sendOkOrPlayPause()
                            },
                            onVolUp = {
                                triggerHaptic()
                                viewModel.stepVolume(5)
                            },
                            onVolDown = {
                                triggerHaptic()
                                viewModel.stepVolume(-5)
                            },
                            onChUp = {
                                triggerHaptic()
                                viewModel.stepChannel(1)
                            },
                            onChDown = {
                                triggerHaptic()
                                viewModel.stepChannel(-1)
                            }
                        )
                    }

                    RemoteInputMode.TOUCHPAD -> {
                        TouchpadPanel(
                            onSwipe = { dir ->
                                triggerHaptic()
                                viewModel.sendDpadDirection(dir)
                            },
                            onTap = {
                                triggerHaptic()
                                viewModel.sendOkOrPlayPause()
                            }
                        )
                    }

                    RemoteInputMode.NUMPAD -> {
                        NumpadPanel(
                            onKeyPress = { key ->
                                triggerHaptic()
                                viewModel.sendNumpadKey(key)
                            }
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
                            .widthIn(max = 320.dp)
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
                                onClick = {
                                    triggerHaptic()
                                    viewModel.seekRelative(-10_000L)
                                },
                                enabled = playbackState.canSeek,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.FastRewind, contentDescription = "-10s", tint = Color.White)
                            }
                            Surface(
                                onClick = {
                                    triggerHaptic()
                                    viewModel.togglePlayPause()
                                },
                                shape = CircleShape,
                                color = MirrorBlue,
                                modifier = Modifier.size(48.dp)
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
                                onClick = {
                                    triggerHaptic()
                                    viewModel.seekRelative(10_000L)
                                },
                                enabled = playbackState.canSeek,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.FastForward, contentDescription = "+10s", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    triggerHaptic()
                                    viewModel.stopPlayback()
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop", tint = RemoteRed)
                            }
                        }
                    }
                }

                // Two Rows of Four Circular Function Buttons
                Column(
                    modifier = Modifier
                        .widthIn(max = 296.dp)
                        .fillMaxWidth(),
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
                            onClick = {
                                triggerHaptic()
                                viewModel.sendFunctionKey("Color Options")
                            }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            onClick = {
                                triggerHaptic()
                                viewModel.sendFunctionKey("Back")
                            }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.Default.Home,
                            contentDescription = "TV Home",
                            onClick = {
                                triggerHaptic()
                                if (isLgPaired || connectedDevice != null) {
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
                            onClick = {
                                triggerHaptic()
                                if (PermissionManager.hasRecordAudioPermission(context)) {
                                    startVoiceRecognition()
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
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
                            onClick = {
                                triggerHaptic()
                                viewModel.toggleMute()
                            }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.AutoMirrored.Filled.Input,
                            contentDescription = "Input source",
                            onClick = {
                                triggerHaptic()
                                viewModel.sendFunctionKey("Input Source")
                            }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.Default.Menu,
                            contentDescription = "TV Menu",
                            onClick = {
                                triggerHaptic()
                                viewModel.sendFunctionKey("TV Menu")
                            }
                        )
                        RemoteFunctionCircle(
                            icon = Icons.Default.Keyboard,
                            contentDescription = "On-screen keyboard",
                            onClick = {
                                triggerHaptic()
                                showKeyboardDialog = true
                            }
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
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showVoiceDialog) {
        val voiceMatches = remember(libraryVideos, voiceQueryText) {
            if (voiceQueryText.isBlank()) emptyList()
            else MediaSearchMatcher.search(libraryVideos, voiceQueryText)
        }
        AlertDialog(
            onDismissRequest = {
                voiceHelper.resetState()
                showVoiceDialog = false
            },
            containerColor = SurfaceCard,
            title = { Text("Voice Search") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (micPermissionDenied && !PermissionManager.hasRecordAudioPermission(context)) {
                        Text(
                            text = "Microphone permission is required for voice search.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        TextButton(
                            onClick = {
                                context.startActivity(PermissionManager.createAppSettingsIntent(context))
                            }
                        ) {
                            Text("Open Settings", color = IconPurple)
                        }
                    } else {
                        when (val vs = voiceState) {
                            is VoiceSearchState.Listening -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = null, tint = IconPurple)
                                    Text(
                                        text = vs.partialText.ifBlank { "Listening... Speak video title" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White
                                    )
                                }
                            }
                            is VoiceSearchState.Error -> {
                                Text(
                                    text = vs.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            else -> Unit
                        }

                        if (voiceQueryText.isNotBlank()) {
                            Text(
                                text = "Heard: \"$voiceQueryText\"",
                                style = MaterialTheme.typography.labelLarge,
                                color = StatusGreen
                            )
                            if (voiceMatches.isEmpty()) {
                                Text(
                                    text = if (libraryVideos.isEmpty()) {
                                        "No local videos scanned yet. Open Videos to grant library access or pick files."
                                    } else {
                                        "No matching videos found for \"$voiceQueryText\"."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(minOf(200, voiceMatches.size * 56).dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(voiceMatches, key = { it.uri.toString() }) { media ->
                                        RemoteSearchResultRow(
                                            media = media,
                                            onPlay = {
                                                voiceHelper.resetState()
                                                showVoiceDialog = false
                                                onPlayMedia(media)
                                            },
                                            onCast = {
                                                voiceHelper.resetState()
                                                showVoiceDialog = false
                                                onCastMedia(media)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (voiceQueryText.isNotBlank() && isLgPaired) {
                        TextButton(
                            onClick = {
                                viewModel.sendKeyboardText(voiceQueryText)
                                voiceHelper.resetState()
                                showVoiceDialog = false
                            }
                        ) {
                            Text("Send to TV", color = MirrorBlue)
                        }
                    }
                    TextButton(
                        onClick = {
                            if (PermissionManager.hasRecordAudioPermission(context)) {
                                startVoiceRecognition()
                            } else {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    ) {
                        Text(
                            text = if (voiceState is VoiceSearchState.Listening) "Restart Mic" else "Speak Again",
                            color = IconPurple
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        voiceHelper.resetState()
                        showVoiceDialog = false
                    }
                ) {
                    Text("Close")
                }
            }
        )
    }

    if (showKeyboardDialog) {
        LaunchedEffect(showKeyboardDialog) {
            if (PermissionManager.hasVideoLibraryPermission(context)) {
                onRefreshVideoLibrary()
            }
        }
        val textMatches = remember(libraryVideos, keyboardText) {
            if (keyboardText.isBlank()) emptyList()
            else MediaSearchMatcher.search(libraryVideos, keyboardText)
        }
        AlertDialog(
            onDismissRequest = { showKeyboardDialog = false },
            containerColor = SurfaceCard,
            modifier = Modifier.imePadding(),
            title = { Text("Search Videos & TV Input") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = keyboardText,
                        onValueChange = { keyboardText = it },
                        placeholder = { Text("Search filename/format or type for TV...") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (keyboardText.isNotEmpty()) {
                                IconButton(onClick = { keyboardText = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                val first = textMatches.firstOrNull()
                                if (first != null) {
                                    showKeyboardDialog = false
                                    onPlayMedia(first)
                                } else if (isLgPaired && keyboardText.isNotBlank()) {
                                    viewModel.sendKeyboardText(keyboardText)
                                    keyboardText = ""
                                    showKeyboardDialog = false
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (keyboardText.isNotBlank()) {
                        if (textMatches.isEmpty()) {
                            Text(
                                text = "No matching local videos for \"$keyboardText\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(minOf(200, textMatches.size * 56).dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(textMatches, key = { it.uri.toString() }) { media ->
                                    RemoteSearchResultRow(
                                        media = media,
                                        onPlay = {
                                            showKeyboardDialog = false
                                            onPlayMedia(media)
                                        },
                                        onCast = {
                                            showKeyboardDialog = false
                                            onCastMedia(media)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = keyboardText.isNotBlank(),
                    onClick = {
                        viewModel.sendKeyboardText(keyboardText)
                        keyboardText = ""
                        showKeyboardDialog = false
                    }
                ) {
                    Text("Send to TV", color = RemoteRed)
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
private fun RemoteSearchResultRow(
    media: MediaItem,
    onPlay: () -> Unit,
    onCast: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceElevated,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = media.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = media.extension.ifBlank { media.mimeType.substringAfter('/') }.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            var rowMenuExpanded by remember { mutableStateOf(false) }
            IconButton(onClick = onPlay, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = StatusGreen)
            }
            Box {
                IconButton(onClick = { rowMenuExpanded = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More actions", tint = TextMuted)
                }
                DropdownMenu(
                    expanded = rowMenuExpanded,
                    onDismissRequest = { rowMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Play on phone") },
                        onClick = {
                            rowMenuExpanded = false
                            onPlay()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Stream to TV") },
                        onClick = {
                            rowMenuExpanded = false
                            onCast()
                        }
                    )
                }
            }
        }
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
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val factor = minOf(1f, maxWidth.value / 320f)
        val clusterWidth = (320f * factor).dp
        val clusterHeight = (256f * factor).dp
        val cxDp = 160f * factor
        val cyDp = 112f * factor
        val dpadMidRadiusDp = 62f * factor
        val dpadStrokeDp = 48f * factor
        val rockerInnerRadiusDp = 99f * factor
        val rockerOuterRadiusDp = 135f * factor
        val rockerMidRadiusDp = (rockerInnerRadiusDp + rockerOuterRadiusDp) / 2f

        fun polarDp(radiusDp: Float, angleDeg: Float): Pair<Float, Float> {
            val rad = Math.toRadians(angleDeg.toDouble())
            return Pair(
                cxDp + (radiusDp * cos(rad)).toFloat(),
                cyDp + (radiusDp * sin(rad)).toFloat()
            )
        }

        Box(
            modifier = Modifier.size(width = clusterWidth, height = clusterHeight)
        ) {
            // Subtle red glow behind D-Pad centered at (160, 112)
            Box(
                modifier = Modifier
                    .offset(x = (cxDp - 98f * factor).dp, y = (cyDp - 98f * factor).dp)
                    .size((196f * factor).dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(RemoteRed.copy(alpha = 0.22f), Color.Transparent)
                        )
                    )
            )

            // Canvas for Clean Curved VL/CH Wing Sectors + 4-Quadrant Red Ring
            Canvas(modifier = Modifier.fillMaxSize()) {
                val scale = size.width / (320f * factor)
                val cx = cxDp * scale
                val cy = cyDp * scale
                val rIn = rockerInnerRadiusDp * scale
                val rOut = rockerOuterRadiusDp * scale

                fun buildSectorPath(startDeg: Float, sweepDeg: Float): Path {
                    val outerRect = Rect(cx - rOut, cy - rOut, cx + rOut, cy + rOut)
                    val innerRect = Rect(cx - rIn, cy - rIn, cx + rIn, cy + rIn)
                    return Path().apply {
                        arcTo(outerRect, startDeg, sweepDeg, true)
                        arcTo(innerRect, startDeg + sweepDeg, -sweepDeg, false)
                        close()
                    }
                }

                // Left curved Volume Rocker wing (112° bottom -> 174° top)
                val vlPath = buildSectorPath(112f, 62f)
                drawPath(path = vlPath, color = SurfaceCard, style = Fill)
                drawPath(path = vlPath, color = BorderSubtle, style = Stroke(width = 1.5f * scale))

                // Right curved Channel Rocker wing (6° top -> 68° bottom)
                val chPath = buildSectorPath(6f, 62f)
                drawPath(path = chPath, color = SurfaceCard, style = Fill)
                drawPath(path = chPath, color = BorderSubtle, style = Stroke(width = 1.5f * scale))

                // Red 4-Quadrant D-Pad ring
                val dpadR = dpadMidRadiusDp * scale
                val dpadW = dpadStrokeDp * scale
                val dpadTopLeft = Offset(cx - dpadR, cy - dpadR)
                val dpadSize = Size(dpadR * 2f, dpadR * 2f)

                val quadrantStarts = listOf(-132f, -42f, 48f, 138f)
                quadrantStarts.forEach { start ->
                    drawArc(
                        color = RemoteRed,
                        startAngle = start,
                        sweepAngle = 84f,
                        useCenter = false,
                        topLeft = dpadTopLeft,
                        size = dpadSize,
                        style = Stroke(width = dpadW, cap = StrokeCap.Butt)
                    )
                }
            }

            // D-Pad Arrow Buttons centered at exact polar centers (48dp minimum touch targets)
            val dpadUpPos = polarDp(dpadMidRadiusDp, -90f)
            IconButton(
                onClick = onUp,
                modifier = Modifier
                    .offset(x = (dpadUpPos.first - 24f).dp, y = (dpadUpPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up", tint = Color.White)
            }

            val dpadDownPos = polarDp(dpadMidRadiusDp, 90f)
            IconButton(
                onClick = onDown,
                modifier = Modifier
                    .offset(x = (dpadDownPos.first - 24f).dp, y = (dpadDownPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down", tint = Color.White)
            }

            val dpadLeftPos = polarDp(dpadMidRadiusDp, 180f)
            IconButton(
                onClick = onLeft,
                modifier = Modifier
                    .offset(x = (dpadLeftPos.first - 24f).dp, y = (dpadLeftPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "Left", tint = Color.White)
            }

            val dpadRightPos = polarDp(dpadMidRadiusDp, 0f)
            IconButton(
                onClick = onRight,
                modifier = Modifier
                    .offset(x = (dpadRightPos.first - 24f).dp, y = (dpadRightPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Right", tint = Color.White)
            }

            // Center OK Button
            val okSize = (68f * factor).dp
            val okHalf = (34f * factor)
            Surface(
                onClick = onOk,
                shape = CircleShape,
                color = SurfaceCard,
                border = BorderStroke(4.dp, SurfaceBlack),
                modifier = Modifier
                    .offset(x = (cxDp - okHalf).dp, y = (cyDp - okHalf).dp)
                    .size(okSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "OK",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                }
            }

            // Volume Rocker (+ at 161°, VL at 143°, - at 125°) squarely centered inside left arc (112°..174°)
            val volUpPos = polarDp(rockerMidRadiusDp, 161f)
            IconButton(
                onClick = onVolUp,
                modifier = Modifier
                    .offset(x = (volUpPos.first - 24f).dp, y = (volUpPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Volume Up", tint = Color.White, modifier = Modifier.size(18.dp))
            }

            val vlLabelPos = polarDp(rockerMidRadiusDp, 143f)
            Box(
                modifier = Modifier
                    .offset(x = (vlLabelPos.first - 16f).dp, y = (vlLabelPos.second - 12f).dp)
                    .size(width = 32.dp, height = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "VL",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            val volDownPos = polarDp(rockerMidRadiusDp, 125f)
            IconButton(
                onClick = onVolDown,
                modifier = Modifier
                    .offset(x = (volDownPos.first - 24f).dp, y = (volDownPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Volume Down", tint = Color.White, modifier = Modifier.size(18.dp))
            }

            // Channel Rocker (+ at 19°, CH at 37°, - at 55°) squarely centered inside right arc (6°..68°)
            val chUpPos = polarDp(rockerMidRadiusDp, 19f)
            IconButton(
                onClick = onChUp,
                modifier = Modifier
                    .offset(x = (chUpPos.first - 24f).dp, y = (chUpPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Channel Up", tint = Color.White, modifier = Modifier.size(18.dp))
            }

            val chLabelPos = polarDp(rockerMidRadiusDp, 37f)
            Box(
                modifier = Modifier
                    .offset(x = (chLabelPos.first - 16f).dp, y = (chLabelPos.second - 12f).dp)
                    .size(width = 32.dp, height = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "CH",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            val chDownPos = polarDp(rockerMidRadiusDp, 55f)
            IconButton(
                onClick = onChDown,
                modifier = Modifier
                    .offset(x = (chDownPos.first - 24f).dp, y = (chDownPos.second - 24f).dp)
                    .size(48.dp)
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Channel Down", tint = Color.White, modifier = Modifier.size(18.dp))
            }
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
            .widthIn(max = 320.dp)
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
            .widthIn(max = 320.dp)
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
