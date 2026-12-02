package com.shreecast.app

import com.shreecast.app.data.repository.MediaValidator
import com.shreecast.app.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaValidationTest {

    @Test
    fun `supported video and photo mime types validate correctly`() {
        assertTrue(MediaValidator.isSupportedMime("video/mp4"))
        assertTrue(MediaValidator.isSupportedMime("video/x-matroska"))
        assertTrue(MediaValidator.isSupportedMime("image/jpeg"))
        assertTrue(MediaValidator.isSupportedMime("image/webp"))
        assertFalse(MediaValidator.isSupportedMime("application/pdf"))
    }

    @Test
    fun `inferMediaType maps MIME prefixes accurately`() {
        assertEquals(MediaType.VIDEO, MediaValidator.inferMediaType("video/mp4"))
        assertEquals(MediaType.PHOTO, MediaValidator.inferMediaType("image/png"))
        assertEquals(MediaType.AUDIO, MediaValidator.inferMediaType("audio/mpeg"))
        assertEquals(null, MediaValidator.inferMediaType("text/plain"))
    }
}
