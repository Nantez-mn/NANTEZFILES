package com.example.media

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.example.model.ManagedFile
import com.example.util.FileUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Media3 / ExoPlayer video engine matching the Files by Google playback strategy:
 * 1. Direct SurfaceView hardware overlay (avoids TextureView/GL rejection on 1440×2560, HDR, HEVC, 10-bit).
 * 2. Hardware-first decoder selection with DefaultRenderersFactory.setEnableDecoderFallback(true).
 * 3. Automatic software-decoder fallback on decoder errors OR when audio plays without rendering a frame.
 */
@OptIn(UnstableApi::class)
internal object ExoVideoEngine {

    interface Listener {
        fun onVideoPrepared(fileId: String, durationMs: Int, isPlaying: Boolean)
        fun onVideoPlayingChanged(fileId: String, isPlaying: Boolean)
        fun onVideoSizeChanged(fileId: String, width: Int, height: Int)
        fun onFirstFrameRendered(fileId: String)
        fun onVideoEnded(fileId: String)
        fun onVideoError(fileId: String, message: String, isMissingFile: Boolean)
    }

    private var player: ExoPlayer? = null
    private var attachedSurfaceView: SurfaceView? = null
    private var attachedSurfaceFileId: String? = null
    private var activeFile: ManagedFile? = null
    private var activeListener: Listener? = null
    private var activeContext: Context? = null
    private var activeScope: CoroutineScope? = null
    private var isLowRam: Boolean = false
    private var usingSoftwareDecoder: Boolean = false
    private var firstFrameRendered: Boolean = false
    private var currentVideoWidth: Int = 0
    private var currentVideoHeight: Int = 0
    private var desiredLooping: Boolean = false
    private var desiredSpeed: Float = 1.0f
    private var desiredVolume: Float = 1.0f
    private var watchdogJob: Job? = null

    val hasPlayer: Boolean
        get() = player != null

    val currentFileId: String?
        get() = activeFile?.id

    val isUsingSoftwareDecoder: Boolean
        get() = usingSoftwareDecoder

    val isPlaying: Boolean
        get() = player?.isPlaying == true

    val isPrepared: Boolean
        get() = player?.let { it.playbackState == Player.STATE_READY || it.playbackState == Player.STATE_ENDED } == true

    val currentPositionMs: Int
        get() = player?.currentPosition?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: 0

    val durationMs: Int
        get() = player?.duration?.takeIf { it > 0L && it != C.TIME_UNSET }
            ?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: 0

    fun play(
        ctx: Context,
        scope: CoroutineScope,
        file: ManagedFile,
        initialSeekMs: Int,
        looping: Boolean,
        speed: Float,
        volume: Float,
        lowRam: Boolean,
        listener: Listener,
        forceSoftwareDecoder: Boolean = false
    ) {
        val appCtx = ctx.applicationContext
        activeContext = appCtx
        activeScope = scope
        activeFile = file
        activeListener = listener
        isLowRam = lowRam
        desiredLooping = looping
        desiredSpeed = speed
        desiredVolume = volume
        usingSoftwareDecoder = forceSoftwareDecoder
        firstFrameRendered = false
        currentVideoWidth = 0
        currentVideoHeight = 0
        watchdogJob?.cancel()
        watchdogJob = null

        val uri = resolveVideoUri(appCtx, file)
        if (uri == null) {
            releasePlayerOnly()
            listener.onVideoError(file.id, "File is no longer available on storage.", isMissingFile = true)
            return
        }

        // Reuse existing ExoPlayer instance when staying in the same decoder mode to keep switching snappy.
        val existing = player
        val exo = if (existing != null && !forceSoftwareDecoder && !wasLastPlayerSoftware) {
            existing.stop()
            existing.clearMediaItems()
            existing
        } else {
            releasePlayerOnly()
            buildExoPlayer(appCtx, preferSoftware = forceSoftwareDecoder, lowRam = lowRam).also {
                player = it
                wasLastPlayerSoftware = forceSoftwareDecoder
            }
        }

        bindSurfaceIfMatching(exo, file.id)
        exo.volume = volume.coerceIn(0f, 1f)
        exo.repeatMode = if (looping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exo.playbackParameters = PlaybackParameters(speed.coerceIn(0.25f, 4.0f))
        exo.setMediaItem(MediaItem.fromUri(uri))
        if (initialSeekMs > 0) {
            exo.seekTo(initialSeekMs.toLong())
        }
        exo.playWhenReady = true
        exo.prepare()
    }

    private var wasLastPlayerSoftware: Boolean = false

    fun attachSurfaceView(fileId: String, surfaceView: SurfaceView) {
        val prev = attachedSurfaceView
        if (prev !== surfaceView && prev != null) {
            runCatching { player?.clearVideoSurfaceView(prev) }
        }
        attachedSurfaceView = surfaceView
        attachedSurfaceFileId = fileId
        val exo = player ?: return
        if (activeFile?.id == fileId) {
            runCatching { exo.setVideoSurfaceView(surfaceView) }
        }
    }

    fun detachSurfaceView(surfaceView: SurfaceView) {
        if (attachedSurfaceView === surfaceView) {
            runCatching { player?.clearVideoSurfaceView(surfaceView) }
            attachedSurfaceView = null
            attachedSurfaceFileId = null
        }
    }

    fun pause() {
        player?.playWhenReady = false
        watchdogJob?.cancel()
    }

    fun resume() {
        val exo = player ?: return
        if (exo.playbackState == Player.STATE_ENDED) {
            exo.seekTo(0L)
        }
        exo.playWhenReady = true
        scheduleBlackFrameWatchdog()
    }

    fun togglePlayPause(): Boolean {
        val exo = player ?: return false
        return if (exo.isPlaying || (exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING)) {
            pause()
            false
        } else {
            resume()
            true
        }
    }

    fun seekTo(positionMs: Int) {
        val exo = player ?: return
        val maxDur = durationMs.takeIf { it > 0 }?.toLong() ?: Long.MAX_VALUE
        exo.seekTo(positionMs.toLong().coerceIn(0L, maxDur))
    }

    fun setLooping(loop: Boolean) {
        desiredLooping = loop
        player?.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        desiredSpeed = clamped
        player?.playbackParameters = PlaybackParameters(clamped)
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        desiredVolume = clamped
        player?.volume = clamped
    }

    fun release() {
        watchdogJob?.cancel()
        watchdogJob = null
        activeFile = null
        activeListener = null
        firstFrameRendered = false
        currentVideoWidth = 0
        currentVideoHeight = 0
        usingSoftwareDecoder = false
        releasePlayerOnly()
    }

    private fun releasePlayerOnly() {
        val exo = player ?: return
        player = null
        val sv = attachedSurfaceView
        if (sv != null) {
            runCatching { exo.clearVideoSurfaceView(sv) }
        }
        runCatching { exo.release() }
        wasLastPlayerSoftware = false
    }

    private fun bindSurfaceIfMatching(exo: ExoPlayer, fileId: String) {
        val sv = attachedSurfaceView ?: return
        if (attachedSurfaceFileId == fileId || attachedSurfaceFileId.isNullOrBlank()) {
            runCatching { exo.setVideoSurfaceView(sv) }
        }
    }

    private fun buildExoPlayer(ctx: Context, preferSoftware: Boolean, lowRam: Boolean): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(ctx)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(
                if (preferSoftware) SoftwarePreferredCodecSelector else MediaCodecSelector.DEFAULT
            )

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 2_500,
                /* maxBufferMs = */ if (lowRam) 8_000 else 15_000,
                /* bufferForPlaybackMs = */ 400,
                /* bufferForPlaybackAfterRebufferMs = */ 900
            )
            .build()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(ctx, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, /* handleAudioFocus = */ false)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
            .build()
            .also { exo ->
                exo.addListener(playerListener)
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val file = activeFile ?: return
            val exo = player ?: return
            when (playbackState) {
                Player.STATE_READY -> {
                    activeListener?.onVideoPrepared(file.id, durationMs, exo.isPlaying || exo.playWhenReady)
                    if (exo.playWhenReady) {
                        scheduleBlackFrameWatchdog()
                    }
                }
                Player.STATE_ENDED -> {
                    watchdogJob?.cancel()
                    activeListener?.onVideoEnded(file.id)
                }
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val file = activeFile ?: return
            activeListener?.onVideoPlayingChanged(file.id, isPlaying)
            if (isPlaying && !firstFrameRendered) {
                scheduleBlackFrameWatchdog()
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val file = activeFile ?: return
            if (videoSize.width > 0 && videoSize.height > 0) {
                val displayWidth = (videoSize.width * videoSize.pixelWidthHeightRatio)
                    .toInt()
                    .coerceAtLeast(1)
                currentVideoWidth = displayWidth
                currentVideoHeight = videoSize.height
                activeListener?.onVideoSizeChanged(file.id, displayWidth, videoSize.height)
                if (!firstFrameRendered) {
                    scheduleBlackFrameWatchdog()
                }
            }
        }

        override fun onRenderedFirstFrame() {
            val file = activeFile ?: return
            firstFrameRendered = true
            watchdogJob?.cancel()
            watchdogJob = null
            activeListener?.onFirstFrameRendered(file.id)
        }

        override fun onPlayerError(error: PlaybackException) {
            val file = activeFile ?: return
            val ctx = activeContext
            val scope = activeScope
            val listener = activeListener ?: return

            if (!usingSoftwareDecoder && ctx != null && scope != null && isRecoverableDecoderError(error)) {
                retryWithSoftwareDecoder(ctx, scope, file, listener)
                return
            }

            val missing = error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
            val msg = when {
                missing -> "File is no longer available on storage."
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                    "This video codec isn't supported on this device. Open in another player or convert to MP4."
                else -> error.localizedMessage ?: "Unable to play this video format in-app."
            }
            watchdogJob?.cancel()
            listener.onVideoError(file.id, msg, isMissingFile = missing)
        }
    }

    private fun scheduleBlackFrameWatchdog() {
        if (firstFrameRendered || usingSoftwareDecoder) return
        val file = activeFile ?: return
        val ctx = activeContext ?: return
        val scope = activeScope ?: return
        val listener = activeListener ?: return
        if (watchdogJob?.isActive == true) return

        val startPos = currentPositionMs
        watchdogJob = scope.launch {
            delay(1500L)
            val exo = player ?: return@launch
            if (activeFile?.id != file.id || firstFrameRendered || usingSoftwareDecoder) return@launch
            val hasSurface = attachedSurfaceView?.holder?.surface?.isValid == true
            val advancedMs = currentPositionMs - startPos
            if (hasSurface && exo.isPlaying && currentVideoWidth > 0 && currentVideoHeight > 0 && advancedMs >= 500) {
                // Hardware decoder accepted the stream and is playing audio, but never produced a visible frame.
                // Automatically switch to the software video decoder (exact Files by Google fallback).
                retryWithSoftwareDecoder(ctx, scope, file, listener)
            }
        }
    }

    private fun retryWithSoftwareDecoder(
        ctx: Context,
        scope: CoroutineScope,
        file: ManagedFile,
        listener: Listener
    ) {
        val resumePos = currentPositionMs
        play(
            ctx = ctx,
            scope = scope,
            file = file,
            initialSeekMs = resumePos,
            looping = desiredLooping,
            speed = desiredSpeed,
            volume = desiredVolume,
            lowRam = isLowRam,
            listener = listener,
            forceSoftwareDecoder = true
        )
    }

    private fun isRecoverableDecoderError(error: PlaybackException): Boolean {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true
            else -> false
        }
    }

    private fun resolveVideoUri(ctx: Context, file: ManagedFile): Uri? {
        for (path in FileUtils.candidateLocalPaths(file)) {
            val disk = File(path)
            if (disk.exists() && disk.isFile && disk.length() > 0L) {
                return Uri.fromFile(disk)
            }
        }
        val mediaUri = file.mediaContentUri.takeIf { it.startsWith("content://") }
        if (mediaUri != null) {
            return runCatching { Uri.parse(mediaUri) }.getOrNull()
        }
        val fallbackUri = file.uriString.takeIf { it.startsWith("content://") || it.startsWith("file://") }
        if (fallbackUri != null) {
            return runCatching { Uri.parse(fallbackUri) }.getOrNull()
        }
        return null
    }

    /**
     * Prefers software video decoders (c2.android.* / OMX.google.* / isSoftwareOnly) when a hardware decoder
     * rejects or drops frames for high-resolution (1440×2560, 4K), 10-bit HDR, or vendor-quirky MP4 files.
     */
    private object SoftwarePreferredCodecSelector : MediaCodecSelector {
        private val softwareCodecNames: Set<String> by lazy {
            runCatching {
                MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
                    .filter { info -> !info.isEncoder && isSoftwareCodecInfo(info) }
                    .map { it.name.lowercase(Locale.ROOT) }
                    .toSet()
            }.getOrDefault(emptySet())
        }

        private fun isSoftwareCodecInfo(info: MediaCodecInfo): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (info.isSoftwareOnly) return true
                if (!info.isHardwareAccelerated) return true
            }
            val n = info.name.lowercase(Locale.ROOT)
            return n.startsWith("c2.android.") ||
                n.startsWith("omx.google.") ||
                n.contains(".sw.") ||
                n.contains("ffmpeg")
        }

        override fun getDecoderInfos(
            mimeType: String,
            requiresSecureDecoder: Boolean,
            requiresTunnelingDecoder: Boolean
        ) = MediaCodecSelector.DEFAULT
            .getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            .let { list ->
                if (!mimeType.startsWith("video/") || list.size <= 1) {
                    list
                } else {
                    val (sw, hw) = list.partition { info ->
                        val lower = info.name.lowercase(Locale.ROOT)
                        info.softwareOnly ||
                            lower in softwareCodecNames ||
                            lower.startsWith("c2.android.") ||
                            lower.startsWith("omx.google.")
                    }
                    if (sw.isNotEmpty()) sw + hw else list
                }
            }
    }
}
