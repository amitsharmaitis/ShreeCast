package com.shreecast.app.casting

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

sealed interface TranscodeState {
    data object Idle : TranscodeState
    data class Converting(
        val fileName: String,
        val progressPercent: Int
    ) : TranscodeState
}

/**
 * Fallback video transcoder using Jetpack Media3 Transformer.
 * Converts incompatible container/codec streams (e.g., MKV, AVI, MOV, WMV, FLV, WebM, 3GP, MPEG, TS)
 * into hardware-friendly H.264 / AAC MP4 when a DLNA TV rejects the original stream.
 */
@OptIn(UnstableApi::class)
class VideoTranscoder(private val context: Context) {

    private val _state = MutableStateFlow<TranscodeState>(TranscodeState.Idle)
    val state: StateFlow<TranscodeState> = _state.asStateFlow()

    @Volatile
    private var activeTransformer: Transformer? = null

    fun cleanupCache() {
        runCatching {
            val dir = File(context.cacheDir, "transcode")
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    fun cancelActive() {
        val t = activeTransformer
        if (t != null) {
            Handler(Looper.getMainLooper()).post {
                runCatching { t.cancel() }
            }
            activeTransformer = null
        }
        _state.value = TranscodeState.Idle
    }

    suspend fun transcodeToCompatibleMp4(
        sourceUri: Uri,
        displayName: String
    ): AppResult<File> = withContext(Dispatchers.Main) {
        val outDir = File(context.cacheDir, "transcode").apply { mkdirs() }
        outDir.listFiles()?.forEach { it.delete() }
        val outputFile = File(outDir, "shreecast_compat_${System.currentTimeMillis()}.mp4")

        val deferred = CompletableDeferred<AppResult<File>>()
        val mainHandler = Handler(Looper.getMainLooper())
        val progressHolder = ProgressHolder()

        _state.value = TranscodeState.Converting(fileName = displayName, progressPercent = 0)

        var transformerRef: Transformer? = null
        val progressRunnable = object : Runnable {
            override fun run() {
                val t = transformerRef ?: return
                if (deferred.isCompleted) return
                val progressState = runCatching { t.getProgress(progressHolder) }
                    .getOrDefault(Transformer.PROGRESS_STATE_UNAVAILABLE)
                if (progressState == Transformer.PROGRESS_STATE_AVAILABLE) {
                    _state.value = TranscodeState.Converting(
                        fileName = displayName,
                        progressPercent = progressHolder.progress.coerceIn(0, 99)
                    )
                }
                mainHandler.postDelayed(this, 350L)
            }
        }

        try {
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        mainHandler.removeCallbacks(progressRunnable)
                        activeTransformer = null
                        _state.value = TranscodeState.Idle
                        if (outputFile.exists() && outputFile.length() > 0L) {
                            deferred.complete(AppResult.Success(outputFile))
                        } else {
                            deferred.complete(
                                AppResult.Error(
                                    message = "Fallback conversion produced an empty file.",
                                    errorCode = "TRANSCODE_EMPTY"
                                )
                            )
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        mainHandler.removeCallbacks(progressRunnable)
                        activeTransformer = null
                        _state.value = TranscodeState.Idle
                        runCatching { outputFile.delete() }
                        AppLogger.w("VideoTranscoder", "Fallback transcode failed for $displayName", exportException)
                        deferred.complete(
                            AppResult.Error(
                                message = "This device lacks a decoder for ${displayName}'s video/audio codec (${exportException.errorCodeName}). Try playing locally in ExoPlayer.",
                                throwable = exportException,
                                errorCode = "TRANSCODE_FAILED"
                            )
                        )
                    }
                })
                .build()

            transformerRef = transformer
            activeTransformer = transformer

            val mediaItem = MediaItem.fromUri(sourceUri)
            val editedMediaItem = EditedMediaItem.Builder(mediaItem).build()
            val sequence = EditedMediaItemSequence(listOf(editedMediaItem))
            val composition = Composition.Builder(sequence).build()

            transformer.start(composition, outputFile.absolutePath)
            mainHandler.postDelayed(progressRunnable, 350L)

            deferred.invokeOnCompletion { cause ->
                if (cause != null) {
                    mainHandler.removeCallbacks(progressRunnable)
                    mainHandler.post { runCatching { transformer.cancel() } }
                    activeTransformer = null
                    _state.value = TranscodeState.Idle
                    runCatching { outputFile.delete() }
                }
            }

            deferred.await()
        } catch (e: Exception) {
            mainHandler.removeCallbacks(progressRunnable)
            activeTransformer = null
            _state.value = TranscodeState.Idle
            runCatching { outputFile.delete() }
            AppLogger.e("VideoTranscoder", "Unable to start Media3 Transformer", e)
            AppResult.Error(
                message = "Fallback converter could not open this video format.",
                throwable = e,
                errorCode = "TRANSCODE_INIT_FAILED"
            )
        }
    }
}
