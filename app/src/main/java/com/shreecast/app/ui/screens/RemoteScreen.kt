package com.shreecast.app.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.domain.model.TransportState
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.theme.ShreeAccentTeal
import com.shreecast.app.ui.theme.ShreeError
import com.shreecast.app.ui.theme.ShreeSecondaryBlue
import com.shreecast.app.viewmodel.RemoteViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(
    viewModel: RemoteViewModel,
    onBack: () -> Unit,
    onOpenConnectDevice: () -> Unit
) {
    val connectedDevice by viewModel.connectedDevice.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val unsupportedNotice by viewModel.unsupportedNotice.collectAsStateWithLifecycle()

    val caps = connectedDevice?.capabilities
    val hasActiveCast = activeSession != null
    val canVolume = connectedDevice != null && caps?.supportsVolumeControl == true && playbackState.volumePercent != null
    val canPower = connectedDevice != null && caps?.supportsPowerControl == true
    val canChannel = connectedDevice != null && caps?.supportsChannelControl == true
    val canDpad = connectedDevice != null && caps?.supportsDpadNavigation == true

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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Remote", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = connectedDevice?.friendlyName ?: "Not Connected",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (connectedDevice != null) ShreeAccentTeal else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenConnectDevice) {
                        Icon(
                            Icons.Default.CastConnected,
                            contentDescription = "Connected TV",
                            tint = if (connectedDevice != null) ShreeAccentTeal else MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (unsupportedNotice != null) {
                ShreeCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = unsupportedNotice.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Top utility bar (Home + Power with honest DLNA gating)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RemoteRoundButton(
                    icon = Icons.Default.Home,
                    contentDescription = "Home",
                    enabled = true,
                    onClick = onBack
                )

                Text(
                    text = when {
                        connectedDevice == null -> "Connect a compatible TV to use Remote"
                        hasActiveCast -> "DLNA Media Controls Active"
                        else -> "Start casting media to enable playback keys"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                )

                RemoteRoundButton(
                    icon = Icons.Default.PowerSettingsNew,
                    contentDescription = "Power (Not supported via DLNA)",
                    enabled = true,
                    tint = if (canPower) ShreeError else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    onClick = {
                        viewModel.showUnsupported(
                            "TV Power Off is not part of the standard DLNA/UPnP MediaRenderer protocol."
                        )
                    }
                )
            }

            // Media playback row
            ShreeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RemoteTileButton(
                        icon = Icons.Default.FastRewind,
                        label = "-10s",
                        enabled = hasActiveCast && playbackState.canSeek,
                        onClick = { viewModel.seekRelative(-10_000L) }
                    )
                    RemoteTileButton(
                        icon = if (playbackState.transportState == TransportState.PLAYING) {
                            Icons.Default.Pause
                        } else {
                            Icons.Default.PlayArrow
                        },
                        label = if (playbackState.transportState == TransportState.PLAYING) "Pause" else "Play",
                        enabled = hasActiveCast,
                        accent = true,
                        onClick = { viewModel.togglePlayPause() }
                    )
                    RemoteTileButton(
                        icon = Icons.Default.FastForward,
                        label = "+10s",
                        enabled = hasActiveCast && playbackState.canSeek,
                        onClick = { viewModel.seekRelative(10_000L) }
                    )
                    RemoteTileButton(
                        icon = Icons.Default.Stop,
                        label = "Stop",
                        enabled = hasActiveCast,
                        onClick = { viewModel.stopPlayback() }
                    )
                }
            }

            // Channel & Volume columns
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Channel column (disabled with explanation for DLNA-only renderers)
                ShreeCard(
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (canChannel) 1f else 0.5f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(onClick = {
                            viewModel.showUnsupported("Channel switching requires TV tuner control, which DLNA renderers do not expose.")
                        }) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Channel Up")
                        }
                        Text("CH", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = {
                            viewModel.showUnsupported("Channel switching requires TV tuner control, which DLNA renderers do not expose.")
                        }) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Channel Down")
                        }
                    }
                }

                // Mute button in center
                RemoteTileButton(
                    icon = if (playbackState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    label = if (playbackState.isMuted) "Muted" else "Mute",
                    enabled = canVolume,
                    onClick = { viewModel.toggleMute() }
                )

                // Volume column (enabled when RenderingControl exists and TV returned real volume)
                ShreeCard(
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (canVolume) 1f else 0.5f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(onClick = { viewModel.stepVolume(5) }) {
                            Icon(Icons.Default.Add, contentDescription = "Volume Up")
                        }
                        Text(
                            text = playbackState.volumePercent?.let { "$it%" } ?: "--%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(onClick = { viewModel.stepVolume(-5) }) {
                            Icon(Icons.Default.Remove, contentDescription = "Volume Down")
                        }
                    }
                }
            }

            // Circular D-Pad (honestly disabled when DLNA-only)
            ShreeCard(
                modifier = Modifier
                    .size(224.dp)
                    .alpha(if (canDpad) 1f else 0.55f)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = {
                            viewModel.showUnsupported("Menu D-Pad navigation is not supported over standard DLNA AVTransport.")
                        },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Up")
                    }
                    IconButton(
                        onClick = {
                            viewModel.showUnsupported("Menu D-Pad navigation is not supported over standard DLNA AVTransport.")
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Down")
                    }
                    IconButton(
                        onClick = {
                            viewModel.showUnsupported("Menu D-Pad navigation is not supported over standard DLNA AVTransport.")
                        },
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "Left")
                    }
                    IconButton(
                        onClick = {
                            viewModel.showUnsupported("Menu D-Pad navigation is not supported over standard DLNA AVTransport.")
                        },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Right")
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center
                    ) {
                        IconButton(onClick = {
                            if (hasActiveCast) {
                                viewModel.togglePlayPause()
                            } else {
                                viewModel.showUnsupported("Menu OK button requires proprietary TV control; start casting to use Play/Pause.")
                            }
                        }) {
                            Text("OK", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteRoundButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    ShreeCard(modifier = Modifier.size(48.dp)) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxSize()
        ) {
            Icon(icon, contentDescription = contentDescription, tint = tint)
        }
    }
}

@Composable
private fun RemoteTileButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.alpha(if (enabled) 1f else 0.45f)
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (accent) ShreeSecondaryBlue else MaterialTheme.colorScheme.primaryContainer
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (accent) Color.White else ShreeSecondaryBlue
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
