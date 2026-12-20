package com.example.ui.screens

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.converter.AudioExportFormat
import com.example.converter.AudioExportQuality
import com.example.converter.MediaMetaInfo
import com.example.converter.MediaToolsEngine
import com.example.converter.TrimRegionMode
import com.example.converter.VideoAspectCrop
import com.example.converter.VideoExportFormat
import com.example.converter.VideoExportQuality
import com.example.model.ManagedFile
import com.example.ui.components.FileTypeBadgeIcon
import com.example.ui.components.MediaFormats
import com.example.ui.components.RecentCardPreview
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class PickerSortMode(val label: String) {
    DATE_DESC("Newest"),
    NAME_ASC("Name A–Z"),
    SIZE_ASC("Smallest"),
    SIZE_DESC("Largest")
}

private data class HoldPreviewState(
    val file: ManagedFile,
    val showAtBottom: Boolean
)

/**
 * Full-screen Media Picker with:
 * - Video frame cover thumbnails & search/sort
 * - Single-tap mark selection + top bar "Select" button to enter editing / merge mode
 * - Press-and-hold floating mini-player positioned dynamically at Top or Bottom depending on where
 *   the user long-pressed, and automatically turning off when finger lifts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullscreenMediaPickerModal(
    title: String,
    candidates: List<ManagedFile>,
    isVideoPool: Boolean,
    multiSelect: Boolean,
    onConfirmSelection: (List<ManagedFile>) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(PickerSortMode.DATE_DESC) }
    var selectedIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var holdPreview by remember { mutableStateOf<HoldPreviewState?>(null) }
    var rootHeightPx by remember { mutableFloatStateOf(1200f) }
    val scope = rememberCoroutineScope()

    val filtered = remember(candidates, searchQuery, sortMode) {
        val q = searchQuery.trim()
        val base = if (q.isEmpty()) candidates else {
            candidates.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.parentFolder.contains(q, ignoreCase = true)
            }
        }
        when (sortMode) {
            PickerSortMode.DATE_DESC -> base.sortedByDescending { it.lastModified }
            PickerSortMode.NAME_ASC -> base.sortedBy { it.name.lowercase() }
            PickerSortMode.SIZE_ASC -> base.sortedBy { it.sizeBytes }
            PickerSortMode.SIZE_DESC -> base.sortedByDescending { it.sizeBytes }
        }
    }

    val minRequired = if (multiSelect) 2 else 1
    val canConfirm = selectedIds.size >= minRequired

    fun toggleMark(file: ManagedFile) {
        selectedIds = if (multiSelect) {
            if (selectedIds.contains(file.id)) selectedIds - file.id else selectedIds + file.id
        } else {
            if (selectedIds.contains(file.id)) emptyList() else listOf(file.id)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .onGloballyPositioned { coords ->
                    if (coords.size.height > 0) rootHeightPx = coords.size.height.toFloat()
                },
            color = MaterialTheme.colorScheme.background
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            ),
                            navigationIcon = {
                                IconButton(onClick = onDismiss) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                                }
                            },
                            title = {
                                Column {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (multiSelect) {
                                            "Tap to mark (${selectedIds.size} selected) · Hold to preview"
                                        } else {
                                            "Tap to mark · Hold to preview"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            actions = {
                                Button(
                                    enabled = canConfirm,
                                    onClick = {
                                        val picked = selectedIds.mapNotNull { id ->
                                            candidates.firstOrNull { it.id == id }
                                        }
                                        if (picked.size >= minRequired) {
                                            onConfirmSelection(picked)
                                        }
                                    },
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .testTag("picker_confirm_select_button")
                                ) {
                                    Text(
                                        if (multiSelect && selectedIds.isNotEmpty()) {
                                            "Select (${selectedIds.size})"
                                        } else {
                                            "Select"
                                        }
                                    )
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search ${if (isVideoPool) "videos" else "audio tracks"}…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(PickerSortMode.entries) { mode ->
                                FilterChip(
                                    selected = sortMode == mode,
                                    onClick = { sortMode = mode },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        if (filtered.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No matching ${if (isVideoPool) "video" else "audio"} files found.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (isVideoPool) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(filtered, key = { it.id }) { file ->
                                    val isMarked = selectedIds.contains(file.id)
                                    var itemTopRootY by remember { mutableFloatStateOf(0f) }

                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .border(
                                                width = if (isMarked) 2.5.dp else 0.dp,
                                                color = if (isMarked) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                shape = RoundedCornerShape(18.dp)
                                            )
                                            .onGloballyPositioned { coords ->
                                                itemTopRootY = coords.positionInRoot().y
                                            }
                                            .pointerInput(file.id, rootHeightPx) {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    val absY = itemTopRootY + down.position.y
                                                    var triggeredHold = false
                                                    val holdJob = scope.launch {
                                                        delay(340L)
                                                        triggeredHold = true
                                                        // If pressed in top half -> show mini preview at bottom so finger doesn't cover it;
                                                        // if pressed in bottom half -> show mini preview at top.
                                                        val showBottom = absY < (rootHeightPx * 0.5f)
                                                        holdPreview = HoldPreviewState(file = file, showAtBottom = showBottom)
                                                    }
                                                    try {
                                                        val up = waitForUpOrCancellation()
                                                        holdJob.cancel()
                                                        if (triggeredHold) {
                                                            holdPreview = null
                                                        } else if (up != null) {
                                                            toggleMark(file)
                                                        }
                                                    } finally {
                                                        holdJob.cancel()
                                                        if (triggeredHold) holdPreview = null
                                                    }
                                                }
                                            },
                                        shape = RoundedCornerShape(18.dp),
                                        color = if (isMarked) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Box {
                                                RecentCardPreview(
                                                    file = file,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(104.dp)
                                                )
                                                Icon(
                                                    imageVector = if (isMarked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                    contentDescription = if (isMarked) "Selected" else "Not selected",
                                                    tint = if (isMarked) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(6.dp)
                                                        .size(24.dp)
                                                )
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = file.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${FileUtils.formatFileSize(file.sizeBytes)} · ${file.parentFolder}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(filtered, key = { it.id }) { file ->
                                    val isMarked = selectedIds.contains(file.id)
                                    var itemTopRootY by remember { mutableFloatStateOf(0f) }

                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .border(
                                                width = if (isMarked) 2.dp else 0.dp,
                                                color = if (isMarked) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            .onGloballyPositioned { coords ->
                                                itemTopRootY = coords.positionInRoot().y
                                            }
                                            .pointerInput(file.id, rootHeightPx) {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    val absY = itemTopRootY + down.position.y
                                                    var triggeredHold = false
                                                    val holdJob = scope.launch {
                                                        delay(340L)
                                                        triggeredHold = true
                                                        val showBottom = absY < (rootHeightPx * 0.5f)
                                                        holdPreview = HoldPreviewState(file = file, showAtBottom = showBottom)
                                                    }
                                                    try {
                                                        val up = waitForUpOrCancellation()
                                                        holdJob.cancel()
                                                        if (triggeredHold) {
                                                            holdPreview = null
                                                        } else if (up != null) {
                                                            toggleMark(file)
                                                        }
                                                    } finally {
                                                        holdJob.cancel()
                                                        if (triggeredHold) holdPreview = null
                                                    }
                                                }
                                            },
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (isMarked) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FileTypeBadgeIcon(file = file, size = 44.dp)
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = file.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${FileUtils.formatFileSize(file.sizeBytes)} · ${file.parentFolder}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(
                                                imageVector = if (isMarked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = if (isMarked) "Selected" else "Not selected",
                                                tint = if (isMarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating Hold-to-Preview Small Screen (Top or Bottom depending on where user long pressed)
                AnimatedVisibility(
                    visible = holdPreview != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(if (holdPreview?.showAtBottom == true) Alignment.BottomCenter else Alignment.TopCenter)
                        .padding(horizontal = 20.dp, vertical = 22.dp)
                ) {
                    holdPreview?.let { hp ->
                        HoldMiniPreviewCard(file = hp.file)
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldMiniPreviewCard(file: ManagedFile) {
    val context = LocalContext.current
    val isVideo = MediaFormats.isVideo(file)
    val mediaUri = remember(file.id) {
        if (file.mediaContentUri.startsWith("content://")) Uri.parse(file.mediaContentUri)
        else Uri.fromFile(File(file.id))
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 10.dp,
        shadowElevation = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(22.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = if (isVideo) Icons.Rounded.PlayArrow else Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Hold Preview · ${file.name}",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Release to stop",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (isVideo) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(mediaUri)
                                setOnPreparedListener { mp ->
                                    mp.isLooping = true
                                    start()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                DisposableEffect(file.id) {
                    val mp = MediaPlayer()
                    runCatching {
                        mp.setDataSource(context, mediaUri)
                        mp.isLooping = true
                        mp.setOnPreparedListener { it.start() }
                        mp.prepareAsync()
                    }
                    onDispose {
                        runCatching {
                            if (mp.isPlaying) mp.stop()
                            mp.release()
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.AudioFile, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Playing audio preview…", style = MaterialTheme.typography.titleSmall)
                            Text(file.parentFolder, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private enum class CutterBottomTool(val label: String) {
    FORMAT_QUALITY("Format & Quality"),
    CROP("Crop"),
    FADE_VOL("Fade & Vol"),
    SPEED("Speed")
}

/**
 * Full-screen Audio & Video Cutter Editor matching the waveform / trim-sides / trim-middle
 * workflow with fine timestamp +/- steppers, zoom, live transport playback, speed, fade-in,
 * volume gain, aspect crop, and selectable export Format & Quality presets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCutterEditorModal(
    isVideo: Boolean,
    file: ManagedFile,
    mediaToolsEngine: MediaToolsEngine,
    onExportAudio: (
        startMs: Long,
        endMs: Long,
        trimMode: TrimRegionMode,
        speed: Float,
        fadeInSec: Float,
        volumeBoost: Float,
        quality: AudioExportQuality,
        format: AudioExportFormat
    ) -> Unit,
    onExportVideo: (
        startMs: Long,
        endMs: Long,
        trimMode: TrimRegionMode,
        speed: Float,
        crop: VideoAspectCrop,
        quality: VideoExportQuality,
        format: VideoExportFormat
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var meta by remember(file.id) { mutableStateOf<MediaMetaInfo?>(null) }
    var waveform by remember(file.id) { mutableStateOf<List<Float>>(emptyList()) }

    LaunchedEffect(file.id) {
        meta = withContext(Dispatchers.IO) { mediaToolsEngine.probeMedia(file) }
        if (!isVideo) {
            waveform = withContext(Dispatchers.IO) { mediaToolsEngine.extractAudioWaveform(file, bars = 72) }
        }
    }

    val totalDurMs = (meta?.durationMs ?: 15_000L).coerceAtLeast(1000L)
    var startMs by remember(totalDurMs) { mutableLongStateOf(0L) }
    var endMs by remember(totalDurMs) { mutableLongStateOf(totalDurMs) }
    var trimMode by remember { mutableStateOf(TrimRegionMode.TRIM_SIDES) }
    var zoomFactor by remember { mutableFloatStateOf(1f) }

    var isPlaying by remember { mutableStateOf(false) }
    var playheadMs by remember { mutableLongStateOf(0L) }

    var selectedCrop by remember { mutableStateOf(VideoAspectCrop.ORIGINAL) }
    var selectedSpeed by remember { mutableFloatStateOf(1.0f) }
    var fadeInSec by remember { mutableFloatStateOf(0f) }
    var volumeBoost by remember { mutableFloatStateOf(1.0f) }

    var audioFormat by remember { mutableStateOf(AudioExportFormat.M4A) }
    var audioQuality by remember { mutableStateOf(AudioExportQuality.KBPS_256) }
    var videoFormat by remember { mutableStateOf(VideoExportFormat.MP4) }
    var videoQuality by remember { mutableStateOf(VideoExportQuality.FHD_1080P) }

    var activeBottomTool by remember { mutableStateOf(CutterBottomTool.FORMAT_QUALITY) }
    var showSaveConfirm by remember { mutableStateOf(false) }

    val mediaUri = remember(file.id) {
        if (file.mediaContentUri.startsWith("content://")) Uri.parse(file.mediaContentUri)
        else Uri.fromFile(File(file.id))
    }

    // Audio preview player (for Audio Cutter)
    val audioPlayer = remember(file.id, isVideo) {
        if (isVideo) null else MediaPlayer().apply {
            runCatching {
                setDataSource(context, mediaUri)
                prepareAsync()
            }
        }
    }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    DisposableEffect(audioPlayer) {
        onDispose {
            runCatching {
                if (audioPlayer?.isPlaying == true) audioPlayer.stop()
                audioPlayer?.release()
            }
        }
    }

    // Poll playhead while playing and keep within active segment when Trim Sides
    LaunchedEffect(isPlaying, startMs, endMs, trimMode) {
        while (isPlaying) {
            val pos = if (isVideo) {
                videoViewRef?.currentPosition?.toLong() ?: playheadMs
            } else {
                audioPlayer?.currentPosition?.toLong() ?: playheadMs
            }
            playheadMs = pos
            if (trimMode == TrimRegionMode.TRIM_SIDES && pos >= endMs) {
                if (isVideo) {
                    videoViewRef?.seekTo(startMs.toInt())
                } else {
                    audioPlayer?.seekTo(startMs.toInt())
                }
            }
            delay(80L)
        }
    }

    fun seekToMs(ms: Long) {
        val clamped = ms.coerceIn(0L, totalDurMs)
        playheadMs = clamped
        if (isVideo) {
            runCatching { videoViewRef?.seekTo(clamped.toInt()) }
        } else {
            runCatching { audioPlayer?.seekTo(clamped.toInt()) }
        }
    }

    fun togglePlayPause() {
        val next = !isPlaying
        isPlaying = next
        if (isVideo) {
            val vv = videoViewRef
            if (vv != null) {
                if (next) {
                    if (trimMode == TrimRegionMode.TRIM_SIDES && (vv.currentPosition < startMs || vv.currentPosition >= endMs)) {
                        vv.seekTo(startMs.toInt())
                    }
                    vv.start()
                } else {
                    vv.pause()
                }
            }
        } else if (audioPlayer != null) {
            runCatching {
                if (next) {
                    if (trimMode == TrimRegionMode.TRIM_SIDES && (audioPlayer.currentPosition < startMs || audioPlayer.currentPosition >= endMs)) {
                        audioPlayer.seekTo(startMs.toInt())
                    }
                    audioPlayer.setVolume(volumeBoost.coerceIn(0.1f, 1f), volumeBoost.coerceIn(0.1f, 1f))
                    audioPlayer.start()
                } else {
                    audioPlayer.pause()
                }
            }
        }
    }

    val outputSpanMs = if (trimMode == TrimRegionMode.TRIM_SIDES) {
        (endMs - startMs).coerceAtLeast(500L)
    } else {
        (totalDurMs - (endMs - startMs)).coerceAtLeast(500L)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        ),
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = if (isVideo) "Video Cutter" else "Audio Cutter",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            OutlinedButton(
                                onClick = { showSaveConfirm = true },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .testTag("cutter_save_button")
                            ) {
                                Text("SAVE", fontWeight = FontWeight.Bold)
                            }
                        }
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Trim sides | Trim middle toggle bar (matching screenshot layout)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TrimRegionMode.entries.forEach { mode ->
                                val selected = trimMode == mode
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { trimMode = mode },
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.ContentCut,
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Video preview surface or Audio waveform canvas
                    if (isVideo) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        setVideoURI(mediaUri)
                                        setOnPreparedListener { mp ->
                                            mp.isLooping = false
                                            seekTo(startMs.toInt())
                                        }
                                        videoViewRef = this
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            val targetRatio = selectedCrop.ratio
                            if (targetRatio != null) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val cRatio = size.width / size.height
                                    val (rw, rh) = if (cRatio > targetRatio) {
                                        (size.height * targetRatio) to size.height
                                    } else {
                                        size.width to (size.width / targetRatio)
                                    }
                                    val left = (size.width - rw) / 2f
                                    val top = (size.height - rh) / 2f
                                    drawRect(
                                        color = Color(0xFFB388FF),
                                        topLeft = Offset(left, top),
                                        size = Size(rw, rh),
                                        style = Stroke(width = 3.dp.toPx())
                                    )
                                }
                            }
                        }
                    } else {
                        val bars = waveform.ifEmpty { List(72) { 0.4f } }
                        val primaryColor = MaterialTheme.colorScheme.primary
                        val mutedColor = MaterialTheme.colorScheme.outlineVariant
                        val scrollState = rememberScrollState()

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(168.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 10.dp, vertical = 12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(scrollState)
                            ) {
                                val canvasW = (320 * zoomFactor).dp
                                Canvas(
                                    modifier = Modifier
                                        .width(canvasW)
                                        .height(144.dp)
                                ) {
                                    val barSlot = size.width / bars.size.coerceAtLeast(1)
                                    val barW = (barSlot * 0.56f).coerceAtLeast(2f)
                                    val startFrac = startMs.toFloat() / totalDurMs.toFloat()
                                    val endFrac = endMs.toFloat() / totalDurMs.toFloat()
                                    val playFrac = (playheadMs.toFloat() / totalDurMs.toFloat()).coerceIn(0f, 1f)

                                    // Highlight active keep region
                                    if (trimMode == TrimRegionMode.TRIM_SIDES) {
                                        drawRoundRect(
                                            color = primaryColor.copy(alpha = 0.14f),
                                            topLeft = Offset(startFrac * size.width, 0f),
                                            size = Size(((endFrac - startFrac) * size.width).coerceAtLeast(2f), size.height),
                                            cornerRadius = CornerRadius(8f, 8f)
                                        )
                                    } else {
                                        drawRect(
                                            color = primaryColor.copy(alpha = 0.14f),
                                            topLeft = Offset(0f, 0f),
                                            size = Size((startFrac * size.width).coerceAtLeast(0f), size.height)
                                        )
                                        drawRect(
                                            color = primaryColor.copy(alpha = 0.14f),
                                            topLeft = Offset(endFrac * size.width, 0f),
                                            size = Size(((1f - endFrac) * size.width).coerceAtLeast(0f), size.height)
                                        )
                                    }

                                    bars.forEachIndexed { idx, amp ->
                                        val frac = idx.toFloat() / bars.size.toFloat()
                                        val inMiddle = frac in startFrac..endFrac
                                        val kept = if (trimMode == TrimRegionMode.TRIM_SIDES) inMiddle else !inMiddle
                                        val bh = (amp.coerceIn(0.1f, 1f) * size.height * 0.85f)
                                        val top = (size.height - bh) / 2f
                                        drawRoundRect(
                                            color = if (kept) primaryColor else mutedColor.copy(alpha = 0.45f),
                                            topLeft = Offset(idx * barSlot, top),
                                            size = Size(barW, bh),
                                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                        )
                                    }

                                    // Start & End boundary lines
                                    val sx = startFrac * size.width
                                    val ex = endFrac * size.width
                                    drawLine(Color(0xFFE91E63), Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 3.dp.toPx())
                                    drawLine(Color(0xFFE91E63), Offset(ex, 0f), Offset(ex, size.height), strokeWidth = 3.dp.toPx())

                                    // Live playhead
                                    val px = playFrac * size.width
                                    drawLine(Color.White, Offset(px, 0f), Offset(px, size.height), strokeWidth = 2.dp.toPx())
                                }
                            }

                            // Zoom controls overlay top-right (matching screenshot)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { zoomFactor = (zoomFactor - 0.5f).coerceAtLeast(1f) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { zoomFactor = (zoomFactor + 0.5f).coerceAtMost(4f) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    // RangeSlider scrubber
                    RangeSlider(
                        value = startMs.toFloat()..endMs.toFloat(),
                        onValueChange = { next ->
                            val s = next.start.toLong().coerceIn(0L, totalDurMs - 500L)
                            val e = next.endInclusive.toLong().coerceIn(s + 500L, totalDurMs)
                            startMs = s
                            endMs = e
                        },
                        valueRange = 0f..totalDurMs.toFloat(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Start / Duration / End fine-stepper pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TimestampStepperPill(
                            label = "Start",
                            timeMs = startMs,
                            onStep = { delta ->
                                startMs = (startMs + delta).coerceIn(0L, endMs - 500L)
                                seekToMs(startMs)
                            }
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Output", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = formatPreciseTime(outputSpanMs),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        TimestampStepperPill(
                            label = "End",
                            timeMs = endMs,
                            onStep = { delta ->
                                endMs = (endMs + delta).coerceIn(startMs + 500L, totalDurMs)
                                seekToMs(endMs)
                            }
                        )
                    }

                    // Fine millisecond controls (0–999 ms, labeled 1..0 selector)
                    var msTargetIsStart by remember { mutableStateOf(true) }
                    MillisecondFineControls(
                        isStartSelected = msTargetIsStart,
                        activeTimeMs = if (msTargetIsStart) startMs else endMs,
                        onSelectStart = { msTargetIsStart = it },
                        onAdjustMs = { delta ->
                            if (msTargetIsStart) {
                                startMs = (startMs + delta).coerceIn(0L, endMs - 500L)
                                seekToMs(startMs)
                            } else {
                                endMs = (endMs + delta).coerceIn(startMs + 500L, totalDurMs)
                                seekToMs(endMs)
                            }
                        }
                    )

                    // Transport Row: Skip Start, -5s, Play/Pause, +5s, Skip End
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { seekToMs(startMs) }) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Jump to start")
                        }
                        IconButton(onClick = { seekToMs(playheadMs - 5000L) }) {
                            Icon(Icons.Rounded.Replay5, contentDescription = "Rewind 5 seconds")
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .clickable { togglePlayPause() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        IconButton(onClick = { seekToMs(playheadMs + 5000L) }) {
                            Icon(Icons.Rounded.Forward5, contentDescription = "Forward 5 seconds")
                        }
                        IconButton(onClick = { seekToMs(endMs) }) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Jump to end")
                        }
                    }

                    // Active bottom editor panel
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when (activeBottomTool) {
                                CutterBottomTool.FORMAT_QUALITY -> {
                                    if (isVideo) {
                                        item { Text("Video Format", style = MaterialTheme.typography.labelLarge) }
                                        item {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(VideoExportFormat.entries) { fmt ->
                                                    FilterChip(
                                                        selected = videoFormat == fmt,
                                                        onClick = { videoFormat = fmt },
                                                        label = { Text(fmt.label) }
                                                    )
                                                }
                                            }
                                        }
                                        item { Text("Resolution & Quality", style = MaterialTheme.typography.labelLarge) }
                                        item {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(VideoExportQuality.entries) { q ->
                                                    FilterChip(
                                                        selected = videoQuality == q,
                                                        onClick = { videoQuality = q },
                                                        label = { Text(q.label) }
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        item { Text("Audio Format", style = MaterialTheme.typography.labelLarge) }
                                        item {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(AudioExportFormat.entries) { fmt ->
                                                    FilterChip(
                                                        selected = audioFormat == fmt,
                                                        onClick = { audioFormat = fmt },
                                                        label = { Text(fmt.label) }
                                                    )
                                                }
                                            }
                                        }
                                        item { Text("Audio Bitrate", style = MaterialTheme.typography.labelLarge) }
                                        item {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(AudioExportQuality.entries) { q ->
                                                    FilterChip(
                                                        selected = audioQuality == q,
                                                        onClick = { audioQuality = q },
                                                        label = { Text(q.label) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                CutterBottomTool.CROP -> {
                                    item { Text("Aspect Crop Ratio", style = MaterialTheme.typography.labelLarge) }
                                    item {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(VideoAspectCrop.entries) { crop ->
                                                FilterChip(
                                                    selected = selectedCrop == crop,
                                                    onClick = { selectedCrop = crop },
                                                    label = { Text(crop.label) }
                                                )
                                            }
                                        }
                                    }
                                }
                                CutterBottomTool.FADE_VOL -> {
                                    item {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Fade In", style = MaterialTheme.typography.labelLarge)
                                            Text(String.format(Locale.US, "%.1fs", fadeInSec), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Slider(
                                            value = fadeInSec,
                                            onValueChange = { fadeInSec = it },
                                            valueRange = 0f..5f
                                        )
                                    }
                                    item {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("Volume Gain", style = MaterialTheme.typography.labelLarge)
                                            Text("${(volumeBoost * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Slider(
                                            value = volumeBoost,
                                            onValueChange = { volumeBoost = it },
                                            valueRange = 0.4f..2.0f
                                        )
                                    }
                                }
                                CutterBottomTool.SPEED -> {
                                    item { Text("Output Speed", style = MaterialTheme.typography.labelLarge) }
                                    item {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { sp ->
                                                FilterChip(
                                                    selected = selectedSpeed == sp,
                                                    onClick = { selectedSpeed = sp },
                                                    label = { Text("${sp}x") }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom tool switcher row (Fade/Vol, Speed, Crop, Format & Quality)
                    val bottomTools = if (isVideo) {
                        listOf(
                            CutterBottomTool.FORMAT_QUALITY to Icons.Rounded.Tune,
                            CutterBottomTool.CROP to Icons.Rounded.Crop,
                            CutterBottomTool.SPEED to Icons.Rounded.Speed
                        )
                    } else {
                        listOf(
                            CutterBottomTool.FADE_VOL to Icons.Rounded.VolumeUp,
                            CutterBottomTool.SPEED to Icons.Rounded.Speed,
                            CutterBottomTool.FORMAT_QUALITY to Icons.Rounded.Tune
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        bottomTools.forEach { (toolTab, icon) ->
                            val selected = activeBottomTool == toolTab
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { activeBottomTool = toolTab }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = toolTab.label,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = toolTab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveConfirm) {
        AlertDialog(
            onDismissRequest = { showSaveConfirm = false },
            title = { Text("Export ${if (isVideo) "Video" else "Audio"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Mode: ${trimMode.label} · Speed: ${selectedSpeed}x · Span: ${formatPreciseTime(outputSpanMs)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (isVideo) {
                        Text("Format: ${videoFormat.label} · Quality: ${videoQuality.label}", fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("Format: ${audioFormat.label} · Quality: ${audioQuality.label}", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showSaveConfirm = false
                    if (isPlaying) togglePlayPause()
                    if (isVideo) {
                        onExportVideo(startMs, endMs, trimMode, selectedSpeed, selectedCrop, videoQuality, videoFormat)
                    } else {
                        onExportAudio(startMs, endMs, trimMode, selectedSpeed, fadeInSec, volumeBoost, audioQuality, audioFormat)
                    }
                }) { Text("Save Now") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveConfirm = false }) { Text("Back") }
            }
        )
    }
}

@Composable
private fun TimestampStepperPill(
    label: String,
    timeMs: Long,
    onStep: (Long) -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
            ) {
                IconButton(
                    onClick = { onStep(-100L) },
                    modifier = Modifier.testTag("stepper_minus_${label.lowercase()}")
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease $label by 0.1s (100 ms)", modifier = Modifier.size(16.dp))
                }
                Text(
                    text = formatPreciseTime(timeMs),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                IconButton(
                    onClick = { onStep(100L) },
                    modifier = Modifier.testTag("stepper_plus_${label.lowercase()}")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase $label by 0.1s (100 ms)", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
internal fun MillisecondFineControls(
    isStartSelected: Boolean,
    activeTimeMs: Long,
    onSelectStart: (Boolean) -> Unit,
    onAdjustMs: (Long) -> Unit
) {
    val activeTenthsDigit = ((activeTimeMs % 1000L) / 100L).toInt().coerceIn(0, 9)
    val digits = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 0)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Milliseconds (1/1000 s) · −/+ steps 0.1 s (100 ms)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = isStartSelected,
                        onClick = { onSelectStart(true) },
                        label = { Text("Start ms", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = !isStartSelected,
                        onClick = { onSelectStart(false) },
                        label = { Text("End ms", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onAdjustMs(-100L) }
                            .testTag("ms_minus_100")
                    ) {
                        Text(
                            "-100",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onAdjustMs(-10L) }
                            .testTag("ms_minus_10")
                    ) {
                        Text(
                            "-10",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onAdjustMs(10L) }
                            .testTag("ms_plus_10")
                    ) {
                        Text(
                            "+10",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onAdjustMs(100L) }
                            .testTag("ms_plus_100")
                    ) {
                        Text(
                            "+100",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            // Millisecond scale labeled 1..0 (each step = 100ms tenth of a second)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                digits.forEach { d ->
                    val active = d == activeTenthsDigit
                    Surface(
                        shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                val targetSub = d * 100L
                                val curSub = activeTimeMs % 1000L
                                onAdjustMs(targetSub - curSub)
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = d.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun formatPreciseTime(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSec = safe / 1000L
    val remMs = safe % 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d.%03d", min, sec, remMs)
}
