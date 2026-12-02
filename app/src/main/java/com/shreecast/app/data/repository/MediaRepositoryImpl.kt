package com.shreecast.app.data.repository

import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.core.common.AppResult
import com.shreecast.app.domain.model.CastDevice
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.repository.MediaRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object MediaValidator {
    val SUPPORTED_VIDEO_MIMES = setOf(
        "video/mp4",
        "video/x-matroska",
        "video/quicktime",
        "video/x-msvideo",
        "video/webm"
    )

    val SUPPORTED_PHOTO_MIMES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp"
    )

    val SUPPORTED_AUDIO_MIMES = setOf(
        "audio/mpeg",
        "audio/mp4",
        "audio/aac",
        "audio/wav",
        "audio/flac"
    )

    fun inferMediaType(mimeType: String): MediaType? {
        val normalized = mimeType.lowercase()
        return when {
            normalized.startsWith("video/") -> MediaType.VIDEO
            normalized.startsWith("image/") -> MediaType.PHOTO
            normalized.startsWith("audio/") -> MediaType.AUDIO
            else -> null
        }
    }

    fun isSupportedMime(mimeType: String): Boolean {
        val normalized = mimeType.lowercase()
        return normalized in SUPPORTED_VIDEO_MIMES ||
            normalized in SUPPORTED_PHOTO_MIMES ||
            normalized in SUPPORTED_AUDIO_MIMES
    }
}

class MediaRepositoryImpl(
    private val contentResolver: ContentResolver
) : MediaRepository {

    override suspend fun resolveMediaFromUri(uri: Uri): AppResult<MediaItem> = withContext(Dispatchers.IO) {
        try {
            val rawMime = contentResolver.getType(uri)
            var displayName = "Local Media"
            var sizeBytes = 0L

            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }

            if (sizeBytes <= 0L) {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0L) sizeBytes = afd.length
                }
            }

            if (sizeBytes <= 0L) {
                return@withContext AppResult.Error(
                    message = "The selected file appears empty or unavailable.",
                    errorCode = "EMPTY_OR_UNAVAILABLE"
                )
            }

            val extension = displayName.substringAfterLast('.', "").lowercase()
            val resolvedMime = rawMime
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                ?: return@withContext AppResult.Error("Unable to determine media file type.", errorCode = "UNKNOWN_MIME")

            if (!MediaValidator.isSupportedMime(resolvedMime)) {
                return@withContext AppResult.Error(
                    message = "Unsupported media format ($resolvedMime).",
                    errorCode = "UNSUPPORTED_MIME"
                )
            }

            val mediaType = MediaValidator.inferMediaType(resolvedMime)
                ?: return@withContext AppResult.Error("Unsupported media category.", errorCode = "UNSUPPORTED_MIME")

            var durationMs = 0L
            var width: Int? = null
            var height: Int? = null

            if (mediaType == MediaType.VIDEO || mediaType == MediaType.AUDIO) {
                val retriever = MediaMetadataRetriever()
                try {
                    contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        retriever.setDataSource(afd.fileDescriptor)
                        durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                        width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                            ?.toIntOrNull()
                        height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                            ?.toIntOrNull()
                    }
                } catch (e: Exception) {
                    AppLogger.w("MediaRepository", "Metadata extraction partial failure", e)
                } finally {
                    runCatching { retriever.release() }
                }
            }

            AppResult.Success(
                MediaItem(
                    id = UUID.randomUUID().toString(),
                    uri = uri,
                    displayName = displayName,
                    mimeType = resolvedMime,
                    sizeBytes = sizeBytes,
                    mediaType = mediaType,
                    durationMs = durationMs,
                    width = width,
                    height = height,
                    extension = extension
                )
            )
        } catch (e: SecurityException) {
            AppLogger.w("MediaRepository", "URI permission expired or denied", e)
            AppResult.Error("Permission to read this media file has expired. Please pick it again.", e, "URI_PERMISSION_DENIED")
        } catch (e: Exception) {
            AppLogger.e("MediaRepository", "Failed resolving selected URI", e)
            AppResult.Error("Could not read the selected media file.", e, "MEDIA_READ_ERROR")
        }
    }

    override suspend fun resolveMultipleMedia(uris: List<Uri>): List<AppResult<MediaItem>> {
        return uris.map { resolveMediaFromUri(it) }
    }

    override fun validateCompatibility(media: MediaItem, device: CastDevice): AppResult<MediaItem> {
        if (!device.capabilities.isDlnaCompatible) {
            return AppResult.Error(
                message = "${device.friendlyName} does not support DLNA media casting.",
                errorCode = "UNSUPPORTED_TV"
            )
        }
        if (device.capabilities.supportedMimeTypes.isNotEmpty() &&
            media.mimeType.lowercase() !in device.capabilities.supportedMimeTypes
        ) {
            return AppResult.Error(
                message = "${device.friendlyName} reported no support for ${media.mimeType}.",
                errorCode = "UNSUPPORTED_MEDIA"
            )
        }
        return AppResult.Success(media)
    }
}
