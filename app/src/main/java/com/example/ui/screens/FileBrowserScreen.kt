package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Checkbox
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.AudioPlaylist
import com.example.model.FileCategory
import com.example.model.FileOrigin
import com.example.model.FolderItem
import com.example.model.ManagedFile
import com.example.model.SortOption
import com.example.ui.FilesUiState
import com.example.ui.FilesViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.FileInfoDialog
import com.example.ui.components.FileOverflowMenu
import com.example.ui.components.FolderPickerTransferDialog
import com.example.ui.components.ManagedFileRow
import com.example.ui.components.MediaFormats
import com.example.ui.components.NowPlayingDots4x5
import com.example.ui.components.RecentCardPreview
import com.example.ui.components.RenameFileDialog
import com.example.util.FileUtils

sealed interface BrowserScope {
    data object RecentAll : BrowserScope
    data class Category(val category: FileCategory) : BrowserScope
    data object Starred : BrowserScope
    data object InternalStorage : BrowserScope
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    scope: BrowserScope,
    uiState: FilesUiState,
    currentSortOption: SortOption = uiState.sortOption,
    listDirectories: suspend (String) -> List<FolderItem>,
    onBack: () -> Unit,
    onOpenSecretSafe: () -> Unit = {},
    onSortChange: (SortOption) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: (List<ManagedFile>) -> Unit,
    onClearSelection: () -> Unit,
    onManualRescan: () -> Unit,
    onCreateFolder: (String, String, () -> Unit) -> Unit,
    onPreviewFile: (ManagedFile) -> Unit,
    onPreviewFileWithList: (ManagedFile, List<ManagedFile>) -> Unit = { f, _ -> onPreviewFile(f) },
    onConvertFile: (ManagedFile) -> Unit,
    onBatchImagesToPdf: (List<ManagedFile>) -> Unit,
    onBatchZip: (List<ManagedFile>) -> Unit,
    onToggleStar: (ManagedFile) -> Unit,
    onRenameFile: (ManagedFile, String) -> Unit,
    onMoveSafe: (ManagedFile) -> Unit,
    onMoveSafeFiles: (List<ManagedFile>) -> Unit = { list -> list.forEach(onMoveSafe) },
    onExportDownloads: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit,
    onShareFiles: (List<ManagedFile>) -> Unit = { list -> if (list.isNotEmpty()) onShareFile(list.first()) },
    onOpenExternal: (ManagedFile) -> Unit,
    onDeleteFiles: (List<ManagedFile>) -> Unit,
    activeAudioId: String? = null,
    isAudioPlaying: Boolean = false,
    onPlayAudioWithQueue: (ManagedFile, List<ManagedFile>, String) -> Unit = { file, _, _ -> onPreviewFile(file) },
    onCreatePlaylist: (String, List<String>) -> Unit = { _, _ -> },
    onRenamePlaylist: (String, String) -> Unit = { _, _ -> },
    onDeletePlaylist: (String) -> Unit = {},
    onAddTracksToPlaylist: (String, String, List<String>) -> Unit = { _, _, _ -> },
    onRemoveTrackFromPlaylist: (String, String) -> Unit = { _, _ -> },
    onMoveFilesToFolder: (List<ManagedFile>, String) -> Unit = { _, _ -> },
    onCopyFilesToFolder: (List<ManagedFile>, String) -> Unit = { _, _ -> },
    initialIsGrid: Boolean? = null,
    onGridModeChange: (Boolean) -> Unit = {},
    onEditImage: (ManagedFile) -> Unit = {},
    onTogglePin: (ManagedFile) -> Unit = {},
    initialRelDir: String? = null,
    onConsumeInitialRelDir: () -> Unit = {},
    latestConversionTimestamp: Long = 0L
) {
    val scopeKeyTag = scope.toString()
    var currentRelDir by rememberSaveable(scopeKeyTag) { mutableStateOf("") }
    LaunchedEffect(scope, initialRelDir) {
        if (scope is BrowserScope.InternalStorage && !initialRelDir.isNullOrBlank()) {
            currentRelDir = initialRelDir.trim().trim('/')
            onConsumeInitialRelDir()
        }
    }
    var dirRefreshTick by remember { mutableIntStateOf(0) }
    var showSortMenu by remember { mutableStateOf(false) }
    var pendingDeleteList by remember { mutableStateOf<List<ManagedFile>?>(null) }
    var pendingRename by remember { mutableStateOf<ManagedFile?>(null) }
    var infoTargetFile by remember { mutableStateOf<ManagedFile?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var pendingTransferFolderFiles by remember { mutableStateOf<Pair<List<ManagedFile>, Boolean>?>(null) }
    var pendingBatchPlaylistTracks by remember { mutableStateOf<List<ManagedFile>?>(null) }

    // Inline Search + Grid vs Align + Media/Document Category Chips + Audio Playlists
    var browserQuery by rememberSaveable(scopeKeyTag) { mutableStateOf("") }
    val defaultGrid = scope is BrowserScope.Category && (scope.category == FileCategory.VIDEOS || scope.category == FileCategory.IMAGES)
    var isGridView by remember(scope) { mutableStateOf(initialIsGrid ?: defaultGrid) }
    val isAudioCategoryScreen = scope is BrowserScope.Category && scope.category == FileCategory.AUDIO
    val isVideoCategoryScreen = scope is BrowserScope.Category && scope.category == FileCategory.VIDEOS
    val isImageCategoryScreen = scope is BrowserScope.Category && scope.category == FileCategory.IMAGES
    val isDocumentCategoryScreen = scope is BrowserScope.Category && scope.category == FileCategory.DOCUMENTS
    var selectedDocType by rememberSaveable(scopeKeyTag) { mutableStateOf(DocumentTypeFilter.ALL.label) }
    var selectedFolderCategory by rememberSaveable(scopeKeyTag) { mutableStateOf("All") }
    var lastSeenConversionTs by rememberSaveable(scopeKeyTag) { mutableStateOf(latestConversionTimestamp) }
    LaunchedEffect(latestConversionTimestamp, isDocumentCategoryScreen) {
        if (isDocumentCategoryScreen && latestConversionTimestamp > 0L && latestConversionTimestamp != lastSeenConversionTs) {
            lastSeenConversionTs = latestConversionTimestamp
            selectedDocType = DocumentTypeFilter.ALL.label
            selectedFolderCategory = "All"
            browserQuery = ""
        }
    }
    var audioSectionTab by rememberSaveable(scopeKeyTag) { mutableIntStateOf(0) } // 0 = All Tracks, 1 = Playlists
    var openedPlaylistId by rememberSaveable(scopeKeyTag) { mutableStateOf<String?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var renamePlaylistTarget by remember { mutableStateOf<AudioPlaylist?>(null) }
    var addToPlaylistTargetFile by remember { mutableStateOf<ManagedFile?>(null) }
    var addSongsPickerForPlaylist by remember { mutableStateOf<AudioPlaylist?>(null) }

    fun stepBackOrExit() {
        when {
            showSortMenu -> showSortMenu = false
            uiState.selectedIds.isNotEmpty() -> onClearSelection()
            isAudioCategoryScreen && openedPlaylistId != null -> openedPlaylistId = null
            isAudioCategoryScreen && audioSectionTab == 1 -> audioSectionTab = 0
            (isVideoCategoryScreen || isImageCategoryScreen || isDocumentCategoryScreen || (isAudioCategoryScreen && audioSectionTab == 0)) && selectedFolderCategory != "All" -> selectedFolderCategory = "All"
            isDocumentCategoryScreen && selectedDocType != DocumentTypeFilter.ALL.label -> selectedDocType = DocumentTypeFilter.ALL.label
            browserQuery.isNotEmpty() -> browserQuery = ""
            scope is BrowserScope.InternalStorage && currentRelDir.isNotEmpty() -> {
                currentRelDir = currentRelDir.substringBeforeLast('/', "")
            }
            else -> onBack()
        }
    }

    BackHandler(
        enabled = showSortMenu ||
            uiState.selectedIds.isNotEmpty() ||
            (isAudioCategoryScreen && (openedPlaylistId != null || audioSectionTab == 1)) ||
            ((isVideoCategoryScreen || isImageCategoryScreen || isDocumentCategoryScreen || (isAudioCategoryScreen && audioSectionTab == 0)) && selectedFolderCategory != "All") ||
            (isDocumentCategoryScreen && selectedDocType != DocumentTypeFilter.ALL.label) ||
            browserQuery.isNotEmpty() ||
            (scope is BrowserScope.InternalStorage && currentRelDir.isNotEmpty())
    ) {
        stepBackOrExit()
    }

    val baseFiles = remember(
        scope,
        uiState.files,
        uiState.recentAllFiles,
        uiState.categoryFiles,
        uiState.starredFiles,
        uiState.scopeSorts,
        currentRelDir,
        currentSortOption,
        uiState.randomSeed
    ) {
        when (scope) {
            BrowserScope.RecentAll -> {
                val preSorted = uiState.recentAllFiles
                if (preSorted.isNotEmpty() || uiState.files.isEmpty()) preSorted else uiState.files
            }
            is BrowserScope.Category -> {
                val preSorted = uiState.categoryFiles[scope.category]
                val snapshotSort = uiState.sortForScope(scope.category.name)
                if (preSorted != null && snapshotSort == currentSortOption) {
                    preSorted
                } else {
                    val raw = if (scope.category == FileCategory.DOWNLOADS) {
                        uiState.files.filter { it.isInDownloads || it.category == FileCategory.DOWNLOADS }
                    } else {
                        uiState.files.filter { it.category == scope.category }
                    }
                    FilesViewModel.sortFiles(raw, currentSortOption, uiState.randomSeed)
                }
            }
            BrowserScope.Starred -> {
                val snapshotSort = uiState.sortForScope("STARRED")
                if (snapshotSort == currentSortOption) uiState.starredFiles
                else FilesViewModel.sortFiles(uiState.starredFiles, currentSortOption, uiState.randomSeed)
            }
            BrowserScope.InternalStorage -> {
                val raw = uiState.files.filter { file ->
                    if (file.origin == FileOrigin.SAFE_FOLDER) return@filter false
                    val parent = file.relativePath.substringBeforeLast('/', "")
                    parent == currentRelDir
                }
                FilesViewModel.sortFiles(raw, currentSortOption, uiState.randomSeed)
            }
        }
    }

    val docTypeCounts = remember(baseFiles, isDocumentCategoryScreen) {
        if (!isDocumentCategoryScreen) {
            emptyMap()
        } else {
            val counts = HashMap<String, Int>(DocumentTypeFilter.entries.size)
            counts[DocumentTypeFilter.ALL.label] = baseFiles.size
            for (file in baseFiles) {
                val type = DocumentTypeFilter.classify(file.extension)
                if (type != DocumentTypeFilter.ALL) {
                    counts[type.label] = (counts[type.label] ?: 0) + 1
                }
            }
            counts
        }
    }

    val docTypeFilteredFiles = remember(baseFiles, isDocumentCategoryScreen, selectedDocType) {
        if (!isDocumentCategoryScreen || selectedDocType == DocumentTypeFilter.ALL.label) {
            baseFiles
        } else {
            val filter = DocumentTypeFilter.fromLabel(selectedDocType)
            baseFiles.filter { filter.matches(it.extension) }
        }
    }

    val mediaFolderCategories = remember(
        baseFiles,
        docTypeFilteredFiles,
        isVideoCategoryScreen,
        isImageCategoryScreen,
        isAudioCategoryScreen,
        isDocumentCategoryScreen
    ) {
        when {
            isDocumentCategoryScreen -> buildFolderChipsPermanentAllSortedByRecent(docTypeFilteredFiles)
            isVideoCategoryScreen || isImageCategoryScreen || isAudioCategoryScreen -> buildFolderChipsPermanentAllSortedByRecent(baseFiles)
            else -> emptyList()
        }
    }

    val showFolderFilterChips = (isVideoCategoryScreen || isImageCategoryScreen || isDocumentCategoryScreen || (isAudioCategoryScreen && audioSectionTab == 0)) &&
        mediaFolderCategories.isNotEmpty()

    val displayedFiles = remember(
        docTypeFilteredFiles,
        browserQuery,
        selectedFolderCategory,
        isVideoCategoryScreen,
        isImageCategoryScreen,
        isAudioCategoryScreen,
        isDocumentCategoryScreen,
        audioSectionTab
    ) {
        val applyFolderFilter = (isVideoCategoryScreen || isImageCategoryScreen || isDocumentCategoryScreen || (isAudioCategoryScreen && audioSectionTab == 0)) &&
            selectedFolderCategory != "All"
        val byFolderCategory = if (!applyFolderFilter) {
            docTypeFilteredFiles
        } else {
            docTypeFilteredFiles.filter { file ->
                val folderName = file.parentFolder.trim().ifBlank { "Internal" }
                folderName.equals(selectedFolderCategory, ignoreCase = true)
            }
        }
        val q = browserQuery.trim()
        val result = if (q.isEmpty()) byFolderCategory else {
            byFolderCategory.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.parentFolder.contains(q, ignoreCase = true) ||
                    it.extension.contains(q, ignoreCase = true)
            }
        }
        result.distinctBy { it.id }
    }

    val displayedTotalBytes = remember(displayedFiles, isDocumentCategoryScreen) {
        if (isDocumentCategoryScreen) displayedFiles.sumOf { it.sizeBytes } else 0L
    }

    var diskDirectories by remember(scope, currentRelDir) { mutableStateOf<List<FolderItem>>(emptyList()) }
    LaunchedEffect(scope, currentRelDir, dirRefreshTick, uiState.hasAllFilesAccess, uiState.lastScanTime) {
        diskDirectories = if (scope is BrowserScope.InternalStorage) {
            listDirectories(currentRelDir)
        } else {
            emptyList()
        }
    }

    val subDirectories = remember(scope, currentRelDir, diskDirectories, uiState.files, browserQuery) {
        if (scope !is BrowserScope.InternalStorage) {
            emptyList()
        } else {
            val prefix = if (currentRelDir.isEmpty()) "" else "$currentRelDir/"
            val virtualCounts = LinkedHashMap<String, Int>()
            uiState.files.forEach { file ->
                if (file.origin == FileOrigin.SAFE_FOLDER) return@forEach
                val rel = file.relativePath.trimStart('/')
                if (prefix.isEmpty() || rel.startsWith(prefix)) {
                    val remainder = if (prefix.isEmpty()) rel else rel.removePrefix(prefix)
                    val slashIdx = remainder.indexOf('/')
                    if (slashIdx > 0) {
                        val subName = remainder.substring(0, slashIdx)
                        virtualCounts[subName] = (virtualCounts[subName] ?: 0) + 1
                    }
                }
            }
            val merged = LinkedHashMap<String, FolderItem>()
            diskDirectories.forEach { folder ->
                merged[folder.name.lowercase()] = folder
            }
            virtualCounts.forEach { (name, count) ->
                val key = name.lowercase()
                if (!merged.containsKey(key)) {
                    val relPath = if (currentRelDir.isEmpty()) name else "$currentRelDir/$name"
                    merged[key] = FolderItem(
                        name = name,
                        relativePath = relPath,
                        absolutePath = "virtual://$relPath",
                        childCount = count
                    )
                }
            }
            val q = browserQuery.trim().lowercase()
            merged.values
                .filter { q.isEmpty() || it.name.lowercase().contains(q) }
                .sortedBy { it.name.lowercase() }
        }
    }

    val title = when (scope) {
        BrowserScope.RecentAll -> "Recent files"
        is BrowserScope.Category -> scope.category.label
        BrowserScope.Starred -> "Starred"
        BrowserScope.InternalStorage -> if (currentRelDir.isEmpty()) "Folders" else currentRelDir.substringAfterLast('/')
    }

    val selectedFiles = remember(displayedFiles, uiState.selectedIds) {
        if (uiState.selectedIds.isEmpty()) emptyList()
        else displayedFiles.filter { uiState.selectedIds.contains(it.id) }
    }
    val inSelectionMode = selectedFiles.isNotEmpty()
    val audioMap = remember(baseFiles, isAudioCategoryScreen) {
        if (isAudioCategoryScreen) baseFiles.associateBy { it.id } else emptyMap()
    }
    val gridColumns = if (isVideoCategoryScreen || isImageCategoryScreen) 3 else 2
    val chunkedGridRows = remember(displayedFiles, isGridView, gridColumns) {
        if (isGridView) displayedFiles.chunked(gridColumns) else emptyList()
    }
    val currentAudioQueue = remember(displayedFiles, isAudioCategoryScreen) {
        if (isAudioCategoryScreen) displayedFiles else displayedFiles.filter { MediaFormats.isAudio(it) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (inSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Rounded.Close, "Clear selection")
                        }
                    },
                    title = {
                        Text(
                            text = "${selectedFiles.size} selected",
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    actions = {
                        var batchMoreExpanded by remember { mutableStateOf(false) }
                        val selectedAudio = remember(selectedFiles) {
                            selectedFiles.filter { MediaFormats.isAudio(it) }
                        }
                        IconButton(
                            onClick = { onSelectAll(displayedFiles) },
                            modifier = Modifier.testTag("batch_select_all_button")
                        ) {
                            Icon(Icons.Rounded.SelectAll, "Select all")
                        }
                        IconButton(
                            onClick = { onShareFiles(selectedFiles.toList()) },
                            modifier = Modifier.testTag("batch_share_button")
                        ) {
                            Icon(Icons.Rounded.Share, "Share selected files")
                        }
                        IconButton(
                            onClick = { pendingDeleteList = selectedFiles },
                            modifier = Modifier.testTag("batch_delete_button")
                        ) {
                            Icon(Icons.Rounded.Delete, "Move selected to Trash", tint = MaterialTheme.colorScheme.error)
                        }
                        IconButton(
                            onClick = { batchMoreExpanded = true },
                            modifier = Modifier.testTag("batch_more_button")
                        ) {
                            Icon(Icons.Rounded.MoreVert, "More actions")
                            DropdownMenu(
                                expanded = batchMoreExpanded,
                                onDismissRequest = { batchMoreExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Move to Safe Folder") },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = {
                                        batchMoreExpanded = false
                                        onMoveSafeFiles(selectedFiles.toList())
                                    },
                                    modifier = Modifier.testTag("batch_move_safe_item")
                                )
                                DropdownMenuItem(
                                    text = { Text("Copy to folder…") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                    onClick = {
                                        batchMoreExpanded = false
                                        pendingTransferFolderFiles = selectedFiles to true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to folder…") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                                    onClick = {
                                        batchMoreExpanded = false
                                        pendingTransferFolderFiles = selectedFiles to false
                                    }
                                )
                                if (selectedAudio.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Add to playlist…") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                                        onClick = {
                                            batchMoreExpanded = false
                                            pendingBatchPlaylistTracks = selectedAudio
                                        }
                                    )
                                }
                                if (selectedFiles.size == 1) {
                                    DropdownMenuItem(
                                        text = { Text("Convert format…") },
                                        leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null) },
                                        onClick = {
                                            batchMoreExpanded = false
                                            val target = selectedFiles.first()
                                            onClearSelection()
                                            onConvertFile(target)
                                        }
                                    )
                                } else if (selectedFiles.all { it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }) {
                                    DropdownMenuItem(
                                        text = { Text("Combine images to PDF") },
                                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) },
                                        onClick = {
                                            batchMoreExpanded = false
                                            val imgs = selectedFiles.toList()
                                            onClearSelection()
                                            onBatchImagesToPdf(imgs)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Compress to ZIP") },
                                    leadingIcon = { Icon(Icons.Rounded.FolderZip, null) },
                                    onClick = {
                                        batchMoreExpanded = false
                                        val items = selectedFiles.toList()
                                        onClearSelection()
                                        onBatchZip(items)
                                    }
                                )
                            }
                        }
                    }
                )
            } else {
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
                            Text(title, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = if (isDocumentCategoryScreen) {
                                    "${displayedFiles.size} doc(s) · ${FileUtils.formatFileSize(displayedTotalBytes)}"
                                } else {
                                    "${displayedFiles.size} file(s)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val next = !isGridView
                                isGridView = next
                                onGridModeChange(next)
                            },
                            modifier = Modifier.testTag("browser_layout_toggle")
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                                contentDescription = if (isGridView) "Switch to Align (List) view" else "Switch to Grid view"
                            )
                        }
                        if (scope is BrowserScope.InternalStorage) {
                            IconButton(onClick = { showNewFolderDialog = true }) {
                                Icon(Icons.Rounded.CreateNewFolder, "New folder")
                            }
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                opt.label,
                                                fontWeight = if (opt == currentSortOption) FontWeight.Bold else FontWeight.Normal,
                                                color = if (opt == currentSortOption) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            showSortMenu = false
                                            onSortChange(opt)
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = onManualRescan) {
                            Icon(Icons.Rounded.Refresh, "Refresh index")
                        }
                        // Discreet hidden dot colored identically to the page background inside Folders (InternalStorage)
                        if (scope is BrowserScope.InternalStorage) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clickable(onClick = onOpenSecretSafe)
                                    .testTag("hidden_safe_dot"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.background)
                                )
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Pinned Audio All Tracks vs Playlists tabs (remains stationary while tracks scroll underneath)
            if (isAudioCategoryScreen) {
                SecondaryTabRow(selectedTabIndex = audioSectionTab) {
                    Tab(
                        selected = audioSectionTab == 0,
                        onClick = {
                            audioSectionTab = 0
                            openedPlaylistId = null
                        },
                        text = { Text("All Tracks (${baseFiles.size})") },
                        icon = { Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(18.dp)) }
                    )
                    Tab(
                        selected = audioSectionTab == 1,
                        onClick = { audioSectionTab = 1 },
                        text = { Text("Playlists (${uiState.playlists.size})") },
                        icon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, modifier = Modifier.size(18.dp)) }
                    )
                }
            }

            // Pinned Search bar inside browser (stays intact on scroll)
            if (!isAudioCategoryScreen || audioSectionTab == 0) {
                OutlinedTextField(
                    value = browserQuery,
                    onValueChange = { browserQuery = it },
                    placeholder = {
                        Text(
                            when {
                                isDocumentCategoryScreen -> "Search documents by name, type, or folder…"
                                isVideoCategoryScreen -> "Search videos by name or folder…"
                                isImageCategoryScreen -> "Search images by name or folder…"
                                else -> "Search in $title…"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (browserQuery.isNotEmpty()) {
                            IconButton(onClick = { browserQuery = "" }) {
                                Icon(Icons.Rounded.Close, "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("browser_search_input")
                )
            }

            // Pinned Document type pills (All, PDF, Word, Excel, Slides, Text, LaTeX) with live counts
            if (isDocumentCategoryScreen) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("documents_type_filter_row")
                ) {
                    items(DocumentTypeFilter.entries, key = { it.label }) { docType ->
                        val count = docTypeCounts[docType.label] ?: 0
                        val selected = selectedDocType == docType.label
                        DocumentTypePill(
                            type = docType,
                            count = count,
                            selected = selected,
                            onClick = {
                                selectedDocType = docType.label
                                selectedFolderCategory = "All"
                            }
                        )
                    }
                }
            }

            // Pinned Auto-detected top folders / category filter chips for Videos, Images, Audio, and Documents (All first, rest by lastModified)
            if (showFolderFilterChips) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("folder_filter_row")
                ) {
                    items(mediaFolderCategories, key = { it }) { cat ->
                        FilterChip(
                            selected = selectedFolderCategory == cat,
                            onClick = { selectedFolderCategory = cat },
                            label = { Text(cat, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = if (isDocumentCategoryScreen && cat != "All") {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null
                        )
                    }
                }
            }

            // Pinned Folders breadcrumb row
            if (scope is BrowserScope.InternalStorage) {
                val parts = if (currentRelDir.isBlank()) emptyList() else currentRelDir.split("/")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        AssistChip(
                            onClick = { currentRelDir = "" },
                            label = { Text("Folders") }
                        )
                    }
                    parts.forEachIndexed { idx, segment ->
                        item {
                            val targetPath = parts.take(idx + 1).joinToString("/")
                            AssistChip(
                                onClick = { currentRelDir = targetPath },
                                label = { Text(segment) }
                            )
                        }
                    }
                }
            }

            val listState = rememberLazyListState()
            var savedAllScrollIndex by rememberSaveable(scopeKeyTag) { mutableIntStateOf(0) }
            var savedAllScrollOffset by rememberSaveable(scopeKeyTag) { mutableIntStateOf(0) }
            var prevFolderChip by rememberSaveable(scopeKeyTag) { mutableStateOf("All") }
            var prevSortKey by rememberSaveable(scopeKeyTag) { mutableStateOf(currentSortOption.name) }
            var prevDocTypeKey by rememberSaveable(scopeKeyTag) { mutableStateOf(selectedDocType) }

            LaunchedEffect(currentSortOption) {
                if (prevSortKey != currentSortOption.name) {
                    prevSortKey = currentSortOption.name
                    savedAllScrollIndex = 0
                    savedAllScrollOffset = 0
                    runCatching { listState.scrollToItem(0, 0) }
                }
            }

            LaunchedEffect(selectedDocType) {
                if (prevDocTypeKey != selectedDocType) {
                    prevDocTypeKey = selectedDocType
                    savedAllScrollIndex = 0
                    savedAllScrollOffset = 0
                    runCatching { listState.scrollToItem(0, 0) }
                }
            }

            LaunchedEffect(selectedFolderCategory) {
                if (prevFolderChip != selectedFolderCategory) {
                    if (prevFolderChip == "All") {
                        savedAllScrollIndex = listState.firstVisibleItemIndex
                        savedAllScrollOffset = listState.firstVisibleItemScrollOffset
                    }
                    prevFolderChip = selectedFolderCategory
                    if (selectedFolderCategory == "All") {
                        val maxIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                        runCatching {
                            listState.scrollToItem(
                                savedAllScrollIndex.coerceIn(0, maxIdx),
                                savedAllScrollOffset.coerceAtLeast(0)
                            )
                        }
                    } else {
                        runCatching { listState.scrollToItem(0, 0) }
                    }
                }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isScanning,
                onRefresh = onManualRescan,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = if (activeAudioId != null) 104.dp else 20.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {

            if (subDirectories.isNotEmpty()) {
                items(
                    items = subDirectories,
                    key = { "dir_${it.absolutePath}" },
                    contentType = { "folder_row" }
                ) { folder ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { currentRelDir = folder.relativePath },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(folder.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${folder.childCount} item(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (isAudioCategoryScreen && audioSectionTab == 1) {
                val openedPlaylist = uiState.playlists.firstOrNull { it.id == openedPlaylistId }
                if (openedPlaylist == null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Your Audio Playlists",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Button(
                                onClick = { showCreatePlaylistDialog = true },
                                modifier = Modifier.testTag("create_playlist_button")
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("New Playlist")
                            }
                        }
                    }
                    if (uiState.playlists.isEmpty()) {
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
                                    Icon(Icons.Rounded.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                    Text("No playlists yet", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Create a playlist to keep groups of songs separate. Playing inside a playlist only plays tracks in that playlist.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(uiState.playlists, key = { "pl_${it.id}" }, contentType = { "playlist_row" }) { playlist ->
                            val resolvedTracks = remember(playlist.trackIds, audioMap) {
                                playlist.trackIds.mapNotNull { audioMap[it] }
                            }
                            var plMenuExpanded by remember { mutableStateOf(false) }
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { openedPlaylistId = playlist.id },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        modifier = Modifier.size(46.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(playlist.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "${resolvedTracks.size} track(s)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (resolvedTracks.isNotEmpty()) {
                                        IconButton(onClick = {
                                            onPlayAudioWithQueue(resolvedTracks.first(), resolvedTracks, playlist.name)
                                        }) {
                                            Icon(Icons.Rounded.PlayArrow, "Play playlist", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Box {
                                        IconButton(onClick = { plMenuExpanded = true }) {
                                            Icon(Icons.Rounded.MoreVert, "Playlist actions")
                                        }
                                        DropdownMenu(expanded = plMenuExpanded, onDismissRequest = { plMenuExpanded = false }) {
                                            DropdownMenuItem(
                                                text = { Text("Add songs…") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                                                onClick = { plMenuExpanded = false; addSongsPickerForPlaylist = playlist }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Rename") },
                                                leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                                onClick = { plMenuExpanded = false; renamePlaylistTarget = playlist }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                                onClick = { plMenuExpanded = false; onDeletePlaylist(playlist.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val playlistTracks = openedPlaylist.trackIds.mapNotNull { audioMap[it] }
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(onClick = { openedPlaylistId = null }) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to playlists")
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(openedPlaylist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${playlistTracks.size} track(s) · Scoped queue",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AssistChip(
                                    onClick = { addSongsPickerForPlaylist = openedPlaylist },
                                    label = { Text("Add") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp)) }
                                )
                                if (playlistTracks.isNotEmpty()) {
                                    Button(onClick = {
                                        onPlayAudioWithQueue(playlistTracks.first(), playlistTracks, openedPlaylist.name)
                                    }) {
                                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play")
                                    }
                                }
                            }
                        }
                    }
                    if (playlistTracks.isEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier.padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Playlist is empty", style = MaterialTheme.typography.titleSmall)
                                    Button(onClick = { addSongsPickerForPlaylist = openedPlaylist }) {
                                        Text("Add Audio Tracks")
                                    }
                                }
                            }
                        }
                    } else {
                        items(playlistTracks, key = { "pltrack_${openedPlaylist.id}_${it.id}" }, contentType = { "playlist_track" }) { track ->
                            val isActiveTrack = track.id == activeAudioId
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ManagedFileRow(
                                    file = track,
                                    isSelected = false,
                                    inSelectionMode = false,
                                    isActivePlayingTrack = isActiveTrack,
                                    isAudioPlaying = isAudioPlaying,
                                    onClick = {
                                        onPlayAudioWithQueue(track, playlistTracks, openedPlaylist.name)
                                    },
                                    onLongClick = { onToggleSelect(track.id) },
                                    onPreview = {
                                        onPlayAudioWithQueue(track, playlistTracks, openedPlaylist.name)
                                        onPreviewFileWithList(track, playlistTracks)
                                    },
                                    onConvert = { onConvertFile(track) },
                                    onToggleStar = { onToggleStar(track) },
                                    onRename = { pendingRename = track },
                                    onMoveSafe = { onMoveSafe(track) },
                                    onExportDownloads = { onExportDownloads(track) },
                                    onShare = { onShareFile(track) },
                                    onOpenExternal = { onOpenExternal(track) },
                                    onDelete = { pendingDeleteList = listOf(track) },
                                    onAddToPlaylist = { addToPlaylistTargetFile = track },
                                    onCopyTo = { pendingTransferFolderFiles = listOf(track) to true },
                                    onMoveTo = { pendingTransferFolderFiles = listOf(track) to false },
                                    onFileInfo = { infoTargetFile = track },
                                    onTogglePin = { onTogglePin(track) },
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onRemoveTrackFromPlaylist(openedPlaylist.id, track.id) }
                                ) {
                                    Icon(Icons.Rounded.RemoveCircleOutline, "Remove from playlist", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            } else if (displayedFiles.isEmpty() && subDirectories.isEmpty()) {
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
                            Text("Nothing here yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (browserQuery.isNotBlank()) "No items match \"$browserQuery\"."
                                else "Files added to this folder or category are detected automatically.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (isGridView) {
                items(
                    items = chunkedGridRows,
                    key = { row -> if (row.size == 1) row[0].id else row.joinToString("\u0000") { it.id } },
                    contentType = { "grid_row" }
                ) { rowFiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (gridColumns == 4) 6.dp else 10.dp)
                    ) {
                        rowFiles.forEach { file ->
                            val selected = uiState.selectedIds.contains(file.id)
                            val isActiveTrack = file.id == activeAudioId
                            BrowserGridFileCard(
                                file = file,
                                isSelected = selected,
                                inSelectionMode = inSelectionMode,
                                compactFourCol = (gridColumns == 4),
                                hideFilenameShowSizeOnly = isVideoCategoryScreen || isImageCategoryScreen,
                                isActivePlayingTrack = isActiveTrack,
                                isAudioPlaying = isAudioPlaying,
                                onClick = {
                                    if (inSelectionMode) {
                                        onToggleSelect(file.id)
                                    } else if (isAudioCategoryScreen || MediaFormats.isAudio(file)) {
                                        onPlayAudioWithQueue(file, currentAudioQueue, if (selectedFolderCategory != "All") selectedFolderCategory else "All Tracks")
                                    } else {
                                        onPreviewFileWithList(file, displayedFiles)
                                    }
                                },
                                onPreview = {
                                    if (isAudioCategoryScreen || MediaFormats.isAudio(file)) {
                                        onPlayAudioWithQueue(file, currentAudioQueue, if (selectedFolderCategory != "All") selectedFolderCategory else "All Tracks")
                                    }
                                    onPreviewFileWithList(file, displayedFiles)
                                },
                                onLongClick = { onToggleSelect(file.id) },
                                onConvert = { onConvertFile(file) },
                                onToggleStar = { onToggleStar(file) },
                                onRename = { pendingRename = file },
                                onMoveSafe = { onMoveSafe(file) },
                                onExportDownloads = { onExportDownloads(file) },
                                onShare = { onShareFile(file) },
                                onOpenExternal = { onOpenExternal(file) },
                                onDelete = { pendingDeleteList = listOf(file) },
                                onAddToPlaylist = if (MediaFormats.isAudio(file)) { { addToPlaylistTargetFile = file } } else null,
                                onCopyTo = { pendingTransferFolderFiles = listOf(file) to true },
                                onMoveTo = { pendingTransferFolderFiles = listOf(file) to false },
                                onFileInfo = { infoTargetFile = file },
                                onEditImage = { onEditImage(file) },
                                onTogglePin = { onTogglePin(file) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(gridColumns - rowFiles.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                items(
                    items = displayedFiles,
                    key = { it.id },
                    contentType = { "file_row" }
                ) { file ->
                    val selected = uiState.selectedIds.contains(file.id)
                    val isActiveTrack = file.id == activeAudioId
                    ManagedFileRow(
                        file = file,
                        isSelected = selected,
                        inSelectionMode = inSelectionMode,
                        isActivePlayingTrack = isActiveTrack,
                        isAudioPlaying = isAudioPlaying,
                        onClick = {
                            if (inSelectionMode) {
                                onToggleSelect(file.id)
                            } else if (isAudioCategoryScreen || MediaFormats.isAudio(file)) {
                                onPlayAudioWithQueue(file, currentAudioQueue, if (selectedFolderCategory != "All") selectedFolderCategory else "All Tracks")
                            } else {
                                onPreviewFileWithList(file, displayedFiles)
                            }
                        },
                        onLongClick = { onToggleSelect(file.id) },
                        onPreview = {
                            if (isAudioCategoryScreen || MediaFormats.isAudio(file)) {
                                onPlayAudioWithQueue(file, currentAudioQueue, if (selectedFolderCategory != "All") selectedFolderCategory else "All Tracks")
                            }
                            onPreviewFileWithList(file, displayedFiles)
                        },
                        onConvert = { onConvertFile(file) },
                        onToggleStar = { onToggleStar(file) },
                        onRename = { pendingRename = file },
                        onMoveSafe = { onMoveSafe(file) },
                        onExportDownloads = { onExportDownloads(file) },
                        onShare = { onShareFile(file) },
                        onOpenExternal = { onOpenExternal(file) },
                        onDelete = { pendingDeleteList = listOf(file) },
                        onAddToPlaylist = if (MediaFormats.isAudio(file)) { { addToPlaylistTargetFile = file } } else null,
                        onCopyTo = { pendingTransferFolderFiles = listOf(file) to true },
                        onMoveTo = { pendingTransferFolderFiles = listOf(file) to false },
                        onFileInfo = { infoTargetFile = file },
                        onEditImage = { onEditImage(file) },
                        onTogglePin = { onTogglePin(file) }
                    )
                }
            }
            }
            FastScrollEdgeBar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(
                        top = 8.dp,
                        bottom = if (activeAudioId != null) 104.dp else 16.dp
                    )
            )
            }
        }
    }

    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("New Audio Playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Playlist name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePlaylist(name, emptyList())
                        showCreatePlaylistDialog = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancel") }
            }
        )
    }

    renamePlaylistTarget?.let { targetPl ->
        var newName by remember(targetPl.id) { mutableStateOf(targetPl.name) }
        AlertDialog(
            onDismissRequest = { renamePlaylistTarget = null },
            title = { Text("Rename Playlist") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("Playlist name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenamePlaylist(targetPl.id, newName)
                        renamePlaylistTarget = null
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamePlaylistTarget = null }) { Text("Cancel") }
            }
        )
    }

    addToPlaylistTargetFile?.let { audioFile ->
        var quickNewName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addToPlaylistTargetFile = null },
            title = { Text("Add to Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(audioFile.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    uiState.playlists.forEach { pl ->
                        Surface(
                            onClick = {
                                onAddTracksToPlaylist(pl.id, pl.name, listOf(audioFile.id))
                                addToPlaylistTargetFile = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pl.name, style = MaterialTheme.typography.titleSmall)
                                Text("${pl.trackIds.size} tracks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = quickNewName,
                        onValueChange = { quickNewName = it },
                        singleLine = true,
                        label = { Text("Or create new playlist…") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePlaylist(quickNewName, listOf(audioFile.id))
                        addToPlaylistTargetFile = null
                    },
                    enabled = quickNewName.isNotBlank()
                ) { Text("Create & Add") }
            },
            dismissButton = {
                TextButton(onClick = { addToPlaylistTargetFile = null }) { Text("Close") }
            }
        )
    }

    addSongsPickerForPlaylist?.let { targetPl ->
        val allAudio = remember(uiState.files) { uiState.files.filter { MediaFormats.isAudio(it) } }
        var checkedIds by remember(targetPl.id) { mutableStateOf(targetPl.trackIds.toSet()) }
        AlertDialog(
            onDismissRequest = { addSongsPickerForPlaylist = null },
            title = { Text("Add Songs to ${targetPl.name}") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(allAudio, key = { "pick_${it.id}" }) { track ->
                        val isChecked = checkedIds.contains(track.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    checkedIds = if (isChecked) checkedIds - track.id else checkedIds + track.id
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = isChecked, onCheckedChange = {
                                checkedIds = if (isChecked) checkedIds - track.id else checkedIds + track.id
                            })
                            Spacer(Modifier.width(6.dp))
                            Text(track.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val toAdd = checkedIds.filterNot { targetPl.trackIds.contains(it) }
                    if (toAdd.isNotEmpty()) {
                        onAddTracksToPlaylist(targetPl.id, targetPl.name, toAdd)
                    }
                    addSongsPickerForPlaylist = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { addSongsPickerForPlaylist = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteList?.let { targets ->
        DeleteConfirmDialog(
            files = targets,
            onConfirm = {
                onDeleteFiles(targets)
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

    if (showNewFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    singleLine = true,
                    label = { Text("Folder name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateFolder(currentRelDir, folderName) { dirRefreshTick++ }
                        showNewFolderDialog = false
                    },
                    enabled = folderName.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }
    infoTargetFile?.let { target ->
        FileInfoDialog(
            file = target,
            onDismiss = { infoTargetFile = null }
        )
    }

    pendingTransferFolderFiles?.let { (filesToTransfer, isCopy) ->
        val defaultDir = remember(scope, currentRelDir) {
            when {
                scope is BrowserScope.InternalStorage -> currentRelDir
                scope is BrowserScope.Category && scope.category == FileCategory.AUDIO -> "Music"
                else -> ""
            }
        }
        FolderPickerTransferDialog(
            files = filesToTransfer,
            isCopy = isCopy,
            defaultRelDir = defaultDir,
            listDirectories = listDirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { destRelDir ->
                if (isCopy) onCopyFilesToFolder(filesToTransfer, destRelDir)
                else onMoveFilesToFolder(filesToTransfer, destRelDir)
                pendingTransferFolderFiles = null
            },
            onDismiss = { pendingTransferFolderFiles = null }
        )
    }

    pendingBatchPlaylistTracks?.let { tracks ->
        var newPlName by remember { mutableStateOf("") }
        val trackIds = remember(tracks) { tracks.map { it.id } }
        AlertDialog(
            onDismissRequest = { pendingBatchPlaylistTracks = null },
            title = { Text("Add ${tracks.size} song(s) to Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.playlists.isEmpty()) {
                        Text(
                            "No playlists yet. Create one below to add the selected tracks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.height(180.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(uiState.playlists, key = { it.id }) { pl ->
                                Surface(
                                    onClick = {
                                        onAddTracksToPlaylist(pl.id, pl.name, trackIds)
                                        onClearSelection()
                                        pendingBatchPlaylistTracks = null
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(pl.name, style = MaterialTheme.typography.titleSmall)
                                        Text("${pl.trackIds.size} tracks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = newPlName,
                        onValueChange = { newPlName = it },
                        singleLine = true,
                        label = { Text("Or create new playlist…") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newPlName.isNotBlank(),
                    onClick = {
                        onCreatePlaylist(newPlName, trackIds)
                        onClearSelection()
                        pendingBatchPlaylistTracks = null
                    }
                ) { Text("Create & Add") }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchPlaylistTracks = null }) { Text("Close") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowserGridFileCard(
    file: ManagedFile,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    compactFourCol: Boolean = false,
    hideFilenameShowSizeOnly: Boolean = false,
    isActivePlayingTrack: Boolean = false,
    isAudioPlaying: Boolean = false,
    onClick: () -> Unit,
    onPreview: () -> Unit = onClick,
    onLongClick: () -> Unit,
    onConvert: () -> Unit,
    onToggleStar: () -> Unit,
    onRename: () -> Unit,
    onMoveSafe: () -> Unit,
    onExportDownloads: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    onCopyTo: (() -> Unit)? = null,
    onMoveTo: (() -> Unit)? = null,
    onFileInfo: (() -> Unit)? = null,
    onEditImage: (() -> Unit)? = null,
    onTogglePin: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .height(if (compactFourCol) 114.dp else 176.dp)
            .clip(RoundedCornerShape(if (compactFourCol) 12.dp else 18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(if (compactFourCol) 12.dp else 18.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = if (isSelected) 6.dp else 2.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            RecentCardPreview(
                file = file,
                compactThumb = compactFourCol,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compactFourCol) 44.dp else 72.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC120D1F))
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(if (compactFourCol) 4.dp else 8.dp)
            ) {
                if (isSelected || inSelectionMode) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0x99161124),
                        modifier = Modifier.size(if (compactFourCol) 22.dp else 28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    "Selected",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(if (compactFourCol) 16.dp else 20.dp)
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = Color(0x99161124),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(if (compactFourCol) 24.dp else 32.dp)
                            .clip(CircleShape)
                            .clickable { menuExpanded = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                "Options",
                                tint = Color.White,
                                modifier = Modifier.size(if (compactFourCol) 14.dp else 18.dp)
                            )
                        }
                    }
                    FileOverflowMenu(
                        file = file,
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onPreview = onPreview,
                        onConvert = onConvert,
                        onToggleStar = onToggleStar,
                        onRename = onRename,
                        onMoveSafe = onMoveSafe,
                        onExportDownloads = onExportDownloads,
                        onShare = onShare,
                        onOpenExternal = onOpenExternal,
                        onDelete = onDelete,
                        onAddToPlaylist = onAddToPlaylist,
                        onCopyTo = onCopyTo,
                        onMoveTo = onMoveTo,
                        onFileInfo = onFileInfo,
                        onEditImage = onEditImage,
                        onTogglePin = onTogglePin
                    )
                }
            }

            if (isActivePlayingTrack) {
                NowPlayingDots4x5(
                    isPlaying = isAudioPlaying,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(if (compactFourCol) 6.dp else 10.dp)
                )
            } else if (file.isPinned) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(if (compactFourCol) 4.dp else 8.dp)
                        .size(if (compactFourCol) 18.dp else 22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(if (compactFourCol) 11.dp else 13.dp)
                        )
                    }
                }
            }

            val sizeLabel = remember(file.sizeBytes) { FileUtils.formatFileSize(file.sizeBytes) }
            val metaLabel = remember(sizeLabel, file.parentFolder, compactFourCol) {
                if (compactFourCol) "" else "$sizeLabel · ${file.parentFolder}"
            }
            if (file.isStarred) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xAA120D1F),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(if (compactFourCol) 4.dp else 8.dp)
                        .size(if (compactFourCol) 18.dp else 22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Rounded.Favorite,
                            contentDescription = "Favorited",
                            tint = Color(0xFFFF4F8B),
                            modifier = Modifier.size(if (compactFourCol) 11.dp else 13.dp)
                        )
                    }
                }
            }

            if (hideFilenameShowSizeOnly) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xAA120D1F),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = sizeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(if (compactFourCol) 5.dp else 10.dp)
                        .padding(end = if (file.isStarred) (if (compactFourCol) 20.dp else 26.dp) else 0.dp)
                ) {
                    Text(
                        text = file.name,
                        style = if (compactFourCol) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!compactFourCol) {
                        Text(
                            text = metaLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE0D6F5),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FastScrollEdgeBar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val totalItems by remember(listState) {
        derivedStateOf { listState.layoutInfo.totalItemsCount }
    }

    val scrollFraction by remember(listState) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val count = layoutInfo.totalItemsCount
            if (count <= 1) return@derivedStateOf 0f
            val visibleCount = layoutInfo.visibleItemsInfo.size
            val maxFirst = (count - visibleCount).coerceAtLeast(1)
            val first = layoutInfo.visibleItemsInfo.firstOrNull()
            val itemFraction = if (first != null && first.size > 0) {
                (-first.offset.toFloat() / first.size.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val raw = (listState.firstVisibleItemIndex.toFloat() + itemFraction) / maxFirst.toFloat()
            if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f
        }
    }

    var isDragging by remember(listState) { mutableStateOf(false) }
    var dragFraction by remember(listState) { mutableFloatStateOf(0f) }
    var isVisible by remember(listState) { mutableStateOf(false) }
    var activityTick by remember(listState) { mutableIntStateOf(0) }

    val pendingScrollIndex = remember(listState) { MutableStateFlow<Int?>(null) }

    LaunchedEffect(totalItems) {
        if (totalItems <= 6) {
            isDragging = false
            isVisible = false
            pendingScrollIndex.value = null
        }
    }

    LaunchedEffect(listState) {
        pendingScrollIndex.collectLatest { idx ->
            if (idx != null) {
                val count = listState.layoutInfo.totalItemsCount
                if (count > 0) {
                    val maxIdx = count - 1
                    runCatching { listState.scrollToItem(idx.coerceIn(0, maxIdx), 0) }
                }
            }
        }
    }

    LaunchedEffect(listState.isScrollInProgress, isDragging, activityTick, totalItems) {
        if (totalItems <= 6) {
            isVisible = false
        } else if (listState.isScrollInProgress || isDragging) {
            isVisible = true
        } else if (isVisible) {
            delay(2000L)
            isVisible = false
        }
    }

    if (totalItems <= 6) return

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .width(48.dp)
                .fillMaxHeight()
                .testTag("fast_scroll_edge_bar")
        ) {
            val density = LocalDensity.current
            val thumbHeightDp = 58.dp
            val maxTravelPx = with(density) { (maxHeight - thumbHeightDp).toPx().coerceAtLeast(1f) }
            val rawActive = if (isDragging) dragFraction else scrollFraction
            val activeFraction = if (rawActive.isFinite()) rawActive.coerceIn(0f, 1f) else 0f
            val offsetYPx = (activeFraction * maxTravelPx).roundToInt().coerceIn(0, maxTravelPx.roundToInt())
            var lastJumpIndex by remember { mutableIntStateOf(-1) }

            fun jumpToFraction(yPx: Float) {
                val count = listState.layoutInfo.totalItemsCount
                if (count <= 1) return
                val frac = (yPx / maxTravelPx).coerceIn(0f, 1f)
                dragFraction = frac
                val targetIndex = (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
                if (targetIndex != lastJumpIndex) {
                    lastJumpIndex = targetIndex
                    pendingScrollIndex.value = targetIndex
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(listState, maxTravelPx) {
                        val thumbPx = thumbHeightDp.toPx()
                        val grabPadPx = 24.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            val currentThumbTop = (if (isDragging) dragFraction else scrollFraction) * maxTravelPx
                            val hitThumb = down.position.y >= (currentThumbTop - grabPadPx) &&
                                down.position.y <= (currentThumbTop + thumbPx + grabPadPx)
                            if (!hitThumb) return@awaitEachGesture
                            down.consume()
                            isDragging = true
                            isVisible = true
                            lastJumpIndex = -1
                            activityTick++
                            jumpToFraction(down.position.y - thumbPx / 2f)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    activityTick++
                                    jumpToFraction(change.position.y - thumbPx / 2f)
                                }
                            } finally {
                                isDragging = false
                                lastJumpIndex = -1
                                activityTick++
                            }
                        }
                    }
            ) {
                // Subtle slim rail
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                        .width(4.dp)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
                )

                // Draggable fast-scroll thumb pill (wider & easier to grip while files glide smoothly)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.90f)
                    },
                    shadowElevation = if (isDragging) 8.dp else 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 3.dp)
                        .offset { IntOffset(0, offsetYPx) }
                        .width(if (isDragging) 18.dp else 12.dp)
                        .height(thumbHeightDp)
                ) {}
            }
        }
    }
}

internal enum class DocumentTypeFilter(
    val label: String,
    val extensions: Set<String>
) {
    ALL("All", emptySet()),
    PDF("PDF", setOf("pdf")),
    WORD("Word", setOf("doc", "docx", "rtf", "odt")),
    EXCEL("Excel", setOf("xls", "xlsx", "csv", "ods")),
    SLIDES("Slides", setOf("ppt", "pptx", "odp")),
    TEXT("Text", setOf("txt", "md", "log", "json", "xml", "html", "htm", "yaml", "yml", "ini", "epub")),
    LATEX("LaTeX", setOf("tex", "bib", "sty", "cls"));

    fun matches(extension: String): Boolean {
        if (this == ALL) return true
        return extension.trim().lowercase() in extensions
    }

    companion object {
        fun fromLabel(label: String): DocumentTypeFilter =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: ALL

        fun classify(extension: String): DocumentTypeFilter {
            val ext = extension.trim().lowercase()
            return entries.firstOrNull { it != ALL && ext in it.extensions } ?: ALL
        }
    }
}

@Composable
private fun DocumentTypePill(
    type: DocumentTypeFilter,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val icon = when (type) {
        DocumentTypeFilter.ALL -> Icons.Rounded.Description
        DocumentTypeFilter.PDF -> Icons.Rounded.PictureAsPdf
        DocumentTypeFilter.WORD -> Icons.Rounded.Article
        DocumentTypeFilter.EXCEL -> Icons.Rounded.TableChart
        DocumentTypeFilter.SLIDES -> Icons.Rounded.Slideshow
        DocumentTypeFilter.TEXT -> Icons.Rounded.Description
        DocumentTypeFilter.LATEX -> Icons.Rounded.Functions
    }
    val containerColor = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = when {
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val badgeColor = when {
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val badgeTextColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        } else {
            androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        },
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("doc_type_chip_${type.label.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = type.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
            Surface(
                shape = CircleShape,
                color = badgeColor
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeTextColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}

internal fun buildFolderChipsPermanentAllSortedByRecent(files: List<ManagedFile>): List<String> {
    if (files.isEmpty()) return listOf("All")
    val latestByKey = LinkedHashMap<String, Pair<String, Long>>()
    for (file in files) {
        val rawName = file.parentFolder.trim().ifBlank { "Internal" }
        val key = rawName.lowercase()
        val prev = latestByKey[key]
        if (prev == null || file.lastModified > prev.second) {
            latestByKey[key] = rawName to file.lastModified
        }
    }
    val orderedFolders = latestByKey.values
        .sortedWith(
            compareByDescending<Pair<String, Long>> { it.second }
                .thenBy { it.first.lowercase() }
        )
        .map { it.first }
    return listOf("All") + orderedFolders
}
