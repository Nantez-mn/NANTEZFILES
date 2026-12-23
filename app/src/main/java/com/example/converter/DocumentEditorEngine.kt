package com.example.converter

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

data class PdfTextAnnotation(
    val id: Long,
    val text: String,
    val xFraction: Float,
    val yFraction: Float,
    val colorArgb: Int = Color.parseColor("#6535CA"),
    val fontSizeSp: Float = 15f,
    val fontFamily: String = "Sans"
)

data class InlineTextSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strikethrough: Boolean? = null,
    val highlightHex: String? = null,
    val textColorHex: String? = null,
    val fontSizeSp: Float? = null
)

data class PdfInkStroke(
    val points: List<Pair<Float, Float>>,
    val colorArgb: Int = Color.parseColor("#6535CA"),
    val strokeWidth: Float = 4f
)

data class EditablePdfPage(
    val pageIndex: Int,
    val backgroundBitmap: Bitmap?,
    val rotationDegrees: Int = 0,
    val annotations: List<PdfTextAnnotation> = emptyList(),
    val strokes: List<PdfInkStroke> = emptyList()
)

sealed interface EditableWordBlock {
    val uid: Long

    data class Heading(
        override val uid: Long,
        val level: Int,
        val text: String,
        val fontFamily: String = "Calibri",
        val fontSizeSp: Float? = null,
        val bold: Boolean = true,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strikethrough: Boolean = false,
        val highlightHex: String? = null,
        val textColorHex: String? = null,
        val alignment: String = "LEFT",
        val lineSpacing: Float = 1.25f,
        val indentLevel: Int = 0,
        val spans: List<InlineTextSpan> = emptyList()
    ) : EditableWordBlock

    data class Paragraph(
        override val uid: Long,
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val isBullet: Boolean = false,
        val fontFamily: String = "Calibri",
        val fontSizeSp: Float = 15f,
        val strikethrough: Boolean = false,
        val highlightHex: String? = null,
        val textColorHex: String? = null,
        val alignment: String = "LEFT",
        val bulletStyle: String = "•",
        val lineSpacing: Float = 1.42f,
        val indentLevel: Int = 0,
        val spans: List<InlineTextSpan> = emptyList()
    ) : EditableWordBlock

    data class Table(
        override val uid: Long,
        val rows: List<List<String>>
    ) : EditableWordBlock

    data class ImageBlock(
        override val uid: Long,
        val imagePath: String,
        val widthPx: Int = 800,
        val heightPx: Int = 600,
        val caption: String = ""
    ) : EditableWordBlock
}

object DocumentEditorEngine {

    fun toDocxBlocks(editable: List<EditableWordBlock>): List<DocxBlock> {
        val out = ArrayList<DocxBlock>(editable.size)
        for (b in editable) {
            when (b) {
                is EditableWordBlock.Heading -> out.add(
                    DocxBlock.Heading(
                        level = b.level,
                        text = if (b.indentLevel > 0) "    ".repeat(b.indentLevel) + b.text else b.text,
                        fontFamily = b.fontFamily,
                        fontSizeSp = b.fontSizeSp,
                        alignment = b.alignment,
                        highlightHex = b.highlightHex,
                        textColorHex = b.textColorHex
                    )
                )
                is EditableWordBlock.Paragraph -> {
                    val indent = if (b.indentLevel > 0) "    ".repeat(b.indentLevel) else ""
                    val isStandardBullet = b.isBullet && b.bulletStyle == "•"
                    val prefix = when {
                        b.isBullet && !isStandardBullet -> "$indent${b.bulletStyle} "
                        else -> indent
                    }
                    val runs = buildDocxRunsForText(
                        prefix = prefix,
                        text = b.text,
                        baseBold = b.bold,
                        baseItalic = b.italic,
                        baseUnderline = b.underline,
                        baseStrike = b.strikethrough,
                        baseFont = b.fontFamily,
                        baseSize = b.fontSizeSp,
                        baseHighlight = b.highlightHex,
                        baseColor = b.textColorHex,
                        spans = b.spans
                    )
                    out.add(
                        DocxBlock.Paragraph(
                            runs = runs,
                            isBullet = isStandardBullet,
                            alignment = b.alignment
                        )
                    )
                }
                is EditableWordBlock.Table -> out.add(DocxBlock.Table(b.rows))
                is EditableWordBlock.ImageBlock -> {
                    val imgFile = File(b.imagePath)
                    if (imgFile.exists() && imgFile.length() > 0L) {
                        val bytes = runCatching { imgFile.readBytes() }.getOrNull()
                        if (bytes != null && bytes.isNotEmpty()) {
                            out.add(DocxBlock.EmbeddedImage(bytes, b.widthPx, b.heightPx))
                        }
                    }
                }
            }
        }
        return out
    }

    fun fromDocxBlocks(blocks: List<DocxBlock>): List<EditableWordBlock> {
        var nextId = 1L
        val out = mutableListOf<EditableWordBlock>()
        for (b in blocks) {
            when (b) {
                is DocxBlock.Heading -> out.add(
                    EditableWordBlock.Heading(
                        uid = nextId++,
                        level = b.level,
                        text = b.text,
                        fontFamily = b.fontFamily,
                        fontSizeSp = b.fontSizeSp,
                        alignment = b.alignment,
                        highlightHex = b.highlightHex,
                        textColorHex = b.textColorHex
                    )
                )
                is DocxBlock.Paragraph -> {
                    val joined = b.runs.joinToString("") { it.text }
                    val allBold = b.runs.isNotEmpty() && b.runs.all { it.bold }
                    val allItalic = b.runs.isNotEmpty() && b.runs.all { it.italic }
                    val allUnderline = b.runs.isNotEmpty() && b.runs.all { it.underline }
                    val allStrike = b.runs.isNotEmpty() && b.runs.all { it.strikethrough }
                    val firstFont = b.runs.firstOrNull()?.fontFamily ?: "Calibri"
                    val firstSize = b.runs.firstOrNull()?.fontSizeSp ?: 15f
                    val firstHighlight = if (b.runs.size <= 1) b.runs.firstOrNull()?.highlightHex else null
                    val firstColor = if (b.runs.size <= 1) b.runs.firstOrNull()?.textColorHex else null
                    val reconstructedSpans = if (b.runs.size > 1) {
                        var cursor = 0
                        b.runs.mapNotNull { r ->
                            val start = cursor
                            val end = cursor + r.text.length
                            cursor = end
                            if (end <= start) return@mapNotNull null
                            val hasDiff = (r.bold != allBold) ||
                                (r.italic != allItalic) ||
                                (r.underline != allUnderline) ||
                                (r.strikethrough != allStrike) ||
                                (!r.highlightHex.isNullOrBlank()) ||
                                (!r.textColorHex.isNullOrBlank()) ||
                                (r.fontSizeSp != firstSize)
                            if (!hasDiff) null else InlineTextSpan(
                                start = start,
                                end = end,
                                bold = if (r.bold != allBold) r.bold else null,
                                italic = if (r.italic != allItalic) r.italic else null,
                                underline = if (r.underline != allUnderline) r.underline else null,
                                strikethrough = if (r.strikethrough != allStrike) r.strikethrough else null,
                                highlightHex = r.highlightHex,
                                textColorHex = r.textColorHex,
                                fontSizeSp = if (r.fontSizeSp != firstSize) r.fontSizeSp else null
                            )
                        }
                    } else emptyList()
                    out.add(
                        EditableWordBlock.Paragraph(
                            uid = nextId++,
                            text = joined,
                            bold = allBold,
                            italic = allItalic,
                            underline = allUnderline,
                            isBullet = b.isBullet,
                            fontFamily = firstFont,
                            fontSizeSp = firstSize,
                            strikethrough = allStrike,
                            highlightHex = firstHighlight,
                            textColorHex = firstColor,
                            alignment = b.alignment,
                            spans = reconstructedSpans
                        )
                    )
                }
                is DocxBlock.Table -> out.add(EditableWordBlock.Table(nextId++, b.rows))
                is DocxBlock.EmbeddedImage, DocxBlock.PageBreak -> Unit
            }
        }
        return out
    }

    fun saveWordDocx(blocks: List<EditableWordBlock>, outputFile: File) {
        OoxmlBuilders.writeDocx(toDocxBlocks(blocks), outputFile)
    }

    fun saveWordAsPdf(blocks: List<EditableWordBlock>, title: String, outputFile: File) {
        PdfEngine.writeBlocksToPdf(toDocxBlocks(blocks), title, outputFile)
    }

    fun savePresentationPptx(slides: List<OoxmlBuilders.PptxSlide>, outputFile: File) {
        OoxmlBuilders.writePptx(slides, outputFile)
    }

    fun savePresentationAsPdf(slides: List<OoxmlBuilders.PptxSlide>, outputFile: File) {
        val pdfDocument = PdfDocument()
        val slideW = 842
        val slideH = 474 // 16:9 landscape slide
        slides.forEachIndexed { idx, slide ->
            val pageInfo = PdfDocument.PageInfo.Builder(slideW, slideH, idx + 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            val accent = runCatching { Color.parseColor("#${slide.accentHex}") }.getOrDefault(0xFF6535CA.toInt())
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            canvas.drawRect(0f, 0f, slideW.toFloat(), 16f, barPaint)
            canvas.drawRect(0f, slideH - 8f, slideW.toFloat(), slideH.toFloat(), barPaint)

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent
                textSize = 28f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val titleLayout = StaticLayout.Builder.obtain(slide.title, 0, slide.title.length, titlePaint, slideW - 96)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            canvas.save()
            canvas.translate(48f, 46f)
            titleLayout.draw(canvas)
            canvas.restore()

            var yCursor = 56f + titleLayout.height
            if (slide.subtitle.isNotBlank()) {
                val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF5D5475.toInt()
                    textSize = 16f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subLayout = StaticLayout.Builder.obtain(slide.subtitle, 0, slide.subtitle.length, subPaint, slideW - 96).build()
                canvas.save()
                canvas.translate(48f, yCursor)
                subLayout.draw(canvas)
                canvas.restore()
                yCursor += subLayout.height + 20f
            }

            val bulletPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF211C2E.toInt()
                textSize = 15f
            }
            slide.bullets.filter { it.isNotBlank() }.forEach { bullet ->
                val txt = "•  $bullet"
                val bLayout = StaticLayout.Builder.obtain(txt, 0, txt.length, bulletPaint, slideW - 112).build()
                canvas.save()
                canvas.translate(56f, yCursor)
                bLayout.draw(canvas)
                canvas.restore()
                yCursor += bLayout.height + 14f
            }

            val numPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF8880A0.toInt()
                textSize = 11f
            }
            canvas.drawText("Slide ${idx + 1} / ${slides.size}", slideW - 104f, slideH - 22f, numPaint)
            pdfDocument.finishPage(page)
        }
        outputFile.outputStream().use { pdfDocument.writeTo(it) }
        pdfDocument.close()
    }

    fun saveEditedPdfPages(pages: List<EditablePdfPage>, outputFile: File) {
        val pdfDocument = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842

        pages.forEachIndexed { idx, editablePage ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, idx + 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas: Canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            // 1. Draw original page bitmap (with optional rotation)
            editablePage.backgroundBitmap?.let { bmp ->
                val drawBmp = if (editablePage.rotationDegrees % 360 != 0) {
                    val matrix = Matrix().apply { postRotate(editablePage.rotationDegrees.toFloat()) }
                    Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                } else bmp

                val scale = minOf(
                    pageWidth.toFloat() / drawBmp.width.toFloat(),
                    pageHeight.toFloat() / drawBmp.height.toFloat()
                )
                val destW = drawBmp.width * scale
                val destH = drawBmp.height * scale
                val left = (pageWidth - destW) / 2f
                val top = (pageHeight - destH) / 2f
                canvas.drawBitmap(drawBmp, null, RectF(left, top, left + destW, top + destH), null)
                if (drawBmp !== bmp) drawBmp.recycle()
            }

            // 2. Draw ink strokes
            editablePage.strokes.forEach { stroke ->
                if (stroke.points.size >= 2) {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = stroke.colorArgb
                        style = Paint.Style.STROKE
                        strokeWidth = stroke.strokeWidth
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    val path = Path()
                    val first = stroke.points.first()
                    path.moveTo(first.first * pageWidth, first.second * pageHeight)
                    for (i in 1 until stroke.points.size) {
                        val pt = stroke.points[i]
                        path.lineTo(pt.first * pageWidth, pt.second * pageHeight)
                    }
                    canvas.drawPath(path, paint)
                }
            }

            // 3. Draw text annotations (honoring font family & vertical reflow so text never collides)
            val sortedNotes = editablePage.annotations.sortedBy { it.yFraction }
            val occupiedRects = mutableListOf<RectF>()
            sortedNotes.forEach { note ->
                if (note.text.isEmpty()) return@forEach
                val baseTypeface = when (note.fontFamily.lowercase()) {
                    "serif" -> Typeface.SERIF
                    "mono", "monospace" -> Typeface.MONOSPACE
                    else -> Typeface.SANS_SERIF
                }
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = note.colorArgb
                    textSize = note.fontSizeSp
                    typeface = Typeface.create(baseTypeface, Typeface.NORMAL)
                }
                val x = (note.xFraction * pageWidth).coerceIn(16f, pageWidth - 120f)
                var y = (note.yFraction * pageHeight).coerceIn(16f, pageHeight - 40f)
                val maxW = (pageWidth - x - 16f).toInt().coerceAtLeast(80)
                val layout = StaticLayout.Builder.obtain(note.text, 0, note.text.length, textPaint, maxW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .build()
                val noteH = layout.height.toFloat().coerceAtLeast(note.fontSizeSp * 1.2f)
                val noteRight = x + maxW
                for (prev in occupiedRects) {
                    val horizOverlap = x < prev.right && noteRight > prev.left
                    if (horizOverlap && y < prev.bottom + 4f && y + noteH > prev.top) {
                        y = (prev.bottom + 6f).coerceAtMost(pageHeight - noteH - 12f)
                    }
                }
                occupiedRects.add(RectF(x, y, noteRight, y + noteH))
                canvas.save()
                canvas.translate(x, y)
                layout.draw(canvas)
                canvas.restore()
            }

            pdfDocument.finishPage(page)
        }

        outputFile.outputStream().use { pdfDocument.writeTo(it) }
        pdfDocument.close()
    }

    private fun buildDocxRunsForText(
        prefix: String,
        text: String,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseUnderline: Boolean,
        baseStrike: Boolean,
        baseFont: String,
        baseSize: Float,
        baseHighlight: String?,
        baseColor: String?,
        spans: List<InlineTextSpan>
    ): List<DocxRun> {
        val isCode = baseFont.equals("Courier New", ignoreCase = true)
        if (spans.isEmpty() || text.isEmpty()) {
            return listOf(
                DocxRun(
                    text = prefix + text,
                    bold = baseBold,
                    italic = baseItalic,
                    underline = baseUnderline,
                    isCode = isCode,
                    fontFamily = baseFont,
                    fontSizeSp = baseSize,
                    strikethrough = baseStrike,
                    highlightHex = baseHighlight,
                    textColorHex = baseColor
                )
            )
        }
        val len = text.length
        val cuts = sortedSetOf(0, len)
        for (sp in spans) {
            val s = sp.start.coerceIn(0, len)
            val e = sp.end.coerceIn(0, len)
            if (e > s) {
                cuts.add(s)
                cuts.add(e)
            }
        }
        val points = cuts.toList()
        val runs = ArrayList<DocxRun>(points.size)
        if (prefix.isNotEmpty()) {
            runs.add(
                DocxRun(
                    text = prefix,
                    bold = baseBold,
                    italic = baseItalic,
                    underline = baseUnderline,
                    isCode = isCode,
                    fontFamily = baseFont,
                    fontSizeSp = baseSize,
                    strikethrough = baseStrike,
                    highlightHex = baseHighlight,
                    textColorHex = baseColor
                )
            )
        }
        for (i in 0 until points.lastIndex) {
            val s = points[i]
            val e = points[i + 1]
            if (e <= s) continue
            var b = baseBold
            var ital = baseItalic
            var ul = baseUnderline
            var st = baseStrike
            var hl = baseHighlight
            var col = baseColor
            var sz = baseSize
            for (sp in spans) {
                if (sp.start <= s && sp.end >= e) {
                    sp.bold?.let { b = it }
                    sp.italic?.let { ital = it }
                    sp.underline?.let { ul = it }
                    sp.strikethrough?.let { st = it }
                    sp.highlightHex?.let { hl = if (it.isEmpty()) null else it }
                    sp.textColorHex?.let { col = if (it.isEmpty()) null else it }
                    sp.fontSizeSp?.let { sz = it }
                }
            }
            runs.add(
                DocxRun(
                    text = text.substring(s, e),
                    bold = b,
                    italic = ital,
                    underline = ul,
                    isCode = isCode,
                    fontFamily = baseFont,
                    fontSizeSp = sz,
                    strikethrough = st,
                    highlightHex = hl,
                    textColorHex = col
                )
            )
        }
        return runs.ifEmpty {
            listOf(DocxRun(text = prefix + text, bold = baseBold, italic = baseItalic, underline = baseUnderline, fontFamily = baseFont, fontSizeSp = baseSize))
        }
    }

    fun saveSpreadsheet(rows: List<List<String>>, outputFile: File) {
        val ext = outputFile.extension.lowercase()
        when (ext) {
            "xlsx" -> OoxmlBuilders.writeXlsx(rows, outputFile)
            "tsv" -> outputFile.writeText(rows.joinToString("\n") { it.joinToString("\t") })
            else -> {
                val csv = rows.joinToString("\n") { row ->
                    row.joinToString(",") { cell ->
                        if (cell.contains(',') || cell.contains('"') || cell.contains('\n')) {
                            "\"${cell.replace("\"", "\"\"")}\""
                        } else cell
                    }
                }
                outputFile.writeText(csv)
            }
        }
    }
}
