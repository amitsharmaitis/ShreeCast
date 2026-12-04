package com.shreecast.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.ui.components.ShreeCard
import com.shreecast.app.ui.components.ShreePrimaryButton
import com.shreecast.app.ui.theme.GradWebFrom
import com.shreecast.app.ui.theme.MirrorBlue
import com.shreecast.app.ui.theme.TextMuted
import com.shreecast.app.viewmodel.HomeViewModel
import org.json.JSONArray

data class DetectedWebMedia(
    val url: String,
    val title: String,
    val mimeType: String,
    val mediaType: MediaType
)

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebCastingScreen(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    onCastStarted: () -> Unit,
    onRequireDeviceConnection: () -> Unit
) {
    val context = LocalContext.current
    val isStartingCast by viewModel.isStartingCast.collectAsStateWithLifecycle()
    val homeError by viewModel.homeError.collectAsStateWithLifecycle()

    var addressText by remember { mutableStateOf("https://archive.org/details/movies") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var showMediaSheet by remember { mutableStateOf(false) }
    val detectedMedia = remember { mutableStateListOf<DetectedWebMedia>() }

    fun addDetectedIfSupported(rawUrl: String, hintTitle: String = "") {
        val clean = rawUrl.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return
        if (detectedMedia.any { it.url == clean }) return
        val lower = clean.substringBefore('?').lowercase()
        val (mime, type) = when {
            lower.endsWith(".mp4") || lower.contains(".mp4") -> "video/mp4" to MediaType.VIDEO
            lower.endsWith(".m3u8") -> "application/x-mpegURL" to MediaType.VIDEO
            lower.endsWith(".webm") -> "video/webm" to MediaType.VIDEO
            lower.endsWith(".mkv") -> "video/x-matroska" to MediaType.VIDEO
            lower.endsWith(".mov") -> "video/quicktime" to MediaType.VIDEO
            lower.endsWith(".mp3") -> "audio/mpeg" to MediaType.AUDIO
            lower.endsWith(".aac") -> "audio/aac" to MediaType.AUDIO
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg" to MediaType.PHOTO
            lower.endsWith(".png") -> "image/png" to MediaType.PHOTO
            lower.endsWith(".webp") -> "image/webp" to MediaType.PHOTO
            else -> return
        }
        val title = hintTitle.ifBlank { clean.substringAfterLast('/').substringBefore('?').ifBlank { "Web Media" } }
        detectedMedia.add(0, DetectedWebMedia(clean, title, mime, type))
    }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    pageProgress = newProgress
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (!url.isNullOrBlank()) addressText = url
                }

                override fun onLoadResource(view: WebView?, url: String?) {
                    super.onLoadResource(view, url)
                    if (!url.isNullOrBlank()) {
                        addDetectedIfSupported(url)
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString().orEmpty()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        return false
                    }
                    return true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val script = """
                        (function() {
                          var found = [];
                          document.querySelectorAll('video, video source, audio, audio source').forEach(function(el) {
                            var s = el.currentSrc || el.src;
                            if (s && s.indexOf('http') === 0) found.push(s);
                          });
                          return JSON.stringify(found);
                        })();
                    """.trimIndent()
                    view?.evaluateJavascript(script) { raw ->
                        runCatching {
                            val unquoted = JSONArray(raw?.let {
                                if (it.startsWith("\"") && it.endsWith("\"")) {
                                    it.substring(1, it.length - 1).replace("\\\"", "\"")
                                } else it
                            } ?: "[]")
                            for (i in 0 until unquoted.length()) {
                                addDetectedIfSupported(unquoted.getString(i))
                            }
                        }
                    }
                }
            }
            loadUrl(addressText)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView.destroy()
        }
    }

    fun navigateToInput() {
        val raw = addressText.trim()
        if (raw.isEmpty()) return
        val target = when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.contains(".") && !raw.contains(" ") -> "https://$raw"
            else -> "https://duckduckgo.com/?q=${raw.replace(" ", "+")}"
        }
        detectedMedia.clear()
        webView.loadUrl(target)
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
                title = { Text("Web Casting", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { if (webView.canGoBack()) webView.goBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Web Back")
                    }
                    IconButton(onClick = { if (webView.canGoForward()) webView.goForward() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Web Forward")
                    }
                    IconButton(onClick = { webView.reload() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reload")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            homeError?.let { err ->
                ShreeCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = addressText,
                    onValueChange = { addressText = it },
                    singleLine = true,
                    placeholder = { Text("Enter URL or search") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navigateToInput() }),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                ShreePrimaryButton(
                    text = "Go",
                    containerColor = MirrorBlue,
                    onClick = { navigateToInput() }
                )
            }

            if (pageProgress in 1..99 || isStartingCast) {
                LinearProgressIndicator(
                    progress = { if (isStartingCast) 0.5f else pageProgress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = GradWebFrom
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize()
                )
            }

            ShreePrimaryButton(
                text = if (detectedMedia.isEmpty()) {
                    "Play a video on page to detect stream"
                } else {
                    "Detected Media (${detectedMedia.size}) — Tap to Cast"
                },
                enabled = detectedMedia.isNotEmpty() && !isStartingCast,
                containerColor = if (detectedMedia.isNotEmpty()) GradWebFrom else MirrorBlue,
                onClick = { showMediaSheet = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
        }
    }

    if (showMediaSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMediaSheet = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text("Detected Streams (${detectedMedia.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.height(320.dp)
                ) {
                    items(detectedMedia, key = { it.url }) { item ->
                        ShreeCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (item.mediaType == MediaType.PHOTO) Icons.Default.Photo else Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = GradWebFrom,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.mimeType} · ${item.url}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                IconButton(
                                    onClick = {
                                        showMediaSheet = false
                                        viewModel.castRemoteUrl(
                                            remoteUrl = item.url,
                                            displayName = item.title,
                                            mimeType = item.mimeType,
                                            mediaType = item.mediaType,
                                            onCastStarted = onCastStarted,
                                            onRequireDeviceConnection = onRequireDeviceConnection
                                        )
                                    }
                                ) {
                                    Icon(Icons.Default.Cast, contentDescription = "Cast to TV", tint = MirrorBlue)
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
