package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.automirrored.rounded.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatClear
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.converter.DocxBlock
import com.example.converter.EditableWordBlock
import com.example.converter.InlineTextSpan
import com.example.converter.LatexEngine
import com.example.converter.OoxmlBuilders
import com.example.converter.SpreadsheetFormulaEngine
import org.json.JSONArray
import org.json.JSONObject

private val WORD_FONT_FAMILIES = listOf(
    "Calibri",
    "Times New Roman",
    "Georgia",
    "Arial",
    "Roboto",
    "Courier New"
)

private val WORD_FONT_SIZES_SP = listOf(10f, 12f, 14f, 15f, 18f, 20f, 24f, 28f, 36f, 48f)

private val WORD_HIGHLIGHT_SWATCHES: List<Pair<String?, String>> = listOf(
    null to "None",
    "FFF59D" to "Yellow",
    "C8E6C9" to "Green",
    "B2EBF2" to "Cyan",
    "F8BBD0" to "Pink",
    "FFE0B2" to "Orange",
    "E1BEE7" to "Lavender"
)

private val WORD_TEXT_COLOR_SWATCHES: List<Pair<String?, String>> = listOf(
    null to "Auto",
    "1B1528" to "Black",
    "5B00D6" to "Purple",
    "D32F2F" to "Red",
    "1565C0" to "Blue",
    "2E7D32" to "Green",
    "E65100" to "Orange"
)

private fun parseHexColorOrNull(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return runCatching { Color(android.graphics.Color.parseColor("#${hex.removePrefix("#")}")) }.getOrNull()
}

private fun composeTextAlign(alignment: String): TextAlign = when (alignment.uppercase()) {
    "CENTER" -> TextAlign.Center
    "RIGHT" -> TextAlign.End
    else -> TextAlign.Start
}

private fun composeFontFamilyForName(fontName: String): FontFamily {
    return when {
        fontName.contains("Times", ignoreCase = true) ||
            fontName.contains("Georgia", ignoreCase = true) -> FontFamily.Serif
        fontName.contains("Courier", ignoreCase = true) -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }
}

private val WORD_BULLET_STYLES: List<Pair<String, String>> = listOf(
    "•" to "Dot (•)",
    "◦" to "Circle (◦)",
    "▪" to "Square (▪)",
    "→" to "Arrow (→)",
    "✓" to "Check (✓)",
    "1." to "Numbered (1. 2. 3.)",
    "a." to "Letters (a. b. c.)",
    "i." to "Roman (i. ii. iii.)"
)

private val ROMAN_NUMERALS = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii")

private fun formatFontSizeLabel(size: Float): String {
    val rounded = (size * 10f).roundToInt() / 10f
    return if (abs(rounded - rounded.roundToInt()) < 0.05f) {
        rounded.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

private fun nextBulletMarker(current: String): String {
    val trimmed = current.trim()
    val numMatch = Regex("^(\\d+)\\.$").matchEntire(trimmed)
    if (numMatch != null) {
        val next = (numMatch.groupValues[1].toIntOrNull() ?: 1) + 1
        return "$next."
    }
    if (trimmed.length == 2 && trimmed[1] == '.' && trimmed[0] in 'a'..'y') {
        return "${trimmed[0] + 1}."
    }
    val romanIdx = ROMAN_NUMERALS.indexOf(trimmed.removeSuffix(".").lowercase(Locale.US))
    if (trimmed.endsWith(".") && romanIdx >= 0 && romanIdx + 1 < ROMAN_NUMERALS.size) {
        return "${ROMAN_NUMERALS[romanIdx + 1]}."
    }
    return trimmed.ifEmpty { "•" }
}

private fun savePickedImageToCache(context: Context, uri: Uri): Triple<String, Int, Int>? {
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val maxDim = 1024
        var sample = 1
        while (boundsOpts.outWidth / sample > maxDim || boundsOpts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return@runCatching null
        val dir = File(context.cacheDir, "editor_images").apply { mkdirs() }
        val outFile = File(dir, "img_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        val w = bmp.width
        val h = bmp.height
        bmp.recycle()
        Triple(outFile.absolutePath, w, h)
    }.getOrNull()
}

@Composable
fun WordBlockEditorBody(
    blocks: MutableList<EditableWordBlock>,
    onAddHeading: () -> Unit,
    onAddParagraph: () -> Unit,
    onAddBullet: () -> Unit,
    onAddTable: () -> Unit,
    nextUidProvider: () -> Long = { System.nanoTime() }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    // Keep activeUid stable even when blocks are added/removed (fixing Enter-on-bullet jumping back to block 0!)
    var activeUid by remember { mutableStateOf(blocks.firstOrNull()?.uid) }
    var pendingFocusUid by remember { mutableStateOf<Long?>(null) }
    val focusRequesters = remember { mutableStateMapOf<Long, FocusRequester>() }
    val textValues = remember { mutableStateMapOf<Long, TextFieldValue>() }
    LaunchedEffect(blocks.size) {
        if (activeUid == null || blocks.none { it.uid == activeUid }) {
            activeUid = blocks.firstOrNull()?.uid
        }
    }
    LaunchedEffect(pendingFocusUid, blocks.size) {
        val targetUid = pendingFocusUid ?: return@LaunchedEffect
        val targetIdx = blocks.indexOfFirst { it.uid == targetUid }
        if (targetIdx >= 0) {
            runCatching { listState.animateScrollToItem(targetIdx) }
            delay(32L)
            runCatching { focusRequesters[targetUid]?.requestFocus() }
            pendingFocusUid = null
        }
    }
    var paperMode by remember { mutableStateOf(true) }
    var showFontMenu by remember { mutableStateOf(false) }
    var showSizeDialog by remember { mutableStateOf(false) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showBulletMenu by remember { mutableStateOf(false) }
    var showHighlightRow by remember { mutableStateOf(false) }
    var showColorRow by remember { mutableStateOf(false) }
    var showFindReplaceDialog by remember { mutableStateOf(false) }
    var caseModeIndex by remember { mutableIntStateOf(0) }

    val undoStack = remember { androidx.compose.runtime.mutableStateListOf<List<EditableWordBlock>>() }
    val redoStack = remember { androidx.compose.runtime.mutableStateListOf<List<EditableWordBlock>>() }

    fun safeTextValueFor(uid: Long, text: String): TextFieldValue {
        val existing = textValues[uid]
        return if (existing != null && existing.text == text) {
            val s = existing.selection.start.coerceIn(0, text.length)
            val e = existing.selection.end.coerceIn(0, text.length)
            if (s == existing.selection.start && e == existing.selection.end) existing
            else existing.copy(selection = TextRange(s, e))
        } else {
            val sel = existing?.selection?.let {
                TextRange(it.start.coerceIn(0, text.length), it.end.coerceIn(0, text.length))
            } ?: TextRange(text.length)
            TextFieldValue(text = text, selection = sel)
        }
    }

    fun updateActiveBlockSafe(transform: (EditableWordBlock) -> EditableWordBlock) {
        val idx = blocks.indexOfFirst { it.uid == activeUid }
        if (idx !in blocks.indices) return
        blocks[idx] = transform(blocks[idx])
    }

    fun selectedRangeOnActive(textLen: Int): TextRange? {
        val uid = activeUid ?: return null
        val sel = textValues[uid]?.selection ?: return null
        val min = sel.min.coerceIn(0, textLen)
        val max = sel.max.coerceIn(0, textLen)
        return if (max > min) TextRange(min, max) else null
    }

    fun pushUndoSnapshot() {
        val snap = blocks.toList()
        if (undoStack.lastOrNull() == snap) return
        if (undoStack.size >= 25) undoStack.removeAt(0)
        undoStack.add(snap)
        redoStack.clear()
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        redoStack.add(blocks.toList())
        val prev = undoStack.removeAt(undoStack.lastIndex)
        blocks.clear()
        blocks.addAll(prev)
        activeUid = blocks.firstOrNull { it.uid == activeUid }?.uid ?: blocks.firstOrNull()?.uid
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        undoStack.add(blocks.toList())
        val next = redoStack.removeAt(redoStack.lastIndex)
        blocks.clear()
        blocks.addAll(next)
        activeUid = blocks.firstOrNull { it.uid == activeUid }?.uid ?: blocks.firstOrNull()?.uid
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { savePickedImageToCache(context, uri) }
                if (saved != null) {
                    pushUndoSnapshot()
                    val (path, w, h) = saved
                    val newBlock = EditableWordBlock.ImageBlock(
                        uid = nextUidProvider(),
                        imagePath = path,
                        widthPx = w,
                        heightPx = h
                    )
                    val insertPos = (blocks.indexOfFirst { it.uid == activeUid }.takeIf { it >= 0 } ?: blocks.lastIndex) + 1
                    blocks.add(insertPos.coerceIn(0, blocks.size), newBlock)
                    activeUid = newBlock.uid
                }
            }
        }
    }

    val activeIdx = blocks.indexOfFirst { it.uid == activeUid }.takeIf { it >= 0 } ?: 0
    val activeBlock = blocks.getOrNull(activeIdx)
    val isEditableText = activeBlock is EditableWordBlock.Paragraph || activeBlock is EditableWordBlock.Heading
    val currentFontName = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.fontFamily
        is EditableWordBlock.Heading -> activeBlock.fontFamily
        else -> "Calibri"
    }
    val currentFontSizeSp = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.fontSizeSp
        is EditableWordBlock.Heading -> activeBlock.fontSizeSp ?: if (activeBlock.level == 1) 22f else 18f
        else -> 15f
    }
    val currentBold = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.bold
        is EditableWordBlock.Heading -> activeBlock.bold
        else -> false
    }
    val currentItalic = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.italic
        is EditableWordBlock.Heading -> activeBlock.italic
        else -> false
    }
    val currentUnderline = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.underline
        is EditableWordBlock.Heading -> activeBlock.underline
        else -> false
    }
    val currentStrike = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.strikethrough
        is EditableWordBlock.Heading -> activeBlock.strikethrough
        else -> false
    }
    val currentHighlight = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.highlightHex
        is EditableWordBlock.Heading -> activeBlock.highlightHex
        else -> null
    }
    val currentTextColor = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.textColorHex
        is EditableWordBlock.Heading -> activeBlock.textColorHex
        else -> null
    }
    val currentAlign = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.alignment
        is EditableWordBlock.Heading -> activeBlock.alignment
        else -> "LEFT"
    }
    val currentLineSpacing = when (activeBlock) {
        is EditableWordBlock.Paragraph -> activeBlock.lineSpacing
        is EditableWordBlock.Heading -> activeBlock.lineSpacing
        else -> 1.42f
    }
    val currentBulletStyle = (activeBlock as? EditableWordBlock.Paragraph)?.bulletStyle ?: "•"
    val currentStyleLabel = when (activeBlock) {
        is EditableWordBlock.Heading -> "H${activeBlock.level}"
        is EditableWordBlock.Paragraph -> "Normal"
        is EditableWordBlock.ImageBlock -> "Image"
        else -> "Table"
    }

    fun updateActiveFontSize(newSize: Float) {
        val clamped = ((newSize * 10f).roundToInt() / 10f).coerceIn(6f, 120f)
        pushUndoSnapshot()
        updateActiveBlockSafe { block ->
            val len = when (block) {
                is EditableWordBlock.Paragraph -> block.text.length
                is EditableWordBlock.Heading -> block.text.length
                else -> 0
            }
            val sel = selectedRangeOnActive(len)
            when (block) {
                is EditableWordBlock.Paragraph -> if (sel != null) {
                    block.copy(spans = upsertInlineSpan(block.spans, sel.min, sel.max, len) { it.copy(fontSizeSp = clamped) })
                } else block.copy(fontSizeSp = clamped)
                is EditableWordBlock.Heading -> if (sel != null) {
                    block.copy(spans = upsertInlineSpan(block.spans, sel.min, sel.max, len) { it.copy(fontSizeSp = clamped) })
                } else block.copy(fontSizeSp = clamped)
                else -> block
            }
        }
    }

    fun updateActiveHeadingLevel(level: Int) {
        // level 0 = Normal paragraph, 1..3 = Heading 1..3
        pushUndoSnapshot()
        updateActiveBlockSafe { block ->
            when {
                level == 0 && block is EditableWordBlock.Heading -> {
                    EditableWordBlock.Paragraph(
                        uid = block.uid,
                        text = block.text,
                        bold = false,
                        italic = block.italic,
                        underline = block.underline,
                        strikethrough = block.strikethrough,
                        fontFamily = block.fontFamily,
                        fontSizeSp = 15f,
                        highlightHex = block.highlightHex,
                        textColorHex = block.textColorHex,
                        alignment = block.alignment,
                        spans = block.spans
                    )
                }
                level in 1..3 && block is EditableWordBlock.Paragraph -> {
                    EditableWordBlock.Heading(
                        uid = block.uid,
                        level = level,
                        text = block.text,
                        fontFamily = block.fontFamily,
                        fontSizeSp = when (level) { 1 -> 24f; 2 -> 19f; else -> 16f },
                        bold = true,
                        italic = block.italic,
                        underline = block.underline,
                        strikethrough = block.strikethrough,
                        highlightHex = block.highlightHex,
                        textColorHex = block.textColorHex,
                        alignment = block.alignment,
                        spans = block.spans
                    )
                }
                level in 1..3 && block is EditableWordBlock.Heading -> {
                    block.copy(
                        level = level,
                        fontSizeSp = when (level) { 1 -> 24f; 2 -> 19f; else -> 16f }
                    )
                }
                else -> block
            }
        }
    }

    val paperBg = if (paperMode) Color(0xFFFDFBFF) else MaterialTheme.colorScheme.surfaceContainerLow
    val paperInk = if (paperMode) Color(0xFF1B1528) else MaterialTheme.colorScheme.onSurface
    val paperMuted = if (paperMode) Color(0xFF6B6280) else MaterialTheme.colorScheme.onSurfaceVariant

    val wordCount = remember(blocks.toList()) {
        blocks.sumOf { b ->
            when (b) {
                is EditableWordBlock.Heading -> b.text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                is EditableWordBlock.Paragraph -> b.text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                is EditableWordBlock.Table -> b.rows.flatten().sumOf { c -> c.trim().split(Regex("\\s+")).count { it.isNotEmpty() } }
                is EditableWordBlock.ImageBlock -> b.caption.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // PC-style compact rich formatting ribbon
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Heading / Paragraph Style Picker
                    item {
                        Box {
                            AssistChip(
                                enabled = isEditableText,
                                onClick = { showStyleMenu = true },
                                leadingIcon = { Icon(Icons.Rounded.Title, null, modifier = Modifier.size(16.dp)) },
                                label = { Text(currentStyleLabel, fontWeight = FontWeight.Bold) }
                            )
                            DropdownMenu(expanded = showStyleMenu, onDismissRequest = { showStyleMenu = false }) {
                                listOf(0 to "Normal Text", 1 to "Heading 1 (Title)", 2 to "Heading 2 (Section)", 3 to "Heading 3 (Sub)").forEach { (lvl, lbl) ->
                                    DropdownMenuItem(
                                        text = { Text(lbl, fontWeight = if (lvl > 0) FontWeight.Bold else FontWeight.Normal) },
                                        onClick = {
                                            showStyleMenu = false
                                            updateActiveHeadingLevel(lvl)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    // Font Family
                    item {
                        Box {
                            AssistChip(
                                enabled = isEditableText,
                                onClick = { showFontMenu = true },
                                label = {
                                    Text(
                                        text = currentFontName.substringBefore(' '),
                                        fontFamily = composeFontFamilyForName(currentFontName),
                                        maxLines = 1
                                    )
                                }
                            )
                            DropdownMenu(expanded = showFontMenu, onDismissRequest = { showFontMenu = false }) {
                                WORD_FONT_FAMILIES.forEach { fontOpt ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = fontOpt,
                                                fontFamily = composeFontFamilyForName(fontOpt),
                                                fontWeight = if (fontOpt == currentFontName) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        trailingIcon = if (fontOpt == currentFontName) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                        onClick = {
                                            showFontMenu = false
                                            updateActiveBlockSafe { b ->
                                                when (b) {
                                                    is EditableWordBlock.Paragraph -> b.copy(fontFamily = fontOpt)
                                                    is EditableWordBlock.Heading -> b.copy(fontFamily = fontOpt)
                                                    else -> b
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    // Undo / Redo
                    item {
                        IconButton(
                            enabled = undoStack.isNotEmpty(),
                            onClick = { performUndo() }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", modifier = Modifier.size(18.dp))
                        }
                    }
                    item {
                        IconButton(
                            enabled = redoStack.isNotEmpty(),
                            onClick = { performRedo() }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", modifier = Modifier.size(18.dp))
                        }
                    }
                    // Exact Font Size − [number incl. decimals] +
                    item {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = isEditableText,
                                    onClick = { updateActiveFontSize(currentFontSizeSp - 1f) }
                                ) {
                                    Icon(Icons.Rounded.Remove, "Decrease font size", modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = formatFontSizeLabel(currentFontSizeSp),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable(enabled = isEditableText) { showSizeDialog = true }
                                        .padding(horizontal = 6.dp, vertical = 10.dp)
                                )
                                IconButton(
                                    enabled = isEditableText,
                                    onClick = { updateActiveFontSize(currentFontSizeSp + 1f) }
                                ) {
                                    Icon(Icons.Rounded.Add, "Increase font size", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                    // Bold (selection-scoped when text is highlighted!)
                    item {
                        FilterChip(
                            selected = currentBold,
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                updateActiveBlockSafe { b ->
                                    val len = when (b) {
                                        is EditableWordBlock.Paragraph -> b.text.length
                                        is EditableWordBlock.Heading -> b.text.length
                                        else -> 0
                                    }
                                    val sel = selectedRangeOnActive(len)
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.bold) { it.bold }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(bold = !curOn) })
                                        } else b.copy(bold = !b.bold)
                                        is EditableWordBlock.Heading -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.bold) { it.bold }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(bold = !curOn) })
                                        } else b.copy(bold = !b.bold)
                                        else -> b
                                    }
                                }
                            },
                            label = { Text("B", fontWeight = FontWeight.ExtraBold) }
                        )
                    }
                    // Italic (selection-scoped when text is highlighted!)
                    item {
                        FilterChip(
                            selected = currentItalic,
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                updateActiveBlockSafe { b ->
                                    val len = when (b) {
                                        is EditableWordBlock.Paragraph -> b.text.length
                                        is EditableWordBlock.Heading -> b.text.length
                                        else -> 0
                                    }
                                    val sel = selectedRangeOnActive(len)
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.italic) { it.italic }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(italic = !curOn) })
                                        } else b.copy(italic = !b.italic)
                                        is EditableWordBlock.Heading -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.italic) { it.italic }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(italic = !curOn) })
                                        } else b.copy(italic = !b.italic)
                                        else -> b
                                    }
                                }
                            },
                            label = { Text("I", fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold) }
                        )
                    }
                    // Underline (selection-scoped when text is highlighted!)
                    item {
                        FilterChip(
                            selected = currentUnderline,
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                updateActiveBlockSafe { b ->
                                    val len = when (b) {
                                        is EditableWordBlock.Paragraph -> b.text.length
                                        is EditableWordBlock.Heading -> b.text.length
                                        else -> 0
                                    }
                                    val sel = selectedRangeOnActive(len)
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.underline) { it.underline }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(underline = !curOn) })
                                        } else b.copy(underline = !b.underline)
                                        is EditableWordBlock.Heading -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.underline) { it.underline }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(underline = !curOn) })
                                        } else b.copy(underline = !b.underline)
                                        else -> b
                                    }
                                }
                            },
                            label = { Text("U", textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Bold) }
                        )
                    }
                    // Strikethrough (selection-scoped when text is highlighted!)
                    item {
                        FilterChip(
                            selected = currentStrike,
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                updateActiveBlockSafe { b ->
                                    val len = when (b) {
                                        is EditableWordBlock.Paragraph -> b.text.length
                                        is EditableWordBlock.Heading -> b.text.length
                                        else -> 0
                                    }
                                    val sel = selectedRangeOnActive(len)
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.strikethrough) { it.strikethrough }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(strikethrough = !curOn) })
                                        } else b.copy(strikethrough = !b.strikethrough)
                                        is EditableWordBlock.Heading -> if (sel != null) {
                                            val curOn = effectiveSpanBool(b.spans, sel.min, sel.max, b.strikethrough) { it.strikethrough }
                                            b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(strikethrough = !curOn) })
                                        } else b.copy(strikethrough = !b.strikethrough)
                                        else -> b
                                    }
                                }
                            },
                            label = { Icon(Icons.Rounded.FormatStrikethrough, "Strikethrough", modifier = Modifier.size(16.dp)) }
                        )
                    }
                    // Highlight Background Color
                    item {
                        FilterChip(
                            selected = showHighlightRow || currentHighlight != null,
                            enabled = isEditableText,
                            onClick = {
                                showHighlightRow = !showHighlightRow
                                if (showHighlightRow) showColorRow = false
                            },
                            label = {
                                Icon(
                                    Icons.Rounded.FormatColorFill,
                                    "Text highlight background",
                                    tint = parseHexColorOrNull(currentHighlight) ?: MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    // Text Color
                    item {
                        FilterChip(
                            selected = showColorRow || currentTextColor != null,
                            enabled = isEditableText,
                            onClick = {
                                showColorRow = !showColorRow
                                if (showColorRow) showHighlightRow = false
                            },
                            label = {
                                Icon(
                                    Icons.Rounded.FormatColorText,
                                    "Text color",
                                    tint = parseHexColorOrNull(currentTextColor) ?: MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    // Alignment Cycle
                    item {
                        AssistChip(
                            enabled = isEditableText,
                            onClick = {
                                when (currentAlign.uppercase()) {
                                    "LEFT" -> "CENTER"
                                    "CENTER" -> "RIGHT"
                                    else -> "LEFT"
                                }.let { nextAlign ->
                                    updateActiveBlockSafe { b ->
                                        when (b) {
                                            is EditableWordBlock.Paragraph -> b.copy(alignment = nextAlign)
                                            is EditableWordBlock.Heading -> b.copy(alignment = nextAlign)
                                            else -> b
                                        }
                                    }
                                }
                            },
                            label = {
                                Icon(
                                    imageVector = when (currentAlign.uppercase()) {
                                        "CENTER" -> Icons.Rounded.FormatAlignCenter
                                        "RIGHT" -> Icons.AutoMirrored.Rounded.FormatAlignRight
                                        else -> Icons.AutoMirrored.Rounded.FormatAlignLeft
                                    },
                                    contentDescription = "Cycle alignment ($currentAlign)",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    // Bullet & Numbering Toggle + Style Dropdown
                    item {
                        val isBullet = (activeBlock as? EditableWordBlock.Paragraph)?.isBullet == true
                        Box {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = isBullet,
                                    enabled = activeBlock is EditableWordBlock.Paragraph,
                                    onClick = {
                                        pushUndoSnapshot()
                                        updateActiveBlockSafe { b ->
                                            if (b is EditableWordBlock.Paragraph) {
                                                b.copy(
                                                    isBullet = !b.isBullet,
                                                    bulletStyle = b.bulletStyle.ifBlank { "•" }
                                                )
                                            } else b
                                        }
                                    },
                                    label = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, "Toggle bullet", modifier = Modifier.size(16.dp))
                                            Text(currentBulletStyle, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                )
                                IconButton(
                                    enabled = activeBlock is EditableWordBlock.Paragraph,
                                    onClick = { showBulletMenu = true }
                                ) {
                                    Icon(Icons.Rounded.ArrowDropDown, "Choose bullet or numbering style")
                                }
                            }
                            DropdownMenu(expanded = showBulletMenu, onDismissRequest = { showBulletMenu = false }) {
                                WORD_BULLET_STYLES.forEach { (marker, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        trailingIcon = if (isBullet && currentBulletStyle == marker) {
                                            { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                        onClick = {
                                            showBulletMenu = false
                                            pushUndoSnapshot()
                                            updateActiveBlockSafe { b ->
                                                if (b is EditableWordBlock.Paragraph) b.copy(isBullet = true, bulletStyle = marker) else b
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    // Outdent / Indent
                    item {
                        IconButton(
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                updateActiveBlockSafe { b ->
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> b.copy(indentLevel = (b.indentLevel - 1).coerceAtLeast(0))
                                        is EditableWordBlock.Heading -> b.copy(indentLevel = (b.indentLevel - 1).coerceAtLeast(0))
                                        else -> b
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.FormatIndentDecrease, "Decrease indent", modifier = Modifier.size(18.dp))
                        }
                    }
                    item {
                        IconButton(
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                updateActiveBlockSafe { b ->
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> b.copy(indentLevel = (b.indentLevel + 1).coerceAtMost(4))
                                        is EditableWordBlock.Heading -> b.copy(indentLevel = (b.indentLevel + 1).coerceAtMost(4))
                                        else -> b
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.FormatIndentIncrease, "Increase indent", modifier = Modifier.size(18.dp))
                        }
                    }
                    // Line spacing cycle
                    item {
                        AssistChip(
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                val nextSpacing = when {
                                    currentLineSpacing < 1.1f -> 1.15f
                                    currentLineSpacing < 1.4f -> 1.5f
                                    currentLineSpacing < 1.8f -> 2.0f
                                    else -> 1.0f
                                }
                                updateActiveBlockSafe { b ->
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> b.copy(lineSpacing = nextSpacing)
                                        is EditableWordBlock.Heading -> b.copy(lineSpacing = nextSpacing)
                                        else -> b
                                    }
                                }
                            },
                            leadingIcon = { Icon(Icons.Rounded.FormatLineSpacing, null, modifier = Modifier.size(16.dp)) },
                            label = { Text(formatFontSizeLabel(currentLineSpacing)) }
                        )
                    }
                    // Case Transform (Aa -> AA -> aa) - selection-scoped when text is selected!
                    item {
                        AssistChip(
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                val mode = caseModeIndex % 3
                                caseModeIndex++
                                val transform: (String) -> String = { s ->
                                    when (mode) {
                                        0 -> s.uppercase(Locale.getDefault())
                                        1 -> s.lowercase(Locale.getDefault())
                                        else -> s.split(" ").joinToString(" ") { w ->
                                            w.lowercase(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }
                                        }
                                    }
                                }
                                updateActiveBlockSafe { b ->
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> {
                                            val sel = selectedRangeOnActive(b.text.length)
                                            val updated = if (sel != null) {
                                                b.text.substring(0, sel.min) + transform(b.text.substring(sel.min, sel.max)) + b.text.substring(sel.max)
                                            } else transform(b.text)
                                            textValues[b.uid] = TextFieldValue(updated, sel ?: TextRange(updated.length))
                                            b.copy(text = updated)
                                        }
                                        is EditableWordBlock.Heading -> {
                                            val sel = selectedRangeOnActive(b.text.length)
                                            val updated = if (sel != null) {
                                                b.text.substring(0, sel.min) + transform(b.text.substring(sel.min, sel.max)) + b.text.substring(sel.max)
                                            } else transform(b.text)
                                            textValues[b.uid] = TextFieldValue(updated, sel ?: TextRange(updated.length))
                                            b.copy(text = updated)
                                        }
                                        else -> b
                                    }
                                }
                            },
                            label = { Text("Aa", fontWeight = FontWeight.Bold) }
                        )
                    }
                    // Clear Formatting (selection-scoped when text is selected!)
                    item {
                        IconButton(
                            enabled = isEditableText,
                            onClick = {
                                pushUndoSnapshot()
                                updateActiveBlockSafe { b ->
                                    val len = when (b) {
                                        is EditableWordBlock.Paragraph -> b.text.length
                                        is EditableWordBlock.Heading -> b.text.length
                                        else -> 0
                                    }
                                    val sel = selectedRangeOnActive(len)
                                    when (b) {
                                        is EditableWordBlock.Paragraph -> if (sel != null) {
                                            b.copy(spans = b.spans.filterNot { it.start < sel.max && it.end > sel.min })
                                        } else b.copy(
                                            bold = false, italic = false, underline = false, strikethrough = false,
                                            highlightHex = null, textColorHex = null, fontFamily = "Calibri",
                                            fontSizeSp = 15f, alignment = "LEFT", lineSpacing = 1.42f, indentLevel = 0,
                                            spans = emptyList()
                                        )
                                        is EditableWordBlock.Heading -> if (sel != null) {
                                            b.copy(spans = b.spans.filterNot { it.start < sel.max && it.end > sel.min })
                                        } else b.copy(
                                            italic = false, underline = false, strikethrough = false,
                                            highlightHex = null, textColorHex = null, fontFamily = "Calibri",
                                            fontSizeSp = null, alignment = "LEFT", lineSpacing = 1.25f, indentLevel = 0,
                                            spans = emptyList()
                                        )
                                        else -> b
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.FormatClear, "Clear formatting", modifier = Modifier.size(18.dp))
                        }
                    }
                    // Find & Replace
                    item {
                        IconButton(onClick = { showFindReplaceDialog = true }) {
                            Icon(Icons.Rounded.FindReplace, "Find and replace", modifier = Modifier.size(18.dp))
                        }
                    }
                    // Insert Image via Photo Picker
                    item {
                        AssistChip(
                            onClick = {
                                imagePickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Image") }
                        )
                    }
                    item {
                        AssistChip(onClick = { pushUndoSnapshot(); onAddHeading() }, label = { Text("+ Heading") })
                    }
                    item {
                        AssistChip(onClick = { pushUndoSnapshot(); onAddParagraph() }, label = { Text("+ Text") })
                    }
                    item {
                        AssistChip(onClick = { pushUndoSnapshot(); onAddBullet() }, label = { Text("+ Bullet") })
                    }
                    item {
                        AssistChip(onClick = { pushUndoSnapshot(); onAddTable() }, label = { Text("+ Table") })
                    }
                    item {
                        FilterChip(
                            selected = paperMode,
                            onClick = { paperMode = !paperMode },
                            label = { Text("Paper") },
                            leadingIcon = { Icon(Icons.Rounded.LightMode, null, modifier = Modifier.size(15.dp)) }
                        )
                    }
                }

                // Inline Highlight Background Swatch Bar
                if (showHighlightRow && isEditableText) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            Text("Highlight:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(WORD_HIGHLIGHT_SWATCHES) { (hex, label) ->
                            val selected = currentHighlight == hex
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = parseHexColorOrNull(hex) ?: MaterialTheme.colorScheme.surfaceContainerHighest,
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        pushUndoSnapshot()
                                        updateActiveBlockSafe { b ->
                                            val len = when (b) {
                                                is EditableWordBlock.Paragraph -> b.text.length
                                                is EditableWordBlock.Heading -> b.text.length
                                                else -> 0
                                            }
                                            val sel = selectedRangeOnActive(len)
                                            when (b) {
                                                is EditableWordBlock.Paragraph -> if (sel != null) {
                                                    b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(highlightHex = hex ?: "") })
                                                } else b.copy(highlightHex = hex)
                                                is EditableWordBlock.Heading -> if (sel != null) {
                                                    b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(highlightHex = hex ?: "") })
                                                } else b.copy(highlightHex = hex)
                                                else -> b
                                            }
                                        }
                                    }
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hex == null) MaterialTheme.colorScheme.onSurface else Color(0xFF1B1528),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Inline Text Color Swatch Bar (selection-scoped when text is highlighted!)
                if (showColorRow && isEditableText) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item {
                            Text("Text color:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(WORD_TEXT_COLOR_SWATCHES) { (hex, label) ->
                            val selected = currentTextColor == hex
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = parseHexColorOrNull(hex) ?: MaterialTheme.colorScheme.surfaceContainerHighest,
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        pushUndoSnapshot()
                                        updateActiveBlockSafe { b ->
                                            val len = when (b) {
                                                is EditableWordBlock.Paragraph -> b.text.length
                                                is EditableWordBlock.Heading -> b.text.length
                                                else -> 0
                                            }
                                            val sel = selectedRangeOnActive(len)
                                            when (b) {
                                                is EditableWordBlock.Paragraph -> if (sel != null) {
                                                    b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(textColorHex = hex ?: "") })
                                                } else b.copy(textColorHex = hex)
                                                is EditableWordBlock.Heading -> if (sel != null) {
                                                    b.copy(spans = upsertInlineSpan(b.spans, sel.min, sel.max, len) { it.copy(textColorHex = hex ?: "") })
                                                } else b.copy(textColorHex = hex)
                                                else -> b
                                            }
                                        }
                                    }
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hex == null) MaterialTheme.colorScheme.onSurface else Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Exact Font Size Dialog (supports decimal sizes like 20.4!)
        if (showSizeDialog && isEditableText) {
            var sizeInput by remember(currentFontSizeSp) { mutableStateOf(formatFontSizeLabel(currentFontSizeSp)) }
            AlertDialog(
                onDismissRequest = { showSizeDialog = false },
                title = { Text("Font size (pt)") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sizeInput,
                            onValueChange = { raw ->
                                val cleaned = buildString {
                                    var seenDot = false
                                    for (ch in raw) {
                                        if (ch.isDigit()) append(ch)
                                        else if (ch == '.' && !seenDot) {
                                            seenDot = true
                                            append(ch)
                                        }
                                    }
                                }.take(5)
                                sizeInput = cleaned
                            },
                            singleLine = true,
                            label = { Text("Enter size (6–120, decimals OK)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(WORD_FONT_SIZES_SP) { preset ->
                                FilterChip(
                                    selected = sizeInput.toFloatOrNull() == preset,
                                    onClick = { sizeInput = formatFontSizeLabel(preset) },
                                    label = { Text(formatFontSizeLabel(preset)) }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        sizeInput.toFloatOrNull()?.let { updateActiveFontSize(it) }
                        showSizeDialog = false
                    }) { Text("Apply") }
                },
                dismissButton = {
                    TextButton(onClick = { showSizeDialog = false }) { Text("Cancel") }
                }
            )
        }

        // Find & Replace Dialog
        if (showFindReplaceDialog) {
            var findText by remember { mutableStateOf("") }
            var replaceText by remember { mutableStateOf("") }
            var matchCount by remember(findText, blocks.toList()) {
                mutableIntStateOf(
                    if (findText.isEmpty()) 0
                    else blocks.sumOf { b ->
                        when (b) {
                            is EditableWordBlock.Heading -> Regex(Regex.escape(findText), RegexOption.IGNORE_CASE).findAll(b.text).count()
                            is EditableWordBlock.Paragraph -> Regex(Regex.escape(findText), RegexOption.IGNORE_CASE).findAll(b.text).count()
                            is EditableWordBlock.Table -> b.rows.flatten().sumOf { c -> Regex(Regex.escape(findText), RegexOption.IGNORE_CASE).findAll(c).count() }
                            is EditableWordBlock.ImageBlock -> 0
                        }
                    }
                )
            }
            AlertDialog(
                onDismissRequest = { showFindReplaceDialog = false },
                title = { Text("Find & Replace") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = findText,
                            onValueChange = { findText = it },
                            singleLine = true,
                            label = { Text("Find") },
                            supportingText = {
                                if (findText.isNotEmpty()) Text("$matchCount match(es) found")
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = replaceText,
                            onValueChange = { replaceText = it },
                            singleLine = true,
                            label = { Text("Replace with") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = findText.isNotEmpty() && matchCount > 0,
                        onClick = {
                            pushUndoSnapshot()
                            val rx = Regex(Regex.escape(findText), RegexOption.IGNORE_CASE)
                            for (i in blocks.indices) {
                                blocks[i] = when (val b = blocks[i]) {
                                    is EditableWordBlock.Heading -> b.copy(text = rx.replace(b.text, Regex.escapeReplacement(replaceText)))
                                    is EditableWordBlock.Paragraph -> b.copy(text = rx.replace(b.text, Regex.escapeReplacement(replaceText)))
                                    is EditableWordBlock.Table -> b.copy(rows = b.rows.map { r -> r.map { c -> rx.replace(c, Regex.escapeReplacement(replaceText)) } })
                                    is EditableWordBlock.ImageBlock -> b
                                }
                            }
                            showFindReplaceDialog = false
                        }
                    ) { Text("Replace All") }
                },
                dismissButton = {
                    TextButton(onClick = { showFindReplaceDialog = false }) { Text("Close") }
                }
            )
        }

        // Paper Sheet Container (low-elevation for smooth low-RAM scrolling)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(12.dp),
                color = paperBg,
                tonalElevation = 1.dp,
                shadowElevation = 1.dp
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(blocks, key = { _, b -> b.uid }) { _, block ->
                        val isActive = block.uid == activeUid
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isActive) Color(0xFF6535CA).copy(alpha = 0.05f) else Color.Transparent
                                )
                                .clickable { activeUid = block.uid }
                                .padding(horizontal = 4.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(if (block is EditableWordBlock.Table) 56.dp else 24.dp)
                                    .background(
                                        if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        RoundedCornerShape(2.dp)
                                    )
                            )
                            Spacer(Modifier.width(6.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                when (block) {
                                    is EditableWordBlock.Heading -> {
                                        val hSize = (block.fontSizeSp ?: if (block.level == 1) 22f else 18f).sp
                                        val hBg = parseHexColorOrNull(block.highlightHex)
                                        val hColor = parseHexColorOrNull(block.textColorHex) ?: Color(0xFF4F2B9E)
                                        val hDeco = when {
                                            block.underline && block.strikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                                            block.underline -> TextDecoration.Underline
                                            block.strikethrough -> TextDecoration.LineThrough
                                            else -> TextDecoration.None
                                        }
                                        val requester = remember(block.uid) { FocusRequester() }
                                        androidx.compose.runtime.DisposableEffect(block.uid, requester) {
                                            focusRequesters[block.uid] = requester
                                            onDispose {
                                                if (focusRequesters[block.uid] === requester) {
                                                    focusRequesters.remove(block.uid)
                                                }
                                            }
                                        }
                                        val fieldValue = safeTextValueFor(block.uid, block.text)
                                        val spanTransform = remember(block.spans) {
                                            buildInlineSpanVisualTransformation(block.spans)
                                        }
                                        BasicTextField(
                                            value = fieldValue,
                                            onValueChange = { newTfv ->
                                                activeUid = block.uid
                                                textValues[block.uid] = newTfv
                                                val curIdx = blocks.indexOfFirst { it.uid == block.uid }
                                                if (curIdx !in blocks.indices) return@BasicTextField
                                                val curBlock = blocks[curIdx] as? EditableWordBlock.Heading ?: return@BasicTextField
                                                if (newTfv.text != curBlock.text) {
                                                    val shifted = shiftInlineSpans(curBlock.spans, curBlock.text, newTfv.text)
                                                    blocks[curIdx] = curBlock.copy(text = newTfv.text, spans = shifted)
                                                }
                                            },
                                            visualTransformation = spanTransform,
                                            textStyle = TextStyle(
                                                color = hColor,
                                                fontSize = hSize,
                                                fontFamily = composeFontFamilyForName(block.fontFamily),
                                                fontWeight = if (block.bold) FontWeight.Bold else FontWeight.Normal,
                                                fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                                                textDecoration = hDeco,
                                                textAlign = composeTextAlign(block.alignment)
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(requester)
                                                .then(
                                                    if (hBg != null) Modifier.background(hBg, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 2.dp)
                                                    else Modifier
                                                ),
                                            decorationBox = { inner ->
                                                if (block.text.isEmpty()) {
                                                    Text("Heading…", color = paperMuted, fontSize = hSize, fontWeight = FontWeight.Bold)
                                                }
                                                inner()
                                            }
                                        )
                                    }
                                    is EditableWordBlock.Paragraph -> {
                                        val pBg = parseHexColorOrNull(block.highlightHex)
                                        val pColor = parseHexColorOrNull(block.textColorHex) ?: paperInk
                                        val pDeco = when {
                                            block.underline && block.strikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                                            block.underline -> TextDecoration.Underline
                                            block.strikethrough -> TextDecoration.LineThrough
                                            else -> TextDecoration.None
                                        }
                                        val indentPad = (block.indentLevel * 18).dp
                                        val requester = remember(block.uid) { FocusRequester() }
                                        androidx.compose.runtime.DisposableEffect(block.uid, requester) {
                                            focusRequesters[block.uid] = requester
                                            onDispose {
                                                if (focusRequesters[block.uid] === requester) {
                                                    focusRequesters.remove(block.uid)
                                                }
                                            }
                                        }
                                        val fieldValue = safeTextValueFor(block.uid, block.text)
                                        val spanTransform = remember(block.spans) {
                                            buildInlineSpanVisualTransformation(block.spans)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = indentPad)
                                                .then(
                                                    if (pBg != null) Modifier.background(pBg, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 2.dp)
                                                    else Modifier
                                                ),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            if (block.isBullet) {
                                                Text(
                                                    text = "${block.bulletStyle}  ",
                                                    color = Color(0xFF6535CA),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = (block.fontSizeSp + 0.5f).sp
                                                )
                                            }
                                            BasicTextField(
                                                value = fieldValue,
                                                onValueChange = { newTfv ->
                                                    activeUid = block.uid
                                                    val newVal = newTfv.text
                                                    val curIdx = blocks.indexOfFirst { it.uid == block.uid }
                                                    if (curIdx !in blocks.indices) return@BasicTextField
                                                    val curBlock = blocks[curIdx] as? EditableWordBlock.Paragraph ?: return@BasicTextField
                                                    if (curBlock.isBullet && newVal.contains('\n')) {
                                                        pushUndoSnapshot()
                                                        if (curBlock.text.isBlank() && newVal.trim().isEmpty()) {
                                                            // Enter on empty bullet exits list mode (Office behavior)
                                                            blocks[curIdx] = curBlock.copy(isBullet = false, text = "", spans = emptyList())
                                                            textValues[curBlock.uid] = TextFieldValue("", TextRange.Zero)
                                                            pendingFocusUid = curBlock.uid
                                                        } else {
                                                            val parts = newVal.split('\n')
                                                            val head = parts.first()
                                                            val headSpans = curBlock.spans.mapNotNull { sp ->
                                                                val s = sp.start.coerceIn(0, head.length)
                                                                val e = sp.end.coerceIn(0, head.length)
                                                                if (e > s) sp.copy(start = s, end = e) else null
                                                            }
                                                            blocks[curIdx] = curBlock.copy(text = head, spans = headSpans)
                                                            textValues[curBlock.uid] = TextFieldValue(head, TextRange(head.length))
                                                            var cursorMarker = curBlock.bulletStyle
                                                            var insertAt = curIdx + 1
                                                            var lastUid = curBlock.uid
                                                            var lastText = ""
                                                            for (pIdx in 1 until parts.size) {
                                                                cursorMarker = nextBulletMarker(cursorMarker)
                                                                val newUid = nextUidProvider()
                                                                val lineText = parts[pIdx]
                                                                val nextPara = curBlock.copy(
                                                                    uid = newUid,
                                                                    text = lineText,
                                                                    bulletStyle = cursorMarker,
                                                                    spans = emptyList()
                                                                )
                                                                blocks.add(insertAt.coerceIn(0, blocks.size), nextPara)
                                                                textValues[newUid] = TextFieldValue(lineText, TextRange(0))
                                                                insertAt++
                                                                lastUid = newUid
                                                                lastText = lineText
                                                            }
                                                            textValues[lastUid] = TextFieldValue(lastText, TextRange(0))
                                                            activeUid = lastUid
                                                            pendingFocusUid = lastUid
                                                        }
                                                    } else {
                                                        textValues[block.uid] = newTfv
                                                        if (newVal != curBlock.text) {
                                                            val shifted = shiftInlineSpans(curBlock.spans, curBlock.text, newVal)
                                                            blocks[curIdx] = curBlock.copy(text = newVal, spans = shifted)
                                                        }
                                                    }
                                                },
                                                visualTransformation = spanTransform,
                                                textStyle = TextStyle(
                                                    color = pColor,
                                                    fontSize = block.fontSizeSp.sp,
                                                    lineHeight = (block.fontSizeSp * block.lineSpacing).sp,
                                                    fontFamily = composeFontFamilyForName(block.fontFamily),
                                                    fontWeight = if (block.bold) FontWeight.Bold else FontWeight.Normal,
                                                    fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                                                    textDecoration = pDeco,
                                                    textAlign = composeTextAlign(block.alignment)
                                                ),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .focusRequester(requester),
                                                decorationBox = { inner ->
                                                    if (block.text.isEmpty()) {
                                                        Text("Type text here…", color = paperMuted, fontSize = block.fontSizeSp.sp)
                                                    }
                                                    inner()
                                                }
                                            )
                                        }
                                    }
                                    is EditableWordBlock.ImageBlock -> {
                                        val bmp = remember(block.imagePath) {
                                            runCatching {
                                                val opts = BitmapFactory.Options().apply {
                                                    inPreferredConfig = Bitmap.Config.RGB_565
                                                }
                                                BitmapFactory.decodeFile(block.imagePath, opts)
                                            }.getOrNull()
                                        }
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = block.caption.ifBlank { "Document image" },
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(max = 260.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                )
                                            }
                                            BasicTextField(
                                                value = block.caption,
                                                onValueChange = { newCap ->
                                                    activeUid = block.uid
                                                    val curIdx = blocks.indexOfFirst { it.uid == block.uid }
                                                    if (curIdx !in blocks.indices) return@BasicTextField
                                                    val curBlock = blocks[curIdx] as? EditableWordBlock.ImageBlock ?: return@BasicTextField
                                                    blocks[curIdx] = curBlock.copy(caption = newCap)
                                                },
                                                textStyle = TextStyle(
                                                    color = paperMuted,
                                                    fontSize = 12.sp,
                                                    fontStyle = FontStyle.Italic,
                                                    textAlign = TextAlign.Center
                                                ),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier.fillMaxWidth(),
                                                decorationBox = { inner ->
                                                    if (block.caption.isEmpty()) {
                                                        Text("Add caption (optional)…", color = paperMuted.copy(alpha = 0.6f), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                                                    }
                                                    inner()
                                                }
                                            )
                                        }
                                    }
                                    is EditableWordBlock.Table -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, Color(0xFFD0C4EC), RoundedCornerShape(8.dp))
                                                .padding(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            block.rows.forEachIndexed { rIdx, row ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    row.forEachIndexed { cIdx, cellVal ->
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .border(0.6.dp, Color(0xFFD6CCF0))
                                                                .background(
                                                                    if (rIdx == 0) Color(0xFFEDE7FF) else Color.Transparent
                                                                )
                                                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                                        ) {
                                                            BasicTextField(
                                                                value = cellVal,
                                                                onValueChange = { newVal ->
                                                                    activeUid = block.uid
                                                                    val curIdx = blocks.indexOfFirst { it.uid == block.uid }
                                                                    if (curIdx !in blocks.indices) return@BasicTextField
                                                                    val curBlock = blocks[curIdx] as? EditableWordBlock.Table ?: return@BasicTextField
                                                                    val updatedRows = curBlock.rows.mapIndexed { r, rr ->
                                                                        if (r == rIdx) rr.mapIndexed { c, cc -> if (c == cIdx) newVal else cc } else rr
                                                                    }
                                                                    blocks[curIdx] = curBlock.copy(rows = updatedRows)
                                                                },
                                                                textStyle = TextStyle(
                                                                    color = paperInk,
                                                                    fontSize = 13.sp,
                                                                    fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal
                                                                ),
                                                                singleLine = true,
                                                                modifier = Modifier.fillMaxWidth()
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(onClick = {
                                                    val curIdx = blocks.indexOfFirst { it.uid == block.uid }
                                                    if (curIdx !in blocks.indices) return@TextButton
                                                    val curBlock = blocks[curIdx] as? EditableWordBlock.Table ?: return@TextButton
                                                    val cols = curBlock.rows.firstOrNull()?.size ?: 2
                                                    blocks[curIdx] = curBlock.copy(rows = curBlock.rows + listOf(List(cols) { "" }))
                                                }) { Text("+ Row") }
                                                TextButton(onClick = {
                                                    val curIdx = blocks.indexOfFirst { it.uid == block.uid }
                                                    if (curIdx !in blocks.indices) return@TextButton
                                                    val curBlock = blocks[curIdx] as? EditableWordBlock.Table ?: return@TextButton
                                                    blocks[curIdx] = curBlock.copy(rows = curBlock.rows.map { it + "" })
                                                }) { Text("+ Col") }
                                            }
                                        }
                                    }
                                }
                            }

                            if (isActive) {
                                val currentIdx = blocks.indexOfFirst { it.uid == block.uid }
                                Row {
                                    if (currentIdx > 0) {
                                        IconButton(
                                            onClick = {
                                                val ci = blocks.indexOfFirst { it.uid == block.uid }
                                                if (ci > 0 && ci < blocks.size) {
                                                    val tmp = blocks[ci - 1]
                                                    blocks[ci - 1] = blocks[ci]
                                                    blocks[ci] = tmp
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, "Move up", tint = paperMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (currentIdx in 0 until blocks.lastIndex) {
                                        IconButton(
                                            onClick = {
                                                val ci = blocks.indexOfFirst { it.uid == block.uid }
                                                if (ci in 0 until blocks.lastIndex) {
                                                    val tmp = blocks[ci + 1]
                                                    blocks[ci + 1] = blocks[ci]
                                                    blocks[ci] = tmp
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, "Move down", tint = paperMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (blocks.size > 1) {
                                        IconButton(
                                            onClick = {
                                                val ci = blocks.indexOfFirst { it.uid == block.uid }
                                                if (ci in blocks.indices && blocks.size > 1) {
                                                    blocks.removeAt(ci)
                                                    textValues.remove(block.uid)
                                                    focusRequesters.remove(block.uid)
                                                    activeUid = blocks.getOrNull((ci - 1).coerceAtLeast(0))?.uid
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Rounded.Delete, "Delete block", tint = Color(0xFFD32F2F), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom live Writer status bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${blocks.size} blocks · $wordCount words",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "DOCX / PDF ready",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun ExcelGridEditorBody(rows: MutableList<MutableList<String>>) {
    var selectedCell by remember { mutableStateOf(0 to 0) }
    val selRow = selectedCell.first.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val selCol = selectedCell.second.coerceAtLeast(0)
    val rawSelectedValue = rows.getOrNull(selRow)?.getOrNull(selCol) ?: ""
    var formulaDraft by remember(selRow, selCol, rawSelectedValue) { mutableStateOf(rawSelectedValue) }
    val hScroll = rememberScrollState()

    fun commitFormula(newText: String) {
        if (rows.isEmpty()) return
        val r = selRow
        val targetRow = rows[r]
        while (targetRow.size <= selCol) targetRow.add("")
        targetRow[selCol] = newText
    }

    val maxCols = maxOf(rows.maxOfOrNull { it.size } ?: 0, 4)
    val cellLabel = "${columnLetters(selCol)}${selRow + 1}"

    Column(modifier = Modifier.fillMaxSize()) {
        // WPS Formula Bar (fx)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = cellLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Icon(Icons.Rounded.Functions, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                BasicTextField(
                    value = formulaDraft,
                    onValueChange = {
                        formulaDraft = it
                        commitFormula(it)
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (formulaDraft.isEmpty()) {
                            Text("Value or formula (e.g. =SUM(B2:B5))", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                        inner()
                    }
                )
            }
        }

        // Row / Column / Formula Quick Controls
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                AssistChip(
                    onClick = {
                        val cols = maxCols
                        rows.add(MutableList(cols) { "" })
                    },
                    label = { Text("+ Row") }
                )
            }
            item {
                AssistChip(
                    onClick = {
                        rows.forEachIndexed { idx, r ->
                            while (r.size < maxCols) r.add("")
                            r.add(if (idx == 0) "Col ${r.size + 1}" else "")
                        }
                    },
                    label = { Text("+ Column") }
                )
            }
            item {
                AssistChip(
                    onClick = {
                        val colChar = columnLetters(selCol)
                        val endRow = selRow.coerceAtLeast(2)
                        val formula = "=SUM(${colChar}2:${colChar}$endRow)"
                        formulaDraft = formula
                        commitFormula(formula)
                    },
                    label = { Text("=SUM") },
                    leadingIcon = { Icon(Icons.Rounded.Functions, null, modifier = Modifier.size(16.dp)) }
                )
            }
            item {
                AssistChip(
                    onClick = {
                        val colChar = columnLetters(selCol)
                        val endRow = selRow.coerceAtLeast(2)
                        val formula = "=AVERAGE(${colChar}2:${colChar}$endRow)"
                        formulaDraft = formula
                        commitFormula(formula)
                    },
                    label = { Text("=AVG") }
                )
            }
            item {
                AssistChip(
                    onClick = {
                        val colChar = columnLetters(selCol)
                        val endRow = selRow.coerceAtLeast(2)
                        val formula = "=COUNT(${colChar}2:${colChar}$endRow)"
                        formulaDraft = formula
                        commitFormula(formula)
                    },
                    label = { Text("=COUNT") }
                )
            }
            item {
                AssistChip(
                    onClick = {
                        val colChar = columnLetters(selCol)
                        val endRow = selRow.coerceAtLeast(2)
                        val formula = "=MIN(${colChar}2:${colChar}$endRow)"
                        formulaDraft = formula
                        commitFormula(formula)
                    },
                    label = { Text("=MIN") }
                )
            }
            item {
                AssistChip(
                    onClick = {
                        val colChar = columnLetters(selCol)
                        val endRow = selRow.coerceAtLeast(2)
                        val formula = "=MAX(${colChar}2:${colChar}$endRow)"
                        formulaDraft = formula
                        commitFormula(formula)
                    },
                    label = { Text("=MAX") }
                )
            }
            if (rows.size > 1) {
                item {
                    AssistChip(
                        onClick = { rows.removeAt(rows.lastIndex) },
                        label = { Text("- Last Row") }
                    )
                }
            }
        }

        // Spreadsheet Grid with Column Letters (A, B, C...) & Row Numbers (1, 2, 3...)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp)
        ) {
            item {
                Column(modifier = Modifier.horizontalScroll(hScroll)) {
                    // Column letter header bar
                    Row {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(34.dp)
                                .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("#", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        for (cIdx in 0 until maxCols) {
                            Box(
                                modifier = Modifier
                                    .width(122.dp)
                                    .height(34.dp)
                                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
                                    .background(
                                        if (cIdx == selCol) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = columnLetters(cIdx),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (cIdx == selCol) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Data rows
                    rows.forEachIndexed { rIdx, row ->
                        Row {
                            // Row number
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(44.dp)
                                    .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant)
                                    .background(
                                        if (rIdx == selRow) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${rIdx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (rIdx == selRow) FontWeight.Bold else FontWeight.Normal
                                )
                            }

                            for (cIdx in 0 until maxCols) {
                                val rawText = row.getOrNull(cIdx) ?: ""
                                val displayText = remember(rawText, rows.toList()) {
                                    SpreadsheetFormulaEngine.evaluateDisplay(rawText, rows)
                                }
                                val isHeader = rIdx == 0
                                val isSelected = rIdx == selRow && cIdx == selCol

                                Box(
                                    modifier = Modifier
                                        .width(122.dp)
                                        .height(44.dp)
                                        .border(
                                            width = if (isSelected) 2.dp else 0.6.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        )
                                        .background(
                                            when {
                                                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                                isHeader -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                                            }
                                        )
                                        .clickable { selectedCell = rIdx to cIdx }
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = displayText.ifEmpty { " " },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isHeader || rawText.startsWith("=")) FontWeight.Bold else FontWeight.Normal,
                                        color = if (rawText.startsWith("=")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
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
fun PresentationEditorBody(slides: MutableList<OoxmlBuilders.PptxSlide>) {
    var activeSlideIdx by remember { mutableIntStateOf(0) }
    val safeIdx = activeSlideIdx.coerceIn(0, (slides.size - 1).coerceAtLeast(0))
    val current = slides.getOrNull(safeIdx) ?: return

    val accentColor = remember(current.accentHex) {
        runCatching { Color(android.graphics.Color.parseColor("#${current.accentHex}")) }
            .getOrDefault(Color(0xFF6535CA))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Slide Strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(slides.size) { idx ->
                    FilterChip(
                        selected = idx == safeIdx,
                        onClick = { activeSlideIdx = idx },
                        label = { Text("Slide ${idx + 1}") }
                    )
                }
                item {
                    AssistChip(
                        onClick = {
                            slides.add(
                                OoxmlBuilders.PptxSlide(
                                    title = "Slide ${slides.size + 1}",
                                    subtitle = "Key Takeaway",
                                    bullets = listOf("Point 1", "Point 2"),
                                    accentHex = current.accentHex
                                )
                            )
                            activeSlideIdx = slides.lastIndex
                        },
                        label = { Text("+ Slide") },
                        leadingIcon = { Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp)) }
                    )
                }
                if (slides.size > 1) {
                    item {
                        AssistChip(
                            onClick = {
                                slides.removeAt(safeIdx)
                                activeSlideIdx = (safeIdx - 1).coerceAtLeast(0)
                            },
                            label = { Text("Delete Slide") }
                        )
                    }
                }
            }
        }

        // Live 16:9 Slide Canvas Preview
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 4.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .background(accentColor)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = current.title.ifBlank { "Untitled Slide" },
                            color = accentColor,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (current.subtitle.isNotBlank()) {
                            Text(
                                text = current.subtitle,
                                color = Color(0xFF5D5475),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        current.bullets.filter { it.isNotBlank() }.take(4).forEach { b ->
                            Text(
                                text = "•  $b",
                                color = Color(0xFF211C2E),
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "Slide ${safeIdx + 1} / ${slides.size}",
                            fontSize = 10.sp,
                            color = Color(0xFF8A82A0)
                        )
                    }
                }
            }
        }

        // Accent color picker
        item {
            val themes = listOf("6535CA" to "Violet", "3949AB" to "Indigo", "00695C" to "Teal", "C62828" to "Crimson")
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Accent:", style = MaterialTheme.typography.labelLarge)
                themes.forEach { (hex, _) ->
                    val swatch = Color(android.graphics.Color.parseColor("#$hex"))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (current.accentHex.equals(hex, true)) 2.5.dp else 0.dp,
                                color = MaterialTheme.colorScheme.onBackground,
                                shape = CircleShape
                            )
                            .clickable { slides[safeIdx] = current.copy(accentHex = hex) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (current.accentHex.equals(hex, true)) {
                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Slide text inputs
        item {
            OutlinedTextField(
                value = current.title,
                onValueChange = { slides[safeIdx] = current.copy(title = it) },
                label = { Text("Slide title") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = current.subtitle,
                onValueChange = { slides[safeIdx] = current.copy(subtitle = it) },
                label = { Text("Subtitle") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            var bulletsDraft by remember(safeIdx, current.bullets) {
                mutableStateOf(current.bullets.joinToString("\n"))
            }
            OutlinedTextField(
                value = bulletsDraft,
                onValueChange = { next ->
                    bulletsDraft = next
                    slides[safeIdx] = current.copy(bullets = next.lines())
                },
                minLines = 4,
                label = { Text("Bullet points (one per line)") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun TextCodeEditorBody(
    text: String,
    fileName: String,
    onTextChange: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                AssistChip(onClick = { onTextChange("$text\n# Heading\n") }, label = { Text("# H1") })
            }
            item {
                AssistChip(onClick = { onTextChange("$text**bold** ") }, label = { Text("**Bold**") })
            }
            item {
                AssistChip(onClick = { onTextChange("$text\n- List item") }, label = { Text("• List") })
            }
            if (fileName.endsWith(".json", ignoreCase = true)) {
                item {
                    AssistChip(
                        onClick = {
                            val formatted = runCatching {
                                val t = text.trim()
                                if (t.startsWith("[")) JSONArray(t).toString(2) else JSONObject(t).toString(2)
                            }.getOrDefault(text)
                            onTextChange(formatted)
                        },
                        label = { Text("Format JSON") }
                    )
                }
            }
        }

        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )

        val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        Text(
            text = "${text.length} chars · $words words",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }
}

@Composable
fun LatexEditorBody(
    source: String,
    fileName: String,
    onSourceChange: (String) -> Unit
) {
    var showPreview by remember { mutableStateOf(false) }
    val parsed = remember(source, fileName, showPreview) {
        if (showPreview) LatexEngine.parse(source, fileName.substringBeforeLast('.')) else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !showPreview,
                onClick = { showPreview = false },
                label = { Text("TeX Source") }
            )
            FilterChip(
                selected = showPreview,
                onClick = { showPreview = true },
                label = { Text("Preview") }
            )
        }

        if (!showPreview) {
            val snippets = listOf(
                "\\section" to "\n\\section{Section Title}\n",
                "\\textbf" to "\\textbf{bold text} ",
                "\\textit" to "\\textit{italic text} ",
                "$...$" to "\$x^2 + y^2 = z^2\$ ",
                "\\frac" to "\$\$\\frac{a}{b}\$\$ ",
                "\\sum" to "\$\$\\sum_{i=1}^{n} x_i\$\$ ",
                "\\int" to "\$\$\\int_a^b f(x)\\,dx\$\$ ",
                "List" to "\n\\begin{itemize}\n  \\item Item 1\n  \\item Item 2\n\\end{itemize}\n"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(snippets) { (label, snippet) ->
                    AssistChip(
                        onClick = { onSourceChange(source + snippet) },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = source,
                onValueChange = onSourceChange,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else if (parsed != null) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFFDFBFF),
                tonalElevation = 2.dp
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(parsed.blocks) { block ->
                        when (block) {
                            is DocxBlock.Heading -> Text(
                                text = block.text,
                                color = Color(0xFF4F2B9E),
                                fontSize = if (block.level == 1) 20.sp else 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            is DocxBlock.Paragraph -> Text(
                                text = (if (block.isBullet) "•  " else "") + block.runs.joinToString("") { it.text },
                                color = Color(0xFF1B1528),
                                fontSize = 15.sp,
                                lineHeight = 22.sp
                            )
                            is DocxBlock.Table -> Text(
                                text = block.rows.joinToString("\n") { it.joinToString(" | ") },
                                color = Color(0xFF1B1528),
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            is DocxBlock.EmbeddedImage -> Unit
                            DocxBlock.PageBreak -> HorizontalDivider()
                        }
                    }
                }
            }
        }

        Text(
            text = "TeXmaker · ${source.lines().size} lines · Exportable to PDF / DOCX / HTML",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }
}

private fun columnLetters(index: Int): String {
    var n = index
    val sb = StringBuilder()
    while (n >= 0) {
        sb.append(('A' + (n % 26)))
        n = n / 26 - 1
    }
    return sb.reverse().toString()
}

private fun effectiveSpanBool(
    spans: List<InlineTextSpan>,
    start: Int,
    end: Int,
    base: Boolean,
    selector: (InlineTextSpan) -> Boolean?
): Boolean {
    var result = base
    for (sp in spans) {
        if (sp.start <= start && sp.end >= end) {
            selector(sp)?.let { result = it }
        }
    }
    return result
}

private fun upsertInlineSpan(
    existing: List<InlineTextSpan>,
    start: Int,
    end: Int,
    textLen: Int,
    updater: (InlineTextSpan) -> InlineTextSpan
): List<InlineTextSpan> {
    val s = start.coerceIn(0, textLen)
    val e = end.coerceIn(0, textLen)
    if (e <= s) return existing
    val base = InlineTextSpan(start = s, end = e)
    val nextSpan = updater(base)
    return (existing + nextSpan).takeLast(64)
}

private fun shiftInlineSpans(
    spans: List<InlineTextSpan>,
    oldText: String,
    newText: String
): List<InlineTextSpan> {
    if (spans.isEmpty() || newText.isEmpty()) return emptyList()
    var prefix = 0
    val minLen = minOf(oldText.length, newText.length)
    while (prefix < minLen && oldText[prefix] == newText[prefix]) prefix++
    var oldSuffix = oldText.length
    var newSuffix = newText.length
    while (oldSuffix > prefix && newSuffix > prefix && oldText[oldSuffix - 1] == newText[newSuffix - 1]) {
        oldSuffix--
        newSuffix--
    }
    val delta = newText.length - oldText.length
    return spans.mapNotNull { sp ->
        val ns = when {
            sp.start <= prefix -> sp.start
            sp.start >= oldSuffix -> sp.start + delta
            else -> prefix
        }.coerceIn(0, newText.length)
        val ne = when {
            sp.end <= prefix -> sp.end
            sp.end >= oldSuffix -> sp.end + delta
            else -> newSuffix
        }.coerceIn(0, newText.length)
        if (ne > ns) sp.copy(start = ns, end = ne) else null
    }
}

private fun buildInlineSpanVisualTransformation(
    spans: List<InlineTextSpan>
): VisualTransformation {
    if (spans.isEmpty()) return VisualTransformation.None
    return VisualTransformation { rawText ->
        val raw = rawText.text
        val len = raw.length
        val builder = AnnotatedString.Builder(raw)
        for (sp in spans) {
            val s = sp.start.coerceIn(0, len)
            val e = sp.end.coerceIn(0, len)
            if (e <= s) continue
            val deco = when {
                sp.underline == true && sp.strikethrough == true ->
                    TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                sp.underline == true -> TextDecoration.Underline
                sp.strikethrough == true -> TextDecoration.LineThrough
                sp.underline == false || sp.strikethrough == false -> TextDecoration.None
                else -> null
            }
            val color = when {
                sp.textColorHex == "" -> Color.Unspecified
                sp.textColorHex != null -> parseHexColorOrNull(sp.textColorHex) ?: Color.Unspecified
                else -> Color.Unspecified
            }
            val bg = when {
                sp.highlightHex == "" -> Color.Transparent
                sp.highlightHex != null -> parseHexColorOrNull(sp.highlightHex) ?: Color.Unspecified
                else -> Color.Unspecified
            }
            builder.addStyle(
                SpanStyle(
                    color = color,
                    background = bg,
                    fontWeight = sp.bold?.let { if (it) FontWeight.Bold else FontWeight.Normal },
                    fontStyle = sp.italic?.let { if (it) FontStyle.Italic else FontStyle.Normal },
                    textDecoration = deco,
                    fontSize = sp.fontSizeSp?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified
                ),
                start = s,
                end = e
            )
        }
        TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }
}

