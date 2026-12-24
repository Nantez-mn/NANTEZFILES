package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MergeType
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.example.model.FileCategory
import com.example.model.FileOrigin
import com.example.model.FolderItem
import com.example.model.ManagedFile
import com.example.ui.ConversionUiState
import com.example.ui.FilesUiState
import com.example.ui.components.FileTypeBadgeIcon
import com.example.ui.components.FolderPickerTransferDialog
import com.example.util.FileUtils
import java.io.File
import android.net.Uri
import kotlin.math.roundToInt

private enum class PickerMode {
    SINGLE_FILE,
    BATCH_IMAGES,
    BATCH_PDFS,
    BATCH_FILES,
    QUICK_TOOL_FILE
}

private enum class PickerTypeFilter(val label: String, val exts: Set<String>) {
    ALL("All", emptySet()),
    PDF("PDF", setOf("pdf")),
    DOCS("Docs", setOf("docx", "doc", "txt", "md", "html", "htm", "rtf", "tex", "csv", "tsv", "xlsx", "xls", "pptx", "ppt")),
    IMAGES("Images", setOf("png", "jpg", "jpeg", "webp", "bmp", "gif", "heic")),
    ZIP("ZIP", setOf("zip", "gz", "gzip", "tgz"))
}

private val IMAGE_EXT_SET = setOf("png", "jpg", "jpeg", "webp", "bmp")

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
    QuickConverterTool("merge_pdfs", "Merge PDFs", Icons.Rounded.MergeType, 0xFFDC2626, setOf("pdf"), batchMode = PickerMode.BATCH_PDFS),
    QuickConverterTool("pdf_to_word", "PDF to Word", Icons.Rounded.Description, 0xFF2563EB, setOf("pdf"), ConversionFormat.DOCX),
    QuickConverterTool("word_to_pdf", "Word to PDF", Icons.Rounded.PictureAsPdf, 0xFFEF4444, setOf("docx", "doc"), ConversionFormat.PDF),
    QuickConverterTool("img_to_pdf", "Images to PDF", Icons.Rounded.Collections, 0xFFEC4899, IMAGE_EXT_SET, batchMode = PickerMode.BATCH_IMAGES),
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
    onRunConversion: (ManagedFile, ConversionFormat, PdfToDocxMode, Int, String?, ((String) -> Unit)?) -> Unit,
    onRunBatchImagesToPdf: (List<ManagedFile>, String) -> Unit,
    onRunMergePdfs: (List<ManagedFile>, String) -> Unit = { _, _ -> },
    onRunBatchZip: (List<ManagedFile>, String, String?) -> Unit,
    onPreviewOutput: (ManagedFile) -> Unit,
    onOpenExternal: (ManagedFile) -> Unit,
    onExportDownloads: (ManagedFile) -> Unit,
    onShareFile: (ManagedFile) -> Unit,
    onOpenConvertedFiles: () -> Unit = {},
    listDirectories: suspend (String) -> List<FolderItem> = { emptyList() },
    onCreateFolder: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onOpenUnzippedFolder: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var pickerMode by remember { mutableStateOf<PickerMode?>(null) }
    var activeQuickTool by remember { mutableStateOf<QuickConverterTool?>(null) }
    var pendingUnzipFile by remember { mutableStateOf<ManagedFile?>(null) }
    var pendingZipFiles by remember { mutableStateOf<List<ManagedFile>?>(null) }
    var pdfToDocxMode by remember { mutableStateOf(PdfToDocxMode.SMART_HYBRID) }
    var imageQuality by remember { mutableFloatStateOf(90f) }

    val selectedFile = conversionState.selectedSourceFile
    val batchFiles = conversionState.selectedBatchFiles
    val options: List<ConversionOption> = remember(selectedFile?.id) {
        selectedFile?.let { ConversionCatalog.availableTargetsFor(it.extension) } ?: emptyList()
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                    repeat(3 - rowTools.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onPreviewOutput(outFile) }
                                        .testTag("converter_output_card"),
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
                                                    "${FileUtils.formatFileSize(outFile.sizeBytes)} · Tap to open in app",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            item {
                                                AssistChip(
                                                    onClick = { onPreviewOutput(outFile) },
                                                    label = { Text("Open In App") },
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
                                                    label = { Text("Open With") },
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
                                        pickerMode = PickerMode.SINGLE_FILE
                                    }) {
                                        Text("Change")
                                    }
                                }
                            }
                        } else if (batchFiles.isNotEmpty()) {
                            val allImages = batchFiles.all { it.extension.lowercase() in IMAGE_EXT_SET }
                            val allPdfs = batchFiles.size >= 2 && batchFiles.all { it.extension.equals("pdf", ignoreCase = true) }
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
                                    Text("${batchFiles.size} file(s) selected", style = MaterialTheme.typography.titleSmall)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (allPdfs) {
                                            item {
                                                Button(onClick = {
                                                    onRunMergePdfs(batchFiles, "Merged_${System.currentTimeMillis() / 1000}")
                                                }) {
                                                    Icon(Icons.Rounded.MergeType, null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Merge ${batchFiles.size} PDFs")
                                                }
                                            }
                                        }
                                        if (allImages) {
                                            item {
                                                Button(onClick = {
                                                    onRunBatchImagesToPdf(batchFiles, "Combined_${System.currentTimeMillis() / 1000}")
                                                }) {
                                                    Icon(Icons.Rounded.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Images → PDF")
                                                }
                                            }
                                        }
                                        item {
                                            Button(onClick = {
                                                pendingZipFiles = batchFiles
                                            }) {
                                                Icon(Icons.Rounded.FolderZip, null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Create ZIP")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                activeQuickTool = null
                                pickerMode = PickerMode.SINGLE_FILE
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pick_from_vault_button")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Choose Files (${filesUiState.files.size})")
                        }
                    }
                }
            }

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
                                        if (option.target == ConversionFormat.UNZIP) {
                                            pendingUnzipFile = selectedFile
                                        } else {
                                            onRunConversion(
                                                selectedFile,
                                                option.target,
                                                pdfToDocxMode,
                                                imageQuality.roundToInt(),
                                                null,
                                                null
                                            )
                                        }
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val resolved = (conversionState.latestOutputs + filesUiState.files).firstOrNull {
                                    it.uriString == rec.outputUriString || it.name.equals(rec.outputName, ignoreCase = true)
                                } ?: run {
                                    val path = runCatching { Uri.parse(rec.outputUriString).path }.getOrNull()
                                    val f = path?.let(::File)?.takeIf { it.exists() }
                                    if (f != null) {
                                        ManagedFile(
                                            id = f.absolutePath,
                                            name = f.name,
                                            uriString = Uri.fromFile(f).toString(),
                                            mimeType = FileUtils.inferMimeType(f.name),
                                            sizeBytes = f.length(),
                                            lastModified = f.lastModified(),
                                            extension = f.extension.lowercase(),
                                            category = FileCategory.DOCUMENTS,
                                            parentFolder = f.parentFile?.name ?: "Converted",
                                            origin = FileOrigin.APP_VAULT,
                                            relativePath = ""
                                        )
                                    } else null
                                }
                                if (resolved != null) {
                                    onPreviewOutput(resolved)
                                } else {
                                    android.widget.Toast.makeText(
                                        context,
                                        "File not found on disk: ${rec.outputName}",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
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
        FullScreenConverterFilePickerDialog(
            allFiles = filesUiState.files,
            mode = mode,
            quickTool = activeQuickTool,
            onDismiss = {
                pickerMode = null
                activeQuickTool = null
            },
            onConfirmSingle = { file ->
                onSelectSource(file)
                val target = activeQuickTool?.targetFormat
                if (mode == PickerMode.QUICK_TOOL_FILE && target != null) {
                    if (target == ConversionFormat.UNZIP) {
                        pendingUnzipFile = file
                    } else {
                        onRunConversion(file, target, pdfToDocxMode, imageQuality.roundToInt(), null, null)
                    }
                }
                pickerMode = null
                activeQuickTool = null
            },
            onConfirmMergePdfs = { pdfs ->
                onSelectBatch(pdfs)
                onRunMergePdfs(pdfs, "Merged_${System.currentTimeMillis() / 1000}")
                pickerMode = null
                activeQuickTool = null
            },
            onConfirmImagesToPdf = { imgs ->
                onSelectBatch(imgs)
                onRunBatchImagesToPdf(imgs, "Combined_${System.currentTimeMillis() / 1000}")
                pickerMode = null
                activeQuickTool = null
            },
            onConfirmZip = { files ->
                onSelectBatch(files)
                pendingZipFiles = files
                pickerMode = null
                activeQuickTool = null
            }
        )
    }

    pendingUnzipFile?.let { archiveFile ->
        val safeDefaultDir = archiveFile.relativePath
            .substringBeforeLast('/', "")
            .trim('/')
            .replace(Regex("^storage/emulated/\\d+/?", RegexOption.IGNORE_CASE), "")
            .trim('/')
        FolderPickerTransferDialog(
            files = listOf(archiveFile),
            isCopy = true,
            defaultRelDir = safeDefaultDir,
            titleOverride = "Unzip \"${archiveFile.name}\" to Folder",
            confirmLabelOverride = "Extract Here",
            listDirectories = listDirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { destRelDir ->
                pendingUnzipFile = null
                onRunConversion(
                    archiveFile,
                    ConversionFormat.UNZIP,
                    pdfToDocxMode,
                    imageQuality.roundToInt(),
                    destRelDir,
                    onOpenUnzippedFolder
                )
            },
            onDismiss = { pendingUnzipFile = null }
        )
    }

    pendingZipFiles?.let { filesToZip ->
        FolderPickerTransferDialog(
            files = filesToZip,
            isCopy = true,
            defaultRelDir = "NANTEZFILES/Converted",
            titleOverride = "Save ZIP (${filesToZip.size} file${if (filesToZip.size == 1) "" else "s"}) to Folder",
            confirmLabelOverride = "Save ZIP Here",
            listDirectories = listDirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { destRelDir ->
                pendingZipFiles = null
                onRunBatchZip(filesToZip, "Archive_${System.currentTimeMillis() / 1000}", destRelDir)
            },
            onDismiss = { pendingZipFiles = null }
        )
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreenConverterFilePickerDialog(
    allFiles: List<ManagedFile>,
    mode: PickerMode,
    quickTool: QuickConverterTool?,
    onDismiss: () -> Unit,
    onConfirmSingle: (ManagedFile) -> Unit,
    onConfirmMergePdfs: (List<ManagedFile>) -> Unit,
    onConfirmImagesToPdf: (List<ManagedFile>) -> Unit,
    onConfirmZip: (List<ManagedFile>) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var typeFilter by remember(mode, quickTool?.id) {
        mutableStateOf(
            when (mode) {
                PickerMode.BATCH_PDFS -> PickerTypeFilter.PDF
                PickerMode.BATCH_IMAGES -> PickerTypeFilter.IMAGES
                PickerMode.QUICK_TOOL_FILE -> when {
                    quickTool?.allowedExts == setOf("pdf") -> PickerTypeFilter.PDF
                    quickTool?.allowedExts == setOf("zip", "gz", "gzip", "tgz") -> PickerTypeFilter.ZIP
                    quickTool?.allowedExts?.all { it in IMAGE_EXT_SET } == true -> PickerTypeFilter.IMAGES
                    else -> PickerTypeFilter.ALL
                }
                else -> PickerTypeFilter.ALL
            }
        )
    }
    // Preserves tap order so users can merge PDFs or images in exact selection sequence
    val selectedOrderIds = remember(mode, quickTool?.id) { mutableStateListOf<String>() }

    val baseByMode = remember(allFiles, mode, quickTool?.id) {
        when (mode) {
            PickerMode.BATCH_PDFS -> allFiles.filter { it.extension.equals("pdf", ignoreCase = true) }
            PickerMode.BATCH_IMAGES -> allFiles.filter { it.extension.lowercase() in IMAGE_EXT_SET }
            PickerMode.QUICK_TOOL_FILE -> {
                val exts = quickTool?.allowedExts.orEmpty()
                if (exts.isEmpty()) allFiles else allFiles.filter { it.extension.lowercase() in exts }
            }
            else -> allFiles
        }
    }

    val filteredFiles = remember(baseByMode, typeFilter, searchQuery, mode) {
        val byChip = if (mode == PickerMode.BATCH_PDFS || mode == PickerMode.BATCH_IMAGES || mode == PickerMode.QUICK_TOOL_FILE || typeFilter == PickerTypeFilter.ALL) {
            baseByMode
        } else {
            baseByMode.filter { it.extension.lowercase() in typeFilter.exts }
        }
        if (searchQuery.isBlank()) byChip else {
            val q = searchQuery.trim().lowercase()
            byChip.filter {
                it.name.lowercase().contains(q) ||
                    it.extension.lowercase().contains(q) ||
                    it.parentFolder.lowercase().contains(q)
            }
        }
    }

    val selectedFiles = remember(allFiles, selectedOrderIds.size, selectedOrderIds.toList()) {
        val byId = allFiles.associateBy { it.id }
        selectedOrderIds.mapNotNull { byId[it] }
    }

    val heading = when (mode) {
        PickerMode.BATCH_PDFS -> "Select PDFs to Merge"
        PickerMode.BATCH_IMAGES -> "Select Images for PDF"
        PickerMode.BATCH_FILES -> "Select Files to ZIP"
        PickerMode.QUICK_TOOL_FILE -> quickTool?.label ?: "Choose Files"
        PickerMode.SINGLE_FILE -> "Choose Document or File"
    }

    val showTypeChips = mode == PickerMode.SINGLE_FILE || mode == PickerMode.BATCH_FILES
    val isStrictSingleTool = mode == PickerMode.QUICK_TOOL_FILE && quickTool?.targetFormat != null
    val allPdfsSelected = selectedFiles.size >= 2 && selectedFiles.all { it.extension.equals("pdf", ignoreCase = true) }
    val allImagesSelected = selectedFiles.isNotEmpty() && selectedFiles.all { it.extension.lowercase() in IMAGE_EXT_SET }

    val primaryButtonText: String
    val topBarActionText: String
    val primaryButtonIcon: ImageVector
    val primaryButtonEnabled: Boolean
    val primaryButtonTag: String
    val onPrimaryAction: () -> Unit

    when {
        selectedFiles.isEmpty() -> {
            primaryButtonText = ""
            topBarActionText = ""
            primaryButtonIcon = Icons.Rounded.CheckCircle
            primaryButtonEnabled = false
            primaryButtonTag = "picker_confirm_empty"
            onPrimaryAction = {}
        }
        mode == PickerMode.BATCH_PDFS || allPdfsSelected -> {
            primaryButtonText = if (selectedFiles.size < 2) "Pick ${2 - selectedFiles.size} more PDF" else "Merge ${selectedFiles.size} PDFs"
            topBarActionText = if (selectedFiles.size < 2) "Merge" else "Merge (${selectedFiles.size})"
            primaryButtonIcon = Icons.Rounded.MergeType
            primaryButtonEnabled = selectedFiles.size >= 2
            primaryButtonTag = "picker_merge_pdfs_button"
            onPrimaryAction = { onConfirmMergePdfs(selectedFiles) }
        }
        mode == PickerMode.BATCH_IMAGES || (selectedFiles.size >= 2 && allImagesSelected) -> {
            primaryButtonText = "Combine ${selectedFiles.size} into PDF"
            topBarActionText = "To PDF (${selectedFiles.size})"
            primaryButtonIcon = Icons.Rounded.PictureAsPdf
            primaryButtonEnabled = true
            primaryButtonTag = "picker_images_to_pdf_button"
            onPrimaryAction = { onConfirmImagesToPdf(selectedFiles) }
        }
        selectedFiles.size == 1 -> {
            primaryButtonText = when {
                mode == PickerMode.QUICK_TOOL_FILE && quickTool != null -> {
                    if (quickTool.targetFormat == ConversionFormat.UNZIP) "Unzip Archive" else "Convert · ${quickTool.label}"
                }
                mode == PickerMode.BATCH_FILES -> "Zip 1 file"
                else -> "Use Selected File"
            }
            topBarActionText = when {
                mode == PickerMode.QUICK_TOOL_FILE && quickTool?.targetFormat == ConversionFormat.UNZIP -> "Unzip"
                mode == PickerMode.QUICK_TOOL_FILE -> "Convert"
                mode == PickerMode.BATCH_FILES -> "Zip"
                else -> "Select"
            }
            primaryButtonIcon = Icons.Rounded.CheckCircle
            primaryButtonEnabled = true
            primaryButtonTag = "picker_confirm_single_button"
            onPrimaryAction = { onConfirmSingle(selectedFiles.first()) }
        }
        else -> {
            primaryButtonText = "Zip ${selectedFiles.size} files"
            topBarActionText = "Zip (${selectedFiles.size})"
            primaryButtonIcon = Icons.Rounded.FolderZip
            primaryButtonEnabled = true
            primaryButtonTag = "picker_zip_button"
            onPrimaryAction = { onConfirmZip(selectedFiles) }
        }
    }

    // Inline full-screen overlay instead of Dialog so WindowInsets and bottomBar match Activity bounds on One UI.
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(enabled = false) {},
        color = MaterialTheme.colorScheme.background
    ) {
        BackHandler {
            if (searchQuery.isNotEmpty()) {
                searchQuery = ""
            } else {
                onDismiss()
            }
        }

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF7C0BFF),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("picker_close_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = heading,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    selectedOrderIds.isEmpty() -> "${filteredFiles.size} file(s) available"
                                    isStrictSingleTool -> "1 file ready"
                                    else -> "${selectedOrderIds.size} selected (ordered)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    },
                    actions = {
                        if (selectedOrderIds.isNotEmpty()) {
                            IconButton(
                                onClick = { selectedOrderIds.clear() },
                                modifier = Modifier.testTag("picker_clear_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear selection", tint = Color.White)
                            }
                            if (primaryButtonEnabled) {
                                Button(
                                    onClick = onPrimaryAction,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color(0xFF5B00D6)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .padding(end = 6.dp)
                                        .heightIn(min = 48.dp)
                                        .testTag("picker_topbar_confirm_button")
                                ) {
                                    Text(topBarActionText, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        } else if (filteredFiles.isNotEmpty() && mode != PickerMode.SINGLE_FILE && !isStrictSingleTool) {
                            TextButton(
                                onClick = {
                                    filteredFiles.take(50).forEach { f ->
                                        if (f.id !in selectedOrderIds) selectedOrderIds.add(f.id)
                                    }
                                },
                                modifier = Modifier.testTag("picker_select_all_button")
                            ) {
                                Text("All", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    tonalElevation = 8.dp,
                    shadowElevation = 10.dp,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        if (selectedFiles.isEmpty()) {
                            Text(
                                text = when {
                                    mode == PickerMode.BATCH_PDFS -> "Tap 2 or more PDFs in the order you want them merged."
                                    mode == PickerMode.BATCH_IMAGES -> "Tap 1 or more images to combine into a single PDF."
                                    mode == PickerMode.BATCH_FILES -> "Tap files to include in the ZIP archive."
                                    isStrictSingleTool -> "Tap a file to select it, then tap Convert."
                                    else -> "Tap 1 file to convert, or tap multiple PDFs/images to merge or ZIP."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { selectedOrderIds.clear() },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Clear")
                                }
                                Button(
                                    onClick = onPrimaryAction,
                                    enabled = primaryButtonEnabled,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag(primaryButtonTag)
                                ) {
                                    Icon(primaryButtonIcon, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = primaryButtonText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text("Search by name, extension, or folder…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("picker_search_input")
                )

                if (showTypeChips) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(PickerTypeFilter.entries) { filter ->
                            FilterChip(
                                selected = typeFilter == filter,
                                onClick = { typeFilter = filter },
                                label = { Text(filter.label) }
                            )
                        }
                    }
                }

                if (filteredFiles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No matching files found.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    val gridRows = remember(filteredFiles) { filteredFiles.chunked(3) }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(gridRows, key = { row -> row.firstOrNull()?.id ?: "" }) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { file ->
                                    val orderIdx = selectedOrderIds.indexOf(file.id)
                                    val isSelected = orderIdx >= 0
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                if (isSelected) {
                                                    selectedOrderIds.remove(file.id)
                                                } else if (isStrictSingleTool) {
                                                    selectedOrderIds.clear()
                                                    selectedOrderIds.add(file.id)
                                                } else {
                                                    selectedOrderIds.add(file.id)
                                                }
                                            }
                                            .testTag("picker_file_item"),
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                        border = if (isSelected) {
                                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                        } else {
                                            null
                                        }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(8.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                FileTypeBadgeIcon(file = file, size = 56.dp)
                                                Text(
                                                    text = file.name,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center
                                                )
                                                Text(
                                                    text = FileUtils.formatFileSize(file.sizeBytes),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (isSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (selectedOrderIds.size > 1) {
                                                        Text(
                                                            text = "${orderIdx + 1}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onPrimary
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CheckCircle,
                                                            contentDescription = "Selected",
                                                            tint = MaterialTheme.colorScheme.onPrimary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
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
