package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.converter.MediaToolsEngine
import com.example.model.ManagedFile
import kotlin.math.abs
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class ImageEditTab(val label: String) {
    ADJUST("Adjust"),
    FILTER("Filters"),
    CROP("Crop"),
    BLUR("Blur"),
    TRANSFORM("Rotate")
}

private enum class ImageFilterPreset(val key: String, val label: String) {
    NONE("NONE", "Original"),
    GRAYSCALE("GRAYSCALE", "Grey"),
    DARK("DARK", "Dark"),
    CONTRAST("CONTRAST", "Contrast"),
    VIVID("VIVID", "Vivid"),
    WARM("WARM", "Warm"),
    COOL("COOL", "Cool"),
    VINTAGE("VINTAGE", "Vintage")
}

private enum class ImageCropPreset(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    MANUAL("Manual", -1f),
    SQUARE("1:1", 1f),
    PORTRAIT("4:5", 4f / 5f),
    WIDE("16:9", 16f / 9f),
    STORY("9:16", 9f / 16f)
}

private enum class CropDragHandle {
    NONE, TL, TR, BL, BR, TOP, BOTTOM, LEFT, RIGHT, MOVE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageEditorModal(
    file: ManagedFile,
    onSave: (
        file: ManagedFile,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        blurLevel: Int,
        filterPreset: String,
        cropAspectRatio: Float?,
        cropRectNorm: MediaToolsEngine.CropRectNorm?,
        rotationDegrees: Float,
        flipH: Boolean,
        flipV: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(ImageEditTab.FILTER) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var blurLevel by remember { mutableIntStateOf(0) }
    var selectedFilter by remember { mutableStateOf(ImageFilterPreset.NONE) }
    var selectedCrop by remember { mutableStateOf(ImageCropPreset.ORIGINAL) }
    var cropL by remember { mutableFloatStateOf(0f) }
    var cropT by remember { mutableFloatStateOf(0f) }
    var cropR by remember { mutableFloatStateOf(1f) }
    var cropB by remember { mutableFloatStateOf(1f) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }
    var flipH by remember { mutableStateOf(false) }
    var flipV by remember { mutableStateOf(false) }
    var showBefore by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    var previewBmp by remember(file.id) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(file.id) { mutableStateOf(true) }

    val isLowRam = remember(context) {
        val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val memInfo = android.app.ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        am?.isLowRamDevice == true ||
            (am?.memoryClass ?: 256) <= 128 ||
            (memInfo.totalMem in 1L..(2300L * 1024L * 1024L)) ||
            Runtime.getRuntime().availableProcessors() <= 4
    }

    LaunchedEffect(file.id) {
        isLoading = true
        val bmp = withContext(Dispatchers.IO) {
            decodeBoundedPreviewBitmap(context, file, maxDim = if (isLowRam) 680 else 960)
        }
        previewBmp = bmp
        isLoading = false
    }

    DisposableEffect(file.id) {
        onDispose {
            val b = previewBmp
            previewBmp = null
            if (b != null && !b.isRecycled) b.recycle()
        }
    }

    val liveColorFilter = remember(showBefore, selectedFilter, brightness, contrast, saturation) {
        if (showBefore) null
        else ColorFilter.colorMatrix(buildComposeImageMatrix(brightness, contrast, saturation, selectedFilter))
    }

    fun snapCropToRatio(ratio: Float?) {
        if (ratio == null) {
            cropL = 0f; cropT = 0f; cropR = 1f; cropB = 1f
            return
        }
        val bmp = previewBmp ?: return
        val swapped = ((rotationDeg.toInt() % 180) != 0)
        val effW = (if (swapped) bmp.height else bmp.width).toFloat().coerceAtLeast(1f)
        val effH = (if (swapped) bmp.width else bmp.height).toFloat().coerceAtLeast(1f)
        val imgAspect = effW / effH
        if (imgAspect > ratio) {
            val normW = (ratio / imgAspect).coerceIn(0.1f, 1f)
            val padX = (1f - normW) / 2f
            cropL = padX; cropR = 1f - padX; cropT = 0f; cropB = 1f
        } else {
            val normH = (imgAspect / ratio).coerceIn(0.1f, 1f)
            val padY = (1f - normH) / 2f
            cropL = 0f; cropR = 1f; cropT = padY; cropB = 1f - padY
        }
    }

    fun resetAll() {
        brightness = 0f
        contrast = 1f
        saturation = 1f
        blurLevel = 0
        selectedFilter = ImageFilterPreset.NONE
        selectedCrop = ImageCropPreset.ORIGINAL
        cropL = 0f; cropT = 0f; cropR = 1f; cropB = 1f
        rotationDeg = 0f
        flipH = false
        flipV = false
        showBefore = false
    }

    BackHandler(enabled = !isSaving) { onDismiss() }

    // Inline full-screen overlay instead of Dialog so bottom controls stay pinned above the nav bar on One UI.
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(enabled = false) {},
        color = MaterialTheme.colorScheme.background
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    navigationIcon = {
                        IconButton(onClick = onDismiss, enabled = !isSaving) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close editor")
                        }
                    },
                    title = {
                        Column {
                            Text("Edits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                file.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = ::resetAll, enabled = !isSaving) {
                            Icon(Icons.Rounded.Refresh, "Reset edits")
                        }
                        Button(
                            onClick = {
                                isSaving = true
                                val normRect = MediaToolsEngine.CropRectNorm(cropL, cropT, cropR, cropB)
                                    .takeIf { !it.isFullFrame() }
                                onSave(
                                    file,
                                    brightness,
                                    contrast,
                                    saturation,
                                    blurLevel,
                                    selectedFilter.key,
                                    null,
                                    normRect,
                                    rotationDeg,
                                    flipH,
                                    flipV
                                )
                            },
                            enabled = !isSaving && previewBmp != null,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("image_editor_save_button")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isSaving) "Saving…" else "Save")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Live Preview Stage with Before/After toggle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0E0A18)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBmp
                    if (isLoading) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    } else if (bmp != null) {
                        val blurDp = if (showBefore) 0.dp else (blurLevel * 2).dp
                        val cropActive = !showBefore && (
                            activeTab == ImageEditTab.CROP ||
                                cropL > 0.005f || cropT > 0.005f || cropR < 0.995f || cropB < 0.995f
                            )
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val swapped = ((rotationDeg.toInt() % 180) != 0)
                            val effW = (if (swapped) bmp.height else bmp.width).toFloat().coerceAtLeast(1f)
                            val effH = (if (swapped) bmp.width else bmp.height).toFloat().coerceAtLeast(1f)
                            val imgAspect = effW / effH
                            val cw = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                            val ch = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                            val (dispW, dispH) = if (cw / ch > imgAspect) {
                                (ch * imgAspect) to ch
                            } else {
                                cw to (cw / imgAspect)
                            }
                            val imgLeft = (cw - dispW) / 2f
                            val imgTop = (ch - dispH) / 2f

                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Editing ${file.name}",
                                contentScale = ContentScale.Fit,
                                colorFilter = liveColorFilter,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier)
                                    .graphicsLayer {
                                        rotationZ = if (showBefore) 0f else rotationDeg
                                        scaleX = if (!showBefore && flipH) -1f else 1f
                                        scaleY = if (!showBefore && flipV) -1f else 1f
                                    }
                            )

                            if (cropActive) {
                                var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (activeTab == ImageEditTab.CROP) {
                                                Modifier.pointerInput(imgLeft, imgTop, dispW, dispH) {
                                                    val grabPx = 34.dp.toPx()
                                                    detectDragGestures(
                                                        onDragStart = { start ->
                                                            val bl = imgLeft + cropL * dispW
                                                            val bt = imgTop + cropT * dispH
                                                            val br = imgLeft + cropR * dispW
                                                            val bb = imgTop + cropB * dispH
                                                            val nearL = abs(start.x - bl) <= grabPx
                                                            val nearR = abs(start.x - br) <= grabPx
                                                            val nearT = abs(start.y - bt) <= grabPx
                                                            val nearB = abs(start.y - bb) <= grabPx
                                                            val insideX = start.x in bl..br
                                                            val insideY = start.y in bt..bb
                                                            activeHandle = when {
                                                                nearL && nearT -> CropDragHandle.TL
                                                                nearR && nearT -> CropDragHandle.TR
                                                                nearL && nearB -> CropDragHandle.BL
                                                                nearR && nearB -> CropDragHandle.BR
                                                                nearL && insideY -> CropDragHandle.LEFT
                                                                nearR && insideY -> CropDragHandle.RIGHT
                                                                nearT && insideX -> CropDragHandle.TOP
                                                                nearB && insideX -> CropDragHandle.BOTTOM
                                                                insideX && insideY -> CropDragHandle.MOVE
                                                                else -> CropDragHandle.NONE
                                                            }
                                                        },
                                                        onDragEnd = { activeHandle = CropDragHandle.NONE },
                                                        onDragCancel = { activeHandle = CropDragHandle.NONE },
                                                        onDrag = { change, drag ->
                                                            if (activeHandle == CropDragHandle.NONE) return@detectDragGestures
                                                            change.consume()
                                                            val dx = drag.x / dispW
                                                            val dy = drag.y / dispH
                                                            val minSpan = 0.08f
                                                            when (activeHandle) {
                                                                CropDragHandle.TL -> {
                                                                    cropL = (cropL + dx).coerceIn(0f, cropR - minSpan)
                                                                    cropT = (cropT + dy).coerceIn(0f, cropB - minSpan)
                                                                }
                                                                CropDragHandle.TR -> {
                                                                    cropR = (cropR + dx).coerceIn(cropL + minSpan, 1f)
                                                                    cropT = (cropT + dy).coerceIn(0f, cropB - minSpan)
                                                                }
                                                                CropDragHandle.BL -> {
                                                                    cropL = (cropL + dx).coerceIn(0f, cropR - minSpan)
                                                                    cropB = (cropB + dy).coerceIn(cropT + minSpan, 1f)
                                                                }
                                                                CropDragHandle.BR -> {
                                                                    cropR = (cropR + dx).coerceIn(cropL + minSpan, 1f)
                                                                    cropB = (cropB + dy).coerceIn(cropT + minSpan, 1f)
                                                                }
                                                                CropDragHandle.LEFT -> cropL = (cropL + dx).coerceIn(0f, cropR - minSpan)
                                                                CropDragHandle.RIGHT -> cropR = (cropR + dx).coerceIn(cropL + minSpan, 1f)
                                                                CropDragHandle.TOP -> cropT = (cropT + dy).coerceIn(0f, cropB - minSpan)
                                                                CropDragHandle.BOTTOM -> cropB = (cropB + dy).coerceIn(cropT + minSpan, 1f)
                                                                CropDragHandle.MOVE -> {
                                                                    val w = cropR - cropL
                                                                    val h = cropB - cropT
                                                                    val nl = (cropL + dx).coerceIn(0f, 1f - w)
                                                                    val nt = (cropT + dy).coerceIn(0f, 1f - h)
                                                                    cropL = nl; cropR = nl + w
                                                                    cropT = nt; cropB = nt + h
                                                                }
                                                                CropDragHandle.NONE -> Unit
                                                            }
                                                            selectedCrop = ImageCropPreset.MANUAL
                                                        }
                                                    )
                                                }
                                            } else Modifier
                                        )
                                ) {
                                    val bl = imgLeft + cropL * dispW
                                    val bt = imgTop + cropT * dispH
                                    val bw = ((cropR - cropL) * dispW).coerceAtLeast(1f)
                                    val bh = ((cropB - cropT) * dispH).coerceAtLeast(1f)
                                    val dim = Color(0x99000000)
                                    drawRect(dim, Offset.Zero, Size(bl, size.height))
                                    drawRect(dim, Offset(bl + bw, 0f), Size((size.width - (bl + bw)).coerceAtLeast(0f), size.height))
                                    drawRect(dim, Offset(bl, 0f), Size(bw, bt))
                                    drawRect(dim, Offset(bl, bt + bh), Size(bw, (size.height - (bt + bh)).coerceAtLeast(0f)))

                                    // Rule of thirds guides
                                    val guideColor = Color(0x66FFFFFF)
                                    drawLine(guideColor, Offset(bl + bw / 3f, bt), Offset(bl + bw / 3f, bt + bh), strokeWidth = 1.2f)
                                    drawLine(guideColor, Offset(bl + 2f * bw / 3f, bt), Offset(bl + 2f * bw / 3f, bt + bh), strokeWidth = 1.2f)
                                    drawLine(guideColor, Offset(bl, bt + bh / 3f), Offset(bl + bw, bt + bh / 3f), strokeWidth = 1.2f)
                                    drawLine(guideColor, Offset(bl, bt + 2f * bh / 3f), Offset(bl + bw, bt + 2f * bh / 3f), strokeWidth = 1.2f)

                                    // Frame border
                                    drawRect(
                                        color = Color(0xFFE0B3FF),
                                        topLeft = Offset(bl, bt),
                                        size = Size(bw, bh),
                                        style = Stroke(width = 3f)
                                    )

                                    // Bold corner handles
                                    val handleLen = 20.dp.toPx().coerceAtMost(minOf(bw, bh) * 0.4f)
                                    val hs = 5.dp.toPx()
                                    val hc = Color.White
                                    // TL
                                    drawLine(hc, Offset(bl, bt), Offset(bl + handleLen, bt), strokeWidth = hs)
                                    drawLine(hc, Offset(bl, bt), Offset(bl, bt + handleLen), strokeWidth = hs)
                                    // TR
                                    drawLine(hc, Offset(bl + bw - handleLen, bt), Offset(bl + bw, bt), strokeWidth = hs)
                                    drawLine(hc, Offset(bl + bw, bt), Offset(bl + bw, bt + handleLen), strokeWidth = hs)
                                    // BL
                                    drawLine(hc, Offset(bl, bt + bh), Offset(bl + handleLen, bt + bh), strokeWidth = hs)
                                    drawLine(hc, Offset(bl, bt + bh - handleLen), Offset(bl, bt + bh), strokeWidth = hs)
                                    // BR
                                    drawLine(hc, Offset(bl + bw - handleLen, bt + bh), Offset(bl + bw, bt + bh), strokeWidth = hs)
                                    drawLine(hc, Offset(bl + bw, bt + bh - handleLen), Offset(bl + bw, bt + bh), strokeWidth = hs)
                                }
                            }
                        }
                    } else {
                        Text("Unable to load preview", color = Color.White.copy(alpha = 0.7f))
                    }

                    // Before / After toggle pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (showBefore) MaterialTheme.colorScheme.secondary else Color(0xCC281B47),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showBefore = !showBefore }
                            .testTag("image_editor_before_after")
                    ) {
                        Text(
                            text = if (showBefore) "Before (Original)" else "Before / After",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                // Tool Controls Panel
                Surface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (activeTab) {
                            ImageEditTab.FILTER -> {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(ImageFilterPreset.entries) { preset ->
                                        FilterChip(
                                            selected = selectedFilter == preset,
                                            onClick = { selectedFilter = preset },
                                            label = { Text(preset.label) }
                                        )
                                    }
                                }
                            }
                            ImageEditTab.ADJUST -> {
                                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Contrast", style = MaterialTheme.typography.labelLarge)
                                        Text(String.format(Locale.US, "%.2fx", contrast), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..2.0f)

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Brightness", style = MaterialTheme.typography.labelLarge)
                                        Text("${(brightness * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -0.45f..0.45f)

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Saturation", style = MaterialTheme.typography.labelLarge)
                                        Text(String.format(Locale.US, "%.2fx", saturation), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..2.2f)
                                }
                            }
                            ImageEditTab.CROP -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Drag corners, edges, or box to crop freely",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(ImageCropPreset.entries) { crop ->
                                            FilterChip(
                                                selected = selectedCrop == crop,
                                                onClick = {
                                                    selectedCrop = crop
                                                    if (crop == ImageCropPreset.ORIGINAL) {
                                                        snapCropToRatio(null)
                                                    } else if (crop != ImageCropPreset.MANUAL) {
                                                        snapCropToRatio(crop.ratio)
                                                    }
                                                },
                                                label = { Text(crop.label) }
                                            )
                                        }
                                    }
                                }
                            }
                            ImageEditTab.BLUR -> {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Blur Strength", style = MaterialTheme.typography.labelLarge)
                                    Text(if (blurLevel == 0) "Off" else "$blurLevel / 10", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = blurLevel.toFloat(),
                                    onValueChange = { blurLevel = it.toInt() },
                                    valueRange = 0f..10f,
                                    steps = 9
                                )
                            }
                            ImageEditTab.TRANSFORM -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    TextButton(onClick = { rotationDeg = (rotationDeg + 90f) % 360f }) {
                                        Icon(Icons.AutoMirrored.Rounded.RotateRight, null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Rotate 90°")
                                    }
                                    TextButton(onClick = { flipH = !flipH }) {
                                        Icon(Icons.Rounded.Flip, null)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (flipH) "Flipped H" else "Flip H")
                                    }
                                    TextButton(onClick = { flipV = !flipV }) {
                                        Icon(Icons.Rounded.Flip, null)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (flipV) "Flipped V" else "Flip V")
                                    }
                                }
                            }
                        }

                        // Bottom tool tabs
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            listOf(
                                ImageEditTab.FILTER to Icons.Rounded.AutoFixHigh,
                                ImageEditTab.ADJUST to Icons.Rounded.Tune,
                                ImageEditTab.CROP to Icons.Rounded.Crop,
                                ImageEditTab.BLUR to Icons.Rounded.BlurOn,
                                ImageEditTab.TRANSFORM to Icons.AutoMirrored.Rounded.RotateRight
                            ).forEach { (tab, icon) ->
                                val selected = activeTab == tab
                                Column(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { activeTab = tab }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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

private fun buildComposeImageMatrix(
    brightness: Float,
    contrast: Float,
    saturation: Float,
    preset: ImageFilterPreset
): ColorMatrix {
    val result = ColorMatrix()
    when (preset) {
        ImageFilterPreset.NONE -> Unit
        ImageFilterPreset.GRAYSCALE -> result.setToSaturation(0f)
        ImageFilterPreset.DARK -> {
            result.set(
                ColorMatrix(
                    floatArrayOf(
                        0.72f, 0f, 0f, 0f, -24f,
                        0f, 0.72f, 0f, 0f, -24f,
                        0f, 0f, 0.78f, 0f, -18f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        ImageFilterPreset.WARM -> {
            result.set(
                ColorMatrix(
                    floatArrayOf(
                        1.14f, 0f, 0f, 0f, 10f,
                        0f, 1.02f, 0f, 0f, 4f,
                        0f, 0f, 0.86f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        ImageFilterPreset.COOL -> {
            result.set(
                ColorMatrix(
                    floatArrayOf(
                        0.90f, 0f, 0f, 0f, -6f,
                        0f, 1.02f, 0f, 0f, 2f,
                        0f, 0f, 1.18f, 0f, 12f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        ImageFilterPreset.VINTAGE -> {
            result.set(
                ColorMatrix(
                    floatArrayOf(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        ImageFilterPreset.VIVID -> result.setToSaturation(1.45f)
        ImageFilterPreset.CONTRAST -> {
            val c = 1.38f
            val t = (-0.5f * c + 0.5f) * 255f
            result.set(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }
    val satM = ColorMatrix().apply { setToSaturation(saturation.coerceIn(0f, 2.5f)) }
    result.timesAssign(satM)
    val c = contrast.coerceIn(0.4f, 2.2f)
    val t = (-0.5f * c + 0.5f) * 255f + (brightness.coerceIn(-0.6f, 0.6f) * 255f)
    result.timesAssign(
        ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
    return result
}

private fun decodeBoundedPreviewBitmap(
    context: android.content.Context,
    file: ManagedFile,
    maxDim: Int
): Bitmap? = runCatching {
    val uri = FileUtils.bestReadableUri(file)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openUriStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    while (largest / sample > maxDim && sample < 16) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    openUriStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()

private fun openUriStream(context: android.content.Context, uri: Uri) = runCatching {
    if (uri.scheme == "file") uri.path?.let { File(it).inputStream() }
    else context.contentResolver.openInputStream(uri)
}.getOrNull()
