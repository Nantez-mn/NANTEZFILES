package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ManagedFile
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
    SQUARE("1:1", 1f),
    PORTRAIT("4:5", 4f / 5f),
    WIDE("16:9", 16f / 9f),
    STORY("9:16", 9f / 16f)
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

    fun resetAll() {
        brightness = 0f
        contrast = 1f
        saturation = 1f
        blurLevel = 0
        selectedFilter = ImageFilterPreset.NONE
        selectedCrop = ImageCropPreset.ORIGINAL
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
                                onSave(
                                    file,
                                    brightness,
                                    contrast,
                                    saturation,
                                    blurLevel,
                                    selectedFilter.key,
                                    selectedCrop.ratio,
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
                        if (!showBefore && selectedCrop.ratio != null) {
                            val cropRatio = selectedCrop.ratio!!
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val containerAspect = size.width / size.height.coerceAtLeast(1f)
                                val (boxW, boxH) = if (containerAspect > cropRatio) {
                                    (size.height * cropRatio) to size.height
                                } else {
                                    size.width to (size.width / cropRatio)
                                }
                                val left = (size.width - boxW) / 2f
                                val top = (size.height - boxH) / 2f
                                val dim = Color(0x88000000)
                                drawRect(dim, Offset.Zero, Size(left, size.height))
                                drawRect(dim, Offset(left + boxW, 0f), Size(size.width - (left + boxW), size.height))
                                drawRect(dim, Offset(left, 0f), Size(boxW, top))
                                drawRect(dim, Offset(left, top + boxH), Size(boxW, size.height - (top + boxH)))
                                drawRect(
                                    color = Color(0xFFE0B3FF),
                                    topLeft = Offset(left, top),
                                    size = Size(boxW, boxH),
                                    style = Stroke(width = 3.5f)
                                )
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
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(ImageCropPreset.entries) { crop ->
                                        FilterChip(
                                            selected = selectedCrop == crop,
                                            onClick = { selectedCrop = crop },
                                            label = { Text(crop.label) }
                                        )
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
