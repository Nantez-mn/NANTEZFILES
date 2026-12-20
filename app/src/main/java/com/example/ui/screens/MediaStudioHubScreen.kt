package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.converter.AudioExportFormat
import com.example.converter.AudioExportQuality
import com.example.converter.BlurStrength
import com.example.converter.MediaToolsEngine
import com.example.converter.TrimRegionMode
import com.example.converter.VideoAspectCrop
import com.example.converter.VideoExportFormat
import com.example.converter.VideoExportQuality
import com.example.converter.VideoFilterPreset
import com.example.converter.VideoFlipRotateOption
import com.example.model.FileCategory
import com.example.model.ManagedFile
import com.example.ui.FilesUiState
import com.example.ui.MediaStudioUiState
import com.example.ui.components.FileTypeBadgeIcon
import com.example.ui.components.MediaFormats
import com.example.ui.components.StudioAudioPreviewPane
import com.example.ui.components.StudioMergePreviewStrip
import com.example.ui.components.StudioVideoPreviewPane
import com.example.util.FileUtils

enum class MediaStudioTool(val title: String, val isVideoTool: Boolean, val accentHex: Long) {
    // 18 Video Resizer Grid Tools (6 rows x 3 columns)
    RESIZE_VIDEO("Resize Video", true, 0xFF9353FF),
    VIDEO_COMPRESSOR("Compress Videos", true, 0xFFFF2F87),
    CROP_VIDEO("Crop Video", true, 0xFFA6DC2B),
    VIDEO_CUTTER("Trim & Cut Video", true, 0xFF226DF5),
    BLUR_VIDEO("Blur Video", true, 0xFF1ECBE1),
    VIDEO_CONVERTER("Format Converter", true, 0xFF14D990),
    VIDEO_FILTER("Video Filter", true, 0xFFE224FF),
    VIDEO_TO_IMAGE("Video to Image", true, 0xFFFFA533),
    ADJUST_VIDEO("Adjust Video", true, 0xFF3A0CC9),
    VIDEO_TO_GIF("Video to GIF", true, 0xFFFF6847),
    FLIP_ROTATE("Flip & Rotate", true, 0xFF0A9C22),
    REVERSE_VIDEO("Reverse Video", true, 0xFFC5DC00),
    SPLIT_VIDEO("Split Video", true, 0xFFFF4242),
    VIDEO_MERGER("Merge Video", true, 0xFF2B95FF),
    VIDEO_SPEED("Speed Video", true, 0xFF18181F),
    LOOP_VIDEO("Loop Video", true, 0xFF1CE056),
    VIDEO_TO_AUDIO("Extract Audio", true, 0xFF7B7E87),
    ADD_MUSIC("Add Music", true, 0xFF7C0BFF),

    // Secondary compact Audio Tools
    AUDIO_CUTTER("Audio Cutter", false, 0xFF7B4DFF),
    AUDIO_MERGER("Audio Merger", false, 0xFF2B95FF),
    AUDIO_CONVERTER("Audio Convert", false, 0xFF14D990),
    AUDIO_SPEED("Audio Speed", false, 0xFF18181F),
    SET_RINGTONE("Set Ringtone", false, 0xFFFF6847)
}

val VIDEO_STUDIO_GRID_TOOLS: List<MediaStudioTool> = listOf(
    MediaStudioTool.RESIZE_VIDEO,
    MediaStudioTool.VIDEO_COMPRESSOR,
    MediaStudioTool.CROP_VIDEO,
    MediaStudioTool.VIDEO_CUTTER,
    MediaStudioTool.BLUR_VIDEO,
    MediaStudioTool.VIDEO_CONVERTER,
    MediaStudioTool.VIDEO_FILTER,
    MediaStudioTool.VIDEO_TO_IMAGE,
    MediaStudioTool.ADJUST_VIDEO,
    MediaStudioTool.VIDEO_TO_GIF,
    MediaStudioTool.FLIP_ROTATE,
    MediaStudioTool.REVERSE_VIDEO,
    MediaStudioTool.SPLIT_VIDEO,
    MediaStudioTool.VIDEO_MERGER,
    MediaStudioTool.VIDEO_SPEED,
    MediaStudioTool.LOOP_VIDEO,
    MediaStudioTool.VIDEO_TO_AUDIO,
    MediaStudioTool.ADD_MUSIC
)

private val AUDIO_STUDIO_GRID_TOOLS: List<MediaStudioTool> = listOf(
    MediaStudioTool.AUDIO_CUTTER,
    MediaStudioTool.AUDIO_MERGER,
    MediaStudioTool.AUDIO_CONVERTER,
    MediaStudioTool.AUDIO_SPEED,
    MediaStudioTool.SET_RINGTONE
)

private fun toolIcon(tool: MediaStudioTool): ImageVector = when (tool) {
    MediaStudioTool.RESIZE_VIDEO -> Icons.Rounded.AspectRatio
    MediaStudioTool.VIDEO_COMPRESSOR -> Icons.Rounded.Compress
    MediaStudioTool.CROP_VIDEO -> Icons.Rounded.Crop
    MediaStudioTool.VIDEO_CUTTER -> Icons.Rounded.ContentCut
    MediaStudioTool.BLUR_VIDEO -> Icons.Rounded.WaterDrop
    MediaStudioTool.VIDEO_CONVERTER -> Icons.AutoMirrored.Rounded.CompareArrows
    MediaStudioTool.VIDEO_FILTER -> Icons.Rounded.AutoAwesome
    MediaStudioTool.VIDEO_TO_IMAGE -> Icons.Rounded.Image
    MediaStudioTool.ADJUST_VIDEO -> Icons.Rounded.Tune
    MediaStudioTool.VIDEO_TO_GIF -> Icons.Rounded.GifBox
    MediaStudioTool.FLIP_ROTATE -> Icons.Rounded.RotateRight
    MediaStudioTool.REVERSE_VIDEO -> Icons.Rounded.FastRewind
    MediaStudioTool.SPLIT_VIDEO -> Icons.AutoMirrored.Rounded.CallSplit
    MediaStudioTool.VIDEO_MERGER -> Icons.Rounded.MergeType
    MediaStudioTool.VIDEO_SPEED -> Icons.Rounded.FastForward
    MediaStudioTool.LOOP_VIDEO -> Icons.Rounded.Loop
    MediaStudioTool.VIDEO_TO_AUDIO -> Icons.Rounded.MusicNote
    MediaStudioTool.ADD_MUSIC -> Icons.Rounded.LibraryMusic
    MediaStudioTool.AUDIO_CUTTER -> Icons.Rounded.ContentCut
    MediaStudioTool.AUDIO_MERGER -> Icons.Rounded.MergeType
    MediaStudioTool.AUDIO_CONVERTER -> Icons.Rounded.AudioFile
    MediaStudioTool.AUDIO_SPEED -> Icons.Rounded.Speed
    MediaStudioTool.SET_RINGTONE -> Icons.Rounded.NotificationsActive
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaStudioHubScreen(
    filesUiState: FilesUiState,
    studioState: MediaStudioUiState,
    mediaToolsEngine: MediaToolsEngine,
    initialVideoForCut: ManagedFile? = null,
    onBack: () -> Unit,
    onOpenDocumentConverter: () -> Unit,
    onRunVideoToAudio: (ManagedFile, AudioExportFormat, AudioExportQuality) -> Unit,
    onRunAudioTrimAdvanced: (
        ManagedFile, Long, Long, TrimRegionMode, Float, Float, Float, AudioExportQuality, AudioExportFormat
    ) -> Unit,
    onRunVideoTrimAdvanced: (
        ManagedFile, Long, Long, TrimRegionMode, Float, VideoAspectCrop, VideoExportQuality, VideoExportFormat
    ) -> Unit,
    onRunMediaTrimOrCrop: (ManagedFile, Boolean, Long, Long, Float, VideoAspectCrop) -> Unit,
    onRunMediaSpeed: (ManagedFile, Boolean, Float) -> Unit,
    onRunVideoCompress: (ManagedFile, String) -> Unit,
    onRunMediaMerge: (List<ManagedFile>, Boolean, String) -> Unit,
    onRunSetRingtone: (ManagedFile, Long, Long) -> Unit,
    onRunResizeVideo: (ManagedFile, Int, Int, Float?) -> Unit = { _, _, _, _ -> },
    onRunBlurVideo: (ManagedFile, BlurStrength) -> Unit = { _, _ -> },
    onRunVideoFilter: (ManagedFile, VideoFilterPreset) -> Unit = { _, _ -> },
    onRunAdjustVideo: (ManagedFile, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onRunFlipRotateVideo: (ManagedFile, VideoFlipRotateOption) -> Unit = { _, _ -> },
    onRunReverseVideo: (ManagedFile) -> Unit = {},
    onRunVideoToGif: (ManagedFile, Long, Long) -> Unit = { _, _, _ -> },
    onRunVideoToImages: (ManagedFile, Int, Float) -> Unit = { _, _, _ -> },
    onRunSplitVideo: (ManagedFile, Int) -> Unit = { _, _ -> },
    onRunLoopVideo: (ManagedFile, Int) -> Unit = { _, _ -> },
    onRunAddMusicToVideo: (ManagedFile, ManagedFile, Long, Long) -> Unit = { _, _, _, _ -> },
    onOpenUniversalConvertForFile: (ManagedFile) -> Unit,
    onPreviewOutput: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit,
    onExportDownloads: (ManagedFile) -> Unit,
    onDismissWriteSettings: () -> Unit
) {
    val context = LocalContext.current
    var selectedBottomTab by remember { mutableIntStateOf(0) }
    var activeTool by remember {
        mutableStateOf(if (initialVideoForCut != null) MediaStudioTool.VIDEO_CUTTER else null)
    }
    var pickedSingleFile by remember { mutableStateOf(initialVideoForCut) }
    var pickedMergeFiles by remember { mutableStateOf<List<ManagedFile>>(emptyList()) }
    var pickedAudioForMusic by remember { mutableStateOf<ManagedFile?>(null) }
    var waitingForSecondAudioPick by remember { mutableStateOf(false) }

    val videoFiles = remember(filesUiState.files) {
        filesUiState.files.filter { MediaFormats.isVideo(it) }
    }
    val audioFiles = remember(filesUiState.files) {
        filesUiState.files.filter { MediaFormats.isAudio(it) }
    }
    val convertedOutputs = remember(filesUiState.files) {
        filesUiState.files.filter {
            it.sourceTag.contains("Converted", ignoreCase = true) ||
                it.relativePath.contains("NANTEZFILES", ignoreCase = true) ||
                it.relativePath.contains("Converted", ignoreCase = true) ||
                it.category == FileCategory.ARCHIVES
        }.sortedByDescending { it.lastModified }
    }

    fun resetActiveTool() {
        pickedSingleFile = null
        pickedMergeFiles = emptyList()
        pickedAudioForMusic = null
        waitingForSecondAudioPick = false
        activeTool = null
    }

    fun stepBackOrExit() {
        when {
            activeTool != null -> resetActiveTool()
            selectedBottomTab != 0 -> selectedBottomTab = 0
            else -> onBack()
        }
    }

    BackHandler(enabled = activeTool != null || selectedBottomTab != 0) {
        stepBackOrExit()
    }

    val videoRows = remember { VIDEO_STUDIO_GRID_TOOLS.chunked(3) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = { stepBackOrExit() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                title = {
                    Text(
                        text = "Media Studio",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.navigationBarsPadding()
            ) {
                NavigationBarItem(
                    selected = selectedBottomTab == 0,
                    onClick = { selectedBottomTab = 0 },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = "Tools") },
                    label = { Text("Tools") },
                    modifier = Modifier.testTag("studio_tab_tools")
                )
                NavigationBarItem(
                    selected = selectedBottomTab == 1,
                    onClick = { selectedBottomTab = 1 },
                    icon = {
                        BadgedBox(
                            badge = {
                                val badgeCount = (convertedOutputs.size + filesUiState.conversionHistory.size)
                                    .coerceAtMost(99)
                                if (badgeCount > 0) {
                                    Badge { Text("$badgeCount") }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Outputs")
                        }
                    },
                    label = { Text("Outputs") },
                    modifier = Modifier.testTag("studio_tab_outputs")
                )
            }
        }
    ) { innerPadding ->
        if (selectedBottomTab == 0) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (studioState.isBusy || studioState.latestOutput != null || studioState.errorMessage != null) {
                    item {
                        StudioStatusCard(
                            studioState = studioState,
                            onPreviewOutput = onPreviewOutput,
                            onShareFile = onShareFile
                        )
                    }
                }

                // 6 rows x 3 columns compact Video Resizer style grid (18 tools)
                items(videoRows, key = { row -> row.joinToString("_") { it.name } }) { rowTools ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowTools.forEach { tool ->
                            CompactStudioToolCard(
                                tool = tool,
                                isHighlighted = tool == MediaStudioTool.RESIZE_VIDEO,
                                onClick = {
                                    pickedSingleFile = null
                                    pickedMergeFiles = emptyList()
                                    pickedAudioForMusic = null
                                    waitingForSecondAudioPick = false
                                    activeTool = tool
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("studio_tool_${tool.name.lowercase()}")
                            )
                        }
                    }
                }

                // Compact Audio Tools section header
                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "AUDIO TOOLS",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                // Audio tools in the exact same clean 3-column compact card layout
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AUDIO_STUDIO_GRID_TOOLS.take(3).forEach { tool ->
                                CompactStudioToolCard(
                                    tool = tool,
                                    isHighlighted = false,
                                    onClick = {
                                        pickedSingleFile = null
                                        pickedMergeFiles = emptyList()
                                        activeTool = tool
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("studio_tool_${tool.name.lowercase()}")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AUDIO_STUDIO_GRID_TOOLS.drop(3).forEach { tool ->
                                CompactStudioToolCard(
                                    tool = tool,
                                    isHighlighted = false,
                                    onClick = {
                                        pickedSingleFile = null
                                        activeTool = tool
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("studio_tool_${tool.name.lowercase()}")
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                item { Spacer(Modifier.height(10.dp)) }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        text = "Saved Outputs (${convertedOutputs.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (convertedOutputs.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                                Text("No outputs yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Edited videos, images, GIFs, audio cuts, and conversions appear here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(convertedOutputs, key = { it.id }) { item ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPreviewOutput(item) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FileTypeBadgeIcon(file = item, size = 40.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${FileUtils.formatFileSize(item.sizeBytes)} · ${item.sourceTag}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onPreviewOutput(item) }) {
                                    Icon(Icons.Rounded.PlayArrow, "Preview", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onShareFile(item) }) {
                                    Icon(Icons.Rounded.Share, "Share")
                                }
                                TextButton(onClick = { onExportDownloads(item) }) {
                                    Text("Export")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Active tool workflow modals
    activeTool?.let { tool ->
        val pool = if (tool.isVideoTool) videoFiles else audioFiles
        val isMerger = tool == MediaStudioTool.VIDEO_MERGER || tool == MediaStudioTool.AUDIO_MERGER
        val currentPick = pickedSingleFile

        when {
            isMerger -> {
                if (pickedMergeFiles.size < 2) {
                    FullscreenMediaPickerModal(
                        title = "Select ${if (tool.isVideoTool) "Videos" else "Audio Tracks"} to Merge",
                        candidates = pool,
                        isVideoPool = tool.isVideoTool,
                        multiSelect = true,
                        onConfirmSelection = { chosen -> pickedMergeFiles = chosen },
                        onDismiss = { resetActiveTool() }
                    )
                } else {
                    MergeConfirmDialog(
                        tool = tool,
                        selectedFiles = pickedMergeFiles,
                        onChangeSelection = { pickedMergeFiles = emptyList() },
                        onMerge = { outName ->
                            onRunMediaMerge(pickedMergeFiles, tool.isVideoTool, outName)
                            resetActiveTool()
                        },
                        onDismiss = { resetActiveTool() }
                    )
                }
            }
            tool == MediaStudioTool.ADD_MUSIC && currentPick != null && waitingForSecondAudioPick -> {
                FullscreenMediaPickerModal(
                    title = "Pick Music Track",
                    candidates = audioFiles,
                    isVideoPool = false,
                    multiSelect = false,
                    onConfirmSelection = { chosen ->
                        val audio = chosen.firstOrNull() ?: return@FullscreenMediaPickerModal
                        pickedAudioForMusic = audio
                        waitingForSecondAudioPick = false
                    },
                    onDismiss = { resetActiveTool() }
                )
            }
            tool == MediaStudioTool.ADD_MUSIC && currentPick != null && pickedAudioForMusic != null -> {
                val chosenAudio = pickedAudioForMusic!!
                AddMusicTrimPreviewDialog(
                    videoFile = currentPick,
                    audioFile = chosenAudio,
                    mediaToolsEngine = mediaToolsEngine,
                    onChangeAudio = { waitingForSecondAudioPick = true },
                    onApply = { aStartMs, aEndMs ->
                        onRunAddMusicToVideo(currentPick, chosenAudio, aStartMs, aEndMs)
                        resetActiveTool()
                    },
                    onDismiss = { resetActiveTool() }
                )
            }
            tool == MediaStudioTool.SET_RINGTONE && currentPick != null -> {
                RingtoneTrimPreviewDialog(
                    audioFile = currentPick,
                    mediaToolsEngine = mediaToolsEngine,
                    onApply = { rStartMs, rEndMs ->
                        onRunSetRingtone(currentPick, rStartMs, rEndMs)
                        resetActiveTool()
                    },
                    onDismiss = { resetActiveTool() }
                )
            }
            currentPick == null -> {
                FullscreenMediaPickerModal(
                    title = "Choose ${if (tool.isVideoTool) "Video" else "Audio"} · ${tool.title}",
                    candidates = pool,
                    isVideoPool = tool.isVideoTool,
                    multiSelect = false,
                    onConfirmSelection = { chosen ->
                        val picked = chosen.firstOrNull() ?: return@FullscreenMediaPickerModal
                        when (tool) {
                            MediaStudioTool.ADD_MUSIC -> {
                                pickedSingleFile = picked
                                waitingForSecondAudioPick = true
                            }
                            else -> pickedSingleFile = picked
                        }
                    },
                    onDismiss = { resetActiveTool() }
                )
            }
            tool == MediaStudioTool.AUDIO_CUTTER ||
                tool == MediaStudioTool.VIDEO_CUTTER ||
                tool == MediaStudioTool.CROP_VIDEO -> {
                MediaCutterEditorModal(
                    isVideo = tool != MediaStudioTool.AUDIO_CUTTER,
                    file = currentPick,
                    mediaToolsEngine = mediaToolsEngine,
                    onExportAudio = { startMs, endMs, trimMode, speed, fadeInSec, volumeBoost, quality, format ->
                        onRunAudioTrimAdvanced(currentPick, startMs, endMs, trimMode, speed, fadeInSec, volumeBoost, quality, format)
                        resetActiveTool()
                    },
                    onExportVideo = { startMs, endMs, trimMode, speed, crop, quality, format ->
                        onRunVideoTrimAdvanced(currentPick, startMs, endMs, trimMode, speed, crop, quality, format)
                        resetActiveTool()
                    },
                    onDismiss = { resetActiveTool() }
                )
            }
            else -> {
                ConfigureSingleMediaDialog(
                    tool = tool,
                    file = currentPick,
                    onRunVideoToAudio = { fmt, qual ->
                        onRunVideoToAudio(currentPick, fmt, qual)
                        resetActiveTool()
                    },
                    onRunAudioConvert = { fmt, qual ->
                        onRunAudioTrimAdvanced(currentPick, 0L, Long.MAX_VALUE / 1000L, TrimRegionMode.TRIM_SIDES, 1f, 0f, 1f, qual, fmt)
                        resetActiveTool()
                    },
                    onRunVideoConvert = { fmt, qual ->
                        onRunVideoTrimAdvanced(currentPick, 0L, Long.MAX_VALUE / 1000L, TrimRegionMode.TRIM_SIDES, 1f, VideoAspectCrop.ORIGINAL, qual, fmt)
                        resetActiveTool()
                    },
                    onRunSpeed = { speed ->
                        onRunMediaSpeed(currentPick, tool.isVideoTool, speed)
                        resetActiveTool()
                    },
                    onRunCompress = { preset ->
                        onRunVideoCompress(currentPick, preset)
                        resetActiveTool()
                    },
                    onRunResize = { maxDim, bitrate, ratio ->
                        onRunResizeVideo(currentPick, maxDim, bitrate, ratio)
                        resetActiveTool()
                    },
                    onRunBlur = { strength ->
                        onRunBlurVideo(currentPick, strength)
                        resetActiveTool()
                    },
                    onRunFilter = { preset ->
                        onRunVideoFilter(currentPick, preset)
                        resetActiveTool()
                    },
                    onRunAdjust = { b, c, s ->
                        onRunAdjustVideo(currentPick, b, c, s)
                        resetActiveTool()
                    },
                    onRunFlipRotate = { opt ->
                        onRunFlipRotateVideo(currentPick, opt)
                        resetActiveTool()
                    },
                    onRunVideoToGif = { startMs, durMs ->
                        onRunVideoToGif(currentPick, startMs, durMs)
                        resetActiveTool()
                    },
                    onRunVideoToImages = { count, pct ->
                        onRunVideoToImages(currentPick, count, pct)
                        resetActiveTool()
                    },
                    onRunSplit = { parts ->
                        onRunSplitVideo(currentPick, parts)
                        resetActiveTool()
                    },
                    onRunLoop = { repeats ->
                        onRunLoopVideo(currentPick, repeats)
                        resetActiveTool()
                    },
                    onRunReverse = {
                        onRunReverseVideo(currentPick)
                        resetActiveTool()
                    },
                    onDismiss = { resetActiveTool() }
                )
            }
        }
    }

    if (studioState.needsWriteSettings) {
        AlertDialog(
            onDismissRequest = onDismissWriteSettings,
            title = { Text("Allow Modify System Settings") },
            text = {
                Text("Android requires 'Modify system settings' permission to set a custom default ringtone.")
            },
            confirmButton = {
                Button(onClick = {
                    onDismissWriteSettings()
                    runCatching {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }
                }) { Text("Open Settings") }
            },
            dismissButton = {
                TextButton(onClick = onDismissWriteSettings) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CompactStudioToolCard(
    tool: MediaStudioTool,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    CompactActionCard(
        label = tool.title,
        icon = toolIcon(tool),
        accentColor = Color(tool.accentHex),
        isHighlighted = isHighlighted,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun CompactActionCard(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    isHighlighted: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    Surface(
        modifier = modifier
            .height(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(if (isHighlighted) 1.5.dp else 0.8.dp, borderColor),
        tonalElevation = 1.dp,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accentColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (accentColor == Color(0xFFA6DC2B) || accentColor == Color(0xFFC5DC00)) Color(0xFF1A1A1A) else Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StudioStatusCard(
    studioState: MediaStudioUiState,
    onPreviewOutput: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (studioState.errorMessage != null) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
        }
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (studioState.isBusy) {
                Text(
                    text = studioState.statusMessage.ifBlank { "Processing…" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                LinearProgressIndicator(
                    progress = { studioState.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (studioState.errorMessage != null) {
                Text(
                    text = studioState.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            } else if (studioState.latestOutput != null) {
                val outCtx = LocalContext.current
                val isGifOut = studioState.latestOutput.extension.equals("gif", ignoreCase = true)
                Text(
                    text = studioState.lastSummary ?: "Completed: ${studioState.latestOutput.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (isGifOut) {
                    Text(
                        text = "Tip: Tap \"Keyboard / Share\" to send to WhatsApp or copy link for Gboard.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onPreviewOutput(studioState.latestOutput) }) {
                        Text("Open")
                    }
                    OutlinedButton(onClick = {
                        if (isGifOut) {
                            FileUtils.shareGifForKeyboard(outCtx, studioState.latestOutput)
                        } else {
                            onShareFile(studioState.latestOutput)
                        }
                    }) {
                        Text(if (isGifOut) "Keyboard / Share" else "Share")
                    }
                }
            }
        }
    }
}

@Composable
private fun AddMusicTrimPreviewDialog(
    videoFile: ManagedFile,
    audioFile: ManagedFile,
    mediaToolsEngine: MediaToolsEngine,
    onChangeAudio: () -> Unit,
    onApply: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var audioTotalMs by remember(audioFile.id) { mutableLongStateOf(30_000L) }
    var startMs by remember(audioFile.id) { mutableLongStateOf(0L) }
    var endMs by remember(audioFile.id) { mutableLongStateOf(30_000L) }
    var msTargetIsStart by remember(audioFile.id) { mutableStateOf(true) }

    LaunchedEffect(audioFile.id) {
        val info = withContext(Dispatchers.IO) { mediaToolsEngine.probeMedia(audioFile) }
        val dur = info.durationMs.coerceAtLeast(1000L)
        audioTotalMs = dur
        endMs = dur
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Music & Trim Audio") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioVideoPreviewPane(
                    file = videoFile,
                    badgeText = "Video · ${FileUtils.formatFileSize(videoFile.sizeBytes)}"
                )
                StudioAudioPreviewPane(
                    file = audioFile,
                    badgeText = "${formatPreciseTime(startMs)} → ${formatPreciseTime(endMs)}"
                )
                Text(
                    text = "Trim music window (${formatPreciseTime(endMs - startMs)})",
                    style = MaterialTheme.typography.labelLarge
                )
                RangeSlider(
                    value = startMs.toFloat()..endMs.toFloat(),
                    onValueChange = { next ->
                        val s = next.start.toLong().coerceIn(0L, audioTotalMs - 500L)
                        val e = next.endInclusive.toLong().coerceIn(s + 500L, audioTotalMs)
                        startMs = s
                        endMs = e
                    },
                    valueRange = 0f..audioTotalMs.toFloat().coerceAtLeast(1000f)
                )
                MillisecondFineControls(
                    isStartSelected = msTargetIsStart,
                    activeTimeMs = if (msTargetIsStart) startMs else endMs,
                    onSelectStart = { msTargetIsStart = it },
                    onAdjustMs = { delta ->
                        if (msTargetIsStart) {
                            startMs = (startMs + delta).coerceIn(0L, endMs - 500L)
                        } else {
                            endMs = (endMs + delta).coerceIn(startMs + 500L, audioTotalMs)
                        }
                    }
                )
                TextButton(onClick = onChangeAudio) {
                    Text("Change Music Track")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(startMs, endMs) }) { Text("Apply Music") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RingtoneTrimPreviewDialog(
    audioFile: ManagedFile,
    mediaToolsEngine: MediaToolsEngine,
    onApply: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var totalMs by remember(audioFile.id) { mutableLongStateOf(30_000L) }
    var startMs by remember(audioFile.id) { mutableLongStateOf(0L) }
    var endMs by remember(audioFile.id) { mutableLongStateOf(30_000L) }
    var msTargetIsStart by remember(audioFile.id) { mutableStateOf(true) }

    LaunchedEffect(audioFile.id) {
        val info = withContext(Dispatchers.IO) { mediaToolsEngine.probeMedia(audioFile) }
        val dur = info.durationMs.coerceAtLeast(1000L)
        totalMs = dur
        endMs = dur.coerceAtMost(35_000L)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Preview & Trim Ringtone") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioAudioPreviewPane(
                    file = audioFile,
                    badgeText = "Start: ${formatPreciseTime(startMs)}"
                )
                Text(
                    text = "Ringtone clip: ${formatPreciseTime(startMs)} → ${formatPreciseTime(endMs)}",
                    style = MaterialTheme.typography.labelLarge
                )
                RangeSlider(
                    value = startMs.toFloat()..endMs.toFloat(),
                    onValueChange = { next ->
                        val s = next.start.toLong().coerceIn(0L, totalMs - 500L)
                        val e = next.endInclusive.toLong().coerceIn(s + 500L, totalMs)
                        startMs = s
                        endMs = e
                    },
                    valueRange = 0f..totalMs.toFloat().coerceAtLeast(1000f)
                )
                MillisecondFineControls(
                    isStartSelected = msTargetIsStart,
                    activeTimeMs = if (msTargetIsStart) startMs else endMs,
                    onSelectStart = { msTargetIsStart = it },
                    onAdjustMs = { delta ->
                        if (msTargetIsStart) {
                            startMs = (startMs + delta).coerceIn(0L, endMs - 500L)
                        } else {
                            endMs = (endMs + delta).coerceIn(startMs + 500L, totalMs)
                        }
                    }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(startMs, endMs) }) { Text("Set Ringtone") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun MergeConfirmDialog(
    tool: MediaStudioTool,
    selectedFiles: List<ManagedFile>,
    onChangeSelection: () -> Unit,
    onMerge: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var outputName by remember { mutableStateOf(if (tool.isVideoTool) "Merged_Video" else "Merged_Audio") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${tool.title} (${selectedFiles.size})") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioMergePreviewStrip(
                    files = selectedFiles,
                    isVideo = tool.isVideoTool
                )
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Output file name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = onChangeSelection) { Text("Change Selection") }
            }
        },
        confirmButton = {
            Button(onClick = { onMerge(outputName) }, enabled = selectedFiles.size >= 2) {
                Text("Merge (${selectedFiles.size})")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ConfigureSingleMediaDialog(
    tool: MediaStudioTool,
    file: ManagedFile,
    onRunVideoToAudio: (AudioExportFormat, AudioExportQuality) -> Unit,
    onRunAudioConvert: (AudioExportFormat, AudioExportQuality) -> Unit,
    onRunVideoConvert: (VideoExportFormat, VideoExportQuality) -> Unit,
    onRunSpeed: (Float) -> Unit,
    onRunCompress: (String) -> Unit,
    onRunResize: (Int, Int, Float?) -> Unit,
    onRunBlur: (BlurStrength) -> Unit,
    onRunFilter: (VideoFilterPreset) -> Unit,
    onRunAdjust: (Float, Float, Float) -> Unit,
    onRunFlipRotate: (VideoFlipRotateOption) -> Unit,
    onRunVideoToGif: (Long, Long) -> Unit,
    onRunVideoToImages: (Int, Float) -> Unit,
    onRunSplit: (Int) -> Unit,
    onRunLoop: (Int) -> Unit,
    onRunReverse: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSpeed by remember { mutableFloatStateOf(1.25f) }
    var selectedPreset by remember { mutableStateOf("720p HD") }
    var audioFormat by remember { mutableStateOf(AudioExportFormat.M4A) }
    var audioQuality by remember { mutableStateOf(AudioExportQuality.KBPS_256) }
    var videoFormat by remember { mutableStateOf(VideoExportFormat.MP4) }
    var videoQuality by remember { mutableStateOf(VideoExportQuality.HD_720P) }
    var resizeSpec by remember { mutableStateOf("720p") }
    var blurStrength by remember { mutableStateOf(BlurStrength.MEDIUM) }
    var filterPreset by remember { mutableStateOf(VideoFilterPreset.VIVID) }
    var flipRotate by remember { mutableStateOf(VideoFlipRotateOption.ROTATE_90) }
    var gifDurationSec by remember { mutableIntStateOf(5) }
    var imageCount by remember { mutableIntStateOf(3) }
    var imageAtPercent by remember { mutableFloatStateOf(0.25f) }
    var splitParts by remember { mutableIntStateOf(2) }
    var loopCount by remember { mutableIntStateOf(2) }
    var adjustBright by remember { mutableFloatStateOf(0.08f) }
    var adjustContrast by remember { mutableFloatStateOf(1.15f) }
    var adjustSat by remember { mutableFloatStateOf(1.1f) }

    val previewBadge = remember(
        tool, resizeSpec, selectedPreset, videoFormat, videoQuality, audioFormat, audioQuality,
        selectedSpeed, blurStrength, filterPreset, flipRotate, gifDurationSec, imageCount,
        imageAtPercent, splitParts, loopCount
    ) {
        when (tool) {
            MediaStudioTool.RESIZE_VIDEO -> "$resizeSpec · HD Audio Kept"
            MediaStudioTool.VIDEO_COMPRESSOR -> "$selectedPreset · Audio Kept"
            MediaStudioTool.VIDEO_CONVERTER -> "${videoFormat.ext.uppercase()} · ${videoQuality.label}"
            MediaStudioTool.VIDEO_TO_AUDIO, MediaStudioTool.AUDIO_CONVERTER -> "${audioFormat.ext.uppercase()} · ${audioQuality.label}"
            MediaStudioTool.VIDEO_SPEED, MediaStudioTool.AUDIO_SPEED -> "${selectedSpeed}x speed"
            MediaStudioTool.BLUR_VIDEO -> "Blur: ${blurStrength.label}"
            MediaStudioTool.VIDEO_FILTER -> "Filter: ${filterPreset.label}"
            MediaStudioTool.ADJUST_VIDEO -> "Live color preview"
            MediaStudioTool.FLIP_ROTATE -> flipRotate.label
            MediaStudioTool.VIDEO_TO_GIF -> "GIF · ${gifDurationSec}s"
            MediaStudioTool.VIDEO_TO_IMAGE -> if (imageCount == 1) "Frame @ ${(imageAtPercent * 100).toInt()}%" else "$imageCount frames"
            MediaStudioTool.SPLIT_VIDEO -> "$splitParts equal parts"
            MediaStudioTool.LOOP_VIDEO -> "Loop ${loopCount}x"
            MediaStudioTool.REVERSE_VIDEO -> "Reverse playback"
            else -> FileUtils.formatFileSize(file.sizeBytes)
        }
    }

    val previewCropRatio = when {
        tool == MediaStudioTool.RESIZE_VIDEO && resizeSpec.startsWith("1:1") -> 1f
        tool == MediaStudioTool.RESIZE_VIDEO && resizeSpec.startsWith("9:16") -> 9f / 16f
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(tool.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (tool.isVideoTool) {
                    StudioVideoPreviewPane(
                        file = file,
                        badgeText = previewBadge,
                        allowTapToPlayVideo = tool != MediaStudioTool.BLUR_VIDEO &&
                            tool != MediaStudioTool.VIDEO_FILTER &&
                            tool != MediaStudioTool.ADJUST_VIDEO &&
                            tool != MediaStudioTool.VIDEO_TO_IMAGE,
                        cropAspectRatio = previewCropRatio,
                        blurStrength = if (tool == MediaStudioTool.BLUR_VIDEO) blurStrength else null,
                        filterPreset = if (tool == MediaStudioTool.VIDEO_FILTER) filterPreset else null,
                        adjustBrightness = if (tool == MediaStudioTool.ADJUST_VIDEO) adjustBright else 0f,
                        adjustContrast = if (tool == MediaStudioTool.ADJUST_VIDEO) adjustContrast else 1f,
                        adjustSaturation = if (tool == MediaStudioTool.ADJUST_VIDEO) adjustSat else 1f,
                        flipRotateOption = if (tool == MediaStudioTool.FLIP_ROTATE) flipRotate else null,
                        frameAtPercent = if (tool == MediaStudioTool.VIDEO_TO_IMAGE && imageCount == 1) imageAtPercent else null,
                        playbackSpeed = if (tool == MediaStudioTool.VIDEO_SPEED) selectedSpeed else 1f
                    )
                } else {
                    StudioAudioPreviewPane(
                        file = file,
                        badgeText = previewBadge,
                        playbackSpeed = if (tool == MediaStudioTool.AUDIO_SPEED) selectedSpeed else 1f
                    )
                }
                Text(
                    text = "${file.name} · ${FileUtils.formatFileSize(file.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                when (tool) {
                    MediaStudioTool.RESIZE_VIDEO -> {
                        Text("Target Size & Aspect", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("1080p", "720p", "480p", "360p", "1:1 720", "9:16 720")) { spec ->
                                FilterChip(selected = resizeSpec == spec, onClick = { resizeSpec = spec }, label = { Text(spec) })
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_TO_AUDIO, MediaStudioTool.AUDIO_CONVERTER -> {
                        Text("Format", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AudioExportFormat.entries) { fmt ->
                                FilterChip(selected = audioFormat == fmt, onClick = { audioFormat = fmt }, label = { Text(fmt.label) })
                            }
                        }
                        Text("Bitrate", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AudioExportQuality.entries) { q ->
                                FilterChip(selected = audioQuality == q, onClick = { audioQuality = q }, label = { Text(q.label) })
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_CONVERTER -> {
                        Text("Format", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(VideoExportFormat.entries) { fmt ->
                                FilterChip(selected = videoFormat == fmt, onClick = { videoFormat = fmt }, label = { Text(fmt.label) })
                            }
                        }
                        Text("Quality", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(VideoExportQuality.entries) { q ->
                                FilterChip(selected = videoQuality == q, onClick = { videoQuality = q }, label = { Text(q.label) })
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_SPEED, MediaStudioTool.AUDIO_SPEED -> {
                        Text("Speed", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf(0.5f, 0.75f, 1.25f, 1.5f, 2.0f)) { sp ->
                                FilterChip(selected = selectedSpeed == sp, onClick = { selectedSpeed = sp }, label = { Text("${sp}x") })
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_COMPRESSOR -> {
                        Text("Preset", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("1080p HD", "720p HD", "480p Balanced", "360p Small")) { preset ->
                                FilterChip(selected = selectedPreset == preset, onClick = { selectedPreset = preset }, label = { Text(preset) })
                            }
                        }
                    }
                    MediaStudioTool.BLUR_VIDEO -> {
                        Text("Blur Intensity", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BlurStrength.entries.forEach { st ->
                                FilterChip(selected = blurStrength == st, onClick = { blurStrength = st }, label = { Text(st.label) })
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_FILTER -> {
                        Text("Filter Preset", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(VideoFilterPreset.entries) { preset ->
                                FilterChip(selected = filterPreset == preset, onClick = { filterPreset = preset }, label = { Text(preset.label) })
                            }
                        }
                    }
                    MediaStudioTool.ADJUST_VIDEO -> {
                        Text("Brightness (${(adjustBright * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
                        Slider(value = adjustBright, onValueChange = { adjustBright = it }, valueRange = -0.35f..0.35f)
                        Text("Contrast (${String.format(java.util.Locale.US, "%.2f", adjustContrast)}x)", style = MaterialTheme.typography.labelLarge)
                        Slider(value = adjustContrast, onValueChange = { adjustContrast = it }, valueRange = 0.6f..1.8f)
                        Text("Saturation (${String.format(java.util.Locale.US, "%.2f", adjustSat)}x)", style = MaterialTheme.typography.labelLarge)
                        Slider(value = adjustSat, onValueChange = { adjustSat = it }, valueRange = 0f..2f)
                    }
                    MediaStudioTool.FLIP_ROTATE -> {
                        Text("Orientation", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(VideoFlipRotateOption.entries) { opt ->
                                FilterChip(selected = flipRotate == opt, onClick = { flipRotate = opt }, label = { Text(opt.label) })
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_TO_GIF -> {
                        Text("GIF Duration", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3, 5, 8).forEach { sec ->
                                FilterChip(selected = gifDurationSec == sec, onClick = { gifDurationSec = sec }, label = { Text("${sec}s") })
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_TO_IMAGE -> {
                        Text("Frames to Extract", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 3, 5).forEach { n ->
                                FilterChip(selected = imageCount == n, onClick = { imageCount = n }, label = { Text("$n") })
                            }
                        }
                        if (imageCount == 1) {
                            Text("Capture Point (${(imageAtPercent * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
                            Slider(value = imageAtPercent, onValueChange = { imageAtPercent = it }, valueRange = 0.05f..0.95f)
                        }
                    }
                    MediaStudioTool.SPLIT_VIDEO -> {
                        Text("Equal Parts", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 3, 4).forEach { p ->
                                FilterChip(selected = splitParts == p, onClick = { splitParts = p }, label = { Text("$p parts") })
                            }
                        }
                    }
                    MediaStudioTool.LOOP_VIDEO -> {
                        Text("Repeat Count", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 3, 4, 5).forEach { r ->
                                FilterChip(selected = loopCount == r, onClick = { loopCount = r }, label = { Text("${r}x") })
                            }
                        }
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                when (tool) {
                    MediaStudioTool.RESIZE_VIDEO -> {
                        val (dim, br, ratio) = when (resizeSpec) {
                            "1080p" -> Triple(1080, 7_500_000, null)
                            "480p" -> Triple(480, 1_800_000, null)
                            "360p" -> Triple(360, 1_000_000, null)
                            "1:1 720" -> Triple(720, 3_800_000, 1f)
                            "9:16 720" -> Triple(720, 3_800_000, 9f / 16f)
                            else -> Triple(720, 3_800_000, null)
                        }
                        onRunResize(dim, br, ratio)
                    }
                    MediaStudioTool.VIDEO_TO_AUDIO -> onRunVideoToAudio(audioFormat, audioQuality)
                    MediaStudioTool.AUDIO_CONVERTER -> onRunAudioConvert(audioFormat, audioQuality)
                    MediaStudioTool.VIDEO_CONVERTER -> onRunVideoConvert(videoFormat, videoQuality)
                    MediaStudioTool.VIDEO_SPEED, MediaStudioTool.AUDIO_SPEED -> onRunSpeed(selectedSpeed)
                    MediaStudioTool.VIDEO_COMPRESSOR -> onRunCompress(selectedPreset)
                    MediaStudioTool.BLUR_VIDEO -> onRunBlur(blurStrength)
                    MediaStudioTool.VIDEO_FILTER -> onRunFilter(filterPreset)
                    MediaStudioTool.ADJUST_VIDEO -> onRunAdjust(adjustBright, adjustContrast, adjustSat)
                    MediaStudioTool.FLIP_ROTATE -> onRunFlipRotate(flipRotate)
                    MediaStudioTool.VIDEO_TO_GIF -> onRunVideoToGif(0L, gifDurationSec * 1000L)
                    MediaStudioTool.VIDEO_TO_IMAGE -> onRunVideoToImages(imageCount, imageAtPercent)
                    MediaStudioTool.SPLIT_VIDEO -> onRunSplit(splitParts)
                    MediaStudioTool.LOOP_VIDEO -> onRunLoop(loopCount)
                    MediaStudioTool.REVERSE_VIDEO -> onRunReverse()
                    else -> Unit
                }
            }) { Text("Run") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
