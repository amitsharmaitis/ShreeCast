package com.shreecast.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.shreecast.app.casting.TranscodeState
import com.shreecast.app.casting.VideoTranscoder
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.components.formatDurationMs
import com.shreecast.app.ui.theme.ConnectPink
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.ui.theme.StatusGreen
import com.shreecast.app.ui.theme.SurfaceCard
import com.shreecast.app.viewmodel.HomeViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@Composable
fun LocalVideoPlayerScreen(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    onCastStarted: () -> Unit,
    onRequireDeviceConnection: () -> Unit
) {
    val media by viewModel.activeLocalPlayerMedia.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val item = media
    if (item == null) {
        Scaffold(containerColor = Color.Black) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No video selected", color = Color.White)
                    Spacer(modifier = Modifier.height(12.dp))
                    ShreePrimaryButton(text = "Go Back", onClick = onBack)
                }
            }
        }
        return
    }

    var isFullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(item.durationMs.coerceAtLeast(0L)) }
    var volumeLevel by remember { mutableFloatStateOf(1f) }
    var isMuted by remember { mutableStateOf(false) }
    var speedIndex by remember { mutableIntStateOf(1) } // 1.0x default
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    var resizeModeIndex by remember { mutableIntStateOf(0) }
    val resizeModes = listOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit",
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Crop",
        AspectRatioFrameLayout.RESIZE_MODE_FILL to "Fill"
    )

    var playerErrorMessage by remember { mutableStateOf<String?>(null) }
    var triedFallbackTranscode by remember { mutableStateOf(false) }
    var resumeBannerText by remember { mutableStateOf<String?>(null) }

    val fallbackTranscoder = remember(context) { VideoTranscoder(context) }
    val transcodeState by fallbackTranscoder.state.collectAsStateWithLifecycle()

    val exoPlayer = remember(item.uri) {
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        ExoPlayer.Builder(context, renderersFactory)
            .build()
            .apply {
                playWhenReady = true
            }
    }

    fun saveProgressNow() {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
        viewModel.saveLocalPlaybackPosition(item, pos, dur)
    }

    // Restore orientation and system bars safely on exit
    fun applyFullscreen(fullscreen: Boolean) {
        isFullscreen = fullscreen
        val act = activity ?: return
        val window = act.window ?: return
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    BackHandler(enabled = isFullscreen) {
        applyFullscreen(false)
    }

    // Load URI & seek to saved resume position
    LaunchedEffect(item.uri) {
        playerErrorMessage = null
        triedFallbackTranscode = false
        val savedPos = viewModel.getSavedPositionMs(item)
        exoPlayer.setMediaItem(MediaItem.fromUri(item.uri))
        exoPlayer.prepare()
        if (savedPos > 3_000L && (item.durationMs <= 0L || savedPos < item.durationMs - 6_000L)) {
            exoPlayer.seekTo(savedPos)
            resumeBannerText = "Resumed from ${formatDurationMs(savedPos)}"
        }
    }

    LaunchedEffect(resumeBannerText) {
        if (resumeBannerText != null) {
            delay(3_000L)
            resumeBannerText = null
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                val dur = exoPlayer.duration
                if (dur > 0L) durationMs = dur
                if (playbackState == Player.STATE_ENDED) {
                    saveProgressNow()
                    controlsVisible = true
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                if (!triedFallbackTranscode) {
                    triedFallbackTranscode = true
                    scope.launch {
                        when (val res = fallbackTranscoder.transcodeToCompatibleMp4(item.uri, item.displayName)) {
                            is AppResult.Success -> {
                                playerErrorMessage = null
                                val resumeAt = positionMs.coerceAtLeast(0L)
                                exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(res.data)))
                                exoPlayer.prepare()
                                if (resumeAt > 3_000L) exoPlayer.seekTo(resumeAt)
                                exoPlayer.playWhenReady = true
                            }
                            is AppResult.Error -> {
                                playerErrorMessage = res.message
                            }
                        }
                    }
                } else {
                    playerErrorMessage =
                        "Cannot decode ${item.displayName} (${error.errorCodeName}). Your device lacks a decoder for this video's codec."
                }
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            saveProgressNow()
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            fallbackTranscoder.cancelActive()
            fallbackTranscoder.cleanupCache()
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                act.window?.let { w ->
                    WindowCompat.getInsetsController(w, w.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    // Pause player when app goes to background
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                saveProgressNow()
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Poll playback position & persist resume bookmark periodically
    LaunchedEffect(exoPlayer) {
        var ticks = 0
        while (isActive) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            if (dur > 0L) durationMs = dur
            ticks++
            if (ticks % 4 == 0 && exoPlayer.isPlaying) {
                saveProgressNow()
            }
            delay(500L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { controlsVisible = !controlsVisible }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    resizeMode = resizeModes[resizeModeIndex].first
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { pv ->
                pv.resizeMode = resizeModes[resizeModeIndex].first
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering && playerErrorMessage == null && transcodeState is TranscodeState.Idle) {
            CircularProgressIndicator(
                color = ConnectPink,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Transcode Fallback Overlay
        val activeTranscode = transcodeState
        if (activeTranscode is TranscodeState.Converting) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MirrorBlue),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Converting to Compatible Format (${activeTranscode.progressPercent}%)",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Native codec rejected by hardware decoder; switching to H.264/AAC MP4...",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    LinearProgressIndicator(
                        progress = { activeTranscode.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = MirrorBlue
                    )
                }
            }
        }

        // Error Card if neither native nor fallback succeeded
        playerErrorMessage?.let { err ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Playback Error",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = {
                            saveProgressNow()
                            onBack()
                        }) {
                            Text("Back", color = Color.White)
                        }
                        Button(
                            onClick = {
                                saveProgressNow()
                                exoPlayer.pause()
                                viewModel.castVideoItem(
                                    media = item,
                                    onCastStarted = onCastStarted,
                                    onRequireDeviceConnection = onRequireDeviceConnection
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MirrorBlue)
                        ) {
                            Text("Try Cast to TV")
                        }
                    }
                }
            }
        }

        resumeBannerText?.let { msg ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = StatusGreen.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 68.dp)
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.Black,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Overlay Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        saveProgressNow()
                        if (isFullscreen) {
                            applyFullscreen(false)
                        } else {
                            onBack()
                        }
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.extension.ifBlank { item.mimeType.substringAfter('/') }.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                    // Speed toggle
                    TextButton(
                        onClick = {
                            speedIndex = (speedIndex + 1) % speeds.size
                            exoPlayer.playbackParameters = PlaybackParameters(speeds[speedIndex])
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = "Speed",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${speeds[speedIndex]}x", color = Color.White)
                    }
                    // Resize mode
                    TextButton(
                        onClick = {
                            resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.AspectRatio,
                            contentDescription = "Aspect ratio",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(resizeModes[resizeModeIndex].second, color = Color.White)
                    }
                    var playerMenuExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { playerMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Player options",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = playerMenuExpanded,
                            onDismissRequest = { playerMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Stream to TV") },
                                onClick = {
                                    playerMenuExpanded = false
                                    saveProgressNow()
                                    exoPlayer.pause()
                                    viewModel.castVideoItem(
                                        media = item,
                                        onCastStarted = onCastStarted,
                                        onRequireDeviceConnection = onRequireDeviceConnection
                                    )
                                }
                            )
                        }
                    }
                }

                // Center Transport Buttons
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(target)
                        },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = "Rewind 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                                saveProgressNow()
                            } else {
                                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                    exoPlayer.seekTo(0L)
                                }
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(ConnectPink.copy(alpha = 0.92f))
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            val max = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                            val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(max)
                            exoPlayer.seekTo(target)
                        },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Bottom Scrub & Volume / Fullscreen Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
                    var isDragging by remember { mutableStateOf(false) }
                    var dragPos by remember { mutableFloatStateOf(0f) }
                    val sliderValue = if (isDragging) dragPos else positionMs.toFloat().coerceIn(0f, safeDuration)

                    Slider(
                        value = sliderValue,
                        onValueChange = {
                            isDragging = true
                            dragPos = it
                        },
                        onValueChangeFinished = {
                            isDragging = false
                            exoPlayer.seekTo(dragPos.toLong())
                            saveProgressNow()
                        },
                        valueRange = 0f..safeDuration
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatDurationMs(sliderValue.toLong())} / ${formatDurationMs(durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    isMuted = !isMuted
                                    exoPlayer.volume = if (isMuted) 0f else volumeLevel
                                }
                            ) {
                                Icon(
                                    imageVector = if (isMuted || volumeLevel == 0f) {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    },
                                    contentDescription = "Volume",
                                    tint = Color.White
                                )
                            }
                            Slider(
                                value = if (isMuted) 0f else volumeLevel,
                                onValueChange = {
                                    isMuted = false
                                    volumeLevel = it
                                    exoPlayer.volume = it
                                },
                                valueRange = 0f..1f,
                                modifier = Modifier.width(100.dp)
                            )
                            IconButton(onClick = { applyFullscreen(!isFullscreen) }) {
                                Icon(
                                    imageVector = if (isFullscreen) {
                                        Icons.Default.FullscreenExit
                                    } else {
                                        Icons.Default.Fullscreen
                                    },
                                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
