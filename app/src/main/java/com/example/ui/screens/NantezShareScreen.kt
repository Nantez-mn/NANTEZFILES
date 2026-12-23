package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.FileCategory
import com.example.model.ManagedFile
import com.example.share.LanPeer
import com.example.share.LanShareEngine
import com.example.share.TransferPhase
import com.example.ui.FilesUiState
import com.example.ui.components.FileTypeBadgeIcon
import com.example.util.FileUtils
import java.io.File
import java.util.Locale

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
    var fileFilterQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<FileCategory?>(null) }
    val selectedIds = remember { mutableStateListOf<String>() }

    LaunchedEffect(preselectedFileIds) {
        if (preselectedFileIds.isNotEmpty()) {
            selectedIds.clear()
            selectedIds.addAll(preselectedFileIds.distinct())
            activeTab = 0
            onConsumePreselected()
        }
    }

    val filteredFiles = remember(uiState.files, fileFilterQuery, selectedCategory) {
        val q = fileFilterQuery.trim()
        uiState.files.asSequence()
            .filter { selectedCategory == null || it.category == selectedCategory }
            .filter {
                q.isBlank() || it.name.contains(q, ignoreCase = true) ||
                    it.extension.contains(q, ignoreCase = true)
            }
            .take(120)
            .toList()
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

            // Live Transfer Banner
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
                                        append(String.format(Locale.US, "%.1f MB/s", shareState.speedMBps))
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
                    isHotspotActive = shareState.isHotspotActive,
                    hotspotSsid = shareState.hotspotSsid,
                    hotspotPassword = shareState.hotspotPassword,
                    hotspotError = shareState.hotspotError,
                    history = shareState.history,
                    onToggleHotspot = ::toggleHotspot,
                    onPreviewPath = onPreviewReceivedPath
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Nearby Auto-Discovered Devices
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

                    // Manual IP Connect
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

                    // File Picker
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Select Files to Send (${selectedIds.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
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
                            modifier = Modifier.fillMaxWidth(),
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

                    items(filteredFiles, key = { it.id }) { file: ManagedFile ->
                        val checked = file.id in selectedIds
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) selectedIds.remove(file.id) else selectedIds.add(file.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (checked) selectedIds.remove(file.id) else selectedIds.add(file.id)
                                    }
                                )
                                FileTypeBadgeIcon(file = file, size = 34.dp)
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
                            }
                        }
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
    isHotspotActive: Boolean,
    hotspotSsid: String,
    hotspotPassword: String,
    hotspotError: String?,
    history: List<com.example.share.ShareTransferRecord>,
    onToggleHotspot: () -> Unit,
    onPreviewPath: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPreviewPath(rec.savedPath) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (rec.incoming) Icons.Rounded.Download else Icons.Rounded.Upload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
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
