package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenLockRotation
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.ScreenRotationAlt
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.media.AudioPlaybackController
import com.example.media.PlaybackPlayMode
import com.example.model.ManagedFile
import com.example.util.FileUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object MediaFormats {
    val AUDIO_EXTENSIONS = setOf(
        "mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "amr", "wma", "mid", "midi", "3ga"
    )
    val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "3gp", "mov", "m4v", "ts", "flv", "avi"
    )

    fun isAudio(file: ManagedFile): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return ext in AUDIO_EXTENSIONS || file.mimeType.startsWith("audio/")
    }

    fun isVideo(file: ManagedFile): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return ext in VIDEO_EXTENSIONS || file.mimeType.startsWith("video/")
    }
}

private enum class GestureHudType {
    BRIGHTNESS,
    VOLUME,
    SEEK_FORWARD,
    SEEK_BACKWARD
}

private data class GestureHudState(
    val type: GestureHudType,
    val percent: Float = 0f, // 0f..1f
    val seekDeltaSec: Int = 0
)

internal enum class VideoAspectMode(val shortLabel: String) {
    AUTO("Auto"),
    PORTRAIT_9_16("9:16"),
    LANDSCAPE_16_9("16:9");

    fun next(): VideoAspectMode = when (this) {
        AUTO -> PORTRAIT_9_16
        PORTRAIT_9_16 -> LANDSCAPE_16_9
        LANDSCAPE_16_9 -> AUTO
    }
}

/**
 * Classifies a tap across the video stage width:
 * -1 = left edge (instant previous video)
 * +1 = right edge (instant next video)
 *  0 = interior (double-tap seek / center controls toggle)
 */
internal fun classifyVideoEdgeTap(xFrac: Float): Int = when {
    xFrac < 0.18f -> -1
    xFrac > 0.82f -> 1
    else -> 0
}

@Composable
fun InAppMediaPlayer(
    file: ManagedFile,
    isVideo: Boolean,
    playlist: List<ManagedFile>,
    onSelectTrack: (ManagedFile) -> Unit,
    onConvert: () -> Unit,
    onOpenExternal: () -> Unit,
    onToggleStar: () -> Unit = {},
    onDelete: (() -> Unit)? = null,
    onMoveSafe: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (isVideo) {
        VideoMediaPlayerContent(
            file = file,
            playlist = playlist,
            onSelectTrack = onSelectTrack,
            onConvert = onConvert,
            onOpenExternal = onOpenExternal,
            onToggleStar = onToggleStar,
            onDelete = onDelete,
            onMoveSafe = onMoveSafe,
            modifier = modifier
        )
    } else {
        AudioMediaPlayerContent(
            file = file,
            playlist = playlist,
            onSelectTrack = onSelectTrack,
            onConvert = onConvert,
            onOpenExternal = onOpenExternal,
            onDelete = onDelete,
            onMoveSafe = onMoveSafe,
            modifier = modifier
        )
    }
}

@Composable
private fun AudioMediaPlayerContent(
    file: ManagedFile,
    playlist: List<ManagedFile>,
    onSelectTrack: (ManagedFile) -> Unit,
    onConvert: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onMoveSafe: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val audioState by AudioPlaybackController.state.collectAsStateWithLifecycle()
    var showEqSideSheet by rememberSaveable { mutableStateOf(false) }
    var askedNotificationOnce by rememberSaveable { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* optional notification display permission */ }

    LaunchedEffect(file.id) {
        val sameTrackInActiveQueue = audioState.currentFile?.id == file.id && audioState.playlist.isNotEmpty()
        val effectiveQueue = if (sameTrackInActiveQueue) audioState.playlist else playlist
        val effectiveTitle = if (sameTrackInActiveQueue) audioState.activeQueueTitle else "All Tracks"
        AudioPlaybackController.playAudio(context, file, effectiveQueue, effectiveTitle)
        if (!askedNotificationOnce && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                askedNotificationOnce = true
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val activeFile = audioState.currentFile ?: file
    val activeList = audioState.playlist.ifEmpty { playlist }
    val currentIndex = remember(activeFile.id, activeList) {
        activeList.indexOfFirst { it.id == activeFile.id }
    }
    val hasPrev = activeList.isNotEmpty()
    val hasNext = activeList.isNotEmpty()

    var isUserSeeking by remember(activeFile.id) { mutableStateOf(false) }
    var seekSliderMs by remember(activeFile.id) { mutableFloatStateOf(0f) }

    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }
    var hudTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(hudTick) {
        if (gestureHud != null) {
            delay(950L)
            gestureHud = null
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 680.dp
        val isCompactHeight = maxHeight < 560.dp

        BackHandler(enabled = !isWideScreen && showEqSideSheet) {
            showEqSideSheet = false
        }

        Row(modifier = Modifier.fillMaxSize()) {
            // Left / Main Audio Player Surface with Left=Brightness & Right=Volume Vertical Swipes
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .playerScreenVerticalGestures(
                        context = context,
                        enabled = isWideScreen || !showEqSideSheet,
                        onHudUpdate = { hud ->
                            gestureHud = hud
                            hudTick++
                        }
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Audio Studio Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .testTag("audio_player_card"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 3.dp
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = if (isCompactHeight) 12.dp else 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 12.dp)
                            ) {
                                val artSize = if (isCompactHeight) 118.dp else 164.dp
                                val art = audioState.albumArt
                                if (art != null) {
                                    Image(
                                        bitmap = art.asImageBitmap(),
                                        contentDescription = "Album artwork",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(artSize)
                                            .clip(RoundedCornerShape(20.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(artSize)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary,
                                                        MaterialTheme.colorScheme.tertiary
                                                    )
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (audioState.isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(artSize * 0.44f)
                                        )
                                    }
                                }

                                Text(
                                    text = audioState.title.ifBlank { activeFile.name.substringBeforeLast('.') },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                val artistLine = listOfNotNull(
                                    audioState.artist.takeIf { it.isNotBlank() },
                                    audioState.album.takeIf { it.isNotBlank() }
                                ).joinToString(" · ").ifBlank {
                                    "${activeFile.extension.uppercase(Locale.ROOT)} Audio · ${FileUtils.formatFileSize(activeFile.sizeBytes)}"
                                }
                                Text(
                                    text = artistLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Text(
                                    text = "Queue: ${audioState.activeQueueTitle}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                    textAlign = TextAlign.Center
                                )

                                if (!audioState.isPrepared && audioState.errorMessage == null) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }

                            // Side Edge EQ Pill Button on portrait phones
                            if (!isWideScreen) {
                                Surface(
                                    onClick = { showEqSideSheet = true },
                                    shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
                                    color = Color(0xFF191B1F),
                                    tonalElevation = 6.dp,
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .testTag("open_eq_side_button")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Equalizer,
                                            contentDescription = "Open 5-Band EQ & Reverb",
                                            tint = Color(0xFFF3C33C),
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "EQ",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    audioState.errorMessage?.let { err ->
                        PlaybackErrorCard(
                            errorMessage = err,
                            onConvert = onConvert,
                            onOpenExternal = onOpenExternal
                        )
                    }

                    // Transport Card
                    TransportControlsCard(
                        durationMs = audioState.durationMs,
                        positionMs = audioState.positionMs,
                        isPrepared = audioState.isPrepared,
                        isPlaying = audioState.isPlaying,
                        isLooping = audioState.isLooping,
                        playMode = audioState.playMode,
                        isMuted = audioState.isMuted,
                        playbackSpeed = audioState.playbackSpeed,
                        hasPrev = hasPrev,
                        hasNext = hasNext,
                        currentIndex = currentIndex,
                        playlistSize = activeList.size,
                        isUserSeeking = isUserSeeking,
                        seekSliderMs = seekSliderMs,
                        showEqButton = !isWideScreen,
                        eqActive = audioState.eqEnabled || audioState.reverbPreset.preset != 0.toShort() || audioState.amplifierEnabled,
                        onOpenEq = { showEqSideSheet = !showEqSideSheet },
                        onSeekStart = {
                            isUserSeeking = true
                            seekSliderMs = it
                        },
                        onSeekFinish = { dest ->
                            AudioPlaybackController.seekTo(dest)
                            isUserSeeking = false
                        },
                        onPrev = { AudioPlaybackController.playPrevious() },
                        onNext = { AudioPlaybackController.playNext() },
                        onSeekBy = { AudioPlaybackController.seekBy(it) },
                        onTogglePlayPause = { AudioPlaybackController.togglePlayPause() },
                        onCycleSpeed = { AudioPlaybackController.cycleSpeed() },
                        onToggleLoop = { AudioPlaybackController.cyclePlayMode() },
                        onToggleMute = { AudioPlaybackController.toggleMute() },
                        onDelete = onDelete,
                        onMoveSafe = onMoveSafe,
                        onConvert = onConvert,
                        onOpenExternal = onOpenExternal
                    )
                }

                // Floating Brightness / Volume HUD
                GestureHudOverlay(
                    hud = gestureHud,
                    modifier = Modifier.align(Alignment.Center)
                )

                // Portrait Slide-Over Side Console (from right side)
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isWideScreen && showEqSideSheet,
                    enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
                    exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxSize()
                        .padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    AudioEffectsSideConsole(
                        state = audioState,
                        showBackChevron = true,
                        onClose = { showEqSideSheet = false },
                        onToggleEq = AudioPlaybackController::setEqEnabled,
                        onBandLevelChange = AudioPlaybackController::setBandLevel,
                        onSelectPreset = AudioPlaybackController::selectPreset,
                        onResetFlat = AudioPlaybackController::resetCustomFlat,
                        onSaveCustom = AudioPlaybackController::saveCurrentAsCustomPreset,
                        onToggleBassBoost = AudioPlaybackController::setBassBoostEnabled,
                        onBassBoostChange = AudioPlaybackController::setBassBoostStrength,
                        onToggleVirtualizer = AudioPlaybackController::setVirtualizerEnabled,
                        onVirtualizerChange = AudioPlaybackController::setVirtualizerStrength,
                        onVolumeChange = AudioPlaybackController::setSystemVolumePercent,
                        onToggleAmplifier = AudioPlaybackController::setAmplifierEnabled,
                        onAmplifierChange = AudioPlaybackController::setAmplifierPercent,
                        onSelectReverb = AudioPlaybackController::selectReverbPreset,
                        onToggleBalance = AudioPlaybackController::setBalanceEnabled,
                        onLeftBalanceChange = AudioPlaybackController::setLeftBalance,
                        onRightBalanceChange = AudioPlaybackController::setRightBalance
                    )
                }
            }

            // Wide Screen / Tablet: Permanently Docked 5-Band EQ & VOL/Reverb Side Console
            if (isWideScreen) {
                Box(
                    modifier = Modifier
                        .width(340.dp)
                        .fillMaxHeight()
                        .padding(top = 8.dp, bottom = 8.dp, end = 8.dp)
                ) {
                    AudioEffectsSideConsole(
                        state = audioState,
                        showBackChevron = false,
                        onClose = {},
                        onToggleEq = AudioPlaybackController::setEqEnabled,
                        onBandLevelChange = AudioPlaybackController::setBandLevel,
                        onSelectPreset = AudioPlaybackController::selectPreset,
                        onResetFlat = AudioPlaybackController::resetCustomFlat,
                        onSaveCustom = AudioPlaybackController::saveCurrentAsCustomPreset,
                        onToggleBassBoost = AudioPlaybackController::setBassBoostEnabled,
                        onBassBoostChange = AudioPlaybackController::setBassBoostStrength,
                        onToggleVirtualizer = AudioPlaybackController::setVirtualizerEnabled,
                        onVirtualizerChange = AudioPlaybackController::setVirtualizerStrength,
                        onVolumeChange = AudioPlaybackController::setSystemVolumePercent,
                        onToggleAmplifier = AudioPlaybackController::setAmplifierEnabled,
                        onAmplifierChange = AudioPlaybackController::setAmplifierPercent,
                        onSelectReverb = AudioPlaybackController::selectReverbPreset,
                        onToggleBalance = AudioPlaybackController::setBalanceEnabled,
                        onLeftBalanceChange = AudioPlaybackController::setLeftBalance,
                        onRightBalanceChange = AudioPlaybackController::setRightBalance
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoMediaPlayerContent(
    file: ManagedFile,
    playlist: List<ManagedFile>,
    onSelectTrack: (ManagedFile) -> Unit,
    onConvert: () -> Unit,
    onOpenExternal: () -> Unit,
    onToggleStar: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onMoveSafe: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mediaState by AudioPlaybackController.state.collectAsStateWithLifecycle()
    var askedNotificationOnce by rememberSaveable { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* optional notification display permission */ }

    var controlsVisible by remember(file.id) { mutableStateOf(true) }
    var controlInteractionTick by remember { mutableIntStateOf(0) }
    var isTouchingFloatingBar by remember { mutableStateOf(false) }
    var isManualLandscape by rememberSaveable { mutableStateOf(false) }
    var isAutoRotateEnabled by rememberSaveable { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val activity = remember(context) { context as? Activity }
    val isLandscapeNow = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || isManualLandscape

    LaunchedEffect(isAutoRotateEnabled, isManualLandscape) {
        activity?.requestedOrientation = when {
            isAutoRotateEnabled -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            isManualLandscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    var isUserSeeking by remember(file.id) { mutableStateOf(false) }
    var seekSliderMs by remember(file.id) { mutableFloatStateOf(0f) }

    var videoCover by remember(file.id) { mutableStateOf(peekFullVideoCoverFromMemory(file)) }
    var surfaceHolderRef by remember(file.id) { mutableStateOf<SurfaceHolder?>(null) }

    LaunchedEffect(file.id) {
        val cover = videoCover ?: peekFullVideoCoverFromMemory(file)
        AudioPlaybackController.playVideo(
            context = context,
            file = file,
            playlist = playlist,
            queueTitle = "Videos",
            initialCover = cover
        )
        if (!askedNotificationOnce && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                askedNotificationOnce = true
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val latestOnSelectTrack by rememberUpdatedState(onSelectTrack)
    LaunchedEffect(file.id) {
        AudioPlaybackController.autoSwitchedFile.collect { (fromId, toFile) ->
            if (fromId == file.id && toFile.id != file.id) {
                latestOnSelectTrack(toFile)
            }
        }
    }

    LaunchedEffect(file.id, surfaceHolderRef) {
        val holder = surfaceHolderRef
        if (holder != null) {
            AudioPlaybackController.attachVideoSurface(file.id, holder)
        }
    }

    val isCurrentVideo = mediaState.isVideo && mediaState.currentFile?.id == file.id
    val isPrepared = isCurrentVideo && mediaState.isPrepared
    val isPlaying = isCurrentVideo && mediaState.isPlaying
    val isLooping = mediaState.isLooping
    val autoScrollEnabled = mediaState.autoScrollVideo
    val isMuted = mediaState.isMuted
    val playbackSpeed = mediaState.playbackSpeed
    val durationMs = if (isCurrentVideo) mediaState.durationMs else 0
    val positionMs = if (isCurrentVideo) mediaState.positionMs else 0
    val errorMessage = if (isCurrentVideo) mediaState.errorMessage else null
    val isFirstFrameRenderedRaw = isCurrentVideo && mediaState.isFirstVideoFrameRendered
    val isFirstFrameRendered = isFirstFrameRenderedRaw ||
        (isPlaying && positionMs > 450 && mediaState.videoWidth > 0)
    val effectiveCover = videoCover ?: (if (isCurrentVideo) mediaState.albumArt?.takeIf { maxOf(it.width, it.height) >= 320 } else null)
    val isStarred = if (isCurrentVideo) mediaState.currentFile?.isStarred ?: file.isStarred else file.isStarred

    val videoAspectRatio = remember(
        file.id,
        isCurrentVideo,
        mediaState.videoWidth,
        mediaState.videoHeight,
        effectiveCover
    ) {
        val w = when {
            isCurrentVideo && mediaState.videoWidth > 0 -> mediaState.videoWidth
            effectiveCover != null && effectiveCover.width > 0 -> effectiveCover.width
            else -> 16
        }
        val h = when {
            isCurrentVideo && mediaState.videoHeight > 0 -> mediaState.videoHeight
            effectiveCover != null && effectiveCover.height > 0 -> effectiveCover.height
            else -> 9
        }
        val ratio = w.toFloat() / h.toFloat().coerceAtLeast(1f)
        if (ratio.isFinite() && ratio > 0f) ratio.coerceIn(0.45f, 2.5f) else 16f / 9f
    }

    val videoResolutionLabel = if (isCurrentVideo && mediaState.videoWidth > 0 && mediaState.videoHeight > 0) {
        "${mediaState.videoWidth}×${mediaState.videoHeight}"
    } else ""

    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }
    var hudTick by remember { mutableIntStateOf(0) }
    var swipeDragOffsetX by remember(file.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(hudTick) {
        if (gestureHud != null) {
            delay(950L)
            gestureHud = null
        }
    }

    // Auto-hide floating controls after 4 seconds idle; stays open while touching and restarts countdown once stopped
    LaunchedEffect(
        controlsVisible,
        controlInteractionTick,
        isUserSeeking,
        isTouchingFloatingBar
    ) {
        if (controlsVisible &&
            !isUserSeeking &&
            !isTouchingFloatingBar
        ) {
            delay(4000L)
            controlsVisible = false
        }
    }

    val activePlaylist = if (isCurrentVideo && mediaState.playlist.isNotEmpty()) mediaState.playlist else playlist
    val currentIndex = remember(file.id, activePlaylist) {
        activePlaylist.indexOfFirst { it.id == file.id }
    }
    val hasPrev = currentIndex > 0
    val hasNext = currentIndex in 0 until activePlaylist.lastIndex
    val latestFileId by rememberUpdatedState(file.id)

    LaunchedEffect(file.id) {
        if (videoCover == null) {
            delay(90L)
            if (videoCover != null || (mediaState.currentFile?.id == file.id && mediaState.isFirstVideoFrameRendered)) {
                return@LaunchedEffect
            }
            val loaded = loadVideoCoverThumbnail(context, file, maxDimPx = 480, forFullscreen = true)
            if (loaded != null) {
                videoCover = loaded
            }
        }
    }

    var showBufferingSpinner by remember(file.id) { mutableStateOf(false) }
    LaunchedEffect(file.id, isPrepared, isFirstFrameRendered, errorMessage) {
        if (!isFirstFrameRendered && !isPrepared && errorMessage == null) {
            delay(280L)
            showBufferingSpinner = true
        } else {
            showBufferingSpinner = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0A0712))
            .videoStageGestures(
                context = context,
                fileId = file.id,
                autoScrollMode = autoScrollEnabled,
                hasPrev = hasPrev,
                hasNext = hasNext,
                onTapToggleControls = {
                    controlsVisible = !controlsVisible
                    if (controlsVisible) controlInteractionTick++
                },
                onSeekBy = { deltaMs ->
                    if (controlsVisible) controlInteractionTick++
                    AudioPlaybackController.seekBy(deltaMs)
                },
                onNextVideo = {
                    swipeDragOffsetX = 0f
                    if (controlsVisible) controlInteractionTick++
                    if (hasNext) onSelectTrack(activePlaylist[currentIndex + 1])
                },
                onPrevVideo = {
                    swipeDragOffsetX = 0f
                    if (controlsVisible) controlInteractionTick++
                    if (hasPrev) onSelectTrack(activePlaylist[currentIndex - 1])
                },
                onHorizontalDrag = { dx ->
                    swipeDragOffsetX = dx
                    if (controlsVisible) controlInteractionTick++
                },
                onHudUpdate = { hud ->
                    gestureHud = hud
                    hudTick++
                }
            )
    ) {
        // Centered video stage: fits rectangle fullscreen when rotated, clean card in portrait
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(if (isLandscapeNow) Modifier else Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
                .graphicsLayer {
                    translationX = swipeDragOffsetX * 0.42f
                },
            contentAlignment = Alignment.Center
        ) {
            val safeRatio = if (videoAspectRatio.isFinite() && videoAspectRatio > 0f) {
                videoAspectRatio.coerceIn(0.45f, 2.5f)
            } else 16f / 9f
            val stageModifier = if (isLandscapeNow) {
                Modifier.fillMaxSize()
            } else {
                val boxW = maxWidth
                val boxH = maxHeight
                if (boxW > 0.dp && boxH > 0.dp && boxW / boxH > safeRatio) {
                    Modifier
                        .height(boxH)
                        .width(boxH * safeRatio)
                        .clip(RoundedCornerShape(18.dp))
                } else {
                    Modifier
                        .width(boxW)
                        .height(if (boxW > 0.dp) (boxW / safeRatio).coerceAtMost(boxH) else boxH)
                        .clip(RoundedCornerShape(18.dp))
                }
            }
            Surface(
                modifier = stageModifier,
                shape = if (isLandscapeNow) RoundedCornerShape(0.dp) else RoundedCornerShape(18.dp),
                color = Color(0xFF0D0A16),
                tonalElevation = if (isLandscapeNow) 0.dp else 4.dp
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (errorMessage == null) {
                        key(file.id) {
                            AndroidView(
                                factory = { ctx ->
                                    SurfaceView(ctx).apply {
                                        keepScreenOn = true
                                        holder.addCallback(object : SurfaceHolder.Callback {
                                            override fun surfaceCreated(holder: SurfaceHolder) {
                                                surfaceHolderRef = holder
                                                AudioPlaybackController.attachVideoSurface(latestFileId, holder)
                                            }

                                            override fun surfaceChanged(
                                                holder: SurfaceHolder,
                                                format: Int,
                                                width: Int,
                                                height: Int
                                            ) {
                                                surfaceHolderRef = holder
                                                AudioPlaybackController.attachVideoSurface(latestFileId, holder)
                                            }

                                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                                if (surfaceHolderRef === holder) surfaceHolderRef = null
                                                AudioPlaybackController.detachVideoSurface(holder)
                                            }
                                        })
                                    }
                                },
                                update = { view ->
                                    if (view.keepScreenOn != isPlaying) {
                                        view.keepScreenOn = isPlaying
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("video_player_surface")
                            )
                        }
                    }

                    if (!isFirstFrameRendered && errorMessage == null) {
                        effectiveCover?.let { coverBmp ->
                            Image(
                                bitmap = coverBmp.asImageBitmap(),
                                contentDescription = file.name,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (showBufferingSpinner && !isPrepared) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x88120D1F)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Color(0xFFCBB2FF),
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.5.dp
                                )
                            }
                        }
                    }

                    // Top subtle metadata + auto-scroll indicator badge (fades with controls)
                    AnimatedVisibility(
                        visible = controlsVisible,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xBB161124)
                            ) {
                                Text(
                                    text = buildString {
                                        append(file.extension.uppercase(Locale.ROOT).ifBlank { "VIDEO" })
                                        if (videoResolutionLabel.isNotBlank()) {
                                            append(" · ")
                                            append(videoResolutionLabel)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            if (autoScrollEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                                ) {
                                    Text(
                                        text = "Auto-Scroll ON",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (mediaState.backgroundVideoPlay) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.88f)
                                ) {
                                    Text(
                                        text = "Bg Play ON",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        errorMessage?.let { err ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(20.dp)
            ) {
                PlaybackErrorCard(
                    errorMessage = err,
                    onConvert = onConvert,
                    onOpenExternal = onOpenExternal
                )
            }
        }

        // Floating video transport overlay with idle auto-hide that pauses during scroll/touch
        AnimatedVisibility(
            visible = controlsVisible && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .pointerInput(controlsVisible) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        isTouchingFloatingBar = true
                        controlInteractionTick++
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) {
                                isTouchingFloatingBar = false
                                controlInteractionTick++
                                break
                            }
                        }
                    }
                }
                .testTag("floating_video_controls")
        ) {
            TransportControlsCard(
                durationMs = durationMs,
                positionMs = positionMs,
                isPrepared = isPrepared,
                isPlaying = isPlaying,
                isLooping = isLooping,
                playMode = mediaState.playMode,
                isMuted = isMuted,
                playbackSpeed = playbackSpeed,
                hasPrev = hasPrev,
                hasNext = hasNext,
                currentIndex = currentIndex,
                playlistSize = activePlaylist.size,
                isUserSeeking = isUserSeeking,
                seekSliderMs = seekSliderMs,
                showEqButton = false,
                eqActive = false,
                autoScrollEnabled = autoScrollEnabled,
                showAutoScrollChip = true,
                backgroundPlayEnabled = mediaState.backgroundVideoPlay,
                showBackgroundPlayChip = true,
                onToggleBackgroundPlay = {
                    controlInteractionTick++
                    AudioPlaybackController.setBackgroundVideoPlay(!mediaState.backgroundVideoPlay)
                },
                showLoveButton = true,
                isStarred = isStarred,
                onToggleStar = {
                    controlInteractionTick++
                    onToggleStar()
                },
                showRotateButton = true,
                isLandscapeNow = isLandscapeNow,
                onToggleRotate = {
                    controlInteractionTick++
                    isAutoRotateEnabled = false
                    isManualLandscape = !isLandscapeNow
                },
                showAutoRotateButton = true,
                isAutoRotateEnabled = isAutoRotateEnabled,
                onToggleAutoRotate = {
                    controlInteractionTick++
                    val next = !isAutoRotateEnabled
                    isAutoRotateEnabled = next
                    if (!next) isManualLandscape = false
                },
                floatingOverlay = true,
                onOpenEq = {},
                onToggleAutoScroll = {
                    controlInteractionTick++
                    AudioPlaybackController.setVideoAutoScroll(!autoScrollEnabled)
                },
                onSeekStart = {
                    controlInteractionTick++
                    isUserSeeking = true
                    seekSliderMs = it
                },
                onSeekFinish = { dest ->
                    controlInteractionTick++
                    AudioPlaybackController.seekTo(dest)
                    isUserSeeking = false
                },
                onPrev = {
                    controlInteractionTick++
                    AudioPlaybackController.playPrevious()
                },
                onNext = {
                    controlInteractionTick++
                    AudioPlaybackController.playNext()
                },
                onSeekBy = { delta ->
                    controlInteractionTick++
                    AudioPlaybackController.seekBy(delta)
                },
                onTogglePlayPause = {
                    controlInteractionTick++
                    AudioPlaybackController.togglePlayPause()
                },
                onCycleSpeed = {
                    controlInteractionTick++
                    AudioPlaybackController.cycleSpeed()
                },
                onToggleLoop = {
                    controlInteractionTick++
                    AudioPlaybackController.cyclePlayMode()
                },
                onToggleMute = {
                    controlInteractionTick++
                    AudioPlaybackController.toggleMute()
                },
                onDelete = onDelete,
                onMoveSafe = onMoveSafe,
                onConvert = onConvert,
                onOpenExternal = onOpenExternal
            )
        }

        GestureHudOverlay(
            hud = gestureHud,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
private fun TransportControlsCard(
    durationMs: Int,
    positionMs: Int,
    isPrepared: Boolean,
    isPlaying: Boolean,
    isLooping: Boolean,
    playMode: PlaybackPlayMode? = null,
    isMuted: Boolean,
    playbackSpeed: Float,
    hasPrev: Boolean,
    hasNext: Boolean,
    currentIndex: Int,
    playlistSize: Int,
    isUserSeeking: Boolean,
    seekSliderMs: Float,
    showEqButton: Boolean,
    eqActive: Boolean,
    autoScrollEnabled: Boolean = false,
    showAutoScrollChip: Boolean = false,
    backgroundPlayEnabled: Boolean = false,
    showBackgroundPlayChip: Boolean = false,
    onToggleBackgroundPlay: () -> Unit = {},
    showLoveButton: Boolean = false,
    isStarred: Boolean = false,
    onToggleStar: () -> Unit = {},
    showRotateButton: Boolean = false,
    isLandscapeNow: Boolean = false,
    onToggleRotate: () -> Unit = {},
    showAutoRotateButton: Boolean = false,
    isAutoRotateEnabled: Boolean = false,
    onToggleAutoRotate: () -> Unit = {},
    floatingOverlay: Boolean = false,
    onOpenEq: () -> Unit,
    onToggleAutoScroll: () -> Unit = {},
    onSeekStart: (Float) -> Unit,
    onSeekFinish: (Int) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekBy: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleLoop: () -> Unit,
    onToggleMute: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onMoveSafe: (() -> Unit)? = null,
    onConvert: (() -> Unit)? = null,
    onOpenExternal: (() -> Unit)? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = if (floatingOverlay) Color(0xCC161124) else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (floatingOverlay) Color.White else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (floatingOverlay) 0.dp else 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val maxDur = durationMs.coerceAtLeast(1)
            val currentSlider = if (isUserSeeking) seekSliderMs else positionMs.toFloat().coerceIn(0f, maxDur.toFloat())

            Slider(
                value = currentSlider,
                onValueChange = onSeekStart,
                onValueChangeFinished = {
                    onSeekFinish(seekSliderMs.toInt().coerceIn(0, maxDur))
                },
                valueRange = 0f..maxDur.toFloat(),
                enabled = isPrepared,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("media_seek_slider")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatMediaTime(if (isUserSeeking) seekSliderMs.toInt() else positionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (playlistSize > 1 && currentIndex >= 0) {
                    Text(
                        text = "Track ${currentIndex + 1} of $playlistSize",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatMediaTime(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = hasPrev,
                    onClick = onPrev,
                    modifier = Modifier.testTag("media_prev_button")
                ) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous track", modifier = Modifier.size(28.dp))
                }

                IconButton(
                    enabled = isPrepared,
                    onClick = { onSeekBy(-10_000) }
                ) {
                    Icon(Icons.Rounded.Replay10, "Back 10 seconds", modifier = Modifier.size(28.dp))
                }

                Surface(
                    onClick = onTogglePlayPause,
                    enabled = isPrepared,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .size(60.dp)
                        .testTag("media_play_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                IconButton(
                    enabled = isPrepared,
                    onClick = { onSeekBy(10_000) }
                ) {
                    Icon(Icons.Rounded.Forward10, "Forward 10 seconds", modifier = Modifier.size(28.dp))
                }

                IconButton(
                    enabled = hasNext,
                    onClick = onNext,
                    modifier = Modifier.testTag("media_next_button")
                ) {
                    Icon(Icons.Rounded.SkipNext, "Next track", modifier = Modifier.size(28.dp))
                }
            }

            // Compact fitted utility bar — NO horizontal scrolling needed; every option stays visible at a glance
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeTint = if (floatingOverlay) Color(0xFFCBB2FF) else MaterialTheme.colorScheme.primary
                val inactiveTint = if (floatingOverlay) Color(0xFFD6CEE8) else MaterialTheme.colorScheme.onSurfaceVariant

                if (showLoveButton) {
                    CompactControlButton(
                        icon = Icons.Rounded.Favorite,
                        label = if (isStarred) "Starred" else "Star",
                        selected = isStarred,
                        activeTint = if (isStarred) Color(0xFFFF6B8B) else activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onToggleStar,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("floating_love_star_button")
                    )
                }
                CompactControlButton(
                    icon = Icons.Rounded.Speed,
                    label = if (playbackSpeed == 1.0f) "1x" else "${playbackSpeed}x",
                    selected = playbackSpeed != 1.0f,
                    activeTint = activeTint,
                    inactiveTint = inactiveTint,
                    onClick = onCycleSpeed,
                    modifier = Modifier.weight(1f)
                )
                if (playMode != null) {
                    val modeIcon = when (playMode) {
                        PlaybackPlayMode.OFF -> Icons.Rounded.Repeat
                        PlaybackPlayMode.LOOP_ONE -> Icons.Rounded.RepeatOne
                        PlaybackPlayMode.FOLLOW_ORDER -> Icons.AutoMirrored.Rounded.QueueMusic
                        PlaybackPlayMode.SHUFFLE -> Icons.Rounded.Shuffle
                    }
                    CompactControlButton(
                        icon = modeIcon,
                        label = playMode.label,
                        selected = playMode != PlaybackPlayMode.OFF,
                        activeTint = activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onToggleLoop,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("audio_play_mode_chip")
                    )
                } else {
                    CompactControlButton(
                        icon = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        label = if (isLooping) "Loop" else "Off",
                        selected = isLooping,
                        activeTint = activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onToggleLoop,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (showAutoScrollChip) {
                    CompactControlButton(
                        icon = Icons.Rounded.SwipeVertical,
                        label = if (autoScrollEnabled) "Scroll" else "Manual",
                        selected = autoScrollEnabled,
                        activeTint = activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onToggleAutoScroll,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("video_autoscroll_chip")
                    )
                }
                if (showBackgroundPlayChip) {
                    CompactControlButton(
                        icon = Icons.Rounded.Headphones,
                        label = if (backgroundPlayEnabled) "Bg On" else "Bg",
                        selected = backgroundPlayEnabled,
                        activeTint = activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onToggleBackgroundPlay,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("video_bg_play_chip")
                    )
                }
                if (showRotateButton) {
                    CompactControlButton(
                        icon = Icons.Rounded.ScreenRotation,
                        label = if (isLandscapeNow) "Normal" else "Rotate",
                        selected = isLandscapeNow,
                        activeTint = activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onToggleRotate,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("video_rotate_button")
                    )
                }
                if (showAutoRotateButton) {
                    CompactControlButton(
                        icon = if (isAutoRotateEnabled) Icons.Rounded.ScreenRotationAlt else Icons.Rounded.ScreenLockRotation,
                        label = if (isAutoRotateEnabled) "Auto On" else "Auto",
                        selected = isAutoRotateEnabled,
                        activeTint = activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onToggleAutoRotate,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("video_autorotate_button")
                    )
                }
                if (showEqButton) {
                    CompactControlButton(
                        icon = Icons.Rounded.Equalizer,
                        label = "EQ",
                        selected = eqActive,
                        activeTint = activeTint,
                        inactiveTint = inactiveTint,
                        onClick = onOpenEq,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("transport_eq_chip")
                    )
                }
                CompactControlButton(
                    icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    label = if (isMuted) "Muted" else "Mute",
                    selected = isMuted,
                    activeTint = activeTint,
                    inactiveTint = inactiveTint,
                    onClick = onToggleMute,
                    modifier = Modifier.weight(1f)
                )
                if (onDelete != null || onConvert != null || onOpenExternal != null) {
                    var transportMoreExpanded by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.weight(0.85f)) {
                        CompactControlButton(
                            icon = Icons.Rounded.MoreVert,
                            label = "More",
                            selected = false,
                            activeTint = activeTint,
                            inactiveTint = inactiveTint,
                            onClick = { transportMoreExpanded = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("player_transport_more_button")
                        )
                        DropdownMenu(
                            expanded = transportMoreExpanded,
                            onDismissRequest = { transportMoreExpanded = false }
                        ) {
                            if (onDelete != null) {
                                DropdownMenuItem(
                                    text = { Text("Delete (Move to Trash)", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        transportMoreExpanded = false
                                        onDelete()
                                    },
                                    modifier = Modifier.testTag("player_transport_delete")
                                )
                            }
                            if (onMoveSafe != null) {
                                DropdownMenuItem(
                                    text = { Text("Move to Safe Folder") },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = {
                                        transportMoreExpanded = false
                                        onMoveSafe()
                                    },
                                    modifier = Modifier.testTag("player_transport_move_safe")
                                )
                            }
                            if (onConvert != null) {
                                DropdownMenuItem(
                                    text = { Text("Convert format") },
                                    leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null) },
                                    onClick = {
                                        transportMoreExpanded = false
                                        onConvert()
                                    }
                                )
                            }
                            if (onOpenExternal != null) {
                                DropdownMenuItem(
                                    text = { Text("Open externally") },
                                    leadingIcon = { Icon(Icons.Rounded.OpenInNew, null) },
                                    onClick = {
                                        transportMoreExpanded = false
                                        onOpenExternal()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    activeTint: Color,
    inactiveTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) activeTint.copy(alpha = 0.18f) else Color.Transparent
    val fgColor = if (selected) activeTint else inactiveTint
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = modifier.minimumInteractiveComponentSize()
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 2.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = androidx.compose.ui.unit.TextUnit(9.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                    lineHeight = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)
                ),
                color = fgColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
private fun PlaybackErrorCard(
    errorMessage: String,
    onConvert: () -> Unit,
    onOpenExternal: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Playback Issue",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onConvert) {
                    Icon(Icons.Rounded.SwapHoriz, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Convert")
                }
                OutlinedButton(onClick = onOpenExternal) {
                    Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("External App")
                }
            }
        }
    }
}

@Composable
private fun GestureHudOverlay(
    hud: GestureHudState?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = hud != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (hud != null) {
            val pct = (hud.percent * 100f).roundToInt().coerceIn(0, 100)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xDD14111E),
                tonalElevation = 8.dp,
                modifier = Modifier.testTag("player_gesture_hud")
            ) {
                Column(
                    modifier = Modifier
                        .width(172.dp)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isSeekHud = hud.type == GestureHudType.SEEK_FORWARD || hud.type == GestureHudType.SEEK_BACKWARD
                    if (isSeekHud) {
                        val isFwd = hud.type == GestureHudType.SEEK_FORWARD
                        Icon(
                            imageVector = if (isFwd) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                            contentDescription = null,
                            tint = Color(0xFFCBB2FF),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = if (isFwd) "+${hud.seekDeltaSec}s" else "-${hud.seekDeltaSec}s",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            imageVector = if (hud.type == GestureHudType.BRIGHTNESS) {
                                Icons.Rounded.BrightnessHigh
                            } else if (pct == 0) {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = null,
                            tint = Color(0xFFF3C33C),
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = if (hud.type == GestureHudType.BRIGHTNESS) "Brightness $pct%" else "Volume $pct%",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        LinearProgressIndicator(
                            progress = { hud.percent.coerceIn(0f, 1f) },
                            color = Color(0xFFF3C33C),
                            trackColor = Color(0xFF342E46),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Video stage gesture detector:
 * - Single tap on video toggles the floating controls overlay.
 * - Double-tap near right/left seeks +10s / -10s; extra consecutive taps add more seconds.
 * - Left edge/half vertical swipe adjusts Brightness; Right edge/half vertical swipe adjusts Volume.
 * - Horizontal swipe (Auto-Scroll OFF) switches Previous/Next video without interfering with vertical sliders.
 * - Center vertical swipe (Auto-Scroll ON) switches Previous/Next video.
 */
@Composable
private fun Modifier.videoStageGestures(
    context: Context,
    fileId: String,
    autoScrollMode: Boolean,
    hasPrev: Boolean,
    hasNext: Boolean,
    onTapToggleControls: () -> Unit,
    onSeekBy: (Int) -> Unit,
    onNextVideo: () -> Unit,
    onPrevVideo: () -> Unit,
    onHorizontalDrag: (Float) -> Unit,
    onHudUpdate: (GestureHudState) -> Unit
): Modifier {
    val latestHasPrev by rememberUpdatedState(hasPrev)
    val latestHasNext by rememberUpdatedState(hasNext)
    val latestTapToggle by rememberUpdatedState(onTapToggleControls)
    val latestSeekBy by rememberUpdatedState(onSeekBy)
    val latestNextVideo by rememberUpdatedState(onNextVideo)
    val latestPrevVideo by rememberUpdatedState(onPrevVideo)
    val latestHorizontalDrag by rememberUpdatedState(onHorizontalDrag)
    val latestHudUpdate by rememberUpdatedState(onHudUpdate)

    return pointerInput(fileId, autoScrollMode) {
        val touchSlop = viewConfiguration.touchSlop
        val activity = context as? Activity
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val maxVol = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)

        coroutineScope {
            var pendingSingleTapJob: Job? = null
            var lastTapTimeMs = 0L
            var lastTapSide = 0 // -1 left, 0 center, +1 right
            var activeSeekSide = 0
            var activeSeekAccumSec = 0
            var lastSeekTapMs = 0L

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val widthPx = size.width.toFloat().coerceAtLeast(1f)
                val heightPx = size.height.toFloat().coerceAtLeast(320f)
                val xFrac = down.position.x / widthPx

                val hThreshold = maxOf(widthPx * 0.12f, 52.dp.toPx()).coerceAtLeast(touchSlop * 2.0f)
                val vThreshold = minOf(heightPx * 0.055f, 36.dp.toPx()).coerceAtLeast(touchSlop * 1.15f)
                val hLockMinPx = maxOf(touchSlop * 1.6f, 20.dp.toPx())

                var accumDx = 0f
                var accumDy = 0f
                var gestureMode = 0 // 0=undecided, 1=brightness/volume, 2=horizontal track swipe, 3=vertical track swipe
                var movedPastSlop = false
                var hasTriggeredSwitch = false

                var currentBrightness = getCurrentWindowBrightness(context, activity)
                var currentVolFrac = if (audioManager != null) {
                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
                } else 0.5f

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        latestHorizontalDrag(0f)
                        if (!movedPastSlop && !change.isConsumed) {
                            val edgeZone = classifyVideoEdgeTap(xFrac)
                            if (edgeZone == -1 && latestHasPrev) {
                                pendingSingleTapJob?.cancel()
                                activeSeekSide = 0
                                lastTapTimeMs = 0L
                                lastTapSide = 0
                                latestPrevVideo()
                            } else if (edgeZone == 1 && latestHasNext) {
                                pendingSingleTapJob?.cancel()
                                activeSeekSide = 0
                                lastTapTimeMs = 0L
                                lastTapSide = 0
                                latestNextVideo()
                            } else {
                                val nowMs = android.os.SystemClock.uptimeMillis()
                                val side = when {
                                    xFrac < 0.40f -> -1
                                    xFrac > 0.60f -> 1
                                    else -> 0
                                }
                                if (side != 0 && activeSeekSide == side && (nowMs - lastSeekTapMs) <= 650L) {
                                    pendingSingleTapJob?.cancel()
                                    activeSeekAccumSec += 10
                                    lastSeekTapMs = nowMs
                                    latestSeekBy(side * 10_000)
                                    latestHudUpdate(
                                        GestureHudState(
                                            type = if (side > 0) GestureHudType.SEEK_FORWARD else GestureHudType.SEEK_BACKWARD,
                                            seekDeltaSec = activeSeekAccumSec
                                        )
                                    )
                                } else if (side != 0 && lastTapSide == side && (nowMs - lastTapTimeMs) <= 320L) {
                                    pendingSingleTapJob?.cancel()
                                    activeSeekSide = side
                                    activeSeekAccumSec = 10
                                    lastSeekTapMs = nowMs
                                    lastTapTimeMs = 0L
                                    latestSeekBy(side * 10_000)
                                    latestHudUpdate(
                                        GestureHudState(
                                            type = if (side > 0) GestureHudType.SEEK_FORWARD else GestureHudType.SEEK_BACKWARD,
                                            seekDeltaSec = 10
                                        )
                                    )
                                } else if (side != 0) {
                                    activeSeekSide = 0
                                    activeSeekAccumSec = 0
                                    lastTapTimeMs = nowMs
                                    lastTapSide = side
                                    pendingSingleTapJob?.cancel()
                                    pendingSingleTapJob = launch {
                                        delay(220L)
                                        lastTapTimeMs = 0L
                                        lastTapSide = 0
                                        latestTapToggle()
                                    }
                                } else {
                                    pendingSingleTapJob?.cancel()
                                    activeSeekSide = 0
                                    lastTapTimeMs = 0L
                                    lastTapSide = 0
                                    latestTapToggle()
                                }
                            }
                        } else {
                            pendingSingleTapJob?.cancel()
                            if (!hasTriggeredSwitch && gestureMode == 2) {
                                if (accumDx <= -hThreshold && latestHasNext) latestNextVideo()
                                else if (accumDx >= hThreshold && latestHasPrev) latestPrevVideo()
                            } else if (!hasTriggeredSwitch && gestureMode == 3) {
                                if (accumDy <= -vThreshold && latestHasNext) latestNextVideo()
                                else if (accumDy >= vThreshold && latestHasPrev) latestPrevVideo()
                            }
                        }
                        break
                    }

                    val delta = change.positionChange()
                    accumDx += delta.x
                    accumDy += delta.y

                    if (abs(accumDx) > touchSlop || abs(accumDy) > touchSlop) {
                        movedPastSlop = true
                        pendingSingleTapJob?.cancel()
                    }

                    if (gestureMode == 0 && movedPastSlop) {
                        if (change.isConsumed) break
                        if (abs(accumDy) > touchSlop * 1.1f && abs(accumDy) >= abs(accumDx) * 1.05f) {
                            gestureMode = if (autoScrollMode && xFrac in 0.22f..0.78f) {
                                3 // Center vertical swipe switches videos when Auto-Scroll is ON
                            } else {
                                1 // Left/Right vertical swipe adjusts brightness / volume
                            }
                        } else if (abs(accumDx) > abs(accumDy) * 1.55f && abs(accumDx) > hLockMinPx) {
                            gestureMode = if (!autoScrollMode) 2 else 99
                        }
                    }

                    if (gestureMode == 1 && delta.y != 0f) {
                        change.consume()
                        val isLeft = xFrac < 0.5f
                        val stepFrac = (-delta.y / (heightPx * 0.72f))
                        if (isLeft) {
                            currentBrightness = (currentBrightness + stepFrac).coerceIn(0.02f, 1.0f)
                            applyWindowBrightness(activity, currentBrightness)
                            latestHudUpdate(GestureHudState(GestureHudType.BRIGHTNESS, percent = currentBrightness))
                        } else {
                            currentVolFrac = (currentVolFrac + stepFrac).coerceIn(0f, 1f)
                            AudioPlaybackController.setSystemVolumePercent(currentVolFrac)
                            latestHudUpdate(GestureHudState(GestureHudType.VOLUME, percent = currentVolFrac))
                        }
                    } else if (gestureMode == 2) {
                        change.consume()
                        if (!hasTriggeredSwitch) {
                            val clampedDrag = accumDx.coerceIn(-widthPx * 0.35f, widthPx * 0.35f)
                            latestHorizontalDrag(clampedDrag)
                            if (accumDx <= -hThreshold && latestHasNext) {
                                hasTriggeredSwitch = true
                                latestHorizontalDrag(0f)
                                latestNextVideo()
                            } else if (accumDx >= hThreshold && latestHasPrev) {
                                hasTriggeredSwitch = true
                                latestHorizontalDrag(0f)
                                latestPrevVideo()
                            }
                        }
                    } else if (gestureMode == 3) {
                        change.consume()
                        if (!hasTriggeredSwitch) {
                            if (accumDy <= -vThreshold && latestHasNext) {
                                hasTriggeredSwitch = true
                                latestNextVideo()
                            } else if (accumDy >= vThreshold && latestHasPrev) {
                                hasTriggeredSwitch = true
                                latestPrevVideo()
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Left half vertical drag adjusts Window screen brightness; Right half vertical drag adjusts Media volume.
 * Ignores taps & horizontal drags so SeekBar and transport controls remain unaffected.
 */
private fun Modifier.playerScreenVerticalGestures(
    context: Context,
    enabled: Boolean,
    onHudUpdate: (GestureHudState) -> Unit
): Modifier = pointerInput(enabled) {
    if (!enabled) return@pointerInput
    val touchSlop = viewConfiguration.touchSlop
    val activity = context as? Activity
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val isLeftSide = down.position.x < size.width / 2f
        var accumDx = 0f
        var accumDy = 0f
        var lockedVertical = false

        var currentBrightness = getCurrentWindowBrightness(context, activity)
        val maxVol = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
        var currentVolFrac = if (audioManager != null) {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
        } else 0.5f

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break

            val delta = change.positionChange()
            if (!lockedVertical) {
                if (change.isConsumed) break
                accumDx += delta.x
                accumDy += delta.y
                if (abs(accumDx) > touchSlop && abs(accumDx) > abs(accumDy)) {
                    // Horizontal gesture (e.g. seekbar) — hand off completely
                    break
                }
                if (abs(accumDy) > touchSlop && abs(accumDy) > abs(accumDx) * 1.15f) {
                    lockedVertical = true
                }
            }

            if (lockedVertical && delta.y != 0f) {
                change.consume()
                val heightPx = size.height.toFloat().coerceAtLeast(320f)
                val stepFrac = (-delta.y / (heightPx * 0.72f))
                if (isLeftSide) {
                    currentBrightness = (currentBrightness + stepFrac).coerceIn(0.02f, 1.0f)
                    applyWindowBrightness(activity, currentBrightness)
                    onHudUpdate(GestureHudState(GestureHudType.BRIGHTNESS, currentBrightness))
                } else {
                    currentVolFrac = (currentVolFrac + stepFrac).coerceIn(0f, 1.0f)
                    AudioPlaybackController.setSystemVolumePercent(currentVolFrac)
                    onHudUpdate(GestureHudState(GestureHudType.VOLUME, currentVolFrac))
                }
            }
        }
    }
}

private fun getCurrentWindowBrightness(context: Context, activity: Activity?): Float {
    val winBright = activity?.window?.attributes?.screenBrightness ?: -1f
    if (winBright in 0.01f..1.0f) return winBright
    val sysVal = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrDefault(128)
    return (sysVal / 255f).coerceIn(0.05f, 1.0f)
}

private fun applyWindowBrightness(activity: Activity?, brightness: Float) {
    val window = activity?.window ?: return
    val lp = window.attributes
    lp.screenBrightness = brightness.coerceIn(0.02f, 1.0f)
    window.attributes = lp
}

private fun formatMediaTime(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
