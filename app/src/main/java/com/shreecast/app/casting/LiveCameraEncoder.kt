package com.shreecast.app.casting

import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import androidx.camera.core.ImageProxy
import com.shreecast.app.core.common.AppLogger
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware-accelerated H.264 (AVC) live camera encoder powered by MediaCodec.
 * - Accepts CameraX YUV_420_888 ImageProxy frames from front or rear cameras.
 * - Rotates and mirrors (for front camera) and aspect-fits into a constant 16:9 TV canvas (1280x720)
 *   so camera switches or phone orientation changes never interrupt the TV's H.264 decoder.
 * - Outputs Annex-B H.264 packets into MpegTsMuxer (MPEG-TS + HLS) and upright JPEGs for MJPEG/browser.
 */
class LiveCameraEncoder(
    private val muxer: MpegTsMuxer,
    private val onJpegFrame: (ByteArray) -> Unit,
    private val onEncoderError: (String) -> Unit
) {
    companion object {
        private const val TAG = "LiveCameraEncoder"
        private const val TARGET_WIDTH = 1280
        private const val TARGET_HEIGHT = 720
        private const val FALLBACK_WIDTH = 854
        private const val FALLBACK_HEIGHT = 480
        private const val FRAME_RATE = 24
        private const val BIT_RATE = 2_200_000
        private const val I_FRAME_INTERVAL_SEC = 1
        private const val JPEG_INTERVAL_MS = 95L
        private const val FRAME_INTERVAL_NS = 1_000_000_000L / FRAME_RATE
    }

    private val running = AtomicBoolean(false)
    private val codecLock = Any()
    private var mediaCodec: MediaCodec? = null
    private var encodedWidth = TARGET_WIDTH
    private var encodedHeight = TARGET_HEIGHT
    private var startTimeNs = 0L
    private var lastSubmittedFrameNs = 0L
    private var lastJpegPushMs = 0L

    // Reusable upright 16:9 YUV buffers to keep GC churn near zero during live streaming
    private var workY: ByteArray = ByteArray(TARGET_WIDTH * TARGET_HEIGHT)
    private var workU: ByteArray = ByteArray((TARGET_WIDTH / 2) * (TARGET_HEIGHT / 2))
    private var workV: ByteArray = ByteArray((TARGET_WIDTH / 2) * (TARGET_HEIGHT / 2))
    private var workNv21: ByteArray = ByteArray(TARGET_WIDTH * TARGET_HEIGHT * 3 / 2)

    val isVideoCodecActive: Boolean
        get() = running.get() && mediaCodec != null

    fun start(): Boolean {
        synchronized(codecLock) {
            stopInternal()
            muxer.reset()
            startTimeNs = System.nanoTime()
            lastSubmittedFrameNs = 0L
            lastJpegPushMs = 0L

            val initialized = tryInitCodec(TARGET_WIDTH, TARGET_HEIGHT, BIT_RATE) ||
                tryInitCodec(FALLBACK_WIDTH, FALLBACK_HEIGHT, 1_400_000)

            if (!initialized) {
                AppLogger.w(TAG, "Hardware H.264 MediaCodec unavailable; continuing MJPEG/browser mode")
                onEncoderError("H.264 hardware encoder unavailable on this device; using MJPEG fallback.")
            }
            running.set(true)
            return initialized
        }
    }

    private fun tryInitCodec(width: Int, height: Int, bitrate: Int): Boolean {
        val alignedHeight = (height / 2) * 2
        val alignedWidth = (width / 2) * 2
        return try {
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, alignedWidth, alignedHeight).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SEC)
                setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                )
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            mediaCodec = codec
            encodedWidth = alignedWidth
            encodedHeight = alignedHeight
            ensureWorkBuffers(alignedWidth, alignedHeight)
            AppLogger.i(TAG, "Started H.264 MediaCodec encoder at ${alignedWidth}x${alignedHeight}")
            true
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed configuring H.264 encoder ${alignedWidth}x${alignedHeight}", e)
            false
        }
    }

    private fun ensureWorkBuffers(w: Int, h: Int) {
        val ySize = w * h
        val uvSize = (w / 2) * (h / 2)
        if (workY.size != ySize) workY = ByteArray(ySize)
        if (workU.size != uvSize) workU = ByteArray(uvSize)
        if (workV.size != uvSize) workV = ByteArray(uvSize)
        if (workNv21.size != ySize + uvSize * 2) workNv21 = ByteArray(ySize + uvSize * 2)
    }

    fun requestSyncFrame() {
        synchronized(codecLock) {
            val codec = mediaCodec ?: return
            runCatching {
                val bundle = Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                }
                codec.setParameters(bundle)
            }
        }
    }

    fun submitCameraFrame(
        imageProxy: ImageProxy,
        mirrorHorizontal: Boolean,
        emitJpeg: Boolean
    ) {
        if (!running.get()) return
        if (imageProxy.planes.size < 3) return

        val nowNs = System.nanoTime()
        if (lastSubmittedFrameNs != 0L && (nowNs - lastSubmittedFrameNs) < (FRAME_INTERVAL_NS * 7L / 10L)) {
            return
        }
        lastSubmittedFrameNs = nowNs

        val dstW = encodedWidth
        val dstH = encodedHeight
        ensureWorkBuffers(dstW, dstH)

        transformImageToUprightCanvas(
            image = imageProxy,
            dstW = dstW,
            dstH = dstH,
            mirrorHorizontal = mirrorHorizontal
        )

        val nowMs = System.currentTimeMillis()
        if (emitJpeg && (nowMs - lastJpegPushMs) >= JPEG_INTERVAL_MS) {
            lastJpegPushMs = nowMs
            encodeWorkCanvasToJpeg(dstW, dstH, quality = 68)?.let(onJpegFrame)
        }

        synchronized(codecLock) {
            val codec = mediaCodec ?: return
            if (!running.get()) return

            try {
                val inIdx = codec.dequeueInputBuffer(0L)
                if (inIdx >= 0) {
                    val inputImage = codec.getInputImage(inIdx)
                    if (inputImage != null) {
                        writeWorkCanvasToCodecImage(inputImage, dstW, dstH)
                    } else {
                        codec.getInputBuffer(inIdx)?.let { buf ->
                            buf.clear()
                            val ySize = dstW * dstH
                            val uvSize = (dstW / 2) * (dstH / 2)
                            buf.put(workY, 0, minOf(ySize, buf.remaining()))
                            if (buf.remaining() >= uvSize * 2) {
                                // NV12 fallback layout
                                for (i in 0 until uvSize) {
                                    buf.put(workU[i])
                                    buf.put(workV[i])
                                }
                            }
                        }
                    }
                    val ptsUs = ((nowNs - startTimeNs) / 1000L).coerceAtLeast(0L)
                    codec.queueInputBuffer(inIdx, 0, dstW * dstH * 3 / 2, ptsUs, 0)
                }

                drainOutput(codec)
            } catch (e: Exception) {
                AppLogger.w(TAG, "Error encoding live camera frame", e)
            }
        }
    }

    private fun drainOutput(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var iterations = 0
        while (iterations < 8) {
            iterations++
            val outIdx = codec.dequeueOutputBuffer(info, 0L)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val fmt = codec.outputFormat
                    val csd0 = fmt.getByteBuffer("csd-0")
                    val csd1 = fmt.getByteBuffer("csd-1")
                    if (csd0 != null || csd1 != null) {
                        val configOut = ByteArrayOutputStream()
                        csd0?.let { b ->
                            val dup = b.duplicate()
                            val arr = ByteArray(dup.remaining())
                            dup.get(arr)
                            configOut.write(arr)
                        }
                        csd1?.let { b ->
                            val dup = b.duplicate()
                            val arr = ByteArray(dup.remaining())
                            dup.get(arr)
                            configOut.write(arr)
                        }
                        val cfg = configOut.toByteArray()
                        if (cfg.isNotEmpty()) {
                            muxer.writeH264Sample(cfg, 0L, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
                        }
                    }
                }
                outIdx >= 0 -> {
                    val buf = codec.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        buf.get(bytes)
                        muxer.writeH264Sample(bytes, info.presentationTimeUs, info.flags)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> break
            }
        }
    }

    /**
     * Rotates CameraX YUV_420_888 into upright orientation, optionally mirrors horizontally,
     * and aspect-fits onto the fixed 16:9 canvas (workY/workU/workV) with clean dark margins.
     */
    private fun transformImageToUprightCanvas(
        image: ImageProxy,
        dstW: Int,
        dstH: Int,
        mirrorHorizontal: Boolean
    ) {
        val srcW = image.width
        val srcH = image.height
        val rot = ((image.imageInfo.rotationDegrees % 360) + 360) % 360

        val uprightW = if (rot == 90 || rot == 270) srcH else srcW
        val uprightH = if (rot == 90 || rot == 270) srcW else srcH

        val scale = minOf(dstW.toFloat() / uprightW.toFloat(), dstH.toFloat() / uprightH.toFloat())
        val drawW = ((uprightW * scale).toInt() and 1.inv()).coerceIn(2, dstW)
        val drawH = ((uprightH * scale).toInt() and 1.inv()).coerceIn(2, dstH)
        val offX = ((dstW - drawW) / 2) and 1.inv()
        val offY = ((dstH - drawH) / 2) and 1.inv()

        // Fill black YUV background (Y=16, U=128, V=128) only when letterboxed
        if (offX > 0 || offY > 0) {
            workY.fill(16.toByte())
            workU.fill(128.toByte())
            workV.fill(128.toByte())
        }

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixStride = vPlane.pixelStride

        val yLimit = yBuf.limit()
        val uLimit = uBuf.limit()
        val vLimit = vBuf.limit()

        // Precompute source coordinates per destination column/row for fast inner loop
        val mapX = IntArray(drawW)
        val mapY = IntArray(drawH)
        for (dx in 0 until drawW) {
            var ux = (dx * uprightW) / drawW
            if (mirrorHorizontal) ux = (uprightW - 1) - ux
            mapX[dx] = ux
        }
        for (dy in 0 until drawH) {
            mapY[dy] = (dy * uprightH) / drawH
        }

        for (dy in 0 until drawH) {
            val uy = mapY[dy]
            val dstRowBase = (offY + dy) * dstW + offX
            val isEvenRow = (dy and 1) == 0
            val dstUvRowBase = if (isEvenRow) ((offY + dy) / 2) * (dstW / 2) + (offX / 2) else 0

            for (dx in 0 until drawW) {
                val ux = mapX[dx]
                val sx: Int
                val sy: Int
                when (rot) {
                    90 -> {
                        sx = uy
                        sy = srcH - 1 - ux
                    }
                    180 -> {
                        sx = srcW - 1 - ux
                        sy = srcH - 1 - uy
                    }
                    270 -> {
                        sx = srcW - 1 - uy
                        sy = ux
                    }
                    else -> {
                        sx = ux
                        sy = uy
                    }
                }

                val yIdx = sy * yRowStride + sx * yPixStride
                workY[dstRowBase + dx] = if (yIdx in 0 until yLimit) yBuf.get(yIdx) else 16.toByte()

                if (isEvenRow && (dx and 1) == 0) {
                    val uvSx = sx ushr 1
                    val uvSy = sy ushr 1
                    val uIdx = uvSy * uRowStride + uvSx * uPixStride
                    val vIdx = uvSy * vRowStride + uvSx * vPixStride
                    val uvDstIdx = dstUvRowBase + (dx ushr 1)
                    workU[uvDstIdx] = if (uIdx in 0 until uLimit) uBuf.get(uIdx) else 128.toByte()
                    workV[uvDstIdx] = if (vIdx in 0 until vLimit) vBuf.get(vIdx) else 128.toByte()
                }
            }
        }
    }

    private fun writeWorkCanvasToCodecImage(codecImage: Image, w: Int, h: Int) {
        val planes = codecImage.planes
        if (planes.size < 3) return

        copyPlane(workY, w, h, planes[0])
        copyPlane(workU, w / 2, h / 2, planes[1])
        copyPlane(workV, w / 2, h / 2, planes[2])
    }

    private fun copyPlane(src: ByteArray, width: Int, height: Int, plane: Image.Plane) {
        val dstBuf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        if (pixelStride == 1 && rowStride == width) {
            dstBuf.position(0)
            dstBuf.put(src, 0, minOf(src.size, dstBuf.remaining()))
            return
        }

        if (pixelStride == 1) {
            var srcOffset = 0
            for (row in 0 until height) {
                dstBuf.position(row * rowStride)
                dstBuf.put(src, srcOffset, minOf(width, dstBuf.remaining()))
                srcOffset += width
            }
        } else {
            var srcIdx = 0
            for (row in 0 until height) {
                var pos = row * rowStride
                for (col in 0 until width) {
                    if (pos < dstBuf.limit()) {
                        dstBuf.put(pos, src[srcIdx])
                    }
                    pos += pixelStride
                    srcIdx++
                }
            }
        }
    }

    private fun encodeWorkCanvasToJpeg(w: Int, h: Int, quality: Int): ByteArray? {
        val ySize = w * h
        System.arraycopy(workY, 0, workNv21, 0, ySize)
        val uvCount = (w / 2) * (h / 2)
        var pos = ySize
        for (i in 0 until uvCount) {
            workNv21[pos++] = workV[i]
            workNv21[pos++] = workU[i]
        }
        val yuv = YuvImage(workNv21, ImageFormat.NV21, w, h, null)
        val out = ByteArrayOutputStream(w * h / 4)
        return if (yuv.compressToJpeg(Rect(0, 0, w, h), quality, out)) {
            out.toByteArray()
        } else {
            null
        }
    }

    fun stop() {
        running.set(false)
        synchronized(codecLock) {
            stopInternal()
        }
    }

    private fun stopInternal() {
        runCatching { mediaCodec?.stop() }
        runCatching { mediaCodec?.release() }
        mediaCodec = null
        muxer.reset()
    }
}
