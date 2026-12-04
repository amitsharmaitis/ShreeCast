package com.shreecast.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BurstMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.components.formatFileSize
import com.shreecast.app.ui.theme.GradSliderFrom
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.viewmodel.HomeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoPickerScreen(
    viewModel: HomeViewModel,
    slideshowMode: Boolean = false,
    onBack: () -> Unit,
    onCastStarted: () -> Unit,
    onRequireDeviceConnection: () -> Unit
) {
    val selectedMedia by viewModel.selectedMedia.collectAsStateWithLifecycle()
    val isStartingCast by viewModel.isStartingCast.collectAsStateWithLifecycle()
    val homeError by viewModel.homeError.collectAsStateWithLifecycle()
    var autoAdvanceEnabled by remember(slideshowMode, selectedMedia.size) {
        mutableStateOf((slideshowMode || selectedMedia.size > 1) && selectedMedia.size > 1)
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
                title = {
                    Text(
                        text = if (slideshowMode) {
                            "Photo Slider (${selectedMedia.size})"
                        } else {
                            "Selected Photos (${selectedMedia.size})"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            homeError?.let { err ->
                ShreeCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                ) {
                    Text(
                        text = "${err.title}: ${err.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (selectedMedia.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.BurstMode,
                            contentDescription = null,
                            tint = GradSliderFrom
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Auto-advance slideshow",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    FilterChip(
                        selected = autoAdvanceEnabled,
                        onClick = { autoAdvanceEnabled = !autoAdvanceEnabled },
                        label = { Text(if (autoAdvanceEnabled) "Auto ON" else "Manual") }
                    )
                }
            }

            if (selectedMedia.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No photos selected", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(selectedMedia, key = { _, item -> item.id }) { index, item ->
                        ShreeCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.castSelectedMedia(
                                        startIndex = index,
                                        isSlideshow = autoAdvanceEnabled,
                                        onCastStarted = onCastStarted,
                                        onRequireDeviceConnection = onRequireDeviceConnection
                                    )
                                }
                        ) {
                            Column {
                                AsyncImage(
                                    model = item.uri,
                                    contentDescription = item.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1.1f)
                                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                                )
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = formatFileSize(item.sizeBytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                ShreePrimaryButton(
                    text = when {
                        isStartingCast -> "Sending Photo..."
                        autoAdvanceEnabled && selectedMedia.size > 1 -> "Start Auto Slideshow"
                        selectedMedia.size > 1 -> "Cast Photo Playlist"
                        else -> "Cast Photo to TV"
                    },
                    containerColor = if (autoAdvanceEnabled) GradSliderFrom else MirrorBlue,
                    enabled = !isStartingCast,
                    onClick = {
                        viewModel.castSelectedMedia(
                            startIndex = 0,
                            isSlideshow = autoAdvanceEnabled,
                            onCastStarted = onCastStarted,
                            onRequireDeviceConnection = onRequireDeviceConnection
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
