package com.shreecast.app.ui.screens

import android.Manifest
import android.app.Activity
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.shreecast.app.casting.TranscodeState
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.core.speech.VoiceSearchHelper
import com.shreecast.app.core.speech.VoiceSearchState
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.components.formatDurationMs
import com.shreecast.app.ui.components.formatFileSize
import com.shreecast.app.ui.theme.ConnectPink
import com.shreecast.app.ui.theme.IconPurple
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.ui.theme.RemoteRed
import com.shreecast.app.ui.theme.ShreeSecondaryBlue
import com.shreecast.app.ui.theme.StatusGreen
import com.shreecast.app.ui.theme.SurfaceCard
import com.shreecast.app.ui.theme.SurfaceElevated
import com.shreecast.app.ui.theme.TextMuted
import com.shreecast.app.viewmodel.HomeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPickerScreen(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    onPlayLocally: (MediaItem) -> Unit,
    onCastStarted: () -> Unit,
    onRequireDeviceConnection: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    val allVideos by viewModel.allLibraryVideos.collectAsStateWithLifecycle()
    val filteredVideos by viewModel.filteredVideos.collectAsStateWithLifecycle()
    val searchQuery by viewModel.videoSearchQuery.collectAsStateWithLifecycle()
    val bookmarksByKey by viewModel.playbackBookmarksByKey.collectAsStateWithLifecycle()
    val isScanningLibrary by viewModel.isScanningLibrary.collectAsStateWithLifecycle()
    val isResolvingMedia by viewModel.isResolvingMedia.collectAsStateWithLifecycle()
    val isStartingCast by viewModel.isStartingCast.collectAsStateWithLifecycle()
    val transcodeState by viewModel.transcodeState.collectAsStateWithLifecycle()
    val homeError by viewModel.homeError.collectAsStateWithLifecycle()
    val pickerMessage by viewModel.pickerMessage.collectAsStateWithLifecycle()
    val libraryMessage by viewModel.libraryMessage.collectAsStateWithLifecycle()

    var hasLibraryPerm by remember {
        mutableStateOf(PermissionManager.hasVideoLibraryPermission(context))
    }
    var hasMicPerm by remember {
        mutableStateOf(PermissionManager.hasRecordAudioPermission(context))
    }
    var micPermissionDenied by remember { mutableStateOf(false) }

    val voiceHelper = remember(context) { VoiceSearchHelper(context) }
    val voiceState by voiceHelper.state.collectAsStateWithLifecycle()

    DisposableEffect(voiceHelper) {
        onDispose { voiceHelper.destroy() }
    }

    val libraryPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasLibraryPerm = PermissionManager.hasVideoLibraryPermission(context)
        if (hasLibraryPerm) {
            viewModel.refreshDeviceVideoLibrary()
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.onDocumentVideosPicked(uris, context.contentResolver)
        }
    }

    val fallbackSpeechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                viewModel.updateVideoSearchQuery(spoken)
            }
        }
    }

    fun beginVoiceSearch() {
        focusManager.clearFocus()
        micPermissionDenied = false
        if (voiceHelper.isInlineRecognitionAvailable()) {
            voiceHelper.startListening { spokenText ->
                viewModel.updateVideoSearchQuery(spokenText)
            }
        } else {
            runCatching {
                fallbackSpeechLauncher.launch(
                    VoiceSearchHelper.createFallbackRecognizerIntent("Speak video title or format")
                )
            }.onFailure {
                voiceHelper.startListening { spokenText ->
                    viewModel.updateVideoSearchQuery(spokenText)
                }
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPerm = granted
        if (granted) {
            micPermissionDenied = false
            beginVoiceSearch()
        } else {
            micPermissionDenied = true
        }
    }

    LaunchedEffect(hasLibraryPerm) {
        if (hasLibraryPerm) {
            viewModel.refreshDeviceVideoLibrary()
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
                title = {
                    Column {
                        Text("Videos & Formats", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "MKV, MP4, AVI, MOV, WMV, FLV, WebM, 3GP, MPEG, TS",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (hasLibraryPerm) {
                                viewModel.refreshDeviceVideoLibrary()
                            } else {
                                libraryPermLauncher.launch(PermissionManager.requiredVideoLibraryPermissions())
                            }
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Rescan videos", tint = ConnectPink)
                    }
                    IconButton(
                        onClick = {
                            openDocumentLauncher.launch(
                                arrayOf(
                                    "video/*",
                                    "application/x-matroska",
                                    "application/mp2t",
                                    "*/*"
                                )
                            )
                        }
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Browse any file", tint = MirrorBlue)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Keyboard + Voice Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.updateVideoSearchQuery(it) },
                singleLine = true,
                placeholder = { Text("Search videos by name or format (e.g. mkv)...") },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted)
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateVideoSearchQuery("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                        IconButton(
                            onClick = {
                                if (voiceState is VoiceSearchState.Listening) {
                                    voiceHelper.stopListening()
                                } else if (PermissionManager.hasRecordAudioPermission(context)) {
                                    hasMicPerm = true
                                    beginVoiceSearch()
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (voiceState is VoiceSearchState.Listening) {
                                    Icons.Default.Stop
                                } else {
                                    Icons.Default.Mic
                                },
                                contentDescription = "Voice search",
                                tint = if (voiceState is VoiceSearchState.Listening) RemoteRed else IconPurple
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { focusManager.clearFocus() }
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Voice Search Feedback Banner
            when (val vs = voiceState) {
                is VoiceSearchState.Listening -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = IconPurple.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, IconPurple.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = null, tint = IconPurple)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = vs.partialText.ifBlank { "Listening... Speak video name" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { voiceHelper.resetState() }) {
                                Text("Cancel", color = RemoteRed)
                            }
                        }
                    }
                }
                is VoiceSearchState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = vs.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { voiceHelper.resetState() }) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
                else -> Unit
            }

            if (micPermissionDenied && !hasMicPerm) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Microphone permission is denied. Enable it in Settings to use voice search.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                context.startActivity(PermissionManager.createAppSettingsIntent(context))
                            }
                        ) {
                            Text("Settings", color = ConnectPink)
                        }
                    }
                }
            }

            // Transcode fallback live progress banner
            val activeTranscode = transcodeState
            if (activeTranscode is TranscodeState.Converting) {
                ShreeCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MirrorBlue.copy(alpha = 0.15f),
                    borderColor = MirrorBlue
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Optimizing ${activeTranscode.fileName} for your TV (${activeTranscode.progressPercent}%)...",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            fontWeight = FontWeight.Medium
                        )
                        LinearProgressIndicator(
                            progress = { activeTranscode.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = MirrorBlue
                        )
                    }
                }
            } else if (isScanningLibrary || isResolvingMedia || isStartingCast) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = ConnectPink
                )
            }

            homeError?.let { err ->
                ShreeCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                ) {
                    Text(
                        text = "${err.title}: ${err.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            (pickerMessage ?: libraryMessage)?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (!hasLibraryPerm) {
                ShreeCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = SurfaceCard
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Scan Device Video Library",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Allow media permission to automatically list and search all MKV, MP4, AVI, MOV, WMV, FLV, WebM, 3GP, MPEG & TS videos on this device — or tap Pick Any File.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    libraryPermLauncher.launch(PermissionManager.requiredVideoLibraryPermissions())
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ConnectPink),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Allow Access")
                            }
                            OutlinedButton(
                                onClick = {
                                    openDocumentLauncher.launch(
                                        arrayOf("video/*", "application/x-matroska", "application/mp2t", "*/*")
                                    )
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Pick Any File")
                            }
                        }
                    }
                }
            }

            if (filteredVideos.isEmpty() && !isScanningLibrary) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        if (searchQuery.isNotBlank() && allVideos.isNotEmpty()) {
                            Text(
                                text = "No videos matching \"$searchQuery\"",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Try another partial filename, extension (e.g. mkv, mp4), or clear the filter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { viewModel.updateVideoSearchQuery("") }) {
                                Text("Clear Search", color = ConnectPink)
                            }
                        } else {
                            Text(
                                text = "No videos listed yet",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Pick any MKV, MP4, AVI, MOV, WMV, FLV, WebM, 3GP, MPEG, or TS file from storage.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ShreePrimaryButton(
                                text = "Browse Video Files",
                                containerColor = ConnectPink,
                                onClick = {
                                    openDocumentLauncher.launch(
                                        arrayOf("video/*", "application/x-matroska", "application/mp2t", "*/*")
                                    )
                                }
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = if (searchQuery.isBlank()) {
                        "${filteredVideos.size} video${if (filteredVideos.size == 1) "" else "s"} available"
                    } else {
                        "${filteredVideos.size} result${if (filteredVideos.size == 1) "" else "s"} for \"$searchQuery\""
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(filteredVideos, key = { it.uri.toString() }) { item ->
                        val bookmark = bookmarksByKey[item.uri.toString()] ?: viewModel.getBookmarkFor(item)
                        VideoLibraryRow(
                            item = item,
                            resumePositionMs = bookmark?.positionMs ?: 0L,
                            isCastingBusy = isStartingCast,
                            onPlayLocally = { onPlayLocally(item) },
                            onCastToTv = {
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
        }
    }
}

@Composable
private fun VideoLibraryRow(
    item: MediaItem,
    resumePositionMs: Long,
    isCastingBusy: Boolean,
    onPlayLocally: () -> Unit,
    onCastToTv: () -> Unit
) {
    val extBadge = item.extension.ifBlank {
        item.mimeType.substringAfter('/')
    }.uppercase()

    ShreeCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlayLocally)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Movie,
                    contentDescription = null,
                    tint = ShreeSecondaryBlue.copy(alpha = 0.7f)
                )
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                ) {
                    Text(
                        text = extBadge.take(5),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                val metaParts = listOfNotNull(
                    if (item.durationMs > 0L) formatDurationMs(item.durationMs) else null,
                    formatFileSize(item.sizeBytes),
                    item.resolutionLabel
                )
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (resumePositionMs > 3_000L) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Resume from ${formatDurationMs(resumePositionMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusGreen,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            var rowMenuExpanded by remember { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    onClick = onPlayLocally,
                    shape = CircleShape,
                    color = SurfaceElevated,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play video",
                            tint = StatusGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { rowMenuExpanded = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Video options",
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = rowMenuExpanded,
                        onDismissRequest = { rowMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Play on phone") },
                            onClick = {
                                rowMenuExpanded = false
                                onPlayLocally()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Stream to TV") },
                            enabled = !isCastingBusy,
                            onClick = {
                                rowMenuExpanded = false
                                onCastToTv()
                            }
                        )
                    }
                }
            }
        }
    }
}
