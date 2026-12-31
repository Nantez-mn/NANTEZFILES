package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.FileCategory
import com.example.model.FileOrigin
import com.example.model.ManagedFile
import com.example.share.LanPeer
import com.example.share.LanShareEngine
import com.example.share.QrCodeGenerator
import com.example.share.ShareTransferRecord
import com.example.share.TransferPhase
import com.example.ui.FilesUiState
import com.example.ui.components.FileTypeBadgeIcon
import com.example.ui.components.MediaFormats
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ShareSortOption(val label: String) {
    DATE_DESC("Newest"),
    DATE_ASC("Oldest"),
    NAME_ASC("Name A–Z"),
    NAME_DESC("Name Z–A"),
    SIZE_DESC("Largest"),
    SIZE_ASC("Smallest")
}

internal fun groupShareFiles(
    files: List<ManagedFile>,
    sortOption: ShareSortOption
): List<Pair<String, List<ManagedFile>>> {
    if (files.isEmpty()) return emptyList()
    val sorted = when (sortOption) {
        ShareSortOption.DATE_DESC -> files.sortedByDescending { it.lastModified }
        ShareSortOption.DATE_ASC -> files.sortedBy { it.lastModified }
        ShareSortOption.NAME_ASC -> files.sortedBy { it.name.lowercase(Locale.ROOT) }
        ShareSortOption.NAME_DESC -> files.sortedByDescending { it.name.lowercase(Locale.ROOT) }
        ShareSortOption.SIZE_DESC -> files.sortedByDescending { it.sizeBytes }
        ShareSortOption.SIZE_ASC -> files.sortedBy { it.sizeBytes }
    }
    val dateFmt = SimpleDateFormat("MMM yyyy", Locale.US)
    val grouped = LinkedHashMap<String, MutableList<ManagedFile>>()
    for (file in sorted) {
        val groupKey = when (sortOption) {
            ShareSortOption.DATE_DESC, ShareSortOption.DATE_ASC -> {
                if (file.lastModified > 0L) dateFmt.format(Date(file.lastModified)) else "Unknown Date"
            }
            ShareSortOption.NAME_ASC, ShareSortOption.NAME_DESC -> {
                val first = file.name.trim().firstOrNull()?.uppercaseChar() ?: '#'
                if (first in 'A'..'Z') first.toString() else "#"
            }
            ShareSortOption.SIZE_DESC, ShareSortOption.SIZE_ASC -> {
                val mb = file.sizeBytes / (1024.0 * 1024.0)
                when {
                    mb >= 50.0 -> "Large (50+ MB)"
                    mb >= 5.0 -> "Medium (5–50 MB)"
                    else -> "Small (< 5 MB)"
                }
            }
        }
        grouped.getOrPut(groupKey) { mutableListOf() }.add(file)
    }
    return grouped.entries.map { it.key to it.value }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NantezShareScreen(
    uiState: FilesUiState,
    preselectedFileIds: List<String> = emptyList(),
    onConsumePreselected: () -> Unit = {},
    onBack: () -> Unit,
    onFileReceived: suspend (File) -> Unit,
    onPreviewReceivedPath: (String) -> Unit
) {
    val context = LocalContext.current
    val engine = remember(context) { LanShareEngine(context.applicationContext, onFileReceived) }
    val shareState by engine.state.collectAsStateWithLifecycle()

    LaunchedEffect(engine) { engine.start() }
    DisposableEffect(engine) {
        onDispose { engine.release() }
    }

    BackHandler(onBack = onBack)

    val hotspotPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
    }

    val hotspotPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            engine.startHotspot()
        }
    }

    fun toggleHotspot() {
        if (shareState.isHotspotActive) {
            engine.stopHotspot()
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, hotspotPermission) == PackageManager.PERMISSION_GRANTED
        if (granted) engine.startHotspot() else hotspotPermLauncher.launch(hotspotPermission)
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Send, 1 = Receive
    var manualIp by remember { mutableStateOf("") }
    var senderAddressInput by remember { mutableStateOf("") }
    var fileFilterQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<FileCategory?>(null) }
    var shareSort by remember { mutableStateOf(ShareSortOption.DATE_DESC) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showQrFullscreen by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var quickPreviewFile by remember { mutableStateOf<ManagedFile?>(null) }
    val filesById = remember(uiState.files) { uiState.files.associateBy { it.id } }

    LaunchedEffect(preselectedFileIds) {
        if (preselectedFileIds.isNotEmpty()) {
            selectedIds.clear()
            selectedIds.addAll(preselectedFileIds.distinct())
            activeTab = 0
            onConsumePreselected()
        }
    }

    // Keep the sender's QR code / HTTP download server synchronized with selected files
    val selectedSnapshot = selectedIds.toList()
    LaunchedEffect(selectedSnapshot, filesById) {
        val chosen = selectedSnapshot.mapNotNull { filesById[it] }
        engine.publishOutgoingFiles(chosen)
    }

    val qrBitmap = remember(shareState.senderShareUrl) {
        val url = shareState.senderShareUrl
        if (url.isNotBlank()) QrCodeGenerator.renderBitmap(url, pixelSize = 520) else null
    }

    val groupedFiles = remember(uiState.files, fileFilterQuery, selectedCategory, shareSort) {
        val q = fileFilterQuery.trim()
        val filtered = uiState.files.asSequence()
            .filter { selectedCategory == null || it.category == selectedCategory }
            .filter {
                q.isBlank() || it.name.contains(q, ignoreCase = true) ||
                    it.extension.contains(q, ignoreCase = true)
            }
            .take(360)
            .toList()
        groupShareFiles(filtered, shareSort)
    }

    val isTransferring = shareState.phase == TransferPhase.CONNECTING ||
        shareState.phase == TransferPhase.SENDING ||
        shareState.phase == TransferPhase.RECEIVING

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("share_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                title = {
                    Column {
                        Text("File Share", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (shareState.localIp.isNotBlank()) "LAN ${shareState.localIp}:${shareState.listenPort}" else "Direct Wi-Fi & Hotspot",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    if (activeTab == 0) {
                        Box {
                            IconButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.testTag("share_sort_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort files")
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                ShareSortOption.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option.label,
                                                fontWeight = if (shareSort == option) FontWeight.Bold else FontWeight.Normal,
                                                color = if (shareSort == option) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            shareSort = option
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { engine.refreshLocalIp() }) {
                        Icon(Icons.Rounded.Refresh, "Refresh network address")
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
            TabRow(selectedTabIndex = activeTab) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    text = { Text("Send (${selectedIds.size})") },
                    icon = { Icon(Icons.Rounded.Upload, null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("share_tab_send")
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    text = { Text("Receive") },
                    icon = { Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("share_tab_receive")
                )
            }

            if (isTransferring || shareState.phase == TransferPhase.DONE || shareState.phase == TransferPhase.ERROR) {
                val progress = if (shareState.totalBytes > 0L) {
                    (shareState.bytesTransferred.toFloat() / shareState.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Surface(
                    color = when (shareState.phase) {
                        TransferPhase.ERROR -> MaterialTheme.colorScheme.errorContainer
                        TransferPhase.DONE -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = when (shareState.phase) {
                                    TransferPhase.DONE -> Icons.Rounded.CheckCircle
                                    TransferPhase.ERROR -> Icons.Rounded.ErrorOutline
                                    else -> Icons.Rounded.WifiTethering
                                },
                                contentDescription = null,
                                tint = if (shareState.phase == TransferPhase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = shareState.errorMessage ?: shareState.statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isTransferring) {
                                IconButton(onClick = { engine.cancelTransfer() }) {
                                    Icon(Icons.Rounded.Close, "Cancel transfer")
                                }
                            }
                        }
                        if (isTransferring) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${FileUtils.formatFileSize(shareState.bytesTransferred)} / ${FileUtils.formatFileSize(shareState.totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    text = buildString {
                                        append(String.format(Locale.US, "%.1f MB/s (%.0f Mbps)", shareState.speedMBps, shareState.speedMbps))
                                        if (shareState.etaSeconds > 0L) append(" · ETA ${shareState.etaSeconds}s")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (activeTab == 1) {
                ReceiveTabContent(
                    deviceName = shareState.deviceName,
                    localIp = shareState.localIp,
                    listenPort = shareState.listenPort,
                    senderAddressInput = senderAddressInput,
                    onSenderAddressChange = { senderAddressInput = it },
                    onPullFromSender = {
                        engine.pullFilesFromSender(senderAddressInput)
                    },
                    isTransferring = isTransferring,
                    isHotspotActive = shareState.isHotspotActive,
                    hotspotSsid = shareState.hotspotSsid,
                    hotspotPassword = shareState.hotspotPassword,
                    hotspotError = shareState.hotspotError,
                    history = shareState.history,
                    onToggleHotspot = ::toggleHotspot,
                    onQuickPreview = { rec ->
                        val f = File(rec.savedPath)
                        val ext = FileUtils.getExtension(rec.fileName)
                        val mime = FileUtils.inferMimeType(rec.fileName)
                        val parent = f.parentFile?.name ?: "NantezReceived"
                        quickPreviewFile = ManagedFile(
                            id = rec.savedPath,
                            name = rec.fileName,
                            extension = ext,
                            mimeType = mime,
                            sizeBytes = rec.sizeBytes,
                            lastModified = if (f.exists()) f.lastModified() else System.currentTimeMillis(),
                            uriString = "file://${rec.savedPath}",
                            mediaContentUri = "",
                            parentFolder = parent,
                            relativePath = rec.savedPath,
                            category = FileUtils.classifyCategory(ext, mime, parent),
                            origin = FileOrigin.EXTERNAL_STORAGE,
                            sourceTag = "Shared"
                        )
                    },
                    onOpenFullPath = onPreviewReceivedPath
                )
            } else {
                val clipboard = LocalClipboardManager.current
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (selectedIds.isNotEmpty()) {
                        item(key = "sender_qr_card") {
                            SenderQrShareCard(
                                shareUrl = shareState.senderShareUrl,
                                localIp = shareState.localIp,
                                fileCount = selectedIds.size,
                                qrBitmap = qrBitmap,
                                isHotspotActive = shareState.isHotspotActive,
                                hotspotSsid = shareState.hotspotSsid,
                                hotspotPassword = shareState.hotspotPassword,
                                hotspotError = shareState.hotspotError,
                                onToggleHotspot = ::toggleHotspot,
                                onCopyAddress = {
                                    if (shareState.senderShareUrl.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(shareState.senderShareUrl))
                                        android.widget.Toast.makeText(
                                            context,
                                            "Share address copied!",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                onExpandQr = {
                                    if (qrBitmap != null) showQrFullscreen = true
                                }
                            )
                        }
                    }
                    item {
                        Text(
                            text = "Nearby Phones (${shareState.peers.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (shareState.peers.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Wifi, null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = "Open Receive on the other phone connected to the same Wi-Fi or Hotspot, or enter its IP below.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(shareState.peers, key = { it.ip }) { peer: LanPeer ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isTransferring && selectedIds.isNotEmpty()) {
                                        val chosen = uiState.files.filter { it.id in selectedIds }
                                        engine.sendFilesToPeer(peer.ip, peer.port, chosen)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Devices, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(peer.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${peer.ip}:${peer.port}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                                    }
                                    Button(
                                        enabled = !isTransferring && selectedIds.isNotEmpty(),
                                        onClick = {
                                            val chosen = uiState.files.filter { it.id in selectedIds }
                                            engine.sendFilesToPeer(peer.ip, peer.port, chosen)
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Send, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Send")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = manualIp,
                                onValueChange = { manualIp = it },
                                singleLine = true,
                                label = { Text("Receiver IP (e.g. 192.168.43.1)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("share_manual_ip_input")
                            )
                            Button(
                                enabled = !isTransferring && selectedIds.isNotEmpty() && manualIp.isNotBlank(),
                                onClick = {
                                    val chosen = uiState.files.filter { it.id in selectedIds }
                                    val host = manualIp.substringBefore(':').trim()
                                    val port = manualIp.substringAfter(':', "${LanShareEngine.TCP_PORT}").toIntOrNull()
                                        ?: LanShareEngine.TCP_PORT
                                    engine.sendFilesToPeer(host, port, chosen)
                                },
                                modifier = Modifier.testTag("share_send_manual_button")
                            ) {
                                Text("Send")
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Select Files (${selectedIds.size}) · ${shareSort.label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Tap left icon to preview · tap right side to select",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selectedIds.isNotEmpty()) {
                                OutlinedButton(onClick = { selectedIds.clear() }) {
                                    Text("Clear")
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = fileFilterQuery,
                            onValueChange = { fileFilterQuery = it },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            placeholder = { Text("Filter files by name or type…") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                null to "All",
                                FileCategory.IMAGES to "Photos",
                                FileCategory.VIDEOS to "Videos",
                                FileCategory.AUDIO to "Audio",
                                FileCategory.DOCUMENTS to "Docs"
                            ).forEach { (cat, label) ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    groupedFiles.forEach { (groupLabel, groupItems) ->
                        val allInGroupSelected = groupItems.isNotEmpty() && groupItems.all { it.id in selectedIds }
                        item(key = "hdr_${shareSort.name}_$groupLabel") {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .clickable {
                                        if (allInGroupSelected) {
                                            val removeIds = groupItems.map { it.id }.toSet()
                                            selectedIds.removeAll(removeIds)
                                        } else {
                                            for (f in groupItems) {
                                                if (f.id !in selectedIds) selectedIds.add(f.id)
                                            }
                                        }
                                    }
                                    .testTag("share_group_header_$groupLabel")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "$groupLabel (${groupItems.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (allInGroupSelected) "Deselect group" else "Select all",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Checkbox(
                                            checked = allInGroupSelected,
                                            onCheckedChange = { wantAll ->
                                                if (wantAll) {
                                                    for (f in groupItems) {
                                                        if (f.id !in selectedIds) selectedIds.add(f.id)
                                                    }
                                                } else {
                                                    selectedIds.removeAll(groupItems.map { it.id }.toSet())
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        items(groupItems, key = { it.id }) { file: ManagedFile ->
                            val checked = file.id in selectedIds
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // LEFT tap opens quick small preview modal
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { quickPreviewFile = file }
                                            .testTag("share_preview_thumb"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        FileTypeBadgeIcon(file = file, size = 44.dp)
                                    }
                                    // RIGHT side tap toggles selection
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                if (checked) selectedIds.remove(file.id) else selectedIds.add(file.id)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${FileUtils.formatFileSize(file.sizeBytes)} · ${file.parentFolder}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = {
                                                if (checked) selectedIds.remove(file.id) else selectedIds.add(file.id)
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
    }

    quickPreviewFile?.let { file ->
        ShareQuickPreviewDialog(
            file = file,
            onDismiss = { quickPreviewFile = null },
            onOpenFull = {
                quickPreviewFile = null
                onPreviewReceivedPath(file.id)
            }
        )
    }

    if (showQrFullscreen && qrBitmap != null && shareState.senderShareUrl.isNotBlank()) {
        Dialog(onDismissRequest = { showQrFullscreen = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Scan to Download All (${selectedIds.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        modifier = Modifier.size(260.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Sender QR Code",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                        )
                    }
                    Text(
                        text = shareState.senderShareUrl,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Scan with camera or type this address in the other phone's Receive tab (or any browser).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { showQrFullscreen = false }) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun SenderQrShareCard(
    shareUrl: String,
    localIp: String,
    fileCount: Int,
    qrBitmap: Bitmap?,
    isHotspotActive: Boolean,
    hotspotSsid: String,
    hotspotPassword: String,
    hotspotError: String?,
    onToggleHotspot: () -> Unit,
    onCopyAddress: () -> Unit,
    onExpandQr: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("share_sender_qr_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    modifier = Modifier
                        .size(104.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = qrBitmap != null, onClick = onExpandQr)
                        .testTag("share_sender_qr_image")
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Sender QR Code for $shareUrl",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp)
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.QrCode2,
                                contentDescription = "QR waiting for Wi-Fi",
                                tint = Color(0xFF4F2EB8),
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Scan QR or Enter Address",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$fileCount file(s) ready for high-speed download",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (shareUrl.isNotBlank()) shareUrl else if (localIp.isBlank()) "Start Hotspot or connect Wi-Fi" else "Preparing link…",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (shareUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = onCopyAddress,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("share_copy_url_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Button(
                            onClick = onToggleHotspot,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("share_sender_hotspot_button")
                        ) {
                            Icon(Icons.Rounded.WifiTethering, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isHotspotActive) "Stop" else "Hotspot", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            if (isHotspotActive && hotspotSsid.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (hotspotPassword.isNotBlank()) {
                            "Hotspot: $hotspotSsid  ·  Pass: $hotspotPassword"
                        } else {
                            "Hotspot: $hotspotSsid"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            hotspotError?.let { err ->
                Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun ShareQuickPreviewDialog(
    file: ManagedFile,
    onDismiss: () -> Unit,
    onOpenFull: () -> Unit
) {
    val context = LocalContext.current
    val ext = file.extension.lowercase(Locale.ROOT)
    val isImage = ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
    val isVideo = MediaFormats.isVideo(file)
    var videoThumb by remember(file.id) { mutableStateOf<Bitmap?>(null) }
    var videoReady by remember(file.id) { mutableStateOf(false) }
    var videoPlaying by remember(file.id) { mutableStateOf(true) }
    var videoMuted by remember(file.id) { mutableStateOf(false) }
    var videoError by remember(file.id) { mutableStateOf<String?>(null) }
    var videoAspect by remember(file.id) { mutableStateOf(16f / 9f) }
    var videoViewRef by remember(file.id) { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember(file.id) { mutableStateOf<MediaPlayer?>(null) }

    val playableUri = remember(file.id, file.uriString, file.mediaContentUri) {
        val local = FileUtils.resolveExistingLocalFile(file)
        when {
            local != null && local.exists() -> Uri.fromFile(local)
            file.mediaContentUri.startsWith("content://") -> Uri.parse(file.mediaContentUri)
            else -> FileUtils.bestReadableUri(file)
        }
    }

    LaunchedEffect(file.id) {
        if (isVideo) {
            videoThumb = withContext(Dispatchers.IO) {
                val r = MediaMetadataRetriever()
                runCatching {
                    val path = FileUtils.resolveExistingLocalFile(file)?.absolutePath
                        ?: file.uriString.removePrefix("file://")
                    if (File(path).exists()) r.setDataSource(path)
                    else r.setDataSource(context, playableUri)
                    r.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull().also { runCatching { r.release() } }
            }
        }
    }

    DisposableEffect(file.id) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            videoViewRef = null
            mediaPlayerRef = null
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("share_quick_preview_dialog")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("share_quick_preview_close")
                    ) {
                        Icon(Icons.Rounded.Close, "Close preview")
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (isVideo) videoAspect.coerceIn(0.6f, 2.0f) else 1.25f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF100C18))
                        .clickable(enabled = isVideo && videoError == null) {
                            val vv = videoViewRef ?: return@clickable
                            if (vv.isPlaying) {
                                runCatching { vv.pause() }
                                videoPlaying = false
                            } else {
                                runCatching { vv.start() }
                                videoPlaying = true
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isImage -> {
                            val imageReq = remember(file.id, file.lastModified, file.uriString, file.mediaContentUri) {
                                ImageRequest.Builder(context)
                                    .data(FileUtils.fastDisplayUri(file))
                                    .crossfade(false)
                                    .build()
                            }
                            AsyncImage(
                                model = imageReq,
                                contentDescription = file.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        isVideo -> {
                            if (videoError == null) {
                                AndroidView(
                                    factory = { ctx ->
                                        VideoView(ctx).apply {
                                            setZOrderMediaOverlay(true)
                                            setOnPreparedListener { mp ->
                                                mediaPlayerRef = mp
                                                mp.isLooping = true
                                                val vol = if (videoMuted) 0f else 1f
                                                runCatching { mp.setVolume(vol, vol) }
                                                if (mp.videoWidth > 0 && mp.videoHeight > 0) {
                                                    videoAspect = mp.videoWidth.toFloat() / mp.videoHeight.toFloat()
                                                }
                                                videoReady = true
                                                if (videoPlaying) {
                                                    runCatching { start() }
                                                }
                                            }
                                            setOnInfoListener { _, what, _ ->
                                                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                                                    videoReady = true
                                                }
                                                false
                                            }
                                            setOnErrorListener { _, _, _ ->
                                                videoError = "Preview codec not supported — tap Open"
                                                true
                                            }
                                            runCatching {
                                                setVideoURI(playableUri)
                                                start()
                                            }.onFailure {
                                                videoError = "Unable to play video preview"
                                            }
                                            videoViewRef = this
                                        }
                                    },
                                    update = { vv ->
                                        videoViewRef = vv
                                        val vol = if (videoMuted) 0f else 1f
                                        runCatching { mediaPlayerRef?.setVolume(vol, vol) }
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("share_quick_preview_video")
                                )
                            }

                            val safeThumb = videoThumb?.takeIf { !it.isRecycled }
                            if ((!videoReady || videoError != null) && safeThumb != null) {
                                Image(
                                    bitmap = safeThumb.asImageBitmap(),
                                    contentDescription = file.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            if (!videoReady && videoError == null) {
                                CircularProgressIndicator(
                                    color = Color(0xFFCBB2FF),
                                    modifier = Modifier.size(30.dp),
                                    strokeWidth = 2.5.dp
                                )
                            } else if (videoError != null) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xBB161124),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        text = videoError ?: "Unable to preview",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            } else if (!videoPlaying) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x99120D1F)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Play video",
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }

                            if (videoError == null) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xAA161124)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val vv = videoViewRef ?: return@IconButton
                                                if (vv.isPlaying) {
                                                    runCatching { vv.pause() }
                                                    videoPlaying = false
                                                } else {
                                                    runCatching { vv.start() }
                                                    videoPlaying = true
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (videoPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (videoPlaying) "Pause" else "Play",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xAA161124)
                                    ) {
                                        IconButton(onClick = { videoMuted = !videoMuted }) {
                                            Icon(
                                                imageVector = if (videoMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                contentDescription = if (videoMuted) "Unmute" else "Mute",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            FileTypeBadgeIcon(file = file, size = 72.dp)
                        }
                    }
                }
                Text(
                    text = "${ext.uppercase(Locale.ROOT).ifBlank { "FILE" }} · ${FileUtils.formatFileSize(file.sizeBytes)} · ${file.parentFolder}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (File(file.id).exists()) {
                        TextButton(onClick = onOpenFull) {
                            Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                    }
                    Button(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiveTabContent(
    deviceName: String,
    localIp: String,
    listenPort: Int,
    senderAddressInput: String,
    onSenderAddressChange: (String) -> Unit,
    onPullFromSender: () -> Unit,
    isTransferring: Boolean,
    isHotspotActive: Boolean,
    hotspotSsid: String,
    hotspotPassword: String,
    hotspotError: String?,
    history: List<ShareTransferRecord>,
    onToggleHotspot: () -> Unit,
    onQuickPreview: (ShareTransferRecord) -> Unit,
    onOpenFullPath: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Download from Sender Address",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Enter the address shown under the sender's QR code (or scan the QR in your camera app).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = senderAddressInput,
                            onValueChange = onSenderAddressChange,
                            singleLine = true,
                            label = { Text("e.g. 192.168.43.1:47823") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_sender_address_input")
                        )
                        Button(
                            enabled = !isTransferring && senderAddressInput.isNotBlank(),
                            onClick = onPullFromSender,
                            modifier = Modifier.testTag("share_download_from_sender_button")
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Get All")
                        }
                    }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.WifiTethering,
                            contentDescription = "Listening for incoming files",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(deviceName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (localIp.isNotBlank()) "IP: $localIp:$listenPort" else "No Wi-Fi detected — start Hotspot below",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Incoming files are saved directly to Downloads/NantezReceived",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onToggleHotspot,
                        modifier = Modifier.testTag("share_toggle_hotspot_button")
                    ) {
                        Icon(Icons.Rounded.WifiTethering, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isHotspotActive) "Stop Hotspot" else "Create Direct Hotspot")
                    }
                    if (isHotspotActive && hotspotSsid.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Connect the sender phone to:", style = MaterialTheme.typography.labelSmall)
                                Text("Network: $hotspotSsid", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                if (hotspotPassword.isNotBlank()) {
                                    Text("Password: $hotspotPassword", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                    hotspotError?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                Text("Recent Transfers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(history) { rec ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Left tap opens small quick preview dialog
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                                .clickable { onQuickPreview(rec) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (rec.incoming) Icons.Rounded.Download else Icons.Rounded.Upload,
                                contentDescription = "Preview ${rec.fileName}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        // Right side opens received file
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenFullPath(rec.savedPath) }
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text(rec.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${if (rec.incoming) "Received" else "Sent"} · ${FileUtils.formatFileSize(rec.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
