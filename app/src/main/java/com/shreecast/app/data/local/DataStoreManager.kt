package com.shreecast.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shreecast.app.domain.model.CastSessionResult
import com.shreecast.app.domain.model.CastingHistoryEntry
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.PlaybackBookmark
import com.shreecast.app.domain.model.RecentDevice
import com.shreecast.app.domain.model.UserHistoryReducer
import com.shreecast.app.domain.repository.SavedDeviceSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "shreecast_prefs")

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val autoReconnectSavedTv: Boolean = true,
    val discoveryTimeoutSeconds: Int = 10,
    val slideshowIntervalSeconds: Int = 5,
    val ongoingRemoteNotificationEnabled: Boolean = false
)

internal object UserHistoryJsonCodec {
    fun encodeRecentDevices(devices: List<RecentDevice>): String {
        val arr = JSONArray()
        for (d in devices) {
            arr.put(
                JSONObject().apply {
                    put("udn", d.udn)
                    put("friendlyName", d.friendlyName)
                    put("manufacturer", d.manufacturer ?: JSONObject.NULL)
                    put("modelName", d.modelName ?: JSONObject.NULL)
                    put("lastConnectedAtMs", d.lastConnectedAtMs)
                }
            )
        }
        return arr.toString()
    }

    fun decodeRecentDevices(raw: String?): List<RecentDevice> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val udn = obj.optString("udn")
                    val name = obj.optString("friendlyName")
                    if (udn.isNotBlank() && name.isNotBlank()) {
                        add(
                            RecentDevice(
                                udn = udn,
                                friendlyName = name,
                                manufacturer = obj.optString("manufacturer").takeIf { it.isNotBlank() && it != "null" },
                                modelName = obj.optString("modelName").takeIf { it.isNotBlank() && it != "null" },
                                lastConnectedAtMs = obj.optLong("lastConnectedAtMs", 0L)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeCastingHistory(entries: List<CastingHistoryEntry>): String {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("mediaDisplayName", e.mediaDisplayName)
                    put("mediaType", e.mediaType.name)
                    put("connectedTvName", e.connectedTvName)
                    put("startedAtMs", e.startedAtMs)
                    put("sessionResult", e.sessionResult.name)
                }
            )
        }
        return arr.toString()
    }

    fun decodeCastingHistory(raw: String?): List<CastingHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val mediaName = obj.optString("mediaDisplayName")
                    val tvName = obj.optString("connectedTvName")
                    val mediaType = runCatching { MediaType.valueOf(obj.optString("mediaType")) }.getOrNull()
                    val result = runCatching { CastSessionResult.valueOf(obj.optString("sessionResult")) }.getOrNull()
                    if (id.isNotBlank() && mediaName.isNotBlank() && tvName.isNotBlank() && mediaType != null && result != null) {
                        add(
                            CastingHistoryEntry(
                                id = id,
                                mediaDisplayName = mediaName,
                                mediaType = mediaType,
                                connectedTvName = tvName,
                                startedAtMs = obj.optLong("startedAtMs", 0L),
                                sessionResult = result
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodePlaybackBookmarks(entries: List<PlaybackBookmark>): String {
        val arr = JSONArray()
        for (b in entries) {
            arr.put(
                JSONObject().apply {
                    put("mediaKey", b.mediaKey)
                    put("uriString", b.uriString)
                    put("displayName", b.displayName)
                    put("positionMs", b.positionMs)
                    put("durationMs", b.durationMs)
                    put("updatedAtMs", b.updatedAtMs)
                }
            )
        }
        return arr.toString()
    }

    fun decodePlaybackBookmarks(raw: String?): List<PlaybackBookmark> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val mediaKey = obj.optString("mediaKey")
                    val uriString = obj.optString("uriString")
                    val displayName = obj.optString("displayName")
                    val pos = obj.optLong("positionMs", 0L)
                    if (mediaKey.isNotBlank() && uriString.isNotBlank() && pos > 0L) {
                        add(
                            PlaybackBookmark(
                                mediaKey = mediaKey,
                                uriString = uriString,
                                displayName = displayName,
                                positionMs = pos,
                                durationMs = obj.optLong("durationMs", 0L),
                                updatedAtMs = obj.optLong("updatedAtMs", 0L)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}

class DataStoreManager(private val context: Context) {

    private object Keys {
        val LAST_TV_UDN = stringPreferencesKey("last_tv_udn")
        val LAST_TV_NAME = stringPreferencesKey("last_tv_name")
        val LAST_TV_TIMESTAMP = longPreferencesKey("last_tv_timestamp")

        val RECENT_DEVICES_JSON = stringPreferencesKey("recent_devices_json")
        val CASTING_HISTORY_JSON = stringPreferencesKey("casting_history_json")
        val PLAYBACK_BOOKMARKS_JSON = stringPreferencesKey("playback_bookmarks_json")

        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect_saved_tv")
        val DISCOVERY_TIMEOUT_SEC = intPreferencesKey("discovery_timeout_sec")
        val SLIDESHOW_INTERVAL_SEC = intPreferencesKey("slideshow_interval_sec")
        val ONGOING_REMOTE_NOTIFICATION = booleanPreferencesKey("ongoing_remote_notification")
    }

    val savedDeviceFlow: Flow<SavedDeviceSummary?> = context.dataStore.data.map { prefs ->
        val udn = prefs[Keys.LAST_TV_UDN]
        val name = prefs[Keys.LAST_TV_NAME]
        val ts = prefs[Keys.LAST_TV_TIMESTAMP]
        if (!udn.isNullOrBlank() && !name.isNullOrBlank() && ts != null) {
            SavedDeviceSummary(udn = udn, friendlyName = name, lastConnectedAtMs = ts)
        } else {
            null
        }
    }

    val recentDevicesFlow: Flow<List<RecentDevice>> = context.dataStore.data.map { prefs ->
        UserHistoryJsonCodec.decodeRecentDevices(prefs[Keys.RECENT_DEVICES_JSON])
    }

    val castingHistoryFlow: Flow<List<CastingHistoryEntry>> = context.dataStore.data.map { prefs ->
        UserHistoryJsonCodec.decodeCastingHistory(prefs[Keys.CASTING_HISTORY_JSON])
    }

    val playbackBookmarksFlow: Flow<List<PlaybackBookmark>> = context.dataStore.data.map { prefs ->
        UserHistoryJsonCodec.decodePlaybackBookmarks(prefs[Keys.PLAYBACK_BOOKMARKS_JSON])
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.DARK
        AppSettings(
            themeMode = theme,
            autoReconnectSavedTv = prefs[Keys.AUTO_RECONNECT] ?: true,
            discoveryTimeoutSeconds = (prefs[Keys.DISCOVERY_TIMEOUT_SEC] ?: 10).coerceIn(5, 30),
            slideshowIntervalSeconds = (prefs[Keys.SLIDESHOW_INTERVAL_SEC] ?: 5).coerceIn(3, 30),
            ongoingRemoteNotificationEnabled = prefs[Keys.ONGOING_REMOTE_NOTIFICATION] ?: false
        )
    }

    suspend fun saveConnectedDevice(
        udn: String,
        friendlyName: String,
        manufacturer: String?,
        modelName: String?
    ) {
        val now = System.currentTimeMillis()
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_TV_UDN] = udn
            prefs[Keys.LAST_TV_NAME] = friendlyName
            prefs[Keys.LAST_TV_TIMESTAMP] = now

            val existing = UserHistoryJsonCodec.decodeRecentDevices(prefs[Keys.RECENT_DEVICES_JSON])
            val updated = UserHistoryReducer.recordRecentDevice(
                existing = existing,
                incoming = RecentDevice(
                    udn = udn,
                    friendlyName = friendlyName,
                    manufacturer = manufacturer,
                    modelName = modelName,
                    lastConnectedAtMs = now
                )
            )
            prefs[Keys.RECENT_DEVICES_JSON] = UserHistoryJsonCodec.encodeRecentDevices(updated)
        }
    }

    suspend fun clearLastConnectedDevice() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.LAST_TV_UDN)
            prefs.remove(Keys.LAST_TV_NAME)
            prefs.remove(Keys.LAST_TV_TIMESTAMP)
        }
    }

    suspend fun recordCastingSession(entry: CastingHistoryEntry) {
        context.dataStore.edit { prefs ->
            val existing = UserHistoryJsonCodec.decodeCastingHistory(prefs[Keys.CASTING_HISTORY_JSON])
            val updated = UserHistoryReducer.recordHistoryEntry(existing, entry)
            prefs[Keys.CASTING_HISTORY_JSON] = UserHistoryJsonCodec.encodeCastingHistory(updated)
        }
    }

    suspend fun updateCastingSessionResult(sessionId: String, result: CastSessionResult) {
        context.dataStore.edit { prefs ->
            val existing = UserHistoryJsonCodec.decodeCastingHistory(prefs[Keys.CASTING_HISTORY_JSON])
            val updated = UserHistoryReducer.updateHistoryResult(existing, sessionId, result)
            prefs[Keys.CASTING_HISTORY_JSON] = UserHistoryJsonCodec.encodeCastingHistory(updated)
        }
    }

    suspend fun savePlaybackPosition(
        uriString: String,
        displayName: String,
        sizeBytes: Long,
        positionMs: Long,
        durationMs: Long
    ) {
        val mediaKey = UserHistoryReducer.buildBookmarkKey(uriString, displayName, sizeBytes)
        val nearEnd = durationMs > 10_000L && positionMs >= (durationMs - 4_000L)
        context.dataStore.edit { prefs ->
            val existing = UserHistoryJsonCodec.decodePlaybackBookmarks(prefs[Keys.PLAYBACK_BOOKMARKS_JSON])
            val updated = if (positionMs < 3_000L || nearEnd) {
                UserHistoryReducer.removeBookmark(existing, mediaKey, uriString)
            } else {
                UserHistoryReducer.recordBookmark(
                    existing = existing,
                    incoming = PlaybackBookmark(
                        mediaKey = mediaKey,
                        uriString = uriString,
                        displayName = displayName,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }
            prefs[Keys.PLAYBACK_BOOKMARKS_JSON] = UserHistoryJsonCodec.encodePlaybackBookmarks(updated)
        }
    }

    suspend fun getPlaybackPositionMs(
        uriString: String,
        displayName: String,
        sizeBytes: Long
    ): Long {
        val mediaKey = UserHistoryReducer.buildBookmarkKey(uriString, displayName, sizeBytes)
        val bookmarks = playbackBookmarksFlow.first()
        return bookmarks.firstOrNull {
            it.mediaKey == mediaKey || it.uriString == uriString
        }?.positionMs ?: 0L
    }

    suspend fun updateThemeMode(themeMode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = themeMode.name
        }
    }

    suspend fun updateAutoReconnect(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_RECONNECT] = enabled
        }
    }

    suspend fun updateDiscoveryTimeout(seconds: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DISCOVERY_TIMEOUT_SEC] = seconds.coerceIn(5, 30)
        }
    }

    suspend fun updateSlideshowInterval(seconds: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SLIDESHOW_INTERVAL_SEC] = seconds.coerceIn(3, 30)
        }
    }

    suspend fun updateOngoingRemoteNotification(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ONGOING_REMOTE_NOTIFICATION] = enabled
        }
    }

    suspend fun resetAllData() {
        context.dataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
