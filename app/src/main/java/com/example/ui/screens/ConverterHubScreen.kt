package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.converter.ConversionCatalog
import com.example.converter.ConversionFormat
import com.example.converter.ConversionOption
import com.example.converter.PdfToDocxMode
import com.example.model.ManagedFile
import com.example.ui.ConversionUiState
import com.example.ui.FilesUiState
import com.example.ui.components.FileTypeBadgeIcon
import com.example.util.FileUtils
import kotlin.math.roundToInt

private enum class PickerMode {
    SINGLE_FILE,
    BATCH_IMAGES,
    BATCH_FILES,
    QUICK_TOOL_FILE
}

private data class QuickConverterTool(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val accentHex: Long,
    val allowedExts: Set<String>,
    val targetFormat: ConversionFormat? = null,
    val batchMode: PickerMode? = null
)

private val QUICK_CONVERTER_TOOLS = listOf(
    QuickConverterTool("pdf_to_word", "PDF to Word", Icons.Rounded.Description, 0xFF2563EB, setOf("pdf"), ConversionFormat.DOCX),
    QuickConverterTool("word_to_pdf", "Word to PDF", Icons.Rounded.PictureAsPdf, 0xFFEF4444, setOf("docx", "doc"), ConversionFormat.PDF),
    QuickConverterTool("img_to_pdf", "Images to PDF", Icons.Rounded.Collections, 0xFFEC4899, setOf("png", "jpg", "jpeg", "webp", "bmp"), batchMode = PickerMode.BATCH_IMAGES),
    QuickConverterTool("pdf_to_img", "PDF to PNG", Icons.Rounded.Image, 0xFF14B8A6, setOf("pdf"), ConversionFormat.PNG),
    QuickConverterTool("pdf_to_txt", "PDF to Text", Icons.Rounded.TextFields, 0xFFF59E0B, setOf("pdf"), ConversionFormat.TXT),
    QuickConverterTool("docx_to_html", "Word to HTML", Icons.Rounded.Code, 0xFF8B5CF6, setOf("docx", "md", "txt"), ConversionFormat.HTML),
    QuickConverterTool("csv_to_xlsx", "CSV to Excel", Icons.Rounded.TableChart, 0xFF10B981, setOf("csv"), ConversionFormat.XLSX),
    QuickConverterTool("xlsx_to_csv", "Excel to CSV", Icons.Rounded.SwapHoriz, 0xFF06B6D4, setOf("xlsx"), ConversionFormat.CSV),
    QuickConverterTool("img_to_gif", "Image to GIF", Icons.Rounded.GifBox, 0xFFFF6847, setOf("png", "jpg", "jpeg", "webp"), ConversionFormat.GIF),
    QuickConverterTool("zip_files", "Zip Files", Icons.Rounded.Archive, 0xFF6366F1, emptySet(), batchMode = PickerMode.BATCH_FILES),
    QuickConverterTool("unzip", "Unzip Archive", Icons.Rounded.Unarchive, 0xFFA855F7, setOf("zip", "gz", "gzip", "tgz"), ConversionFormat.UNZIP),
    QuickConverterTool("txt_to_pdf", "Text to PDF", Icons.Rounded.PictureAsPdf, 0xFFD946EF, setOf("txt", "md", "html", "rtf", "tex"), ConversionFormat.PDF)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConverterHubScreen(
    filesUiState: FilesUiState,
    conversionState: ConversionUiState,
    onBack: () -> Unit,
    onSelectSource: (ManagedFile?) -> Unit,
    onSelectBatch: (List<ManagedFile>) -> Unit,
    onRunConversion: (ManagedFile, ConversionFormat, PdfToDocxMode, Int) -> Unit,
    onRunBatchImagesToPdf: (List<ManagedFile>, String) -> Unit,
    onRunBatchZip: (List<ManagedFile>, String) -> Unit,
    onPreviewOutput: (ManagedFile) -> Unit,
    onOpenExternal: (ManagedFile) -> Unit,
    onExportDownloads: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit,
    onOpenConvertedFiles: () -> Unit = {}
) {
    val context = LocalContext.current
    var pickerMode by remember { mutableStateOf<PickerMode?>(null) }
    var activeQuickTool by remember { mutableStateOf<QuickConverterTool?>(null) }
    var pickerSearch by remember { mutableStateOf("") }
    var batchDraftIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pdfToDocxMode by remember { mutableStateOf(PdfToDocxMode.SMART_HYBRID) }
    var imageQuality by remember { mutableFloatStateOf(90f) }

    val selectedFile = conversionState.selectedSourceFile
    val batchFiles = conversionState.selectedBatchFiles
    val options: List<ConversionOption> = remember(selectedFile?.id) {
        selectedFile?.let { ConversionCatalog.availableTargetsFor(it.extension) } ?: emptyList()
    }

    BackHandler(enabled = pickerMode != null) {
        if (pickerSearch.isNotEmpty()) {
            pickerSearch = ""
        } else {
            pickerMode = null
            activeQuickTool = null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF7C0BFF),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                title = {
                    Text(
                        text = "File Converter",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                },
                actions = {
                    IconButton(
                        onClick = onOpenConvertedFiles,
                        modifier = Modifier.testTag("converter_open_outputs")
                    ) {
                        Icon(
                            Icons.Rounded.FolderZip,
                            contentDescription = "Open Converted & ZIPs",
                            tint = Color.White
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Clean 3-column Quick Converter icon grid (matching Media Studio vibe)
            item {
                Text(
                    text = "QUICK CONVERTERS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            items(QUICK_CONVERTER_TOOLS.chunked(3)) { rowTools ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowTools.forEach { tool ->
                        ConverterQuickToolCard(
                            tool = tool,
                            onClick = {
                                pickerSearch = ""
                                batchDraftIds = emptySet()
                                if (tool.batchMode != null) {
                                    activeQuickTool = null
                                    pickerMode = tool.batchMode
                                } else {
                                    activeQuickTool = tool
                                    pickerMode = PickerMode.QUICK_TOOL_FILE
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("converter_tool_${tool.id}")
                        )
                    }
                }
            }

            // 2. Conversion Progress / Error / Latest Outputs
            if (conversionState.isConverting) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = conversionState.statusMessage.ifBlank { "Converting…" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            LinearProgressIndicator(
                                progress = { conversionState.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (conversionState.errorMessage != null) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = conversionState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (conversionState.latestOutputs.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        tonalElevation = 2.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = conversionState.lastSummary ?: "Conversion Complete",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            conversionState.latestOutputs.forEach { outFile ->
                                val isGif = outFile.extension.equals("gif", ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            FileTypeBadgeIcon(file = outFile, size = 38.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    outFile.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    FileUtils.formatFileSize(outFile.sizeBytes),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            item {
                                                AssistChip(
                                                    onClick = { onPreviewOutput(outFile) },
                                                    label = { Text("Preview") },
                                                    leadingIcon = { Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(16.dp)) }
                                                )
                                            }
                                            if (isGif) {
                                                item {
                                                    AssistChip(
                                                        onClick = { FileUtils.shareGifForKeyboard(context, outFile) },
                                                        label = { Text("Keyboard / Share") },
                                                        leadingIcon = { Icon(Icons.Rounded.GifBox, null, modifier = Modifier.size(16.dp)) }
                                                    )
                                                }
                                            }
                                            item {
                                                AssistChip(
                                                    onClick = { onExportDownloads(outFile) },
                                                    label = { Text("Downloads") },
                                                    leadingIcon = { Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp)) }
                                                )
                                            }
                                            item {
                                                AssistChip(
                                                    onClick = { onOpenExternal(outFile) },
                                                    label = { Text("Open") },
                                                    leadingIcon = { Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp)) }
                                                )
                                            }
                                            item {
                                                IconButton(onClick = { onShareFile(outFile) }) {
                                                    Icon(Icons.Rounded.Share, "Share")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Any-file Picker Card (custom source -> all supported target formats)
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Custom File Conversion", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            AssistChip(
                                onClick = onOpenConvertedFiles,
                                label = { Text("Saved ZIPs & Files") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp)) }
                            )
                        }

                        if (selectedFile != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FileTypeBadgeIcon(file = selectedFile, size = 40.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = selectedFile.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${selectedFile.extension.uppercase().ifBlank { "FILE" }} · ${FileUtils.formatFileSize(selectedFile.sizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    OutlinedButton(onClick = {
                                        activeQuickTool = null
                                        pickerSearch = ""
                                        pickerMode = PickerMode.SINGLE_FILE
                                    }) {
                                        Text("Change")
                                    }
                                }
                            }
                        } else if (batchFiles.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("${batchFiles.size} file(s) ready", style = MaterialTheme.typography.titleSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (batchFiles.all { it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp") }) {
                                            Button(onClick = {
                                                onRunBatchImagesToPdf(batchFiles, "Combined_${System.currentTimeMillis() / 1000}")
                                            }) {
                                                Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Merge PDF")
                                            }
                                        }
                                        Button(onClick = {
                                            onRunBatchZip(batchFiles, "Archive_${System.currentTimeMillis() / 1000}")
                                        }) {
                                            Icon(Icons.Rounded.FolderZip, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Create ZIP")
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                activeQuickTool = null
                                pickerSearch = ""
                                pickerMode = PickerMode.SINGLE_FILE
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_from_vault_button")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Browse Any File (${filesUiState.files.size})")
                        }
                    }
                }
            }

            // Target options when a single file is selected
            if (selectedFile != null) {
                if (selectedFile.extension.equals("pdf", ignoreCase = true)) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "PDF → DOCX Mode",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(PdfToDocxMode.entries) { mode ->
                                        FilterChip(
                                            selected = pdfToDocxMode == mode,
                                            onClick = { pdfToDocxMode = mode },
                                            label = { Text(mode.label) }
                                        )
                                    }
                                }
                                Text(
                                    text = pdfToDocxMode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (selectedFile.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp", "bmp", "pdf")) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Output Quality", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        "${imageQuality.roundToInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = imageQuality,
                                    onValueChange = { imageQuality = it },
                                    valueRange = 45f..100f
                                )
                            }
                        }
                    }
                }

                items(options.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { option ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(enabled = !conversionState.isConverting) {
                                        onRunConversion(
                                            selectedFile,
                                            option.target,
                                            pdfToDocxMode,
                                            imageQuality.roundToInt()
                                        )
                                    }
                                    .testTag("convert_target_${option.target.name.lowercase()}"),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 2.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.SwapHoriz,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(option.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        text = option.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            // Recent conversion history
            if (filesUiState.conversionHistory.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Recent Conversions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
                items(filesUiState.conversionHistory.take(10), key = { it.id }) { rec ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "${rec.sourceFormat}→${rec.targetFormat}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rec.outputName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${FileUtils.formatFileSize(rec.outputSizeBytes)} · ${rec.notes}",
                                    style = MaterialTheme.typography.bodySmall,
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

    pickerMode?.let { mode ->
        val quickTool = activeQuickTool
        val candidates = remember(filesUiState.files, mode, quickTool?.id, pickerSearch) {
            val base = when (mode) {
                PickerMode.BATCH_IMAGES -> filesUiState.files.filter {
                    it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp", "bmp")
                }
                PickerMode.QUICK_TOOL_FILE -> {
                    val exts = quickTool?.allowedExts.orEmpty()
                    if (exts.isEmpty()) filesUiState.files
                    else filesUiState.files.filter { it.extension.lowercase() in exts }
                }
                else -> filesUiState.files
            }
            if (pickerSearch.isBlank()) base else {
                val q = pickerSearch.trim().lowercase()
                base.filter { it.name.lowercase().contains(q) || it.extension.lowercase().contains(q) }
            }
        }

        ModalBottomSheet(onDismissRequest = {
            pickerMode = null
            activeQuickTool = null
        }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val heading = when (mode) {
                    PickerMode.SINGLE_FILE -> "Choose a file to convert"
                    PickerMode.BATCH_IMAGES -> "Select images for PDF"
                    PickerMode.BATCH_FILES -> "Select files to ZIP"
                    PickerMode.QUICK_TOOL_FILE -> "Pick file · ${quickTool?.label ?: "Convert"}"
                }
                Text(heading, style = MaterialTheme.typography.titleLarge)

                OutlinedTextField(
                    value = pickerSearch,
                    onValueChange = { pickerSearch = it },
                    singleLine = true,
                    placeholder = { Text("Filter by name or extension…") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (candidates.isEmpty()) {
                    Text(
                        "No matching files found in indexed device storage.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(candidates, key = { it.id }) { file ->
                            val isChecked = batchDraftIds.contains(file.id)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        when (mode) {
                                            PickerMode.SINGLE_FILE -> {
                                                onSelectSource(file)
                                                pickerMode = null
                                            }
                                            PickerMode.QUICK_TOOL_FILE -> {
                                                onSelectSource(file)
                                                val target = quickTool?.targetFormat
                                                if (target != null) {
                                                    onRunConversion(file, target, pdfToDocxMode, imageQuality.roundToInt())
                                                }
                                                pickerMode = null
                                                activeQuickTool = null
                                            }
                                            else -> {
                                                batchDraftIds = if (isChecked) batchDraftIds - file.id else batchDraftIds + file.id
                                            }
                                        }
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (mode == PickerMode.BATCH_IMAGES || mode == PickerMode.BATCH_FILES) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                batchDraftIds = if (checked) batchDraftIds + file.id else batchDraftIds - file.id
                                            }
                                        )
                                    }
                                    FileTypeBadgeIcon(file = file, size = 38.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${FileUtils.formatFileSize(file.sizeBytes)} · ${file.parentFolder}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (mode == PickerMode.BATCH_IMAGES || mode == PickerMode.BATCH_FILES) {
                    Button(
                        onClick = {
                            val chosen = candidates.filter { batchDraftIds.contains(it.id) }
                            onSelectBatch(chosen)
                            if (mode == PickerMode.BATCH_IMAGES) {
                                onRunBatchImagesToPdf(chosen, "Combined_${System.currentTimeMillis() / 1000}")
                            } else {
                                onRunBatchZip(chosen, "Archive_${System.currentTimeMillis() / 1000}")
                            }
                            pickerMode = null
                        },
                        enabled = batchDraftIds.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (mode == PickerMode.BATCH_IMAGES) "Merge ${batchDraftIds.size} into PDF" else "Zip ${batchDraftIds.size} file(s)")
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun ConverterQuickToolCard(
    tool: QuickConverterTool,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(tool.accentHex)
    Surface(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = tool.label,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                text = tool.label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
