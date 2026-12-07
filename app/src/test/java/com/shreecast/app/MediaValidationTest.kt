package com.shreecast.app

import android.net.Uri
import com.shreecast.app.data.repository.MediaSearchMatcher
import com.shreecast.app.data.repository.MediaValidator
import com.shreecast.app.domain.model.MediaItem
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.PlaybackBookmark
import com.shreecast.app.domain.model.UserHistoryReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaValidationTest {

    @Test
    fun `all 10 required video formats validate and normalize correctly`() {
        val videoExtsAndMimes = listOf(
            "mkv" to "video/x-matroska",
            "mp4" to "video/mp4",
            "avi" to "video/x-msvideo",
            "mov" to "video/quicktime",
            "wmv" to "video/x-ms-wmv",
            "flv" to "video/x-flv",
            "webm" to "video/webm",
            "3gp" to "video/3gpp",
            "mpeg" to "video/mpeg",
            "mpg" to "video/mpeg",
            "ts" to "video/mp2t"
        )

        videoExtsAndMimes.forEach { (ext, expectedMime) ->
            val resolved = MediaValidator.normalizeMimeType("application/octet-stream", ext)
            assertEquals("Extension $ext failed canonical mapping", expectedMime, resolved)
            assertTrue("Mime $expectedMime should be supported", MediaValidator.isSupportedMime(expectedMime, ext))
            assertEquals(MediaType.VIDEO, MediaValidator.inferMediaType(expectedMime, ext))
        }

        // Legacy non-standard MIME aliases
        assertEquals("video/x-matroska", MediaValidator.normalizeMimeType("video/mkv", "mkv"))
        assertEquals("video/x-matroska", MediaValidator.normalizeMimeType("application/x-matroska", "mkv"))
        assertEquals("video/x-msvideo", MediaValidator.normalizeMimeType("video/avi", "avi"))
        assertEquals("video/x-ms-wmv", MediaValidator.normalizeMimeType("video/wmv", "wmv"))
        assertEquals("video/x-flv", MediaValidator.normalizeMimeType("video/flv", "flv"))
        assertEquals("video/mp2t", MediaValidator.normalizeMimeType("video/ts", "ts"))

        assertTrue(MediaValidator.isSupportedMime("image/jpeg"))
        assertTrue(MediaValidator.isSupportedMime("image/webp"))
        assertFalse(MediaValidator.isSupportedMime("application/pdf", "pdf"))
    }

    @Test
    fun `inferMediaType maps MIME prefixes and extensions accurately`() {
        assertEquals(MediaType.VIDEO, MediaValidator.inferMediaType("application/x-matroska", "mkv"))
        assertEquals(MediaType.VIDEO, MediaValidator.inferMediaType("video/mp4", "mp4"))
        assertEquals(MediaType.PHOTO, MediaValidator.inferMediaType("image/png", "png"))
        assertEquals(MediaType.AUDIO, MediaValidator.inferMediaType("audio/mpeg", "mp3"))
        assertEquals(null, MediaValidator.inferMediaType("text/plain", "txt"))
    }

    @Test
    fun `media search supports case-insensitive partial and multi-token queries`() {
        val library = listOf(
            MediaItem(
                id = "1",
                uri = Uri.parse("content://media/1"),
                displayName = "Inception_2010_BluRay.mkv",
                mimeType = "video/x-matroska",
                sizeBytes = 1_500_000L,
                mediaType = MediaType.VIDEO,
                extension = "mkv"
            ),
            MediaItem(
                id = "2",
                uri = Uri.parse("content://media/2"),
                displayName = "Family_Vacation-Goa.mp4",
                mimeType = "video/mp4",
                sizeBytes = 500_000L,
                mediaType = MediaType.VIDEO,
                extension = "mp4"
            ),
            MediaItem(
                id = "3",
                uri = Uri.parse("content://media/3"),
                displayName = "Concert_Clip.ts",
                mimeType = "video/mp2t",
                sizeBytes = 900_000L,
                mediaType = MediaType.VIDEO,
                extension = "ts"
            )
        )

        assertEquals(listOf("1"), MediaSearchMatcher.search(library, "incep").map { it.id })
        assertEquals(listOf("1"), MediaSearchMatcher.search(library, "inception bluray").map { it.id })
        assertEquals(listOf("1"), MediaSearchMatcher.search(library, "MKV").map { it.id })
        assertEquals(listOf("2"), MediaSearchMatcher.search(library, "vacation goa").map { it.id })
        assertEquals(listOf("3"), MediaSearchMatcher.search(library, "ts").map { it.id })
        assertEquals(3, MediaSearchMatcher.search(library, "   ").size)
    }

    @Test
    fun `playback bookmark reducer deduplicates and preserves latest resume position`() {
        val key = UserHistoryReducer.buildBookmarkKey("content://media/1", "Movie.mkv", 2048L)
        val first = PlaybackBookmark(key, "content://media/1", "Movie.mkv", 42_000L, 120_000L, 100L)
        val updated = first.copy(positionMs = 85_000L, updatedAtMs = 200L)

        val list = UserHistoryReducer.recordBookmark(listOf(first), updated)
        assertEquals(1, list.size)
        assertEquals(85_000L, list.first().positionMs)

        val afterClear = UserHistoryReducer.removeBookmark(list, key, "content://media/1")
        assertTrue(afterClear.isEmpty())
    }
}
