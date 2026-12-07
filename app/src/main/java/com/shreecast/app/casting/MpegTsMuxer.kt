package com.shreecast.app.casting

import android.media.MediaCodec
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList

data class HlsSegment(
    val sequence: Int,
    val durationSec: Double,
    val bytes: ByteArray
)

/**
 * Pure-Kotlin ISO/IEC 13818-1 MPEG-2 Transport Stream muxer and sliding-window HLS segmenter
 * for live H.264 (AVC) Annex-B video streams produced by MediaCodec.
 */
class MpegTsMuxer {

    companion object {
        private const val TS_PACKET_SIZE = 188
        private const val SYNC_BYTE = 0x47
        private const val PAT_PID = 0x0000
        private const val PMT_PID = 0x1000
        private const val VIDEO_PID = 0x0100
        private const val VIDEO_STREAM_ID = 0xE0
        private const val MAX_HLS_SEGMENTS = 5
        private const val TARGET_HLS_SEGMENT_US = 1_100_000L

        private val AUD_NAL = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x09, 0xF0.toByte())
    }

    fun interface LiveTsListener {
        fun onTsChunk(bytes: ByteArray, isKeyFrameStart: Boolean)
    }

    private val lock = Any()
    private val listeners = CopyOnWriteArrayList<LiveTsListener>()

    private var spsPpsAnnexB: ByteArray? = null
    private var lastKeyFramePatPmtPesTs: ByteArray? = null

    private var patContinuity = 0
    private var pmtContinuity = 0
    private var videoContinuity = 0

    private val currentHlsBuffer = ByteArrayOutputStream(256 * 1024)
    private var currentHlsStartPtsUs: Long = -1L
    private var lastPtsUs: Long = 0L
    private var hlsSeqCounter = 1
    private val hlsSegments = ArrayDeque<HlsSegment>(MAX_HLS_SEGMENTS + 1)

    fun addListener(listener: LiveTsListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: LiveTsListener) {
        listeners.remove(listener)
    }

    fun getInitialBurstForNewClient(): ByteArray? = synchronized(lock) {
        lastKeyFramePatPmtPesTs ?: buildPatAndPmtPackets()
    }

    fun buildPatAndPmtPackets(): ByteArray = synchronized(lock) {
        val out = ByteArrayOutputStream(TS_PACKET_SIZE * 2)
        out.write(buildPatPacket())
        out.write(buildPmtPacket())
        out.toByteArray()
    }

    fun reset() = synchronized(lock) {
        spsPpsAnnexB = null
        lastKeyFramePatPmtPesTs = null
        patContinuity = 0
        pmtContinuity = 0
        videoContinuity = 0
        currentHlsBuffer.reset()
        currentHlsStartPtsUs = -1L
        lastPtsUs = 0L
        hlsSeqCounter = 1
        hlsSegments.clear()
    }

    fun writeH264Sample(sampleBytes: ByteArray, ptsUs: Long, flags: Int) {
        if (sampleBytes.isEmpty()) return

        val isConfig = (flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
        val normalized = ensureAnnexBStartCodes(sampleBytes)

        if (isConfig) {
            synchronized(lock) {
                spsPpsAnnexB = normalized
            }
            return
        }

        val isKeyFrame = (flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0 || containsIdrNal(normalized)

        val tsChunk: ByteArray
        synchronized(lock) {
            if (currentHlsStartPtsUs < 0L) {
                currentHlsStartPtsUs = ptsUs
            }

            // Finalize previous HLS segment on keyframe boundary once target duration is reached
            val elapsedSegUs = ptsUs - currentHlsStartPtsUs
            if (isKeyFrame && currentHlsBuffer.size() > 0 && elapsedSegUs >= TARGET_HLS_SEGMENT_US) {
                val segDurationSec = (elapsedSegUs / 1_000_000.0).coerceIn(0.4, 6.0)
                val finishedBytes = currentHlsBuffer.toByteArray()
                hlsSegments.addLast(
                    HlsSegment(
                        sequence = hlsSeqCounter++,
                        durationSec = segDurationSec,
                        bytes = finishedBytes
                    )
                )
                while (hlsSegments.size > MAX_HLS_SEGMENTS) {
                    hlsSegments.removeFirst()
                }
                currentHlsBuffer.reset()
                currentHlsStartPtsUs = ptsUs
            }

            lastPtsUs = ptsUs

            val frameOut = ByteArrayOutputStream(normalized.size + 1024)
            val includeTables = isKeyFrame || currentHlsBuffer.size() == 0
            if (includeTables) {
                frameOut.write(buildPatPacket())
                frameOut.write(buildPmtPacket())
            }

            val accessUnit = buildAccessUnit(normalized, isKeyFrame)
            val pes = buildPesPacket(accessUnit, ptsUs)
            writePesAsTsPackets(pes, ptsUs, includePcr = isKeyFrame, out = frameOut)

            tsChunk = frameOut.toByteArray()
            currentHlsBuffer.write(tsChunk)

            if (isKeyFrame) {
                lastKeyFramePatPmtPesTs = tsChunk
            }
        }

        for (listener in listeners) {
            listener.onTsChunk(tsChunk, isKeyFrame)
        }
    }

    fun getHlsPlaylist(): String? = synchronized(lock) {
        if (hlsSegments.isEmpty()) return null
        val mediaSeq = hlsSegments.first().sequence
        val targetDur = hlsSegments.maxOfOrNull { kotlin.math.ceil(it.durationSec).toInt() }?.coerceAtLeast(1) ?: 2
        buildString {
            append("#EXTM3U\n")
            append("#EXT-X-VERSION:3\n")
            append("#EXT-X-ALLOW-CACHE:NO\n")
            append("#EXT-X-TARGETDURATION:$targetDur\n")
            append("#EXT-X-MEDIA-SEQUENCE:$mediaSeq\n")
            for (seg in hlsSegments) {
                append(String.format(java.util.Locale.US, "#EXTINF:%.3f,\n", seg.durationSec))
                append("seg_${seg.sequence}.ts\n")
            }
        }
    }

    fun getHlsSegment(sequence: Int): ByteArray? = synchronized(lock) {
        hlsSegments.firstOrNull { it.sequence == sequence }?.bytes
    }

    private fun buildAccessUnit(frameNal: ByteArray, isKeyFrame: Boolean): ByteArray {
        val out = ByteArrayOutputStream(frameNal.size + 128)
        // Prepend Access Unit Delimiter if absent so TV decoders sync cleanly
        if (!startsWithAud(frameNal)) {
            out.write(AUD_NAL)
        }
        val config = spsPpsAnnexB
        if (isKeyFrame && config != null && !startsWithSps(frameNal)) {
            out.write(config)
        }
        out.write(frameNal)
        return out.toByteArray()
    }

    private fun buildPesPacket(esPayload: ByteArray, ptsUs: Long): ByteArray {
        val pts90k = ((ptsUs * 90L) / 1000L) and 0x1FFFFFFFFL
        val header = ByteArray(14)
        // Packet start code prefix 0x000001 + stream_id 0xE0
        header[0] = 0x00
        header[1] = 0x00
        header[2] = 0x01
        header[3] = VIDEO_STREAM_ID.toByte()

        // Unbounded PES packet length (0x0000) is standard and valid for video in MPEG-TS
        val pesPayloadLen = esPayload.size + 8
        val packetLenField = if (pesPayloadLen <= 0xFFFF) pesPayloadLen else 0
        header[4] = ((packetLenField ushr 8) and 0xFF).toByte()
        header[5] = (packetLenField and 0xFF).toByte()

        header[6] = 0x80.toByte() // '10' marker
        header[7] = 0x80.toByte() // PTS present only
        header[8] = 0x05          // PES header data length = 5 bytes

        // 5-byte PTS encoding
        header[9] = (0x21 or (((pts90k ushr 29) and 0x0E).toInt())).toByte()
        header[10] = ((pts90k ushr 22) and 0xFF).toByte()
        header[11] = (0x01 or (((pts90k ushr 14) and 0xFE).toInt())).toByte()
        header[12] = ((pts90k ushr 7) and 0xFF).toByte()
        header[13] = (0x01 or (((pts90k shl 1) and 0xFE).toInt())).toByte()

        val result = ByteArray(header.size + esPayload.size)
        System.arraycopy(header, 0, result, 0, header.size)
        System.arraycopy(esPayload, 0, result, header.size, esPayload.size)
        return result
    }

    private fun writePesAsTsPackets(
        pes: ByteArray,
        ptsUs: Long,
        includePcr: Boolean,
        out: ByteArrayOutputStream
    ) {
        var offset = 0
        var firstPacket = true

        while (offset < pes.size) {
            val packet = ByteArray(TS_PACKET_SIZE) { 0xFF.toByte() }
            val remaining = pes.size - offset

            val wantPcr = firstPacket && includePcr
            val maxPayloadWithPcr = TS_PACKET_SIZE - 4 - 8 // 4-byte TS header + 8-byte AF with 6-byte PCR
            val maxPayloadPlain = TS_PACKET_SIZE - 4

            val payloadCapacity = if (wantPcr) maxPayloadWithPcr else maxPayloadPlain
            val payloadSize = minOf(remaining, payloadCapacity)
            val adaptationLength = TS_PACKET_SIZE - 4 - payloadSize

            val hasAdaptation = adaptationLength > 0
            val pusi = if (firstPacket) 0x40 else 0x00
            val afControl = if (hasAdaptation) 0x30 else 0x10

            packet[0] = SYNC_BYTE.toByte()
            packet[1] = (pusi or ((VIDEO_PID ushr 8) and 0x1F)).toByte()
            packet[2] = (VIDEO_PID and 0xFF).toByte()
            packet[3] = (afControl or (videoContinuity and 0x0F)).toByte()
            videoContinuity = (videoContinuity + 1) and 0x0F

            var writePos = 4
            if (hasAdaptation) {
                val afLenField = adaptationLength - 1
                packet[writePos++] = afLenField.toByte()
                if (afLenField > 0) {
                    if (wantPcr && afLenField >= 7) {
                        packet[writePos++] = 0x10 // PCR_flag = 1
                        val pcrBase = ((ptsUs * 90L) / 1000L) and 0x1FFFFFFFFL
                        packet[writePos++] = ((pcrBase ushr 25) and 0xFF).toByte()
                        packet[writePos++] = ((pcrBase ushr 17) and 0xFF).toByte()
                        packet[writePos++] = ((pcrBase ushr 9) and 0xFF).toByte()
                        packet[writePos++] = ((pcrBase ushr 1) and 0xFF).toByte()
                        packet[writePos++] = ((((pcrBase and 1L) shl 7) or 0x7EL)).toByte()
                        packet[writePos++] = 0x00
                    } else {
                        packet[writePos++] = 0x00 // no flags, stuffing follows (already 0xFF)
                    }
                }
                writePos = 4 + adaptationLength
            }

            System.arraycopy(pes, offset, packet, writePos, payloadSize)
            out.write(packet)

            offset += payloadSize
            firstPacket = false
        }
    }

    private fun buildPatPacket(): ByteArray {
        val section = byteArrayOf(
            0x00,                         // pointer_field
            0x00,                         // table_id = PAT
            0xB0.toByte(), 0x0D,          // section_syntax_indicator + length = 13
            0x00, 0x01,                   // transport_stream_id = 1
            0xC1.toByte(),                // version 0, current_next = 1
            0x00, 0x00,                   // section_number, last_section_number
            0x00, 0x01,                   // program_number = 1
            (0xE0 or ((PMT_PID ushr 8) and 0x1F)).toByte(),
            (PMT_PID and 0xFF).toByte()   // program_map_PID
        )
        val crc = mpeg2Crc32(section, 1, section.size - 1)
        return buildPsiTsPacket(PAT_PID, patContinuity.also { patContinuity = (it + 1) and 0x0F }, section, crc)
    }

    private fun buildPmtPacket(): ByteArray {
        val section = byteArrayOf(
            0x00,                         // pointer_field
            0x02,                         // table_id = PMT
            0xB0.toByte(), 0x12,          // section_syntax_indicator + length = 18
            0x00, 0x01,                   // program_number = 1
            0xC1.toByte(),                // version 0, current_next = 1
            0x00, 0x00,                   // section_number, last_section_number
            (0xE0 or ((VIDEO_PID ushr 8) and 0x1F)).toByte(),
            (VIDEO_PID and 0xFF).toByte(),// PCR_PID = VIDEO_PID
            0xF0.toByte(), 0x00,          // program_info_length = 0
            0x1B,                         // stream_type = 0x1B (H.264 / AVC)
            (0xE0 or ((VIDEO_PID ushr 8) and 0x1F)).toByte(),
            (VIDEO_PID and 0xFF).toByte(),// elementary_PID
            0xF0.toByte(), 0x00           // ES_info_length = 0
        )
        val crc = mpeg2Crc32(section, 1, section.size - 1)
        return buildPsiTsPacket(PMT_PID, pmtContinuity.also { pmtContinuity = (it + 1) and 0x0F }, section, crc)
    }

    private fun buildPsiTsPacket(pid: Int, continuity: Int, sectionWithPointer: ByteArray, crc: Int): ByteArray {
        val packet = ByteArray(TS_PACKET_SIZE) { 0xFF.toByte() }
        packet[0] = SYNC_BYTE.toByte()
        packet[1] = (0x40 or ((pid ushr 8) and 0x1F)).toByte()
        packet[2] = (pid and 0xFF).toByte()
        packet[3] = (0x10 or (continuity and 0x0F)).toByte()
        System.arraycopy(sectionWithPointer, 0, packet, 4, sectionWithPointer.size)
        val crcOffset = 4 + sectionWithPointer.size
        packet[crcOffset] = ((crc ushr 24) and 0xFF).toByte()
        packet[crcOffset + 1] = ((crc ushr 16) and 0xFF).toByte()
        packet[crcOffset + 2] = ((crc ushr 8) and 0xFF).toByte()
        packet[crcOffset + 3] = (crc and 0xFF).toByte()
        return packet
    }

    private fun mpeg2Crc32(data: ByteArray, offset: Int, length: Int): Int {
        var crc = -1
        for (i in offset until (offset + length)) {
            val b = data[i].toInt() and 0xFF
            for (bit in 7 downTo 0) {
                val xorFlag = ((crc ushr 31) xor ((b ushr bit) and 1)) != 0
                crc = crc shl 1
                if (xorFlag) {
                    crc = crc xor 0x04C11DB7
                }
            }
        }
        return crc
    }

    private fun ensureAnnexBStartCodes(data: ByteArray): ByteArray {
        if (data.size >= 4 && data[0] == 0.toByte() && data[1] == 0.toByte() &&
            (data[2] == 1.toByte() || (data[2] == 0.toByte() && data[3] == 1.toByte()))
        ) {
            return data
        }
        // Fallback if a codec emitted AVCC length-prefixed NALs
        val out = ByteArrayOutputStream(data.size + 16)
        var pos = 0
        while (pos + 4 <= data.size) {
            val len = ((data[pos].toInt() and 0xFF) shl 24) or
                ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            pos += 4
            if (len <= 0 || pos + len > data.size) {
                return data
            }
            out.write(byteArrayOf(0x00, 0x00, 0x00, 0x01))
            out.write(data, pos, len)
            pos += len
        }
        return if (out.size() > 0) out.toByteArray() else data
    }

    private fun containsIdrNal(annexB: ByteArray): Boolean {
        var i = 0
        while (i + 4 < annexB.size) {
            if (annexB[i] == 0.toByte() && annexB[i + 1] == 0.toByte()) {
                val nalHeaderIdx = when {
                    annexB[i + 2] == 1.toByte() -> i + 3
                    annexB[i + 2] == 0.toByte() && annexB[i + 3] == 1.toByte() -> i + 4
                    else -> -1
                }
                if (nalHeaderIdx in annexB.indices) {
                    val nalType = annexB[nalHeaderIdx].toInt() and 0x1F
                    if (nalType == 5) return true
                    i = nalHeaderIdx + 1
                    continue
                }
            }
            i++
        }
        return false
    }

    private fun startsWithAud(annexB: ByteArray): Boolean {
        val idx = firstNalHeaderIndex(annexB)
        return idx >= 0 && (annexB[idx].toInt() and 0x1F) == 9
    }

    private fun startsWithSps(annexB: ByteArray): Boolean {
        val idx = firstNalHeaderIndex(annexB)
        return idx >= 0 && (annexB[idx].toInt() and 0x1F) == 7
    }

    private fun firstNalHeaderIndex(annexB: ByteArray): Int {
        if (annexB.size >= 4 && annexB[0] == 0.toByte() && annexB[1] == 0.toByte() && annexB[2] == 1.toByte()) {
            return 3
        }
        if (annexB.size >= 5 && annexB[0] == 0.toByte() && annexB[1] == 0.toByte() &&
            annexB[2] == 0.toByte() && annexB[3] == 1.toByte()
        ) {
            return 4
        }
        return -1
    }
}
