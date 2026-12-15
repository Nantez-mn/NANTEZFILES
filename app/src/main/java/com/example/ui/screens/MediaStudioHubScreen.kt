package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.converter.AudioExportFormat
import com.example.converter.AudioExportQuality
import com.example.converter.MediaMetaInfo
import com.example.converter.MediaToolsEngine
import com.example.converter.TrimRegionMode
import com.example.converter.VideoAspectCrop
import com.example.converter.VideoExportFormat
import com.example.converter.VideoExportQuality
import com.example.model.FileCategory
import com.example.model.ManagedFile
import com.example.ui.FilesUiState
import com.example.ui.MediaStudioUiState
import com.example.ui.components.FileTypeBadgeIcon
import com.example.ui.components.MediaFormats
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class MediaStudioTool(val title: String, val isVideoTool: Boolean) {
    VIDEO_TO_AUDIO("Video to Audio", true),
    AUDIO_CUTTER("Audio Cutter", false),
    VIDEO_CUTTER("Video Cutter (Trim & Crop)", true),
    VIDEO_MERGER("Video Merger", true),
    VIDEO_CONVERTER("Video Converter", true),
    VIDEO_SPEED("Video Speed", true),
    VIDEO_COMPRESSOR("Video Compressor", true),
    AUDIO_MERGER("Audio Merger", false),
    AUDIO_CONVERTER("Audio Converter", false),
    AUDIO_SPEED("Audio Speed", false),
    SET_RINGTONE("Set Ringtone", false)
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
        ManagedFile,
        Long,
        Long,
        TrimRegionMode,
        Float,
        Float,
        Float,
        AudioExportQuality,
        AudioExportFormat
    ) -> Unit,
    onRunVideoTrimAdvanced: (
        ManagedFile,
        Long,
        Long,
        TrimRegionMode,
        Float,
        VideoAspectCrop,
        VideoExportQuality,
        VideoExportFormat
    ) -> Unit,
    onRunMediaTrimOrCrop: (ManagedFile, Boolean, Long, Long, Float, VideoAspectCrop) -> Unit,
    onRunMediaSpeed: (ManagedFile, Boolean, Float) -> Unit,
    onRunVideoCompress: (ManagedFile, String) -> Unit,
    onRunMediaMerge: (List<ManagedFile>, Boolean, String) -> Unit,
    onRunSetRingtone: (ManagedFile) -> Unit,
    onOpenUniversalConvertForFile: (ManagedFile) -> Unit,
    onPreviewOutput: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit,
    onExportDownloads: (ManagedFile) -> Unit,
    onDismissWriteSettings: () -> Unit
) {
    val context = LocalContext.current
    var selectedBottomTab by remember { mutableIntStateOf(0) } // 0 = Tools, 1 = Output Folder
    var activeTool by remember {
        mutableStateOf(if (initialVideoForCut != null) MediaStudioTool.VIDEO_CUTTER else null)
    }
    var pickedSingleFile by remember { mutableStateOf(initialVideoForCut) }
    var pickedMergeFiles by remember { mutableStateOf<List<ManagedFile>>(emptyList()) }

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

    fun stepBackOrExit() {
        when {
            activeTool != null -> {
                pickedSingleFile = null
                pickedMergeFiles = emptyList()
                activeTool = null
            }
            selectedBottomTab != 0 -> selectedBottomTab = 0
            else -> onBack()
        }
    }

    BackHandler(enabled = activeTool != null || selectedBottomTab != 0) {
        stepBackOrExit()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = { stepBackOrExit() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                title = {
                    Column {
                        Text("Media & Converter Studio", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Video/Audio Cutters, Mergers, Compressors & Outputs",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenDocumentConverter,
                        modifier = Modifier.testTag("studio_open_doc_converter")
                    ) {
                        Icon(
                            Icons.Rounded.SwapHoriz,
                            contentDescription = "Document & All Formats Converter",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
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
                            Icon(Icons.Rounded.FolderOpen, contentDescription = "Output Folder")
                        }
                    },
                    label = { Text("Output Folder") },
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
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Active Progress / Output Banner
                if (studioState.isBusy || studioState.latestOutput != null || studioState.errorMessage != null) {
                    item {
                        StudioStatusCard(
                            studioState = studioState,
                            onPreviewOutput = onPreviewOutput,
                            onShareFile = onShareFile
                        )
                    }
                }

                // Hero Row: Large left "Video to Audio" + stacked right "Audio Cutter" & "Video Cutter"
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(212.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Left Hero Tile: Video to Audio (Purple M3 gradient)
                        Surface(
                            modifier = Modifier
                                .weight(1.18f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(24.dp))
                                .clickable {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.VIDEO_TO_AUDIO
                                }
                                .testTag("studio_video_to_audio"),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.tertiary
                                            )
                                        )
                                    )
                                    .padding(18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = Color.White.copy(alpha = 0.22f),
                                        modifier = Modifier.size(56.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Rounded.LibraryMusic,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Video to Audio",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Extract MP3 / M4A",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }

                        // Right Stacked Cutters: Audio Cutter & Video Cutter
                        Column(
                            modifier = Modifier
                                .weight(0.92f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            StudioStackedCard(
                                title = "Audio Cutter",
                                icon = Icons.Rounded.ContentCut,
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.AUDIO_CUTTER
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("studio_audio_cutter")
                            )
                            StudioStackedCard(
                                title = "Video Cutter",
                                subtitle = "Trim & Crop",
                                icon = Icons.Rounded.Crop,
                                tint = MaterialTheme.colorScheme.tertiary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.VIDEO_CUTTER
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("studio_video_cutter")
                            )
                        }
                    }
                }

                // VIDEO Section (4 tools)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "VIDEO",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StudioSmallToolTile(
                                label = "Video\nMerger",
                                icon = Icons.Rounded.MergeType,
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    pickedMergeFiles = emptyList()
                                    activeTool = MediaStudioTool.VIDEO_MERGER
                                },
                                modifier = Modifier.weight(1f).testTag("studio_video_merger")
                            )
                            StudioSmallToolTile(
                                label = "Video\nConverter",
                                icon = Icons.Rounded.MovieCreation,
                                tint = MaterialTheme.colorScheme.secondary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.VIDEO_CONVERTER
                                },
                                modifier = Modifier.weight(1f).testTag("studio_video_converter")
                            )
                            StudioSmallToolTile(
                                label = "Video\nSpeed",
                                icon = Icons.Rounded.Speed,
                                tint = MaterialTheme.colorScheme.tertiary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.VIDEO_SPEED
                                },
                                modifier = Modifier.weight(1f).testTag("studio_video_speed")
                            )
                            StudioSmallToolTile(
                                label = "Video\nCompressor",
                                icon = Icons.Rounded.Compress,
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.VIDEO_COMPRESSOR
                                },
                                modifier = Modifier.weight(1f).testTag("studio_video_compressor")
                            )
                        }
                    }
                }

                // AUDIO Section (4 tools)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "AUDIO",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StudioSmallToolTile(
                                label = "Audio\nMerger",
                                icon = Icons.Rounded.MergeType,
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    pickedMergeFiles = emptyList()
                                    activeTool = MediaStudioTool.AUDIO_MERGER
                                },
                                modifier = Modifier.weight(1f).testTag("studio_audio_merger")
                            )
                            StudioSmallToolTile(
                                label = "Audio\nConverter",
                                icon = Icons.Rounded.AudioFile,
                                tint = MaterialTheme.colorScheme.secondary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.AUDIO_CONVERTER
                                },
                                modifier = Modifier.weight(1f).testTag("studio_audio_converter")
                            )
                            StudioSmallToolTile(
                                label = "Audio\nSpeed",
                                icon = Icons.Rounded.Speed,
                                tint = MaterialTheme.colorScheme.tertiary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.AUDIO_SPEED
                                },
                                modifier = Modifier.weight(1f).testTag("studio_audio_speed")
                            )
                            StudioSmallToolTile(
                                label = "Set\nRingtone",
                                icon = Icons.Rounded.NotificationsActive,
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    pickedSingleFile = null
                                    activeTool = MediaStudioTool.SET_RINGTONE
                                },
                                modifier = Modifier.weight(1f).testTag("studio_set_ringtone")
                            )
                        }
                    }
                }

                // Document & Archive Converter quick card
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onOpenDocumentConverter),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Documents, Images & Archive Converter", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "PDF ↔ DOCX, LaTeX → PDF, XLSX, ZIP/GZ Unzip, GIF & Stickers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Output Folder Tab
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        text = "Converted & Media Studio Outputs (${convertedOutputs.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (convertedOutputs.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                Text("No converted outputs yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Any trimmed, merged, compressed, or converted files saved to NANTEZFILES/Converted appear here automatically.",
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
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onPreviewOutput(item) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FileTypeBadgeIcon(file = item, size = 44.dp)
                                Spacer(Modifier.width(12.dp))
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

    // Active Tool Dialog (Fullscreen Picker -> Cutter / Merge / Format & Quality Config -> Run)
    activeTool?.let { tool ->
        val pool = if (tool.isVideoTool) videoFiles else audioFiles
        val isMerger = tool == MediaStudioTool.VIDEO_MERGER || tool == MediaStudioTool.AUDIO_MERGER
        val currentPick = pickedSingleFile

        if (isMerger) {
            if (pickedMergeFiles.size < 2) {
                FullscreenMediaPickerModal(
                    title = "Select ${if (tool.isVideoTool) "Videos" else "Audio Tracks"} to Merge",
                    candidates = pool,
                    isVideoPool = tool.isVideoTool,
                    multiSelect = true,
                    onConfirmSelection = { chosen -> pickedMergeFiles = chosen },
                    onDismiss = {
                        activeTool = null
                        pickedMergeFiles = emptyList()
                    }
                )
            } else {
                MergeConfirmDialog(
                    tool = tool,
                    selectedFiles = pickedMergeFiles,
                    onChangeSelection = { pickedMergeFiles = emptyList() },
                    onMerge = { outName ->
                        onRunMediaMerge(pickedMergeFiles, tool.isVideoTool, outName)
                        activeTool = null
                        pickedMergeFiles = emptyList()
                    },
                    onDismiss = {
                        activeTool = null
                        pickedMergeFiles = emptyList()
                    }
                )
            }
        } else if (currentPick == null) {
            FullscreenMediaPickerModal(
                title = "Choose ${if (tool.isVideoTool) "Video" else "Audio"} · ${tool.title}",
                candidates = pool,
                isVideoPool = tool.isVideoTool,
                multiSelect = false,
                onConfirmSelection = { chosen ->
                    val picked = chosen.firstOrNull() ?: return@FullscreenMediaPickerModal
                    if (tool == MediaStudioTool.SET_RINGTONE) {
                        onRunSetRingtone(picked)
                        activeTool = null
                    } else {
                        pickedSingleFile = picked
                    }
                },
                onDismiss = { activeTool = null }
            )
        } else if (tool == MediaStudioTool.AUDIO_CUTTER || tool == MediaStudioTool.VIDEO_CUTTER) {
            MediaCutterEditorModal(
                isVideo = tool == MediaStudioTool.VIDEO_CUTTER,
                file = currentPick,
                mediaToolsEngine = mediaToolsEngine,
                onExportAudio = { startMs, endMs, trimMode, speed, fadeInSec, volumeBoost, quality, format ->
                    onRunAudioTrimAdvanced(currentPick, startMs, endMs, trimMode, speed, fadeInSec, volumeBoost, quality, format)
                    pickedSingleFile = null
                    activeTool = null
                },
                onExportVideo = { startMs, endMs, trimMode, speed, crop, quality, format ->
                    onRunVideoTrimAdvanced(currentPick, startMs, endMs, trimMode, speed, crop, quality, format)
                    pickedSingleFile = null
                    activeTool = null
                },
                onDismiss = {
                    pickedSingleFile = null
                    activeTool = null
                }
            )
        } else {
            ConfigureSingleMediaDialog(
                tool = tool,
                file = currentPick,
                mediaToolsEngine = mediaToolsEngine,
                onRunVideoToAudio = { fmt, qual ->
                    onRunVideoToAudio(currentPick, fmt, qual)
                    pickedSingleFile = null
                    activeTool = null
                },
                onRunAudioConvert = { fmt, qual ->
                    onRunAudioTrimAdvanced(currentPick, 0L, Long.MAX_VALUE / 1000L, TrimRegionMode.TRIM_SIDES, 1f, 0f, 1f, qual, fmt)
                    pickedSingleFile = null
                    activeTool = null
                },
                onRunVideoConvert = { fmt, qual ->
                    onRunVideoTrimAdvanced(currentPick, 0L, Long.MAX_VALUE / 1000L, TrimRegionMode.TRIM_SIDES, 1f, VideoAspectCrop.ORIGINAL, qual, fmt)
                    pickedSingleFile = null
                    activeTool = null
                },
                onRunSpeed = { speed ->
                    onRunMediaSpeed(currentPick, tool.isVideoTool, speed)
                    pickedSingleFile = null
                    activeTool = null
                },
                onRunCompress = { preset ->
                    onRunVideoCompress(currentPick, preset)
                    pickedSingleFile = null
                    activeTool = null
                },
                onDismiss = {
                    pickedSingleFile = null
                    activeTool = null
                }
            )
        }
    }

    if (studioState.needsWriteSettings) {
        AlertDialog(
            onDismissRequest = onDismissWriteSettings,
            title = { Text("Allow Modify System Settings") },
            text = {
                Text("Android requires 'Modify system settings' permission to set a custom default ringtone. Open settings to grant it, then tap Set Ringtone again.")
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
private fun StudioStatusCard(
    studioState: MediaStudioUiState,
    onPreviewOutput: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (studioState.errorMessage != null) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                Text(
                    text = studioState.lastSummary ?: "Completed: ${studioState.latestOutput.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onPreviewOutput(studioState.latestOutput) }) {
                        Text("Play Output")
                    }
                    OutlinedButton(onClick = { onShareFile(studioState.latestOutput) }) {
                        Text("Share")
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioStackedCard(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StudioSmallToolTile(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier.size(64.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label.replace('\n', ' '), tint = tint, modifier = Modifier.size(28.dp))
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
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
        title = { Text("${tool.title} (${selectedFiles.size} selected)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Output file name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier.height(180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(selectedFiles, key = { it.id }) { file ->
                        Text(
                            text = "• ${file.name}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                TextButton(onClick = onChangeSelection) {
                    Text("Change Selected Files")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onMerge(outputName) },
                enabled = selectedFiles.size >= 2
            ) { Text("Merge (${selectedFiles.size})") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ConfigureSingleMediaDialog(
    tool: MediaStudioTool,
    file: ManagedFile,
    mediaToolsEngine: MediaToolsEngine,
    onRunVideoToAudio: (AudioExportFormat, AudioExportQuality) -> Unit,
    onRunAudioConvert: (AudioExportFormat, AudioExportQuality) -> Unit,
    onRunVideoConvert: (VideoExportFormat, VideoExportQuality) -> Unit,
    onRunSpeed: (Float) -> Unit,
    onRunCompress: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSpeed by remember { mutableFloatStateOf(1.25f) }
    var selectedPreset by remember { mutableStateOf("1080p HD") }
    var audioFormat by remember { mutableStateOf(AudioExportFormat.M4A) }
    var audioQuality by remember { mutableStateOf(AudioExportQuality.KBPS_256) }
    var videoFormat by remember { mutableStateOf(VideoExportFormat.MP4) }
    var videoQuality by remember { mutableStateOf(VideoExportQuality.FHD_1080P) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${tool.title} · ${file.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (tool) {
                    MediaStudioTool.VIDEO_TO_AUDIO,
                    MediaStudioTool.AUDIO_CONVERTER -> {
                        Text("Output Audio Format", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AudioExportFormat.entries) { fmt ->
                                FilterChip(
                                    selected = audioFormat == fmt,
                                    onClick = { audioFormat = fmt },
                                    label = { Text(fmt.label) }
                                )
                            }
                        }
                        Text("Audio Bitrate", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AudioExportQuality.entries) { q ->
                                FilterChip(
                                    selected = audioQuality == q,
                                    onClick = { audioQuality = q },
                                    label = { Text(q.label) }
                                )
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_CONVERTER -> {
                        Text("Output Video Format", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(VideoExportFormat.entries) { fmt ->
                                FilterChip(
                                    selected = videoFormat == fmt,
                                    onClick = { videoFormat = fmt },
                                    label = { Text(fmt.label) }
                                )
                            }
                        }
                        Text("Resolution & Quality", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(VideoExportQuality.entries) { q ->
                                FilterChip(
                                    selected = videoQuality == q,
                                    onClick = { videoQuality = q },
                                    label = { Text(q.label) }
                                )
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_SPEED,
                    MediaStudioTool.AUDIO_SPEED -> {
                        Text("Target Playback Speed", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf(0.5f, 0.75f, 1.25f, 1.5f, 2.0f)) { sp ->
                                FilterChip(
                                    selected = selectedSpeed == sp,
                                    onClick = { selectedSpeed = sp },
                                    label = { Text("${sp}x") }
                                )
                            }
                        }
                    }
                    MediaStudioTool.VIDEO_COMPRESSOR -> {
                        Text("Compression Resolution Preset", style = MaterialTheme.typography.titleSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("4K (2160p)", "1080p HD", "720p HD", "480p Balanced", "360p Small")) { preset ->
                                FilterChip(
                                    selected = selectedPreset == preset,
                                    onClick = { selectedPreset = preset },
                                    label = { Text(preset) }
                                )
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
                    MediaStudioTool.VIDEO_TO_AUDIO -> onRunVideoToAudio(audioFormat, audioQuality)
                    MediaStudioTool.AUDIO_CONVERTER -> onRunAudioConvert(audioFormat, audioQuality)
                    MediaStudioTool.VIDEO_CONVERTER -> onRunVideoConvert(videoFormat, videoQuality)
                    MediaStudioTool.VIDEO_SPEED,
                    MediaStudioTool.AUDIO_SPEED -> onRunSpeed(selectedSpeed)
                    MediaStudioTool.VIDEO_COMPRESSOR -> onRunCompress(selectedPreset)
                    else -> Unit
                }
            }) { Text("Process") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
