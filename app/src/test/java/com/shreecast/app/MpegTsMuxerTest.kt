package com.shreecast.app

import android.media.MediaCodec
import com.shreecast.app.casting.MpegTsMuxer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MpegTsMuxerTest {

    @Test
    fun `writes 188 byte aligned TS packets with PAT PMT and IDR keyframe`() {
        val muxer = MpegTsMuxer()
        val chunks = mutableListOf<ByteArray>()
        val keyFlags = mutableListOf<Boolean>()
        muxer.addListener { bytes, isKey ->
            chunks.add(bytes)
            keyFlags.add(isKey)
        }

        // Codec config (SPS + PPS)
        val spsPps = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E,
            0x00, 0x00, 0x00, 0x01, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte()
        )
        muxer.writeH264Sample(spsPps, 0L, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
        assertTrue(chunks.isEmpty())

        // Keyframe IDR NAL
        val idr = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x84.toByte(), 0x21)
        muxer.writeH264Sample(idr, 100_000L, MediaCodec.BUFFER_FLAG_KEY_FRAME)

        assertEquals(1, chunks.size)
        assertTrue(keyFlags[0])
        val packetBytes = chunks[0]
        assertEquals(0, packetBytes.size % 188)
        assertTrue(packetBytes.size >= 188 * 3) // PAT + PMT + Video PES

        for (offset in packetBytes.indices step 188) {
            assertEquals(0x47, packetBytes[offset].toInt() and 0xFF)
        }

        val initialBurst = muxer.getInitialBurstForNewClient()
        assertNotNull(initialBurst)
        assertEquals(0, initialBurst!!.size % 188)
    }

    @Test
    fun `emits sliding HLS playlist and TS segments after segment duration`() {
        val muxer = MpegTsMuxer()
        val spsPps = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E)
        val idr = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x84.toByte())
        val pFrame = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x41, 0x9A.toByte(), 0x24)

        muxer.writeH264Sample(spsPps, 0L, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
        muxer.writeH264Sample(idr, 0L, MediaCodec.BUFFER_FLAG_KEY_FRAME)
        muxer.writeH264Sample(pFrame, 500_000L, 0)
        assertNull(muxer.getHlsPlaylist())

        // Next IDR after 1.2s seals segment #1
        muxer.writeH264Sample(idr, 1_200_000L, MediaCodec.BUFFER_FLAG_KEY_FRAME)

        val playlist = muxer.getHlsPlaylist()
        assertNotNull(playlist)
        assertTrue(playlist!!.contains("#EXTM3U"))
        assertTrue(playlist.contains("seg_1.ts"))

        val seg1 = muxer.getHlsSegment(1)
        assertNotNull(seg1)
        assertEquals(0, seg1!!.size % 188)
        assertEquals(0x47, seg1[0].toInt() and 0xFF)
    }
}
