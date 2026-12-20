package com.example.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.converter.BlurStrength
import com.example.converter.VideoFilterPreset
import com.example.converter.VideoFlipRotateOption
import com.example.model.ManagedFile
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Lightweight, RAM-safe live preview pane shown inside Media Studio edit dialogs.
 * Displays real-time GPU visual effects (blur, filters, adjust sliders, flip/rotate, crop overlay),
 * scrubbable frame capture preview, or tap-to-play VideoView / audio mini-player.
 */
@Composable
fun StudioVideoPreviewPane(
    file: ManagedFile,
    badgeText: String = "",
    allowTapToPlayVideo: Boolean = true,
    cropAspectRatio: Float? = null,
    blurStrength: BlurStrength? = null,
    filterPreset: VideoFilterPreset? = null,
    adjustBrightness: Float = 0f,
    adjustContrast: Float = 1f,
    adjustSaturation: Float = 1f,
    flipRotateOption: VideoFlipRotateOption? = null,
    frameAtPercent: Float? = null,
    playbackSpeed: Float = 1f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var previewBmp by remember(file.id) { mutableStateOf<Bitmap?>(null) }
    var isLoadingFrame by remember(file.id) { mutableStateOf(true) }
    var isPlayingVideo by remember(file.id) { mutableStateOf(false) }

    val targetPct = frameAtPercent ?: 0.12f
    LaunchedEffect(file.id, (targetPct * 50).toInt()) {
        isLoadingFrame = previewBmp == null
        val loaded = loadBoundedPreviewFrame(context, file, targetPct, maxDim = 480)
        if (loaded != null) {
            previewBmp = loaded
        }
        isLoadingFrame = false
    }

    var showBefore by remember(file.id) { mutableStateOf(false) }
    val hasVisualEffect = blurStrength != null || filterPreset != null || flipRotateOption != null ||
        cropAspectRatio != null || adjustBrightness != 0f || adjustContrast != 1f || adjustSaturation != 1f

    val colorFilter = remember(filterPreset, adjustBrightness, adjustContrast, adjustSaturation, showBefore) {
        if (showBefore) null
        else when {
            filterPreset != null -> ColorFilter.colorMatrix(composeColorMatrixForPreset(filterPreset))
            adjustBrightness != 0f || adjustContrast != 1f || adjustSaturation != 1f ->
                ColorFilter.colorMatrix(composeAdjustMatrix(adjustBrightness, adjustContrast, adjustSaturation))
            else -> null
        }
    }

    val blurDp = if (showBefore) 0.dp else when (blurStrength) {
        BlurStrength.LIGHT -> 3.dp
        BlurStrength.MEDIUM -> 7.dp
        BlurStrength.STRONG -> 13.dp
        null -> 0.dp
    }

    val rotDeg = if (showBefore) 0f else (flipRotateOption?.degrees ?: 0f)
    val flipX = if (!showBefore && flipRotateOption?.flipH == true) -1f else 1f
    val flipY = if (!showBefore && flipRotateOption?.flipV == true) -1f else 1f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(186.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0E0A18))
            .clickable(enabled = allowTapToPlayVideo && !isPlayingVideo) {
                isPlayingVideo = true
            }
            .testTag("studio_video_preview_pane"),
        contentAlignment = Alignment.Center
    ) {
        if (isPlayingVideo && allowTapToPlayVideo) {
            var viewRef by remember { mutableStateOf<VideoView?>(null) }
            DisposableEffect(file.id) {
                onDispose {
                    runCatching { viewRef?.stopPlayback() }
                    viewRef = null
                }
            }
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        viewRef = this
                        val uri = resolvePlayableUri(file)
                        if (uri != null) {
                            setVideoURI(uri)
                        }
                        setOnPreparedListener { mp ->
                            runCatching {
                                mp.isLooping = true
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && playbackSpeed != 1f) {
                                    mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed.coerceIn(0.5f, 2f))
                                }
                                mp.start()
                            }
                        }
                        setOnErrorListener { _, _, _ ->
                            isPlayingVideo = false
                            true
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = rotDeg
                        scaleX = flipX
                        scaleY = flipY
                    }
            )
            IconButton(
                onClick = { isPlayingVideo = false },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .testTag("studio_video_preview_stop")
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA161024)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop preview", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            val bmp = previewBmp
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Preview of ${file.name}",
                    contentScale = ContentScale.Fit,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier)
                        .graphicsLayer {
                            rotationZ = rotDeg
                            scaleX = flipX
                            scaleY = flipY
                        }
                )
            } else if (isLoadingFrame) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(28.dp)
                )
            } else {
                Icon(
                    Icons.Rounded.Videocam,
                    contentDescription = file.name,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(40.dp)
                )
            }

            // Target crop aspect frame overlay
            if (!showBefore && cropAspectRatio != null && cropAspectRatio > 0.05f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val containerAspect = size.width / size.height.coerceAtLeast(1f)
                    val (boxW, boxH) = if (containerAspect > cropAspectRatio) {
                        (size.height * cropAspectRatio) to size.height
                    } else {
                        size.width to (size.width / cropAspectRatio)
                    }
                    val left = (size.width - boxW) / 2f
                    val top = (size.height - boxH) / 2f
                    val dim = Color(0x88000000)
                    // Outer dim bars
                    drawRect(dim, Offset.Zero, Size(left, size.height))
                    drawRect(dim, Offset(left + boxW, 0f), Size(size.width - (left + boxW), size.height))
                    drawRect(dim, Offset(left, 0f), Size(boxW, top))
                    drawRect(dim, Offset(left, top + boxH), Size(boxW, size.height - (top + boxH)))
                    // Crisp crop guide border
                    drawRect(
                        color = Color(0xFFE0B3FF),
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        style = Stroke(width = 3f)
                    )
                }
            }

            if (allowTapToPlayVideo && bmp != null) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA19122B)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Tap to play preview",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        if (badgeText.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xCC1B1230),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            ) {
                Text(
                    text = if (showBefore && hasVisualEffect) "Before (Original)" else badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (hasVisualEffect && !isPlayingVideo) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (showBefore) MaterialTheme.colorScheme.secondary else Color(0xCC281B47),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { showBefore = !showBefore }
                    .testTag("studio_preview_before_after_toggle")
            ) {
                Text(
                    text = if (showBefore) "Before · Tap for After" else "Before / After",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/**
 * Compact audio mini-player for previewing Audio Convert, Audio Speed, Extract Audio, and Add Music tracks.
 */
@Composable
fun StudioAudioPreviewPane(
    file: ManagedFile,
    badgeText: String = "",
    playbackSpeed: Float = 1f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember(file.id) { mutableStateOf(false) }
    var progress by remember(file.id) { mutableFloatStateOf(0f) }
    var durationMs by remember(file.id) { mutableIntStateOf(0) }
    var positionMs by remember(file.id) { mutableIntStateOf(0) }
    var playerRef by remember(file.id) { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(file.id) {
        onDispose {
            val mp = playerRef
            playerRef = null
            if (mp != null) {
                runCatching { if (mp.isPlaying) mp.stop() }
                runCatching { mp.release() }
            }
        }
    }

    LaunchedEffect(playerRef, playbackSpeed) {
        val mp = playerRef ?: return@LaunchedEffect
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            runCatching {
                mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed.coerceIn(0.5f, 2f))
            }
        }
    }

    LaunchedEffect(isPlaying, playerRef) {
        while (isPlaying) {
            val mp = playerRef
            if (mp != null) {
                runCatching {
                    val dur = mp.duration.coerceAtLeast(1)
                    val pos = mp.currentPosition.coerceIn(0, dur)
                    durationMs = dur
                    positionMs = pos
                    progress = pos.toFloat() / dur.toFloat()
                }
            }
            delay(180L)
        }
    }

    fun togglePlay() {
        val existing = playerRef
        if (existing != null) {
            runCatching {
                if (existing.isPlaying) {
                    existing.pause()
                    isPlaying = false
                } else {
                    existing.start()
                    isPlaying = true
                }
            }
            return
        }
        val uri = resolvePlayableUri(file) ?: return
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(context, uri)
                setOnPreparedListener { ready ->
                    durationMs = ready.duration.coerceAtLeast(0)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && playbackSpeed != 1f) {
                        runCatching {
                            ready.playbackParams = ready.playbackParams.setSpeed(playbackSpeed.coerceIn(0.5f, 2f))
                        }
                    }
                    ready.start()
                    isPlaying = true
                }
                setOnCompletionListener {
                    isPlaying = false
                    progress = 0f
                    positionMs = 0
                }
                setOnErrorListener { _, _, _ ->
                    isPlaying = false
                    true
                }
                prepareAsync()
            }
            playerRef = mp
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("studio_audio_preview_pane"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = { togglePlay() },
                modifier = Modifier.testTag("studio_audio_preview_toggle")
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (durationMs > 0) "${fmtMs(positionMs)} / ${fmtMs(durationMs)}" else FileUtils.formatFileSize(file.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (badgeText.isNotBlank()) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Thumbnail/clip strip preview shown when confirming Merge Video or Merge Audio.
 */
@Composable
fun StudioMergePreviewStrip(
    files: List<ManagedFile>,
    isVideo: Boolean,
    modifier: Modifier = Modifier
) {
    val totalBytes = remember(files) { files.sumOf { it.sizeBytes.coerceAtLeast(0L) } }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "${files.size} selected · Total ${FileUtils.formatFileSize(totalBytes)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(files, key = { it.id }) { item ->
                Column(
                    modifier = Modifier.width(84.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVideo) {
                            RecentCardPreview(
                                file = item,
                                modifier = Modifier.fillMaxSize(),
                                compactThumb = true
                            )
                        } else {
                            Icon(
                                Icons.Rounded.AudioFile,
                                contentDescription = item.name,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private suspend fun loadBoundedPreviewFrame(
    context: android.content.Context,
    file: ManagedFile,
    percent: Float,
    maxDim: Int
): Bitmap? = withContext(Dispatchers.IO) {
    val mmr = MediaMetadataRetriever()
    try {
        var opened = false
        val path = when {
            !file.id.startsWith("content://") -> file.id
            !file.uriString.startsWith("content://") && file.uriString.isNotBlank() -> file.uriString.removePrefix("file://")
            else -> null
        }
        if (path != null && File(path).exists()) {
            runCatching { mmr.setDataSource(path); opened = true }
        }
        if (!opened && file.uriString.startsWith("content://")) {
            runCatching { mmr.setDataSource(context, Uri.parse(file.uriString)); opened = true }
        }
        if (!opened && file.mediaContentUri.startsWith("content://")) {
            runCatching { mmr.setDataSource(context, Uri.parse(file.mediaContentUri)); opened = true }
        }
        if (!opened) return@withContext null

        val durUs = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L) * 1000L
        val targetUs = (durUs * percent.coerceIn(0f, 0.96f)).toLong()
        val raw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            runCatching {
                mmr.getScaledFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxDim, maxDim)
            }.getOrNull() ?: mmr.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } else {
            mmr.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } ?: return@withContext null

        val maxSide = maxOf(raw.width, raw.height).coerceAtLeast(1)
        val scaled = if (maxSide > maxDim) {
            val s = maxDim.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * s).toInt().coerceAtLeast(1),
                (raw.height * s).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== raw) raw.recycle() }
        } else raw
        if (scaled.config != Bitmap.Config.RGB_565) {
            scaled.copy(Bitmap.Config.RGB_565, false)?.also { if (it !== scaled) scaled.recycle() } ?: scaled
        } else scaled
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { mmr.release() }
    }
}

private fun resolvePlayableUri(file: ManagedFile): Uri? {
    return when {
        file.uriString.startsWith("content://") -> Uri.parse(file.uriString)
        file.mediaContentUri.startsWith("content://") -> Uri.parse(file.mediaContentUri)
        !file.id.startsWith("content://") && File(file.id).exists() -> Uri.fromFile(File(file.id))
        file.uriString.isNotBlank() -> Uri.parse(file.uriString)
        else -> null
    }
}

private fun composeColorMatrixForPreset(preset: VideoFilterPreset): ColorMatrix = when (preset) {
    VideoFilterPreset.VIVID -> ColorMatrix().apply { setToSaturation(1.55f) }
    VideoFilterPreset.BLACK_WHITE -> ColorMatrix().apply { setToSaturation(0f) }
    VideoFilterPreset.WARM -> ColorMatrix(
        floatArrayOf(
            1.12f, 0f, 0f, 0f, 12f,
            0f, 1.02f, 0f, 0f, 4f,
            0f, 0f, 0.88f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    VideoFilterPreset.COOL -> ColorMatrix(
        floatArrayOf(
            0.90f, 0f, 0f, 0f, -8f,
            0f, 1.00f, 0f, 0f, 4f,
            0f, 0f, 1.15f, 0f, 14f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    VideoFilterPreset.VINTAGE -> ColorMatrix(
        floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    VideoFilterPreset.DRAMATIC -> composeAdjustMatrix(brightness = -0.06f, contrast = 1.38f, saturation = 0.82f)
}

private fun composeAdjustMatrix(brightness: Float, contrast: Float, saturation: Float): ColorMatrix {
    val c = contrast.coerceIn(0.5f, 2.0f)
    val t = (1f - c) * 128f + brightness.coerceIn(-0.4f, 0.4f) * 255f
    val m = ColorMatrix().apply { setToSaturation(saturation.coerceIn(0f, 2.2f)) }
    val bc = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )
    m.timesAssign(bc)
    return m
}

private fun fmtMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
}
