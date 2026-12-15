package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ManagedFile
import com.example.util.FileUtils
import kotlinx.coroutines.delay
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
            if (isSelected) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else {
                FileTypeBadgeIcon(file = file, size = 44.dp)
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                            modifier = Modifier.fillMaxWidth()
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
                        onAddToPlaylist = onAddToPlaylist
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
    onAddToPlaylist: (() -> Unit)? = null
) {
    val isEditableDoc = file.extension.lowercase() in EDITABLE_DOCUMENT_EXTENSIONS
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
        DropdownMenuItem(
            text = { Text(if (file.isInSafeFolder) "Restore out of Private Vault" else "Hide in Private Folders") },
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
