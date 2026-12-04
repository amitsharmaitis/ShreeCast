package com.shreecast.app.casting

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.shreecast.app.MainActivity
import com.shreecast.app.R
import com.shreecast.app.ShreeCastApplication
import com.shreecast.app.core.common.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream

data class ScreenMirrorState(
    val isMirroring: Boolean = false,
    val endpoints: LiveStreamEndpoints? = null,
    val statusNote: String? = null
)

class ScreenMirrorService : Service() {

    companion object {
        private const val TAG = "ScreenMirrorService"
        private const val CHANNEL_ID = "shreecast_screen_mirror"
        private const val NOTIF_ID = 4102
        private const val ACTION_START = "com.shreecast.app.action.START_MIRROR"
        private const val ACTION_STOP = "com.shreecast.app.action.STOP_MIRROR"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_MJPEG_URL = "mjpeg_url"
        private const val EXTRA_SNAPSHOT_URL = "snapshot_url"
        private const val EXTRA_VIEWER_URL = "viewer_url"

        private val _state = MutableStateFlow(ScreenMirrorState())
        val state: StateFlow<ScreenMirrorState> = _state.asStateFlow()

        fun createStartIntent(
            context: Context,
            resultCode: Int,
            data: Intent,
            endpoints: LiveStreamEndpoints
        ): Intent = Intent(context, ScreenMirrorService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_RESULT_DATA, data)
            putExtra(EXTRA_MJPEG_URL, endpoints.mjpegUrl)
            putExtra(EXTRA_SNAPSHOT_URL, endpoints.snapshotUrl)
            putExtra(EXTRA_VIEWER_URL, endpoints.browserViewerUrl)
        }

        fun createStopIntent(context: Context): Intent =
            Intent(context, ScreenMirrorService::class.java).apply {
                action = ACTION_STOP
            }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var lastFrameMs: Long = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            AppLogger.i(TAG, "MediaProjection stopped by system")
            stopMirroringInternal()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMirroringInternal()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                ensureNotificationChannel()
                val notification = buildNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIF_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    )
                } else {
                    startForeground(NOTIF_ID, notification)
                }

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                val mjpeg = intent.getStringExtra(EXTRA_MJPEG_URL).orEmpty()
                val snap = intent.getStringExtra(EXTRA_SNAPSHOT_URL).orEmpty()
                val viewer = intent.getStringExtra(EXTRA_VIEWER_URL).orEmpty()

                if (resultCode != Activity.RESULT_OK || resultData == null || mjpeg.isBlank()) {
                    _state.value = ScreenMirrorState(
                        isMirroring = false,
                        statusNote = "Screen capture permission denied or invalid."
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                startCapturePipeline(
                    resultCode = resultCode,
                    data = resultData,
                    endpoints = LiveStreamEndpoints(mjpeg, snap, viewer)
                )
            }
        }
        return START_NOT_STICKY
    }

    private fun startCapturePipeline(
        resultCode: Int,
        data: Intent,
        endpoints: LiveStreamEndpoints
    ) {
        stopCaptureResources()

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = projectionManager.getMediaProjection(resultCode, data)
        if (projection == null) {
            _state.value = ScreenMirrorState(
                isMirroring = false,
                statusNote = "Unable to acquire MediaProjection session."
            )
            stopSelf()
            return
        }

        val metrics = resources.displayMetrics
        val targetWidth = 720
        val aspect = metrics.heightPixels.toFloat() / metrics.widthPixels.coerceAtLeast(1).toFloat()
        val targetHeight = (targetWidth * aspect).toInt().coerceIn(480, 1440).let { h ->
            if (h % 2 == 0) h else h + 1
        }
        val densityDpi = metrics.densityDpi.coerceAtLeast(160)

        val thread = HandlerThread("ShreeCast-ScreenCapture").apply { start() }
        val handler = Handler(thread.looper)
        captureThread = thread
        captureHandler = handler

        projection.registerCallback(projectionCallback, handler)
        mediaProjection = projection

        val reader = ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        val appContainer = (application as ShreeCastApplication).container
        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastFrameMs < 75L) {
                    return@setOnImageAvailableListener
                }
                lastFrameMs = now

                val plane = image.planes.firstOrNull() ?: return@setOnImageAvailableListener
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride.coerceAtLeast(1)
                val rowStride = plane.rowStride
                val rowPadding = (rowStride - pixelStride * targetWidth).coerceAtLeast(0)

                val rawBitmap = Bitmap.createBitmap(
                    targetWidth + rowPadding / pixelStride,
                    targetHeight,
                    Bitmap.Config.ARGB_8888
                )
                rawBitmap.copyPixelsFromBuffer(buffer)
                val cropped = if (rowPadding > 0) {
                    Bitmap.createBitmap(rawBitmap, 0, 0, targetWidth, targetHeight).also {
                        rawBitmap.recycle()
                    }
                } else {
                    rawBitmap
                }

                val baos = ByteArrayOutputStream(64 * 1024)
                cropped.compress(Bitmap.CompressFormat.JPEG, 65, baos)
                cropped.recycle()
                appContainer.localMediaHttpServer.pushLiveJpegFrame(baos.toByteArray())
            } catch (e: Exception) {
                AppLogger.w(TAG, "Frame capture error", e)
            } finally {
                image.close()
            }
        }, handler)

        virtualDisplay = projection.createVirtualDisplay(
            "ShreeCastScreenMirror",
            targetWidth,
            targetHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )

        _state.value = ScreenMirrorState(
            isMirroring = true,
            endpoints = endpoints,
            statusNote = "Live mirroring stream active on Wi-Fi"
        )
    }

    private fun stopMirroringInternal() {
        stopCaptureResources()
        runCatching {
            (application as ShreeCastApplication).container.localMediaHttpServer.stop()
        }
        _state.value = ScreenMirrorState(isMirroring = false, endpoints = null, statusNote = null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun stopCaptureResources() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        runCatching { imageReader?.close() }
        imageReader = null

        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null

        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    override fun onDestroy() {
        stopCaptureResources()
        _state.value = ScreenMirrorState(isMirroring = false, endpoints = null, statusNote = null)
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Screen Mirroring",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active while mirroring your screen to a TV over Wi-Fi."
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            createStopIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ShreeCast Screen Mirroring")
            .setContentText("Streaming your phone screen over local Wi-Fi")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }
}
