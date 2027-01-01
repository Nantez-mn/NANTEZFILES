package com.example.ui.screens

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Xml
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Gif
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.converter.ArchiveEntryInfo
import com.example.converter.ConversionFormat
import com.example.converter.DocxBlock
import com.example.converter.LatexEngine
import com.example.converter.OoxmlBuilders
import com.example.converter.ParsedLatexDocument
import com.example.converter.PdfEngine
import com.example.converter.UniversalConverterEngine
import com.example.data.FileRepository
import com.example.model.FolderItem
import com.example.model.ManagedFile
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.FileInfoDialog
import com.example.ui.components.FileTypeBadgeIcon
import com.example.ui.components.FolderPickerTransferDialog
import com.example.ui.components.InAppMediaPlayer
import com.example.ui.components.MediaFormats
import com.example.util.FileUtils
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private sealed interface PreviewContent {
    data object Loading : PreviewContent
    data object ImagePreview : PreviewContent
    data object AudioPlayer : PreviewContent
    data object VideoPlayer : PreviewContent
    data class PdfPages(val pages: List<Bitmap>) : PreviewContent
    data class DocxBlocks(val blocks: List<DocxBlock>) : PreviewContent
    data class PptxSlides(val slides: List<OoxmlBuilders.PptxSlide>) : PreviewContent
    data class SpreadsheetGrid(val rows: List<List<String>>) : PreviewContent
    data class LatexDocument(val parsed: ParsedLatexDocument, val rawSource: String) : PreviewContent
    data class ArchiveContents(val entries: List<ArchiveEntryInfo>, val extLabel: String) : PreviewContent
    data class TextPreview(val text: String) : PreviewContent
    data class InfoOnly(val message: String) : PreviewContent
}

private val ARCHIVE_EXTS = setOf("zip", "gz", "gzip", "tgz")
private val LATEX_EXTS = setOf("tex", "ltx", "bib", "cls", "sty")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilePreviewScreen(
    file: ManagedFile,
    fileRepository: FileRepository,
    siblingPlaylist: List<ManagedFile> = emptyList(),
    onSelectSibling: (ManagedFile) -> Unit = {},
    onBack: () -> Unit,
    onConvert: (ManagedFile) -> Unit,
    onQuickConvert: (ManagedFile, ConversionFormat) -> Unit = { f, _ -> onConvert(f) },
    onSaveImageCopy: (ManagedFile, Float, Float) -> Unit = { _, _, _ -> },
    onOpenVideoCutter: (ManagedFile) -> Unit = {},
    onToggleStar: (ManagedFile) -> Unit,
    onExportDownloads: (ManagedFile) -> Unit,
    onShare: (ManagedFile) -> Unit,
    onOpenExternal: (ManagedFile) -> Unit,
    onDeleteAndExit: (ManagedFile) -> Unit,
    onCopyTo: (ManagedFile) -> Unit = {},
    onMoveTo: (ManagedFile) -> Unit = {},
    onMoveSafe: (ManagedFile) -> Unit = {},
    onEditImage: (ManagedFile) -> Unit = {},
    onTogglePin: (ManagedFile) -> Unit = {},
    listDirectories: suspend (String) -> List<FolderItem> = { emptyList() },
    onCreateFolder: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onUnzipToFolder: (ManagedFile, String) -> Unit = { f, _ -> onQuickConvert(f, ConversionFormat.UNZIP) }
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val extractScope = rememberCoroutineScope()
    val ext = file.extension.lowercase()
    val isImageFile = ext in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")
    val isVideoFile = MediaFormats.isVideo(file)
    val isArchiveFile = ext in ARCHIVE_EXTS

    var content by remember(file.id, file.lastModified) {
        mutableStateOf<PreviewContent>(
            when {
                isImageFile -> PreviewContent.ImagePreview
                isVideoFile -> PreviewContent.VideoPlayer
                MediaFormats.isAudio(file) -> PreviewContent.AudioPlayer
                else -> PreviewContent.Loading
            }
        )
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showFileInfo by remember { mutableStateOf(false) }
    var showUnzipPicker by remember { mutableStateOf(false) }
    var extractedTextDialog by remember { mutableStateOf<String?>(null) }
    var isExtractingText by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var menuInteractTick by remember { mutableIntStateOf(0) }
    var isTouchingMenu by remember { mutableStateOf(false) }
    val menuScrollState = rememberScrollState()

    var photoControlsVisible by remember { mutableStateOf(false) }
    var photoInteractTick by remember { mutableIntStateOf(0) }
    var isTouchingPhotoBar by remember { mutableStateOf(false) }
    val photoBarScrollState = rememberScrollState()
    var videoControlsVisible by remember { mutableStateOf(true) }

    val view = LocalView.current
    val isImmersiveVideo = isVideoFile && !videoControlsVisible
    val isImmersivePhoto = isImageFile && !photoControlsVisible
    val hideSystemChrome = isImmersiveVideo || isImmersivePhoto

    DisposableEffect(view, hideSystemChrome) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (hideSystemChrome) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val w = (view.context as? Activity)?.window
            if (w != null) {
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = extractedTextDialog != null || showUnzipPicker || showFileInfo || showDeleteConfirm || menuExpanded) {
        when {
            extractedTextDialog != null -> extractedTextDialog = null
            showUnzipPicker -> showUnzipPicker = false
            showFileInfo -> showFileInfo = false
            showDeleteConfirm -> showDeleteConfirm = false
            menuExpanded -> menuExpanded = false
        }
    }

    // Image live adjustments (brightness -0.5..0.5, saturation 0..2.5)
    var imageBrightness by remember(file.id) { mutableFloatStateOf(0f) }
    var imageSaturation by remember(file.id) { mutableFloatStateOf(1f) }

    // Auto-close top-right 3-dots panel after 3s idle; stay active while scrolling/touching and restart countdown when stopped
    LaunchedEffect(menuExpanded, menuInteractTick, menuScrollState.isScrollInProgress, isTouchingMenu) {
        if (menuExpanded && !menuScrollState.isScrollInProgress && !isTouchingMenu) {
            delay(3000L)
            menuExpanded = false
        }
    }

    // Auto-hide photo floating navigation bar after 2.5s idle; pauses while scrolling/touching
    LaunchedEffect(
        isImageFile,
        photoControlsVisible,
        photoInteractTick,
        photoBarScrollState.isScrollInProgress,
        isTouchingPhotoBar
    ) {
        if (isImageFile &&
            photoControlsVisible &&
            !photoBarScrollState.isScrollInProgress &&
            !isTouchingPhotoBar
        ) {
            delay(2500L)
            photoControlsVisible = false
        }
    }

    LaunchedEffect(file.id, file.lastModified) {
        content = withContext(Dispatchers.IO) {
            runCatching {
                when {
                    isImageFile -> PreviewContent.ImagePreview
                    isVideoFile -> PreviewContent.VideoPlayer
                    MediaFormats.isAudio(file) -> PreviewContent.AudioPlayer
                    ext == "pdf" || file.mimeType.equals("application/pdf", ignoreCase = true) -> {
                        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
                        val lowRam = am?.isLowRamDevice == true ||
                            (am?.memoryClass ?: 256) <= 128 ||
                            (memInfo.totalMem in 1L..(2250L * 1024L * 1024L))
                        val local = fileRepository.resolveLocalTempCopy(file)
                        val pages = PdfEngine.renderPdfToBitmaps(
                            local,
                            scale = if (lowRam) 1.0f else 1.35f,
                            maxPages = if (lowRam) 10 else 25,
                            lowRam = lowRam
                        )
                        if (pages.isEmpty()) PreviewContent.InfoOnly("No renderable PDF pages found.")
                        else PreviewContent.PdfPages(pages)
                    }
                    ext == "docx" -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        validateOfficeZipOrExplain(local, "DOCX")?.let { return@runCatching PreviewContent.InfoOnly(it) }
                        PreviewContent.DocxBlocks(OoxmlBuilders.readDocx(local))
                    }
                    ext == "odt" -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        validateOfficeZipOrExplain(local, "ODT")?.let { return@runCatching PreviewContent.InfoOnly(it) }
                        PreviewContent.DocxBlocks(readOdtBlocks(local))
                    }
                    ext == "pptx" -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        validateOfficeZipOrExplain(local, "PPTX")?.let { return@runCatching PreviewContent.InfoOnly(it) }
                        PreviewContent.PptxSlides(OoxmlBuilders.readPptx(local))
                    }
                    ext == "odp" -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        validateOfficeZipOrExplain(local, "ODP")?.let { return@runCatching PreviewContent.InfoOnly(it) }
                        PreviewContent.PptxSlides(readOdpSlides(local))
                    }
                    ext == "xlsx" -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        validateOfficeZipOrExplain(local, "XLSX")?.let { return@runCatching PreviewContent.InfoOnly(it) }
                        PreviewContent.SpreadsheetGrid(OoxmlBuilders.readXlsx(local))
                    }
                    ext == "ods" -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        validateOfficeZipOrExplain(local, "ODS")?.let { return@runCatching PreviewContent.InfoOnly(it) }
                        PreviewContent.SpreadsheetGrid(readOdsRows(local))
                    }
                    ext == "csv" || ext == "tsv" -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        val delim = if (ext == "tsv") '\t' else ','
                        val rows = local.bufferedReader().useLines { lines ->
                            lines.filter { it.isNotBlank() }
                                .take(250)
                                .map { line -> line.split(delim).map { it.trim().removeSurrounding("\"") } }
                                .toList()
                        }
                        PreviewContent.SpreadsheetGrid(rows)
                    }
                    ext in LATEX_EXTS -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        val raw = local.bufferedReader().use { reader ->
                            val buf = CharArray(48_000)
                            val count = reader.read(buf)
                            if (count > 0) String(buf, 0, count) else ""
                        }
                        PreviewContent.LatexDocument(
                            parsed = LatexEngine.parse(raw, file.name.substringBeforeLast('.')),
                            rawSource = raw
                        )
                    }
                    ext in ARCHIVE_EXTS -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        val entries = UniversalConverterEngine.inspectArchiveEntries(local)
                        PreviewContent.ArchiveContents(entries, ext.uppercase())
                    }
                    ext in setOf("txt", "md", "markdown", "json", "xml", "html", "htm", "log", "svg", "rtf") -> {
                        val local = fileRepository.resolveLocalTempCopy(file)
                        val text = local.bufferedReader().use { reader ->
                            val buf = CharArray(32_000)
                            val readCount = reader.read(buf)
                            if (readCount > 0) String(buf, 0, readCount) else ""
                        }
                        PreviewContent.TextPreview(text)
                    }
                    ext == "apk" -> PreviewContent.InfoOnly("Android Application Package (.apk). Tap Install / Update below to update or install without losing existing app data.")
                    else -> PreviewContent.InfoOnly("Preview not available for .${ext.ifBlank { "binary" }} files. Use the top-right 3-dots menu to convert or open externally.")
                }
            }.getOrElse { err ->
                PreviewContent.InfoOnly(err.message ?: "Unable to preview this file.")
            }
        }
    }

    val useTrueBlackBackdrop = isVideoFile || isImmersivePhoto
    val showTopBar = !(isVideoFile && !videoControlsVisible)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (useTrueBlackBackdrop) Color.Black else MaterialTheme.colorScheme.background)
    ) {
        Scaffold(
            containerColor = if (useTrueBlackBackdrop) Color.Black else MaterialTheme.colorScheme.background,
            topBar = {
                if (showTopBar) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = if (isVideoFile) Color.Black else MaterialTheme.colorScheme.background,
                            navigationIconContentColor = if (isVideoFile) Color.White else MaterialTheme.colorScheme.onBackground,
                            actionIconContentColor = if (isVideoFile) Color.White else MaterialTheme.colorScheme.primary
                        ),
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                            }
                        },
                        title = {},
                        actions = {
                            IconButton(
                                onClick = {
                                    menuExpanded = !menuExpanded
                                    menuInteractTick++
                                },
                                modifier = Modifier.testTag("preview_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More controls",
                                    tint = if (isVideoFile) Color.White else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            when (val state = content) {
                PreviewContent.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                PreviewContent.ImagePreview -> {
                    val colorFilter = remember(imageBrightness, imageSaturation) {
                        val satMatrix = ColorMatrix().apply { setToSaturation(imageSaturation) }
                        val b = imageBrightness * 255f
                        val brightMatrix = ColorMatrix(
                            floatArrayOf(
                                1f, 0f, 0f, 0f, b,
                                0f, 1f, 0f, 0f, b,
                                0f, 0f, 1f, 0f, b,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                        satMatrix.timesAssign(brightMatrix)
                        ColorFilter.colorMatrix(satMatrix)
                    }
                    val currentPhotoIdx = remember(file.id, siblingPlaylist) {
                        siblingPlaylist.indexOfFirst { it.id == file.id }
                    }
                    val hasPrevPhoto = currentPhotoIdx > 0
                    val hasNextPhoto = currentPhotoIdx in 0 until siblingPlaylist.lastIndex
                    val isLowRamPreview = remember(context) {
                        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                        am?.isLowRamDevice == true || (am?.memoryClass ?: 128) <= 96
                    }
                    val targetPhotoSize = remember(isLowRamPreview) {
                        val cap = if (isLowRamPreview) 1600 else 2560
                        Size(cap, cap)
                    }
                    var zoomScale by remember(file.id) { mutableFloatStateOf(1f) }
                    var panOffset by remember(file.id) { mutableStateOf(Offset.Zero) }
                    val photoGestureScope = rememberCoroutineScope()

                    fun clampPan(offset: Offset, scale: Float, widthPx: Float, heightPx: Float): Offset {
                        val maxX = ((widthPx * (scale - 1f)) / 2f).coerceAtLeast(0f)
                        val maxY = ((heightPx * (scale - 1f)) / 2f).coerceAtLeast(0f)
                        return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
                    }

                    LaunchedEffect(file.id, currentPhotoIdx, siblingPlaylist, isLowRamPreview) {
                        val loader = Coil.imageLoader(context)
                        val neighbors = if (isLowRamPreview) {
                            listOfNotNull(siblingPlaylist.getOrNull(currentPhotoIdx + 1))
                        } else {
                            listOfNotNull(
                                siblingPlaylist.getOrNull(currentPhotoIdx + 1),
                                siblingPlaylist.getOrNull(currentPhotoIdx - 1)
                            )
                        }
                        neighbors.forEach { adj ->
                            loader.enqueue(
                                ImageRequest.Builder(context)
                                    .data(FileUtils.fastDisplayUri(adj))
                                    .size(targetPhotoSize)
                                    .precision(Precision.INEXACT)
                                    .bitmapConfig(if (isLowRamPreview) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                                    .allowRgb565(isLowRamPreview)
                                    .build()
                            )
                        }
                    }

                    val photoList = remember(siblingPlaylist, file) {
                        val base = if (siblingPlaylist.isNotEmpty() && siblingPlaylist.any { it.id == file.id }) {
                            siblingPlaylist
                        } else {
                            listOf(file)
                        }
                        base.distinctBy { it.id }.ifEmpty { listOf(file) }
                    }
                    val initialPage = remember(photoList) {
                        photoList.indexOfFirst { it.id == file.id }.coerceIn(0, photoList.lastIndex.coerceAtLeast(0))
                    }
                    val pagerState = rememberPagerState(
                        initialPage = initialPage,
                        pageCount = { photoList.size.coerceAtLeast(1) }
                    )
                    val latestFileId by rememberUpdatedState(file.id)
                    val latestOnSelectSibling by rememberUpdatedState(onSelectSibling)
                    LaunchedEffect(file.id, photoList) {
                        val targetIdx = photoList.indexOfFirst { it.id == file.id }
                        if (targetIdx in photoList.indices) {
                            val clampedCurrent = pagerState.currentPage.coerceIn(0, photoList.lastIndex)
                            if (targetIdx != clampedCurrent || targetIdx != pagerState.currentPage) {
                                runCatching { pagerState.scrollToPage(targetIdx) }
                            }
                        }
                    }
                    LaunchedEffect(pagerState, photoList) {
                        snapshotFlow { pagerState.settledPage }.collect { page ->
                            if (pagerState.isScrollInProgress || page != pagerState.currentPage) return@collect
                            val settled = photoList.getOrNull(page) ?: return@collect
                            if (settled.id != latestFileId) {
                                latestOnSelectSibling(settled)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (isImmersivePhoto) Color.Black else MaterialTheme.colorScheme.background)
                            .padding(if (isImmersivePhoto) PaddingValues(0.dp) else innerPadding)
                            .clipToBounds(),
                        contentAlignment = Alignment.Center
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = if (isLowRamPreview) 0 else 1,
                            userScrollEnabled = zoomScale <= 1.05f,
                            key = { idx -> photoList.getOrNull(idx)?.id ?: "empty_$idx" },
                            modifier = Modifier.fillMaxSize()
                        ) { pageIdx ->
                            val pageFile = photoList.getOrNull(pageIdx) ?: file
                            val isCurrentPage = pageFile.id == file.id
                            val pagePhotoRequest = remember(pageFile.id, pageFile.lastModified, targetPhotoSize, isLowRamPreview) {
                                ImageRequest.Builder(context)
                                    .data(FileUtils.fastDisplayUri(pageFile))
                                    .size(targetPhotoSize)
                                    .precision(Precision.INEXACT)
                                    .bitmapConfig(if (isLowRamPreview) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                                    .allowRgb565(isLowRamPreview)
                                    .crossfade(false)
                                    .build()
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(pageFile.id, photoList, zoomScale > 1.05f) {
                                        val touchSlop = viewConfiguration.touchSlop
                                        var lastTapMs = 0L
                                        var singleTapJob: Job? = null
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                            val heightPx = size.height.toFloat().coerceAtLeast(1f)
                                            var accumDx = 0f
                                            var accumDy = 0f
                                            var moved = false
                                            var wasMultiTouch = false
                                            var didTriggerLongPress = false
                                            val longPressJob = photoGestureScope.launch {
                                                delay(1500L)
                                                if (!moved && !wasMultiTouch) {
                                                    didTriggerLongPress = true
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    isExtractingText = true
                                                    val recognized = recognizeTextFromImage(context, FileUtils.bestReadableUri(pageFile))
                                                    isExtractingText = false
                                                    if (recognized.isNotBlank()) {
                                                        extractedTextDialog = recognized
                                                    } else {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            "No readable text found in image",
                                                            android.widget.Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            }
                                            try {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val activePointers = event.changes.filter { it.pressed }
                                                    if (activePointers.size >= 2) {
                                                        wasMultiTouch = true
                                                        moved = true
                                                        longPressJob.cancel()
                                                        val zoomDelta = event.calculateZoom()
                                                        val panDelta = event.calculatePan()
                                                        val nextScale = (zoomScale * zoomDelta).coerceIn(1f, 5f)
                                                        if (nextScale <= 1.02f) {
                                                            zoomScale = 1f
                                                            panOffset = Offset.Zero
                                                        } else {
                                                            zoomScale = nextScale
                                                            panOffset = clampPan(panOffset + panDelta, nextScale, widthPx, heightPx)
                                                        }
                                                        event.changes.forEach { it.consume() }
                                                        continue
                                                    }
                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                        ?: event.changes.firstOrNull()
                                                        ?: break
                                                    if (event.changes.none { it.pressed }) {
                                                        longPressJob.cancel()
                                                        if (didTriggerLongPress) break
                                                        if (!moved && !wasMultiTouch && !change.isConsumed) {
                                                            val nowMs = System.currentTimeMillis()
                                                            if (nowMs - lastTapMs <= 280L) {
                                                                singleTapJob?.cancel()
                                                                singleTapJob = null
                                                                lastTapMs = 0L
                                                                if (zoomScale > 1.15f) {
                                                                    zoomScale = 1f
                                                                    panOffset = Offset.Zero
                                                                } else {
                                                                    zoomScale = 2.5f
                                                                    panOffset = Offset.Zero
                                                                }
                                                            } else {
                                                                lastTapMs = nowMs
                                                                singleTapJob?.cancel()
                                                                singleTapJob = photoGestureScope.launch {
                                                                    delay(240L)
                                                                    photoControlsVisible = !photoControlsVisible
                                                                    if (photoControlsVisible) photoInteractTick++
                                                                }
                                                            }
                                                        }
                                                        break
                                                    }
                                                    val delta = change.positionChange()
                                                    accumDx += delta.x
                                                    accumDy += delta.y
                                                    if (abs(accumDx) > touchSlop || abs(accumDy) > touchSlop) {
                                                        moved = true
                                                        longPressJob.cancel()
                                                    }
                                                    if (isCurrentPage && zoomScale > 1.05f && moved) {
                                                        panOffset = clampPan(panOffset + delta, zoomScale, widthPx, heightPx)
                                                        change.consume()
                                                    }
                                                }
                                            } finally {
                                                longPressJob.cancel()
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = pagePhotoRequest,
                                    contentDescription = pageFile.name,
                                    contentScale = ContentScale.Fit,
                                    filterQuality = FilterQuality.High,
                                    colorFilter = if (isCurrentPage) colorFilter else null,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            if (isCurrentPage) {
                                                scaleX = zoomScale
                                                scaleY = zoomScale
                                                translationX = panOffset.x
                                                translationY = panOffset.y
                                            }
                                        }
                                        .padding(if (isCurrentPage && zoomScale > 1.05f) 0.dp else 8.dp)
                                        .clip(RoundedCornerShape(if (isCurrentPage && zoomScale > 1.05f) 0.dp else 14.dp))
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = photoControlsVisible,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 16.dp, vertical = 18.dp)
                                .pointerInput(photoControlsVisible) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        isTouchingPhotoBar = true
                                        photoInteractTick++
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            if (ev.changes.none { it.pressed }) {
                                                isTouchingPhotoBar = false
                                                photoInteractTick++
                                                break
                                            }
                                        }
                                    }
                                }
                                .testTag("floating_photo_controls")
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = Color(0xCC161124),
                                contentColor = Color.White,
                                tonalElevation = 6.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .horizontalScroll(photoBarScrollState)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    IconButton(
                                        enabled = hasPrevPhoto,
                                        onClick = {
                                            photoInteractTick++
                                            siblingPlaylist.getOrNull(currentPhotoIdx - 1)?.let(onSelectSibling)
                                        },
                                        modifier = Modifier.testTag("photo_prev_button")
                                    ) {
                                        Icon(Icons.Rounded.SkipPrevious, "Previous photo")
                                    }

                                    if (siblingPlaylist.size > 1 && currentPhotoIdx >= 0) {
                                        Text(
                                            text = "${currentPhotoIdx + 1} / ${siblingPlaylist.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White.copy(alpha = 0.85f)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            photoInteractTick++
                                            onToggleStar(file)
                                        },
                                        modifier = Modifier.testTag("floating_love_star_button")
                                    ) {
                                        Icon(
                                            imageVector = if (file.isStarred) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = if (file.isStarred) "Remove from Favorites" else "Add to Favorites",
                                            tint = if (file.isStarred) Color(0xFFFF4F8B) else Color.White.copy(alpha = 0.80f),
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }

                                    IconButton(
                                        enabled = hasNextPhoto,
                                        onClick = {
                                            photoInteractTick++
                                            siblingPlaylist.getOrNull(currentPhotoIdx + 1)?.let(onSelectSibling)
                                        },
                                        modifier = Modifier.testTag("photo_next_button")
                                    ) {
                                        Icon(Icons.Rounded.SkipNext, "Next photo")
                                    }

                                    IconButton(
                                        onClick = {
                                            photoInteractTick++
                                            onShare(file)
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Share, "Share photo")
                                    }

                                    IconButton(
                                        onClick = {
                                            photoInteractTick++
                                            showDeleteConfirm = true
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Delete, "Delete photo", tint = Color(0xFFFF8A80))
                                    }
                                }
                            }
                        }
                    }
                }
                PreviewContent.AudioPlayer, PreviewContent.VideoPlayer -> {
                    val isVid = state is PreviewContent.VideoPlayer
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (isVid) Color.Black else MaterialTheme.colorScheme.background)
                            .padding(if (isVid && !videoControlsVisible) PaddingValues(0.dp) else innerPadding)
                    ) {
                        InAppMediaPlayer(
                            file = file,
                            isVideo = isVid,
                            playlist = siblingPlaylist,
                            onSelectTrack = onSelectSibling,
                            onConvert = { onConvert(file) },
                            onOpenExternal = { onOpenExternal(file) },
                            onToggleStar = { onToggleStar(file) },
                            onDelete = { showDeleteConfirm = true },
                            onMoveSafe = if (!file.isInSafeFolder) ({ onMoveSafe(file) }) else null,
                            onControlsVisibilityChange = if (isVid) { visible -> videoControlsVisible = visible } else null,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                is PreviewContent.PptxSlides -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(state.slides) { idx, slide ->
                            val accent = runCatching {
                                Color(android.graphics.Color.parseColor("#${slide.accentHex}"))
                            }.getOrDefault(MaterialTheme.colorScheme.primary)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f),
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White,
                                shadowElevation = 3.dp
                            ) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .background(accent)
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = slide.title,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (slide.subtitle.isNotBlank()) {
                                            Text(
                                                text = slide.subtitle,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = Color(0xFF5D5475)
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        slide.bullets.forEach { bullet ->
                                            Text(
                                                text = "•  $bullet",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color(0xFF211C2E)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Slide ${idx + 1} / ${state.slides.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF7D7496),
                                        modifier = Modifier
                                            .align(Alignment.End)
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                is PreviewContent.PdfPages -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(state.pages) { idx, bmp ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                tonalElevation = 2.dp,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.pointerInput(file.id, idx) {
                                    val touchSlop = viewConfiguration.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val longPressTriggered = withTimeoutOrNull(1500L) {
                                            while (true) {
                                                val ev = awaitPointerEvent()
                                                if (ev.changes.count { it.pressed } > 1) return@withTimeoutOrNull false
                                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                                                if (!ch.pressed) return@withTimeoutOrNull false
                                                val dist = (ch.position - down.position).getDistance()
                                                if (dist > touchSlop) return@withTimeoutOrNull false
                                            }
                                        }
                                        if (longPressTriggered == null) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            extractScope.launch {
                                                isExtractingText = true
                                                val text = withContext(Dispatchers.IO) {
                                                    val local = runCatching { fileRepository.resolveLocalTempCopy(file) }.getOrNull()
                                                    if (local != null) PdfEngine.extractPdfPageText(local, idx) else ""
                                                }
                                                isExtractingText = false
                                                if (text.isNotBlank()) {
                                                    extractedTextDialog = text
                                                } else {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "No selectable text on page ${idx + 1}",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        }
                                    }
                                }
                            ) {
                                Column {
                                    if (!bmp.isRecycled) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${idx + 1}",
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Text(
                                        text = "Page ${idx + 1} of ${state.pages.size} · Hold 1.5s to copy text",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                is PreviewContent.SpreadsheetGrid -> {
                    val hScroll = rememberScrollState()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            val maxCols = state.rows.maxOfOrNull { it.size } ?: 0
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .horizontalScroll(hScroll)
                                        .padding(8.dp)
                                ) {
                                    state.rows.forEachIndexed { rIdx, row ->
                                        Row {
                                            for (cIdx in 0 until maxCols) {
                                                val cellVal = row.getOrNull(cIdx) ?: ""
                                                val isHeader = rIdx == 0
                                                Box(
                                                    modifier = Modifier
                                                        .width(128.dp)
                                                        .border(
                                                            0.5.dp,
                                                            MaterialTheme.colorScheme.outlineVariant
                                                        )
                                                        .background(
                                                            if (isHeader) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                                            else if (rIdx % 2 == 0) MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.4f)
                                                            else MaterialTheme.colorScheme.surfaceContainerLow
                                                        )
                                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                                ) {
                                                    Text(
                                                        text = cellVal,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isHeader) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 2,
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
                is PreviewContent.DocxBlocks -> {
                    DocxBlocksLazyList(
                        blocks = state.blocks,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
                is PreviewContent.LatexDocument -> {
                    var showRaw by remember(file.id) { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = !showRaw,
                                onClick = { showRaw = false },
                                label = { Text("Rendered") }
                            )
                            FilterChip(
                                selected = showRaw,
                                onClick = { showRaw = true },
                                label = { Text("LaTeX Source") }
                            )
                        }
                        if (showRaw) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp)
                            ) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Text(
                                            text = state.rawSource,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            DocxBlocksLazyList(
                                blocks = state.parsed.blocks,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
                is PreviewContent.ArchiveContents -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.FolderZip,
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${state.extLabel} Archive · ${state.entries.size} item(s)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Inspect entries below or extract all files",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = { showUnzipPicker = true },
                                        modifier = Modifier.testTag("archive_unzip_button")
                                    ) {
                                        Icon(Icons.Rounded.Unarchive, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Unzip")
                                    }
                                }
                            }
                        }
                        if (state.entries.isEmpty()) {
                            item {
                                Text(
                                    text = "Archive is empty.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(state.entries) { entry ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (entry.isDirectory) "Folder" else FileUtils.formatFileSize(entry.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                is PreviewContent.TextPreview -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Text(
                                    text = state.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }
                is PreviewContent.InfoOnly -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        FileTypeBadgeIcon(file = file, size = 76.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(file.name, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (ext == "apk") {
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { onOpenExternal(file) },
                                modifier = Modifier.testTag("install_apk_button")
                            ) {
                                Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Install / Update App")
                            }
                        }
                    }
                }
            }
        }

        // Scrim & Floating Unified Top-Right 3-Dots Control Panel (3s auto-close + small X button)
        if (menuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { menuExpanded = false }
            )
        }

        AnimatedVisibility(
            visible = menuExpanded,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 54.dp, end = 12.dp)
                .testTag("preview_more_panel")
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .widthIn(min = 188.dp, max = 228.dp)
                    .heightIn(max = 460.dp)
                    .pointerInput(menuExpanded) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            isTouchingMenu = true
                            menuInteractTick++
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) {
                                    isTouchingMenu = false
                                    menuInteractTick++
                                    break
                                }
                            }
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { menuInteractTick++ }
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(menuScrollState)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Options",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(
                            onClick = { menuExpanded = false },
                            modifier = Modifier.testTag("preview_menu_close")
                        ) {
                            Icon(Icons.Rounded.Close, "Close menu", modifier = Modifier.size(18.dp))
                        }
                    }

                    HorizontalDivider()

                    PreviewMenuActionRow(
                        icon = Icons.Rounded.Delete,
                        label = "Delete (Move to Trash)",
                        tint = MaterialTheme.colorScheme.error,
                        testTag = "preview_menu_delete",
                        onClick = {
                            menuExpanded = false
                            showDeleteConfirm = true
                        }
                    )

                    HorizontalDivider()

                    if (isImageFile) {
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.Edit,
                            label = "Edits (Crop, Contrast, Blur, Filters…)",
                            tint = MaterialTheme.colorScheme.primary,
                            testTag = "preview_menu_image_edits",
                            onClick = {
                                menuExpanded = false
                                onEditImage(file)
                            }
                        )
                        if (ext == "gif") {
                            PreviewMenuActionRow(
                                icon = Icons.Rounded.Gif,
                                label = "Share / Add GIF to Keyboard",
                                tint = MaterialTheme.colorScheme.primary,
                                testTag = "preview_menu_gif_keyboard",
                                onClick = {
                                    menuExpanded = false
                                    FileUtils.shareGifForKeyboard(context, file)
                                    android.widget.Toast.makeText(
                                        context,
                                        "GIF link copied — share to WhatsApp or paste into Gboard!",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        }
                        PreviewMenuActionRow(
                            icon = Icons.AutoMirrored.Rounded.ExitToApp,
                            label = "Exit Image",
                            onClick = {
                                menuExpanded = false
                                onBack()
                            }
                        )
                        Text(
                            text = "Brightness (${(imageBrightness * 100).roundToInt()}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = imageBrightness,
                            onValueChange = {
                                imageBrightness = it
                                menuInteractTick++
                            },
                            valueRange = -0.5f..0.5f,
                            modifier = Modifier.testTag("image_brightness_slider")
                        )
                        Text(
                            text = "Saturation (${(imageSaturation * 100).roundToInt()}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = imageSaturation,
                            onValueChange = {
                                imageSaturation = it
                                menuInteractTick++
                            },
                            valueRange = 0f..2.5f,
                            modifier = Modifier.testTag("image_saturation_slider")
                        )
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.Save,
                            label = "Save Adjusted Copy",
                            onClick = {
                                menuExpanded = false
                                onSaveImageCopy(file, imageBrightness, imageSaturation)
                            }
                        )
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.AutoFixHigh,
                            label = "Convert to Sticker (.webp)",
                            onClick = {
                                menuExpanded = false
                                onQuickConvert(file, ConversionFormat.STICKER_WEBP)
                            }
                        )
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.Gif,
                            label = "Convert to GIF (.gif)",
                            onClick = {
                                menuExpanded = false
                                onQuickConvert(file, ConversionFormat.GIF)
                            }
                        )
                        HorizontalDivider()
                    }

                    if (isVideoFile) {
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.AutoFixHigh,
                            label = "Convert to Sticker (.webp)",
                            onClick = {
                                menuExpanded = false
                                onQuickConvert(file, ConversionFormat.STICKER_WEBP)
                            }
                        )
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.Gif,
                            label = "Convert to GIF (.gif)",
                            onClick = {
                                menuExpanded = false
                                onQuickConvert(file, ConversionFormat.GIF)
                            }
                        )
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.ContentCut,
                            label = "Video Cutter / Audio Tool",
                            onClick = {
                                menuExpanded = false
                                onOpenVideoCutter(file)
                            }
                        )
                        HorizontalDivider()
                    }

                    if (isArchiveFile) {
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.Unarchive,
                            label = "Unzip to folder…",
                            onClick = {
                                menuExpanded = false
                                showUnzipPicker = true
                            }
                        )
                    }

                    PreviewMenuActionRow(
                        icon = Icons.Rounded.SwapHoriz,
                        label = "Convert Format…",
                        onClick = {
                            menuExpanded = false
                            onConvert(file)
                        }
                    )
                    PreviewMenuActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy to folder…",
                        onClick = {
                            menuExpanded = false
                            onCopyTo(file)
                        }
                    )
                    PreviewMenuActionRow(
                        icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                        label = "Move to folder…",
                        onClick = {
                            menuExpanded = false
                            onMoveTo(file)
                        }
                    )
                    if (!file.isInSafeFolder) {
                        PreviewMenuActionRow(
                            icon = Icons.Rounded.Lock,
                            label = "Move to Safe Folder",
                            testTag = "preview_menu_move_safe",
                            onClick = {
                                menuExpanded = false
                                onMoveSafe(file)
                            }
                        )
                    }
                    PreviewMenuActionRow(
                        icon = Icons.Rounded.Download,
                        label = "Save to Downloads",
                        onClick = {
                            menuExpanded = false
                            onExportDownloads(file)
                        }
                    )
                    PreviewMenuActionRow(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        onClick = {
                            menuExpanded = false
                            onShare(file)
                        }
                    )
                    PreviewMenuActionRow(
                        icon = Icons.Rounded.OpenInNew,
                        label = "Open with External App",
                        onClick = {
                            menuExpanded = false
                            onOpenExternal(file)
                        }
                    )
                    PreviewMenuActionRow(
                        icon = Icons.Rounded.PushPin,
                        label = if (file.isPinned) "Unpin from top" else "Pin to top",
                        onClick = {
                            menuExpanded = false
                            onTogglePin(file)
                        }
                    )
                    PreviewMenuActionRow(
                        icon = if (file.isStarred) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        label = if (file.isStarred) "Remove from Favorites" else "Add to Favorites",
                        tint = if (file.isStarred) Color(0xFFFF4F8B) else MaterialTheme.colorScheme.onSurface,
                        onClick = {
                            menuExpanded = false
                            onToggleStar(file)
                        }
                    )
                    PreviewMenuActionRow(
                        icon = Icons.Rounded.Info,
                        label = "File info",
                        onClick = {
                            menuExpanded = false
                            showFileInfo = true
                        }
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        DeleteConfirmDialog(
            files = listOf(file),
            onConfirm = {
                showDeleteConfirm = false
                onDeleteAndExit(file)
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showFileInfo) {
        FileInfoDialog(
            file = file,
            onDismiss = { showFileInfo = false }
        )
    }

    if (showUnzipPicker) {
        val safeDefaultDir = file.relativePath
            .substringBeforeLast('/', "")
            .trim('/')
            .replace(Regex("^storage/emulated/\\d+/?", RegexOption.IGNORE_CASE), "")
            .trim('/')
        FolderPickerTransferDialog(
            files = listOf(file),
            isCopy = true,
            defaultRelDir = safeDefaultDir,
            titleOverride = "Unzip \"${file.name}\" to Folder",
            confirmLabelOverride = "Extract Here",
            listDirectories = listDirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { destRelDir ->
                showUnzipPicker = false
                onUnzipToFolder(file, destRelDir)
            },
            onDismiss = { showUnzipPicker = false }
        )
    }

    if (isExtractingText) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Reading text…") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    Text("Extracting text for copying…")
                }
            },
            confirmButton = {}
        )
    }

    extractedTextDialog?.let { text ->
        AlertDialog(
            onDismissRequest = { extractedTextDialog = null },
            title = { Text("Extracted Text") },
            text = {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(text))
                        android.widget.Toast.makeText(context, "Text copied", android.widget.Toast.LENGTH_SHORT).show()
                        extractedTextDialog = null
                    },
                    modifier = Modifier.testTag("copy_extracted_text_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy All")
                }
            },
            dismissButton = {
                TextButton(onClick = { extractedTextDialog = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun PreviewMenuActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = if (tint == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.primary else tint, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DocxBlocksLazyList(
    blocks: List<DocxBlock>,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(blocks) { block ->
            when (block) {
                is DocxBlock.Heading -> {
                    Text(
                        text = block.text,
                        style = when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            else -> MaterialTheme.typography.titleMedium
                        },
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                is DocxBlock.Paragraph -> {
                    val annotated = buildAnnotatedString {
                        if (block.isBullet) append("•  ")
                        block.runs.forEach { run ->
                            withStyle(
                                SpanStyle(
                                    fontWeight = if (run.bold) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                                    textDecoration = if (run.underline) TextDecoration.Underline else TextDecoration.None,
                                    fontFamily = if (run.isCode) FontFamily.Monospace else null
                                )
                            ) {
                                append(run.text)
                            }
                        }
                    }
                    Text(annotated, style = MaterialTheme.typography.bodyLarge)
                }
                is DocxBlock.Table -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            block.rows.forEachIndexed { rIdx, row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    row.forEach { cell ->
                                        Text(
                                            text = cell,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                if (rIdx < block.rows.lastIndex) HorizontalDivider()
                            }
                        }
                    }
                }
                is DocxBlock.EmbeddedImage -> {
                    val bmp = remember(block.bytes) {
                        BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size)
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Embedded image",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
                DocxBlock.PageBreak -> HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

private suspend fun recognizeTextFromImage(context: Context, uri: android.net.Uri): String {
    return runCatching {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result.text.trim())
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume("")
                    }
            }
        } finally {
            runCatching { recognizer.close() }
        }
    }.getOrDefault("")
}

private fun readOdpSlides(file: File): List<OoxmlBuilders.PptxSlide> {
    val slides = mutableListOf<OoxmlBuilders.PptxSlide>()
    runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("content.xml") ?: return emptyList()
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var inPage = false
                var inText = false
                val pageLines = mutableListOf<String>()
                val buf = StringBuilder()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            if (tag == "page") {
                                inPage = true
                                pageLines.clear()
                            } else if (inPage && (tag == "p" || tag == "h")) {
                                inText = true
                                buf.clear()
                            } else if (inText && tag == "s") {
                                buf.append(' ')
                            } else if (inText && tag == "tab") {
                                buf.append('\t')
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (inText) buf.append(parser.text.orEmpty())
                        }
                        XmlPullParser.END_TAG -> {
                            if (inText && (tag == "p" || tag == "h")) {
                                val line = buf.toString().trim()
                                if (line.isNotEmpty()) pageLines.add(line)
                                inText = false
                            } else if (tag == "page" && inPage) {
                                val slideTitle = pageLines.firstOrNull().orEmpty().ifBlank { "Slide ${slides.size + 1}" }
                                val bullets = if (pageLines.size > 1) pageLines.drop(1) else emptyList()
                                slides.add(
                                    OoxmlBuilders.PptxSlide(
                                        title = slideTitle,
                                        subtitle = "",
                                        bullets = bullets,
                                        accentHex = "0F52BA"
                                    )
                                )
                                inPage = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
    }
    return slides.ifEmpty {
        listOf(OoxmlBuilders.PptxSlide("No readable slide text", "", emptyList(), "0F52BA"))
    }
}

private fun readOdtBlocks(file: File): List<DocxBlock> {
    val blocks = mutableListOf<DocxBlock>()
    runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("content.xml") ?: return emptyList()
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var inText = false
                var isHeading = false
                var headingLevel = 1
                val buf = StringBuilder()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            if (tag == "h" || tag == "p") {
                                inText = true
                                isHeading = (tag == "h")
                                headingLevel = parser.getAttributeValue(null, "outline-level")?.toIntOrNull() ?: 1
                                buf.clear()
                            } else if (inText && tag == "s") {
                                buf.append(' ')
                            } else if (inText && tag == "tab") {
                                buf.append('\t')
                            }
                        }
                        XmlPullParser.TEXT -> if (inText) buf.append(parser.text.orEmpty())
                        XmlPullParser.END_TAG -> {
                            if (inText && (tag == "h" || tag == "p")) {
                                val text = buf.toString().trim()
                                if (text.isNotEmpty()) {
                                    if (isHeading) {
                                        blocks.add(DocxBlock.Heading(headingLevel.coerceIn(1, 3), text))
                                    } else {
                                        blocks.add(DocxBlock.Paragraph(listOf(com.example.converter.DocxRun(text))))
                                    }
                                }
                                inText = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
    }
    return blocks.ifEmpty {
        listOf(DocxBlock.Paragraph(listOf(com.example.converter.DocxRun("No readable document text found."))))
    }
}

private fun validateOfficeZipOrExplain(file: File, label: String): String? {
    if (!file.exists() || file.length() < 4L) {
        return "This $label file is empty or incomplete (${FileUtils.formatFileSize(file.length())}). Try re-downloading it or opening in an external Office app."
    }
    val header = ByteArray(8)
    val read = runCatching {
        file.inputStream().use { it.read(header) }
    }.getOrDefault(0)
    if (read < 4) {
        return "Could not read header of this $label file."
    }
    val isZip = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
        ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
            (header[2] == 0x05.toByte() && header[3] == 0x06.toByte()))
    val isOle2 = read >= 8 &&
        header[0] == 0xD0.toByte() && header[1] == 0xCF.toByte() &&
        header[2] == 0x11.toByte() && header[3] == 0xE0.toByte()
    if (isOle2) {
        return "This file uses the older binary Office 97–2003 (OLE2) format or is password-protected, even though its name ends in .$label. Tap the 3-dots menu to open it in an external Office viewer."
    }
    if (!isZip) {
        return "This .$label file isn't a valid Office archive (missing ZIP signature). It may be incomplete from a download/messaging app or encrypted — try opening it externally or re-downloading."
    }
    return runCatching {
        ZipFile(file).use { }
        null
    }.getOrElse {
        "This $label archive appears truncated or damaged (${it.message ?: "incomplete download"}). Try re-downloading it or open externally from the 3-dots menu."
    }
}

private fun readOdsRows(file: File): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("content.xml") ?: return emptyList()
            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var inRow = false
                var inCell = false
                var inText = false
                var currentRow = mutableListOf<String>()
                var cellBuf = StringBuilder()
                var repeatCount = 1
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && rows.size < 300) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            if (tag == "table-row") {
                                inRow = true
                                currentRow = mutableListOf()
                            } else if (inRow && tag == "table-cell") {
                                inCell = true
                                cellBuf.clear()
                                repeatCount = (parser.getAttributeValue(null, "number-columns-repeated")?.toIntOrNull() ?: 1).coerceIn(1, 20)
                            } else if (inCell && tag == "p") {
                                inText = true
                            }
                        }
                        XmlPullParser.TEXT -> if (inText) cellBuf.append(parser.text.orEmpty())
                        XmlPullParser.END_TAG -> {
                            if (inText && tag == "p") {
                                inText = false
                            } else if (inCell && tag == "table-cell") {
                                val cellText = cellBuf.toString().trim()
                                repeat(repeatCount) {
                                    if (currentRow.size < 32) currentRow.add(cellText)
                                }
                                inCell = false
                            } else if (inRow && tag == "table-row") {
                                while (currentRow.isNotEmpty() && currentRow.last().isEmpty()) {
                                    currentRow.removeAt(currentRow.lastIndex)
                                }
                                if (currentRow.isNotEmpty()) rows.add(currentRow)
                                inRow = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
    }
    return rows.ifEmpty { listOf(listOf("No spreadsheet cells found.")) }
}
