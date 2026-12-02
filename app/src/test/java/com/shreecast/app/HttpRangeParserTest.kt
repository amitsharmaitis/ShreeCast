package com.shreecast.app

import com.shreecast.app.casting.ByteRangeResult
import com.shreecast.app.casting.HttpRangeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpRangeParserTest {

    @Test
    fun `null or blank header returns FullContent`() {
        assertEquals(ByteRangeResult.FullContent, HttpRangeParser.parse(null, 1000L))
        assertEquals(ByteRangeResult.FullContent, HttpRangeParser.parse("   ", 1000L))
    }

    @Test
    fun `closed byte range parses accurately`() {
        val result = HttpRangeParser.parse("bytes=0-499", 1000L)
        assertTrue(result is ByteRangeResult.Valid)
        val valid = result as ByteRangeResult.Valid
        assertEquals(0L, valid.start)
        assertEquals(499L, valid.endInclusive)
        assertEquals(500L, valid.contentLength)
    }

    @Test
    fun `open ended range resolves to end of file`() {
        val result = HttpRangeParser.parse("bytes=600-", 1000L)
        assertTrue(result is ByteRangeResult.Valid)
        val valid = result as ByteRangeResult.Valid
        assertEquals(600L, valid.start)
        assertEquals(999L, valid.endInclusive)
        assertEquals(400L, valid.contentLength)
    }

    @Test
    fun `suffix byte range resolves trailing bytes`() {
        val result = HttpRangeParser.parse("bytes=-250", 1000L)
        assertTrue(result is ByteRangeResult.Valid)
        val valid = result as ByteRangeResult.Valid
        assertEquals(750L, valid.start)
        assertEquals(999L, valid.endInclusive)
        assertEquals(250L, valid.contentLength)
    }

    @Test
    fun `out of bounds or inverted range returns Unsatisfiable`() {
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRangeParser.parse("bytes=1000-1200", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRangeParser.parse("bytes=500-200", 1000L))
        assertEquals(ByteRangeResult.Unsatisfiable, HttpRangeParser.parse("bytes=0-10", 0L))
    }
}
