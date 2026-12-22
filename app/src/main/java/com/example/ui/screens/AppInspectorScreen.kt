package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.inspector.ApkFileReport
import com.example.inspector.AppInspectorEngine
import com.example.inspector.AppRiskLevel
import com.example.inspector.InstalledAppEntry
import com.example.inspector.RootStatus
import com.example.inspector.SystemFsEntry
import com.example.inspector.SystemListResult
import com.example.model.ManagedFile
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class InspectorSubTab(val label: String) {
    INSTALLED("Installed"),
    HIDDEN("Hidden & Sys"),
    APKS("APKs"),
    SYSTEM_ROOT("System / Root")
}

private enum class AppFilterMode(val label: String) {
    ALL("All"),
    HIGH_RISK("Risky"),
    USER("User"),
    SYSTEM_EXT("Sys / Ext")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppInspectorScreen(
    indexedFiles: List<ManagedFile>,
    hasMiniAudioBar: Boolean = false,
    onBack: () -> Unit,
    onOpenApkExternally: (String, String) -> Unit,
    onShareApkFile: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedTab = InspectorSubTab.entries[selectedTabIndex.coerceIn(0, InspectorSubTab.entries.lastIndex)]
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var appFilter by rememberSaveable { mutableStateOf(AppFilterMode.ALL) }
    var currentSysPath by rememberSaveable { mutableStateOf("/system_ext") }

    var isLoadingApps by remember { mutableStateOf(true) }
    var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
    var rootStatus by remember {
        mutableStateOf(
            RootStatus(null, false, false, "Checking root access…")
        )
    }
    var systemList by remember { mutableStateOf<SystemListResult?>(null) }
    var isLoadingSys by remember { mutableStateOf(false) }

    var selectedAppDetail by remember { mutableStateOf<InstalledAppEntry?>(null) }
    var activeApkReport by remember { mutableStateOf<ApkFileReport?>(null) }
    var isScanningApk by remember { mutableStateOf(false) }
    var textPreviewTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun refreshAppsAndRoot() {
        scope.launch {
            isLoadingApps = true
            val root = AppInspectorEngine.detectRootStatus()
            rootStatus = root
            installedApps = AppInspectorEngine.loadInstalledApps(context)
            isLoadingApps = false
            if (selectedTab == InspectorSubTab.SYSTEM_ROOT) {
                isLoadingSys = true
                systemList = AppInspectorEngine.listSystemDirectory(currentSysPath, root)
                isLoadingSys = false
            }
        }
    }

    fun loadSystemPath(path: String) {
        currentSysPath = path
        scope.launch {
            isLoadingSys = true
            systemList = AppInspectorEngine.listSystemDirectory(path, rootStatus)
            isLoadingSys = false
        }
    }

    fun inspectApk(path: String) {
        scope.launch {
            isScanningApk = true
            activeApkReport = AppInspectorEngine.inspectApkFile(context, path)
            isScanningApk = false
        }
    }

    LaunchedEffect(Unit) {
        refreshAppsAndRoot()
    }

    LaunchedEffect(selectedTab, rootStatus.isRootGranted) {
        if (selectedTab == InspectorSubTab.SYSTEM_ROOT) {
            loadSystemPath(currentSysPath)
        }
    }

    BackHandler(enabled = selectedTab == InspectorSubTab.SYSTEM_ROOT && currentSysPath != "/") {
        val parent = File(currentSysPath).parent?.takeIf { it.isNotBlank() } ?: "/"
        loadSystemPath(parent)
    }

    val apkFiles = remember(indexedFiles, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        indexedFiles.filter { f ->
            val ext = f.extension.lowercase(Locale.ROOT)
            val isApk = ext in setOf("apk", "apks", "xapk", "aab")
            isApk && (q.isEmpty() || f.name.lowercase(Locale.ROOT).contains(q) || f.parentFolder.lowercase(Locale.ROOT).contains(q))
        }.sortedByDescending { it.lastModified }
    }

    val hiddenAndSysApps = remember(installedApps, searchQuery, appFilter) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        installedApps.filter { app ->
            val baseMatch = app.isHiddenApp || app.isPrivilegedOrExt || app.isSystemApp || !app.isEnabled
            val filterMatch = when (appFilter) {
                AppFilterMode.ALL -> baseMatch
                AppFilterMode.HIGH_RISK -> baseMatch && app.riskLevel != AppRiskLevel.SAFE
                AppFilterMode.USER -> !app.isSystemApp && app.isHiddenApp
                AppFilterMode.SYSTEM_EXT -> app.isPrivilegedOrExt || app.sourceDir.startsWith("/system_ext")
            }
            val queryMatch = q.isEmpty() ||
                app.appName.lowercase(Locale.ROOT).contains(q) ||
                app.packageName.lowercase(Locale.ROOT).contains(q) ||
                app.sourceDir.lowercase(Locale.ROOT).contains(q)
            filterMatch && queryMatch
        }
    }

    val filteredInstalled = remember(installedApps, searchQuery, appFilter) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        installedApps.filter { app ->
            val filterMatch = when (appFilter) {
                AppFilterMode.ALL -> true
                AppFilterMode.HIGH_RISK -> app.riskLevel != AppRiskLevel.SAFE
                AppFilterMode.USER -> !app.isSystemApp
                AppFilterMode.SYSTEM_EXT -> app.isPrivilegedOrExt || app.sourceDir.startsWith("/system_ext")
            }
            val queryMatch = q.isEmpty() ||
                app.appName.lowercase(Locale.ROOT).contains(q) ||
                app.packageName.lowercase(Locale.ROOT).contains(q)
            filterMatch && queryMatch
        }
    }

    val riskyCount = remember(installedApps) {
        installedApps.count { it.riskLevel == AppRiskLevel.HIGH }
    }
    val hiddenStealthCount = remember(installedApps) {
        installedApps.count { !it.isSystemApp && !it.hasLauncherIcon }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("app_inspector_back")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Apps & System",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = "${installedApps.size} apps · $hiddenStealthCount stealth · $riskyCount high-risk",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (riskyCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (rootStatus.isRootGranted) Color(0xFF2AB37A).copy(alpha = 0.2f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { refreshAppsAndRoot() }
                        .testTag("root_status_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (rootStatus.isRootGranted) Icons.Rounded.Shield else Icons.Rounded.Terminal,
                            contentDescription = "Root status",
                            tint = if (rootStatus.isRootGranted) Color(0xFF2AB37A) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (rootStatus.isRootGranted) "ROOT" else "STD",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (rootStatus.isRootGranted) Color(0xFF2AB37A) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { refreshAppsAndRoot() }, modifier = Modifier.testTag("app_inspector_refresh")) {
                    Icon(Icons.Rounded.Refresh, "Refresh apps and root check")
                }
            }

            // Sub-tabs
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 12.dp,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                InspectorSubTab.entries.forEachIndexed { idx, tab ->
                    val badgeCount = when (tab) {
                        InspectorSubTab.INSTALLED -> installedApps.size
                        InspectorSubTab.HIDDEN -> hiddenAndSysApps.size
                        InspectorSubTab.APKS -> apkFiles.size
                        InspectorSubTab.SYSTEM_ROOT -> systemList?.entries?.size ?: 0
                    }
                    Tab(
                        selected = selectedTabIndex == idx,
                        onClick = { selectedTabIndex = idx },
                        modifier = Modifier.testTag("inspector_tab_${tab.name.lowercase()}"),
                        text = {
                            Text(
                                text = if (badgeCount > 0) "${tab.label} ($badgeCount)" else tab.label,
                                fontWeight = if (selectedTabIndex == idx) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            // Search Pill
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = when (selectedTab) {
                                    InspectorSubTab.APKS -> "Search APKs on storage…"
                                    InspectorSubTab.SYSTEM_ROOT -> "Filter current system folder…"
                                    else -> "Search app name, package, or path…"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("app_inspector_search")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }

            // Filter Chips (Installed / Hidden) OR Partition Quick-Jump (System / Root)
            if (selectedTab == InspectorSubTab.INSTALLED || selectedTab == InspectorSubTab.HIDDEN) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    items(AppFilterMode.entries) { mode ->
                        FilterChip(
                            selected = appFilter == mode,
                            onClick = { appFilter = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
            } else if (selectedTab == InspectorSubTab.SYSTEM_ROOT) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    items(AppInspectorEngine.quickPartitionRoots) { rootPath ->
                        FilterChip(
                            selected = currentSysPath == rootPath,
                            onClick = { loadSystemPath(rootPath) },
                            label = { Text(rootPath, fontFamily = FontFamily.Monospace) }
                        )
                    }
                }
            }

            // Main Content Area
            PullToRefreshBox(
                isRefreshing = isLoadingApps || isLoadingSys,
                onRefresh = {
                    if (selectedTab == InspectorSubTab.SYSTEM_ROOT) loadSystemPath(currentSysPath)
                    else refreshAppsAndRoot()
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val bottomPad = if (hasMiniAudioBar) 104.dp else 28.dp
                when (selectedTab) {
                    InspectorSubTab.INSTALLED -> AppListContent(
                        apps = filteredInstalled,
                        isLoading = isLoadingApps,
                        bottomPadding = bottomPad,
                        emptyTitle = "No apps matched",
                        emptySubtitle = "Try clearing filters or pull down to refresh packages.",
                        onSelectApp = { selectedAppDetail = it }
                    )

                    InspectorSubTab.HIDDEN -> AppListContent(
                        apps = hiddenAndSysApps,
                        isLoading = isLoadingApps,
                        bottomPadding = bottomPad,
                        emptyTitle = "No hidden or system apps found",
                        emptySubtitle = "Pull down to scan launcherless, disabled, and /system_ext packages.",
                        onSelectApp = { selectedAppDetail = it },
                        headerHint = "Shows stealth (no-launcher) user apps, disabled apps, and privileged /system/priv-app & /system_ext packages."
                    )

                    InspectorSubTab.APKS -> ApkStorageListContent(
                        apkFiles = apkFiles,
                        bottomPadding = bottomPad,
                        onInspectApk = { inspectApk(it.id) }
                    )

                    InspectorSubTab.SYSTEM_ROOT -> SystemRootBrowserContent(
                        currentPath = currentSysPath,
                        rootStatus = rootStatus,
                        listResult = systemList,
                        isLoading = isLoadingSys,
                        filterQuery = searchQuery,
                        bottomPadding = bottomPad,
                        onNavigateUp = {
                            val parent = File(currentSysPath).parent?.takeIf { it.isNotBlank() } ?: "/"
                            loadSystemPath(parent)
                        },
                        onOpenDir = { loadSystemPath(it) },
                        onOpenApk = { inspectApk(it) },
                        onPreviewText = { path ->
                            scope.launch {
                                val text = AppInspectorEngine.readSystemTextPreview(path, rootStatus)
                                textPreviewTarget = path to text
                            }
                        }
                    )
                }
            }
        }
    }

    if (isScanningApk) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Text("Analyzing APK structure & risks…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    selectedAppDetail?.let { app ->
        AppSecurityDetailSheet(
            app = app,
            onDismiss = { selectedAppDetail = null },
            onInspectApkPath = { path ->
                selectedAppDetail = null
                inspectApk(path)
            },
            onShareApkPath = { path, name ->
                onShareApkFile(path, name)
            },
            onJumpToSourceDir = { dir ->
                selectedAppDetail = null
                selectedTabIndex = InspectorSubTab.SYSTEM_ROOT.ordinal
                loadSystemPath(dir)
            }
        )
    }

    activeApkReport?.let { report ->
        ApkSecurityDetailSheet(
            report = report,
            onDismiss = { activeApkReport = null },
            onInstallApk = { path ->
                activeApkReport = null
                onOpenApkExternally(path, report.fileName)
            },
            onShareApk = { path, name ->
                onShareApkFile(path, name)
            }
        )
    }

    textPreviewTarget?.let { (path, content) ->
        SystemTextPreviewDialog(
            path = path,
            content = content,
            onDismiss = { textPreviewTarget = null }
        )
    }
}

@Composable
private fun AppListContent(
    apps: List<InstalledAppEntry>,
    isLoading: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    emptyTitle: String,
    emptySubtitle: String,
    onSelectApp: (InstalledAppEntry) -> Unit,
    headerHint: String? = null
) {
    if (isLoading && apps.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (apps.isEmpty()) {
        EmptyInspectorHint(emptyTitle, emptySubtitle)
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (headerHint != null) {
            item(key = "hint_banner", contentType = "banner") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.VisibilityOff, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = headerHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
        items(apps, key = { it.packageName }, contentType = { "app_row" }) { app ->
            InstalledAppRow(app = app, onClick = { onSelectApp(app) })
        }
    }
}

@Composable
private fun InstalledAppRow(
    app: InstalledAppEntry,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIconAvatar(packageName = app.packageName, label = app.appName, sizeDp = 44)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!app.hasLauncherIcon && !app.isSystemApp) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "HIDDEN",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    } else if (app.isPrivilegedOrExt) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "EXT/PRIV",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "v${app.versionName} · ${FileUtils.formatFileSize(app.apkSizeBytes)} · ${if (app.isSystemApp) "System" else "User"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
            if (app.riskLevel != AppRiskLevel.SAFE) {
                RiskLevelBadge(app.riskLevel, app.riskScore)
            } else {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = "Inspect app",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ApkStorageListContent(
    apkFiles: List<ManagedFile>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onInspectApk: (ManagedFile) -> Unit
) {
    if (apkFiles.isEmpty()) {
        EmptyInspectorHint(
            "No APK files found",
            "Downloaded .apk, .apks, .xapk, and .aab files appear here automatically for deep malware & permission scanning."
        )
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(apkFiles, key = { it.id }, contentType = { "apk_row" }) { apk ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onInspectApk(apk) },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF2AB37A).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Android, null, tint = Color(0xFF2AB37A), modifier = Modifier.size(24.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = apk.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${FileUtils.formatFileSize(apk.sizeBytes)} · ${apk.parentFolder} · Tap to scan",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Rounded.Security, "Scan APK", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SystemRootBrowserContent(
    currentPath: String,
    rootStatus: RootStatus,
    listResult: SystemListResult?,
    isLoading: Boolean,
    filterQuery: String,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onNavigateUp: () -> Unit,
    onOpenDir: (String) -> Unit,
    onOpenApk: (String) -> Unit,
    onPreviewText: (String) -> Unit
) {
    val filteredEntries = remember(listResult, filterQuery) {
        val q = filterQuery.trim().lowercase(Locale.ROOT)
        listResult?.entries.orEmpty().filter {
            q.isEmpty() || it.name.lowercase(Locale.ROOT).contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Root status + current path bar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = if (rootStatus.isRootGranted) Icons.Rounded.Shield else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (rootStatus.isRootGranted) Color(0xFF2AB37A) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = rootStatus.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentPath != "/") {
                        IconButton(onClick = onNavigateUp) {
                            Icon(Icons.Rounded.ArrowUpward, "Parent folder", modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        text = currentPath,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                    )
                    if (listResult?.usedRoot == true) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF2AB37A).copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "su",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2AB37A),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return
        }

        if (filteredEntries.isEmpty()) {
            EmptyInspectorHint(
                title = if (listResult?.accessDenied == true) "Protected Path" else "Empty Folder",
                subtitle = listResult?.message ?: "No matching entries inside $currentPath."
            )
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filteredEntries, key = { it.fullPath }, contentType = { "sys_entry" }) { entry ->
                SystemEntryRow(
                    entry = entry,
                    onClick = {
                        when {
                            entry.isDirectory -> onOpenDir(entry.fullPath)
                            entry.isApk -> onOpenApk(entry.fullPath)
                            else -> onPreviewText(entry.fullPath)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SystemEntryRow(
    entry: SystemFsEntry,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val iconTint = when {
                entry.isDirectory -> MaterialTheme.colorScheme.primary
                entry.isApk -> Color(0xFF2AB37A)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Icon(
                imageVector = when {
                    entry.isDirectory -> Icons.Rounded.Folder
                    entry.isApk -> Icons.Rounded.Android
                    else -> Icons.Rounded.InsertDriveFile
                },
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (entry.isDirectory || entry.isApk) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (entry.isHidden) {
                        Text(
                            text = "DOT",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF59E0B),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = buildString {
                        append(entry.permissions)
                        append(" · ")
                        append(entry.ownerGroup)
                        if (!entry.isDirectory && entry.sizeBytes > 0L) {
                            append(" · ")
                            append(FileUtils.formatFileSize(entry.sizeBytes))
                        }
                        if (entry.isSymlink) append(" · symlink")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (entry.isApk) {
                Icon(Icons.Rounded.Security, "Scan APK", tint = Color(0xFF2AB37A), modifier = Modifier.size(18.dp))
            } else if (entry.isDirectory) {
                Icon(Icons.Rounded.ChevronRight, "Open folder", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun AppIconAvatar(
    packageName: String,
    label: String,
    sizeDp: Int = 44
) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = packageName) {
        value = withContext(Dispatchers.IO) {
            AppInspectorEngine.getAppIconBitmap(context, packageName)
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = label,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Android,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size((sizeDp * 0.56f).dp)
            )
        }
    }
}

@Composable
private fun EmptyInspectorHint(title: String, subtitle: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            }
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
