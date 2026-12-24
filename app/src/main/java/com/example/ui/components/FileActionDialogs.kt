package com.example.ui.components

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FolderItem
import com.example.model.ManagedFile
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val EDITABLE_DOCUMENT_EXTENSIONS = setOf(
    "pdf", "docx", "xlsx", "pptx", "csv", "tsv", "txt", "md", "markdown",
    "html", "htm", "json", "xml", "log", "tex", "ltx", "bib", "cls", "sty"
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ManagedFileRow(
    file: ManagedFile,
    isSelected: Boolean,
    inSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit = {},
    onConvert: () -> Unit,
    onToggleStar: () -> Unit,
    onRename: () -> Unit,
    onMoveSafe: () -> Unit,
    onExportDownloads: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit,
    isActivePlayingTrack: Boolean = false,
    isAudioPlaying: Boolean = false,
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
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        tonalElevation = if (isSelected) 4.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier
                    .size(48.dp)
                    .clickable {
                        if (inSelectionMode) onClick() else onPreview()
                    }
                    .testTag("file_row_thumbnail"),
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier.padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        FileTypeBadgeIcon(file = file, size = 44.dp)
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (file.isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    if (isActivePlayingTrack) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1f)
                                .clipToBounds()
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    repeatDelayMillis = 0,
                                    initialDelayMillis = 250,
                                    velocity = 36.dp
                                )
                        )
                        Spacer(Modifier.width(8.dp))
                        NowPlayingDots4x5(
                            isPlaying = isAudioPlaying,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("now_playing_dots")
                        )
                    } else {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = FileUtils.formatFileSize(file.sizeBytes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = file.parentFolder,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!inSelectionMode) {
                IconButton(onClick = onConvert) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "Convert ${file.name}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More actions for ${file.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                        onAddToPlaylist = onAddToPlaylist,
                        onCopyTo = onCopyTo,
                        onMoveTo = onMoveTo,
                        onFileInfo = onFileInfo,
                        onEditImage = onEditImage,
                        onTogglePin = onTogglePin
                    )
                }
            }
        }
    }
}

@Composable
fun NowPlayingDots4x5(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "dots_4x5")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 880, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dots_phase"
        )
        value
    } else 0f

    Canvas(modifier = modifier.size(width = 22.dp, height = 22.dp)) {
        val cols = 4
        val rows = 5
        val cellW = size.width / cols
        val cellH = size.height / rows
        val radius = minOf(cellW, cellH) * 0.30f
        val colOffsets = floatArrayOf(0f, 1.4f, 2.7f, 4.1f)

        for (c in 0 until cols) {
            val activeRows = if (isPlaying) {
                val wave = 0.5f + 0.5f * sin(phase + colOffsets[c])
                (1 + (wave * 4f).roundToInt()).coerceIn(1, rows)
            } else {
                2
            }
            val cx = cellW * (c + 0.5f)
            for (r in 0 until rows) {
                // Row 0 is top, row 4 is bottom
                val rowFromBottom = (rows - 1) - r
                val lit = rowFromBottom < activeRows
                val cy = cellH * (r + 0.5f)
                drawCircle(
                    color = if (lit) color else color.copy(alpha = 0.18f),
                    radius = radius,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

@Composable
fun FileOverflowMenu(
    file: ManagedFile,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit = {},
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
    onTogglePin: (() -> Unit)? = null
) {
    val isEditableDoc = file.extension.lowercase() in EDITABLE_DOCUMENT_EXTENSIONS
    val isImageFile = file.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp", "bmp", "heic", "heif", "gif")
    val menuScrollState = rememberScrollState()
    var isTouchingMenu by remember(expanded) { mutableStateOf(false) }
    LaunchedEffect(expanded, menuScrollState.isScrollInProgress, isTouchingMenu) {
        if (expanded && !menuScrollState.isScrollInProgress && !isTouchingMenu) {
            delay(3000L)
            onDismiss()
        }
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        scrollState = menuScrollState
    ) {
        Column(
            modifier = Modifier.pointerInput(expanded) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isTouchingMenu = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        isTouchingMenu = false
                    }
                }
            }
        ) {
        DropdownMenuItem(
            text = { Text("Preview inside app") },
            leadingIcon = { Icon(Icons.Rounded.Visibility, null) },
            onClick = { onDismiss(); onPreview() }
        )
        if (onAddToPlaylist != null && MediaFormats.isAudio(file)) {
            DropdownMenuItem(
                text = { Text("Add to playlist…") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); onAddToPlaylist() }
            )
        }
        if (isImageFile && onEditImage != null) {
            DropdownMenuItem(
                text = { Text("Edits") },
                leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); onEditImage() }
            )
        }
        if (isEditableDoc) {
            DropdownMenuItem(
                text = { Text("Edit in document editor") },
                leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); onEdit() }
            )
        }
        DropdownMenuItem(
            text = { Text("Convert format…") },
            leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.primary) },
            onClick = { onDismiss(); onConvert() }
        )
        DropdownMenuItem(
            text = { Text("Open with external app") },
            leadingIcon = { Icon(Icons.Rounded.OpenInNew, null) },
            onClick = { onDismiss(); onOpenExternal() }
        )
        if (onTogglePin != null) {
            DropdownMenuItem(
                text = { Text(if (file.isPinned) "Unpin from top" else "Pin to top") },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.PushPin,
                        null,
                        tint = if (file.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = { onDismiss(); onTogglePin() }
            )
        }
        DropdownMenuItem(
            text = { Text(if (file.isStarred) "Remove from Starred" else "Add to Starred") },
            leadingIcon = {
                Icon(
                    if (file.isStarred) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                    null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            onClick = { onDismiss(); onToggleStar() }
        )
        DropdownMenuItem(
            text = { Text("Rename") },
            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
            onClick = { onDismiss(); onRename() }
        )
        if (onCopyTo != null) {
            DropdownMenuItem(
                text = { Text("Copy to folder…") },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); onCopyTo() }
            )
        }
        if (onMoveTo != null) {
            DropdownMenuItem(
                text = { Text("Move to folder…") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { onDismiss(); onMoveTo() }
            )
        }
        DropdownMenuItem(
            text = { Text(if (file.isInSafeFolder) "Restore from Safe Folder" else "Move to Safe Folder") },
            leadingIcon = { Icon(if (file.isInSafeFolder) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null) },
            onClick = { onDismiss(); onMoveSafe() }
        )
        DropdownMenuItem(
            text = { Text("Save to Downloads") },
            leadingIcon = { Icon(Icons.Rounded.Download, null) },
            onClick = { onDismiss(); onExportDownloads() }
        )
        DropdownMenuItem(
            text = { Text("Share") },
            leadingIcon = { Icon(Icons.Rounded.Share, null) },
            onClick = { onDismiss(); onShare() }
        )
        if (onFileInfo != null) {
            DropdownMenuItem(
                text = { Text("File info") },
                leadingIcon = { Icon(Icons.Rounded.Info, null) },
                onClick = { onDismiss(); onFileInfo() }
            )
        }
        DropdownMenuItem(
            text = { Text("Move to Trash (48h)", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() }
        )
        }
    }
}

@Composable
fun DeleteConfirmDialog(
    files: List<ManagedFile>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val label = if (files.size == 1) "\"${files.first().name}\"" else "${files.size} selected files"
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Move $label to Trash?") },
        text = {
            Text(
                "Items stay in Trash for 48 hours before automatic permanent deletion. Your file list updates immediately with no storage rescan.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Move to Trash", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RenameFileDialog(
    file: ManagedFile,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(file.id) { mutableStateOf(file.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename file") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("File name") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(name); onDismiss() }, enabled = name.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CreateDocumentDialog(
    onConfirm: (fileName: String, content: String) -> Unit,
    onDismiss: () -> Unit
) {
    var fileName by remember { mutableStateOf("notes.md") }
    var content by remember { mutableStateOf("# Project Notes\n\nWrite content here to view or convert to PDF / DOCX.") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    singleLine = true,
                    label = { Text("Filename (.txt, .md, .csv, .html, .json)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    minLines = 4,
                    maxLines = 8,
                    label = { Text("Document text") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(fileName.trim(), content); onDismiss() },
                enabled = fileName.isNotBlank()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FolderPickerTransferDialog(
    files: List<ManagedFile>,
    isCopy: Boolean,
    defaultRelDir: String = "",
    titleOverride: String? = null,
    confirmLabelOverride: String? = null,
    listDirectories: suspend (String) -> List<FolderItem>,
    onCreateFolder: (String, String, () -> Unit) -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var browseRelDir by remember(files, isCopy) { mutableStateOf(defaultRelDir) }
    var folderList by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var newSubName by remember { mutableStateOf("") }

    LaunchedEffect(browseRelDir, refreshTick) {
        folderList = listDirectories(browseRelDir)
    }

    val quickFolders = remember {
        listOf(
            "Download" to "Download",
            "Documents" to "Documents",
            "Music" to "Music",
            "Pictures" to "Pictures",
            "Movies" to "Movies",
            "Converted" to "NANTEZFILES/Converted"
        )
    }

    val actionWord = if (isCopy) "Copy" else "Move"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val label = if (files.size == 1) "\"${files.first().name}\"" else "${files.size} items"
            Text(titleOverride ?: "$actionWord $label to Folder")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Destination: /${browseRelDir.ifBlank { "Root Storage" }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(quickFolders) { (chipLabel, relTarget) ->
                        AssistChip(
                            onClick = { browseRelDir = relTarget },
                            label = { Text(chipLabel) }
                        )
                    }
                }
                if (browseRelDir.isNotBlank()) {
                    TextButton(onClick = { browseRelDir = browseRelDir.substringBeforeLast('/', "") }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Up a folder")
                    }
                }
                LazyColumn(
                    modifier = Modifier.height(190.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (folderList.isEmpty()) {
                        item {
                            Text(
                                text = "No subfolders here. Tap $actionWord Here or create a new folder below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    } else {
                        items(folderList, key = { it.absolutePath }) { folder ->
                            Surface(
                                onClick = { browseRelDir = folder.relativePath },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(folder.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newSubName,
                        onValueChange = { newSubName = it },
                        singleLine = true,
                        label = { Text("New folder here") },
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = newSubName.isNotBlank(),
                        onClick = {
                            val created = newSubName.trim().replace("/", "_")
                            onCreateFolder(browseRelDir, created) {
                                browseRelDir = if (browseRelDir.isBlank()) created else "$browseRelDir/$created"
                                newSubName = ""
                                refreshTick++
                            }
                        }
                    ) { Text("Add") }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(browseRelDir) },
                modifier = Modifier.testTag(if (isCopy) "confirm_copy_folder_button" else "confirm_move_folder_button")
            ) {
                Text(confirmLabelOverride ?: "$actionWord Here")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun FileInfoDialog(
    file: ManagedFile,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var extraMeta by remember(file.id) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(file.id) {
        extraMeta = withContext(Dispatchers.IO) {
            val extras = mutableListOf<Pair<String, String>>()
            val ext = file.extension.lowercase(Locale.ROOT)
            val diskPath = when {
                !file.id.startsWith("content://") -> file.id
                !file.uriString.startsWith("content://") -> file.uriString.removePrefix("file://")
                else -> null
            }
            val diskFile = diskPath?.let(::File)?.takeIf { it.exists() }

            if (ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                if (diskFile != null) {
                    runCatching { BitmapFactory.decodeFile(diskFile.absolutePath, opts) }
                } else {
                    val uri = FileUtils.bestReadableUri(file)
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                    }
                }
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    extras.add("Resolution" to "${opts.outWidth} × ${opts.outHeight} px")
                }
            } else if (MediaFormats.isVideo(file) || MediaFormats.isAudio(file)) {
                val retriever = MediaMetadataRetriever()
                runCatching {
                    when {
                        diskFile != null -> retriever.setDataSource(diskFile.absolutePath)
                        file.uriString.startsWith("content://") -> retriever.setDataSource(context, Uri.parse(file.uriString))
                        file.mediaContentUri.startsWith("content://") -> retriever.setDataSource(context, Uri.parse(file.mediaContentUri))
                    }
                    val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (durMs > 0L) {
                        val totalSec = (durMs / 1000L).toInt()
                        val mins = totalSec / 60
                        val secs = totalSec % 60
                        extras.add("Duration" to String.format(Locale.US, "%02d:%02d", mins, secs))
                    }
                    val vw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val vh = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    if (vw > 0 && vh > 0) {
                        extras.add("Video size" to "${vw} × ${vh} px")
                    }
                }
                runCatching { retriever.release() }
            }
            extras
        }
    }

    val displayPath = remember(file) {
        when {
            file.relativePath.isNotBlank() -> "/${file.relativePath}"
            !file.id.startsWith("content://") -> file.id
            else -> file.uriString
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("File Info") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FileInfoRow("Name", file.name)
                FileInfoRow(
                    "Type",
                    buildString {
                        append(file.extension.uppercase(Locale.ROOT).ifBlank { "FILE" })
                        if (file.mimeType.isNotBlank()) append(" (${file.mimeType})")
                    }
                )
                FileInfoRow("Size", "${FileUtils.formatFileSize(file.sizeBytes)} (${file.sizeBytes} bytes)")
                FileInfoRow("Category", file.category.label)
                FileInfoRow("Folder", file.parentFolder.ifBlank { "Internal Storage" })
                FileInfoRow("Location", displayPath)
                FileInfoRow("Modified", FileUtils.formatDate(file.lastModified))
                FileInfoRow("Starred", if (file.isStarred) "Yes" else "No")
                if (file.sourceTag.isNotBlank()) {
                    FileInfoRow("Source", file.sourceTag)
                }
                extraMeta.forEach { (k, v) ->
                    FileInfoRow(k, v)
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun FileInfoRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

@Composable
fun ShareMethodDialog(
    files: List<ManagedFile>,
    onDismiss: () -> Unit,
    onSystemShare: () -> Unit,
    onWifiShare: () -> Unit
) {
    val countLabel = if (files.size == 1) {
        files.first().name
    } else {
        "${files.size} selected files"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Share $countLabel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose how to share ${if (files.size == 1) "this file" else "these ${files.size} files"}:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    onClick = onWifiShare,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_method_wifi")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "NANTEZFILES Wi-Fi Share",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Fast local direct transfer (multiple files)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
                Surface(
                    onClick = onSystemShare,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_method_system")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Other Apps (System Share)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "WhatsApp, Bluetooth, Nearby, Email & more",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SafeFolderPinPromptDialog(
    files: List<ManagedFile>,
    hasSafePin: Boolean,
    onVerifyPin: suspend (String) -> Boolean,
    onSetupPinAndMove: (String) -> Unit,
    onVerifiedMove: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var pin by remember(files) { mutableStateOf("") }
    var confirmPin by remember(files) { mutableStateOf("") }
    var errorMsg by remember(files) { mutableStateOf<String?>(null) }
    var checking by remember(files) { mutableStateOf(false) }

    val label = if (files.size == 1) "\"${files.first().name}\"" else "${files.size} files"
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text(if (hasSafePin) "Move to Safe Folder" else "Set Safe Folder PIN")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (hasSafePin) {
                        "Enter your PIN to move $label to Safe Folder."
                    } else {
                        "Create a 4–8 digit PIN to protect Safe Folder and move $label."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { raw ->
                        pin = raw.filter { it.isDigit() }.take(8)
                        errorMsg = null
                    },
                    singleLine = true,
                    label = { Text(if (hasSafePin) "Enter PIN" else "New PIN (4–8 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = errorMsg != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("safe_folder_pin_input")
                )
                if (!hasSafePin) {
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { raw ->
                            confirmPin = raw.filter { it.isDigit() }.take(8)
                            errorMsg = null
                        },
                        singleLine = true,
                        label = { Text("Confirm PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = errorMsg != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("safe_folder_pin_confirm_input")
                    )
                }
                errorMsg?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !checking && pin.length >= 4 && (hasSafePin || confirmPin.length >= 4),
                onClick = {
                    if (!hasSafePin) {
                        if (pin != confirmPin) {
                            errorMsg = "PINs do not match."
                        } else {
                            onSetupPinAndMove(pin)
                        }
                    } else {
                        checking = true
                        scope.launch {
                            val ok = onVerifyPin(pin)
                            checking = false
                            if (ok) {
                                onVerifiedMove()
                            } else {
                                errorMsg = "Incorrect PIN. Try again."
                                pin = ""
                            }
                        }
                    }
                },
                modifier = Modifier.testTag("safe_folder_pin_confirm_button")
            ) {
                Text(if (hasSafePin) "Move" else "Set & Move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
