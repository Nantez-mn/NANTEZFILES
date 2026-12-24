package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileCategory
import com.example.model.ManagedFile
import com.example.ui.FilesUiState
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.FileInfoDialog
import com.example.ui.components.FileOverflowMenu
import com.example.ui.components.ManagedFileRow
import com.example.ui.components.MediaFormats
import com.example.ui.components.RecentCardPreview
import com.example.ui.components.RenameFileDialog
import com.example.ui.theme.AppThemeMode
import com.example.util.FileUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesHomeScreen(
    uiState: FilesUiState,
    onOpenDrawer: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCycleTheme: () -> Unit,
    onManualRescan: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenRecentAll: () -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenStarred: () -> Unit,
    onOpenSafeFolder: () -> Unit,
    onOpenInternalStorage: () -> Unit,
    onOpenConverterHub: () -> Unit,
    onOpenMediaStudio: () -> Unit = onOpenConverterHub,
    onToggleSelect: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onSelectAll: (List<ManagedFile>) -> Unit = {},
    onDeleteFiles: (List<ManagedFile>) -> Unit = {},
    onPreviewFile: (ManagedFile) -> Unit,
    onEditFile: (ManagedFile) -> Unit = {},
    onOpenCreateHub: () -> Unit = {},
    onConvertFile: (ManagedFile) -> Unit,
    onToggleStar: (ManagedFile) -> Unit,
    onRenameFile: (ManagedFile, String) -> Unit,
    onMoveSafe: (ManagedFile) -> Unit,
    onExportDownloads: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit,
    onShareFiles: (List<ManagedFile>) -> Unit = { list -> list.firstOrNull()?.let(onShareFile) },
    onOpenExternal: (ManagedFile) -> Unit,
    onDeleteFile: (ManagedFile) -> Unit,
    onCreateQuickDoc: (String, String) -> Unit,
    hasMiniAudioBar: Boolean = false,
    activeAudioId: String? = null,
    isAudioPlaying: Boolean = false,
    onPlayAudio: (ManagedFile, List<ManagedFile>) -> Unit = { file, _ -> onPreviewFile(file) },
    onCopyTo: (ManagedFile) -> Unit = {},
    onMoveTo: (ManagedFile) -> Unit = {},
    onBatchCopyTo: (List<ManagedFile>) -> Unit = {},
    onBatchMoveTo: (List<ManagedFile>) -> Unit = {},
    onBatchMoveSafe: (List<ManagedFile>) -> Unit = { list -> list.forEach(onMoveSafe) },
    onEditImage: (ManagedFile) -> Unit = {},
    onTogglePin: (ManagedFile) -> Unit = {},
    onOpenAppInspector: () -> Unit = {},
    onOpenFileShare: () -> Unit = {}
) {
    var pendingDeleteList by remember { mutableStateOf<List<ManagedFile>?>(null) }
    var pendingRename by remember { mutableStateOf<ManagedFile?>(null) }
    var infoTargetFile by remember { mutableStateOf<ManagedFile?>(null) }
    var showCollectionsMenu by remember { mutableStateOf(false) }

    BackHandler(
        enabled = showCollectionsMenu || uiState.selectedIds.isNotEmpty() || uiState.searchQuery.isNotEmpty()
    ) {
        when {
            showCollectionsMenu -> showCollectionsMenu = false
            uiState.selectedIds.isNotEmpty() -> onClearSelection()
            uiState.searchQuery.isNotEmpty() -> onSearchQueryChange("")
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenFileShare,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = if (hasMiniAudioBar) 80.dp else 0.dp)
                    .size(62.dp)
                    .testTag("file_share_center_fab")
            ) {
                Icon(
                    imageVector = Icons.Rounded.WifiTethering,
                    contentDescription = "Fast File Share (Send / Receive)",
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                TopSearchPillBar(
                    query = uiState.searchQuery,
                    themeMode = uiState.themeMode,
                    isScanning = uiState.isScanning,
                    onOpenDrawer = onOpenDrawer,
                    onQueryChange = onSearchQueryChange,
                    onCycleTheme = onCycleTheme,
                    onManualRescan = onManualRescan
                )

                PullToRefreshBox(
                    isRefreshing = uiState.isScanning,
                    onRefresh = onManualRescan,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = if (hasMiniAudioBar) 180.dp else 108.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                if (!uiState.hasAllFilesAccess) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            tonalElevation = 2.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Security,
                                        null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "All Files Access Required",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Text(
                                    text = "Grant All Files Access so NANTEZFILES can automatically index your device Downloads, Documents, Media, and ZIPs in the background.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    modifier = Modifier.testTag("grant_all_files_button")
                                ) {
                                    Text("Allow All Files Access")
                                }
                            }
                        }
                    }
                }

                if (uiState.searchQuery.isNotBlank()) {
                    val selectedSearchFiles = uiState.files.filter { uiState.selectedIds.contains(it.id) }
                    val inSearchSelection = selectedSearchFiles.isNotEmpty()
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (inSearchSelection) "${selectedSearchFiles.size} selected" else "${uiState.files.size} matching file(s)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (inSearchSelection) {
                                var homeBatchMore by remember { mutableStateOf(false) }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onSelectAll(uiState.files) }) {
                                        Icon(Icons.Rounded.SelectAll, "Select all")
                                    }
                                    IconButton(onClick = { onShareFiles(selectedSearchFiles) }) {
                                        Icon(Icons.Rounded.Share, "Share selected files")
                                    }
                                    IconButton(onClick = { pendingDeleteList = selectedSearchFiles }) {
                                        Icon(Icons.Rounded.Delete, "Move to Trash", tint = MaterialTheme.colorScheme.error)
                                    }
                                    IconButton(onClick = { homeBatchMore = true }) {
                                        Icon(Icons.Rounded.MoreVert, "More actions")
                                        DropdownMenu(
                                            expanded = homeBatchMore,
                                            onDismissRequest = { homeBatchMore = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Move to Safe Folder") },
                                                leadingIcon = { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                                                onClick = {
                                                    homeBatchMore = false
                                                    onBatchMoveSafe(selectedSearchFiles)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Copy to folder…") },
                                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                                onClick = {
                                                    homeBatchMore = false
                                                    onBatchCopyTo(selectedSearchFiles)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Move to folder…") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                                                onClick = {
                                                    homeBatchMore = false
                                                    onBatchMoveTo(selectedSearchFiles)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Clear selection") },
                                                leadingIcon = { Icon(Icons.Rounded.Close, null) },
                                                onClick = {
                                                    homeBatchMore = false
                                                    onClearSelection()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (uiState.files.isEmpty()) {
                        item {
                            EmptyHintCard(
                                title = "No files match \"${uiState.searchQuery}\"",
                                subtitle = "Try another filename or extension (pdf, docx, jpg, mp3, mp4, zip, tex).",
                                onCreateDoc = onOpenCreateHub,
                                onOpenConverter = onOpenConverterHub
                            )
                        }
                    } else {
                        items(uiState.files, key = { it.id }) { file ->
                            val isSelected = uiState.selectedIds.contains(file.id)
                            ManagedFileRow(
                                file = file,
                                isSelected = isSelected,
                                inSelectionMode = inSearchSelection,
                                isActivePlayingTrack = file.id == activeAudioId,
                                isAudioPlaying = isAudioPlaying,
                                onClick = {
                                    if (inSearchSelection) {
                                        onToggleSelect(file.id)
                                    } else if (MediaFormats.isAudio(file)) {
                                        val audioQueue = uiState.files.filter { MediaFormats.isAudio(it) }
                                        onPlayAudio(file, audioQueue)
                                    } else {
                                        onPreviewFile(file)
                                    }
                                },
                                onLongClick = { onToggleSelect(file.id) },
                                onPreview = {
                                    if (MediaFormats.isAudio(file)) {
                                        val audioQueue = uiState.files.filter { MediaFormats.isAudio(it) }
                                        onPlayAudio(file, audioQueue)
                                    }
                                    onPreviewFile(file)
                                },
                                onEdit = { onEditFile(file) },
                                onConvert = { onConvertFile(file) },
                                onToggleStar = { onToggleStar(file) },
                                onRename = { pendingRename = file },
                                onMoveSafe = { onMoveSafe(file) },
                                onExportDownloads = { onExportDownloads(file) },
                                onShare = { onShareFile(file) },
                                onOpenExternal = { onOpenExternal(file) },
                                onDelete = { pendingDeleteList = listOf(file) },
                                onCopyTo = { onCopyTo(file) },
                                onMoveTo = { onMoveTo(file) },
                                onFileInfo = { infoTargetFile = file },
                                onEditImage = { onEditImage(file) },
                                onTogglePin = { onTogglePin(file) }
                            )
                        }
                    }
                } else {
                    // Quick Action Chip (centered New Doc on top)
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AssistChip(
                                onClick = onOpenCreateHub,
                                label = { Text("New Doc") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.NoteAdd, null, modifier = Modifier.size(16.dp))
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    leadingIconContentColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("home_new_doc_chip")
                            )
                        }
                    }

                    // Recent Section
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                TextButton(
                                    onClick = onOpenRecentAll,
                                    modifier = Modifier.testTag("see_all_recent_button")
                                ) {
                                    Text(
                                        text = "See all",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (uiState.recentFiles.isEmpty()) {
                                EmptyHintCard(
                                    title = if (uiState.isScanning) "Scanning device storage…" else "No files found yet",
                                    subtitle = if (uiState.hasAllFilesAccess) {
                                        "Files added to Downloads, Documents, or Media appear here automatically via live watchers."
                                    } else {
                                        "Allow All Files Access above to automatically index your device storage."
                                    },
                                    onCreateDoc = onOpenCreateHub,
                                    onOpenConverter = onOpenConverterHub
                                )
                            } else {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(uiState.recentFiles, key = { it.id }) { file ->
                                        RecentFileCard(
                                            file = file,
                                            onClick = {
                                                if (MediaFormats.isAudio(file)) {
                                                    val audioQueue = uiState.files.filter { MediaFormats.isAudio(it) }
                                                    onPlayAudio(file, audioQueue)
                                                } else {
                                                    onPreviewFile(file)
                                                }
                                            },
                                            onPreview = {
                                                if (MediaFormats.isAudio(file)) {
                                                    val audioQueue = uiState.files.filter { MediaFormats.isAudio(it) }
                                                    onPlayAudio(file, audioQueue)
                                                }
                                                onPreviewFile(file)
                                            },
                                            onEdit = { onEditFile(file) },
                                            onConvert = { onConvertFile(file) },
                                            onToggleStar = { onToggleStar(file) },
                                            onRename = { pendingRename = file },
                                            onMoveSafe = { onMoveSafe(file) },
                                            onExportDownloads = { onExportDownloads(file) },
                                            onShare = { onShareFile(file) },
                                            onOpenExternal = { onOpenExternal(file) },
                                            onDelete = { pendingDeleteList = listOf(file) },
                                            onCopyTo = { onCopyTo(file) },
                                            onMoveTo = { onMoveTo(file) },
                                            onFileInfo = { infoTargetFile = file },
                                            onEditImage = { onEditImage(file) },
                                            onTogglePin = { onTogglePin(file) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Categories 2-Column Grid
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Categories",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            val catItems = listOf(
                                Triple(FileCategory.DOWNLOADS, Icons.Rounded.Download, "Downloads"),
                                Triple(FileCategory.IMAGES, Icons.Rounded.Image, "Images"),
                                Triple(FileCategory.VIDEOS, Icons.Rounded.VideoLibrary, "Videos"),
                                Triple(FileCategory.AUDIO, Icons.Rounded.AudioFile, "Audio"),
                                Triple(FileCategory.DOCUMENTS, Icons.Rounded.Description, "Documents"),
                                Triple(FileCategory.ARCHIVES, Icons.Rounded.SwapHoriz, "File Converter")
                            )
                            catItems.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEach { (category, icon, title) ->
                                        val summary = uiState.categorySummaries[category]
                                        val subtitle = if ((summary?.count ?: 0) > 0) {
                                            FileUtils.formatCompactStorage(summary?.totalBytes ?: 0L)
                                        } else {
                                            "0 items"
                                        }
                                        DashboardTileCard(
                                            icon = icon,
                                            title = title,
                                            subtitle = subtitle,
                                            onClick = { onOpenCategory(category) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("category_${category.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Collections 2-Column Grid (Safe folder disguised as normal "Folders")
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Collections",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Box {
                                    IconButton(onClick = { showCollectionsMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Collections options",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showCollectionsMenu,
                                        onDismissRequest = { showCollectionsMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Open Starred") },
                                            onClick = { showCollectionsMenu = false; onOpenStarred() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Open Folders") },
                                            onClick = { showCollectionsMenu = false; onOpenInternalStorage() }
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DashboardTileCard(
                                    icon = Icons.Rounded.StarOutline,
                                    title = "Starred",
                                    subtitle = if (uiState.starredFiles.isNotEmpty()) "${uiState.starredFiles.size} files" else null,
                                    onClick = onOpenStarred,
                                    modifier = Modifier.weight(1f).testTag("collection_starred")
                                )
                                DashboardTileCard(
                                    icon = Icons.Rounded.Folder,
                                    title = "Folders",
                                    subtitle = "Device directories",
                                    onClick = onOpenInternalStorage,
                                    modifier = Modifier.weight(1f).testTag("collection_folders")
                                )
                            }
                        }
                    }

                    // All storage 2-Column Grid (Internal Storage + Converted Files Studio)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "All storage",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            val convertedCount = uiState.categorySummaries[FileCategory.ARCHIVES]?.count ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DashboardTileCard(
                                    icon = Icons.Rounded.PhoneAndroid,
                                    title = "Internal storage",
                                    subtitle = "${FileUtils.formatCompactStorage(uiState.storageStats.freeBytes)} free",
                                    onClick = onOpenInternalStorage,
                                    modifier = Modifier.weight(1f).testTag("storage_internal")
                                )
                                DashboardTileCard(
                                    icon = Icons.Rounded.SwapHoriz,
                                    title = "Files editor",
                                    subtitle = if (convertedCount > 0) "$convertedCount item(s) · Studio" else "Audio, Video & Docs Studio",
                                    onClick = onOpenMediaStudio,
                                    modifier = Modifier.weight(1f).testTag("storage_converted")
                                )
                            }
                            DashboardTileCard(
                                icon = Icons.Rounded.Security,
                                title = "Apps, APKs & System",
                                subtitle = "Installed, hidden apps, APK scanner & root/ext explorer",
                                onClick = onOpenAppInspector,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("storage_apps_inspector")
                            )
                        }
                    }
                }
            }
            }
            }

            // Centered spinning + left-to-right 0-100% loading card while fetching initial library
            if (uiState.isScanning && uiState.files.isEmpty()) {
                val animatedProgress by animateFloatAsState(
                    targetValue = uiState.scanProgress.coerceIn(0f, 1f),
                    animationSpec = tween(durationMillis = 120, easing = LinearEasing),
                    label = "scan_progress_anim"
                )
                val percentInt = (animatedProgress * 100f).toInt().coerceIn(0, 100)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 10.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp)
                        .fillMaxWidth()
                        .testTag("initial_scan_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(34.dp),
                                strokeWidth = 3.5.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Fetching your files",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = uiState.scanStatus,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "$percentInt%",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }
    }

    pendingDeleteList?.let { targets ->
        DeleteConfirmDialog(
            files = targets,
            onConfirm = {
                if (targets.size == 1) onDeleteFile(targets.first()) else onDeleteFiles(targets)
                pendingDeleteList = null
            },
            onDismiss = { pendingDeleteList = null }
        )
    }

    pendingRename?.let { target ->
        RenameFileDialog(
            file = target,
            onConfirm = { newName -> onRenameFile(target, newName) },
            onDismiss = { pendingRename = null }
        )
    }

    infoTargetFile?.let { target ->
        FileInfoDialog(
            file = target,
            onDismiss = { infoTargetFile = null }
        )
    }
}

@Composable
private fun TopSearchPillBar(
    query: String,
    themeMode: AppThemeMode,
    isScanning: Boolean,
    onOpenDrawer: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCycleTheme: () -> Unit,
    onManualRescan: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scanSpin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(54.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.testTag("drawer_menu_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = "Open menu",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search 'invoice'",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            }

            AnimatedVisibility(visible = query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(
                onClick = onCycleTheme,
                modifier = Modifier.testTag("theme_cycle_button")
            ) {
                Icon(
                    imageVector = when (themeMode) {
                        AppThemeMode.DARK -> Icons.Rounded.DarkMode
                        AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                        AppThemeMode.SYSTEM -> Icons.Rounded.AutoFixHigh
                    },
                    contentDescription = "Switch theme (${themeMode.label})",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(
                onClick = onManualRescan,
                modifier = Modifier.testTag("manual_rescan_button")
            ) {
                Icon(
                    imageVector = if (query.isEmpty()) Icons.Rounded.Refresh else Icons.Rounded.Search,
                    contentDescription = "Refresh storage index",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (isScanning) Modifier.rotate(rotation) else Modifier
                )
            }
        }
    }
}

@Composable
private fun RecentFileCard(
    file: ManagedFile,
    onClick: () -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit,
    onConvert: () -> Unit,
    onToggleStar: () -> Unit,
    onRename: () -> Unit,
    onMoveSafe: () -> Unit,
    onExportDownloads: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit,
    onCopyTo: () -> Unit,
    onMoveTo: () -> Unit,
    onFileInfo: () -> Unit,
    onEditImage: () -> Unit,
    onTogglePin: () -> Unit = {}
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .width(154.dp)
            .height(188.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            RecentCardPreview(file = file, modifier = Modifier.fillMaxSize())

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(78.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xD9120D1F))
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x99161124),
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { menuExpanded = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "File options",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                FileOverflowMenu(
                    file = file,
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    onPreview = onPreview,
                    onEdit = onEdit,
                    onConvert = onConvert,
                    onToggleStar = onToggleStar,
                    onRename = onRename,
                    onMoveSafe = onMoveSafe,
                    onExportDownloads = onExportDownloads,
                    onShare = onShare,
                    onOpenExternal = onOpenExternal,
                    onDelete = onDelete,
                    onCopyTo = onCopyTo,
                    onMoveTo = onMoveTo,
                    onFileInfo = onFileInfo,
                    onEditImage = onEditImage,
                    onTogglePin = onTogglePin
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = file.sourceTag.ifBlank { file.parentFolder },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFDCD2F2),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DashboardTileCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.Center) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHintCard(
    title: String,
    subtitle: String,
    onCreateDoc: () -> Unit,
    onOpenConverter: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onCreateDoc,
                    label = { Text("New doc") },
                    leadingIcon = { Icon(Icons.Rounded.NoteAdd, null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = onOpenConverter,
                    label = { Text("Converter") },
                    leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null, modifier = Modifier.size(16.dp)) }
                )
            }
        }
    }
}
