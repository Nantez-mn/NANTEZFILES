package com.example.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.converter.DocumentEditorEngine
import com.example.converter.DocumentTemplates
import com.example.converter.DocxBlock
import com.example.converter.DocxRun
import com.example.converter.EditablePdfPage
import com.example.converter.EditableWordBlock
import com.example.converter.LatexEngine
import com.example.converter.OoxmlBuilders
import com.example.converter.PdfEngine
import com.example.converter.PdfInkStroke
import com.example.converter.PdfTextAnnotation
import com.example.converter.WpsTemplate
import com.example.data.FileRepository
import com.example.model.ManagedFile
import com.example.ui.FilesUiState
import com.example.ui.components.FileTypeBadgeIcon
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

enum class EditorKind(val defaultExt: String, val label: String) {
    WORD("docx", "WPS Writer (.docx)"),
    PDF("pdf", "PDF Studio (.pdf)"),
    EXCEL("xlsx", "Spreadsheets (.xlsx)"),
    SLIDES("pptx", "Presentation (.pptx)"),
    LATEX("tex", "TeXmaker (.tex)"),
    TEXT("md", "Notes & Code")
}

private enum class PdfToolMode {
    ADD_TEXT,
    DRAW_INK
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentEditorScreen(
    uiState: FilesUiState,
    initialFile: ManagedFile?,
    initialNewKind: EditorKind?,
    initialTemplateId: String? = null,
    fileRepository: FileRepository,
    onBack: () -> Unit,
    onSelectFileToEdit: (ManagedFile) -> Unit,
    onStartNewDocument: (EditorKind, String?) -> Unit,
    onSwitchToHub: () -> Unit = {},
    onSavedFile: (File, String) -> Unit
) {
    val activeFile = initialFile
    val activeKind = when {
        activeFile != null -> when (activeFile.extension.lowercase()) {
            "pdf" -> EditorKind.PDF
            "docx", "doc" -> EditorKind.WORD
            "xlsx", "csv", "tsv" -> EditorKind.EXCEL
            "pptx", "ppt" -> EditorKind.SLIDES
            "tex", "ltx", "bib", "cls", "sty" -> EditorKind.LATEX
            else -> EditorKind.TEXT
        }
        initialNewKind != null -> initialNewKind
        else -> null
    }

    var enteredFromHub by rememberSaveable { mutableStateOf(activeKind == null) }
    LaunchedEffect(activeKind) {
        if (activeKind == null) enteredFromHub = true
    }

    if (activeKind == null) {
        EditorHubHome(
            uiState = uiState,
            onBack = onBack,
            onSelectFile = onSelectFileToEdit,
            onStartNew = onStartNewDocument
        )
        return
    }

    val scope = rememberCoroutineScope()
    var isLoading by remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }

    val matchedTemplate = remember(initialTemplateId) {
        DocumentTemplates.allTemplates.firstOrNull { it.id == initialTemplateId }
    }

    var fileName by remember(activeFile?.id, activeKind, initialTemplateId) {
        mutableStateOf(
            activeFile?.name ?: matchedTemplate?.defaultFileName ?: when (activeKind) {
                EditorKind.WORD -> "Document_${System.currentTimeMillis() / 1000}.docx"
                EditorKind.PDF -> "Document_${System.currentTimeMillis() / 1000}.pdf"
                EditorKind.EXCEL -> "Sheet_${System.currentTimeMillis() / 1000}.xlsx"
                EditorKind.SLIDES -> "Presentation_${System.currentTimeMillis() / 1000}.pptx"
                EditorKind.LATEX -> "Article_${System.currentTimeMillis() / 1000}.tex"
                EditorKind.TEXT -> "Notes_${System.currentTimeMillis() / 1000}.md"
            }
        )
    }

    // Word state
    val wordBlocks = remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateListOf<EditableWordBlock>() }
    var nextBlockUid by remember { mutableStateOf(100L) }

    // PDF state
    val pdfPages = remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateListOf<EditablePdfPage>() }
    var currentPdfPageIdx by remember { mutableIntStateOf(0) }
    var pdfEditorSubTab by remember { mutableIntStateOf(0) }
    val pdfTextBlocks = remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateListOf<EditableWordBlock>() }

    // Excel state
    val sheetRows = remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateListOf<MutableList<String>>() }

    // Presentation slides state
    val slides = remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateListOf<OoxmlBuilders.PptxSlide>() }

    // Text state
    var rawTextContent by remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateOf("") }

    // PDF lazy loading state
    val context = LocalContext.current
    val isLowRamDevice = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        am?.isLowRamDevice == true ||
            (am?.memoryClass ?: 256) <= 128 ||
            (memInfo.totalMem in 1L..(2300L * 1024L * 1024L)) ||
            Runtime.getRuntime().availableProcessors() <= 4
    }
    var localPdfFile by remember(activeFile?.id, activeKind) { mutableStateOf<File?>(null) }
    var pdfTextLoaded by remember(activeFile?.id, activeKind) { mutableStateOf(false) }

    // Unsaved changes guard state
    var initialSnapshot by remember(activeFile?.id, activeKind, initialTemplateId) { mutableStateOf<String?>(null) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var pendingExitAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun computeCurrentSnapshot(): String = buildString {
        append(fileName)
        append('|')
        when (activeKind) {
            EditorKind.WORD -> wordBlocks.forEach { append(it.toString()).append(';') }
            EditorKind.PDF -> {
                pdfPages.forEach { p ->
                    append(p.rotationDegrees).append(',')
                    append(p.annotations.hashCode()).append(',')
                    append(p.strokes.hashCode()).append(';')
                }
                append('#')
                pdfTextBlocks.forEach { append(it.toString()).append(';') }
            }
            EditorKind.EXCEL -> sheetRows.forEach { r -> append(r.joinToString("\u0001")).append("\u0002") }
            EditorKind.SLIDES -> slides.forEach { append(it.toString()).append(';') }
            EditorKind.LATEX, EditorKind.TEXT -> append(rawTextContent)
        }
    }

    val isDirty = !isLoading && initialSnapshot != null && computeCurrentSnapshot() != initialSnapshot

    LaunchedEffect(activeFile?.id, activeKind, initialTemplateId) {
        isLoading = true
        when (activeKind) {
            EditorKind.WORD -> {
                val loaded = withContext(Dispatchers.IO) {
                    if (activeFile != null) {
                        val local = fileRepository.resolveLocalTempCopy(activeFile)
                        // Skip extracting embedded images when editing text for instant open & lower RAM
                        runCatching { DocumentEditorEngine.fromDocxBlocks(OoxmlBuilders.readDocx(local, includeImages = false)) }
                            .getOrDefault(emptyList())
                    } else if (initialTemplateId != null) {
                        DocumentTemplates.wordBlocksForTemplate(initialTemplateId)
                    } else {
                        DocumentTemplates.wordBlocksForTemplate("word_blank")
                    }
                }
                wordBlocks.clear()
                wordBlocks.addAll(loaded.ifEmpty { DocumentTemplates.wordBlocksForTemplate("word_blank") })
                nextBlockUid = (wordBlocks.maxOfOrNull { it.uid } ?: 1L) + 10L
            }
            EditorKind.PDF -> {
                val (local, pageCount, firstPageBmp) = withContext(Dispatchers.IO) {
                    if (activeFile != null) {
                        val fileCopy = fileRepository.resolveLocalTempCopy(activeFile)
                        val count = readPdfPageCountFast(fileCopy).coerceIn(1, if (isLowRamDevice) 25 else 50)
                        val firstBmp = renderSinglePdfPageBitmap(fileCopy, 0, isLowRamDevice)
                        Triple(fileCopy, count, firstBmp)
                    } else {
                        Triple(null, 1, null)
                    }
                }
                localPdfFile = local
                pdfPages.clear()
                for (i in 0 until pageCount) {
                    pdfPages.add(EditablePdfPage(i, if (i == 0) firstPageBmp else null))
                }
                pdfTextBlocks.clear()
                pdfTextBlocks.add(EditableWordBlock.Heading(1L, 1, fileName.substringBeforeLast('.')))
                pdfTextBlocks.add(EditableWordBlock.Paragraph(2L, ""))
                pdfTextLoaded = activeFile == null
            }
            EditorKind.EXCEL -> {
                val loaded = withContext(Dispatchers.IO) {
                    if (activeFile != null) {
                        val local = fileRepository.resolveLocalTempCopy(activeFile)
                        if (activeFile.extension.equals("xlsx", true)) {
                            runCatching { OoxmlBuilders.readXlsx(local) }.getOrDefault(emptyList())
                        } else {
                            val delim = if (activeFile.extension.equals("tsv", true)) '\t' else ','
                            runCatching {
                                local.readLines().filter { it.isNotBlank() }
                                    .map { line -> line.split(delim).map { it.trim().removeSurrounding("\"") } }
                            }.getOrDefault(emptyList())
                        }
                    } else {
                        DocumentTemplates.sheetRowsForTemplate(initialTemplateId ?: "excel_blank")
                    }
                }
                sheetRows.clear()
                val sourceRows = loaded.ifEmpty { DocumentTemplates.sheetRowsForTemplate("excel_blank") }
                sourceRows.forEach { sheetRows.add(it.toMutableList()) }
            }
            EditorKind.SLIDES -> {
                val loaded = withContext(Dispatchers.IO) {
                    if (activeFile != null) {
                        val local = fileRepository.resolveLocalTempCopy(activeFile)
                        runCatching { OoxmlBuilders.readPptx(local) }.getOrDefault(emptyList())
                    } else {
                        DocumentTemplates.slidesForTemplate(initialTemplateId ?: "pptx_pitch")
                    }
                }
                slides.clear()
                slides.addAll(loaded.ifEmpty { DocumentTemplates.slidesForTemplate("pptx_blank") })
            }
            EditorKind.LATEX -> {
                val loadedTex = withContext(Dispatchers.IO) {
                    if (activeFile != null) {
                        runCatching { fileRepository.resolveLocalTempCopy(activeFile).readText() }.getOrDefault("")
                    } else {
                        DocumentTemplates.latexSourceForTemplate(initialTemplateId ?: "latex_article")
                    }
                }
                rawTextContent = loadedTex
            }
            EditorKind.TEXT -> {
                val loadedText = withContext(Dispatchers.IO) {
                    if (activeFile != null) {
                        runCatching { fileRepository.resolveLocalTempCopy(activeFile).readText() }.getOrDefault("")
                    } else {
                        "# ${fileName.substringBeforeLast('.')}\n\nStart writing…"
                    }
                }
                rawTextContent = loadedText
            }
        }
        isLoading = false
        initialSnapshot = computeCurrentSnapshot()
    }

    fun resolveTargetFile(desiredExt: String): File {
        val cleanName = fileName.trim().ifBlank { "Untitled.$desiredExt" }
        val finalName = if (cleanName.contains('.')) {
            cleanName.substringBeforeLast('.') + ".$desiredExt"
        } else {
            "$cleanName.$desiredExt"
        }
        return if (activeFile != null && !activeFile.id.startsWith("content://") && finalName == activeFile.name) {
            File(activeFile.id)
        } else {
            val destFolder = when (desiredExt) {
                "pdf", "docx", "xlsx", "pptx" -> fileRepository.convertedDir
                else -> File(fileRepository.getPrimaryStorageRoot(), "Documents").apply { mkdirs() }
            }
            fileRepository.uniqueTargetFile(destFolder, finalName)
        }
    }

    fun performSaveDocument(afterSave: (() -> Unit)? = null) {
        scope.launch {
            isSaving = true
            val ext = when (activeKind) {
                EditorKind.WORD -> "docx"
                EditorKind.PDF -> "pdf"
                EditorKind.EXCEL -> if (fileName.endsWith(".csv", true)) "csv" else "xlsx"
                EditorKind.SLIDES -> "pptx"
                EditorKind.LATEX -> FileUtils.getExtension(fileName).ifBlank { "tex" }
                EditorKind.TEXT -> FileUtils.getExtension(fileName).ifBlank { "txt" }
            }
            val targetOut = resolveTargetFile(ext)
            withContext(Dispatchers.IO) {
                when (activeKind) {
                    EditorKind.WORD -> DocumentEditorEngine.saveWordDocx(wordBlocks, targetOut)
                    EditorKind.PDF -> {
                        if (pdfEditorSubTab == 0) {
                            DocumentEditorEngine.saveEditedPdfPages(pdfPages, targetOut)
                        } else {
                            DocumentEditorEngine.saveWordAsPdf(pdfTextBlocks, fileName, targetOut)
                        }
                    }
                    EditorKind.EXCEL -> DocumentEditorEngine.saveSpreadsheet(sheetRows.map { it.toList() }, targetOut)
                    EditorKind.SLIDES -> DocumentEditorEngine.savePresentationPptx(slides.toList(), targetOut)
                    EditorKind.LATEX, EditorKind.TEXT -> targetOut.writeText(rawTextContent)
                }
            }
            initialSnapshot = computeCurrentSnapshot()
            isSaving = false
            onSavedFile(targetOut, "Saved ${targetOut.name}")
            afterSave?.invoke()
        }
    }

    fun requestExitAction(action: () -> Unit) {
        if (isDirty && !isSaving) {
            pendingExitAction = action
            showUnsavedDialog = true
        } else {
            action()
        }
    }

    fun stepBackOrExit() {
        when {
            activeKind == EditorKind.PDF && pdfEditorSubTab != 0 -> pdfEditorSubTab = 0
            enteredFromHub -> requestExitAction { onSwitchToHub() }
            else -> requestExitAction { onBack() }
        }
    }

    BackHandler(enabled = isDirty || (activeKind == EditorKind.PDF && pdfEditorSubTab != 0) || enteredFromHub) {
        stepBackOrExit()
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = {
                showUnsavedDialog = false
                pendingExitAction = null
            },
            title = { Text("Unsaved changes") },
            text = { Text("You have unsaved edits in \"$fileName\". Would you like to save before leaving?") },
            confirmButton = {
                Button(
                    onClick = {
                        val exit = pendingExitAction
                        showUnsavedDialog = false
                        pendingExitAction = null
                        performSaveDocument(afterSave = exit)
                    },
                    modifier = Modifier.testTag("unsaved_save_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showUnsavedDialog = false
                            pendingExitAction = null
                        },
                        modifier = Modifier.testTag("unsaved_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                    TextButton(
                        onClick = {
                            val exit = pendingExitAction
                            showUnsavedDialog = false
                            pendingExitAction = null
                            exit?.invoke()
                        },
                        modifier = Modifier.testTag("unsaved_discard_button")
                    ) {
                        Text("Exit without saving", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        )
    }

    // Lazily extract PDF text only when the user opens Document Text mode (fast PDF startup!)
    LaunchedEffect(activeKind, pdfEditorSubTab, localPdfFile, pdfTextLoaded) {
        if (activeKind == EditorKind.PDF && pdfEditorSubTab == 1 && !pdfTextLoaded) {
            val fileCopy = localPdfFile
            if (fileCopy != null) {
                val blocks = withContext(Dispatchers.IO) {
                    val extracted = runCatching { PdfEngine.extractPdfText(fileCopy) }.getOrDefault(emptyList())
                    if (extracted.isNotEmpty()) {
                        buildList {
                            add(EditableWordBlock.Heading(1L, 1, fileName.substringBeforeLast('.')))
                            extracted.forEachIndexed { idx, txt ->
                                val clean = txt.trim()
                                if (clean.isNotEmpty()) {
                                    add(EditableWordBlock.Paragraph(10L + idx, clean))
                                }
                            }
                        }
                    } else emptyList()
                }
                if (blocks.isNotEmpty()) {
                    pdfTextBlocks.clear()
                    pdfTextBlocks.addAll(blocks)
                    nextBlockUid = (blocks.maxOfOrNull { it.uid } ?: 10L) + 10L
                }
            }
            pdfTextLoaded = true
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = { stepBackOrExit() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                title = {
                    Column {
                        Text(activeKind.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = fileName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { requestExitAction { onSwitchToHub() } }) {
                        Icon(Icons.Rounded.FolderOpen, "Templates & open documents")
                    }
                    if (activeKind != EditorKind.PDF) {
                        IconButton(
                            enabled = !isSaving && !isLoading,
                            onClick = {
                                scope.launch {
                                    isSaving = true
                                    val pdfOut = resolveTargetFile("pdf")
                                    withContext(Dispatchers.IO) {
                                        when (activeKind) {
                                            EditorKind.WORD -> DocumentEditorEngine.saveWordAsPdf(wordBlocks, fileName, pdfOut)
                                            EditorKind.EXCEL -> PdfEngine.writeBlocksToPdf(
                                                listOf(DocxBlock.Heading(1, fileName.substringBeforeLast('.')), DocxBlock.Table(sheetRows.map { it.toList() })),
                                                fileName,
                                                pdfOut
                                            )
                                            EditorKind.SLIDES -> DocumentEditorEngine.savePresentationAsPdf(slides.toList(), pdfOut)
                                            EditorKind.LATEX -> {
                                                val parsed = LatexEngine.parse(rawTextContent, fileName.substringBeforeLast('.'))
                                                PdfEngine.writeBlocksToPdf(parsed.blocks, fileName, pdfOut)
                                            }
                                            EditorKind.TEXT -> PdfEngine.writeBlocksToPdf(
                                                listOf(DocxBlock.Heading(1, fileName.substringBeforeLast('.')), DocxBlock.Paragraph(listOf(DocxRun(rawTextContent)))),
                                                fileName,
                                                pdfOut
                                            )
                                            EditorKind.PDF -> Unit
                                        }
                                    }
                                    isSaving = false
                                    onSavedFile(pdfOut, "Exported PDF: ${pdfOut.name}")
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, "Export as PDF", tint = MaterialTheme.colorScheme.primary)
                        }
                    }

                    Button(
                        enabled = !isSaving && !isLoading,
                        onClick = { performSaveDocument(afterSave = null) },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("editor_save_button")
                    ) {
                        Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    singleLine = true,
                    label = { Text("Document name") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )

                when (activeKind) {
                    EditorKind.WORD -> WordBlockEditorBody(
                        blocks = wordBlocks,
                        onAddHeading = {
                            wordBlocks.add(EditableWordBlock.Heading(nextBlockUid++, 2, "New Heading"))
                        },
                        onAddParagraph = {
                            wordBlocks.add(EditableWordBlock.Paragraph(nextBlockUid++, ""))
                        },
                        onAddBullet = {
                            wordBlocks.add(EditableWordBlock.Paragraph(nextBlockUid++, "", isBullet = true))
                        },
                        onAddTable = {
                            wordBlocks.add(
                                EditableWordBlock.Table(
                                    nextBlockUid++,
                                    listOf(listOf("Column 1", "Column 2"), listOf("Value 1", "Value 2"))
                                )
                            )
                        },
                        nextUidProvider = { nextBlockUid++ }
                    )
                    EditorKind.PDF -> PdfEditorBody(
                        subTab = pdfEditorSubTab,
                        onSubTabChange = { pdfEditorSubTab = it },
                        pages = pdfPages,
                        currentPageIndex = currentPdfPageIdx,
                        onPageIndexChange = { currentPdfPageIdx = it },
                        textBlocks = pdfTextBlocks,
                        sourcePdfFile = localPdfFile,
                        isLowRamDevice = isLowRamDevice,
                        onAddTextBlock = {
                            pdfTextBlocks.add(EditableWordBlock.Paragraph(nextBlockUid++, ""))
                        }
                    )
                    EditorKind.EXCEL -> ExcelGridEditorBody(rows = sheetRows)
                    EditorKind.SLIDES -> PresentationEditorBody(slides = slides)
                    EditorKind.LATEX -> LatexEditorBody(
                        source = rawTextContent,
                        fileName = fileName,
                        onSourceChange = { rawTextContent = it }
                    )
                    EditorKind.TEXT -> TextCodeEditorBody(
                        text = rawTextContent,
                        fileName = fileName,
                        onTextChange = { rawTextContent = it }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorHubHome(
    uiState: FilesUiState,
    onBack: () -> Unit,
    onSelectFile: (ManagedFile) -> Unit,
    onStartNew: (EditorKind, String?) -> Unit
) {
    val editableFiles = remember(uiState.files) {
        uiState.files.filter {
            it.extension.lowercase() in setOf(
                "pdf", "docx", "xlsx", "csv", "tsv", "pptx", "txt", "md", "html", "json", "xml",
                "tex", "ltx", "bib", "cls", "sty"
            )
        }.sortedByDescending { it.lastModified }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                title = {
                    Column {
                        Text("Create & Edit Office Docs", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Writer, Spreadsheets, PDF Studio, TeXmaker & Templates",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Create New Document", style = MaterialTheme.typography.titleMedium)
            }
            item {
                val creators = listOf(
                    Triple(EditorKind.WORD, Icons.Rounded.Description, "Document (.docx)"),
                    Triple(EditorKind.EXCEL, Icons.Rounded.TableChart, "Spreadsheet (.xlsx)"),
                    Triple(EditorKind.LATEX, Icons.Rounded.Edit, "LaTeX (.tex)"),
                    Triple(EditorKind.PDF, Icons.Rounded.PictureAsPdf, "PDF Studio (.pdf)"),
                    Triple(EditorKind.SLIDES, Icons.Rounded.Slideshow, "Presentation (.pptx)"),
                    Triple(EditorKind.TEXT, Icons.Rounded.NoteAdd, "Rich Note (.md)")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(creators) { (kind, icon, label) ->
                        Surface(
                            modifier = Modifier
                                .width(154.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onStartNew(kind, null) }
                                .testTag("create_${kind.name.lowercase()}"),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            tonalElevation = 2.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                                Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                Text("WPS & TeXmaker Templates", style = MaterialTheme.typography.titleMedium)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(DocumentTemplates.allTemplates, key = { it.id }) { tpl ->
                        TemplateCard(
                            template = tpl,
                            onClick = {
                                val kind = when (tpl.formatTag) {
                                    "DOCX" -> EditorKind.WORD
                                    "XLSX" -> EditorKind.EXCEL
                                    "PPTX" -> EditorKind.SLIDES
                                    "PDF" -> EditorKind.PDF
                                    "TEX" -> EditorKind.LATEX
                                    else -> EditorKind.TEXT
                                }
                                onStartNew(kind, tpl.id)
                            }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text("Edit Existing Documents (${editableFiles.size})", style = MaterialTheme.typography.titleMedium)
            }

            if (editableFiles.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Text(
                            text = "No editable documents found yet. Pick a format or template above to create one immediately.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(editableFiles, key = { it.id }) { file ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectFile(file) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FileTypeBadgeIcon(file = file, size = 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${file.extension.uppercase()} · ${FileUtils.formatFileSize(file.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Rounded.Edit, "Edit", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateCard(
    template: WpsTemplate,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(178.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("template_${template.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(template.accentArgb).copy(alpha = 0.16f)
            ) {
                Text(
                    text = template.formatTag,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(template.accentArgb),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Text(
                text = template.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = template.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PdfEditorBody(
    subTab: Int,
    onSubTabChange: (Int) -> Unit,
    pages: MutableList<EditablePdfPage>,
    currentPageIndex: Int,
    onPageIndexChange: (Int) -> Unit,
    textBlocks: MutableList<EditableWordBlock>,
    sourcePdfFile: File?,
    isLowRamDevice: Boolean,
    onAddTextBlock: () -> Unit
) {
    var toolMode by remember { mutableStateOf(PdfToolMode.ADD_TEXT) }
    val themePrimaryArgb = MaterialTheme.colorScheme.primary.toArgb()
    var activeColorArgb by remember { mutableIntStateOf(AndroidColor.parseColor("#111111")) }
    var activeFontSizeSp by remember { mutableIntStateOf(15) }
    var activeFontFamily by remember { mutableStateOf("Sans") }
    // Inline editing state: edit text right on the PDF page with NO popup dialog!
    var editingPageIdx by remember { mutableStateOf<Int?>(null) }
    var editingAnnotationId by remember { mutableStateOf<Long?>(null) }
    var editingPos by remember { mutableStateOf(0.1f to 0.1f) }
    var editingDraft by remember { mutableStateOf("") }
    var activeStrokePageIdx by remember { mutableStateOf<Int?>(null) }
    var activeStrokePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val safeIndex = currentPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

    fun pdfComposeFont(name: String): FontFamily = when (name.lowercase()) {
        "serif" -> FontFamily.Serif
        "mono", "monospace" -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }

    fun estimateHeightFraction(text: String, fontSizeSp: Float, xFrac: Float): Float {
        val availCharsPerLine = (((1f - xFrac).coerceAtLeast(0.25f) * 595f) / (fontSizeSp * 0.56f)).coerceAtLeast(10f)
        val lineCount = text.split('\n').sumOf { line ->
            ((line.length.coerceAtLeast(1)) / availCharsPerLine).toInt() + 1
        }.coerceAtLeast(1)
        return ((lineCount * fontSizeSp * 1.32f) / 842f).coerceIn(0.025f, 0.45f)
    }

    fun commitInlineText() {
        val pIdx = editingPageIdx ?: return
        val page = pages.getOrNull(pIdx)
        val trimmed = editingDraft.trim()
        if (page != null) {
            val existingId = editingAnnotationId
            val updatedNote = when {
                existingId != null && trimmed.isNotEmpty() -> page.annotations.firstOrNull { it.id == existingId }?.copy(
                    text = trimmed,
                    colorArgb = activeColorArgb,
                    fontSizeSp = activeFontSizeSp.toFloat(),
                    fontFamily = activeFontFamily
                )
                existingId == null && trimmed.isNotEmpty() -> PdfTextAnnotation(
                    id = System.currentTimeMillis(),
                    text = trimmed,
                    xFraction = editingPos.first,
                    yFraction = editingPos.second,
                    colorArgb = activeColorArgb,
                    fontSizeSp = activeFontSizeSp.toFloat(),
                    fontFamily = activeFontFamily
                )
                else -> null
            }
            val rawUpdated = when {
                existingId != null && updatedNote != null -> page.annotations.map {
                    if (it.id == existingId) updatedNote else it
                }
                existingId != null -> page.annotations.filterNot { it.id == existingId }
                updatedNote != null -> page.annotations + updatedNote
                else -> page.annotations
            }
            // Reflow annotations below the edited/added text downward if it pushed ahead and would overlap
            val reflowed = if (updatedNote != null) {
                val sorted = rawUpdated.sortedBy { it.yFraction }.toMutableList()
                val pivotIdx = sorted.indexOfFirst { it.id == updatedNote.id }
                if (pivotIdx >= 0) {
                    var floorY = updatedNote.yFraction + estimateHeightFraction(updatedNote.text, updatedNote.fontSizeSp, updatedNote.xFraction) + 0.008f
                    for (i in (pivotIdx + 1) until sorted.size) {
                        val other = sorted[i]
                        val xClose = kotlin.math.abs(other.xFraction - updatedNote.xFraction) < 0.45f
                        if (xClose && other.yFraction < floorY) {
                            val pushedY = floorY.coerceAtMost(0.94f)
                            sorted[i] = other.copy(yFraction = pushedY)
                            floorY = pushedY + estimateHeightFraction(other.text, other.fontSizeSp, other.xFraction) + 0.008f
                        }
                    }
                }
                sorted
            } else rawUpdated
            pages[pIdx] = page.copy(annotations = reflowed)
        }
        editingPageIdx = null
        editingAnnotationId = null
        editingDraft = ""
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = subTab == 0,
                onClick = { onSubTabChange(0) },
                label = { Text("Scroll & Type Pages") }
            )
            FilterChip(
                selected = subTab == 1,
                onClick = {
                    commitInlineText()
                    onSubTabChange(1)
                },
                label = { Text("Document Text") }
            )
        }

        if (subTab == 1) {
            WordBlockEditorBody(
                blocks = textBlocks,
                onAddHeading = {
                    val uid = (textBlocks.maxOfOrNull { it.uid } ?: 1L) + 1L
                    textBlocks.add(EditableWordBlock.Heading(uid, 2, "Section Heading"))
                },
                onAddParagraph = onAddTextBlock,
                onAddBullet = {
                    val uid = (textBlocks.maxOfOrNull { it.uid } ?: 1L) + 1L
                    textBlocks.add(EditableWordBlock.Paragraph(uid, "", isBullet = true))
                },
                onAddTable = {
                    val uid = (textBlocks.maxOfOrNull { it.uid } ?: 1L) + 1L
                    textBlocks.add(EditableWordBlock.Table(uid, listOf(listOf("Item", "Value"), listOf("Row 1", "100"))))
                }
            )
        } else if (pages.isNotEmpty()) {
            val activePage = pages[safeIndex]

            // Quick jump page strip
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(pages.size) { idx ->
                    FilterChip(
                        selected = idx == safeIndex,
                        onClick = {
                            commitInlineText()
                            onPageIndexChange(idx)
                            scope.launch { listState.animateScrollToItem(idx) }
                        },
                        label = { Text("P${idx + 1}") }
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            commitInlineText()
                            pages.add(EditablePdfPage(pages.size, null))
                            val last = pages.lastIndex
                            onPageIndexChange(last)
                            scope.launch { listState.animateScrollToItem(last) }
                        },
                        label = { Text("+ Page") },
                        leadingIcon = { Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }

            // Compact inline PDF toolbar
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    FilterChip(
                        selected = toolMode == PdfToolMode.ADD_TEXT,
                        onClick = { toolMode = PdfToolMode.ADD_TEXT },
                        label = { Text("Type Text") },
                        leadingIcon = { Icon(Icons.Rounded.TextFields, null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    FilterChip(
                        selected = toolMode == PdfToolMode.DRAW_INK,
                        onClick = {
                            commitInlineText()
                            toolMode = PdfToolMode.DRAW_INK
                        },
                        label = { Text("Draw Ink") },
                        leadingIcon = { Icon(Icons.Rounded.Draw, null, modifier = Modifier.size(16.dp)) }
                    )
                }
                val palette = listOf(
                    AndroidColor.parseColor("#111111"),
                    themePrimaryArgb,
                    AndroidColor.parseColor("#E53935"),
                    AndroidColor.parseColor("#1565C0"),
                    AndroidColor.parseColor("#2E7D32")
                ).distinct()
                items(palette) { argb ->
                    Surface(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (activeColorArgb == argb) 2.5.dp else 1.dp,
                                color = if (activeColorArgb == argb) MaterialTheme.colorScheme.primary else Color.Gray,
                                shape = CircleShape
                            )
                            .clickable { activeColorArgb = argb },
                        color = Color(argb)
                    ) {}
                }
                item {
                    AssistChip(
                        onClick = { activeFontSizeSp = (activeFontSizeSp + 2).let { if (it > 28) 12 else it } },
                        label = { Text("${activeFontSizeSp}pt") }
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            activeFontFamily = when (activeFontFamily) {
                                "Sans" -> "Serif"
                                "Serif" -> "Mono"
                                else -> "Sans"
                            }
                        },
                        label = {
                            Text(
                                text = activeFontFamily,
                                fontFamily = pdfComposeFont(activeFontFamily)
                            )
                        }
                    )
                }
                item {
                    IconButton(onClick = {
                        pages[safeIndex] = activePage.copy(rotationDegrees = (activePage.rotationDegrees + 90) % 360)
                    }) {
                        Icon(Icons.Rounded.RotateRight, "Rotate current page")
                    }
                }
                item {
                    IconButton(onClick = {
                        commitInlineText()
                        if (activePage.strokes.isNotEmpty()) {
                            pages[safeIndex] = activePage.copy(strokes = activePage.strokes.dropLast(1))
                        } else if (activePage.annotations.isNotEmpty()) {
                            pages[safeIndex] = activePage.copy(annotations = activePage.annotations.dropLast(1))
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, "Undo last")
                    }
                }
                if (pages.size > 1) {
                    item {
                        IconButton(onClick = {
                            commitInlineText()
                            pages.removeAt(safeIndex)
                            onPageIndexChange((safeIndex - 1).coerceAtLeast(0))
                        }) {
                            Icon(Icons.Rounded.Delete, "Delete current page", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            if (toolMode == PdfToolMode.ADD_TEXT && editingPageIdx == null) {
                Text(
                    text = "Tap anywhere on a page below to type directly · scroll freely down all pages",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }

            // Continuous vertically scrollable stack of PDF pages with lazy page rendering
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(pages, key = { idx, p -> "${p.pageIndex}_$idx" }) { pageIdx, page ->
                    // Lazy render this page's bitmap only when it enters the viewport
                    LaunchedEffect(sourcePdfFile, page.pageIndex, page.backgroundBitmap == null) {
                        val fileCopy = sourcePdfFile
                        if (fileCopy != null && page.backgroundBitmap == null && page.pageIndex >= 0) {
                            val bmp = withContext(Dispatchers.IO) {
                                renderSinglePdfPageBitmap(fileCopy, page.pageIndex, isLowRamDevice)
                            }
                            if (bmp != null && pageIdx < pages.size) {
                                val current = pages[pageIdx]
                                if (current.backgroundBitmap == null) {
                                    pages[pageIdx] = current.copy(backgroundBitmap = bmp)
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Page ${pageIdx + 1} of ${pages.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (pageIdx == safeIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (pageIdx == safeIndex) FontWeight.Bold else FontWeight.Normal
                            )
                            if (page.annotations.isNotEmpty() || page.strokes.isNotEmpty()) {
                                Text(
                                    text = "${page.annotations.size} text · ${page.strokes.size} ink",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(595f / 842f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .border(
                                    width = if (pageIdx == safeIndex) 1.5.dp else 1.dp,
                                    color = if (pageIdx == safeIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .pointerInput(pageIdx, toolMode, activeColorArgb) {
                                    if (toolMode == PdfToolMode.ADD_TEXT) {
                                        detectTapGestures { offset ->
                                            commitInlineText()
                                            onPageIndexChange(pageIdx)
                                            val xf = (offset.x / size.width.toFloat()).coerceIn(0.03f, 0.78f)
                                            val yf = (offset.y / size.height.toFloat()).coerceIn(0.03f, 0.88f)
                                            editingPageIdx = pageIdx
                                            editingAnnotationId = null
                                            editingPos = xf to yf
                                            editingDraft = ""
                                        }
                                    } else {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                onPageIndexChange(pageIdx)
                                                activeStrokePageIdx = pageIdx
                                                val xf = (start.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                val yf = (start.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                activeStrokePoints = listOf(xf to yf)
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val xf = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                val yf = (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                activeStrokePoints = activeStrokePoints + (xf to yf)
                                            },
                                            onDragEnd = {
                                                if (activeStrokePoints.size >= 2 && pageIdx < pages.size) {
                                                    val current = pages[pageIdx]
                                                    pages[pageIdx] = current.copy(
                                                        strokes = current.strokes + PdfInkStroke(
                                                            points = activeStrokePoints,
                                                            colorArgb = activeColorArgb,
                                                            strokeWidth = 4.5f
                                                        )
                                                    )
                                                }
                                                activeStrokePoints = emptyList()
                                                activeStrokePageIdx = null
                                            }
                                        )
                                    }
                                }
                        ) {
                            page.backgroundBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "PDF Page ${pageIdx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val drawList = if (activeStrokePageIdx == pageIdx && activeStrokePoints.size >= 2) {
                                    page.strokes + PdfInkStroke(activeStrokePoints, activeColorArgb, 4.5f)
                                } else {
                                    page.strokes
                                }
                                drawList.forEach { stroke ->
                                    if (stroke.points.size >= 2) {
                                        val path = Path()
                                        val first = stroke.points.first()
                                        path.moveTo(first.first * size.width, first.second * size.height)
                                        for (i in 1 until stroke.points.size) {
                                            val pt = stroke.points[i]
                                            path.lineTo(pt.first * size.width, pt.second * size.height)
                                        }
                                        drawPath(
                                            path = path,
                                            color = Color(stroke.colorArgb),
                                            style = Stroke(width = stroke.strokeWidth * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                        )
                                    }
                                }
                            }

                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val wPx = constraints.maxWidth.toFloat()
                                val hPx = constraints.maxHeight.toFloat()

                                // Render committed text annotations (hide the one currently open inline to prevent double letters)
                                page.annotations.forEach { note ->
                                    if (editingPageIdx == pageIdx && editingAnnotationId == note.id) return@forEach
                                    Text(
                                        text = note.text,
                                        color = Color(note.colorArgb),
                                        fontFamily = pdfComposeFont(note.fontFamily),
                                        fontWeight = FontWeight.Normal,
                                        fontSize = (note.fontSizeSp * 0.85f).sp,
                                        modifier = Modifier
                                            .offset {
                                                IntOffset((note.xFraction * wPx).roundToInt(), (note.yFraction * hPx).roundToInt())
                                            }
                                            .clickable {
                                                commitInlineText()
                                                onPageIndexChange(pageIdx)
                                                editingPageIdx = pageIdx
                                                editingAnnotationId = note.id
                                                editingPos = note.xFraction to note.yFraction
                                                editingDraft = note.text
                                                activeColorArgb = note.colorArgb
                                                activeFontSizeSp = note.fontSizeSp.roundToInt().coerceIn(10, 36)
                                                activeFontFamily = note.fontFamily
                                            }
                                    )
                                }

                                // Direct inline typing cursor right at the tapped position (no popup AlertDialog!)
                                if (editingPageIdx == pageIdx) {
                                    val focusRequester = remember(pageIdx, editingAnnotationId, editingPos) { FocusRequester() }
                                    LaunchedEffect(pageIdx, editingAnnotationId, editingPos) {
                                        runCatching { focusRequester.requestFocus() }
                                    }
                                    Column(
                                        modifier = Modifier.offset {
                                            IntOffset(
                                                (editingPos.first * wPx).roundToInt().coerceIn(4, (wPx - 160f).toInt().coerceAtLeast(4)),
                                                (editingPos.second * hPx).roundToInt().coerceIn(4, (hPx - 64f).toInt().coerceAtLeast(4))
                                            )
                                        }
                                    ) {
                                        BasicTextField(
                                            value = editingDraft,
                                            onValueChange = { editingDraft = it },
                                            textStyle = TextStyle(
                                                color = Color(activeColorArgb),
                                                fontFamily = pdfComposeFont(activeFontFamily),
                                                fontSize = (activeFontSizeSp * 0.88f).sp,
                                                fontWeight = FontWeight.Normal
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            modifier = Modifier
                                                .widthIn(min = 120.dp, max = 260.dp)
                                                .background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(4.dp))
                                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                                .focusRequester(focusRequester),
                                            decorationBox = { inner ->
                                                if (editingDraft.isEmpty()) {
                                                    Text("Type here…", color = Color.Gray, fontSize = 13.sp)
                                                }
                                                inner()
                                            }
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(top = 3.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { commitInlineText() }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = "Keep text",
                                                    tint = Color.White,
                                                    modifier = Modifier
                                                        .padding(5.dp)
                                                        .size(16.dp)
                                                )
                                            }
                                            Surface(
                                                shape = CircleShape,
                                                color = Color(0xFFD32F2F),
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable {
                                                        editingDraft = ""
                                                        commitInlineText()
                                                    }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Remove text",
                                                    tint = Color.White,
                                                    modifier = Modifier
                                                        .padding(5.dp)
                                                        .size(16.dp)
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
        }
    }
}

private fun readPdfPageCountFast(pdfFile: File): Int = runCatching {
    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { it.pageCount }
    }
}.getOrDefault(1)

private fun renderSinglePdfPageBitmap(pdfFile: File, pageIndex: Int, lowRam: Boolean): Bitmap? = runCatching {
    val maxW = if (lowRam) 780 else 1120
    val maxH = if (lowRam) 1100 else 1580
    val scale = if (lowRam) 1.0f else 1.25f
    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            if (pageIndex !in 0 until renderer.pageCount) return@use null
            renderer.openPage(pageIndex).use { page ->
                val w = (page.width * scale).toInt().coerceIn(320, maxW)
                val h = (page.height * scale).toInt().coerceIn(320, maxH)
                val argb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                argb.eraseColor(AndroidColor.WHITE)
                page.render(argb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                if (lowRam) {
                    val compact = argb.copy(Bitmap.Config.RGB_565, false)
                    if (compact != null) {
                        argb.recycle()
                        compact
                    } else argb
                } else argb
            }
        }
    }
}.getOrNull()
