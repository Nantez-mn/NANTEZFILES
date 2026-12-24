package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.WifiTethering
import com.example.media.AudioPlaybackController
import com.example.media.AudioPlaybackState
import com.example.ui.components.FolderPickerTransferDialog
import com.example.ui.components.MediaFormats
import com.example.ui.components.SafeFolderPinPromptDialog
import com.example.ui.components.ThemeColorPickerDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.ui.components.ShareMethodDialog
import kotlinx.coroutines.delay
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.model.FileCategory
import com.example.model.ManagedFile
import com.example.ui.screens.AppInspectorScreen
import com.example.ui.screens.BrowserScope
import com.example.ui.screens.ConverterHubScreen
import com.example.ui.screens.DocumentEditorScreen
import com.example.ui.screens.DocumentViewerHubScreen
import com.example.ui.screens.EditorKind
import com.example.ui.screens.FileBrowserScreen
import com.example.ui.screens.FilePreviewScreen
import com.example.ui.screens.FilesHomeScreen
import com.example.ui.screens.ImageEditorModal
import com.example.ui.screens.MediaStudioHubScreen
import com.example.ui.screens.NantezShareScreen
import com.example.ui.screens.SafeFolderScreen
import com.example.ui.screens.TrashScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.VioletFilesTheme
import com.example.util.FileUtils
import com.example.util.StoragePermissions
import kotlinx.coroutines.launch

private const val ROUTE_HOME = "home"
private const val ROUTE_BROWSER = "browser/{scopeKey}"
private const val ROUTE_SAFE = "safe"
private const val ROUTE_CONVERTER = "converter"
private const val ROUTE_MEDIA_STUDIO = "media_studio"
private const val ROUTE_TRASH = "trash"
private const val ROUTE_PREVIEW = "preview"
private const val ROUTE_DOC_VIEWER = "doc_viewer"
private const val ROUTE_EDITOR = "editor"
private const val ROUTE_APP_INSPECTOR = "app_inspector"
private const val ROUTE_FILE_SHARE = "file_share"

@Composable
fun VioletFilesApp(
    viewModel: FilesViewModel,
    openAudioPlayerSignal: Int = 0,
    openAudioCategorySignal: Int = 0,
    externalViewUri: Uri? = null,
    externalViewMime: String? = null,
    externalViewSignal: Int = 0
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val conversionState by viewModel.conversionState.collectAsStateWithLifecycle()
    val mediaStudioState by viewModel.mediaStudioState.collectAsStateWithLifecycle()
    val audioState by AudioPlaybackController.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var previewTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var activePreviewSortScopeKey by rememberSaveable { mutableStateOf("HOME") }
    var previewSessionPlaylist by remember { mutableStateOf<List<ManagedFile>>(emptyList()) }
    var recentlyDeletedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingInternalRelDir by remember { mutableStateOf<String?>(null) }
    var mediaStudioInitialCutFile by remember { mutableStateOf<ManagedFile?>(null) }
    var editorTargetFileId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorNewKind by rememberSaveable { mutableStateOf<EditorKind?>(null) }
    var editorTemplateId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingTransferDialog by remember { mutableStateOf<Pair<List<ManagedFile>, Boolean>?>(null) }
    var pendingMoveToSafeFiles by remember { mutableStateOf<List<ManagedFile>?>(null) }
    var pendingShareMethodFiles by remember { mutableStateOf<List<ManagedFile>?>(null) }
    var pendingWifiShareIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var showThemeColorPicker by remember { mutableStateOf(false) }
    var imageEditTarget by remember { mutableStateOf<ManagedFile?>(null) }
    var externalOpenedFile by remember { mutableStateOf<ManagedFile?>(null) }
    var promptedOnStartup by rememberSaveable { mutableStateOf(false) }
    var promptedRuntimeMedia by rememberSaveable { mutableStateOf(false) }
    var isBatteryUnrestricted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            } else true
        )
    }

    fun refreshBatteryOptimizationState() {
        isBatteryUnrestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } else true
    }

    fun requestBatteryExemption(silentIfAllowed: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isIgnoringBatteryOptimizations(context.packageName) == true) {
            isBatteryUnrestricted = true
            if (!silentIfAllowed) {
                Toast.makeText(context, "Background battery run is already Unrestricted", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(directIntent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.onFailure {
                Toast.makeText(context, "Open Settings > Battery to set Unrestricted", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Android 11+ All Files Access (MANAGE_EXTERNAL_STORAGE) Settings launcher
    val manageAllFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onResumeCheckPermission()
    }

    // Runtime media & legacy storage permissions launcher (Android 7-16)
    val runtimeMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onResumeCheckPermission()
    }

    fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                manageAllFilesLauncher.launch(StoragePermissions.createAllFilesAccessIntent(context))
            }.onFailure {
                Toast.makeText(context, "Unable to open All Files Access settings", Toast.LENGTH_SHORT).show()
            }
        } else {
            runtimeMediaLauncher.launch(StoragePermissions.runtimeMediaPermissions())
        }
    }

    // Request MANAGE_EXTERNAL_STORAGE (or runtime media permissions on Android <11) on startup
    LaunchedEffect(Unit) {
        if (!promptedOnStartup && !StoragePermissions.hasAllFilesAccess(context)) {
            promptedOnStartup = true
            requestAllFilesAccess()
        } else if (!StoragePermissions.hasMediaAccess(context) && !promptedRuntimeMedia) {
            promptedRuntimeMedia = true
            runtimeMediaLauncher.launch(StoragePermissions.runtimeMediaPermissions())
        }
    }

    // Re-check All Files Access & Media access whenever returning from Settings or permission modal
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResumeCheckPermission()
                refreshBatteryOptimizationState()
                if (promptedOnStartup && !promptedRuntimeMedia && !StoragePermissions.hasMediaAccess(context)) {
                    promptedRuntimeMedia = true
                    runtimeMediaLauncher.launch(StoragePermissions.runtimeMediaPermissions())
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Silent background delta refresh every 30 seconds while app is resumed
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(30_000L)
                if (StoragePermissions.hasAllFilesAccess(context) || StoragePermissions.hasMediaAccess(context)) {
                    viewModel.performQuickTabRefresh(silent = true)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            scope.launch {
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    LaunchedEffect(snackbarHostState.currentSnackbarData) {
        val current = snackbarHostState.currentSnackbarData
        if (current != null) {
            kotlinx.coroutines.delay(1800L)
            current.dismiss()
        }
    }

    fun openExternal(file: ManagedFile) {
        FileUtils.openExternally(context, file).onFailure {
            Toast.makeText(context, "No external app found to open ${file.extension.uppercase()}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFiles(files: List<ManagedFile>) {
        if (files.isEmpty()) return
        pendingShareMethodFiles = files
    }

    fun shareFile(file: ManagedFile) {
        shareFiles(listOf(file))
    }

    fun navigateToPreview(file: ManagedFile) {
        previewSessionPlaylist = emptyList()
        previewTargetId = file.id
        navController.navigate(ROUTE_PREVIEW)
    }

    fun openUnzippedFolder(relDir: String) {
        pendingInternalRelDir = relDir.trim().trim('/')
        navController.navigate("browser/INTERNAL") {
            launchSingleTop = true
        }
    }

    LaunchedEffect(openAudioPlayerSignal) {
        if (openAudioPlayerSignal > 0) {
            val activeAudio = AudioPlaybackController.state.value.currentFile
            if (activeAudio != null && currentRoute != ROUTE_PREVIEW) {
                previewTargetId = activeAudio.id
                navController.navigate(ROUTE_PREVIEW)
            }
        }
    }

    LaunchedEffect(openAudioCategorySignal) {
        if (openAudioCategorySignal > 0) {
            navController.navigate("browser/AUDIO") {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(externalViewSignal) {
        val uri = externalViewUri
        if (externalViewSignal > 0 && uri != null) {
            val resolved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                FileUtils.resolveManagedFileFromUri(context, uri, externalViewMime, uiState.files)
            }
            if (resolved != null) {
                externalOpenedFile = resolved
                if (MediaFormats.isAudio(resolved)) {
                    val queue = uiState.files.filter { MediaFormats.isAudio(it) }
                    val effectiveQueue = if (queue.any { it.id == resolved.id }) queue else listOf(resolved) + queue
                    AudioPlaybackController.playAudio(context, resolved, effectiveQueue, "All Tracks")
                }
                previewTargetId = resolved.id
                if (currentRoute != ROUTE_PREVIEW) {
                    navController.navigate(ROUTE_PREVIEW)
                }
            }
        }
    }

    LaunchedEffect(audioState.isPlaying) {
        if (audioState.isPlaying && !isBatteryUnrestricted) {
            val uiPrefs = context.getSharedPreferences("nantez_ui_prefs", Context.MODE_PRIVATE)
            if (!uiPrefs.getBoolean("prompted_battery_opt_once", false)) {
                uiPrefs.edit().putBoolean("prompted_battery_opt_once", true).apply()
                requestBatteryExemption(silentIfAllowed = true)
            }
        }
    }

    LaunchedEffect(audioState.currentFile?.id, currentRoute) {
        val activeMedia = audioState.currentFile
        if (currentRoute == ROUTE_PREVIEW &&
            activeMedia != null &&
            activeMedia.id !in recentlyDeletedIds &&
            previewTargetId != activeMedia.id
        ) {
            val curId = previewTargetId
            val curPreview = if (curId != null) {
                (previewSessionPlaylist + uiState.files + uiState.safeFiles + conversionState.latestOutputs + listOfNotNull(mediaStudioState.latestOutput))
                    .firstOrNull { it.id == curId }
            } else null
            // Only let background player auto-advance when the user is already viewing audio/video
            if (curPreview != null && (MediaFormats.isAudio(curPreview) || MediaFormats.isVideo(curPreview)) && !audioState.isVideo) {
                if (MediaFormats.isAudio(curPreview)) {
                    previewTargetId = activeMedia.id
                }
            }
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute != null && currentRoute != ROUTE_PREVIEW) {
            AudioPlaybackController.onLeftPreviewRoute()
        }
    }

    fun navigateToConverter(file: ManagedFile?) {
        viewModel.selectFileForConverter(file)
        navController.navigate(ROUTE_CONVERTER)
    }

    fun navigateToEditor(
        file: ManagedFile? = null,
        newKind: EditorKind? = null,
        templateId: String? = null
    ) {
        editorTargetFileId = file?.id
        editorNewKind = newKind
        editorTemplateId = templateId
        navController.navigate(ROUTE_EDITOR)
    }

    VioletFilesTheme(
        themeMode = uiState.themeMode,
        customAccentArgb = uiState.customAccentArgb
    ) {
        BackHandler(enabled = drawerState.isOpen) {
            scope.launch { drawerState.close() }
        }
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 24.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text(
                                text = "NANTEZFILES",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "File Manager, Viewer, Editors & Converter",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        NavigationDrawerItem(
                            label = { Text("Browse Home") },
                            icon = { Icon(Icons.Rounded.Home, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.popBackStack(ROUTE_HOME, inclusive = false)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("Universal Converter") },
                            icon = { Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.primary) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToConverter(null)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("Media & Output Studio") },
                            icon = { Icon(Icons.Rounded.MovieCreation, null, tint = MaterialTheme.colorScheme.primary) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                mediaStudioInitialCutFile = null
                                navController.navigate(ROUTE_MEDIA_STUDIO)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("Internal Storage") },
                            icon = { Icon(Icons.Rounded.PhoneAndroid, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate("browser/INTERNAL")
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("Apps, APKs & System") },
                            icon = { Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary) },
                            selected = currentRoute == ROUTE_APP_INSPECTOR,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate(ROUTE_APP_INSPECTOR)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_app_inspector")
                        )
                        NavigationDrawerItem(
                            label = { Text("Starred") },
                            icon = { Icon(Icons.Rounded.Star, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate("browser/STARRED")
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("Folders") },
                            icon = { Icon(Icons.Rounded.Folder, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate("browser/INTERNAL")
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_folders_item")
                        )
                        NavigationDrawerItem(
                            label = { Text("File Share (Fast Wi-Fi)") },
                            icon = { Icon(Icons.Rounded.WifiTethering, null, tint = MaterialTheme.colorScheme.primary) },
                            selected = currentRoute == ROUTE_FILE_SHARE,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate(ROUTE_FILE_SHARE)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_file_share_item")
                        )
                        NavigationDrawerItem(
                            label = { Text("Trash") },
                            badge = if (uiState.trashItems.isNotEmpty()) {
                                { Text("${uiState.trashItems.size}") }
                            } else null,
                            icon = { Icon(Icons.Rounded.DeleteOutline, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate(ROUTE_TRASH)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_trash_item")
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        Text(
                            text = "Document Viewer & Editors",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("Document Viewer (All Docs)") },
                            icon = { Icon(Icons.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navController.navigate(ROUTE_DOC_VIEWER)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_doc_viewer")
                        )
                        NavigationDrawerItem(
                            label = { Text("Document Editors Hub") },
                            icon = { Icon(Icons.Rounded.EditNote, null, tint = MaterialTheme.colorScheme.primary) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToEditor(null, null)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_editors_hub")
                        )
                        NavigationDrawerItem(
                            label = { Text("Word Editor (.docx)") },
                            icon = { Icon(Icons.Rounded.Description, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToEditor(null, EditorKind.WORD)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_word_editor")
                        )
                        NavigationDrawerItem(
                            label = { Text("PDF Editor (.pdf)") },
                            icon = { Icon(Icons.Rounded.PictureAsPdf, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToEditor(null, EditorKind.PDF)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_pdf_editor")
                        )
                        NavigationDrawerItem(
                            label = { Text("Excel & Sheet Editor") },
                            icon = { Icon(Icons.Rounded.TableChart, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToEditor(null, EditorKind.EXCEL)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_excel_editor")
                        )
                        NavigationDrawerItem(
                            label = { Text("Slides Editor (.pptx)") },
                            icon = { Icon(Icons.Rounded.Slideshow, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToEditor(null, EditorKind.SLIDES, "pptx_pitch")
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_slides_editor")
                        )
                        NavigationDrawerItem(
                            label = { Text("TeXmaker LaTeX (.tex)") },
                            icon = { Icon(Icons.Rounded.Code, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                navigateToEditor(null, EditorKind.LATEX, "latex_article")
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_latex_editor")
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        if (!uiState.hasAllFilesAccess) {
                            NavigationDrawerItem(
                                label = { Text("Grant All Files Access") },
                                icon = { Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary) },
                                selected = false,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    requestAllFilesAccess()
                                },
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }

                        NavigationDrawerItem(
                            label = { Text("Refresh Storage Index") },
                            icon = { Icon(Icons.Rounded.Refresh, null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                viewModel.performManualScan()
                            },
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        NavigationDrawerItem(
                            label = { Text("Allow Background Battery Run") },
                            badge = {
                                Text(
                                    text = if (isBatteryUnrestricted) "Allowed" else "Restricted",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isBatteryUnrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            icon = { Icon(Icons.Rounded.BatteryChargingFull, null, tint = MaterialTheme.colorScheme.primary) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                requestBatteryExemption(silentIfAllowed = false)
                            },
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .testTag("drawer_battery_unrestricted")
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                            Text(
                                text = "Theme",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = uiState.themeMode == mode,
                                        onClick = { viewModel.setThemeMode(mode) },
                                        label = { Text(mode.label) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = when (mode) {
                                                    AppThemeMode.DARK -> Icons.Rounded.DarkMode
                                                    AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                                    AppThemeMode.SYSTEM -> Icons.Rounded.SettingsBrightness
                                                },
                                                contentDescription = null
                                            )
                                        }
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            val activeSwatch = uiState.customAccentArgb?.let(::Color) ?: MaterialTheme.colorScheme.primary
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        scope.launch { drawerState.close() }
                                        showThemeColorPicker = true
                                    }
                                    .testTag("drawer_theme_color_button")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Palette,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Color Wheel & Theme",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (uiState.customAccentArgb != null) "Custom accent active" else "Default violet palette",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(activeSwatch)
                                            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "FileObserver & MediaStore ContentObserver sync single-item additions & deletes instantaneously.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) {
            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
            ) { outerPadding ->
                Box(modifier = Modifier.fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    modifier = Modifier.padding(bottom = 0.dp),
                    enterTransition = {
                        fadeIn(animationSpec = tween(110, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessHigh
                                ),
                                initialOffsetX = { it / 14 }
                            )
                    },
                    exitTransition = {
                        fadeOut(animationSpec = tween(90, easing = FastOutSlowInEasing))
                    },
                    popEnterTransition = {
                        fadeIn(animationSpec = tween(100, easing = FastOutSlowInEasing))
                    },
                    popExitTransition = {
                        fadeOut(animationSpec = tween(90, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessHigh
                                ),
                                targetOffsetX = { it / 14 }
                            )
                    }
                ) {
                    composable(ROUTE_HOME) {
                        LaunchedEffect(Unit) {
                            activePreviewSortScopeKey = "HOME"
                        }
                        FilesHomeScreen(
                            uiState = uiState,
                            onOpenDrawer = { scope.launch { drawerState.open() } },
                            onSearchQueryChange = viewModel::setSearchQuery,
                            onCycleTheme = viewModel::cycleThemeMode,
                            onManualRescan = { viewModel.performQuickTabRefresh() },
                            onRequestAllFilesAccess = ::requestAllFilesAccess,
                            onOpenRecentAll = { navController.navigate("browser/RECENT") },
                            onOpenCategory = { cat ->
                                if (cat == FileCategory.ARCHIVES) {
                                    navigateToConverter(null)
                                } else {
                                    navController.navigate("browser/${cat.name}")
                                }
                            },
                            onOpenStarred = { navController.navigate("browser/STARRED") },
                            onOpenSafeFolder = { navController.navigate("browser/INTERNAL") },
                            onOpenInternalStorage = { navController.navigate("browser/INTERNAL") },
                            onOpenConverterHub = { navigateToConverter(null) },
                            onOpenMediaStudio = {
                                mediaStudioInitialCutFile = null
                                navController.navigate(ROUTE_MEDIA_STUDIO)
                            },
                            onToggleSelect = viewModel::toggleSelection,
                            onClearSelection = viewModel::clearSelection,
                            onSelectAll = viewModel::selectAll,
                            onDeleteFiles = viewModel::deleteFiles,
                            onPreviewFile = ::navigateToPreview,
                            onEditFile = { file -> navigateToEditor(file, null) },
                            onOpenCreateHub = { navigateToEditor(null, null) },
                            onConvertFile = ::navigateToConverter,
                            onToggleStar = viewModel::toggleStar,
                            onRenameFile = viewModel::renameFile,
                            onMoveSafe = { file -> pendingMoveToSafeFiles = listOf(file) },
                            onBatchMoveSafe = { files -> pendingMoveToSafeFiles = files },
                            onExportDownloads = viewModel::exportToDownloads,
                            onShareFile = ::shareFile,
                            onShareFiles = ::shareFiles,
                            onOpenExternal = ::openExternal,
                            onDeleteFile = { viewModel.deleteFiles(listOf(it)) },
                            onCreateQuickDoc = { name, body -> viewModel.createQuickDocument(name, body) },
                            hasMiniAudioBar = audioState.currentFile != null,
                            activeAudioId = audioState.currentFile?.id,
                            isAudioPlaying = audioState.isPlaying,
                            onPlayAudio = { file, queue ->
                                AudioPlaybackController.playAudio(context, file, queue, "All Tracks")
                            },
                            onCopyTo = { file -> pendingTransferDialog = listOf(file) to true },
                            onMoveTo = { file -> pendingTransferDialog = listOf(file) to false },
                            onBatchCopyTo = { files -> pendingTransferDialog = files to true },
                            onBatchMoveTo = { files -> pendingTransferDialog = files to false },
                            onEditImage = { file -> imageEditTarget = file },
                            onTogglePin = viewModel::togglePin,
                            onOpenAppInspector = { navController.navigate(ROUTE_APP_INSPECTOR) },
                            onOpenFileShare = { navController.navigate(ROUTE_FILE_SHARE) }
                        )
                    }

                    composable(
                        route = ROUTE_BROWSER,
                        arguments = listOf(navArgument("scopeKey") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val key = backStackEntry.arguments?.getString("scopeKey") ?: "RECENT"
                        LaunchedEffect(key) {
                            activePreviewSortScopeKey = key
                        }
                        val browserScope = when (key) {
                            "RECENT" -> BrowserScope.RecentAll
                            "STARRED" -> BrowserScope.Starred
                            "INTERNAL" -> BrowserScope.InternalStorage
                            else -> runCatching { BrowserScope.Category(FileCategory.valueOf(key)) }
                                .getOrDefault(BrowserScope.RecentAll)
                        }
                        val currentScopeSort = uiState.sortForScope(key)
                        FileBrowserScreen(
                            scope = browserScope,
                            uiState = uiState,
                            currentSortOption = currentScopeSort,
                            listDirectories = viewModel::listInternalDirectoriesAsync,
                            onBack = {
                                viewModel.clearSelection()
                                navController.popBackStack()
                            },
                            onOpenSecretSafe = { navController.navigate(ROUTE_SAFE) },
                            onSortChange = { opt -> viewModel.setSortOption(opt, key) },
                            onToggleSelect = viewModel::toggleSelection,
                            onSelectAll = viewModel::selectAll,
                            onClearSelection = viewModel::clearSelection,
                            onManualRescan = { viewModel.performQuickTabRefresh() },
                            onCreateFolder = viewModel::createSubfolder,
                            onPreviewFile = ::navigateToPreview,
                            onEditFile = { file -> navigateToEditor(file, null) },
                            onConvertFile = ::navigateToConverter,
                            onBatchImagesToPdf = { imgs ->
                                viewModel.selectBatchForConverter(imgs)
                                navController.navigate(ROUTE_CONVERTER)
                            },
                            onBatchZip = { items ->
                                viewModel.selectBatchForConverter(items)
                                navController.navigate(ROUTE_CONVERTER)
                            },
                            onToggleStar = viewModel::toggleStar,
                            onRenameFile = viewModel::renameFile,
                            onMoveSafe = { file -> pendingMoveToSafeFiles = listOf(file) },
                            onMoveSafeFiles = { files -> pendingMoveToSafeFiles = files },
                            onExportDownloads = viewModel::exportToDownloads,
                            onShareFile = ::shareFile,
                            onShareFiles = ::shareFiles,
                            onOpenExternal = ::openExternal,
                            onDeleteFiles = viewModel::deleteFiles,
                            activeAudioId = audioState.currentFile?.id,
                            isAudioPlaying = audioState.isPlaying,
                            onPlayAudioWithQueue = { file, queue, queueTitle ->
                                AudioPlaybackController.playAudio(context, file, queue, queueTitle)
                            },
                            onCreatePlaylist = viewModel::createPlaylist,
                            onRenamePlaylist = viewModel::renamePlaylist,
                            onDeletePlaylist = viewModel::deletePlaylist,
                            onAddTracksToPlaylist = viewModel::addTracksToPlaylist,
                            onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                            onMoveFilesToFolder = viewModel::moveFilesToFolder,
                            onCopyFilesToFolder = viewModel::copyFilesToFolder,
                            initialIsGrid = viewModel.getPersistedGridMode(
                                key,
                                browserScope is BrowserScope.Category &&
                                    (browserScope.category == FileCategory.VIDEOS || browserScope.category == FileCategory.IMAGES)
                            ),
                            onGridModeChange = { isGrid -> viewModel.setPersistedGridMode(key, isGrid) },
                            onEditImage = { file -> imageEditTarget = file },
                            onTogglePin = viewModel::togglePin,
                            initialRelDir = if (browserScope is BrowserScope.InternalStorage) pendingInternalRelDir else null,
                            onConsumeInitialRelDir = { pendingInternalRelDir = null },
                            latestConversionTimestamp = conversionState.latestOutputs.maxOfOrNull { it.lastModified } ?: 0L
                        )
                    }

                    composable(ROUTE_SAFE) {
                        SafeFolderScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            onSetupPin = viewModel::setupSafePin,
                            onUnlockWithPin = viewModel::unlockSafeFolder,
                            onLockNow = viewModel::lockSafeFolder,
                            onPreviewFile = ::navigateToPreview,
                            onEditFile = { file -> navigateToEditor(file, null) },
                            onConvertFile = ::navigateToConverter,
                            onToggleStar = viewModel::toggleStar,
                            onRenameFile = viewModel::renameFile,
                            onRestoreFromSafe = viewModel::removeFromSafeFolder,
                            onExportDownloads = viewModel::exportToDownloads,
                            onShareFile = ::shareFile,
                            onOpenExternal = ::openExternal,
                            onDeleteFiles = viewModel::deleteFiles,
                            onCopyTo = { file -> pendingTransferDialog = listOf(file) to true },
                            onMoveTo = { file -> pendingTransferDialog = listOf(file) to false }
                        )
                    }

                    composable(ROUTE_TRASH) {
                        TrashScreen(
                            trashItems = uiState.trashItems,
                            onBack = { navController.popBackStack() },
                            onRestoreItems = viewModel::restoreTrashItems,
                            onDeletePermanently = viewModel::deleteTrashPermanently,
                            onEmptyTrash = viewModel::emptyTrash
                        )
                    }

                    composable(ROUTE_MEDIA_STUDIO) {
                        MediaStudioHubScreen(
                            filesUiState = uiState,
                            studioState = mediaStudioState,
                            mediaToolsEngine = viewModel.mediaToolsEngine,
                            initialVideoForCut = mediaStudioInitialCutFile,
                            onBack = {
                                mediaStudioInitialCutFile = null
                                navController.popBackStack()
                            },
                            onOpenDocumentConverter = { navigateToConverter(null) },
                            onRunVideoToAudio = viewModel::runVideoToAudio,
                            onRunAudioTrimAdvanced = viewModel::runAudioTrimAdvanced,
                            onRunVideoTrimAdvanced = viewModel::runVideoTrimAdvanced,
                            onRunMediaTrimOrCrop = viewModel::runMediaTrimOrCrop,
                            onRunMediaSpeed = viewModel::runMediaSpeed,
                            onRunVideoCompress = viewModel::runVideoCompress,
                            onRunMediaMerge = viewModel::runMediaMerge,
                            onRunSetRingtone = viewModel::runSetRingtone,
                            onRunResizeVideo = viewModel::runResizeVideo,
                            onRunBlurVideo = viewModel::runBlurVideo,
                            onRunVideoFilter = viewModel::runVideoFilter,
                            onRunAdjustVideo = viewModel::runAdjustVideo,
                            onRunFlipRotateVideo = viewModel::runFlipRotateVideo,
                            onRunReverseVideo = viewModel::runReverseVideo,
                            onRunVideoToGif = viewModel::runVideoToGif,
                            onRunVideoToImages = viewModel::runVideoToImages,
                            onRunSplitVideo = viewModel::runSplitVideo,
                            onRunLoopVideo = viewModel::runLoopVideo,
                            onRunAddMusicToVideo = viewModel::runAddMusicToVideo,
                            onOpenUniversalConvertForFile = { f -> navigateToConverter(f) },
                            onPreviewOutput = ::navigateToPreview,
                            onShareFile = ::shareFile,
                            onExportDownloads = viewModel::exportToDownloads,
                            onDismissWriteSettings = viewModel::dismissWriteSettingsNotice
                        )
                    }

                    composable(ROUTE_CONVERTER) {
                        ConverterHubScreen(
                            filesUiState = uiState,
                            conversionState = conversionState,
                            onBack = { navController.popBackStack() },
                            onSelectSource = viewModel::selectFileForConverter,
                            onSelectBatch = viewModel::selectBatchForConverter,
                            onRunConversion = { src, fmt, mode, qual, relDir, onUnzip ->
                                viewModel.runSingleConversion(src, fmt, mode, qual, relDir, onUnzip)
                            },
                            onRunBatchImagesToPdf = viewModel::runBatchImagesToPdf,
                            onRunMergePdfs = viewModel::runMergePdfs,
                            onRunBatchZip = { srcs, outName, relDir ->
                                viewModel.runBatchZip(srcs, outName, relDir)
                            },
                            onPreviewOutput = ::navigateToPreview,
                            onOpenExternal = ::openExternal,
                            onExportDownloads = viewModel::exportToDownloads,
                            onShareFile = ::shareFile,
                            onOpenConvertedFiles = { navController.navigate("browser/ARCHIVES") },
                            listDirectories = viewModel::listInternalDirectoriesAsync,
                            onCreateFolder = viewModel::createSubfolder,
                            onOpenUnzippedFolder = ::openUnzippedFolder
                        )
                    }

                    composable(ROUTE_APP_INSPECTOR) {
                        AppInspectorScreen(
                            indexedFiles = uiState.files,
                            hasMiniAudioBar = audioState.currentFile != null,
                            onBack = { navController.popBackStack() },
                            onOpenApkExternally = { path, name ->
                                val f = java.io.File(path)
                                val fake = ManagedFile(
                                    id = path,
                                    name = name,
                                    extension = FileUtils.getExtension(name).ifBlank { "apk" },
                                    mimeType = "application/vnd.android.package-archive",
                                    sizeBytes = runCatching { f.length() }.getOrDefault(0L),
                                    lastModified = runCatching { f.lastModified() }.getOrDefault(0L),
                                    uriString = "file://$path",
                                    mediaContentUri = "",
                                    parentFolder = f.parentFile?.name ?: "System",
                                    relativePath = path,
                                    category = FileCategory.DOWNLOADS,
                                    origin = com.example.model.FileOrigin.EXTERNAL_STORAGE,
                                    sourceTag = "APK"
                                )
                                openExternal(fake)
                            },
                            onShareApkFile = { path, name ->
                                val f = java.io.File(path)
                                val fake = ManagedFile(
                                    id = path,
                                    name = name,
                                    extension = FileUtils.getExtension(name).ifBlank { "apk" },
                                    mimeType = "application/vnd.android.package-archive",
                                    sizeBytes = runCatching { f.length() }.getOrDefault(0L),
                                    lastModified = runCatching { f.lastModified() }.getOrDefault(0L),
                                    uriString = "file://$path",
                                    mediaContentUri = "",
                                    parentFolder = f.parentFile?.name ?: "System",
                                    relativePath = path,
                                    category = FileCategory.DOWNLOADS,
                                    origin = com.example.model.FileOrigin.EXTERNAL_STORAGE,
                                    sourceTag = "APK"
                                )
                                shareFile(fake)
                            }
                        )
                    }

                    composable(ROUTE_FILE_SHARE) {
                        NantezShareScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            preselectedFileIds = pendingWifiShareIds,
                            onConsumePreselected = { pendingWifiShareIds = emptyList() },
                            onFileReceived = { savedFile ->
                                viewModel.fileRepository.upsertSingleFileFromPath(savedFile)
                            },
                            onPreviewReceivedPath = { path ->
                                val f = java.io.File(path)
                                if (f.exists()) {
                                    val ext = FileUtils.getExtension(f.name)
                                    val mime = FileUtils.inferMimeType(f.name)
                                    val parentName = f.parentFile?.name ?: "NantezReceived"
                                    val mf = ManagedFile(
                                        id = f.absolutePath,
                                        name = f.name,
                                        extension = ext,
                                        mimeType = mime,
                                        sizeBytes = f.length(),
                                        lastModified = f.lastModified(),
                                        uriString = "file://${f.absolutePath}",
                                        mediaContentUri = "",
                                        parentFolder = parentName,
                                        relativePath = f.absolutePath,
                                        category = FileUtils.classifyCategory(ext, mime, parentName),
                                        origin = com.example.model.FileOrigin.EXTERNAL_STORAGE,
                                        sourceTag = "Shared"
                                    )
                                    navigateToPreview(mf)
                                }
                            }
                        )
                    }

                    composable(ROUTE_DOC_VIEWER) {
                        DocumentViewerHubScreen(
                            uiState = uiState,
                            onBack = { navController.popBackStack() },
                            onOpenViewer = ::navigateToPreview,
                            onOpenEditor = { file -> navigateToEditor(file, null) },
                            onOpenNewEditor = { ext ->
                                val kind = when (ext.lowercase()) {
                                    "pdf" -> EditorKind.PDF
                                    "docx", "doc" -> EditorKind.WORD
                                    "xlsx", "csv", "tsv" -> EditorKind.EXCEL
                                    "pptx", "ppt" -> EditorKind.SLIDES
                                    "tex", "ltx" -> EditorKind.LATEX
                                    else -> EditorKind.TEXT
                                }
                                navigateToEditor(null, kind)
                            }
                        )
                    }

                    composable(ROUTE_EDITOR) {
                        val target = editorTargetFileId?.let { id ->
                            (uiState.files + uiState.safeFiles + conversionState.latestOutputs)
                                .firstOrNull { it.id == id }
                        }
                        DocumentEditorScreen(
                            uiState = uiState,
                            initialFile = target,
                            initialNewKind = editorNewKind,
                            initialTemplateId = editorTemplateId,
                            fileRepository = viewModel.fileRepository,
                            onBack = { navController.popBackStack() },
                            onSelectFileToEdit = { file ->
                                editorTargetFileId = file.id
                                editorNewKind = null
                                editorTemplateId = null
                            },
                            onStartNewDocument = { kind, tplId ->
                                editorTargetFileId = null
                                editorNewKind = kind
                                editorTemplateId = tplId
                            },
                            onSwitchToHub = {
                                editorTargetFileId = null
                                editorNewKind = null
                                editorTemplateId = null
                            },
                            onSavedFile = { savedFile, message ->
                                viewModel.registerEditedFile(savedFile, message)
                                editorTargetFileId = savedFile.absolutePath
                                editorTemplateId = null
                            }
                        )
                    }

                    composable(ROUTE_PREVIEW) {
                        val allCombined = (uiState.files +
                            uiState.safeFiles +
                            conversionState.latestOutputs +
                            listOfNotNull(mediaStudioState.latestOutput, audioState.currentFile, externalOpenedFile) +
                            previewSessionPlaylist)
                            .filterNot { it.id in recentlyDeletedIds }
                        val latestById = remember(uiState.files, uiState.safeFiles, conversionState.latestOutputs) {
                            (uiState.files + uiState.safeFiles + conversionState.latestOutputs).associateBy { it.id }
                        }
                        val targetRaw = allCombined.firstOrNull { it.id == previewTargetId }
                            ?: previewSessionPlaylist.firstOrNull { it.id !in recentlyDeletedIds }
                        if (targetRaw == null) {
                            LaunchedEffect(Unit) {
                                previewSessionPlaylist = emptyList()
                                navController.popBackStack()
                            }
                        } else {
                            val target = latestById[targetRaw.id] ?: targetRaw
                            val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
                            val previewSort = uiState.sortForScope(activePreviewSortScopeKey)
                            val computedPlaylist = remember(
                                target.id,
                                uiState.files,
                                uiState.safeFiles,
                                audioState.currentFile?.id,
                                audioState.playlist,
                                previewSort,
                                uiState.randomSeed,
                                recentlyDeletedIds
                            ) {
                                val base = when {
                                    target.isInSafeFolder -> uiState.safeFiles
                                    MediaFormats.isAudio(target) -> {
                                        if (audioState.currentFile?.id == target.id && audioState.playlist.size > 1) {
                                            audioState.playlist
                                        } else {
                                            FilesViewModel.sortFiles(
                                                uiState.files.filter { MediaFormats.isAudio(it) },
                                                previewSort,
                                                uiState.randomSeed
                                            )
                                        }
                                    }
                                    MediaFormats.isVideo(target) -> {
                                        if (audioState.isVideo && audioState.currentFile?.id == target.id && audioState.playlist.isNotEmpty()) {
                                            audioState.playlist
                                        } else {
                                            FilesViewModel.sortFiles(
                                                uiState.files.filter { MediaFormats.isVideo(it) },
                                                previewSort,
                                                uiState.randomSeed
                                            )
                                        }
                                    }
                                    target.category == FileCategory.IMAGES || target.extension.lowercase() in imageExtensions -> {
                                        FilesViewModel.sortFiles(
                                            uiState.files.filter {
                                                it.category == FileCategory.IMAGES || it.extension.lowercase() in imageExtensions
                                            },
                                            previewSort,
                                            uiState.randomSeed
                                        )
                                    }
                                    else -> FilesViewModel.sortFiles(
                                        uiState.files.filter { it.category == target.category },
                                        previewSort,
                                        uiState.randomSeed
                                    )
                                }
                                base.filterNot { it.id in recentlyDeletedIds }
                            }
                            LaunchedEffect(computedPlaylist) {
                                if ((previewSessionPlaylist.isEmpty() || previewSessionPlaylist.size <= 1) && computedPlaylist.size > previewSessionPlaylist.size) {
                                    previewSessionPlaylist = computedPlaylist
                                }
                            }
                            val playlist = remember(previewSessionPlaylist, computedPlaylist, latestById, recentlyDeletedIds) {
                                val source = if (previewSessionPlaylist.isNotEmpty()) previewSessionPlaylist else computedPlaylist
                                source
                                    .filterNot { it.id in recentlyDeletedIds }
                                    .map { latestById[it.id] ?: it }
                            }
                            FilePreviewScreen(
                                file = target,
                                fileRepository = viewModel.fileRepository,
                                siblingPlaylist = playlist,
                                onSelectSibling = { next ->
                                    if (next.id !in recentlyDeletedIds) {
                                        previewTargetId = next.id
                                    }
                                },
                                onBack = {
                                    previewSessionPlaylist = emptyList()
                                    navController.popBackStack()
                                },
                                onEdit = { f -> navigateToEditor(f, null) },
                                onConvert = ::navigateToConverter,
                                onQuickConvert = { f, fmt -> viewModel.runSingleConversion(f, fmt) },
                                onSaveImageCopy = { f, b, s -> viewModel.saveAdjustedImage(f, b, s) },
                                onOpenVideoCutter = { f ->
                                    mediaStudioInitialCutFile = f
                                    navController.navigate(ROUTE_MEDIA_STUDIO)
                                },
                                onToggleStar = viewModel::toggleStar,
                                onTogglePin = viewModel::togglePin,
                                onExportDownloads = viewModel::exportToDownloads,
                                onShare = ::shareFile,
                                onOpenExternal = ::openExternal,
                                onDeleteAndExit = { f ->
                                    val nextSibling = pickSiblingAfterDelete(playlist, f.id)
                                    recentlyDeletedIds = recentlyDeletedIds + f.id
                                    previewSessionPlaylist = playlist.filterNot { it.id == f.id }
                                    // Detach audio/video controller if deleting the currently active track.
                                    if (audioState.currentFile?.id == f.id) {
                                        if (nextSibling != null && (MediaFormats.isVideo(nextSibling) || MediaFormats.isAudio(nextSibling))) {
                                            previewTargetId = nextSibling.id
                                        } else {
                                            AudioPlaybackController.stopAndDismiss()
                                        }
                                    }
                                    if (nextSibling != null) {
                                        previewTargetId = nextSibling.id
                                    } else {
                                        previewTargetId = null
                                        previewSessionPlaylist = emptyList()
                                        navController.popBackStack()
                                    }
                                    viewModel.deleteFiles(listOf(f))
                                },
                                onCopyTo = { f -> pendingTransferDialog = listOf(f) to true },
                                onMoveTo = { f -> pendingTransferDialog = listOf(f) to false },
                                onMoveSafe = { f -> pendingMoveToSafeFiles = listOf(f) },
                                onEditImage = { f -> imageEditTarget = f },
                                listDirectories = viewModel::listInternalDirectoriesAsync,
                                onCreateFolder = viewModel::createSubfolder,
                                onUnzipToFolder = { archiveFile, destRelDir ->
                                    viewModel.runSingleConversion(
                                        source = archiveFile,
                                        target = com.example.converter.ConversionFormat.UNZIP,
                                        targetRelativeDir = destRelDir,
                                        onUnzippedRelDir = ::openUnzippedFolder
                                    )
                                }
                            )
                        }
                    }
                }

                // Persistent Background Audio Mini-Player Bar when playing/paused outside Full Player
                val showMiniPlayer = audioState.currentFile != null && currentRoute != ROUTE_PREVIEW
                AnimatedVisibility(
                    visible = showMiniPlayer,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    val activeAudio = audioState.currentFile
                    if (activeAudio != null) {
                        MiniAudioPlayerBar(
                            state = audioState,
                            onOpenPlayer = { navigateToPreview(activeAudio) },
                            onPrevious = { AudioPlaybackController.playPrevious() },
                            onTogglePlay = { AudioPlaybackController.togglePlayPause() },
                            onNext = { AudioPlaybackController.playNext() },
                            onDismiss = { AudioPlaybackController.stopAndDismiss() }
                        )
                    }
                }

                if (false) Spacer(Modifier.height(outerPadding.calculateBottomPadding()))
                }
            }
        }

        pendingTransferDialog?.let { (filesToTransfer, isCopy) ->
            FolderPickerTransferDialog(
                files = filesToTransfer,
                isCopy = isCopy,
                listDirectories = viewModel::listInternalDirectoriesAsync,
                onCreateFolder = viewModel::createSubfolder,
                onConfirm = { destRelDir ->
                    if (isCopy) viewModel.copyFilesToFolder(filesToTransfer, destRelDir)
                    else viewModel.moveFilesToFolder(filesToTransfer, destRelDir)
                    pendingTransferDialog = null
                },
                onDismiss = { pendingTransferDialog = null }
            )
        }

        pendingShareMethodFiles?.let { shareTargets ->
            ShareMethodDialog(
                files = shareTargets,
                onDismiss = { pendingShareMethodFiles = null },
                onSystemShare = {
                    pendingShareMethodFiles = null
                    FileUtils.shareFiles(context, shareTargets).onFailure {
                        Toast.makeText(
                            context,
                            if (shareTargets.size == 1) "Unable to share ${shareTargets.first().name}"
                            else "Unable to share ${shareTargets.size} files",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onWifiShare = {
                    pendingWifiShareIds = shareTargets.map { it.id }
                    pendingShareMethodFiles = null
                    viewModel.clearSelection()
                    navController.navigate(ROUTE_FILE_SHARE) {
                        launchSingleTop = true
                    }
                }
            )
        }

        imageEditTarget?.let { targetImg ->
            ImageEditorModal(
                file = targetImg,
                onSave = { f, b, c, s, blur, filter, crop, cropRectNorm, rot, fh, fv ->
                    viewModel.runSaveEditedImage(
                        file = f,
                        brightness = b,
                        contrast = c,
                        saturation = s,
                        blurLevel = blur,
                        filterPreset = filter,
                        cropAspectRatio = crop,
                        cropRectNorm = cropRectNorm,
                        rotationDegrees = rot,
                        flipH = fh,
                        flipV = fv,
                        onDone = { imageEditTarget = null }
                    )
                },
                onDismiss = { imageEditTarget = null }
            )
        }

        pendingMoveToSafeFiles?.let { safeTargets ->
            SafeFolderPinPromptDialog(
                files = safeTargets,
                hasSafePin = uiState.hasSafePin,
                onVerifyPin = viewModel::unlockSafeFolder,
                onSetupPinAndMove = { pin ->
                    viewModel.setupSafePinAndMove(pin, safeTargets)
                    pendingMoveToSafeFiles = null
                },
                onVerifiedMove = {
                    viewModel.moveFilesToSafeFolder(safeTargets)
                    pendingMoveToSafeFiles = null
                },
                onDismiss = { pendingMoveToSafeFiles = null }
            )
        }

        if (showThemeColorPicker) {
            ThemeColorPickerDialog(
                currentAccentArgb = uiState.customAccentArgb,
                onApply = { argb ->
                    viewModel.setCustomAccentArgb(argb)
                    showThemeColorPicker = false
                },
                onDismiss = { showThemeColorPicker = false }
            )
        }
    }
}

internal fun pickSiblingAfterDelete(
    playlist: List<ManagedFile>,
    deletedId: String
): ManagedFile? {
    val remaining = playlist.filter { it.id != deletedId }
    if (remaining.isEmpty()) return null
    val idx = playlist.indexOfFirst { it.id == deletedId }
    return if (idx >= 0) {
        playlist.getOrNull(idx + 1)?.takeIf { it.id != deletedId }
            ?: playlist.getOrNull(idx - 1)?.takeIf { it.id != deletedId }
            ?: remaining.firstOrNull()
    } else {
        remaining.firstOrNull()
    }
}

@Composable
private fun MiniAudioPlayerBar(
    state: AudioPlaybackState,
    onOpenPlayer: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit
) {
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenPlayer)
            .testTag("mini_audio_player_bar"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 8.dp,
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { progress },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val art = state.albumArt
                if (art != null) {
                    Image(
                        bitmap = art.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.tertiary
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title.ifBlank { state.currentFile?.name ?: "Playing Media" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.artist.ifBlank {
                            when {
                                state.isVideo && state.isPlaying -> "Playing Video"
                                state.isVideo -> "Paused Video"
                                state.isPlaying -> "Playing Audio"
                                else -> "Paused"
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onPrevious, modifier = Modifier.testTag("mini_player_prev")) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous track")
                }
                IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("mini_player_toggle")) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.testTag("mini_player_next")) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next track")
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("mini_player_close")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Stop background audio")
                }
            }
        }
    }
}
