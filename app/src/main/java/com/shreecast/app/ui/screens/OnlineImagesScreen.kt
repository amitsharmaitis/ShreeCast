package com.shreecast.app.ui.screens

import android.Manifest
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.core.permissions.PermissionManager
import com.shreecast.app.core.speech.VoiceSearchHelper
import com.shreecast.app.core.speech.VoiceSearchState
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.GradOnlineFrom
import com.shreecast.app.ui.theme.IconPurple
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.ui.theme.RemoteRed
import com.shreecast.app.ui.theme.SurfaceElevated
import com.shreecast.app.ui.theme.TextMuted
import com.shreecast.app.viewmodel.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineImageItem(
    val title: String,
    val thumbUrl: String,
    val fullUrl: String,
    val mimeType: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineImagesScreen(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    onCastStarted: () -> Unit,
    onRequireDeviceConnection: () -> Unit
) {
    val context = LocalContext.current
    val isStartingCast by viewModel.isStartingCast.collectAsStateWithLifecycle()
    val connectedDevice by viewModel.connectedDevice.collectAsStateWithLifecycle()
    val homeError by viewModel.homeError.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("nature landscape") }
    var directUrl by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OnlineImageItem>>(emptyList()) }
    val thumbLru = remember {
        object : android.util.LruCache<String, Bitmap>(24) {}
    }

    val voiceHelper = remember(context) { VoiceSearchHelper(context) }
    val voiceState by voiceHelper.state.collectAsStateWithLifecycle()
    DisposableEffect(voiceHelper) { onDispose { voiceHelper.destroy() } }

    fun runSearch(searchTerm: String) {
        val clean = searchTerm.trim()
        if (clean.isEmpty()) return
        scope.launch {
            isSearching = true
            searchError = null
            val fetched = withContext(Dispatchers.IO) {
                fetchWikimediaImages(clean)
            }
            fetched.onSuccess { items ->
                results = items
                if (items.isEmpty()) {
                    searchError = "No images found for \"$clean\"."
                }
            }.onFailure { err ->
                searchError = err.message ?: "Unable to fetch online images."
            }
            isSearching = false
        }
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
                query = spoken
                runSearch(spoken)
            }
        }
    }

    fun startOnlineVoiceSearch() {
        searchError = null
        if (voiceHelper.isInlineRecognitionAvailable()) {
            voiceHelper.startListening { spoken ->
                query = spoken
                runSearch(spoken)
            }
        } else {
            runCatching {
                speechFallbackLauncher.launch(VoiceSearchHelper.createFallbackRecognizerIntent("Speak image search topic"))
            }.onFailure {
                searchError = "Speech recognition service unavailable on this device."
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startOnlineVoiceSearch()
        else searchError = "Microphone permission is required for voice search."
    }

    LaunchedEffect(Unit) {
        runSearch(query)
    }

    fun castOnlineImage(item: OnlineImageItem) {
        if (connectedDevice == null) {
            onRequireDeviceConnection()
            return
        }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                downloadImageBytes(item.fullUrl)
            }
            viewModel.castRemoteUrl(
                remoteUrl = item.fullUrl,
                displayName = item.title.ifBlank { "Online Image" },
                mimeType = item.mimeType,
                mediaType = MediaType.PHOTO,
                relayBytesFallback = bytes,
                onCastStarted = onCastStarted,
                onRequireDeviceConnection = onRequireDeviceConnection
            )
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
                title = { Text("Online Images", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                label = { Text("Search Wikimedia Commons") },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (voiceState is VoiceSearchState.Listening) {
                                    voiceHelper.stopListening()
                                } else if (PermissionManager.hasRecordAudioPermission(context)) {
                                    startOnlineVoiceSearch()
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (voiceState is VoiceSearchState.Listening) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = "Voice search",
                                tint = if (voiceState is VoiceSearchState.Listening) RemoteRed else IconPurple
                            )
                        }
                        IconButton(onClick = { runSearch(query) }) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Mountains", "Space", "Ocean", "Architecture").forEach { topic ->
                    FilterChip(
                        selected = query.equals(topic, ignoreCase = true),
                        onClick = {
                            query = topic
                            runSearch(topic)
                        },
                        label = { Text(topic) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = directUrl,
                    onValueChange = { directUrl = it },
                    singleLine = true,
                    placeholder = { Text("Or paste https://... image URL") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                ShreePrimaryButton(
                    text = "Cast",
                    enabled = directUrl.trim().startsWith("http") && !isStartingCast,
                    containerColor = GradOnlineFrom,
                    onClick = {
                        val trimmed = directUrl.trim()
                        val mime = when {
                            trimmed.contains(".png", ignoreCase = true) -> "image/png"
                            trimmed.contains(".webp", ignoreCase = true) -> "image/webp"
                            else -> "image/jpeg"
                        }
                        castOnlineImage(
                            OnlineImageItem(
                                title = trimmed.substringAfterLast('/').ifBlank { "Web Image" },
                                thumbUrl = trimmed,
                                fullUrl = trimmed,
                                mimeType = mime
                            )
                        )
                    }
                )
            }

            if (isSearching || isStartingCast) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MirrorBlue
                )
            }

            searchError?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(results, key = { it.fullUrl }) { item ->
                    var itemBitmap by remember(item.thumbUrl) {
                        mutableStateOf(thumbLru.get(item.thumbUrl))
                    }
                    if (itemBitmap == null) {
                        LaunchedEffect(item.thumbUrl) {
                            val bmp = withContext(Dispatchers.IO) {
                                decodeBitmapFromUrl(item.thumbUrl, maxDim = 480)
                            }
                            if (bmp != null) {
                                thumbLru.put(item.thumbUrl, bmp)
                                itemBitmap = bmp
                            }
                        }
                    }

                    ShreeCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isStartingCast) {
                                castOnlineImage(item)
                            }
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1.1f)
                                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                    .background(SurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                if (itemBitmap != null) {
                                    Image(
                                        bitmap = itemBitmap!!.asImageBitmap(),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun fetchWikimediaImages(query: String): Result<List<OnlineImageItem>> = runCatching {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val endpoint =
        "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded" +
            "&gsrnamespace=6&gsrlimit=20&prop=imageinfo&iiprop=url|mime|size&iiurlwidth=480&format=json"
    val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 8_000
        setRequestProperty("User-Agent", "ShreeCastAndroid/1.0")
    }
    try {
        val jsonText = conn.inputStream.bufferedReader().use { it.readText() }
        val root = JSONObject(jsonText)
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching emptyList()
        val items = mutableListOf<OnlineImageItem>()
        val keys = pages.keys()
        while (keys.hasNext()) {
            val page = pages.getJSONObject(keys.next())
            val rawTitle = page.optString("title").removePrefix("File:")
            val infoArr = page.optJSONArray("imageinfo") ?: continue
            if (infoArr.length() == 0) continue
            val info = infoArr.getJSONObject(0)
            val mime = info.optString("mime").lowercase()
            if (mime !in setOf("image/jpeg", "image/jpg", "image/png", "image/webp")) continue
            val fullUrl = info.optString("url")
            val thumbUrl = info.optString("thumburl").ifBlank { fullUrl }
            if (fullUrl.isBlank()) continue
            items.add(
                OnlineImageItem(
                    title = rawTitle.substringBeforeLast('.'),
                    thumbUrl = thumbUrl,
                    fullUrl = fullUrl,
                    mimeType = mime
                )
            )
        }
        items
    } finally {
        conn.disconnect()
    }
}

private fun decodeBitmapFromUrl(url: String, maxDim: Int = 480): Bitmap? = runCatching {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 6_000
        readTimeout = 6_000
        setRequestProperty("User-Agent", "ShreeCastAndroid/1.0")
    }
    try {
        val bytes = conn.inputStream.use { it.readBytes() }
        if (bytes.size > 12 * 1024 * 1024) return@runCatching null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } finally {
        conn.disconnect()
    }
}.getOrNull()

private fun downloadImageBytes(url: String): ByteArray? = runCatching {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 10_000
        setRequestProperty("User-Agent", "ShreeCastAndroid/1.0")
    }
    try {
        val bytes = conn.inputStream.use { it.readBytes() }
        if (bytes.size <= 16 * 1024 * 1024) bytes else null
    } finally {
        conn.disconnect()
    }
}.getOrNull()
