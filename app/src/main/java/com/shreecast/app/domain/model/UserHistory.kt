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

/**
 * Pure list management helpers for user-generated Recent Devices & Casting History.
 * Keeps deduplication and bounded retention deterministic and unit-testable.
 */
object UserHistoryReducer {
    const val MAX_RECENT_DEVICES = 10
    const val MAX_HISTORY_ENTRIES = 30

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
}
