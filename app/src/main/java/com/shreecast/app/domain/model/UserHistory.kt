package com.shreecast.app.domain.model

data class RecentDevice(
    val udn: String,
    val friendlyName: String,
    val manufacturer: String?,
    val modelName: String?,
    val lastConnectedAtMs: Long
)

enum class CastSessionResult {
    ACTIVE,
    COMPLETED,
    STOPPED,
    INTERRUPTED,
    FAILED
}

data class CastingHistoryEntry(
    val id: String,
    val mediaDisplayName: String,
    val mediaType: MediaType,
    val connectedTvName: String,
    val startedAtMs: Long,
    val sessionResult: CastSessionResult
)

data class PlaybackBookmark(
    val mediaKey: String,
    val uriString: String,
    val displayName: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long
)

/**
 * Pure list management helpers for user-generated Recent Devices, Casting History,
 * and Video Resume Bookmarks.
 */
object UserHistoryReducer {
    const val MAX_RECENT_DEVICES = 10
    const val MAX_HISTORY_ENTRIES = 30
    const val MAX_BOOKMARKS = 60

    fun buildBookmarkKey(uriString: String, displayName: String, sizeBytes: Long): String {
        val cleanName = displayName.trim().lowercase()
        return if (sizeBytes > 0L && cleanName.isNotEmpty()) {
            "$cleanName|$sizeBytes"
        } else {
            uriString
        }
    }

    fun recordRecentDevice(
        existing: List<RecentDevice>,
        incoming: RecentDevice
    ): List<RecentDevice> {
        val filtered = existing.filterNot { it.udn == incoming.udn }
        return (listOf(incoming) + filtered).take(MAX_RECENT_DEVICES)
    }

    fun recordHistoryEntry(
        existing: List<CastingHistoryEntry>,
        incoming: CastingHistoryEntry
    ): List<CastingHistoryEntry> {
        val filtered = existing.filterNot { it.id == incoming.id }
        return (listOf(incoming) + filtered).take(MAX_HISTORY_ENTRIES)
    }

    fun updateHistoryResult(
        existing: List<CastingHistoryEntry>,
        sessionId: String,
        result: CastSessionResult
    ): List<CastingHistoryEntry> {
        return existing.map { entry ->
            if (entry.id == sessionId) entry.copy(sessionResult = result) else entry
        }
    }

    fun recordBookmark(
        existing: List<PlaybackBookmark>,
        incoming: PlaybackBookmark
    ): List<PlaybackBookmark> {
        val filtered = existing.filterNot {
            it.mediaKey == incoming.mediaKey || it.uriString == incoming.uriString
        }
        return (listOf(incoming) + filtered).take(MAX_BOOKMARKS)
    }

    fun removeBookmark(
        existing: List<PlaybackBookmark>,
        mediaKey: String,
        uriString: String
    ): List<PlaybackBookmark> {
        return existing.filterNot { it.mediaKey == mediaKey || it.uriString == uriString }
    }
}
