package com.shreecast.app.casting

import android.content.ContentResolver
import android.net.Uri
import com.shreecast.app.core.common.AppLogger
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

sealed interface ByteRangeResult {
    data class Valid(val start: Long, val endInclusive: Long) : ByteRangeResult {
        val contentLength: Long get() = (endInclusive - start) + 1L
    }
    data object Unsatisfiable : ByteRangeResult
    data object FullContent : ByteRangeResult
}

object HttpRangeParser {
    fun parse(rangeHeader: String?, totalLength: Long): ByteRangeResult {
        if (rangeHeader.isNullOrBlank()) return ByteRangeResult.FullContent
        if (totalLength <= 0L) return ByteRangeResult.Unsatisfiable

        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) {
            return ByteRangeResult.FullContent
        }

        val spec = trimmed.substring(6).substringBefore(',').trim()
        if (spec.isEmpty() || !spec.contains('-')) {
            return ByteRangeResult.Unsatisfiable
        }

        val dashIndex = spec.indexOf('-')
        val startPart = spec.substring(0, dashIndex).trim()
        val endPart = spec.substring(dashIndex + 1).trim()

        return try {
            when {
                // Suffix byte range: bytes=-500 (last 500 bytes)
                startPart.isEmpty() && endPart.isNotEmpty() -> {
                    val suffixLength = endPart.toLong()
                    if (suffixLength <= 0L) return ByteRangeResult.Unsatisfiable
                    val start = (totalLength - suffixLength).coerceAtLeast(0L)
                    ByteRangeResult.Valid(start = start, endInclusive = totalLength - 1L)
                }
                // Open-ended range: bytes=500-
                startPart.isNotEmpty() && endPart.isEmpty() -> {
                    val start = startPart.toLong()
                    if (start < 0L || start >= totalLength) return ByteRangeResult.Unsatisfiable
                    ByteRangeResult.Valid(start = start, endInclusive = totalLength - 1L)
                }
                // Closed range: bytes=0-1023
                startPart.isNotEmpty() && endPart.isNotEmpty() -> {
                    val start = startPart.toLong()
                    val requestedEnd = endPart.toLong()
                    if (start < 0L || start >= totalLength || requestedEnd < start) {
                        return ByteRangeResult.Unsatisfiable
                    }
                    val end = requestedEnd.coerceAtMost(totalLength - 1L)
                    ByteRangeResult.Valid(start = start, endInclusive = end)
                }
                else -> ByteRangeResult.Unsatisfiable
            }
        } catch (_: NumberFormatException) {
            ByteRangeResult.Unsatisfiable
        }
    }
}

class MediaStreamHandler(
    private val contentResolver: ContentResolver
) {
    companion object {
        private const val STREAM_BUFFER_BYTES = 64 * 1024 // 64 KB bounded buffer
    }

    fun handleRequest(
        method: String,
        requestPath: String,
        rangeHeader: String?,
        expectedTokenPath: String,
        mediaUri: Uri,
        mimeType: String,
        knownSizeBytes: Long,
        outputStream: OutputStream
    ) {
        val out = BufferedOutputStream(outputStream, STREAM_BUFFER_BYTES)

        if (method != "GET" && method != "HEAD") {
            writeErrorResponse(out, 405, "Method Not Allowed")
            return
        }

        // Strict single-token allowlist: reject directory traversal or unknown paths
        val cleanPath = requestPath.substringBefore('?')
        if (cleanPath != expectedTokenPath) {
            writeErrorResponse(out, 404, "Not Found")
            return
        }

        val totalLength = resolveContentLength(mediaUri, knownSizeBytes)
        if (totalLength <= 0L) {
            writeErrorResponse(out, 404, "Media Unavailable")
            return
        }

        val rangeResult = HttpRangeParser.parse(rangeHeader, totalLength)
        if (rangeResult is ByteRangeResult.Unsatisfiable) {
            val headers = buildString {
                append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                append("Content-Range: bytes */$totalLength\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headers.toByteArray(StandardCharsets.US_ASCII))
            out.flush()
            return
        }

        val (statusLine, startOffset, contentLength, isPartial) = when (rangeResult) {
            is ByteRangeResult.Valid -> Quadruple(
                "HTTP/1.1 206 Partial Content",
                rangeResult.start,
                rangeResult.contentLength,
                true
            )
            ByteRangeResult.FullContent -> Quadruple(
                "HTTP/1.1 200 OK",
                0L,
                totalLength,
                false
            )
            ByteRangeResult.Unsatisfiable -> return
        }

        val headers = buildString {
            append("$statusLine\r\n")
            append("Content-Type: $mimeType\r\n")
            append("Content-Length: $contentLength\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("transferMode.dlna.org: Streaming\r\n")
            append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
            if (isPartial) {
                val endInclusive = startOffset + contentLength - 1L
                append("Content-Range: bytes $startOffset-$endInclusive/$totalLength\r\n")
            }
            append("Connection: close\r\n\r\n")
        }

        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        out.flush()

        if (method == "HEAD") return

        streamMediaBytes(mediaUri, startOffset, contentLength, out)
    }

    private fun resolveContentLength(uri: Uri, fallbackSize: Long): Long {
        if (fallbackSize > 0L) return fallbackSize
        return try {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length
            } ?: -1L
        } catch (e: Exception) {
            AppLogger.w("MediaStreamHandler", "Unable to query media length", e)
            -1L
        }
    }

    private fun streamMediaBytes(
        uri: Uri,
        startOffset: Long,
        bytesToWrite: Long,
        out: BufferedOutputStream
    ) {
        var rawStream: InputStream? = null
        try {
            val afd = contentResolver.openAssetFileDescriptor(uri, "r")
            rawStream = afd?.createInputStream() ?: contentResolver.openInputStream(uri)
            if (rawStream == null) {
                AppLogger.e("MediaStreamHandler", "ContentResolver returned null InputStream")
                return
            }

            BufferedInputStream(rawStream, STREAM_BUFFER_BYTES).use { input ->
                if (startOffset > 0L) {
                    skipFully(input, startOffset)
                }

                val buffer = ByteArray(STREAM_BUFFER_BYTES)
                var remaining = bytesToWrite
                while (remaining > 0L) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                    remaining -= read
                }
                out.flush()
            }
        } catch (_: IOException) {
            // Client TV disconnected or seek aborted the socket — expected during scrubbing/stop
            AppLogger.d("MediaStreamHandler", "Client closed stream connection")
        } catch (e: Exception) {
            AppLogger.w("MediaStreamHandler", "Unexpected error streaming media", e)
        } finally {
            try {
                rawStream?.close()
            } catch (_: IOException) {
            }
        }
    }

    @Throws(IOException::class)
    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val discardBuffer = ByteArray(8192)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(discardBuffer, 0, minOf(discardBuffer.size.toLong(), remaining).toInt())
                if (read == -1) break
                remaining -= read
            }
        }
    }

    private fun writeErrorResponse(out: BufferedOutputStream, code: Int, reason: String) {
        val body = "$code $reason".toByteArray(StandardCharsets.UTF_8)
        val response = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(response.toByteArray(StandardCharsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
