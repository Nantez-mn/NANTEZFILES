package com.example.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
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
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.graphics.SurfaceTexture
import android.util.LruCache
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.core.content.ContextCompat
import org.json.JSONObject
import com.example.model.FileCategory
import com.example.model.FileOrigin
import com.example.model.ManagedFile
import com.example.ui.components.loadVideoCoverThumbnail
import com.example.ui.components.peekFullVideoCoverFromMemory
import com.example.util.FileUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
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

internal const val MEDIA_PRELOAD_BACK_COUNT = 3
internal const val MEDIA_PRELOAD_FRONT_COUNT = 5

internal fun computeMediaPreloadIndices(
    currentIndex: Int,
    listSize: Int,
    backCount: Int = MEDIA_PRELOAD_BACK_COUNT,
    frontCount: Int = MEDIA_PRELOAD_FRONT_COUNT
): List<Int> {
    if (currentIndex !in 0 until listSize || listSize <= 1) return emptyList()
    val seen = HashSet<Int>(backCount + frontCount + 2)
    seen.add(currentIndex)
    val result = ArrayList<Int>(backCount + frontCount)
    val maxStep = maxOf(backCount, frontCount)
    for (step in 1..maxStep) {
        if (step <= frontCount) {
            val fIdx = currentIndex + step
            if (fIdx in 0 until listSize && seen.add(fIdx)) result.add(fIdx)
        }
        if (step <= backCount) {
            val bIdx = currentIndex - step
            if (bIdx in 0 until listSize && seen.add(bIdx)) result.add(bIdx)
        }
    }
    return result
}

object AudioPlaybackController {

    const val PRELOAD_BACK_COUNT = MEDIA_PRELOAD_BACK_COUNT
    const val PRELOAD_FRONT_COUNT = MEDIA_PRELOAD_FRONT_COUNT

    fun computePreloadIndices(
        currentIndex: Int,
        listSize: Int,
        backCount: Int = PRELOAD_BACK_COUNT,
        frontCount: Int = PRELOAD_FRONT_COUNT
    ): List<Int> = computeMediaPreloadIndices(currentIndex, listSize, backCount, frontCount)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    private val _autoSwitchedFile = MutableSharedFlow<Pair<String, ManagedFile>>(extraBufferCapacity = 4)
    val autoSwitchedFile: SharedFlow<Pair<String, ManagedFile>> = _autoSwitchedFile.asSharedFlow()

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
    private var playLaunchJob: Job? = null
    private var starToggleHandler: ((ManagedFile) -> Unit)? = null
    private var staleFileHandler: ((ManagedFile) -> Unit)? = null
    private var audioLibraryProvider: (() -> List<ManagedFile>)? = null
    @Volatile private var lastSwitchDirection: Int = 1
    @Volatile private var lastTrackSwitchUptimeMs: Long = 0L
    private var currentSurfaceHolder: SurfaceHolder? = null
    private var currentSurfaceFileId: String? = null
    private var currentSurfaceTexture: SurfaceTexture? = null
    private var currentTextureSurface: Surface? = null
    private var attachedSurfacePlayer: MediaPlayer? = null
    private var attachedSurfaceHolder: SurfaceHolder? = null
    private var attachedTextureSurface: Surface? = null
    private val surfaceReadySignal = MutableStateFlow(0L)
    private var cachedMaxMusicVolume: Int = 15
    @Volatile private var queueIsExplicitFolder: Boolean = false

    private val playbackGeneration = AtomicLong(0L)
    private val playerReleaseExecutor = Executors.newSingleThreadExecutor()

    private data class CachedAudioMeta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val art: Bitmap?
    )
    private val audioMetaCache = LruCache<String, CachedAudioMeta>(16)

    private data class VideoPreloadMeta(
        val width: Int,
        val height: Int,
        val durationMs: Int
    )
    private val videoMetaCache = LruCache<String, VideoPreloadMeta>(16)

    private class PreloadedAudioEntry(
        val fileId: String,
        val player: MediaPlayer,
        val lock: Any = Any(),
        val isVideo: Boolean = false,
        @Volatile var videoWidth: Int = 0,
        @Volatile var videoHeight: Int = 0,
        @Volatile var isPrepared: Boolean = false,
        @Volatile var hasError: Boolean = false,
        @Volatile var isCancelled: Boolean = false
    )
    private val preloadedAudioPlayers = ConcurrentHashMap<String, PreloadedAudioEntry>()
    private val preloadedVideoPlayers = ConcurrentHashMap<String, PreloadedAudioEntry>()
    @Volatile private var activePlayerLock: Any = Any()
    @Volatile private var isLowRamMode: Boolean = false
    @Volatile private var isUltraLowRamMode: Boolean = false

    private val customSavedLevels = ShortArray(5) { 0 }
    private val shuffleHistory = ArrayDeque<String>()

    private var playbackPrefs: android.content.SharedPreferences? = null
    private var prefetchJob: Job? = null
    private var restoredPendingSeekMs: Int = 0
    private var savedQueueIds: List<String> = emptyList()
    private var lastPersistRealtimeMs: Long = 0L
    private var lastVideoResumePersistRtMs: Long = 0L
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var consecutiveErrorSkips: Int = 0
    private var restoreAudioJob: Job? = null

    @Volatile
    private var preferredAudioDevice: AudioDeviceInfo? = null
    private var audioDeviceCallbackRegistered: Boolean = false
    private val videoResumePositionsMs = LinkedHashMap<String, Int>(64)

    private data class PreEffectSnapshot(
        val eqEnabled: Boolean,
        val selectedPresetIndex: Int,
        val bandLevels: List<Short>,
        val virtualizerEnabled: Boolean,
        val virtualizerStrength: Float,
        val amplifierEnabled: Boolean,
        val amplifierPercent: Float
    )
    private var preEffectSnapshot: PreEffectSnapshot? = null

    fun init(context: Context) {
        if (appContext == null) {
            val appCtx = context.applicationContext
            appContext = appCtx
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val actMgr = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val memClass = actMgr?.memoryClass ?: 128
            val memInfo = android.app.ActivityManager.MemoryInfo().also { actMgr?.getMemoryInfo(it) }
            val totalMb = if (memInfo.totalMem > 0L) memInfo.totalMem / (1024L * 1024L) else Long.MAX_VALUE
            val cpuCores = Runtime.getRuntime().availableProcessors()
            isUltraLowRamMode = actMgr?.isLowRamDevice == true || memClass <= 64 || totalMb <= 1300L
            isLowRamMode = isUltraLowRamMode || memClass <= 128 || totalMb <= 2300L || cpuCores <= 4
            if (isLowRamMode) {
                audioMetaCache.resize(if (isUltraLowRamMode) 6 else 10)
                videoMetaCache.resize(if (isUltraLowRamMode) 6 else 10)
            }
            cachedMaxMusicVolume = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
            val prefs = appCtx.getSharedPreferences("nantez_playback_prefs", Context.MODE_PRIVATE)
            playbackPrefs = prefs
            loadVideoResumePositions(prefs)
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
            registerAudioRoutingObservers(appCtx, am)
            refreshSystemVolume()
            restoreLastPlayedAudio(appCtx, prefs)
        }
    }

    private fun registerAudioRoutingObservers(appCtx: Context, am: AudioManager?) {
        if (am != null && !audioDeviceCallbackRegistered) {
            audioDeviceCallbackRegistered = true
            preferredAudioDevice = findPreferredOutputDevice(am)
            am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    updatePreferredRouteFromManager(am)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    updatePreferredRouteFromManager(am)
                }
            }, Handler(Looper.getMainLooper()))
        }

        val noisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    val amLocal = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    updatePreferredRouteFromManager(amLocal)
                    pause()
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                appCtx,
                noisyReceiver,
                noisyFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    private fun findPreferredOutputDevice(am: AudioManager?): AudioDeviceInfo? {
        if (am == null) return null
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return null
        val bleTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setOf(
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST
            )
        } else {
            emptySet()
        }
        return outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            ?: outputs.firstOrNull { it.type in bleTypes }
            ?: outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
    }

    private fun updatePreferredRouteFromManager(am: AudioManager?) {
        if (am == null) return
        preferredAudioDevice = findPreferredOutputDevice(am)
        cachedMaxMusicVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        applyPreferredAudioOutputRoute(mediaPlayer)
        preloadedAudioPlayers.values.forEach { entry ->
            applyPreferredAudioOutputRoute(entry.player)
        }
        refreshSystemVolume()
        appContext?.let { ctx ->
            if (_state.value.currentFile != null) syncForegroundService(ctx)
        }
    }

    private fun applyPreferredAudioOutputRoute(player: MediaPlayer?) {
        if (player == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { player.setPreferredDevice(preferredAudioDevice) }
        }
    }

    private fun loadVideoResumePositions(prefs: android.content.SharedPreferences) {
        val raw = prefs.getString("video_resume_map", null) ?: return
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            synchronized(videoResumePositionsMs) {
                videoResumePositionsMs.clear()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optInt(k, 0)
                    if (k.isNotBlank() && v > 500) {
                        videoResumePositionsMs[k] = v
                    }
                }
            }
        }
    }

    private fun persistVideoResumePositions() {
        val prefs = playbackPrefs ?: return
        val json = synchronized(videoResumePositionsMs) {
            val obj = JSONObject()
            videoResumePositionsMs.forEach { (k, v) -> obj.put(k, v) }
            obj.toString()
        }
        prefs.edit().putString("video_resume_map", json).apply()
    }

    private fun saveVideoResumePosition(fileId: String, posMs: Int, durMs: Int) {
        if (fileId.isBlank()) return
        var changed = false
        synchronized(videoResumePositionsMs) {
            if (durMs > 0 && posMs >= durMs - 1500) {
                changed = videoResumePositionsMs.remove(fileId) != null
            } else if (posMs > 1000) {
                videoResumePositionsMs.remove(fileId)
                videoResumePositionsMs[fileId] = posMs
                while (videoResumePositionsMs.size > 40) {
                    val oldest = videoResumePositionsMs.keys.firstOrNull() ?: break
                    videoResumePositionsMs.remove(oldest)
                }
                changed = true
            }
        }
        if (changed) persistVideoResumePositions()
    }

    private fun clearVideoResumePosition(fileId: String) {
        val removed = synchronized(videoResumePositionsMs) {
            videoResumePositionsMs.remove(fileId) != null
        }
        if (removed) persistVideoResumePositions()
    }

    private fun getSavedVideoResumePosition(fileId: String): Int {
        return synchronized(videoResumePositionsMs) {
            videoResumePositionsMs[fileId] ?: 0
        }
    }

    fun setAudioLibraryProvider(provider: (() -> List<ManagedFile>)?) {
        audioLibraryProvider = provider
        if (provider != null) {
            hydrateQueueFromLibrary(provider())
        }
    }

    /**
     * Hydrates a cold-restored single-item audio queue once Room emits the full cached library,
     * so pressing Resume, Play/Pause, Next, Previous, or letting the track finish advances normally.
     */
    fun hydrateQueueFromLibrary(libraryAudio: List<ManagedFile>) {
        if (queueIsExplicitFolder) return
        val playableLibrary = libraryAudio.filter(::isPlayableMedia)
        if (playableLibrary.size <= 1) return
        val st = _state.value
        val cur = st.currentFile ?: return
        if (st.isVideo) return
        if (st.playlist.size > 1) return

        val hydrated = buildRestoredQueue(cur, playableLibrary)
        if (hydrated.size <= 1) return

        _state.update { current ->
            if (queueIsExplicitFolder || current.isVideo || current.currentFile?.id != cur.id || current.playlist.size > 1) {
                current
            } else {
                current.copy(playlist = hydrated)
            }
        }
        if (st.isPlaying) {
            appContext?.let { ctx ->
                prefetchSurroundingMedia(ctx, hydrated, cur.id, isVideo = false)
                syncForegroundService(ctx)
            }
        }
        if (st.positionMs > 0 || st.durationMs > 0 || st.isPlaying) {
            persistLastPlayedAudio(cur, st.positionMs, st.durationMs, st.activeQueueTitle, hydrated)
        }
    }

    private fun restoreLastPlayedAudio(ctx: Context, prefs: android.content.SharedPreferences) {
        val lastId = prefs.getString("last_audio_id", null)?.takeIf { it.isNotBlank() } ?: return
        val lastName = prefs.getString("last_audio_name", null)?.takeIf { it.isNotBlank() } ?: return
        val uriStr = prefs.getString("last_audio_uri", "") ?: ""
        val mediaUri = prefs.getString("last_audio_media_uri", "") ?: ""
        val sizeBytes = prefs.getLong("last_audio_size", 0L)
        val restored = ManagedFile(
            id = lastId,
            name = lastName,
            extension = prefs.getString("last_audio_ext", "") ?: "",
            mimeType = prefs.getString("last_audio_mime", "audio/*") ?: "audio/*",
            sizeBytes = sizeBytes,
            lastModified = prefs.getLong("last_audio_modified", 0L),
            uriString = uriStr,
            mediaContentUri = mediaUri,
            parentFolder = prefs.getString("last_audio_parent", "Audio") ?: "Audio",
            relativePath = prefs.getString("last_audio_rel", lastName) ?: lastName,
            category = FileCategory.AUDIO,
            origin = FileOrigin.EXTERNAL_STORAGE,
            isStarred = prefs.getBoolean("last_audio_starred", false),
            sourceTag = prefs.getString("last_audio_source_tag", "Audio") ?: "Audio"
        )
        val savedPos = prefs.getInt("last_audio_pos_ms", 0).coerceAtLeast(0)
        val savedDur = prefs.getInt("last_audio_dur_ms", 0).coerceAtLeast(0)
        val savedQueueTitle = prefs.getString("last_audio_queue_title", "All Tracks") ?: "All Tracks"
        savedQueueIds = prefs.getString("last_audio_queue_ids", "")
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            .orEmpty()

        scope.launch(Dispatchers.IO) {
            val actualSize = resolveFreshFileSizeBytes(ctx, restored)
            if (actualSize <= 0L) return@launch
            val verifiedFile = if (actualSize != restored.sizeBytes) restored.copy(sizeBytes = actualSize) else restored
            val meta = audioMetaCache.get(verifiedFile.id) ?: extractAudioMetaLowRam(ctx, verifiedFile).also {
                audioMetaCache.put(verifiedFile.id, it)
            }
            val queueFromProvider = audioLibraryProvider?.invoke()?.let { buildRestoredQueue(verifiedFile, it) }
                ?: listOf(verifiedFile)
            withContext(Dispatchers.Main.immediate) {
                if (_state.value.currentFile == null && mediaPlayer == null) {
                    restoredPendingSeekMs = savedPos.coerceIn(0, savedDur.coerceAtLeast(savedPos))
                    val fallbackTitle = verifiedFile.name.substringBeforeLast('.').ifBlank { verifiedFile.name }
                    _state.update {
                        it.copy(
                            currentFile = verifiedFile,
                            playlist = queueFromProvider,
                            activeQueueTitle = savedQueueTitle,
                            isVideo = false,
                            isPrepared = false,
                            isPlaying = false,
                            positionMs = restoredPendingSeekMs,
                            durationMs = savedDur,
                            title = meta.title?.takeIf { s -> s.isNotBlank() } ?: fallbackTitle,
                            artist = meta.artist.orEmpty(),
                            album = meta.album.orEmpty(),
                            albumArt = meta.art,
                            errorMessage = null
                        )
                    }
                }
            }
        }
    }

    private fun buildRestoredQueue(current: ManagedFile, libraryAudio: List<ManagedFile>): List<ManagedFile> {
        val playableLibrary = libraryAudio.filter(::isPlayableMedia)
        if (playableLibrary.isEmpty()) return listOf(current)
        if (savedQueueIds.size > 1) {
            val byId = playableLibrary.associateBy { it.id }
            val byUri = playableLibrary.filter { it.uriString.isNotBlank() }.associateBy { it.uriString }
            val mapped = savedQueueIds.mapNotNull { id -> byId[id] ?: byUri[id] }.distinctBy { it.id }
            if (mapped.size > 1) {
                return if (mapped.any { it.id == current.id || (current.uriString.isNotBlank() && it.uriString == current.uriString) }) {
                    mapped
                } else {
                    listOf(current) + mapped
                }
            }
        }
        return if (playableLibrary.any { it.id == current.id || (current.uriString.isNotBlank() && it.uriString == current.uriString) }) {
            playableLibrary
        } else {
            listOf(current) + playableLibrary
        }
    }

    private fun persistLastPlayedAudio(
        file: ManagedFile,
        posMs: Int,
        durMs: Int,
        queueTitle: String,
        playlist: List<ManagedFile>
    ) {
        val prefs = playbackPrefs ?: return
        val editor = prefs.edit()
            .putString("last_audio_id", file.id)
            .putString("last_audio_name", file.name)
            .putString("last_audio_ext", file.extension)
            .putString("last_audio_mime", file.mimeType)
            .putLong("last_audio_size", file.sizeBytes)
            .putLong("last_audio_modified", file.lastModified)
            .putString("last_audio_uri", file.uriString)
            .putString("last_audio_media_uri", file.mediaContentUri)
            .putString("last_audio_parent", file.parentFolder)
            .putString("last_audio_rel", file.relativePath)
            .putBoolean("last_audio_starred", file.isStarred)
            .putString("last_audio_source_tag", file.sourceTag)
            .putInt("last_audio_pos_ms", posMs.coerceAtLeast(0))
            .putInt("last_audio_dur_ms", durMs.coerceAtLeast(0))
            .putString("last_audio_queue_title", queueTitle)

        // Never overwrite a valid multi-track saved queue with a transient 1-track queue during cold launch.
        if (playlist.size > 1) {
            val windowIds = if (playlist.size <= 500) {
                playlist.map { it.id }
            } else {
                val center = findTrackIndexInQueue(file, playlist).coerceAtLeast(0)
                val start = (center - 200).coerceIn(0, (playlist.size - 500).coerceAtLeast(0))
                val end = (start + 500).coerceAtMost(playlist.size)
                playlist.subList(start, end).map { it.id }
            }
            savedQueueIds = windowIds
            editor.putString("last_audio_queue_ids", windowIds.joinToString("\n"))
        } else if (savedQueueIds.isEmpty()) {
            editor.putString("last_audio_queue_ids", file.id)
        }
        editor.apply()
    }

    private fun setWasPlayingBeforeKill(playing: Boolean) {
        playbackPrefs?.edit()?.putBoolean("was_playing_before_kill", playing)?.apply()
    }

    fun wasPlayingBeforeKill(): Boolean {
        return playbackPrefs?.getBoolean("was_playing_before_kill", false) == true
    }

    private fun clearPersistedLastAudio() {
        restoredPendingSeekMs = 0
        savedQueueIds = emptyList()
        playbackPrefs?.edit()
            ?.remove("last_audio_id")
            ?.putBoolean("was_playing_before_kill", false)
            ?.apply()
    }

    private fun resolveFreshFileSizeBytes(ctx: Context, file: ManagedFile): Long {
        val localFile = FileUtils.resolveExistingLocalFile(file)
        if (localFile != null) {
            val len = runCatching { localFile.length() }.getOrDefault(0L)
            if (len > 0L) return len
        }
        val uriCandidate = file.mediaContentUri.takeIf { it.startsWith("content://") }
            ?: file.uriString.takeIf { it.startsWith("content://") }
        if (uriCandidate != null) {
            val afdLen = runCatching {
                ctx.contentResolver.openAssetFileDescriptor(Uri.parse(uriCandidate), "r")?.use { afd ->
                    afd.length.takeIf { it > 0L } ?: 0L
                } ?: 0L
            }.getOrDefault(0L)
            if (afdLen > 0L) return afdLen
        }
        return if (localFile == null && uriCandidate == null) 0L else file.sizeBytes.coerceAtLeast(0L)
    }

    private fun isPlayableMedia(file: ManagedFile): Boolean = file.sizeBytes > 0L

    private fun acquireCpuWakeLock(ctx: Context, renew: Boolean = false) {
        runCatching {
            val existing = cpuWakeLock
            if (!renew && existing?.isHeld == true) return
            val lock = existing ?: (ctx.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nantez:AudioPlaybackWakeLock")
                ?.apply { setReferenceCounted(false) }
                ?.also { cpuWakeLock = it }
            lock?.acquire(4L * 60L * 60L * 1000L)
        }
    }

    private fun releaseCpuWakeLock() {
        runCatching {
            cpuWakeLock?.let { if (it.isHeld) it.release() }
        }
    }

    private fun findTrackIndexInQueue(file: ManagedFile, list: List<ManagedFile>): Int {
        val exact = list.indexOfFirst { it.id == file.id }
        if (exact >= 0) return exact
        if (file.uriString.isNotBlank()) {
            val byUri = list.indexOfFirst { it.uriString == file.uriString }
            if (byUri >= 0) return byUri
        }
        return -1
    }

    private fun resolveContinuationQueue(
        currentFile: ManagedFile,
        currentPlaylist: List<ManagedFile>,
        isVideo: Boolean
    ): List<ManagedFile> {
        val base = currentPlaylist.filter(::isPlayableMedia)
        if (isVideo || queueIsExplicitFolder || base.size > 1) return base.ifEmpty { listOf(currentFile) }
        val libraryAudio = audioLibraryProvider?.invoke()?.filter(::isPlayableMedia).orEmpty()
        if (libraryAudio.isEmpty()) return base.ifEmpty { listOf(currentFile) }
        return buildRestoredQueue(currentFile, libraryAudio)
    }

    fun resumeOrPlayLastAudio(context: Context): Boolean {
        init(context)
        val appCtx = context.applicationContext
        val st = _state.value
        val player = mediaPlayer
        if (player != null && st.isPrepared) {
            if (!st.isPlaying) {
                togglePlayPause()
            }
            return true
        }
        val existing = st.currentFile
        if (existing != null && !st.isVideo) {
            val queue = resolveContinuationQueue(existing, st.playlist, isVideo = false).ifEmpty { listOf(existing) }
            val resumeSeek = restoredPendingSeekMs.coerceAtLeast(st.positionMs)
            restoredPendingSeekMs = 0
            startTrackInternal(
                ctx = appCtx,
                file = existing,
                playlist = queue,
                queueTitle = st.activeQueueTitle,
                isVideo = false,
                initialCover = st.albumArt,
                initialSeekMs = resumeSeek
            )
            return true
        }
        val prefs = playbackPrefs ?: return false
        val lastId = prefs.getString("last_audio_id", null)?.takeIf { it.isNotBlank() } ?: return false
        val lastName = prefs.getString("last_audio_name", null)?.takeIf { it.isNotBlank() } ?: return false
        val restored = ManagedFile(
            id = lastId,
            name = lastName,
            extension = prefs.getString("last_audio_ext", "") ?: "",
            mimeType = prefs.getString("last_audio_mime", "audio/*") ?: "audio/*",
            sizeBytes = prefs.getLong("last_audio_size", 0L),
            lastModified = prefs.getLong("last_audio_modified", 0L),
            uriString = prefs.getString("last_audio_uri", "") ?: "",
            mediaContentUri = prefs.getString("last_audio_media_uri", "") ?: "",
            parentFolder = prefs.getString("last_audio_parent", "Audio") ?: "Audio",
            relativePath = prefs.getString("last_audio_rel", lastName) ?: lastName,
            category = FileCategory.AUDIO,
            origin = FileOrigin.EXTERNAL_STORAGE,
            isStarred = prefs.getBoolean("last_audio_starred", false),
            sourceTag = prefs.getString("last_audio_source_tag", "Audio") ?: "Audio"
        )
        val savedPos = prefs.getInt("last_audio_pos_ms", 0).coerceAtLeast(0)
        val savedQueueTitle = prefs.getString("last_audio_queue_title", "All Tracks") ?: "All Tracks"
        val queue = audioLibraryProvider?.invoke()?.let { buildRestoredQueue(restored, it) } ?: listOf(restored)
        startTrackInternal(
            ctx = appCtx,
            file = restored,
            playlist = queue,
            queueTitle = savedQueueTitle,
            isVideo = false,
            initialSeekMs = savedPos
        )
        return true
    }

    fun setStarToggleHandler(handler: ((ManagedFile) -> Unit)?) {
        starToggleHandler = handler
    }

    fun setStaleFileHandler(handler: ((ManagedFile) -> Unit)?) {
        staleFileHandler = handler
    }

    private fun isMissingFileError(err: Throwable?): Boolean {
        if (err is FileNotFoundException) return true
        val msg = err?.message.orEmpty()
        return msg.contains("ENOENT", ignoreCase = true) ||
            msg.contains("No such file", ignoreCase = true) ||
            msg.contains("MISSING_FILE", ignoreCase = true) ||
            msg.contains("0 bytes or unavailable", ignoreCase = true)
    }

    private fun handleMissingFileSilently(
        ctx: Context,
        missingFile: ManagedFile,
        playlist: List<ManagedFile>,
        isVideo: Boolean,
        queueTitle: String
    ) {
        staleFileHandler?.invoke(missingFile)
        val oldIdx = findTrackIndexInQueue(missingFile, playlist)
        val cleaned = playlist.filterNot { it.id == missingFile.id }
        if (cleaned.isNotEmpty() && consecutiveErrorSkips < 8) {
            consecutiveErrorSkips++
            val targetIdx = if (lastSwitchDirection < 0) {
                (oldIdx - 1).coerceIn(0, cleaned.lastIndex)
            } else {
                oldIdx.coerceIn(0, cleaned.lastIndex)
            }
            val nextPick = cleaned[targetIdx]
            if (isVideo && currentSurfaceFileId != null) {
                currentSurfaceFileId = nextPick.id
            }
            _autoSwitchedFile.tryEmit(missingFile.id to nextPick)
            val seek = if (isVideo) getSavedVideoResumePosition(nextPick.id) else 0
            startTrackInternal(
                ctx = ctx,
                file = nextPick,
                playlist = cleaned,
                queueTitle = queueTitle,
                isVideo = isVideo,
                initialSeekMs = seek
            )
            return
        }
        releaseCpuWakeLock()
        setWasPlayingBeforeKill(false)
        _state.update {
            it.copy(
                playlist = cleaned,
                isPrepared = false,
                isPlaying = false,
                errorMessage = "File is no longer available on storage."
            )
        }
        syncForegroundService(ctx)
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
        queueTitle: String = "All Tracks",
        explicitQueue: Boolean = false
    ) {
        init(context)
        val appCtx = context.applicationContext
        val rawPool = playlist.ifEmpty { listOf(file) }
        queueIsExplicitFolder = explicitQueue || (queueTitle != "All Tracks")
        val current = _state.value.currentFile
        if (current?.id == file.id && !_state.value.isVideo && mediaPlayer != null && _state.value.errorMessage == null) {
            _state.update {
                it.copy(
                    playlist = rawPool,
                    activeQueueTitle = queueTitle
                )
            }
            refreshSystemVolume()
            return
        }
        if (_state.value.activeQueueTitle != queueTitle) {
            shuffleHistory.clear()
        }
        restoredPendingSeekMs = 0
        val audioLoop = _state.value.playMode == PlaybackPlayMode.LOOP_ONE
        _state.update { it.copy(isLooping = audioLoop) }
        playLaunchJob?.cancel()
        if (file.sizeBytes > 0L) {
            startTrackInternal(appCtx, file, rawPool, queueTitle, isVideo = false, initialCover = null)
        } else {
            val startIdx = rawPool.indexOfFirst { it.id == file.id }.takeIf { it >= 0 } ?: 0
            playLaunchJob = scope.launch {
                val resolved = withContext(Dispatchers.IO) {
                    pickFirstPlayableFrom(appCtx, rawPool, startIdx)
                }
                if (resolved == null) {
                    _state.update {
                        it.copy(
                            currentFile = file,
                            playlist = rawPool,
                            activeQueueTitle = queueTitle,
                            isVideo = false,
                            isPrepared = false,
                            isPlaying = false,
                            title = file.name.substringBeforeLast('.').ifBlank { file.name },
                            errorMessage = "Audio file is empty or cannot be accessed on storage."
                        )
                    }
                    return@launch
                }
                startTrackInternal(appCtx, resolved.first, resolved.second, queueTitle, isVideo = false, initialCover = null)
            }
        }
    }

    fun playVideo(
        context: Context,
        file: ManagedFile,
        playlist: List<ManagedFile>,
        queueTitle: String = "Videos",
        initialCover: Bitmap? = null
    ) {
        init(context)
        val appCtx = context.applicationContext
        val rawPool = playlist.ifEmpty { listOf(file) }
        queueIsExplicitFolder = true
        val current = _state.value.currentFile
        val cover = initialCover?.takeIf { maxOf(it.width, it.height) >= 320 }
            ?: peekFullVideoCoverFromMemory(file)
        if (current?.id == file.id && _state.value.isVideo &&
            (ExoVideoEngine.hasPlayer || mediaPlayer != null) && _state.value.errorMessage == null
        ) {
            _state.update { st ->
                st.copy(
                    playlist = rawPool,
                    activeQueueTitle = queueTitle,
                    albumArt = st.albumArt ?: cover
                )
            }
            refreshSystemVolume()
            return
        }
        val prevIdx = current?.let { findTrackIndexInQueue(it, rawPool) } ?: -1
        val nextIdx = findTrackIndexInQueue(file, rawPool)
        if (prevIdx >= 0 && nextIdx >= 0 && prevIdx != nextIdx) {
            lastSwitchDirection = if (nextIdx > prevIdx) 1 else -1
        }
        val videoLoop = _state.value.playMode == PlaybackPlayMode.LOOP_ONE
        _state.update { it.copy(isLooping = videoLoop) }
        playLaunchJob?.cancel()
        if (file.sizeBytes > 0L) {
            val resumeSeek = getSavedVideoResumePosition(file.id)
            startTrackInternal(
                ctx = appCtx,
                file = file,
                playlist = rawPool,
                queueTitle = queueTitle,
                isVideo = true,
                initialCover = cover,
                initialSeekMs = resumeSeek
            )
        } else {
            val startIdx = nextIdx.takeIf { it >= 0 } ?: 0
            playLaunchJob = scope.launch {
                val resolved = withContext(Dispatchers.IO) {
                    pickFirstPlayableFrom(appCtx, rawPool, startIdx)
                }
                if (resolved == null) {
                    _state.update {
                        it.copy(
                            currentFile = file,
                            playlist = rawPool,
                            activeQueueTitle = queueTitle,
                            isVideo = true,
                            isPrepared = false,
                            isPlaying = false,
                            albumArt = cover,
                            title = file.name.substringBeforeLast('.').ifBlank { file.name },
                            errorMessage = "Video file is empty or cannot be accessed on storage."
                        )
                    }
                    return@launch
                }
                val targetFile = resolved.first
                val resolvedCover = if (targetFile.id == file.id) cover else peekFullVideoCoverFromMemory(targetFile)
                val resumeSeek = getSavedVideoResumePosition(targetFile.id)
                startTrackInternal(
                    ctx = appCtx,
                    file = targetFile,
                    playlist = resolved.second,
                    queueTitle = queueTitle,
                    isVideo = true,
                    initialCover = resolvedCover,
                    initialSeekMs = resumeSeek
                )
            }
        }
    }

    private fun pickFirstPlayableFrom(
        ctx: Context,
        pool: List<ManagedFile>,
        startIdx: Int
    ): Pair<ManagedFile, List<ManagedFile>>? {
        if (pool.isEmpty()) return null
        val safeStart = startIdx.coerceIn(0, pool.lastIndex)
        for (i in safeStart until pool.size) {
            val item = pool[i]
            val freshSize = if (item.sizeBytes > 0L) item.sizeBytes else resolveFreshFileSizeBytes(ctx, item)
            if (freshSize > 0L) {
                val updated = if (freshSize != item.sizeBytes) item.copy(sizeBytes = freshSize) else item
                val outList = if (updated !== item) {
                    pool.toMutableList().apply { this[i] = updated }
                } else pool
                return updated to outList
            }
        }
        for (i in 0 until safeStart) {
            val item = pool[i]
            val freshSize = if (item.sizeBytes > 0L) item.sizeBytes else resolveFreshFileSizeBytes(ctx, item)
            if (freshSize > 0L) {
                val updated = if (freshSize != item.sizeBytes) item.copy(sizeBytes = freshSize) else item
                val outList = if (updated !== item) {
                    pool.toMutableList().apply { this[i] = updated }
                } else pool
                return updated to outList
            }
        }
        return null
    }

    private fun prefetchSurroundingMedia(ctx: Context, list: List<ManagedFile>, currentId: String, isVideo: Boolean) {
        prefetchJob?.cancel()
        val idx = list.indexOfFirst { it.id == currentId }
        val backCount = when {
            isUltraLowRamMode -> 1
            isLowRamMode -> 1
            else -> PRELOAD_BACK_COUNT
        }
        val frontCount = when {
            isUltraLowRamMode -> 1
            isLowRamMode -> 2
            else -> PRELOAD_FRONT_COUNT
        }
        val indices = computePreloadIndices(idx, list.size, backCount, frontCount)
        val targets = indices.mapNotNull { list.getOrNull(it) }.filter { isPlayableMedia(it) }
        val targetIdSet = targets.map { it.id }.toSet()

        if (isVideo) {
            clearAllPreloadedAudioPlayers()
            val vIter = preloadedVideoPlayers.entries.iterator()
            while (vIter.hasNext()) {
                val entry = vIter.next()
                if (!targetIdSet.contains(entry.key) || entry.key == currentId) {
                    entry.value.isCancelled = true
                    releasePreloadedAudioEntry(entry.value)
                    vIter.remove()
                }
            }
        } else {
            clearAllPreloadedVideoPlayers()
            val iter = preloadedAudioPlayers.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (!targetIdSet.contains(entry.key) || entry.key == currentId) {
                    entry.value.isCancelled = true
                    releasePreloadedAudioEntry(entry.value)
                    iter.remove()
                }
            }
        }

        if (targets.isEmpty()) return

        prefetchJob = scope.launch(Dispatchers.IO) {
            // Let active playback render its first frames smoothly before background preloading starts
            delay(if (isVideo) 360L else 250L)
            if (!isActive) return@launch
            if (isVideo) {
                val coverDim = if (isLowRamMode) 360 else 480
                val readAheadBytes = when {
                    isUltraLowRamMode -> 0
                    isLowRamMode -> 0
                    else -> 64 * 1024
                }
                for (item in targets) {
                    if (!isActive) break
                    val freshSize = if (item.sizeBytes > 0L) item.sizeBytes else resolveFreshFileSizeBytes(ctx, item)
                    if (freshSize <= 0L) continue
                    if (peekFullVideoCoverFromMemory(item) == null) {
                        runCatching { loadVideoCoverThumbnail(ctx, item, maxDimPx = coverDim, forFullscreen = true) }
                    }
                    if (videoMetaCache.get(item.id) == null) {
                        runCatching { extractVideoPreloadMeta(ctx, item) }.getOrNull()?.let { meta ->
                            videoMetaCache.put(item.id, meta)
                        }
                    }
                    if (readAheadBytes > 0) {
                        warmFileReadAhead(item, maxBytes = readAheadBytes)
                    }
                }
            } else {
                // On low-RAM devices, never keep a second MediaPlayer codec allocated in RAM.
                val preloadCap = when {
                    isUltraLowRamMode || isLowRamMode -> 0
                    else -> 1
                }
                val topPlayerIds = targets.take(preloadCap).map { it.id }.toSet()
                for (item in targets) {
                    if (!isActive) break
                    val freshSize = if (item.sizeBytes > 0L) item.sizeBytes else resolveFreshFileSizeBytes(ctx, item)
                    if (freshSize <= 0L) continue
                    if (audioMetaCache.get(item.id) == null) {
                        val meta = extractAudioMetaLowRam(ctx, item)
                        audioMetaCache.put(item.id, meta)
                    }
                    if (preloadCap > 0 && topPlayerIds.contains(item.id) && !preloadedAudioPlayers.containsKey(item.id)) {
                        withContext(Dispatchers.Main.immediate) {
                            if (isActive && !preloadedAudioPlayers.containsKey(item.id)) {
                                warmAudioMediaPlayer(ctx, item)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun warmFileReadAhead(file: ManagedFile, maxBytes: Int) {
        val disk = FileUtils.resolveExistingLocalFile(file) ?: return
        runCatching {
            disk.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                var remaining = maxBytes
                while (remaining > 0) {
                    val read = input.read(buf, 0, minOf(buf.size, remaining))
                    if (read <= 0) break
                    remaining -= read
                }
            }
        }
    }

    private fun extractVideoPreloadMeta(ctx: Context, file: ManagedFile): VideoPreloadMeta? {
        val extractor = MediaExtractor()
        return try {
            var opened = false
            for (path in FileUtils.candidateLocalPaths(file)) {
                val candidate = File(path)
                if (candidate.exists() && candidate.isFile) {
                    opened = runCatching { extractor.setDataSource(path); true }.getOrDefault(false)
                    if (opened) break
                }
            }
            if (!opened && file.mediaContentUri.startsWith("content://")) {
                opened = runCatching { extractor.setDataSource(ctx, Uri.parse(file.mediaContentUri), null); true }.getOrDefault(false)
            }
            if (!opened && file.uriString.startsWith("content://")) {
                opened = runCatching { extractor.setDataSource(ctx, Uri.parse(file.uriString), null); true }.getOrDefault(false)
            }
            if (!opened) return null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                    val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                    val durUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                    return VideoPreloadMeta(w, h, (durUs / 1000L).toInt().coerceAtLeast(0))
                }
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun warmAudioMediaPlayer(ctx: Context, file: ManagedFile) {
        val mp = MediaPlayer()
        val entry = PreloadedAudioEntry(fileId = file.id, player = mp)
        val prev = preloadedAudioPlayers.putIfAbsent(file.id, entry)
        if (prev != null) {
            releasePreloadedAudioEntry(entry)
            return
        }
        mp.setOnPreparedListener {
            if (entry.isCancelled) {
                releasePreloadedAudioEntry(entry)
            } else {
                entry.isPrepared = true
            }
        }
        mp.setOnErrorListener { _, _, _ ->
            entry.hasError = true
            preloadedAudioPlayers.remove(file.id, entry)
            releasePreloadedAudioEntry(entry)
            true
        }
        runCatching {
            synchronized(entry.lock) {
                if (entry.isCancelled) return@runCatching
                mp.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                bindAudioDataSource(ctx, mp, file)
                applyPreferredAudioOutputRoute(mp)
                mp.prepareAsync()
            }
        }.onFailure {
            entry.hasError = true
            preloadedAudioPlayers.remove(file.id, entry)
            releasePreloadedAudioEntry(entry)
        }
    }

    private fun releasePreloadedAudioEntry(entry: PreloadedAudioEntry) {
        entry.isCancelled = true
        playerReleaseExecutor.execute {
            synchronized(entry.lock) {
                runCatching {
                    entry.player.setOnPreparedListener(null)
                    entry.player.setOnCompletionListener(null)
                    entry.player.setOnErrorListener(null)
                    if (entry.isPrepared && runCatching { entry.player.isPlaying }.getOrDefault(false)) {
                        runCatching { entry.player.stop() }
                    }
                    runCatching { entry.player.reset() }
                    runCatching { entry.player.release() }
                }
            }
        }
    }

    private fun warmVideoMediaPlayer(ctx: Context, file: ManagedFile) {
        if (isLowRamMode || isUltraLowRamMode) return
        if (preloadedVideoPlayers.size >= 1) return
        val mp = runCatching { MediaPlayer() }.getOrNull() ?: return
        val entry = PreloadedAudioEntry(fileId = file.id, player = mp, isVideo = true)
        val prev = preloadedVideoPlayers.putIfAbsent(file.id, entry)
        if (prev != null) {
            releasePreloadedAudioEntry(entry)
            return
        }
        mp.setOnVideoSizeChangedListener { _, w, h ->
            if (w > 0 && h > 0) {
                entry.videoWidth = w
                entry.videoHeight = h
            }
        }
        mp.setOnPreparedListener {
            if (entry.isCancelled) {
                releasePreloadedAudioEntry(entry)
            } else {
                entry.isPrepared = true
            }
        }
        mp.setOnErrorListener { _, _, _ ->
            entry.hasError = true
            preloadedVideoPlayers.remove(file.id, entry)
            releasePreloadedAudioEntry(entry)
            true
        }
        runCatching {
            synchronized(entry.lock) {
                if (entry.isCancelled) return@runCatching
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                mp.setVolume(0f, 0f)
                bindAudioDataSource(ctx, mp, file)
                mp.prepareAsync()
            }
        }.onFailure {
            entry.hasError = true
            preloadedVideoPlayers.remove(file.id, entry)
            releasePreloadedAudioEntry(entry)
        }
    }

    private fun clearAllPreloadedAudioPlayers() {
        val snapshot = preloadedAudioPlayers.values.toList()
        preloadedAudioPlayers.clear()
        snapshot.forEach(::releasePreloadedAudioEntry)
    }

    private fun clearAllPreloadedVideoPlayers() {
        val snapshot = preloadedVideoPlayers.values.toList()
        preloadedVideoPlayers.clear()
        snapshot.forEach(::releasePreloadedAudioEntry)
    }

    fun trimMemory(aggressive: Boolean) {
        if (aggressive) {
            audioMetaCache.evictAll()
            videoMetaCache.evictAll()
            clearAllPreloadedAudioPlayers()
            clearAllPreloadedVideoPlayers()
        } else {
            audioMetaCache.trimToSize(10)
            videoMetaCache.trimToSize(10)
            if (preloadedVideoPlayers.size > 1) {
                val keepKey = preloadedVideoPlayers.keys.firstOrNull()
                val iter = preloadedVideoPlayers.entries.iterator()
                while (iter.hasNext()) {
                    val e = iter.next()
                    if (e.key != keepKey) {
                        releasePreloadedAudioEntry(e.value)
                        iter.remove()
                    }
                }
            }
        }
    }

    private fun <T> withActivePlayerLock(player: MediaPlayer, block: (MediaPlayer) -> T): T? {
        val lock = activePlayerLock
        return synchronized(lock) {
            if (mediaPlayer !== player) null
            else runCatching { block(player) }.getOrNull()
        }
    }

    fun markVideoFrameRendered(fileId: String) {
        val st = _state.value
        if (st.isVideo && st.currentFile?.id == fileId && !st.isFirstVideoFrameRendered) {
            _state.update { cur ->
                if (cur.isVideo && cur.currentFile?.id == fileId && !cur.isFirstVideoFrameRendered) {
                    cur.copy(isFirstVideoFrameRendered = true)
                } else cur
            }
        }
    }

    fun attachVideoSurfaceTexture(fileId: String, surfaceTexture: SurfaceTexture) {
        val prevTexture = currentSurfaceTexture
        val prevSurface = currentTextureSurface
        if (prevTexture !== surfaceTexture || prevSurface == null || !prevSurface.isValid) {
            val newSurface = runCatching { Surface(surfaceTexture) }.getOrNull() ?: return
            currentSurfaceTexture = surfaceTexture
            currentTextureSurface = newSurface
            if (prevSurface != null && prevSurface !== newSurface && attachedTextureSurface !== prevSurface) {
                playerReleaseExecutor.execute { runCatching { prevSurface.release() } }
            }
        }
        currentSurfaceFileId = fileId
        val activeSurface = currentTextureSurface ?: return
        if (activeSurface.isValid) {
            surfaceReadySignal.value = surfaceReadySignal.value + 1L
        }
        val st = _state.value
        val player = mediaPlayer ?: return
        val lock = activePlayerLock
        if (st.isVideo && st.currentFile?.id == fileId) {
            if (attachedSurfacePlayer === player && attachedTextureSurface === activeSurface && activeSurface.isValid) return
            val oldSurface = attachedTextureSurface
            val attached = synchronized(lock) {
                if (mediaPlayer !== player || !activeSurface.isValid) false
                else runCatching {
                    player.setSurface(activeSurface)
                    true
                }.getOrDefault(false)
            }
            if (attached) {
                attachedSurfacePlayer = player
                attachedTextureSurface = activeSurface
                attachedSurfaceHolder = null
                if (oldSurface != null && oldSurface !== activeSurface && oldSurface !== currentTextureSurface) {
                    playerReleaseExecutor.execute { runCatching { oldSurface.release() } }
                }
            }
        }
    }

    fun detachVideoSurfaceTexture(surfaceTexture: SurfaceTexture) {
        val surfaceToRelease = if (currentSurfaceTexture === surfaceTexture) {
            currentSurfaceTexture = null
            currentTextureSurface.also { currentTextureSurface = null }
        } else null
        val detachedSurface = attachedTextureSurface
        if (surfaceToRelease != null && detachedSurface === surfaceToRelease) {
            val player = attachedSurfacePlayer ?: mediaPlayer
            val lock = activePlayerLock
            attachedTextureSurface = null
            attachedSurfacePlayer = null
            if (player != null) {
                synchronized(lock) {
                    if (mediaPlayer === player) {
                        runCatching { player.setSurface(null) }
                    }
                }
            }
        }
        if (surfaceToRelease != null) {
            playerReleaseExecutor.execute { runCatching { surfaceToRelease.release() } }
        }
    }

    fun attachVideoSurface(fileId: String, holder: SurfaceHolder) {
        currentSurfaceHolder = holder
        currentSurfaceFileId = fileId
        if (holder.surface?.isValid == true) {
            surfaceReadySignal.value = surfaceReadySignal.value + 1L
        }
        val st = _state.value
        val player = mediaPlayer ?: return
        val lock = activePlayerLock
        if (st.isVideo && st.currentFile?.id == fileId) {
            if (attachedSurfacePlayer === player && attachedSurfaceHolder === holder) return
            val attached = synchronized(lock) {
                if (mediaPlayer !== player || holder.surface?.isValid != true) false
                else runCatching {
                    player.setDisplay(holder)
                    true
                }.getOrDefault(false)
            }
            if (attached) {
                attachedSurfacePlayer = player
                attachedSurfaceHolder = holder
                attachedTextureSurface = null
            }
        }
    }

    fun attachVideoSurfaceView(fileId: String, surfaceView: SurfaceView) {
        currentSurfaceFileId = fileId
        ExoVideoEngine.attachSurfaceView(fileId, surfaceView)
    }

    fun detachVideoSurfaceView(surfaceView: SurfaceView) {
        ExoVideoEngine.detachSurfaceView(surfaceView)
    }

    fun detachVideoSurface(holder: SurfaceHolder) {
        if (currentSurfaceHolder === holder) {
            currentSurfaceHolder = null
        }
        if (attachedSurfaceHolder === holder) {
            val player = attachedSurfacePlayer ?: mediaPlayer
            val lock = activePlayerLock
            attachedSurfaceHolder = null
            attachedSurfacePlayer = null
            if (player != null) {
                synchronized(lock) {
                    if (mediaPlayer === player) {
                        runCatching { player.setDisplay(null) }
                    }
                }
            }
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
        if (_state.value.isVideo && ExoVideoEngine.hasPlayer) {
            ExoVideoEngine.setLooping(loop)
            return
        }
        val player = mediaPlayer ?: return
        if (_state.value.isPrepared) {
            withActivePlayerLock(player) { it.isLooping = loop }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _state.update { it.copy(playbackSpeed = speed) }
        if (_state.value.isVideo && ExoVideoEngine.hasPlayer) {
            ExoVideoEngine.setSpeed(speed)
            appContext?.let { syncForegroundService(it) }
            return
        }
        val player = mediaPlayer
        if (player != null && _state.value.isPrepared) {
            withActivePlayerLock(player) { mp ->
                val params = mp.playbackParams ?: PlaybackParams()
                mp.playbackParams = params.setSpeed(speed)
                if (!_state.value.isPlaying) {
                    mp.pause()
                }
            }
        }
        appContext?.let { syncForegroundService(it) }
    }

    fun onLeftPreviewRoute() {
        val st = _state.value
        val curFile = st.currentFile
        if (curFile != null && st.isVideo) {
            val curPos = if (ExoVideoEngine.hasPlayer) {
                ExoVideoEngine.currentPositionMs
            } else {
                val player = mediaPlayer
                if (player != null) withActivePlayerLock(player) { it.currentPosition } ?: st.positionMs else st.positionMs
            }
            saveVideoResumePosition(curFile.id, curPos, st.durationMs)
            if (!st.backgroundVideoPlay) {
                stopAndDismiss()
            }
        }
    }

    private fun startTrackInternal(
        ctx: Context,
        file: ManagedFile,
        playlist: List<ManagedFile>,
        queueTitle: String = _state.value.activeQueueTitle,
        isVideo: Boolean = _state.value.isVideo,
        initialCover: Bitmap? = null,
        initialSeekMs: Int = 0
    ) {
        val prevState = _state.value
        val prevFile = prevState.currentFile
        if (prevFile != null && prevState.isVideo && prevFile.id != file.id) {
            val prevPos = if (ExoVideoEngine.hasPlayer && ExoVideoEngine.currentFileId == prevFile.id) {
                ExoVideoEngine.currentPositionMs
            } else {
                val oldPlayer = mediaPlayer
                if (oldPlayer != null) withActivePlayerLock(oldPlayer) { it.currentPosition } ?: prevState.positionMs else prevState.positionMs
            }
            saveVideoResumePosition(prevFile.id, prevPos, prevState.durationMs)
        }
        val nowRt = android.os.SystemClock.uptimeMillis()
        val isRapidSwitch = isVideo && (nowRt - lastTrackSwitchUptimeMs) in 1L..240L
        lastTrackSwitchUptimeMs = nowRt
        val gen = playbackGeneration.incrementAndGet()
        acquireCpuWakeLock(ctx, renew = true)
        prepareJob?.cancel()
        prefetchJob?.cancel()
        metaJob?.cancel()
        releasePlayerAndEffects(bumpGeneration = false, keepExoVideoPlayer = isVideo)
        refreshSystemVolume()

        val fallbackTitle = file.name.substringBeforeLast('.').ifBlank { file.name }
        val cachedAudioMeta = if (!isVideo) audioMetaCache.get(file.id) else null
        val cachedVideoMeta = if (isVideo) videoMetaCache.get(file.id) else null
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
                videoWidth = cachedVideoMeta?.width?.takeIf { w -> w > 0 } ?: (immediateArt?.width ?: 0),
                videoHeight = cachedVideoMeta?.height?.takeIf { h -> h > 0 } ?: (immediateArt?.height ?: 0),
                isPrepared = false,
                isPlaying = false,
                durationMs = cachedVideoMeta?.durationMs ?: 0,
                positionMs = initialSeekMs.coerceAtLeast(0),
                title = cachedAudioMeta?.title?.takeIf { s -> s.isNotBlank() } ?: fallbackTitle,
                artist = cachedAudioMeta?.artist.orEmpty(),
                album = cachedAudioMeta?.album.orEmpty(),
                albumArt = immediateArt,
                errorMessage = null
            )
        }

        if (!isVideo) {
            ExoVideoEngine.release()
            persistLastPlayedAudio(file, initialSeekMs, 0, queueTitle, playlist)
        } else {
            startExoVideoInternal(
                ctx = ctx,
                gen = gen,
                file = file,
                playlist = playlist,
                queueTitle = queueTitle,
                initialSeekMs = initialSeekMs
            )
            return
        }

        // Never reuse surface-less preloaded video MediaPlayers — Samsung/Android MediaCodec often outputs blank black video
        val preloaded = if (!isVideo) preloadedAudioPlayers.remove(file.id) else null
        var usePreloaded = preloaded != null && preloaded.isPrepared && !preloaded.hasError && !preloaded.isCancelled
        if (preloaded != null && !usePreloaded) {
            releasePreloadedAudioEntry(preloaded)
        }

        val mp = if (usePreloaded && preloaded != null) preloaded.player else MediaPlayer()
        val mpLock = if (usePreloaded && preloaded != null) preloaded.lock else Any()
        mediaPlayer = mp
        activePlayerLock = mpLock

        fun attachCurrentVideoOutput(player: MediaPlayer) {
            if (!isVideo) return
            val texSurface = currentTextureSurface
            if (texSurface != null && texSurface.isValid &&
                (currentSurfaceFileId == file.id || currentSurfaceFileId.isNullOrBlank())
            ) {
                if (attachedSurfacePlayer !== player || attachedTextureSurface !== texSurface) {
                    val ok = synchronized(mpLock) {
                        if (mediaPlayer !== player || !texSurface.isValid) false
                        else runCatching { player.setSurface(texSurface); true }.getOrDefault(false)
                    }
                    if (ok) {
                        attachedSurfacePlayer = player
                        attachedTextureSurface = texSurface
                        attachedSurfaceHolder = null
                    }
                }
                return
            }
            val holder = currentSurfaceHolder
            if (holder != null && holder.surface?.isValid == true &&
                (currentSurfaceFileId == file.id || currentSurfaceFileId.isNullOrBlank())
            ) {
                if (attachedSurfacePlayer !== player || attachedSurfaceHolder !== holder) {
                    val ok = synchronized(mpLock) {
                        if (mediaPlayer !== player || holder.surface?.isValid != true) false
                        else runCatching { player.setDisplay(holder); true }.getOrDefault(false)
                    }
                    if (ok) {
                        attachedSurfacePlayer = player
                        attachedSurfaceHolder = holder
                        attachedTextureSurface = null
                    }
                }
            }
        }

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
                    if (attachedSurfacePlayer !== player || attachedTextureSurface?.isValid != true) {
                        attachCurrentVideoOutput(player)
                    }
                }
            }
        }

        fun onPlayerReadyToStart(player: MediaPlayer) {
            if (playbackGeneration.get() != gen || mediaPlayer !== player) return
            applyPreferredAudioOutputRoute(player)
            if (!isVideo) {
                val sid = withActivePlayerLock(player) { it.audioSessionId }
                if (sid != null) attachAudioEffects(player, sid)
            } else {
                attachCurrentVideoOutput(player)
                withActivePlayerLock(player) {
                    it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                }
            }
            applyEffectiveVolume(ducked = false)
            val loopNow = _state.value.isLooping
            val speed = _state.value.playbackSpeed
            val startResult = synchronized(mpLock) {
                if (playbackGeneration.get() != gen || mediaPlayer !== player) return@synchronized null
                runCatching {
                    runCatching { player.isLooping = loopNow }
                    if (speed != 1.0f) {
                        runCatching {
                            val params = player.playbackParams ?: PlaybackParams()
                            player.playbackParams = params.setSpeed(speed)
                        }
                    }
                    val totalDur = player.duration.coerceAtLeast(0)
                    val targetSeek = if (initialSeekMs > 0 && (totalDur <= 0 || initialSeekMs < totalDur - 500)) {
                        seekPlayerExact(player, initialSeekMs)
                        initialSeekMs
                    } else 0
                    player.start()
                    totalDur to targetSeek
                }
            } ?: return
            startResult.onSuccess { (totalDur, targetSeek) ->
                consecutiveErrorSkips = 0
                _state.update {
                    it.copy(
                        isPrepared = true,
                        isPlaying = true,
                        durationMs = totalDur,
                        positionMs = targetSeek,
                        errorMessage = null
                    )
                }
                if (!isVideo) {
                    persistLastPlayedAudio(file, targetSeek, totalDur, queueTitle, playlist)
                    setWasPlayingBeforeKill(true)
                }
                startPositionTicker()
                syncForegroundService(ctx)
                prefetchSurroundingMedia(ctx, playlist, file.id, isVideo = isVideo)
            }.onFailure { err ->
                releaseCpuWakeLock()
                setWasPlayingBeforeKill(false)
                _state.update {
                    it.copy(
                        isPrepared = false,
                        isPlaying = false,
                        errorMessage = err.message ?: "Playback could not start."
                    )
                }
                syncForegroundService(ctx)
            }
        }

        mp.setOnPreparedListener { player ->
            onPlayerReadyToStart(player)
        }

        mp.setOnCompletionListener { player ->
            if (playbackGeneration.get() != gen || mediaPlayer !== player) return@setOnCompletionListener
            val st = _state.value
            val list = resolveContinuationQueue(file, st.playlist, st.isVideo)
            if (st.isVideo) {
                clearVideoResumePosition(file.id)
                when (st.playMode) {
                    PlaybackPlayMode.LOOP_ONE -> {
                        runCatching {
                            seekPlayerExact(player, 0)
                            player.start()
                            _state.update { it.copy(isPlaying = true, positionMs = 0) }
                        }
                        return@setOnCompletionListener
                    }
                    PlaybackPlayMode.OFF -> {
                        releaseCpuWakeLock()
                        _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                        stopPositionTicker()
                        syncForegroundService(ctx)
                        return@setOnCompletionListener
                    }
                    PlaybackPlayMode.SHUFFLE -> {
                        val candidates = list.filter { it.id != file.id }
                        if (candidates.isNotEmpty()) {
                            recordShuffleHistory(file.id)
                            val pick = candidates.random()
                            currentSurfaceFileId = pick.id
                            _autoSwitchedFile.tryEmit(file.id to pick)
                            startTrackInternal(
                                ctx = ctx,
                                file = pick,
                                playlist = list,
                                queueTitle = st.activeQueueTitle,
                                isVideo = true,
                                initialSeekMs = getSavedVideoResumePosition(pick.id)
                            )
                            return@setOnCompletionListener
                        }
                    }
                    PlaybackPlayMode.FOLLOW_ORDER -> {
                        val idx = findTrackIndexInQueue(file, list)
                        if (idx in 0 until list.lastIndex) {
                            recordShuffleHistory(file.id)
                            val nextItem = list[idx + 1]
                            currentSurfaceFileId = nextItem.id
                            _autoSwitchedFile.tryEmit(file.id to nextItem)
                            startTrackInternal(
                                ctx = ctx,
                                file = nextItem,
                                playlist = list,
                                queueTitle = st.activeQueueTitle,
                                isVideo = true,
                                initialSeekMs = getSavedVideoResumePosition(nextItem.id)
                            )
                            return@setOnCompletionListener
                        }
                    }
                }
                releaseCpuWakeLock()
                _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                stopPositionTicker()
                syncForegroundService(ctx)
                return@setOnCompletionListener
            }

            when (st.playMode) {
                PlaybackPlayMode.LOOP_ONE -> return@setOnCompletionListener
                PlaybackPlayMode.OFF -> {
                    releaseCpuWakeLock()
                    setWasPlayingBeforeKill(false)
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                    stopPositionTicker()
                    syncForegroundService(ctx)
                }
                PlaybackPlayMode.FOLLOW_ORDER -> {
                    val idx = findTrackIndexInQueue(file, list)
                    val nextItem = when {
                        idx in 0 until list.lastIndex -> list[idx + 1]
                        idx == -1 && list.isNotEmpty() -> list.first()
                        else -> null
                    }
                    if (nextItem != null) {
                        acquireCpuWakeLock(ctx, renew = true)
                        recordShuffleHistory(file.id)
                        startTrackInternal(ctx, nextItem, list, st.activeQueueTitle, isVideo = false)
                    } else {
                        releaseCpuWakeLock()
                        setWasPlayingBeforeKill(false)
                        _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                        stopPositionTicker()
                        syncForegroundService(ctx)
                    }
                }
                PlaybackPlayMode.SHUFFLE -> {
                    val candidates = list.filter { it.id != file.id }
                    if (candidates.isNotEmpty()) {
                        acquireCpuWakeLock(ctx, renew = true)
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
                        releaseCpuWakeLock()
                        setWasPlayingBeforeKill(false)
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
                val st = _state.value
                val list = resolveContinuationQueue(file, st.playlist, st.isVideo)
                val fileMissingNow = FileUtils.resolveExistingLocalFile(file) == null &&
                    !file.mediaContentUri.startsWith("content://") &&
                    !file.uriString.startsWith("content://")
                if (fileMissingNow) {
                    handleMissingFileSilently(ctx, file, list, st.isVideo, st.activeQueueTitle)
                    return@setOnErrorListener true
                }
                releaseCpuWakeLock()
                setWasPlayingBeforeKill(false)
                val friendlyMsg = when (extra) {
                    MediaPlayer.MEDIA_ERROR_UNSUPPORTED -> "This file uses an unsupported codec. Open in another player or convert to MP4/MP3."
                    MediaPlayer.MEDIA_ERROR_MALFORMED -> "This media file appears damaged or truncated. Try opening externally."
                    else -> "Unable to play this format in-app ($what / $extra). Open in another app or convert it."
                }
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isPrepared = false,
                        errorMessage = friendlyMsg
                    )
                }
                syncForegroundService(ctx)
            }
            true
        }

        if (usePreloaded) {
            onPlayerReadyToStart(mp)
        } else {
            prepareJob = scope.launch(Dispatchers.IO) {
                // Coalesce rapid 2-3 video flicks so only one hardware decoder spins up
                if (isRapidSwitch) {
                    delay(55L)
                    if (playbackGeneration.get() != gen || mediaPlayer !== mp) return@launch
                }
                val boundOk = runCatching {
                    val verifiedSize = resolveFreshFileSizeBytes(ctx, file)
                    if (verifiedSize <= 0L) throw FileNotFoundException("MISSING_FILE: ${file.name}")
                    synchronized(mpLock) {
                        if (playbackGeneration.get() != gen || mediaPlayer !== mp) return@runCatching false
                        mp.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
                        mp.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setContentType(if (isVideo) AudioAttributes.CONTENT_TYPE_MOVIE else AudioAttributes.CONTENT_TYPE_MUSIC)
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .build()
                        )
                        bindAudioDataSource(ctx, mp, file)
                    }
                    true
                }
                if (boundOk.isFailure) {
                    val err = boundOk.exceptionOrNull()
                    if (err !is kotlinx.coroutines.CancellationException) {
                        withContext(Dispatchers.Main.immediate) {
                            if (playbackGeneration.get() == gen && mediaPlayer === mp) {
                                if (isMissingFileError(err)) {
                                    handleMissingFileSilently(ctx, file, playlist, isVideo, queueTitle)
                                } else {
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
                    }
                    return@launch
                }
                if (boundOk.getOrDefault(false) != true) return@launch

                // Wait for TextureView Surface (or SurfaceView holder) to become valid before prepareAsync
                if (isVideo && !_state.value.backgroundVideoPlay) {
                    withTimeoutOrNull(850L) {
                        surfaceReadySignal.first {
                            playbackGeneration.get() != gen ||
                                (currentSurfaceFileId == file.id &&
                                    (currentTextureSurface?.isValid == true || currentSurfaceHolder?.surface?.isValid == true))
                        }
                    }
                }

                withContext(Dispatchers.Main.immediate) {
                    if (playbackGeneration.get() != gen || mediaPlayer !== mp) {
                        return@withContext
                    }
                    runCatching {
                        synchronized(mpLock) {
                            if (playbackGeneration.get() != gen || mediaPlayer !== mp) return@synchronized
                            if (isVideo) {
                                attachCurrentVideoOutput(mp)
                            }
                            mp.prepareAsync()
                        }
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
        }

        // Load artwork/metadata asynchronously AFTER prepareAsync so playback starts without I/O contention
        metaJob?.cancel()
        if (isVideo) {
            if (immediateArt == null) {
                metaJob = scope.launch(Dispatchers.IO) {
                    delay(450L)
                    if (playbackGeneration.get() != gen || _state.value.currentFile?.id != file.id) return@launch
                    val cover = loadVideoCoverThumbnail(ctx, file, maxDimPx = 640, forFullscreen = true)
                    if (cover != null && _state.value.currentFile?.id == file.id) {
                        _state.update { cur ->
                            cur.copy(
                                albumArt = cur.albumArt ?: cover,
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

    private fun startExoVideoInternal(
        ctx: Context,
        gen: Long,
        file: ManagedFile,
        playlist: List<ManagedFile>,
        queueTitle: String,
        initialSeekMs: Int
    ) {
        val stNow = _state.value
        val vol = when {
            stNow.isMuted -> 0f
            stNow.balanceEnabled -> ((stNow.leftBalance + stNow.rightBalance) * 0.5f).coerceIn(0f, 1f)
            else -> 1f
        }
        currentSurfaceFileId = file.id
        ExoVideoEngine.play(
            ctx = ctx,
            scope = scope,
            file = file,
            initialSeekMs = initialSeekMs,
            looping = stNow.isLooping,
            speed = stNow.playbackSpeed,
            volume = vol,
            lowRam = isLowRamMode || isUltraLowRamMode,
            listener = object : ExoVideoEngine.Listener {
                override fun onVideoPrepared(fileId: String, durationMs: Int, isPlaying: Boolean) {
                    if (playbackGeneration.get() != gen || _state.value.currentFile?.id != fileId) return
                    consecutiveErrorSkips = 0
                    _state.update {
                        it.copy(
                            isPrepared = true,
                            isPlaying = isPlaying,
                            durationMs = durationMs.coerceAtLeast(it.durationMs),
                            positionMs = ExoVideoEngine.currentPositionMs,
                            errorMessage = null
                        )
                    }
                    if (isPlaying) {
                        startPositionTicker()
                    }
                    syncForegroundService(ctx)
                    prefetchSurroundingMedia(ctx, playlist, file.id, isVideo = true)
                }

                override fun onVideoPlayingChanged(fileId: String, isPlaying: Boolean) {
                    if (playbackGeneration.get() != gen || _state.value.currentFile?.id != fileId) return
                    _state.update { it.copy(isPlaying = isPlaying, positionMs = ExoVideoEngine.currentPositionMs) }
                    if (isPlaying) {
                        acquireCpuWakeLock(ctx, renew = true)
                        startPositionTicker()
                    } else {
                        stopPositionTicker()
                        releaseCpuWakeLock()
                        saveVideoResumePosition(fileId, ExoVideoEngine.currentPositionMs, _state.value.durationMs)
                    }
                    syncForegroundService(ctx)
                }

                override fun onVideoSizeChanged(fileId: String, width: Int, height: Int) {
                    if (playbackGeneration.get() != gen || _state.value.currentFile?.id != fileId) return
                    if (width > 0 && height > 0) {
                        _state.update { it.copy(videoWidth = width, videoHeight = height) }
                    }
                }

                override fun onFirstFrameRendered(fileId: String) {
                    if (playbackGeneration.get() != gen || _state.value.currentFile?.id != fileId) return
                    _state.update { it.copy(isFirstVideoFrameRendered = true) }
                }

                override fun onVideoEnded(fileId: String) {
                    if (playbackGeneration.get() != gen || _state.value.currentFile?.id != fileId) return
                    val st = _state.value
                    val list = resolveContinuationQueue(file, st.playlist, isVideo = true)
                    clearVideoResumePosition(file.id)
                    when (st.playMode) {
                        PlaybackPlayMode.LOOP_ONE -> {
                            ExoVideoEngine.seekTo(0)
                            ExoVideoEngine.resume()
                            _state.update { it.copy(isPlaying = true, positionMs = 0) }
                        }
                        PlaybackPlayMode.OFF -> {
                            releaseCpuWakeLock()
                            stopPositionTicker()
                            _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                            syncForegroundService(ctx)
                        }
                        PlaybackPlayMode.SHUFFLE -> {
                            val candidates = list.filter { it.id != file.id }
                            if (candidates.isNotEmpty()) {
                                recordShuffleHistory(file.id)
                                val pick = candidates.random()
                                currentSurfaceFileId = pick.id
                                _autoSwitchedFile.tryEmit(file.id to pick)
                                startTrackInternal(
                                    ctx = ctx,
                                    file = pick,
                                    playlist = list,
                                    queueTitle = st.activeQueueTitle,
                                    isVideo = true,
                                    initialSeekMs = getSavedVideoResumePosition(pick.id)
                                )
                            } else {
                                releaseCpuWakeLock()
                                stopPositionTicker()
                                _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                                syncForegroundService(ctx)
                            }
                        }
                        PlaybackPlayMode.FOLLOW_ORDER -> {
                            val idx = findTrackIndexInQueue(file, list)
                            if (idx in 0 until list.lastIndex) {
                                recordShuffleHistory(file.id)
                                val nextItem = list[idx + 1]
                                currentSurfaceFileId = nextItem.id
                                _autoSwitchedFile.tryEmit(file.id to nextItem)
                                startTrackInternal(
                                    ctx = ctx,
                                    file = nextItem,
                                    playlist = list,
                                    queueTitle = st.activeQueueTitle,
                                    isVideo = true,
                                    initialSeekMs = getSavedVideoResumePosition(nextItem.id)
                                )
                            } else {
                                releaseCpuWakeLock()
                                stopPositionTicker()
                                _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                                syncForegroundService(ctx)
                            }
                        }
                    }
                }

                override fun onVideoError(fileId: String, message: String, isMissingFile: Boolean) {
                    if (playbackGeneration.get() != gen || _state.value.currentFile?.id != fileId) return
                    stopPositionTicker()
                    if (isMissingFile) {
                        val list = resolveContinuationQueue(file, _state.value.playlist, isVideo = true)
                        handleMissingFileSilently(ctx, file, list, isVideo = true, queueTitle = queueTitle)
                        return
                    }
                    releaseCpuWakeLock()
                    _state.update {
                        it.copy(
                            isPrepared = false,
                            isPlaying = false,
                            errorMessage = message
                        )
                    }
                    syncForegroundService(ctx)
                }
            }
        )
    }

    fun togglePlayPause() {
        val ctx = appContext ?: return
        val st = _state.value
        if (st.isVideo && ExoVideoEngine.hasPlayer) {
            val nowPlaying = ExoVideoEngine.togglePlayPause()
            val pos = ExoVideoEngine.currentPositionMs
            if (nowPlaying) {
                acquireCpuWakeLock(ctx, renew = true)
                _state.update { it.copy(isPlaying = true, positionMs = pos) }
                startPositionTicker()
            } else {
                stopPositionTicker()
                releaseCpuWakeLock()
                _state.update { it.copy(isPlaying = false, positionMs = pos) }
                st.currentFile?.let { saveVideoResumePosition(it.id, pos, st.durationMs) }
            }
            syncForegroundService(ctx)
            return
        }
        val player = mediaPlayer
        if (player == null) {
            // Cold-restored last played audio: prepare & resume from saved position on first Play tap
            val restored = st.currentFile
            if (restored != null && !st.isVideo) {
                val queue = resolveContinuationQueue(restored, st.playlist, isVideo = false).ifEmpty { listOf(restored) }
                val resumeSeek = restoredPendingSeekMs.coerceAtLeast(st.positionMs)
                restoredPendingSeekMs = 0
                startTrackInternal(
                    ctx = ctx,
                    file = restored,
                    playlist = queue,
                    queueTitle = st.activeQueueTitle,
                    isVideo = false,
                    initialCover = st.albumArt,
                    initialSeekMs = resumeSeek
                )
            }
            return
        }
        if (!st.isPrepared) return
        val result = withActivePlayerLock(player) { mp ->
            val playingNow = mp.isPlaying
            val curPos = runCatching { mp.currentPosition }.getOrDefault(st.positionMs)
            if (playingNow) {
                mp.pause()
                false to curPos
            } else {
                val dur = st.durationMs
                val startPos = if (dur > 0 && st.positionMs >= dur - 250) {
                    mp.seekTo(0)
                    0
                } else st.positionMs
                mp.start()
                true to startPos
            }
        } ?: return

        val (nowPlaying, resolvedPos) = result
        if (!nowPlaying) {
            stopPositionTicker()
            releaseCpuWakeLock()
            setWasPlayingBeforeKill(false)
            val queue = if (!st.isVideo && st.currentFile != null) {
                resolveContinuationQueue(st.currentFile, st.playlist, isVideo = false)
            } else st.playlist
            _state.update { it.copy(isPlaying = false, positionMs = resolvedPos, playlist = queue) }
            if (!st.isVideo && st.currentFile != null) {
                persistLastPlayedAudio(st.currentFile, resolvedPos, st.durationMs, st.activeQueueTitle, queue)
            } else if (st.isVideo && st.currentFile != null) {
                saveVideoResumePosition(st.currentFile.id, resolvedPos, st.durationMs)
            }
        } else {
            acquireCpuWakeLock(ctx, renew = true)
            if (!st.isVideo) {
                setWasPlayingBeforeKill(true)
            }
            val dur = st.durationMs
            val queue = if (!st.isVideo && st.currentFile != null) {
                resolveContinuationQueue(st.currentFile, st.playlist, isVideo = false)
            } else st.playlist
            _state.update { it.copy(isPlaying = true, positionMs = resolvedPos, playlist = queue) }
            if (!st.isVideo && st.currentFile != null && queue.size > st.playlist.size) {
                persistLastPlayedAudio(st.currentFile, resolvedPos, dur, st.activeQueueTitle, queue)
                prefetchSurroundingMedia(ctx, queue, st.currentFile.id, isVideo = false)
            }
            startPositionTicker()
        }
        syncForegroundService(ctx)
    }

    fun pause() {
        val st = _state.value
        if (st.isVideo && ExoVideoEngine.hasPlayer) {
            val curPos = ExoVideoEngine.currentPositionMs
            ExoVideoEngine.pause()
            stopPositionTicker()
            releaseCpuWakeLock()
            _state.update { it.copy(isPlaying = false, positionMs = curPos) }
            st.currentFile?.let { saveVideoResumePosition(it.id, curPos, st.durationMs) }
            appContext?.let { syncForegroundService(it) }
            return
        }
        val player = mediaPlayer ?: return
        if (!st.isPrepared) return
        val curPos = withActivePlayerLock(player) { mp ->
            if (mp.isPlaying) {
                val p = runCatching { mp.currentPosition }.getOrDefault(st.positionMs)
                mp.pause()
                p
            } else null
        } ?: return
        stopPositionTicker()
        releaseCpuWakeLock()
        setWasPlayingBeforeKill(false)
        _state.update { it.copy(isPlaying = false, positionMs = curPos) }
        if (!st.isVideo && st.currentFile != null) {
            persistLastPlayedAudio(st.currentFile, curPos, st.durationMs, st.activeQueueTitle, st.playlist)
        } else if (st.isVideo && st.currentFile != null) {
            saveVideoResumePosition(st.currentFile.id, curPos, st.durationMs)
        }
        appContext?.let { syncForegroundService(it) }
    }

    private fun seekPlayerExact(player: MediaPlayer, targetMs: Int) {
        val safeTarget = targetMs.coerceAtLeast(0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            player.seekTo(safeTarget.toLong(), MediaPlayer.SEEK_CLOSEST)
        } else {
            player.seekTo(safeTarget)
        }
    }

    fun seekTo(targetMs: Int) {
        val st = _state.value
        if (st.isVideo && ExoVideoEngine.hasPlayer) {
            val maxDur = st.durationMs.coerceAtLeast(ExoVideoEngine.durationMs).coerceAtLeast(0)
            val clamped = targetMs.coerceIn(0, maxDur)
            ExoVideoEngine.seekTo(clamped)
            _state.update { it.copy(positionMs = clamped) }
            st.currentFile?.let { saveVideoResumePosition(it.id, clamped, maxDur) }
            appContext?.let { syncForegroundService(it) }
            return
        }
        val player = mediaPlayer ?: return
        if (!st.isPrepared) return
        val maxDur = st.durationMs.coerceAtLeast(0)
        val clamped = targetMs.coerceIn(0, maxDur)
        val sought = withActivePlayerLock(player) { mp ->
            seekPlayerExact(mp, clamped)
            true
        } ?: return
        if (sought) {
            _state.update { it.copy(positionMs = clamped) }
            if (!st.isVideo && st.currentFile != null) {
                persistLastPlayedAudio(st.currentFile, clamped, st.durationMs, st.activeQueueTitle, st.playlist)
            } else if (st.isVideo && st.currentFile != null) {
                saveVideoResumePosition(st.currentFile.id, clamped, st.durationMs)
            }
            appContext?.let { syncForegroundService(it) }
        }
    }

    fun seekBy(deltaMs: Int) {
        val st = _state.value
        if (st.isVideo && ExoVideoEngine.hasPlayer) {
            val livePos = ExoVideoEngine.currentPositionMs.coerceAtLeast(0)
            val dur = st.durationMs.coerceAtLeast(ExoVideoEngine.durationMs).coerceAtLeast(0)
            val target = livePos + deltaMs
            if (deltaMs > 0 && dur > 0 && target >= dur - 250) {
                val curFile = st.currentFile
                val ctx = appContext
                if (curFile != null && ctx != null) {
                    clearVideoResumePosition(curFile.id)
                    when (st.playMode) {
                        PlaybackPlayMode.LOOP_ONE -> seekTo(0)
                        PlaybackPlayMode.OFF -> {
                            ExoVideoEngine.pause()
                            ExoVideoEngine.seekTo(dur)
                            stopPositionTicker()
                            releaseCpuWakeLock()
                            _state.update { it.copy(isPlaying = false, positionMs = dur) }
                            syncForegroundService(ctx)
                        }
                        PlaybackPlayMode.FOLLOW_ORDER -> {
                            val list = resolveContinuationQueue(curFile, st.playlist, isVideo = true)
                            val idx = findTrackIndexInQueue(curFile, list)
                            if (idx in 0 until list.lastIndex) {
                                val nextItem = list[idx + 1]
                                currentSurfaceFileId = nextItem.id
                                _autoSwitchedFile.tryEmit(curFile.id to nextItem)
                                startTrackInternal(ctx, nextItem, list, st.activeQueueTitle, isVideo = true)
                            } else {
                                ExoVideoEngine.pause()
                                stopPositionTicker()
                                releaseCpuWakeLock()
                                _state.update { it.copy(isPlaying = false, positionMs = dur) }
                                syncForegroundService(ctx)
                            }
                        }
                        PlaybackPlayMode.SHUFFLE -> {
                            val list = resolveContinuationQueue(curFile, st.playlist, isVideo = true)
                            val pick = list.filter { it.id != curFile.id && it.sizeBytes > 0L }.randomOrNull()
                            if (pick != null) {
                                recordShuffleHistory(curFile.id)
                                currentSurfaceFileId = pick.id
                                _autoSwitchedFile.tryEmit(curFile.id to pick)
                                startTrackInternal(ctx, pick, list, st.activeQueueTitle, isVideo = true)
                            } else {
                                ExoVideoEngine.pause()
                                stopPositionTicker()
                                releaseCpuWakeLock()
                                _state.update { it.copy(isPlaying = false, positionMs = dur) }
                                syncForegroundService(ctx)
                            }
                        }
                    }
                    return
                }
            }
            seekTo(target.coerceAtLeast(0))
            return
        }
        val player = mediaPlayer ?: return
        if (!st.isPrepared) return
        val livePos = (withActivePlayerLock(player) { it.currentPosition } ?: st.positionMs).coerceAtLeast(0)
        val dur = st.durationMs.coerceAtLeast(0)
        val target = livePos + deltaMs
        if (deltaMs > 0 && dur > 0 && target >= dur - 250) {
            val curFile = st.currentFile
            val ctx = appContext
            if (curFile != null && ctx != null) {
                if (st.isVideo) clearVideoResumePosition(curFile.id)
                when (st.playMode) {
                    PlaybackPlayMode.LOOP_ONE -> seekTo(0)
                    PlaybackPlayMode.OFF -> {
                        runCatching {
                            player.pause()
                            seekPlayerExact(player, dur)
                        }
                        stopPositionTicker()
                        releaseCpuWakeLock()
                        _state.update { it.copy(isPlaying = false, positionMs = dur) }
                        syncForegroundService(ctx)
                    }
                    PlaybackPlayMode.FOLLOW_ORDER -> {
                        val list = resolveContinuationQueue(curFile, st.playlist, st.isVideo)
                        val idx = findTrackIndexInQueue(curFile, list)
                        if (idx in 0 until list.lastIndex) {
                            val nextItem = list[idx + 1]
                            if (st.isVideo) {
                                currentSurfaceFileId = nextItem.id
                                _autoSwitchedFile.tryEmit(curFile.id to nextItem)
                            }
                            startTrackInternal(ctx, nextItem, list, st.activeQueueTitle, isVideo = st.isVideo)
                        } else {
                            runCatching { player.pause() }
                            stopPositionTicker()
                            releaseCpuWakeLock()
                            _state.update { it.copy(isPlaying = false, positionMs = dur) }
                            syncForegroundService(ctx)
                        }
                    }
                    PlaybackPlayMode.SHUFFLE -> {
                        val list = resolveContinuationQueue(curFile, st.playlist, st.isVideo)
                        val candidates = list.filter { it.id != curFile.id && it.sizeBytes > 0L }
                        val pick = candidates.randomOrNull()
                        if (pick != null) {
                            recordShuffleHistory(curFile.id)
                            if (st.isVideo) {
                                currentSurfaceFileId = pick.id
                                _autoSwitchedFile.tryEmit(curFile.id to pick)
                            }
                            startTrackInternal(ctx, pick, list, st.activeQueueTitle, isVideo = st.isVideo)
                        } else {
                            runCatching { player.pause() }
                            stopPositionTicker()
                            releaseCpuWakeLock()
                            _state.update { it.copy(isPlaying = false, positionMs = dur) }
                            syncForegroundService(ctx)
                        }
                    }
                }
                return
            }
        }
        seekTo(target.coerceAtLeast(0))
    }

    fun playNext() {
        val ctx = appContext ?: return
        val st = _state.value
        val cur = st.currentFile ?: return
        val list = resolveContinuationQueue(cur, st.playlist, st.isVideo)
        if (list.isEmpty()) return
        lastSwitchDirection = 1
        restoredPendingSeekMs = 0
        playLaunchJob?.cancel()

        if (st.playMode == PlaybackPlayMode.SHUFFLE && list.size > 1) {
            val candidates = list.filter { it.id != cur.id && it.sizeBytes > 0L }
            val pick = candidates.randomOrNull() ?: list.filter { it.id != cur.id }.randomOrNull()
            if (pick != null) {
                recordShuffleHistory(cur.id)
                if (st.isVideo) {
                    currentSurfaceFileId = pick.id
                    _autoSwitchedFile.tryEmit(cur.id to pick)
                }
                val seek = if (st.isVideo) getSavedVideoResumePosition(pick.id) else 0
                startTrackInternal(ctx, pick, list, st.activeQueueTitle, isVideo = st.isVideo, initialSeekMs = seek)
                return
            }
        }

        val idx = findTrackIndexInQueue(cur, list)
        var nextFile: ManagedFile? = null
        if (list.size > 1) {
            for (step in 1..list.size) {
                val candIdx = ((if (idx >= 0) idx else -1) + step) % list.size
                val cand = list[candIdx]
                if (cand.id != cur.id && cand.sizeBytes > 0L) {
                    nextFile = cand
                    break
                }
            }
        }
        if (nextFile != null) {
            recordShuffleHistory(cur.id)
            if (st.isVideo) {
                currentSurfaceFileId = nextFile.id
                _autoSwitchedFile.tryEmit(cur.id to nextFile)
            }
            val seek = if (st.isVideo) getSavedVideoResumePosition(nextFile.id) else 0
            startTrackInternal(ctx, nextFile, list, st.activeQueueTitle, isVideo = st.isVideo, initialSeekMs = seek)
        } else {
            seekTo(0)
        }
    }

    fun playPrevious() {
        val ctx = appContext ?: return
        val st = _state.value
        val cur = st.currentFile ?: return
        val list = resolveContinuationQueue(cur, st.playlist, st.isVideo)
        if (list.isEmpty()) return
        lastSwitchDirection = -1
        restoredPendingSeekMs = 0
        playLaunchJob?.cancel()

        if (st.playMode == PlaybackPlayMode.SHUFFLE) {
            while (shuffleHistory.isNotEmpty()) {
                val prevId = shuffleHistory.removeLast()
                val prevTrack = list.firstOrNull { it.id == prevId && it.sizeBytes > 0L }
                if (prevTrack != null && prevTrack.id != cur.id) {
                    if (st.isVideo) {
                        currentSurfaceFileId = prevTrack.id
                        _autoSwitchedFile.tryEmit(cur.id to prevTrack)
                    }
                    val seek = if (st.isVideo) getSavedVideoResumePosition(prevTrack.id) else 0
                    startTrackInternal(ctx, prevTrack, list, st.activeQueueTitle, isVideo = st.isVideo, initialSeekMs = seek)
                    return
                }
            }
        }

        val idx = findTrackIndexInQueue(cur, list)
        var prevFile: ManagedFile? = null
        if (list.size > 1) {
            val base = if (idx >= 0) idx else 0
            for (step in 1..list.size) {
                val candIdx = ((base - step) % list.size + list.size) % list.size
                val cand = list[candIdx]
                if (cand.id != cur.id && cand.sizeBytes > 0L) {
                    prevFile = cand
                    break
                }
            }
        }
        if (prevFile != null) {
            if (st.isVideo) {
                currentSurfaceFileId = prevFile.id
                _autoSwitchedFile.tryEmit(cur.id to prevFile)
            }
            val seek = if (st.isVideo) getSavedVideoResumePosition(prevFile.id) else 0
            startTrackInternal(ctx, prevFile, list, st.activeQueueTitle, isVideo = st.isVideo, initialSeekMs = seek)
        } else {
            seekTo(0)
        }
    }

    fun cyclePlayMode() {
        val nextMode = _state.value.playMode.next()
        val loopSingle = nextMode == PlaybackPlayMode.LOOP_ONE
        _state.update { it.copy(playMode = nextMode, isLooping = loopSingle) }
        playbackPrefs?.edit()?.putString("play_mode", nextMode.name)?.apply()
        if (_state.value.isVideo && ExoVideoEngine.hasPlayer) {
            ExoVideoEngine.setLooping(loopSingle)
        } else if (_state.value.isPrepared) {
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
        val currentState = _state.value
        val next = if (currentState.reverbPreset == option) ReverbPresetOption.NONE else option

        if (currentState.reverbPreset == ReverbPresetOption.NONE && next != ReverbPresetOption.NONE) {
            preEffectSnapshot = PreEffectSnapshot(
                eqEnabled = currentState.eqEnabled,
                selectedPresetIndex = currentState.selectedPresetIndex,
                bandLevels = currentState.bands.map { it.levelMb },
                virtualizerEnabled = currentState.virtualizerEnabled,
                virtualizerStrength = currentState.virtualizerStrength,
                amplifierEnabled = currentState.amplifierEnabled,
                amplifierPercent = currentState.amplifierPercent
            )
        }

        _state.update { it.copy(reverbPreset = next) }
        applyAcousticProfile(next, mediaPlayer)
    }

    private fun reverbSendLevelFor(option: ReverbPresetOption): Float = when (option) {
        ReverbPresetOption.NONE -> 0f
        ReverbPresetOption.SMALL_ROOM -> 0.55f
        ReverbPresetOption.MIDDLE_ROOM -> 0.70f
        ReverbPresetOption.LARGE_ROOM -> 0.85f
        ReverbPresetOption.MEDIUM_HALL -> 0.90f
        ReverbPresetOption.LARGE_HALL -> 0.98f
        ReverbPresetOption.PLATE -> 0.78f
        ReverbPresetOption.VOCALS -> 0.45f
    }

    private fun applyAcousticProfile(option: ReverbPresetOption, player: MediaPlayer?) {
        val isActive = option != ReverbPresetOption.NONE
        val sendLevel = reverbSendLevelFor(option)
        runCatching {
            presetReverb?.let { rev ->
                rev.preset = option.preset
                rev.enabled = isActive
            }
            if (player != null && presetReverb != null) {
                runCatching { player.setAuxEffectSendLevel(sendLevel) }
            }
        }

        val st = _state.value
        if (!isActive) {
            val snap = preEffectSnapshot
            preEffectSnapshot = null
            if (snap != null) {
                runCatching {
                    equalizer?.let { eq ->
                        eq.enabled = snap.eqEnabled
                        val numBands = eq.numberOfBands.toInt().coerceAtMost(snap.bandLevels.size)
                        for (i in 0 until numBands) {
                            eq.setBandLevel(i.toShort(), snap.bandLevels[i])
                        }
                    }
                    virtualizer?.let { virt ->
                        virt.enabled = snap.virtualizerEnabled
                        runCatching { virt.setStrength((snap.virtualizerStrength * 1000f).toInt().toShort()) }
                    }
                    loudnessEnhancer?.let { le ->
                        le.enabled = snap.amplifierEnabled
                        le.setTargetGain((snap.amplifierPercent * 1800f).toInt())
                    }
                }
                _state.update { cur ->
                    cur.copy(
                        eqEnabled = snap.eqEnabled,
                        selectedPresetIndex = snap.selectedPresetIndex,
                        bands = cur.bands.mapIndexed { idx, band ->
                            band.copy(levelMb = snap.bandLevels.getOrElse(idx) { 0 })
                        },
                        virtualizerEnabled = snap.virtualizerEnabled,
                        virtualizerStrength = snap.virtualizerStrength,
                        amplifierEnabled = snap.amplifierEnabled,
                        amplifierPercent = snap.amplifierPercent
                    )
                }
            }
            return
        }

        // Real audible DSP acoustic contours paired with auxiliary PresetReverb
        val (bandTargetsMb, virtStrength, ampBoostPct) = when (option) {
            ReverbPresetOption.VOCALS -> Triple(listOf(-350, -100, 480, 680, 260), 0.28f, 0.24f)
            ReverbPresetOption.SMALL_ROOM -> Triple(listOf(180, 280, 120, -150, -240), 0.38f, 0.08f)
            ReverbPresetOption.MIDDLE_ROOM -> Triple(listOf(220, 320, 180, 120, -80), 0.56f, 0.12f)
            ReverbPresetOption.LARGE_ROOM -> Triple(listOf(360, 220, -100, 220, 180), 0.74f, 0.14f)
            ReverbPresetOption.MEDIUM_HALL -> Triple(listOf(420, 260, 60, 260, 320), 0.86f, 0.16f)
            ReverbPresetOption.LARGE_HALL -> Triple(listOf(520, 320, -140, 340, 460), 1.00f, 0.20f)
            ReverbPresetOption.PLATE -> Triple(listOf(-220, 120, 380, 620, 780), 0.66f, 0.18f)
            ReverbPresetOption.NONE -> Triple(listOf(0, 0, 0, 0, 0), 0f, 0f)
        }

        runCatching {
            equalizer?.let { eq ->
                eq.enabled = true
                val minMb = st.minLevelMb.toInt()
                val maxMb = st.maxLevelMb.toInt()
                val count = eq.numberOfBands.toInt().coerceAtMost(bandTargetsMb.size)
                for (i in 0 until count) {
                    val lvl = bandTargetsMb[i].coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(i.toShort(), lvl)
                }
            }
            virtualizer?.let { virt ->
                virt.enabled = true
                runCatching { virt.setStrength((virtStrength * 1000f).toInt().toShort()) }
            }
            loudnessEnhancer?.let { le ->
                val targetAmp = maxOf(st.amplifierPercent, ampBoostPct)
                le.enabled = true
                le.setTargetGain((targetAmp * 1800f).toInt())
            }
        }

        _state.update { cur ->
            val minMb = cur.minLevelMb.toInt()
            val maxMb = cur.maxLevelMb.toInt()
            cur.copy(
                eqEnabled = true,
                selectedPresetIndex = 0,
                bands = cur.bands.mapIndexed { idx, band ->
                    val lvl = bandTargetsMb.getOrElse(idx) { 0 }.coerceIn(minMb, maxMb).toShort()
                    band.copy(levelMb = lvl)
                },
                virtualizerEnabled = true,
                virtualizerStrength = virtStrength,
                amplifierEnabled = true,
                amplifierPercent = maxOf(cur.amplifierPercent, ampBoostPct)
            )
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
        val wasAudio = !_state.value.isVideo
        stopPositionTicker()
        releaseCpuWakeLock()
        setWasPlayingBeforeKill(false)
        prefetchJob?.cancel()
        metaJob?.cancel()
        releasePlayerAndEffects()
        clearAllPreloadedAudioPlayers()
        clearAllPreloadedVideoPlayers()
        if (wasAudio) {
            clearPersistedLastAudio()
        }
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

    fun removeDeletedFromQueue(deletedIds: Set<String>) {
        if (deletedIds.isEmpty()) return
        prefetchJob?.cancel()
        deletedIds.forEach { id ->
            preloadedAudioPlayers.remove(id)?.let(::releasePreloadedAudioEntry)
            preloadedVideoPlayers.remove(id)?.let(::releasePreloadedAudioEntry)
            audioMetaCache.remove(id)
            videoMetaCache.remove(id)
        }
        synchronized(videoResumePositionsMs) {
            deletedIds.forEach { videoResumePositionsMs.remove(it) }
        }
        _state.update { st ->
            val cleaned = st.playlist.filterNot { it.id in deletedIds }
            if (cleaned.size == st.playlist.size) st else st.copy(playlist = cleaned)
        }
    }

    fun stopIfDeleted(deletedIds: Set<String>) {
        removeDeletedFromQueue(deletedIds)
        val currentId = _state.value.currentFile?.id ?: return
        if (deletedIds.contains(currentId)) {
            stopAndDismiss()
        }
    }

    private fun applyEffectiveVolume(ducked: Boolean) {
        val st = _state.value
        val duckFactor = if (ducked) 0.25f else 1.0f
        if (st.isVideo && ExoVideoEngine.hasPlayer) {
            val v = when {
                st.isMuted -> 0f
                st.balanceEnabled -> ((st.leftBalance + st.rightBalance) * 0.5f * duckFactor).coerceIn(0f, 1f)
                else -> duckFactor
            }
            ExoVideoEngine.setVolume(v)
            return
        }
        val player = mediaPlayer ?: return
        val (l, r) = when {
            st.isMuted -> 0f to 0f
            st.balanceEnabled -> (st.leftBalance * duckFactor) to (st.rightBalance * duckFactor)
            else -> duckFactor to duckFactor
        }
        withActivePlayerLock(player) { it.setVolume(l, r) }
    }

    private fun attachAudioEffects(player: MediaPlayer, sessionId: Int) {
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
            // Attach PresetReverb on global aux mix (session 0) so attachAuxEffect + sendLevel route wet audio properly
            val rev = runCatching { PresetReverb(0, 0) }.getOrElse { PresetReverb(0, sessionId) }
            presetReverb = rev
            runCatching { player.attachAuxEffect(rev.id) }
            val active = st.reverbPreset != ReverbPresetOption.NONE
            rev.preset = st.reverbPreset.preset
            rev.enabled = active
            runCatching { player.setAuxEffectSendLevel(reverbSendLevelFor(st.reverbPreset)) }
        }

        runCatching {
            val le = LoudnessEnhancer(sessionId)
            loudnessEnhancer = le
            le.setTargetGain((st.amplifierPercent * 1800f).toInt())
            le.enabled = st.amplifierEnabled
        }

        if (st.reverbPreset != ReverbPresetOption.NONE) {
            applyAcousticProfile(st.reverbPreset, player)
        }
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive && _state.value.isPrepared && _state.value.isPlaying) {
                val st = _state.value
                val livePos: Int? = if (st.isVideo && ExoVideoEngine.hasPlayer) {
                    ExoVideoEngine.currentPositionMs
                } else {
                    mediaPlayer?.let { player -> withActivePlayerLock(player) { it.currentPosition } }
                }
                if (livePos != null) {
                    val dur = st.durationMs
                    val clampedPos = livePos.coerceIn(0, dur.coerceAtLeast(livePos))
                    _state.update { it.copy(positionMs = clampedPos) }
                    val nowRt = android.os.SystemClock.elapsedRealtime()
                    if (!st.isVideo && st.currentFile != null) {
                        if (nowRt - lastPersistRealtimeMs >= 3000L) {
                            lastPersistRealtimeMs = nowRt
                            persistLastPlayedAudio(st.currentFile, clampedPos, dur, st.activeQueueTitle, st.playlist)
                        }
                    } else if (st.isVideo && st.currentFile != null) {
                        if (nowRt - lastVideoResumePersistRtMs >= 2000L) {
                            lastVideoResumePersistRtMs = nowRt
                            saveVideoResumePosition(st.currentFile.id, clampedPos, dur)
                        }
                    }
                }
                delay(
                    when {
                        isUltraLowRamMode -> 500L
                        isLowRamMode -> 380L
                        else -> 280L
                    }
                )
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

    private fun releasePlayerAndEffects(bumpGeneration: Boolean = true, keepExoVideoPlayer: Boolean = false) {
        if (bumpGeneration) {
            playbackGeneration.incrementAndGet()
            prepareJob?.cancel()
            prepareJob = null
        }
        if (!keepExoVideoPlayer) {
            ExoVideoEngine.release()
        }
        stopPositionTicker()
        releaseEffectsOnly()
        val oldMp = mediaPlayer
        val oldLock = activePlayerLock
        mediaPlayer = null
        activePlayerLock = Any()
        attachedSurfacePlayer = null
        attachedSurfaceHolder = null
        attachedTextureSurface = null
        if (oldMp != null) {
            playerReleaseExecutor.execute {
                synchronized(oldLock) {
                    runCatching {
                        oldMp.setOnPreparedListener(null)
                        oldMp.setOnCompletionListener(null)
                        oldMp.setOnErrorListener(null)
                        oldMp.setOnInfoListener(null)
                        oldMp.setOnVideoSizeChangedListener(null)
                    }
                    runCatching { oldMp.setSurface(null) }
                    runCatching { oldMp.setDisplay(null) }
                    runCatching { if (oldMp.isPlaying) oldMp.stop() }
                    runCatching { oldMp.reset() }
                    runCatching { oldMp.release() }
                }
            }
        }
    }

    private fun syncForegroundService(ctx: Context) {
        val st = _state.value
        if (st.currentFile == null) return
        // If AudioPlaybackService is already alive, it observes AudioPlaybackController.state directly
        // so we avoid calling startForegroundService() from the background on Android 12+.
        if (AudioPlaybackService.isServiceRunning) return
        val intent = Intent(ctx, AudioPlaybackService::class.java).apply {
            action = AudioPlaybackService.ACTION_SYNC
        }
        runCatching {
            if (st.isPlaying) {
                ContextCompat.startForegroundService(ctx, intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    private fun bindAudioDataSource(ctx: Context, player: MediaPlayer, file: ManagedFile) {
        val localCandidates = FileUtils.candidateLocalPaths(file)
        for (path in localCandidates) {
            val disk = File(path)
            if (disk.exists() && disk.isFile) {
                if (runCatching { player.setDataSource(path); true }.getOrDefault(false)) {
                    return
                }
                runCatching { player.reset() }
                val fdOk = runCatching {
                    FileInputStream(disk).use { fis ->
                        player.setDataSource(fis.fd)
                    }
                    true
                }.getOrDefault(false)
                if (fdOk) return
                runCatching { player.reset() }
            }
        }
        val contentCandidates = listOfNotNull(
            file.mediaContentUri.takeIf { it.startsWith("content://") },
            file.uriString.takeIf { it.startsWith("content://") }
        ).distinct()
        for (uriStr in contentCandidates) {
            val parsed = Uri.parse(uriStr)
            if (runCatching { player.setDataSource(ctx, parsed); true }.getOrDefault(false)) {
                return
            }
            runCatching { player.reset() }
            val pfdOk = runCatching {
                ctx.contentResolver.openFileDescriptor(parsed, "r")?.use { pfd ->
                    player.setDataSource(pfd.fileDescriptor)
                    true
                } ?: false
            }.getOrDefault(false)
            if (pfdOk) return
            runCatching { player.reset() }
        }
        throw FileNotFoundException("MISSING_FILE: ${file.name}")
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
        for (path in FileUtils.candidateLocalPaths(file)) {
            val disk = File(path)
            if (disk.exists() && disk.isFile) {
                if (runCatching { retriever.setDataSource(path); true }.getOrDefault(false)) {
                    return true
                }
                val fdOk = runCatching {
                    FileInputStream(disk).use { fis -> retriever.setDataSource(fis.fd) }
                    true
                }.getOrDefault(false)
                if (fdOk) return true
            }
        }
        val contentCandidates = listOfNotNull(
            file.mediaContentUri.takeIf { it.startsWith("content://") },
            file.uriString.takeIf { it.startsWith("content://") }
        ).distinct()
        for (uriStr in contentCandidates) {
            if (runCatching { retriever.setDataSource(ctx, Uri.parse(uriStr)); true }.getOrDefault(false)) {
                return true
            }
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
