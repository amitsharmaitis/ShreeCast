package com.shreecast.app.data.repository

import android.content.ContentResolver
import android.content.ContentUris
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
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
import java.util.Locale
import java.util.UUID

object MediaValidator {

    val SUPPORTED_VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "m4v", "avi", "mov", "wmv", "asf",
        "flv", "webm", "3gp", "3g2", "mpeg", "mpg", "mpe", "ts", "m2ts", "mts"
    )

    val SUPPORTED_VIDEO_MIMES = setOf(
        "video/mp4",
        "video/x-m4v",
        "video/m4v",
        "video/x-matroska",
        "video/matroska",
        "video/mkv",
        "application/x-matroska",
        "video/quicktime",
        "video/x-quicktime",
        "video/x-msvideo",
        "video/avi",
        "video/msvideo",
        "video/vnd.avi",
        "video/x-ms-wmv",
        "video/wmv",
        "video/x-ms-asf",
        "video/x-flv",
        "video/flv",
        "video/x-flash-video",
        "video/webm",
        "video/3gpp",
        "video/3gpp2",
        "video/mpeg",
        "video/mp2p",
        "video/x-mpeg",
        "video/mpeg2",
        "video/mp2t",
        "video/vnd.dlna.mpeg-tts",
        "video/ts",
        "application/mp2t"
    )

    val SUPPORTED_PHOTO_MIMES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp"
    )

    val SUPPORTED_AUDIO_MIMES = setOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/mp4",
        "audio/aac",
        "audio/wav",
        "audio/x-wav",
        "audio/flac",
        "audio/ogg",
        "audio/x-matroska"
    )

    fun canonicalMimeFromExtension(extension: String): String? {
        return when (extension.lowercase(Locale.US).trimStart('.')) {
            "mkv" -> "video/x-matroska"
            "mp4", "m4v" -> "video/mp4"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "wmv", "asf" -> "video/x-ms-wmv"
            "flv" -> "video/x-flv"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "3g2" -> "video/3gpp2"
            "mpeg", "mpg", "mpe" -> "video/mpeg"
            "ts", "m2ts", "mts" -> "video/mp2t"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            else -> null
        }
    }

    fun normalizeMimeType(rawMime: String?, extension: String): String? {
        val ext = extension.lowercase(Locale.US).trimStart('.')
        val extCanonical = canonicalMimeFromExtension(ext)
        val cleanRaw = rawMime?.lowercase(Locale.US)?.substringBefore(';')?.trim()

        if (cleanRaw.isNullOrBlank() ||
            cleanRaw == "application/octet-stream" ||
            cleanRaw == "*/*" ||
            cleanRaw == "video/*"
        ) {
            return extCanonical
        }

        if (cleanRaw == "video/mkv" || cleanRaw == "video/matroska" || cleanRaw == "application/x-matroska") {
            return "video/x-matroska"
        }
        if (cleanRaw == "video/avi" || cleanRaw == "video/msvideo" || cleanRaw == "video/vnd.avi") {
            return "video/x-msvideo"
        }
        if (cleanRaw == "video/wmv") {
            return "video/x-ms-wmv"
        }
        if (cleanRaw == "video/flv" || cleanRaw == "video/x-flash-video") {
            return "video/x-flv"
        }
        if (cleanRaw == "video/ts" || cleanRaw == "application/mp2t") {
            return "video/mp2t"
        }

        if (isSupportedMime(cleanRaw)) return cleanRaw
        return extCanonical
    }

    fun inferMediaType(mimeType: String, extension: String = ""): MediaType? {
        val normalized = mimeType.lowercase(Locale.US)
        val ext = extension.lowercase(Locale.US).trimStart('.')
        return when {
            normalized.startsWith("video/") -> MediaType.VIDEO
            normalized == "application/x-matroska" || normalized == "application/mp2t" -> MediaType.VIDEO
            ext in SUPPORTED_VIDEO_EXTENSIONS -> MediaType.VIDEO
            normalized.startsWith("image/") -> MediaType.PHOTO
            normalized.startsWith("audio/") -> MediaType.AUDIO
            else -> null
        }
    }

    fun isSupportedMime(mimeType: String, extension: String = ""): Boolean {
        val normalized = mimeType.lowercase(Locale.US).substringBefore(';').trim()
        val ext = extension.lowercase(Locale.US).trimStart('.')
        return normalized in SUPPORTED_VIDEO_MIMES ||
            normalized in SUPPORTED_PHOTO_MIMES ||
            normalized in SUPPORTED_AUDIO_MIMES ||
            ext in SUPPORTED_VIDEO_EXTENSIONS
    }

    fun mimeAliases(mimeType: String): Set<String> {
        return when (val m = mimeType.lowercase(Locale.US)) {
            "video/x-matroska", "video/mkv", "video/matroska", "application/x-matroska" ->
                setOf("video/x-matroska", "video/mkv", "video/matroska", "application/x-matroska")
            "video/x-msvideo", "video/avi", "video/msvideo", "video/vnd.avi" ->
                setOf("video/x-msvideo", "video/avi", "video/msvideo", "video/vnd.avi")
            "video/mp2t", "video/vnd.dlna.mpeg-tts", "video/ts", "application/mp2t" ->
                setOf("video/mp2t", "video/vnd.dlna.mpeg-tts", "video/ts")
            "video/mpeg", "video/mp2p", "video/x-mpeg", "video/mpeg2" ->
                setOf("video/mpeg", "video/mp2p", "video/x-mpeg", "video/mpeg2")
            "video/x-ms-wmv", "video/wmv", "video/x-ms-asf" ->
                setOf("video/x-ms-wmv", "video/wmv", "video/x-ms-asf")
            else -> setOf(m)
        }
    }
}

object MediaSearchMatcher {
    private val TOKEN_DELIMITERS = Regex("[\\s_\\-.]+")

    fun search(items: List<MediaItem>, rawQuery: String): List<MediaItem> {
        val clean = rawQuery.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return items

        val queryTokens = clean.split(TOKEN_DELIMITERS).filter { it.isNotBlank() }
        if (queryTokens.isEmpty()) return items

        return items.filter { item ->
            val searchableName = item.displayName.lowercase(Locale.US)
            val searchableExt = item.extension.lowercase(Locale.US)
            val searchableMime = item.mimeType.lowercase(Locale.US)
            val normalizedHaystack = "$searchableName $searchableExt $searchableMime"
                .replace('_', ' ')
                .replace('-', ' ')
                .replace('.', ' ')

            searchableName.contains(clean) ||
                searchableExt == clean.trimStart('.') ||
                queryTokens.all { token ->
                    searchableName.contains(token) ||
                        normalizedHaystack.contains(token)
                }
        }
    }
}

class MediaRepositoryImpl(
    private val contentResolver: ContentResolver
) : MediaRepository {

    override suspend fun resolveMediaFromUri(uri: Uri): AppResult<MediaItem> = withContext(Dispatchers.IO) {
        try {
            val rawMime = contentResolver.getType(uri)
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Local Media"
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

            val extension = displayName.substringAfterLast('.', "").lowercase(Locale.US)
            val resolvedMime = MediaValidator.normalizeMimeType(rawMime, extension)
                ?: rawMime?.lowercase(Locale.US)
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.lowercase(Locale.US)
                ?: return@withContext AppResult.Error("Unable to determine media file type.", errorCode = "UNKNOWN_MIME")

            if (!MediaValidator.isSupportedMime(resolvedMime, extension)) {
                return@withContext AppResult.Error(
                    message = "Unsupported media format ($resolvedMime / .$extension).",
                    errorCode = "UNSUPPORTED_MIME"
                )
            }

            val mediaType = MediaValidator.inferMediaType(resolvedMime, extension)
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
                    AppLogger.w("MediaRepository", "Metadata extraction partial failure for $displayName", e)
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

    override suspend fun queryDeviceVideos(): AppResult<List<MediaItem>> = withContext(Dispatchers.IO) {
        try {
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT
            )
            val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            val items = mutableListOf<MediaItem>()

            contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: continue
                    val rawMime = cursor.getString(mimeCol)
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue

                    val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                    val normalizedMime = MediaValidator.normalizeMimeType(rawMime, ext)
                        ?: rawMime?.lowercase(Locale.US)
                        ?: continue
                    if (!MediaValidator.isSupportedMime(normalizedMime, ext)) continue

                    val uri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val durationMs = if (durationCol >= 0) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L
                    val width = if (widthCol >= 0 && !cursor.isNull(widthCol)) cursor.getInt(widthCol).takeIf { it > 0 } else null
                    val height = if (heightCol >= 0 && !cursor.isNull(heightCol)) cursor.getInt(heightCol).takeIf { it > 0 } else null

                    items.add(
                        MediaItem(
                            id = "ms_video_$id",
                            uri = uri,
                            displayName = displayName,
                            mimeType = normalizedMime,
                            sizeBytes = size,
                            mediaType = MediaType.VIDEO,
                            durationMs = durationMs,
                            width = width,
                            height = height,
                            extension = ext
                        )
                    )
                }
            }

            AppResult.Success(items)
        } catch (e: SecurityException) {
            AppLogger.w("MediaRepository", "Video library permission not granted", e)
            AppResult.Error("Allow media permission to list and search your device videos.", e, "MEDIA_PERMISSION_DENIED")
        } catch (e: Exception) {
            AppLogger.e("MediaRepository", "Failed querying MediaStore videos", e)
            AppResult.Error("Unable to scan local videos.", e, "MEDIA_SCAN_FAILED")
        }
    }

    override fun validateCompatibility(media: MediaItem, device: CastDevice): AppResult<MediaItem> {
        if (!device.capabilities.isDlnaCompatible) {
            return AppResult.Error(
                message = "${device.friendlyName} does not support DLNA media casting.",
                errorCode = "UNSUPPORTED_TV"
            )
        }
        // For VIDEO, allow CastManager to try native streaming first and automatically invoke
        // Media3 H.264/AAC MP4 transcode fallback if the TV rejects MKV/AVI/WMV/FLV/TS/etc.
        if (media.mediaType != MediaType.VIDEO && device.capabilities.supportedMimeTypes.isNotEmpty()) {
            val aliases = MediaValidator.mimeAliases(media.mimeType)
            if (aliases.none { it in device.capabilities.supportedMimeTypes }) {
                return AppResult.Error(
                    message = "${device.friendlyName} reported no support for ${media.mimeType}.",
                    errorCode = "UNSUPPORTED_MEDIA"
                )
            }
        }
        return AppResult.Success(media)
    }
}
