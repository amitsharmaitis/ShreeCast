package com.shreecast.app.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BurstMode
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.TransportState
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.components.formatDurationMs
import com.shreecast.app.ui.theme.GradSliderFrom
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.ui.theme.RemoteRed
import com.shreecast.app.ui.theme.StatusGreen
import com.shreecast.app.ui.theme.SurfaceElevated
import com.shreecast.app.ui.theme.TextMuted
import com.shreecast.app.viewmodel.CastingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastingScreen(
    viewModel: CastingViewModel,
    onBack: () -> Unit,
    onStoppedNavigateHome: () -> Unit
) {
    val session by viewModel.activeSession.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val castError by viewModel.castError.collectAsStateWithLifecycle()
    val transcodeState by viewModel.transcodeState.collectAsStateWithLifecycle()

    if (castError != null) {
        ErrorScreen(
            error = castError!!,
            onPrimaryAction = {
                viewModel.clearError()
                onBack()
            },
            onSecondaryAction = {
                viewModel.clearError()
                onStoppedNavigateHome()
            }
        )
        return
    }

    val currentMedia = session?.currentMedia

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Now Casting", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(StatusGreen)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = session?.device?.friendlyName ?: "TV Renderer",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (session == null || currentMedia == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No active cast session", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(12.dp))
                    ShreePrimaryButton(text = "Back to Home", onClick = onStoppedNavigateHome)
                }
            }
            return@Scaffold
        }

        val uriStr = currentMedia.uri.toString()
        val isRemoteHttpImage = currentMedia.mediaType == MediaType.PHOTO &&
            (uriStr.startsWith("http://", ignoreCase = true) || uriStr.startsWith("https://", ignoreCase = true))

        var remoteBitmap by remember(uriStr) { mutableStateOf<Bitmap?>(null) }
        if (isRemoteHttpImage) {
            LaunchedEffect(uriStr) {
                remoteBitmap = withContext(Dispatchers.IO) {
                    runCatching {
                        val conn = (URL(uriStr).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 6_000
                            readTimeout = 8_000
                            setRequestProperty("User-Agent", "ShreeCast/1.0")
                        }
                        conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    }.getOrNull()
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val activeTranscode = transcodeState
            if (activeTranscode is com.shreecast.app.casting.TranscodeState.Converting) {
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Optimizing ${activeTranscode.fileName} for TV (${activeTranscode.progressPercent}%)...",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { activeTranscode.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = MirrorBlue
                        )
                    }
                }
            }

            ShreeCard(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isRemoteHttpImage && remoteBitmap != null -> {
                            Image(
                                bitmap = remoteBitmap!!.asImageBitmap(),
                                contentDescription = currentMedia.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        uriStr.startsWith("http://", ignoreCase = true) || uriStr.startsWith("https://", ignoreCase = true) -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = MirrorBlue,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Streaming Web Media",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                        }
                        else -> {
                            AsyncImage(
                                model = currentMedia.uri,
                                contentDescription = currentMedia.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    if (session?.isSlideshowActive == true) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = GradSliderFrom.copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BurstMode,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Slideshow ${(session?.currentIndex ?: 0) + 1}/${session?.mediaItems?.size ?: 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = currentMedia.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                val stateLabel = if (session?.isSlideshowActive == true && playback.transportState == TransportState.PAUSED) {
                    "SLIDESHOW PAUSED"
                } else {
                    playback.transportState.name
                }
                Text(
                    text = "${currentMedia.mimeType} · $stateLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (currentMedia.mediaType != MediaType.PHOTO) {
                val duration = playback.durationMs.coerceAtLeast(1L).toFloat()
                var isDragging by remember { mutableStateOf(false) }
                var dragValue by remember { mutableFloatStateOf(playback.positionMs.toFloat()) }
                val sliderPos = if (isDragging) dragValue else playback.positionMs.toFloat().coerceIn(0f, duration)

                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = sliderPos,
                        onValueChange = {
                            isDragging = true
                            dragValue = it
                        },
                        onValueChangeFinished = {
                            isDragging = false
                            viewModel.seekTo(dragValue.toLong())
                        },
                        valueRange = 0f..duration,
                        enabled = playback.canSeek
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(sliderPos.toLong()),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = formatDurationMs(playback.durationMs),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if ((session?.mediaItems?.size ?: 0) > 1) {
                    IconButton(
                        onClick = { viewModel.previousMedia() },
                        enabled = session?.isSlideshowActive == true || (session?.currentIndex ?: 0) > 0
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
                    }
                }

                IconButton(
                    onClick = { viewModel.togglePlayPause() },
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MirrorBlue)
                ) {
                    Icon(
                        imageVector = if (playback.transportState == TransportState.PLAYING) {
                            Icons.Default.Pause
                        } else {
                            Icons.Default.PlayArrow
                        },
                        contentDescription = "Play or Pause",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                if ((session?.mediaItems?.size ?: 0) > 1) {
                    IconButton(
                        onClick = { viewModel.nextMedia() },
                        enabled = session?.isSlideshowActive == true || (session?.currentIndex ?: 0) < (session?.mediaItems?.lastIndex ?: 0)
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
                    }
                }
            }

            val volPercent = playback.volumePercent
            if (playback.canControlVolume && volPercent != null) {
                ShreeCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { viewModel.toggleMute() }) {
                            Icon(
                                imageVector = if (playback.isMuted) {
                                    Icons.AutoMirrored.Filled.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                },
                                contentDescription = "Toggle mute"
                            )
                        }
                        Slider(
                            value = volPercent.toFloat(),
                            onValueChange = { viewModel.setVolume(it.toInt()) },
                            valueRange = 0f..100f,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "$volPercent%",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            ShreePrimaryButton(
                text = "Stop Casting",
                containerColor = RemoteRed,
                onClick = { viewModel.stopCasting(onStoppedNavigateHome) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
