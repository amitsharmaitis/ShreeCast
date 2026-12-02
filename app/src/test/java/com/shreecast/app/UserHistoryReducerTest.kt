package com.shreecast.app

import com.shreecast.app.domain.model.CastSessionResult
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.RecentDevice
import com.shreecast.app.domain.model.UserHistoryReducer
import org.junit.Assert.assertEquals
import org.junit.Test

class UserHistoryReducerTest {

    @Test
    fun recordRecentDevice_deduplicatesAndPlacesMostRecentFirst() {
        val first = RecentDevice(
            udn = "uuid:tv-alpha",
            friendlyName = "Test Living TV",
            manufacturer = "VendorA",
            modelName = "ModelA",
            lastConnectedAtMs = 1_000L
        )
        val second = RecentDevice(
            udn = "uuid:tv-beta",
            friendlyName = "Test Study TV",
            manufacturer = "VendorB",
            modelName = "ModelB",
            lastConnectedAtMs = 2_000L
        )
        val reconnectedFirst = first.copy(lastConnectedAtMs = 3_000L)

        var list = emptyList<RecentDevice>()
        list = UserHistoryReducer.recordRecentDevice(list, first)
        list = UserHistoryReducer.recordRecentDevice(list, second)
        list = UserHistoryReducer.recordRecentDevice(list, reconnectedFirst)

        assertEquals(2, list.size)
        assertEquals("uuid:tv-alpha", list[0].udn)
        assertEquals(3_000L, list[0].lastConnectedAtMs)
        assertEquals("uuid:tv-beta", list[1].udn)
    }

    @Test
    fun recordAndUpdateHistory_tracksSessionLifecycle() {
        val entry = CastingHistoryEntry(
            id = "session-1",
            mediaDisplayName = "clip.mp4",
            mediaType = MediaType.VIDEO,
            connectedTvName = "Test Living TV",
            startedAtMs = 5_000L,
            sessionResult = CastSessionResult.ACTIVE
        )

        var history = UserHistoryReducer.recordHistoryEntry(emptyList(), entry)
        assertEquals(1, history.size)
        assertEquals(CastSessionResult.ACTIVE, history[0].sessionResult)

        history = UserHistoryReducer.updateHistoryResult(history, "session-1", CastSessionResult.STOPPED)
        assertEquals(CastSessionResult.STOPPED, history[0].sessionResult)
    }
}
