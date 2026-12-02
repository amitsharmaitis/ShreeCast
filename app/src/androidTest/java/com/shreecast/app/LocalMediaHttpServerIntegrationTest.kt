package com.shreecast.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shreecast.app.casting.MediaStreamHandler
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class LocalMediaHttpServerIntegrationTest {

    @Test
    fun streamHandlerServesPartialContentAndRejectsInvalidTokens() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tempFile = File(context.cacheDir, "shreecast_test_video.mp4").apply {
            writeBytes("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toByteArray())
        }

        try {
            val handler = MediaStreamHandler(context.contentResolver)
            val uri = Uri.fromFile(tempFile)
            val tokenPath = "/media/testtoken123.mp4"

            // Valid 206 byte range request
            val validOut = ByteArrayOutputStream()
            handler.handleRequest(
                method = "GET",
                requestPath = tokenPath,
                rangeHeader = "bytes=0-9",
                expectedTokenPath = tokenPath,
                mediaUri = uri,
                mimeType = "video/mp4",
                knownSizeBytes = tempFile.length(),
                outputStream = validOut
            )
            val responseText = validOut.toString(Charsets.UTF_8.name())
            assertTrue(responseText.contains("HTTP/1.1 206 Partial Content"))
            assertTrue(responseText.contains("Content-Range: bytes 0-9/${tempFile.length()}"))
            assertTrue(responseText.endsWith("0123456789"))

            // Invalid token path returns 404
            val invalidOut = ByteArrayOutputStream()
            handler.handleRequest(
                method = "GET",
                requestPath = "/media/wrong_token.mp4",
                rangeHeader = null,
                expectedTokenPath = tokenPath,
                mediaUri = uri,
                mimeType = "video/mp4",
                knownSizeBytes = tempFile.length(),
                outputStream = invalidOut
            )
            assertTrue(invalidOut.toString(Charsets.UTF_8.name()).contains("404 Not Found"))
        } finally {
            tempFile.delete()
        }
    }
}
