package com.shreecast.app.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.TransportState
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.components.formatDurationMs
import com.shreecast.app.ui.theme.ShreeAccentTeal
import com.shreecast.app.ui.theme.ShreeError
import com.shreecast.app.ui.theme.ShreeSecondaryBlue
import com.shreecast.app.viewmodel.CastingViewModel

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
                    IconButton(onClick = onBack) {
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
                                    .background(ShreeAccentTeal)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = session?.device?.friendlyName ?: "TV Renderer",
                                style = MaterialTheme.typography.bodySmall,
                                color = ShreeAccentTeal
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShreeCard(modifier = Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = currentMedia.uri,
                    contentDescription = currentMedia.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(16.dp))
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = currentMedia.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${currentMedia.mimeType} · ${playback.transportState.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

            // Playback controls row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if ((session?.mediaItems?.size ?: 0) > 1) {
                    IconButton(
                        onClick = { viewModel.previousMedia() },
                        enabled = (session?.currentIndex ?: 0) > 0
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
                    }
                }

                IconButton(
                    onClick = { viewModel.togglePlayPause() },
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(ShreeSecondaryBlue)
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
                        enabled = (session?.currentIndex ?: 0) < (session?.mediaItems?.lastIndex ?: 0)
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
                    }
                }
            }

            // Volume slider when RenderingControl is supported and TV returned a volume value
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
                containerColor = ShreeError,
                onClick = { viewModel.stopCasting(onStoppedNavigateHome) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
