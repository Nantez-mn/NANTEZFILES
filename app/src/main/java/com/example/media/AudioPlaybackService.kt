package com.example.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AudioPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var lastMetadataKey: String? = null
    private var fallbackArtwork: Bitmap? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        AudioPlaybackController.init(applicationContext)
        ensureNotificationChannel()
        initMediaSession()
        val initialState = AudioPlaybackController.state.value
        if (initialState.currentFile != null) {
            applyPlaybackState(initialState)
        }
        observePlaybackState()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val st = AudioPlaybackController.state.value
        if (!st.isPlaying && !(st.backgroundVideoPlay && st.errorMessage == null)) {
            dismissServiceAndPlayback()
        } else {
            runCatching { applyPlaybackState(st) }
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isServiceRunning = false
        serviceScope.cancel()
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        fallbackArtwork = null
        super.onDestroy()
    }

    private fun observePlaybackState() {
        serviceScope.launch {
            AudioPlaybackController.state
                .map { st ->
                    Triple(
                        Triple(st.currentFile?.id, st.isPlaying, st.isPrepared),
                        Triple(st.title, st.artist, st.currentFile?.isStarred == true),
                        Triple(st.durationMs, st.errorMessage, st.albumArt != null)
                    )
                }
                .distinctUntilChanged()
                .collect {
                    val st = AudioPlaybackController.state.value
                    if (st.currentFile == null) {
                        mediaSession?.isActive = false
                        runCatching { ServiceCompat.stopForeground(this@AudioPlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE) }
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                        runCatching { nm?.cancel(NOTIFICATION_ID) }
                        stopSelf()
                    } else {
                        applyPlaybackState(st)
                    }
                }
        }
    }

    private fun initMediaSession() {
        val mediaBtnIntent = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            setClass(this@AudioPlaybackService, MediaButtonIntentReceiver::class.java)
        }
        val mediaBtnPi = PendingIntent.getBroadcast(
            this,
            99,
            mediaBtnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val session = MediaSession(this, "NantezMediaSession").apply {
            setSessionActivity(createContentPendingIntent())
            setMediaButtonReceiver(mediaBtnPi)
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    AudioPlaybackController.resumeOrPlayLastAudio(applicationContext)
                }

                override fun onPause() {
                    AudioPlaybackController.pause()
                }

                override fun onSkipToNext() {
                    AudioPlaybackController.playNext()
                }

                override fun onSkipToPrevious() {
                    AudioPlaybackController.playPrevious()
                }

                override fun onSeekTo(pos: Long) {
                    AudioPlaybackController.seekTo(pos.toInt())
                }

                override fun onStop() {
                    dismissServiceAndPlayback()
                }

                override fun onCustomAction(action: String, extras: Bundle?) {
                    when (action) {
                        CUSTOM_ACTION_TOGGLE_STAR -> AudioPlaybackController.toggleCurrentStar()
                        CUSTOM_ACTION_CLOSE -> dismissServiceAndPlayback()
                    }
                }
            })
            isActive = true
        }
        mediaSession = session
    }

    private fun dismissServiceAndPlayback() {
        AudioPlaybackController.stopAndDismiss()
        mediaSession?.isActive = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            // Android LMK restarted this START_STICKY service after killing the process in the background.
            if (AudioPlaybackController.wasPlayingBeforeKill()) {
                AudioPlaybackController.resumeOrPlayLastAudio(applicationContext)
            }
        } else {
            when (intent.action) {
                ACTION_PLAY_OR_RESUME -> AudioPlaybackController.resumeOrPlayLastAudio(applicationContext)
                ACTION_PAUSE -> AudioPlaybackController.pause()
                ACTION_TOGGLE -> {
                    if (AudioPlaybackController.state.value.currentFile == null) {
                        AudioPlaybackController.resumeOrPlayLastAudio(applicationContext)
                    } else {
                        AudioPlaybackController.togglePlayPause()
                    }
                }
                ACTION_NEXT -> AudioPlaybackController.playNext()
                ACTION_PREV -> AudioPlaybackController.playPrevious()
                ACTION_TOGGLE_STAR -> AudioPlaybackController.toggleCurrentStar()
                ACTION_STOP -> {
                    dismissServiceAndPlayback()
                    return START_NOT_STICKY
                }
            }
        }

        val state = AudioPlaybackController.state.value
        if (state.currentFile == null) {
            mediaSession?.isActive = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        applyPlaybackState(state)
        return START_STICKY
    }

    private fun applyPlaybackState(state: AudioPlaybackState) {
        updateMediaSession(state)
        val notification = buildNotification(state)
        // Stay foreground during active playback, track transitions/buffering, audio sessions, or background video
        // so Android 12+ / Samsung One UI / low-RAM OEM killers don't terminate the player mid-queue.
        val keepForeground = state.isPlaying ||
            (!state.isPrepared && state.errorMessage == null) ||
            ((!state.isVideo || state.backgroundVideoPlay) && state.errorMessage == null)
        if (keepForeground) {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            val startedFg = runCatching {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                true
            }.getOrDefault(false)
            if (!startedFg) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                runCatching { nm?.notify(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH) }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            runCatching { nm?.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun updateMediaSession(state: AudioPlaybackState) {
        val session = mediaSession ?: return
        val file = state.currentFile ?: return
        session.isActive = true

        val title = state.title.ifBlank { file.name }
        val subtitle = state.artist.ifBlank {
            val kind = if (state.isVideo) "Video" else "Audio"
            file.parentFolder.ifBlank { "NANTEZFILES $kind" }
        }
        val album = state.album.ifBlank { state.activeQueueTitle }
        val durMs = state.durationMs.toLong().coerceAtLeast(0L)
        val safeArt = state.albumArt?.takeIf { !it.isRecycled }
        val artBmp = safeArt ?: getOrCreateFallbackArtwork()

        val metaKey = "${file.id}|$title|$subtitle|$album|$durMs|${safeArt?.hashCode() ?: 0}"
        if (metaKey != lastMetadataKey) {
            lastMetadataKey = metaKey
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, file.id)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durMs)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artBmp)
                .putBitmap(MediaMetadata.METADATA_KEY_ART, artBmp)
                .build()
            session.setMetadata(metadata)
        }

        val pbStateCode = when {
            state.isPlaying -> PlaybackState.STATE_PLAYING
            state.isPrepared -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_BUFFERING
        }

        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val starIconRes = if (file.isStarred) R.drawable.ic_notif_heart_filled else R.drawable.ic_notif_heart_outline
        val starLabel = if (file.isStarred) "Starred" else "Favorite"

        val starAction = PlaybackState.CustomAction.Builder(
            CUSTOM_ACTION_TOGGLE_STAR,
            starLabel,
            starIconRes
        ).build()

        val closeAction = PlaybackState.CustomAction.Builder(
            CUSTOM_ACTION_CLOSE,
            "Close",
            R.drawable.ic_notif_close
        ).build()

        val speed = if (state.isPlaying) state.playbackSpeed else 0f
        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(pbStateCode, state.positionMs.toLong().coerceAtLeast(0L), speed, SystemClock.elapsedRealtime())
            .addCustomAction(starAction)
            .addCustomAction(closeAction)
            .build()

        session.setPlaybackState(playbackState)
    }

    private fun buildNotification(state: AudioPlaybackState): Notification {
        val file = state.currentFile
        val contentPi = createContentPendingIntent()

        val isStarred = file?.isStarred == true
        val starIconRes = if (isStarred) R.drawable.ic_notif_heart_filled else R.drawable.ic_notif_heart_outline
        val starAction = buildAction(
            iconRes = starIconRes,
            label = if (isStarred) "Remove Star" else "Star",
            pi = serviceActionPi(5, ACTION_TOGGLE_STAR)
        )
        val prevAction = buildAction(
            iconRes = R.drawable.ic_notif_prev,
            label = "Previous",
            pi = serviceActionPi(1, ACTION_PREV)
        )
        val playPauseAction = buildAction(
            iconRes = if (state.isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
            label = if (state.isPlaying) "Pause" else "Play",
            pi = serviceActionPi(2, ACTION_TOGGLE)
        )
        val nextAction = buildAction(
            iconRes = R.drawable.ic_notif_next,
            label = "Next",
            pi = serviceActionPi(3, ACTION_NEXT)
        )
        val closeAction = buildAction(
            iconRes = R.drawable.ic_notif_close,
            label = "Close",
            pi = serviceActionPi(4, ACTION_STOP)
        )

        val title = state.title.ifBlank { file?.name ?: "Media" }
        val subtitle = state.artist.ifBlank {
            val modeLabel = if (state.isVideo) "Video playing in background" else "Audio playing in background"
            file?.parentFolder?.ifBlank { modeLabel } ?: modeLabel
        }
        val artwork = state.albumArt?.takeIf { !it.isRecycled } ?: getOrCreateFallbackArtwork()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(1, 2, 3)
        mediaSession?.let { mediaStyle.setMediaSession(it.sessionToken) }

        builder
            .setSmallIcon(R.drawable.ic_notif_music_note)
            .setLargeIcon(artwork)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSubText(if (state.isVideo) "Video" else state.activeQueueTitle)
            .setContentIntent(contentPi)
            .setDeleteIntent(serviceActionPi(6, ACTION_STOP))
            .setOnlyAlertOnce(true)
            .setOngoing(state.isPlaying)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setColor(0xFF4F2EB8.toInt())
            .addAction(starAction)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(closeAction)
            .setStyle(mediaStyle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setColorized(true)
        }

        return builder.build()
    }

    private fun buildAction(iconRes: Int, label: String, pi: PendingIntent): Notification.Action {
        return Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            label,
            pi
        ).build()
    }

    private fun createContentPendingIntent(): PendingIntent {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_AUDIO_PLAYER, true)
        }
        return PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun serviceActionPi(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, AudioPlaybackService::class.java).apply {
            this.action = action
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && action != ACTION_STOP) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    private fun getOrCreateFallbackArtwork(): Bitmap {
        fallbackArtwork?.let { return it }
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(0xFF28194E.toInt(), 0xFF4F2EB8.toInt(), 0xFF1B1430.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        fallbackArtwork = bmp
        return bmp
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "NANTEZFILES Media Playback",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Lockscreen & notification controls for background audio and video playback"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "nantezfiles_audio"
        const val NOTIFICATION_ID = 7201
        const val ACTION_SYNC = "com.example.media.ACTION_SYNC"
        const val ACTION_PLAY_OR_RESUME = "com.example.media.ACTION_PLAY_OR_RESUME"
        const val ACTION_PAUSE = "com.example.media.ACTION_PAUSE"
        const val ACTION_TOGGLE = "com.example.media.ACTION_TOGGLE"
        const val ACTION_PREV = "com.example.media.ACTION_PREV"
        const val ACTION_NEXT = "com.example.media.ACTION_NEXT"
        const val ACTION_STOP = "com.example.media.ACTION_STOP"
        const val ACTION_TOGGLE_STAR = "com.example.media.ACTION_TOGGLE_STAR"
        const val CUSTOM_ACTION_TOGGLE_STAR = "com.example.media.CUSTOM_TOGGLE_STAR"
        const val CUSTOM_ACTION_CLOSE = "com.example.media.CUSTOM_CLOSE"
        const val EXTRA_OPEN_AUDIO_PLAYER = "open_audio_player"

        @Volatile
        var isServiceRunning: Boolean = false
            private set
    }
}
