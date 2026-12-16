package com.example.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.LruCache
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import com.example.model.ManagedFile
import com.example.ui.components.loadVideoCoverThumbnail
import com.example.ui.components.peekFullVideoCoverFromMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class ReverbPresetOption(val label: String, val preset: Short) {
    NONE("Off", PresetReverb.PRESET_NONE),
    SMALL_ROOM("Small Room", PresetReverb.PRESET_SMALLROOM),
    MIDDLE_ROOM("Middle Room", PresetReverb.PRESET_MEDIUMROOM),
    LARGE_ROOM("Large Room", PresetReverb.PRESET_LARGEROOM),
    MEDIUM_HALL("Medium Hall", PresetReverb.PRESET_MEDIUMHALL),
    LARGE_HALL("Large Hall", PresetReverb.PRESET_LARGEHALL),
    PLATE("Plate", PresetReverb.PRESET_PLATE),
    VOCALS("Vocals", PresetReverb.PRESET_MEDIUMROOM)
}

enum class PlaybackPlayMode(val label: String) {
    OFF("Off"),
    LOOP_ONE("Loop"),
    FOLLOW_ORDER("Order"),
    SHUFFLE("Shuffle");

    fun next(): PlaybackPlayMode = when (this) {
        OFF -> LOOP_ONE
        LOOP_ONE -> FOLLOW_ORDER
        FOLLOW_ORDER -> SHUFFLE
        SHUFFLE -> OFF
    }
}

data class EqBandUi(
    val index: Short,
    val centerFreqHz: Int,
    val label: String,
    val levelMb: Short
)

data class AudioPlaybackState(
    val currentFile: ManagedFile? = null,
    val playlist: List<ManagedFile> = emptyList(),
    val activeQueueTitle: String = "All Tracks",
    val playMode: PlaybackPlayMode = PlaybackPlayMode.FOLLOW_ORDER,
    val isVideo: Boolean = false,
    val isFirstVideoFrameRendered: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val backgroundVideoPlay: Boolean = false,
    val autoScrollVideo: Boolean = false,
    val isPrepared: Boolean = false,
    val isPlaying: Boolean = false,
    val isLooping: Boolean = false,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val durationMs: Int = 0,
    val positionMs: Int = 0,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArt: Bitmap? = null,
    val errorMessage: String? = null,
    // EQ Tab state
    val eqEnabled: Boolean = false,
    val eqSupported: Boolean = true,
    val bands: List<EqBandUi> = defaultPlaceholderBands(),
    val minLevelMb: Short = -1500,
    val maxLevelMb: Short = 1500,
    val presetNames: List<String> = listOf("Custom", "Normal", "Classical", "Dance", "Flat", "Folk", "Heavy Metal", "Hip Hop", "Jazz", "Pop", "Rock"),
    val selectedPresetIndex: Int = 0, // 0 = Custom
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Float = 0.25f, // 0f..1f
    val virtualizerEnabled: Boolean = false,
    val virtualizerStrength: Float = 0.25f, // 0f..1f
    // VOL Tab state
    val systemVolumePercent: Float = 0.6f, // 0f..1f
    val amplifierEnabled: Boolean = false,
    val amplifierPercent: Float = 0.06f, // 0f..1f
    val reverbPreset: ReverbPresetOption = ReverbPresetOption.NONE,
    val balanceEnabled: Boolean = false,
    val leftBalance: Float = 1.0f, // 0f..1f
    val rightBalance: Float = 1.0f // 0f..1f
)

private fun defaultPlaceholderBands(): List<EqBandUi> = listOf(
    EqBandUi(0, 60, "60", 0),
    EqBandUi(1, 230, "230", 0),
    EqBandUi(2, 910, "910", 0),
    EqBandUi(3, 3600, "3.6k", 0),
    EqBandUi(4, 14000, "14k", 0)
)

object AudioPlaybackController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var mediaPlayer: MediaPlayer? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var presetReverb: PresetReverb? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    private var positionJob: Job? = null
    private var metaJob: Job? = null
    private var prepareJob: Job? = null
    private var starToggleHandler: ((ManagedFile) -> Unit)? = null
    private var currentSurfaceHolder: SurfaceHolder? = null
    private var currentSurfaceFileId: String? = null
    private var attachedSurfacePlayer: MediaPlayer? = null
    private var attachedSurfaceHolder: SurfaceHolder? = null
    private var cachedMaxMusicVolume: Int = 15

    private val playbackGeneration = AtomicLong(0L)
    private val playerReleaseExecutor = Executors.newSingleThreadExecutor()

    private data class CachedAudioMeta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val art: Bitmap?
    )
    private val audioMetaCache = LruCache<String, CachedAudioMeta>(48)

    private val customSavedLevels = ShortArray(5) { 0 }
    private val shuffleHistory = ArrayDeque<String>()

    private var playbackPrefs: android.content.SharedPreferences? = null
    private var prefetchJob: Job? = null

    fun init(context: Context) {
        if (appContext == null) {
            val appCtx = context.applicationContext
            appContext = appCtx
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            cachedMaxMusicVolume = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
            val prefs = appCtx.getSharedPreferences("nantez_playback_prefs", Context.MODE_PRIVATE)
            playbackPrefs = prefs
            val savedMode = runCatching {
                PlaybackPlayMode.valueOf(prefs.getString("play_mode", PlaybackPlayMode.FOLLOW_ORDER.name) ?: PlaybackPlayMode.FOLLOW_ORDER.name)
            }.getOrDefault(PlaybackPlayMode.FOLLOW_ORDER)
            val savedAutoScroll = prefs.getBoolean("video_auto_scroll", false)
            _state.update {
                it.copy(
                    playMode = savedMode,
                    isLooping = savedMode == PlaybackPlayMode.LOOP_ONE,
                    autoScrollVideo = savedAutoScroll
                )
            }
            refreshSystemVolume()
        }
    }

    private fun isPlayableMedia(file: ManagedFile): Boolean = file.sizeBytes > 0L

    fun setStarToggleHandler(handler: ((ManagedFile) -> Unit)?) {
        starToggleHandler = handler
    }

    fun toggleCurrentStar() {
        val cur = _state.value.currentFile ?: return
        val toggled = cur.copy(isStarred = !cur.isStarred)
        _state.update { st ->
            st.copy(
                currentFile = if (st.currentFile?.id == cur.id) toggled else st.currentFile,
                playlist = st.playlist.map { if (it.id == cur.id) toggled else it }
            )
        }
        starToggleHandler?.invoke(cur)
        appContext?.let { syncForegroundService(it) }
    }

    fun syncStarredState(starredIds: Set<String>) {
        val cur = _state.value.currentFile ?: return
        val nowStarred = starredIds.contains(cur.id)
        if (nowStarred != cur.isStarred) {
            val updated = cur.copy(isStarred = nowStarred)
            _state.update { st ->
                st.copy(
                    currentFile = if (st.currentFile?.id == cur.id) updated else st.currentFile,
                    playlist = st.playlist.map { if (it.id == cur.id) updated else it }
                )
            }
            appContext?.let { syncForegroundService(it) }
        }
    }

    fun refreshSystemVolume() {
        val ctx = appContext ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = cachedMaxMusicVolume.coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        _state.update { it.copy(systemVolumePercent = cur.toFloat() / max.toFloat()) }
    }

    fun setSystemVolumePercent(percent: Float) {
        val ctx = appContext ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val clamped = percent.coerceIn(0f, 1f)
        val max = cachedMaxMusicVolume.coerceAtLeast(1)
        val targetStep = kotlin.math.round(clamped * max).toInt().coerceIn(0, max)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0) }
        _state.update { it.copy(systemVolumePercent = clamped) }
    }

    fun playAudio(
        context: Context,
        file: ManagedFile,
        playlist: List<ManagedFile>,
        queueTitle: String = "All Tracks"
    ) {
        init(context)
        val validPool = playlist.filter(::isPlayableMedia)
        val normalizedList = if (validPool.isNotEmpty()) validPool else listOf(file).filter(::isPlayableMedia)
        if (normalizedList.isEmpty()) return
        val targetFile = if (isPlayableMedia(file)) file else normalizedList.first()

        val current = _state.value.currentFile
        if (current?.id == targetFile.id && !_state.value.isVideo && mediaPlayer != null && _state.value.errorMessage == null) {
            _state.update {
                it.copy(
                    playlist = normalizedList,
                    activeQueueTitle = queueTitle
                )
            }
            refreshSystemVolume()
            return
        }

        if (_state.value.activeQueueTitle != queueTitle) {
            shuffleHistory.clear()
        }
        val audioLoop = _state.value.playMode == PlaybackPlayMode.LOOP_ONE
        _state.update { it.copy(isLooping = audioLoop) }
        startTrackInternal(context.applicationContext, targetFile, normalizedList, queueTitle, isVideo = false, initialCover = null)
    }

    fun playVideo(
        context: Context,
        file: ManagedFile,
        playlist: List<ManagedFile>,
        queueTitle: String = "Videos",
        initialCover: Bitmap? = null
    ) {
        init(context)
        val validPool = playlist.filter(::isPlayableMedia)
        val normalizedList = if (validPool.isNotEmpty()) validPool else listOf(file).filter(::isPlayableMedia)
        if (normalizedList.isEmpty()) return
        val targetFile = if (isPlayableMedia(file)) file else normalizedList.first()

        val current = _state.value.currentFile
        val cover = initialCover?.takeIf { maxOf(it.width, it.height) >= 320 }
            ?: peekFullVideoCoverFromMemory(targetFile)
        if (current?.id == targetFile.id && _state.value.isVideo && mediaPlayer != null && _state.value.errorMessage == null) {
            _state.update { st ->
                st.copy(
                    playlist = normalizedList,
                    activeQueueTitle = queueTitle,
                    albumArt = st.albumArt ?: cover
                )
            }
            refreshSystemVolume()
            return
        }
        if (!_state.value.isVideo) {
            _state.update { it.copy(isLooping = false) }
        }
        startTrackInternal(context.applicationContext, targetFile, normalizedList, queueTitle, isVideo = true, initialCover = cover)
        prefetchAdjacentVideos(context.applicationContext, normalizedList, targetFile.id)
    }

    private fun prefetchAdjacentVideos(ctx: Context, list: List<ManagedFile>, currentId: String) {
        prefetchJob?.cancel()
        val idx = list.indexOfFirst { it.id == currentId }
        if (idx < 0 || list.size <= 1) return
        val adjacent = listOfNotNull(
            list.getOrNull(idx + 1),
            list.getOrNull(idx - 1)
        )
        prefetchJob = scope.launch(Dispatchers.IO) {
            for (item in adjacent) {
                if (peekFullVideoCoverFromMemory(item) == null && isPlayableMedia(item)) {
                    loadVideoCoverThumbnail(ctx, item, maxDimPx = 640, forFullscreen = true)
                }
            }
        }
    }

    fun attachVideoSurface(fileId: String, holder: SurfaceHolder) {
        currentSurfaceHolder = holder
        currentSurfaceFileId = fileId
        val st = _state.value
        val player = mediaPlayer ?: return
        if (st.isVideo && st.currentFile?.id == fileId) {
            if (attachedSurfacePlayer === player && attachedSurfaceHolder === holder) return
            val attached = runCatching {
                player.setDisplay(holder)
                true
            }.getOrDefault(false)
            if (attached) {
                attachedSurfacePlayer = player
                attachedSurfaceHolder = holder
            }
        }
    }

    fun detachVideoSurface(holder: SurfaceHolder) {
        if (currentSurfaceHolder === holder) {
            currentSurfaceHolder = null
        }
        if (attachedSurfaceHolder === holder) {
            attachedSurfaceHolder = null
            attachedSurfacePlayer = null
            runCatching { mediaPlayer?.setDisplay(null) }
        }
    }

    fun setVideoAutoScroll(enabled: Boolean) {
        _state.update { it.copy(autoScrollVideo = enabled) }
        playbackPrefs?.edit()?.putBoolean("video_auto_scroll", enabled)?.apply()
    }

    fun setBackgroundVideoPlay(enabled: Boolean) {
        _state.update { it.copy(backgroundVideoPlay = enabled) }
    }

    fun setVideoLooping(loop: Boolean) {
        _state.update { it.copy(isLooping = loop) }
        if (_state.value.isPrepared) {
            runCatching { mediaPlayer?.isLooping = loop }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _state.update { it.copy(playbackSpeed = speed) }
        val player = mediaPlayer
        if (player != null && _state.value.isPrepared) {
            runCatching {
                val params = player.playbackParams ?: PlaybackParams()
                player.playbackParams = params.setSpeed(speed)
                if (!_state.value.isPlaying) {
                    player.pause()
                }
            }
        }
        appContext?.let { syncForegroundService(it) }
    }

    fun onLeftPreviewRoute() {
        val st = _state.value
        if (st.currentFile != null && st.isVideo && !st.backgroundVideoPlay) {
            stopAndDismiss()
        }
    }

    private fun startTrackInternal(
        ctx: Context,
        file: ManagedFile,
        playlist: List<ManagedFile>,
        queueTitle: String = _state.value.activeQueueTitle,
        isVideo: Boolean = _state.value.isVideo,
        initialCover: Bitmap? = null
    ) {
        val gen = playbackGeneration.incrementAndGet()
        prepareJob?.cancel()
        releasePlayerAndEffects(bumpGeneration = false)
        refreshSystemVolume()

        val fallbackTitle = file.name.substringBeforeLast('.').ifBlank { file.name }
        val cachedAudioMeta = if (!isVideo) audioMetaCache.get(file.id) else null
        val immediateArt = if (isVideo) {
            initialCover?.takeIf { maxOf(it.width, it.height) >= 320 } ?: peekFullVideoCoverFromMemory(file)
        } else {
            cachedAudioMeta?.art
        }

        _state.update {
            it.copy(
                currentFile = file,
                playlist = playlist,
                activeQueueTitle = queueTitle,
                isVideo = isVideo,
                isFirstVideoFrameRendered = false,
                videoWidth = immediateArt?.width ?: 0,
                videoHeight = immediateArt?.height ?: 0,
                isPrepared = false,
                isPlaying = false,
                durationMs = 0,
                positionMs = 0,
                title = cachedAudioMeta?.title?.takeIf { s -> s.isNotBlank() } ?: fallbackTitle,
                artist = cachedAudioMeta?.artist.orEmpty(),
                album = cachedAudioMeta?.album.orEmpty(),
                albumArt = immediateArt,
                errorMessage = null
            )
        }

        val mp = MediaPlayer()
        mediaPlayer = mp

        if (isVideo) {
            mp.setOnInfoListener { player, what, _ ->
                if (playbackGeneration.get() == gen && mediaPlayer === player &&
                    what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START
                ) {
                    _state.update { it.copy(isFirstVideoFrameRendered = true) }
                }
                false
            }
            mp.setOnVideoSizeChangedListener { player, width, height ->
                if (playbackGeneration.get() == gen && mediaPlayer === player && width > 0 && height > 0) {
                    _state.update { it.copy(videoWidth = width, videoHeight = height) }
                }
            }
        }

        mp.setOnPreparedListener { player ->
            if (playbackGeneration.get() != gen || mediaPlayer !== player) return@setOnPreparedListener
            if (!isVideo) {
                attachAudioEffects(player.audioSessionId)
            } else {
                val holder = currentSurfaceHolder
                if (holder != null && currentSurfaceFileId == file.id &&
                    (attachedSurfacePlayer !== player || attachedSurfaceHolder !== holder)
                ) {
                    if (runCatching { player.setDisplay(holder); true }.getOrDefault(false)) {
                        attachedSurfacePlayer = player
                        attachedSurfaceHolder = holder
                    }
                }
            }
            applyEffectiveVolume(ducked = false)
            runCatching { player.isLooping = _state.value.isLooping }
            val speed = _state.value.playbackSpeed
            if (speed != 1.0f) {
                runCatching {
                    val params = player.playbackParams ?: PlaybackParams()
                    player.playbackParams = params.setSpeed(speed)
                }
            }
            runCatching {
                player.start()
                _state.update {
                    it.copy(
                        isPrepared = true,
                        isPlaying = true,
                        durationMs = player.duration.coerceAtLeast(0),
                        positionMs = 0,
                        errorMessage = null
                    )
                }
                startPositionTicker()
                syncForegroundService(ctx)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isPrepared = false,
                        isPlaying = false,
                        errorMessage = err.message ?: "Playback could not start."
                    )
                }
            }
        }

        mp.setOnCompletionListener { player ->
            if (playbackGeneration.get() != gen || mediaPlayer !== player) return@setOnCompletionListener
            val st = _state.value
            if (st.isVideo) {
                if (st.isLooping) return@setOnCompletionListener
                if (st.autoScrollVideo) {
                    val list = st.playlist.filter(::isPlayableMedia)
                    val idx = list.indexOfFirst { it.id == file.id }
                    if (idx in 0 until list.lastIndex) {
                        startTrackInternal(ctx, list[idx + 1], list, st.activeQueueTitle, isVideo = true)
                        prefetchAdjacentVideos(ctx, list, list[idx + 1].id)
                        return@setOnCompletionListener
                    }
                }
                _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                stopPositionTicker()
                syncForegroundService(ctx)
                return@setOnCompletionListener
            }

            val list = st.playlist.filter(::isPlayableMedia)
            when (st.playMode) {
                PlaybackPlayMode.LOOP_ONE -> return@setOnCompletionListener
                PlaybackPlayMode.OFF -> {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                    stopPositionTicker()
                    syncForegroundService(ctx)
                }
                PlaybackPlayMode.FOLLOW_ORDER -> {
                    val idx = list.indexOfFirst { it.id == file.id }
                    if (idx in 0 until list.lastIndex) {
                        recordShuffleHistory(file.id)
                        startTrackInternal(ctx, list[idx + 1], list, st.activeQueueTitle, isVideo = false)
                    } else {
                        _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                        stopPositionTicker()
                        syncForegroundService(ctx)
                    }
                }
                PlaybackPlayMode.SHUFFLE -> {
                    val candidates = list.filter { it.id != file.id }
                    if (candidates.isNotEmpty()) {
                        recordShuffleHistory(file.id)
                        val pick = candidates.random()
                        startTrackInternal(ctx, pick, list, st.activeQueueTitle, isVideo = false)
                    } else if (list.isNotEmpty()) {
                        runCatching {
                            player.seekTo(0)
                            player.start()
                            _state.update { it.copy(isPlaying = true, positionMs = 0) }
                        }
                    } else {
                        _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                        stopPositionTicker()
                        syncForegroundService(ctx)
                    }
                }
            }
        }

        mp.setOnErrorListener { player, what, extra ->
            if (playbackGeneration.get() == gen && mediaPlayer === player) {
                stopPositionTicker()
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isPrepared = false,
                        errorMessage = "Unsupported media codec or stream error ($what / $extra). Try converting format or opening externally."
                    )
                }
                syncForegroundService(ctx)
            }
            true
        }

        prepareJob = scope.launch(Dispatchers.IO) {
            val boundOk = runCatching {
                if (playbackGeneration.get() != gen || mediaPlayer !== mp) return@runCatching false
                mp.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(if (isVideo) AudioAttributes.CONTENT_TYPE_MOVIE else AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                bindAudioDataSource(ctx, mp, file)
                true
            }
            if (boundOk.isFailure) {
                val err = boundOk.exceptionOrNull()
                if (err !is kotlinx.coroutines.CancellationException) {
                    withContext(Dispatchers.Main.immediate) {
                        if (playbackGeneration.get() == gen && mediaPlayer === mp) {
                            _state.update {
                                it.copy(
                                    isPrepared = false,
                                    isPlaying = false,
                                    errorMessage = err?.message ?: "Unable to load ${file.name} for playback."
                                )
                            }
                        }
                    }
                }
                return@launch
            }
            if (boundOk.getOrDefault(false) != true) return@launch

            withContext(Dispatchers.Main.immediate) {
                if (playbackGeneration.get() != gen || mediaPlayer !== mp) {
                    return@withContext
                }
                runCatching {
                    if (isVideo) {
                        val holder = currentSurfaceHolder
                        if (holder != null && currentSurfaceFileId == file.id &&
                            (attachedSurfacePlayer !== mp || attachedSurfaceHolder !== holder)
                        ) {
                            if (runCatching { mp.setDisplay(holder); true }.getOrDefault(false)) {
                                attachedSurfacePlayer = mp
                                attachedSurfaceHolder = holder
                            }
                        }
                    }
                    mp.prepareAsync()
                }.onFailure { e ->
                    if (playbackGeneration.get() == gen && mediaPlayer === mp) {
                        _state.update {
                            it.copy(
                                isPrepared = false,
                                isPlaying = false,
                                errorMessage = e.message ?: "Unable to load ${file.name} for playback."
                            )
                        }
                    }
                }
            }
        }

        // Load artwork/metadata asynchronously AFTER prepareAsync so playback starts without I/O contention
        metaJob?.cancel()
        if (isVideo) {
            if (immediateArt == null) {
                metaJob = scope.launch(Dispatchers.IO) {
                    val cover = loadVideoCoverThumbnail(ctx, file, maxDimPx = 640, forFullscreen = true)
                    if (cover != null && _state.value.currentFile?.id == file.id) {
                        _state.update { cur ->
                            cur.copy(
                                albumArt = cover,
                                videoWidth = if (cur.videoWidth > 0) cur.videoWidth else cover.width,
                                videoHeight = if (cur.videoHeight > 0) cur.videoHeight else cover.height
                            )
                        }
                        syncForegroundService(ctx)
                    }
                }
            }
        } else if (cachedAudioMeta == null) {
            metaJob = scope.launch(Dispatchers.IO) {
                delay(20L)
                val meta = extractAudioMetaLowRam(ctx, file)
                audioMetaCache.put(file.id, meta)
                if (_state.value.currentFile?.id == file.id) {
                    _state.update { cur ->
                        cur.copy(
                            title = meta.title?.takeIf { s -> s.isNotBlank() } ?: cur.title,
                            artist = meta.artist.orEmpty(),
                            album = meta.album.orEmpty(),
                            albumArt = meta.art
                        )
                    }
                    syncForegroundService(ctx)
                }
            }
        }
    }

    fun togglePlayPause() {
        val player = mediaPlayer ?: return
        if (!_state.value.isPrepared) return
        val ctx = appContext ?: return
        runCatching {
            if (player.isPlaying) {
                player.pause()
                stopPositionTicker()
                _state.update { it.copy(isPlaying = false) }
            } else {
                val dur = _state.value.durationMs
                if (dur > 0 && _state.value.positionMs >= dur - 250) {
                    player.seekTo(0)
                    _state.update { it.copy(positionMs = 0) }
                }
                player.start()
                _state.update { it.copy(isPlaying = true) }
                startPositionTicker()
            }
            syncForegroundService(ctx)
        }
    }

    fun pause() {
        val player = mediaPlayer ?: return
        if (_state.value.isPrepared && runCatching { player.isPlaying }.getOrDefault(false)) {
            runCatching { player.pause() }
            stopPositionTicker()
            _state.update { it.copy(isPlaying = false) }
            appContext?.let { syncForegroundService(it) }
        }
    }

    fun seekTo(targetMs: Int) {
        val player = mediaPlayer ?: return
        if (!_state.value.isPrepared) return
        val clamped = targetMs.coerceIn(0, _state.value.durationMs.coerceAtLeast(0))
        runCatching {
            player.seekTo(clamped)
            _state.update { it.copy(positionMs = clamped) }
            appContext?.let { syncForegroundService(it) }
        }
    }

    fun seekBy(deltaMs: Int) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun playNext() {
        val ctx = appContext ?: return
        val st = _state.value
        val cur = st.currentFile ?: return
        val list = st.playlist.filter(::isPlayableMedia)
        if (list.isEmpty()) return

        if (st.isVideo) {
            val idx = list.indexOfFirst { it.id == cur.id }
            val nextFile = when {
                idx in 0 until list.lastIndex -> list[idx + 1]
                list.size > 1 -> list.first()
                else -> null
            }
            if (nextFile != null) {
                if (currentSurfaceFileId != null) currentSurfaceFileId = nextFile.id
                startTrackInternal(ctx, nextFile, list, st.activeQueueTitle, isVideo = true)
                prefetchAdjacentVideos(ctx, list, nextFile.id)
            } else {
                seekTo(0)
            }
            return
        }

        if (st.playMode == PlaybackPlayMode.SHUFFLE && list.size > 1) {
            val candidates = list.filter { it.id != cur.id }
            val pick = (candidates.ifEmpty { list }).random()
            recordShuffleHistory(cur.id)
            startTrackInternal(ctx, pick, list, st.activeQueueTitle, isVideo = false)
            return
        }

        val idx = list.indexOfFirst { it.id == cur.id }
        if (idx in 0 until list.lastIndex) {
            recordShuffleHistory(cur.id)
            startTrackInternal(ctx, list[idx + 1], list, st.activeQueueTitle, isVideo = false)
        } else if (list.size > 1) {
            recordShuffleHistory(cur.id)
            startTrackInternal(ctx, list.first(), list, st.activeQueueTitle, isVideo = false)
        } else {
            seekTo(0)
        }
    }

    fun playPrevious() {
        val ctx = appContext ?: return
        val st = _state.value
        val cur = st.currentFile ?: return
        val list = st.playlist.filter(::isPlayableMedia)
        if (list.isEmpty()) return

        if (st.isVideo) {
            val idx = list.indexOfFirst { it.id == cur.id }
            val prevFile = when {
                idx > 0 -> list[idx - 1]
                list.size > 1 -> list.last()
                else -> null
            }
            if (prevFile != null) {
                if (currentSurfaceFileId != null) currentSurfaceFileId = prevFile.id
                startTrackInternal(ctx, prevFile, list, st.activeQueueTitle, isVideo = true)
                prefetchAdjacentVideos(ctx, list, prevFile.id)
            } else {
                seekTo(0)
            }
            return
        }

        if (st.playMode == PlaybackPlayMode.SHUFFLE) {
            while (shuffleHistory.isNotEmpty()) {
                val prevId = shuffleHistory.removeLast()
                val prevTrack = list.firstOrNull { it.id == prevId }
                if (prevTrack != null && prevTrack.id != cur.id) {
                    startTrackInternal(ctx, prevTrack, list, st.activeQueueTitle, isVideo = false)
                    return
                }
            }
        }

        val idx = list.indexOfFirst { it.id == cur.id }
        when {
            idx > 0 -> startTrackInternal(ctx, list[idx - 1], list, st.activeQueueTitle, isVideo = false)
            list.size > 1 -> startTrackInternal(ctx, list.last(), list, st.activeQueueTitle, isVideo = false)
            else -> seekTo(0)
        }
    }

    fun cyclePlayMode() {
        val nextMode = _state.value.playMode.next()
        val loopSingle = nextMode == PlaybackPlayMode.LOOP_ONE
        _state.update { it.copy(playMode = nextMode, isLooping = loopSingle) }
        playbackPrefs?.edit()?.putString("play_mode", nextMode.name)?.apply()
        if (_state.value.isPrepared) {
            runCatching { mediaPlayer?.isLooping = loopSingle }
        }
    }

    fun toggleLoop() {
        cyclePlayMode()
    }

    private fun recordShuffleHistory(id: String) {
        if (shuffleHistory.lastOrNull() == id) return
        shuffleHistory.addLast(id)
        while (shuffleHistory.size > 50) shuffleHistory.removeFirst()
    }

    fun toggleMute() {
        val next = !_state.value.isMuted
        _state.update { it.copy(isMuted = next) }
        applyEffectiveVolume(ducked = false)
    }

    fun cycleSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val cur = _state.value.playbackSpeed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - cur) < 0.05f }
        val next = speeds[(idx + 1) % speeds.size]
        setPlaybackSpeed(next)
    }

    // --- 5-Band Equalizer & Audio Effects ---

    fun setEqEnabled(enabled: Boolean) {
        _state.update { it.copy(eqEnabled = enabled) }
        runCatching { equalizer?.enabled = enabled }
    }

    fun setBandLevel(bandIndex: Short, levelMb: Short) {
        val min = _state.value.minLevelMb
        val max = _state.value.maxLevelMb
        val clamped = levelMb.toInt().coerceIn(min.toInt(), max.toInt()).toShort()

        if (bandIndex.toInt() in customSavedLevels.indices) {
            customSavedLevels[bandIndex.toInt()] = clamped
        }

        _state.update { st ->
            st.copy(
                selectedPresetIndex = 0, // switches to Custom
                bands = st.bands.map { band ->
                    if (band.index == bandIndex) band.copy(levelMb = clamped) else band
                }
            )
        }

        runCatching {
            equalizer?.let { eq ->
                if (!eq.enabled) {
                    eq.enabled = true
                    _state.update { it.copy(eqEnabled = true) }
                }
                eq.setBandLevel(bandIndex, clamped)
            }
        }
    }

    fun selectPreset(presetIdx: Int) {
        val eq = equalizer
        if (presetIdx == 0 || eq == null) {
            // Custom preset
            _state.update { st ->
                val updated = st.bands.mapIndexed { idx, band ->
                    val lvl = customSavedLevels.getOrElse(idx) { band.levelMb }
                    runCatching { eq?.setBandLevel(band.index, lvl) }
                    band.copy(levelMb = lvl)
                }
                st.copy(selectedPresetIndex = 0, bands = updated)
            }
            return
        }

        val nativeIdx = (presetIdx - 1).toShort()
        runCatching {
            if (nativeIdx in 0 until eq.numberOfPresets) {
                if (!eq.enabled) {
                    eq.enabled = true
                }
                eq.usePreset(nativeIdx)
                val updated = _state.value.bands.map { band ->
                    band.copy(levelMb = eq.getBandLevel(band.index))
                }
                _state.update {
                    it.copy(
                        eqEnabled = true,
                        selectedPresetIndex = presetIdx,
                        bands = updated
                    )
                }
            }
        }
    }

    fun saveCurrentAsCustomPreset() {
        _state.value.bands.forEachIndexed { idx, band ->
            if (idx in customSavedLevels.indices) {
                customSavedLevels[idx] = band.levelMb
            }
        }
        _state.update { it.copy(selectedPresetIndex = 0) }
    }

    fun resetCustomFlat() {
        customSavedLevels.fill(0)
        _state.update { st ->
            val updated = st.bands.map { band ->
                runCatching { equalizer?.setBandLevel(band.index, 0) }
                band.copy(levelMb = 0)
            }
            st.copy(selectedPresetIndex = 0, bands = updated)
        }
    }

    fun setBassBoostEnabled(enabled: Boolean) {
        _state.update { it.copy(bassBoostEnabled = enabled) }
        runCatching {
            bassBoost?.enabled = enabled
            if (enabled) bassBoost?.setStrength((_state.value.bassBoostStrength * 1000f).toInt().toShort())
        }
    }

    fun setBassBoostStrength(strength: Float) {
        val clamped = strength.coerceIn(0f, 1f)
        val shouldEnable = clamped > 0.01f
        _state.update { it.copy(bassBoostStrength = clamped, bassBoostEnabled = shouldEnable) }
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = shouldEnable
                runCatching { bb.setStrength((clamped * 1000f).toInt().toShort()) }
            }
        }
    }

    fun setVirtualizerEnabled(enabled: Boolean) {
        _state.update { it.copy(virtualizerEnabled = enabled) }
        runCatching {
            virtualizer?.enabled = enabled
            if (enabled) virtualizer?.setStrength((_state.value.virtualizerStrength * 1000f).toInt().toShort())
        }
    }

    fun setVirtualizerStrength(strength: Float) {
        val clamped = strength.coerceIn(0f, 1f)
        val shouldEnable = clamped > 0.01f
        _state.update { it.copy(virtualizerStrength = clamped, virtualizerEnabled = shouldEnable) }
        runCatching {
            virtualizer?.let { virt ->
                virt.enabled = shouldEnable
                runCatching { virt.setStrength((clamped * 1000f).toInt().toShort()) }
            }
        }
    }

    fun setAmplifierEnabled(enabled: Boolean) {
        _state.update { it.copy(amplifierEnabled = enabled) }
        runCatching {
            loudnessEnhancer?.enabled = enabled
            if (enabled) {
                loudnessEnhancer?.setTargetGain((_state.value.amplifierPercent * 1800f).toInt())
            }
        }
    }

    fun setAmplifierPercent(percent: Float) {
        val clamped = percent.coerceIn(0f, 1f)
        val shouldEnable = clamped > 0.01f
        _state.update { it.copy(amplifierPercent = clamped, amplifierEnabled = shouldEnable) }
        runCatching {
            loudnessEnhancer?.let { le ->
                le.enabled = shouldEnable
                le.setTargetGain((clamped * 1800f).toInt())
            }
        }
    }

    fun selectReverbPreset(option: ReverbPresetOption) {
        val next = if (_state.value.reverbPreset == option) ReverbPresetOption.NONE else option
        _state.update { it.copy(reverbPreset = next) }
        runCatching {
            presetReverb?.let { rev ->
                rev.preset = next.preset
                rev.enabled = next != ReverbPresetOption.NONE
            }
        }
    }

    fun setBalanceEnabled(enabled: Boolean) {
        _state.update { it.copy(balanceEnabled = enabled) }
        applyEffectiveVolume(ducked = false)
    }

    fun setLeftBalance(gain: Float) {
        _state.update { it.copy(balanceEnabled = true, leftBalance = gain.coerceIn(0f, 1f)) }
        applyEffectiveVolume(ducked = false)
    }

    fun setRightBalance(gain: Float) {
        _state.update { it.copy(balanceEnabled = true, rightBalance = gain.coerceIn(0f, 1f)) }
        applyEffectiveVolume(ducked = false)
    }

    fun stopAndDismiss() {
        val ctx = appContext
        stopPositionTicker()
        metaJob?.cancel()
        releasePlayerAndEffects()
        _state.update {
            it.copy(
                currentFile = null,
                isPrepared = false,
                isPlaying = false,
                durationMs = 0,
                positionMs = 0,
                albumArt = null,
                errorMessage = null
            )
        }
        if (ctx != null) {
            runCatching { ctx.stopService(Intent(ctx, AudioPlaybackService::class.java)) }
        }
    }

    fun stopIfDeleted(deletedIds: Set<String>) {
        val currentId = _state.value.currentFile?.id ?: return
        if (deletedIds.contains(currentId)) {
            stopAndDismiss()
        }
    }

    private fun applyEffectiveVolume(ducked: Boolean) {
        val player = mediaPlayer ?: return
        val st = _state.value
        val duckFactor = if (ducked) 0.25f else 1.0f
        val (l, r) = when {
            st.isMuted -> 0f to 0f
            st.balanceEnabled -> (st.leftBalance * duckFactor) to (st.rightBalance * duckFactor)
            else -> duckFactor to duckFactor
        }
        runCatching { player.setVolume(l, r) }
    }

    private fun attachAudioEffects(sessionId: Int) {
        releaseEffectsOnly()
        val st = _state.value

        runCatching {
            val eq = Equalizer(0, sessionId)
            equalizer = eq
            val range = eq.bandLevelRange
            val minMb = range.getOrElse(0) { (-1500).toShort() }
            val maxMb = range.getOrElse(1) { 1500.toShort() }
            val numBands = eq.numberOfBands.toInt().coerceAtMost(5)

            val bandList = (0 until numBands).map { i ->
                val idx = i.toShort()
                val hz = eq.getCenterFreq(idx) / 1000
                val prevLevel = st.bands.getOrNull(i)?.levelMb
                    ?.toInt()?.coerceIn(minMb.toInt(), maxMb.toInt())?.toShort()
                    ?: eq.getBandLevel(idx)
                eq.setBandLevel(idx, prevLevel)
                EqBandUi(
                    index = idx,
                    centerFreqHz = hz,
                    label = formatFreqLabel(hz),
                    levelMb = prevLevel
                )
            }

            val nativePresets = (0 until eq.numberOfPresets.toInt()).map { p ->
                eq.getPresetName(p.toShort())
            }
            eq.enabled = st.eqEnabled
            if (st.selectedPresetIndex > 0 && (st.selectedPresetIndex - 1) < nativePresets.size) {
                eq.usePreset((st.selectedPresetIndex - 1).toShort())
            }

            _state.update {
                it.copy(
                    eqSupported = true,
                    bands = bandList.ifEmpty { it.bands },
                    minLevelMb = minMb,
                    maxLevelMb = maxMb,
                    presetNames = listOf("Custom") + nativePresets
                )
            }
        }.onFailure {
            _state.update { it.copy(eqSupported = false) }
        }

        runCatching {
            val bb = BassBoost(0, sessionId)
            bassBoost = bb
            if (bb.strengthSupported) {
                bb.setStrength((st.bassBoostStrength * 1000f).toInt().toShort())
            }
            bb.enabled = st.bassBoostEnabled
        }

        runCatching {
            val virt = Virtualizer(0, sessionId)
            virtualizer = virt
            if (virt.strengthSupported) {
                virt.setStrength((st.virtualizerStrength * 1000f).toInt().toShort())
            }
            virt.enabled = st.virtualizerEnabled
        }

        runCatching {
            val rev = PresetReverb(0, sessionId)
            presetReverb = rev
            rev.preset = st.reverbPreset.preset
            rev.enabled = st.reverbPreset != ReverbPresetOption.NONE
        }

        runCatching {
            val le = LoudnessEnhancer(sessionId)
            loudnessEnhancer = le
            le.setTargetGain((st.amplifierPercent * 1500f).toInt())
            le.enabled = st.amplifierEnabled
        }
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive && _state.value.isPrepared && _state.value.isPlaying) {
                val player = mediaPlayer
                if (player != null) {
                    val pos = runCatching { player.currentPosition }.getOrDefault(_state.value.positionMs)
                    val dur = _state.value.durationMs
                    _state.update { it.copy(positionMs = pos.coerceIn(0, dur.coerceAtLeast(pos))) }
                }
                delay(300L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun releaseEffectsOnly() {
        val eq = equalizer; equalizer = null
        val bb = bassBoost; bassBoost = null
        val virt = virtualizer; virtualizer = null
        val rev = presetReverb; presetReverb = null
        val le = loudnessEnhancer; loudnessEnhancer = null
        if (eq != null || bb != null || virt != null || rev != null || le != null) {
            playerReleaseExecutor.execute {
                runCatching { eq?.release() }
                runCatching { bb?.release() }
                runCatching { virt?.release() }
                runCatching { rev?.release() }
                runCatching { le?.release() }
            }
        }
    }

    private fun releasePlayerAndEffects(bumpGeneration: Boolean = true) {
        if (bumpGeneration) {
            playbackGeneration.incrementAndGet()
            prepareJob?.cancel()
            prepareJob = null
        }
        stopPositionTicker()
        releaseEffectsOnly()
        val oldMp = mediaPlayer
        mediaPlayer = null
        attachedSurfacePlayer = null
        attachedSurfaceHolder = null
        if (oldMp != null) {
            runCatching {
                oldMp.setOnPreparedListener(null)
                oldMp.setOnCompletionListener(null)
                oldMp.setOnErrorListener(null)
                oldMp.setOnInfoListener(null)
                oldMp.setOnVideoSizeChangedListener(null)
            }
            runCatching { oldMp.setDisplay(null) }
            playerReleaseExecutor.execute {
                runCatching { if (oldMp.isPlaying) oldMp.stop() }
                runCatching { oldMp.reset() }
                runCatching { oldMp.release() }
            }
        }
    }

    private fun syncForegroundService(ctx: Context) {
        if (_state.value.currentFile == null) return
        val intent = Intent(ctx, AudioPlaybackService::class.java).apply {
            action = AudioPlaybackService.ACTION_SYNC
        }
        runCatching {
            if (_state.value.isPlaying) {
                ContextCompat.startForegroundService(ctx, intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    private fun bindAudioDataSource(ctx: Context, player: MediaPlayer, file: ManagedFile) {
        val path = when {
            !file.uriString.startsWith("content://") -> file.uriString.removePrefix("file://")
            !file.id.startsWith("content://") -> file.id
            else -> null
        }
        if (path != null && runCatching { player.setDataSource(path); true }.getOrDefault(false)) {
            return
        }
        if (file.uriString.startsWith("content://")) {
            if (runCatching { player.setDataSource(ctx, Uri.parse(file.uriString)); true }.getOrDefault(false)) return
        }
        if (file.mediaContentUri.startsWith("content://")) {
            if (runCatching { player.setDataSource(ctx, Uri.parse(file.mediaContentUri)); true }.getOrDefault(false)) return
            val pfdOk = runCatching {
                ctx.contentResolver.openFileDescriptor(Uri.parse(file.mediaContentUri), "r")?.use { pfd ->
                    player.setDataSource(pfd.fileDescriptor)
                    true
                } ?: false
            }.getOrDefault(false)
            if (pfdOk) return
        }
        player.setDataSource(ctx, Uri.parse(file.uriString))
    }

    private fun extractAudioMetaLowRam(
        ctx: Context,
        file: ManagedFile
    ): CachedAudioMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            val bound = bindRetriever(ctx, retriever, file)
            if (!bound) return CachedAudioMeta(null, null, null, null)

            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val artBytes = retriever.embeddedPicture
            val artBmp = artBytes?.let { bytes -> decodeSampledArt(bytes, maxDim = 220) }
            CachedAudioMeta(title, artist, album, artBmp)
        } catch (_: Exception) {
            CachedAudioMeta(null, null, null, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampledArt(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
    }

    private fun bindRetriever(ctx: Context, retriever: MediaMetadataRetriever, file: ManagedFile): Boolean {
        val path = when {
            !file.uriString.startsWith("content://") -> file.uriString.removePrefix("file://")
            !file.id.startsWith("content://") -> file.id
            else -> null
        }
        if (path != null && runCatching { retriever.setDataSource(path); true }.getOrDefault(false)) {
            return true
        }
        if (file.uriString.startsWith("content://") &&
            runCatching { retriever.setDataSource(ctx, Uri.parse(file.uriString)); true }.getOrDefault(false)
        ) {
            return true
        }
        if (file.mediaContentUri.startsWith("content://") &&
            runCatching { retriever.setDataSource(ctx, Uri.parse(file.mediaContentUri)); true }.getOrDefault(false)
        ) {
            return true
        }
        return false
    }

    private fun formatFreqLabel(hz: Int): String {
        return when {
            hz >= 1000 -> {
                val k = hz / 1000.0
                if (hz % 1000 == 0) "${hz / 1000}k"
                else String.format(java.util.Locale.US, "%.1fk", k)
            }
            else -> "$hz"
        }
    }
}
