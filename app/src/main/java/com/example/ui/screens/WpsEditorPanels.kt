package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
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
import androidx.compose.ui.text.input.KeyboardType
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

@Composable
fun WordBlockEditorBody(
    blocks: MutableList<EditableWordBlock>,
    onAddHeading: () -> Unit,
    onAddParagraph: () -> Unit,
    onAddBullet: () -> Unit,
    onAddTable: () -> Unit
) {
    var activeUid by remember(blocks.size) { mutableStateOf(blocks.firstOrNull()?.uid) }
    var paperMode by remember { mutableStateOf(true) }
    var showFontMenu by remember { mutableStateOf(false) }
    var showSizeDialog by remember { mutableStateOf(false) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showHighlightRow by remember { mutableStateOf(false) }
    var showColorRow by remember { mutableStateOf(false) }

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
    val currentStyleLabel = when (activeBlock) {
        is EditableWordBlock.Heading -> "H${activeBlock.level}"
        is EditableWordBlock.Paragraph -> "Normal"
        else -> "Table"
    }

    fun updateActiveFontSize(newSize: Float) {
        val clamped = newSize.coerceIn(8f, 96f)
        when (activeBlock) {
            is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(fontSizeSp = clamped)
            is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(fontSizeSp = clamped)
            else -> Unit
        }
    }

    fun updateActiveHeadingLevel(level: Int) {
        // level 0 = Normal paragraph, 1..3 = Heading 1..3
        when {
            level == 0 && activeBlock is EditableWordBlock.Heading -> {
                blocks[activeIdx] = EditableWordBlock.Paragraph(
                    uid = activeBlock.uid,
                    text = activeBlock.text,
                    bold = false,
                    italic = activeBlock.italic,
                    underline = activeBlock.underline,
                    strikethrough = activeBlock.strikethrough,
                    fontFamily = activeBlock.fontFamily,
                    fontSizeSp = 15f,
                    highlightHex = activeBlock.highlightHex,
                    textColorHex = activeBlock.textColorHex,
                    alignment = activeBlock.alignment
                )
            }
            level in 1..3 && activeBlock is EditableWordBlock.Paragraph -> {
                blocks[activeIdx] = EditableWordBlock.Heading(
                    uid = activeBlock.uid,
                    level = level,
                    text = activeBlock.text,
                    fontFamily = activeBlock.fontFamily,
                    fontSizeSp = when (level) { 1 -> 24f; 2 -> 19f; else -> 16f },
                    bold = true,
                    italic = activeBlock.italic,
                    underline = activeBlock.underline,
                    strikethrough = activeBlock.strikethrough,
                    highlightHex = activeBlock.highlightHex,
                    textColorHex = activeBlock.textColorHex,
                    alignment = activeBlock.alignment
                )
            }
            level in 1..3 && activeBlock is EditableWordBlock.Heading -> {
                blocks[activeIdx] = activeBlock.copy(
                    level = level,
                    fontSizeSp = when (level) { 1 -> 24f; 2 -> 19f; else -> 16f }
                )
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
                                            when (activeBlock) {
                                                is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(fontFamily = fontOpt)
                                                is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(fontFamily = fontOpt)
                                                else -> Unit
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    // Exact Font Size − [number] +
                    item {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    enabled = isEditableText,
                                    onClick = { updateActiveFontSize(currentFontSizeSp - 1f) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Remove, "Decrease font size", modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = "${currentFontSizeSp.toInt()}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable(enabled = isEditableText) { showSizeDialog = true }
                                        .padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                                IconButton(
                                    enabled = isEditableText,
                                    onClick = { updateActiveFontSize(currentFontSizeSp + 1f) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, "Increase font size", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                    // Bold
                    item {
                        FilterChip(
                            selected = currentBold,
                            enabled = isEditableText,
                            onClick = {
                                when (activeBlock) {
                                    is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(bold = !activeBlock.bold)
                                    is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(bold = !activeBlock.bold)
                                    else -> Unit
                                }
                            },
                            label = { Text("B", fontWeight = FontWeight.ExtraBold) }
                        )
                    }
                    // Italic
                    item {
                        FilterChip(
                            selected = currentItalic,
                            enabled = isEditableText,
                            onClick = {
                                when (activeBlock) {
                                    is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(italic = !activeBlock.italic)
                                    is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(italic = !activeBlock.italic)
                                    else -> Unit
                                }
                            },
                            label = { Text("I", fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold) }
                        )
                    }
                    // Underline
                    item {
                        FilterChip(
                            selected = currentUnderline,
                            enabled = isEditableText,
                            onClick = {
                                when (activeBlock) {
                                    is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(underline = !activeBlock.underline)
                                    is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(underline = !activeBlock.underline)
                                    else -> Unit
                                }
                            },
                            label = { Text("U", textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Bold) }
                        )
                    }
                    // Strikethrough
                    item {
                        FilterChip(
                            selected = currentStrike,
                            enabled = isEditableText,
                            onClick = {
                                when (activeBlock) {
                                    is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(strikethrough = !activeBlock.strikethrough)
                                    is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(strikethrough = !activeBlock.strikethrough)
                                    else -> Unit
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
                                val nextAlign = when (currentAlign.uppercase()) {
                                    "LEFT" -> "CENTER"
                                    "CENTER" -> "RIGHT"
                                    else -> "LEFT"
                                }
                                when (activeBlock) {
                                    is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(alignment = nextAlign)
                                    is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(alignment = nextAlign)
                                    else -> Unit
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
                    // Bullet Toggle
                    item {
                        val isBullet = (activeBlock as? EditableWordBlock.Paragraph)?.isBullet == true
                        FilterChip(
                            selected = isBullet,
                            enabled = activeBlock is EditableWordBlock.Paragraph,
                            onClick = {
                                if (activeBlock is EditableWordBlock.Paragraph) {
                                    blocks[activeIdx] = activeBlock.copy(isBullet = !activeBlock.isBullet)
                                }
                            },
                            label = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, "Toggle bullet", modifier = Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        AssistChip(onClick = onAddHeading, label = { Text("+ Heading") })
                    }
                    item {
                        AssistChip(onClick = onAddParagraph, label = { Text("+ Text") })
                    }
                    item {
                        AssistChip(onClick = onAddBullet, label = { Text("+ Bullet") })
                    }
                    item {
                        AssistChip(onClick = onAddTable, label = { Text("+ Table") })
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
                                        when (activeBlock) {
                                            is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(highlightHex = hex)
                                            is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(highlightHex = hex)
                                            else -> Unit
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

                // Inline Text Color Swatch Bar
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
                                        when (activeBlock) {
                                            is EditableWordBlock.Paragraph -> blocks[activeIdx] = activeBlock.copy(textColorHex = hex)
                                            is EditableWordBlock.Heading -> blocks[activeIdx] = activeBlock.copy(textColorHex = hex)
                                            else -> Unit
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

        // Exact Font Size Dialog
        if (showSizeDialog && isEditableText) {
            var sizeInput by remember(currentFontSizeSp) { mutableStateOf(currentFontSizeSp.toInt().toString()) }
            AlertDialog(
                onDismissRequest = { showSizeDialog = false },
                title = { Text("Font size (pt)") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sizeInput,
                            onValueChange = { raw -> sizeInput = raw.filter { it.isDigit() }.take(3) },
                            singleLine = true,
                            label = { Text("Enter size (8–96)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(WORD_FONT_SIZES_SP) { preset ->
                                FilterChip(
                                    selected = sizeInput.toFloatOrNull() == preset,
                                    onClick = { sizeInput = preset.toInt().toString() },
                                    label = { Text("${preset.toInt()}") }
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
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(blocks, key = { _, b -> b.uid }) { idx, block ->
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
                                        BasicTextField(
                                            value = block.text,
                                            onValueChange = {
                                                activeUid = block.uid
                                                blocks[idx] = block.copy(text = it)
                                            },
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
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(
                                                    if (pBg != null) Modifier.background(pBg, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 2.dp)
                                                    else Modifier
                                                ),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            if (block.isBullet) {
                                                Text(
                                                    text = "•  ",
                                                    color = Color(0xFF6535CA),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = (block.fontSizeSp + 1f).sp
                                                )
                                            }
                                            BasicTextField(
                                                value = block.text,
                                                onValueChange = {
                                                    activeUid = block.uid
                                                    blocks[idx] = block.copy(text = it)
                                                },
                                                textStyle = TextStyle(
                                                    color = pColor,
                                                    fontSize = block.fontSizeSp.sp,
                                                    lineHeight = (block.fontSizeSp * 1.42f).sp,
                                                    fontFamily = composeFontFamilyForName(block.fontFamily),
                                                    fontWeight = if (block.bold) FontWeight.Bold else FontWeight.Normal,
                                                    fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                                                    textDecoration = pDeco,
                                                    textAlign = composeTextAlign(block.alignment)
                                                ),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier.weight(1f),
                                                decorationBox = { inner ->
                                                    if (block.text.isEmpty()) {
                                                        Text("Type text here…", color = paperMuted, fontSize = block.fontSizeSp.sp)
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
                                                                    val updatedRows = block.rows.mapIndexed { r, rr ->
                                                                        if (r == rIdx) rr.mapIndexed { c, cc -> if (c == cIdx) newVal else cc } else rr
                                                                    }
                                                                    blocks[idx] = block.copy(rows = updatedRows)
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
                                                    val cols = block.rows.firstOrNull()?.size ?: 2
                                                    blocks[idx] = block.copy(rows = block.rows + listOf(List(cols) { "" }))
                                                }) { Text("+ Row") }
                                                TextButton(onClick = {
                                                    blocks[idx] = block.copy(rows = block.rows.map { it + "" })
                                                }) { Text("+ Col") }
                                            }
                                        }
                                    }
                                }
                            }

                            if (isActive) {
                                Row {
                                    if (idx > 0) {
                                        IconButton(
                                            onClick = {
                                                val tmp = blocks[idx - 1]
                                                blocks[idx - 1] = blocks[idx]
                                                blocks[idx] = tmp
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, "Move up", tint = paperMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    if (idx < blocks.lastIndex) {
                                        IconButton(
                                            onClick = {
                                                val tmp = blocks[idx + 1]
                                                blocks[idx + 1] = blocks[idx]
                                                blocks[idx] = tmp
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, "Move down", tint = paperMuted, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    if (blocks.size > 1) {
                                        IconButton(
                                            onClick = {
                                                blocks.removeAt(idx)
                                                activeUid = blocks.getOrNull((idx - 1).coerceAtLeast(0))?.uid
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(Icons.Rounded.Delete, "Delete block", tint = Color(0xFFD32F2F), modifier = Modifier.size(16.dp))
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
                    label = { Text("=SUM Col") },
                    leadingIcon = { Icon(Icons.Rounded.Functions, null, modifier = Modifier.size(16.dp)) }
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
