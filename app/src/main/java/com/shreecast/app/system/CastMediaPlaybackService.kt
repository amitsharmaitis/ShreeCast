package com.shreecast.app.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as AndroidPlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.shreecast.app.MainActivity
import com.shreecast.app.R
import com.shreecast.app.ShreeCastApplication
import com.shreecast.app.core.common.AppLogger
import com.shreecast.app.domain.model.CastSession
import com.shreecast.app.domain.model.MediaType
import com.shreecast.app.domain.model.PlaybackState
import com.shreecast.app.domain.model.TransportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground MediaPlayback service active strictly while a TV cast session exists.
 * Exposes native Android lock-screen & shade MediaStyle transport controls via MediaSession
 * backed only by real actions supported by the connected TV and active media item.
 */
class CastMediaPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectorJob: Job? = null
    private var mediaSession: MediaSession? = null
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        initMediaSession()
        observeCastState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as ShreeCastApplication).container
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                serviceScope.launch(Dispatchers.IO) {
                    container.castManager.togglePlayPause()
                }
            }
            ACTION_NEXT -> {
                serviceScope.launch(Dispatchers.IO) {
                    container.castManager.nextMedia()
                }
            }
            ACTION_PREVIOUS -> {
                serviceScope.launch(Dispatchers.IO) {
                    container.castManager.previousMedia()
                }
            }
            ACTION_STOP -> {
                serviceScope.launch(Dispatchers.IO) {
                    container.castManager.stopCasting()
                }
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val session = container.castManager.activeSession.value
        val playback = container.castManager.playbackState.value
        if (session == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        publishState(session, playback)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateCollectorJob?.cancel()
        serviceScope.cancel()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun initMediaSession() {
        val container = (application as ShreeCastApplication).container
        mediaSession = MediaSession(this, "ShreeCastMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    serviceScope.launch(Dispatchers.IO) {
                        val state = container.castManager.playbackState.value.transportState
                        if (state != TransportState.PLAYING) {
                            container.castManager.togglePlayPause()
                        }
                    }
                }

                override fun onPause() {
                    serviceScope.launch(Dispatchers.IO) {
                        val state = container.castManager.playbackState.value.transportState
                        if (state == TransportState.PLAYING) {
                            container.castManager.togglePlayPause()
                        }
                    }
                }

                override fun onStop() {
                    serviceScope.launch(Dispatchers.IO) {
                        container.castManager.stopCasting()
                    }
                    stopSelf()
                }

                override fun onSeekTo(pos: Long) {
                    val playback = container.castManager.playbackState.value
                    if (playback.canSeek) {
                        serviceScope.launch(Dispatchers.IO) {
                            container.castManager.seekTo(pos)
                        }
                    }
                }

                override fun onSkipToNext() {
                    val session = container.castManager.activeSession.value ?: return
                    if (session.mediaItems.size > 1) {
                        serviceScope.launch(Dispatchers.IO) {
                            container.castManager.nextMedia()
                        }
                    }
                }

                override fun onSkipToPrevious() {
                    val session = container.castManager.activeSession.value ?: return
                    if (session.mediaItems.size > 1) {
                        serviceScope.launch(Dispatchers.IO) {
                            container.castManager.previousMedia()
                        }
                    }
                }
            })
            isActive = true
        }
    }

    private fun observeCastState() {
        val container = (application as ShreeCastApplication).container
        stateCollectorJob = serviceScope.launch {
            combine(
                container.castManager.activeSession,
                container.castManager.playbackState
            ) { session, playback -> session to playback }
                .collect { (session, playback) ->
                    if (session == null) {
                        stopSelf()
                    } else {
                        publishState(session, playback)
                    }
                }
        }
    }

    private fun publishState(session: CastSession, playback: PlaybackState) {
        val ms = mediaSession ?: return
        val media = session.currentMedia ?: return

        val hasPlaylistNext = session.mediaItems.size > 1 &&
            (session.isSlideshowActive || session.currentIndex < session.mediaItems.lastIndex)
        val hasPlaylistPrev = session.mediaItems.size > 1 &&
            (session.isSlideshowActive || session.currentIndex > 0)
        val canSeek = playback.canSeek && media.mediaType != MediaType.PHOTO && playback.durationMs > 0L

        var actions = AndroidPlaybackState.ACTION_PLAY_PAUSE or
            AndroidPlaybackState.ACTION_PLAY or
            AndroidPlaybackState.ACTION_PAUSE or
            AndroidPlaybackState.ACTION_STOP
        if (canSeek) {
            actions = actions or AndroidPlaybackState.ACTION_SEEK_TO
        }
        if (hasPlaylistNext) {
            actions = actions or AndroidPlaybackState.ACTION_SKIP_TO_NEXT
        }
        if (hasPlaylistPrev) {
            actions = actions or AndroidPlaybackState.ACTION_SKIP_TO_PREVIOUS
        }

        val androidState = when (playback.transportState) {
            TransportState.PLAYING -> AndroidPlaybackState.STATE_PLAYING
            TransportState.PAUSED -> AndroidPlaybackState.STATE_PAUSED
            TransportState.TRANSITIONING -> AndroidPlaybackState.STATE_BUFFERING
            TransportState.STOPPED -> AndroidPlaybackState.STATE_STOPPED
            TransportState.IDLE, TransportState.UNKNOWN -> AndroidPlaybackState.STATE_PAUSED
        }

        val playbackState = AndroidPlaybackState.Builder()
            .setActions(actions)
            .setState(
                androidState,
                playback.positionMs.coerceAtLeast(0L),
                if (androidState == AndroidPlaybackState.STATE_PLAYING) 1.0f else 0.0f
            )
            .build()
        ms.setPlaybackState(playbackState)

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, media.displayName)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Casting to ${session.device.friendlyName}")
            .apply {
                if (playback.durationMs > 0L && media.mediaType != MediaType.PHOTO) {
                    putLong(MediaMetadata.METADATA_KEY_DURATION, playback.durationMs)
                }
            }
            .build()
        ms.setMetadata(metadata)

        val notification = buildNotification(
            session = session,
            playback = playback,
            token = ms.sessionToken,
            hasPlaylistPrev = hasPlaylistPrev,
            hasPlaylistNext = hasPlaylistNext
        )

        if (!foregroundStarted) {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                foregroundStarted = true
            } catch (err: Exception) {
                AppLogger.e("CastMediaService", "Failed to promote media playback service", err)
            }
        } else {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        session: CastSession,
        playback: PlaybackState,
        token: MediaSession.Token,
        hasPlaylistPrev: Boolean,
        hasPlaylistNext: Boolean
    ): Notification {
        val media = session.currentMedia
        val isPlaying = playback.transportState == TransportState.PLAYING

        val contentIntent = PendingIntent.getActivity(
            this,
            100,
            MainActivity.createRouteIntent(this, MainActivity.ROUTE_CASTING),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tv_remote_tile)
            .setContentTitle(media?.displayName ?: "ShreeCast Playback")
            .setContentText("Casting to ${session.device.friendlyName}")
            .setContentIntent(contentIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)

        val compactIndices = mutableListOf<Int>()
        var actionIndex = 0

        if (hasPlaylistPrev) {
            builder.addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "Previous",
                    servicePendingIntent(ACTION_PREVIOUS, 101)
                ).build()
            )
            compactIndices.add(actionIndex++)
        }

        builder.addAction(
            Notification.Action.Builder(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                servicePendingIntent(ACTION_PLAY_PAUSE, 102)
            ).build()
        )
        compactIndices.add(actionIndex++)

        if (hasPlaylistNext) {
            builder.addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "Next",
                    servicePendingIntent(ACTION_NEXT, 103)
                ).build()
            )
            compactIndices.add(actionIndex++)
        }

        builder.addAction(
            Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                servicePendingIntent(ACTION_STOP, 104)
            ).build()
        )
        if (compactIndices.size < 3) {
            compactIndices.add(actionIndex)
        }

        val mediaStyle = Notification.MediaStyle()
            .setMediaSession(token)
            .setShowActionsInCompactView(*compactIndices.take(3).toIntArray())
        builder.style = mediaStyle

        return builder.build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, CastMediaPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active TV Casting Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Lock screen and shade transport controls while casting media to TV."
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "shreecast_media_playback"
        private const val NOTIFICATION_ID = 4102

        const val ACTION_PLAY_PAUSE = "com.shreecast.app.action.MEDIA_PLAY_PAUSE"
        const val ACTION_NEXT = "com.shreecast.app.action.MEDIA_NEXT"
        const val ACTION_PREVIOUS = "com.shreecast.app.action.MEDIA_PREVIOUS"
        const val ACTION_STOP = "com.shreecast.app.action.MEDIA_STOP"

        fun start(context: Context) {
            val intent = Intent(context, CastMediaPlaybackService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (err: Exception) {
                AppLogger.e("CastMediaService", "Unable to start media playback service", err)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, CastMediaPlaybackService::class.java))
            }
        }
    }
}
