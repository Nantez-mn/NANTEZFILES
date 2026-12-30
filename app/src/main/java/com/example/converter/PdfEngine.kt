package com.example.converter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater

object PdfEngine {

    // Android's native PdfRenderer is not thread-safe; serialize all instances to prevent native crashes.
    internal val pdfRendererLock = Any()

    private const val PAGE_WIDTH = 595   // A4 points
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_H = 44f
    private const val MARGIN_V = 48f

    data class ExtractedPdfPage(
        val pageNumber: Int,
        val paragraphs: List<String>
    )

    /**
     * Renders every PDF page via Android's native PdfRenderer to crisp Bitmaps.
     */
    fun renderPdfToBitmaps(
        pdfFile: File,
        scale: Float = 1.8f,
        maxPages: Int = 50,
        lowRam: Boolean = false
    ): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        val maxW = if (lowRam) 960 else 1650
        val maxH = if (lowRam) 1360 else 2340
        synchronized(pdfRendererLock) {
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val count = renderer.pageCount.coerceAtMost(maxPages)
                    for (i in 0 until count) {
                        val stopRendering = try {
                            renderer.openPage(i).use { page ->
                                val w = (page.width * scale).toInt().coerceIn(320, maxW)
                                val h = (page.height * scale).toInt().coerceIn(320, maxH)
                                // PdfRenderer requires ARGB_8888; down-convert to RGB_565 on low-RAM to halve retained RAM.
                                val argb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                argb.eraseColor(Color.WHITE)
                                page.render(argb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                if (lowRam) {
                                    val compact = argb.copy(Bitmap.Config.RGB_565, false)
                                    if (compact != null) {
                                        argb.recycle()
                                        bitmaps.add(compact)
                                    } else {
                                        bitmaps.add(argb)
                                    }
                                } else {
                                    bitmaps.add(argb)
                                }
                            }
                            false
                        } catch (_: OutOfMemoryError) {
                            true
                        }
                        if (stopRendering) break
                    }
                }
            }
        }
        return bitmaps
    }

    /**
     * Pure-Kotlin PDF content-stream text extractor supporting uncompressed & FlateDecode streams,
     * BT/ET blocks, Tj/TJ/'/" operators, octal escapes, and ToUnicode CMap decoding.
     */
    fun extractPdfText(pdfFile: File): List<String> {
        val rawBytes = pdfFile.readBytes()
        val latin = String(rawBytes, Charsets.ISO_8859_1)

        val streamRegex = Regex("stream\\r?\\n(.*?)\\r?\\n?endstream", RegexOption.DOT_MATCHES_ALL)
        val streams = streamRegex.findAll(latin).map { match ->
            val streamText = match.groupValues[1]
            val streamBytes = streamText.toByteArray(Charsets.ISO_8859_1)
            decompressIfDeflate(streamBytes) ?: streamText
        }.toList()

        // Extract any ToUnicode hex map entries
        val unicodeMap = mutableMapOf<String, String>()
        for (s in streams) {
            if (s.contains("beginbfchar") || s.contains("beginbfrange")) {
                parseToUnicodeMap(s, unicodeMap)
            }
        }

        val extractedPages = mutableListOf<String>()
        for (s in streams) {
            if (!s.contains("BT") && !s.contains("Tj") && !s.contains("TJ")) continue
            val text = parseContentStreamText(s, unicodeMap).trim()
            if (text.isNotBlank() && !isProbablyGarbledText(text)) {
                extractedPages.add(text)
            }
        }
        return extractedPages
    }

    /**
     * Detects shifted/corrupt glyph-decoded PDF text (e.g. missing ToUnicode CMap producing Caesar-shifted symbols).
     */
    private fun isProbablyGarbledText(text: String): Boolean {
        val sample = text.trim()
        if (sample.length < 24) return false
        var alphaSpaceCount = 0
        var weirdSymbolCount = 0
        for (ch in sample) {
            when {
                ch.isLetter() || ch == ' ' || ch == '\n' || ch == '\t' -> alphaSpaceCount++
                ch in setOf('*', '^', '\\', '`', '~', '|', '<', '>', ';', '[', ']', '{', '}', '&', '%') -> weirdSymbolCount++
            }
        }
        val weirdRatio = weirdSymbolCount.toFloat() / sample.length.toFloat()
        val alphaRatio = alphaSpaceCount.toFloat() / sample.length.toFloat()
        return weirdRatio > 0.085f || alphaRatio < 0.55f
    }

    /**
     * Extracts text for a specific 0-based page index when available, falling back to full document text.
     */
    fun extractPdfPageText(pdfFile: File, pageIndex: Int): String {
        val sections = extractPdfText(pdfFile)
        if (sections.isEmpty()) return ""
        return sections.getOrNull(pageIndex) ?: sections.joinToString("\n\n")
    }

    /**
     * Extracts embedded JPEG (/DCTDecode) images directly from PDF binary streams.
     * Fast, zero-rendering, preserves original image clarity inside converted DOCX files.
     */
    fun extractEmbeddedJpegImages(pdfFile: File, maxImages: Int = 24): List<Triple<ByteArray, Int, Int>> {
        val results = mutableListOf<Triple<ByteArray, Int, Int>>()
        val bytes = runCatching { pdfFile.readBytes() }.getOrNull() ?: return results
        val latin = String(bytes, Charsets.ISO_8859_1)
        val marker = "/DCTDecode"
        var searchPos = 0
        while (results.size < maxImages) {
            val idx = latin.indexOf(marker, searchPos)
            if (idx < 0) break
            val streamKw = latin.indexOf("stream", idx)
            if (streamKw < 0 || streamKw - idx > 512) {
                searchPos = idx + marker.length
                continue
            }
            var dataStart = streamKw + 6
            if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++
            val endKw = latin.indexOf("endstream", dataStart)
            if (endKw <= dataStart) {
                searchPos = dataStart
                continue
            }
            var dataEnd = endKw
            if (dataEnd > dataStart && bytes[dataEnd - 1] == '\n'.code.toByte()) dataEnd--
            if (dataEnd > dataStart && bytes[dataEnd - 1] == '\r'.code.toByte()) dataEnd--
            if (dataEnd - dataStart >= 512 && dataEnd - dataStart <= 6 * 1024 * 1024) {
                val slice = bytes.copyOfRange(dataStart, dataEnd)
                if (slice[0] == 0xFF.toByte() && slice[1] == 0xD8.toByte()) {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(slice, 0, slice.size, opts)
                    if (opts.outWidth >= 32 && opts.outHeight >= 32) {
                        val bmp = BitmapFactory.decodeByteArray(slice, 0, slice.size)
                        if (bmp != null) {
                            val maxDim = 1280
                            val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                                val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                                Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt().coerceAtLeast(1), (bmp.height * ratio).toInt().coerceAtLeast(1), true)
                            } else bmp
                            val outPng = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.PNG, 90, outPng)
                            val w = scaled.width
                            val h = scaled.height
                            if (scaled !== bmp) scaled.recycle()
                            bmp.recycle()
                            results.add(Triple(outPng.toByteArray(), w, h))
                        }
                    }
                }
            }
            searchPos = endKw + 9
        }
        return results
    }

    fun convertPdfToDocx(
        pdfFile: File,
        outputFile: File,
        mode: PdfToDocxMode,
        onProgress: (Float) -> Unit
    ): String {
        val blocks = mutableListOf<DocxBlock>()
        val extractedSections = if (mode != PdfToDocxMode.HIGH_FIDELITY_PAGES) {
            extractPdfText(pdfFile)
        } else emptyList()
        onProgress(0.22f)

        val embeddedImages = if (mode == PdfToDocxMode.SMART_HYBRID) {
            extractEmbeddedJpegImages(pdfFile)
        } else emptyList()
        onProgress(0.42f)

        var pageCount = 0
        if (extractedSections.isNotEmpty() && mode != PdfToDocxMode.HIGH_FIDELITY_PAGES) {
            blocks.add(DocxBlock.Heading(1, pdfFile.nameWithoutExtension))
            extractedSections.forEachIndexed { idx, section ->
                if (idx > 0 && mode == PdfToDocxMode.SMART_HYBRID) {
                    blocks.add(DocxBlock.Heading(3, "Section ${idx + 1}"))
                }
                section.split(Regex("\\n{2,}")).forEach { para ->
                    val clean = para.replace('\n', ' ').trim()
                    if (clean.isNotBlank()) {
                        blocks.add(DocxBlock.Paragraph(listOf(DocxRun(clean))))
                    }
                }
            }
            if (embeddedImages.isNotEmpty()) {
                blocks.add(DocxBlock.Heading(2, "Extracted Images (${embeddedImages.size})"))
                embeddedImages.forEach { (pngBytes, w, h) ->
                    blocks.add(DocxBlock.EmbeddedImage(pngBytes, w, h))
                }
            }
        }

        val needVisualFallback = mode == PdfToDocxMode.HIGH_FIDELITY_PAGES ||
            (extractedSections.isEmpty() && embeddedImages.isEmpty())

        if (needVisualFallback) {
            synchronized(pdfRendererLock) {
                val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                pfd.use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        pageCount = renderer.pageCount
                        val limit = pageCount.coerceAtMost(40)
                        for (i in 0 until limit) {
                            renderer.openPage(i).use { page ->
                                val scale = if (mode == PdfToDocxMode.HIGH_FIDELITY_PAGES) 1.6f else 1.25f
                                val w = (page.width * scale).toInt().coerceIn(480, 1320)
                                val h = (page.height * scale).toInt().coerceIn(640, 1860)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val baos = ByteArrayOutputStream()
                                bmp.compress(Bitmap.CompressFormat.PNG, 88, baos)
                                bmp.recycle()

                                blocks.add(DocxBlock.EmbeddedImage(baos.toByteArray(), w, h))
                                if (i < limit - 1) blocks.add(DocxBlock.PageBreak)
                            }
                            onProgress(0.45f + 0.45f * ((i + 1).toFloat() / limit))
                        }
                    }
                }
            }
        } else {
            // Quick page count lookup without rendering bitmaps (instant!)
            runCatching {
                synchronized(pdfRendererLock) {
                    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                        PdfRenderer(descriptor).use { renderer -> pageCount = renderer.pageCount }
                    }
                }
            }
            if (pageCount == 0) pageCount = extractedSections.size.coerceAtLeast(1)
            onProgress(0.88f)
        }

        if (blocks.isEmpty()) {
            blocks.add(DocxBlock.Heading(1, pdfFile.nameWithoutExtension))
            blocks.add(DocxBlock.Paragraph(listOf(DocxRun("Converted from ${pdfFile.name} ($pageCount pages)."))))
        }

        OoxmlBuilders.writeDocx(blocks, outputFile)
        onProgress(1f)
        return when {
            extractedSections.isNotEmpty() && embeddedImages.isNotEmpty() ->
                "Extracted text & ${embeddedImages.size} image(s) from $pageCount PDF page(s) to DOCX"
            extractedSections.isNotEmpty() ->
                "Extracted editable text from $pageCount PDF page(s) to DOCX"
            else ->
                "Converted $pageCount PDF page(s) to DOCX"
        }
    }

    fun writeBlocksToPdf(blocks: List<DocxBlock>, title: String, outputFile: File) {
        val pdfDocument = PdfDocument()
        val contentWidth = (PAGE_WIDTH - MARGIN_H * 2).toInt()
        val maxY = PAGE_HEIGHT - MARGIN_V - 24f

        val h1Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#3E1E8C")
            textSize = 19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val h2Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5B34B8")
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val h3Paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D192B")
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E1B26")
            textSize = 11f
            typeface = Typeface.SANS_SERIF
        }
        val boldBodyPaint = TextPaint(bodyPaint).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val codePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A2240")
            textSize = 10f
            typeface = Typeface.MONOSPACE
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7A708F")
            textSize = 9f
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D6CCF0")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val headerBgPaint = Paint().apply {
            color = Color.parseColor("#EFE9FF")
            style = Paint.Style.FILL
        }

        var pageNum = 1
        var currentPage = pdfDocument.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
        var canvas = currentPage.canvas
        var y = MARGIN_V

        fun startNewPage() {
            canvas.drawText("$title · Page $pageNum", MARGIN_H, PAGE_HEIGHT - 20f, footerPaint)
            pdfDocument.finishPage(currentPage)
            pageNum++
            currentPage = pdfDocument.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            canvas = currentPage.canvas
            y = MARGIN_V
        }

        fun drawWrappedText(
            text: String,
            paint: TextPaint,
            indent: Float = 0f,
            spaceAfter: Float = 8f,
            alignment: String = "LEFT",
            highlightHex: String? = null
        ) {
            val width = (contentWidth - indent).toInt().coerceAtLeast(100)
            val layoutAlign = when (alignment.uppercase()) {
                "CENTER" -> Layout.Alignment.ALIGN_CENTER
                "RIGHT" -> Layout.Alignment.ALIGN_OPPOSITE
                else -> Layout.Alignment.ALIGN_NORMAL
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(layoutAlign)
                .setLineSpacing(2f, 1.15f)
                .build()
            val bgPaint = highlightHex?.takeIf { it.isNotBlank() }?.let { hex ->
                runCatching { Color.parseColor("#${hex.removePrefix("#")}") }.getOrNull()?.let { c ->
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c; style = Paint.Style.FILL }
                }
            }

            if (y + layout.height > maxY && y > MARGIN_V + 10f) {
                startNewPage()
            }
            if (layout.height <= (maxY - MARGIN_V)) {
                canvas.save()
                canvas.translate(MARGIN_H + indent, y)
                if (bgPaint != null) {
                    canvas.drawRect(-2f, -1f, width + 2f, layout.height + 2f, bgPaint)
                }
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + spaceAfter
            } else {
                // Split multi-page long paragraphs line-by-line
                for (line in 0 until layout.lineCount) {
                    val lineText = text.substring(layout.getLineStart(line), layout.getLineEnd(line))
                    val lineH = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
                    if (y + lineH > maxY) startNewPage()
                    if (bgPaint != null) {
                        canvas.drawRect(MARGIN_H + indent - 2f, y - 1f, MARGIN_H + contentWidth + 2f, y + lineH + 1f, bgPaint)
                    }
                    canvas.drawText(lineText, MARGIN_H + indent, y + lineH - 3f, paint)
                    y += lineH + 2f
                }
                y += spaceAfter
            }
        }

        fun resolvePdfTypeface(fontName: String, bold: Boolean, italic: Boolean): Typeface {
            val base = when {
                fontName.contains("Times", ignoreCase = true) ||
                    fontName.contains("Georgia", ignoreCase = true) ||
                    fontName.contains("Serif", ignoreCase = true) -> Typeface.SERIF
                fontName.contains("Courier", ignoreCase = true) ||
                    fontName.contains("Mono", ignoreCase = true) -> Typeface.MONOSPACE
                else -> Typeface.SANS_SERIF
            }
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            return Typeface.create(base, style)
        }

        for (block in blocks) {
            when (block) {
                is DocxBlock.Heading -> {
                    val basePaint = when (block.level) {
                        1 -> h1Paint
                        2 -> h2Paint
                        else -> h3Paint
                    }
                    val paint = TextPaint(basePaint).apply {
                        typeface = resolvePdfTypeface(block.fontFamily, bold = true, italic = false)
                        block.fontSizeSp?.let { textSize = (it * 0.88f).coerceIn(10f, 72f) }
                        block.textColorHex?.takeIf { it.isNotBlank() }?.let { hex ->
                            runCatching { Color.parseColor("#${hex.removePrefix("#")}") }.getOrNull()?.let { color = it }
                        }
                    }
                    y += 4f
                    drawWrappedText(
                        block.text,
                        paint,
                        spaceAfter = 10f,
                        alignment = block.alignment,
                        highlightHex = block.highlightHex
                    )
                }
                is DocxBlock.Paragraph -> {
                    val joined = block.runs.joinToString("") { it.text }
                    if (joined.isNotBlank()) {
                        val firstRun = block.runs.firstOrNull()
                        val allBold = block.runs.isNotEmpty() && block.runs.all { it.bold }
                        val allItalic = block.runs.isNotEmpty() && block.runs.all { it.italic }
                        val allUnderline = block.runs.isNotEmpty() && block.runs.all { it.underline }
                        val allStrike = block.runs.isNotEmpty() && block.runs.all { it.strikethrough }
                        val allCode = block.runs.isNotEmpty() && block.runs.all { it.isCode }
                        val fontName = if (allCode) "Courier New" else (firstRun?.fontFamily ?: "Calibri")
                        val runSize = firstRun?.fontSizeSp ?: 15f
                        val paint = TextPaint(if (allCode) codePaint else bodyPaint).apply {
                            typeface = resolvePdfTypeface(fontName, bold = allBold, italic = allItalic)
                            textSize = if (allCode && runSize == 15f) 10f else (runSize * 0.74f).coerceIn(8f, 72f)
                            isUnderlineText = allUnderline
                            isStrikeThruText = allStrike
                            firstRun?.textColorHex?.takeIf { it.isNotBlank() }?.let { hex ->
                                runCatching { Color.parseColor("#${hex.removePrefix("#")}") }.getOrNull()?.let { color = it }
                            }
                        }
                        val prefix = if (block.isBullet) "•  " else ""
                        drawWrappedText(
                            prefix + joined,
                            paint,
                            indent = if (block.isBullet) 12f else 0f,
                            alignment = block.alignment,
                            highlightHex = firstRun?.highlightHex
                        )
                    }
                }
                is DocxBlock.Table -> {
                    if (block.rows.isNotEmpty()) {
                        val cols = block.rows.maxOf { it.size }.coerceAtLeast(1)
                        val colWidth = contentWidth.toFloat() / cols
                        block.rows.forEachIndexed { rowIdx, row ->
                            val rowH = 22f
                            if (y + rowH > maxY) startNewPage()
                            for (c in 0 until cols) {
                                val cellRect = RectF(
                                    MARGIN_H + c * colWidth,
                                    y,
                                    MARGIN_H + (c + 1) * colWidth,
                                    y + rowH
                                )
                                if (rowIdx == 0) {
                                    canvas.drawRect(cellRect, headerBgPaint)
                                }
                                canvas.drawRect(cellRect, borderPaint)
                                val valText = row.getOrNull(c) ?: ""
                                val clipped = if (valText.length > 26) valText.take(23) + "…" else valText
                                val p = if (rowIdx == 0) boldBodyPaint else bodyPaint
                                canvas.drawText(clipped, cellRect.left + 5f, cellRect.bottom - 7f, p)
                            }
                            y += rowH
                        }
                        y += 10f
                    }
                }
                is DocxBlock.EmbeddedImage -> {
                    val bmp = BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size)
                    if (bmp != null) {
                        val maxW = contentWidth.toFloat()
                        val maxH = (maxY - MARGIN_V)
                        val ratio = minOf(maxW / bmp.width, maxH / bmp.height, 1f)
                        val drawW = bmp.width * ratio
                        val drawH = bmp.height * ratio
                        if (y + drawH > maxY) startNewPage()
                        val dest = RectF(MARGIN_H, y, MARGIN_H + drawW, y + drawH)
                        canvas.drawBitmap(bmp, null, dest, null)
                        y += drawH + 10f
                        bmp.recycle()
                    }
                }
                DocxBlock.PageBreak -> startNewPage()
            }
        }

        try {
            canvas.drawText("$title · Page $pageNum", MARGIN_H, PAGE_HEIGHT - 20f, footerPaint)
            pdfDocument.finishPage(currentPage)
            outputFile.parentFile?.mkdirs()
            outputFile.outputStream().use { pdfDocument.writeTo(it) }
        } finally {
            runCatching { pdfDocument.close() }
        }
    }

    fun writeImagesToPdf(imageFiles: List<File>, outputFile: File) {
        val pdfDocument = PdfDocument()
        try {
            imageFiles.forEachIndexed { index, imgFile ->
                val bmp = BitmapFactory.decodeFile(imgFile.absolutePath) ?: return@forEachIndexed
                if (bmp.width <= 0 || bmp.height <= 0) {
                    bmp.recycle()
                    return@forEachIndexed
                }
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas: Canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val availW = PAGE_WIDTH - 48f
                val availH = PAGE_HEIGHT - 48f
                val ratio = minOf(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                val drawW = bmp.width * ratio
                val drawH = bmp.height * ratio
                val left = (PAGE_WIDTH - drawW) / 2f
                val top = (PAGE_HEIGHT - drawH) / 2f
                canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), null)
                bmp.recycle()
                pdfDocument.finishPage(page)
            }
            outputFile.parentFile?.mkdirs()
            outputFile.outputStream().use { pdfDocument.writeTo(it) }
        } finally {
            runCatching { pdfDocument.close() }
        }
    }

    private fun decompressIfDeflate(bytes: ByteArray): String? {
        return try {
            val inflater = Inflater()
            inflater.setInput(bytes)
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buffer, 0, count)
                }
            }
            inflater.end()
            val result = out.toByteArray()
            if (result.isEmpty()) null else String(result, Charsets.ISO_8859_1)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseToUnicodeMap(cmap: String, out: MutableMap<String, String>) {
        // 1. Parse beginbfchar ... endbfchar blocks strictly (exact <src> <dst> pairs)
        val bfCharSectionRegex = Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL)
        val bfCharPairRegex = Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>")
        bfCharSectionRegex.findAll(cmap).forEach { section ->
            bfCharPairRegex.findAll(section.groupValues[1]).forEach { match ->
                val src = match.groupValues[1].uppercase()
                val dstHex = match.groupValues[2]
                val decoded = decodeUtf16BeHex(dstHex)
                if (decoded.isNotEmpty()) out[src] = decoded
            }
        }

        // 2. Parse beginbfrange ... endbfrange blocks properly (<start> <end> <dstStart> or array form)
        val bfRangeSectionRegex = Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL)
        val bfRangeTripleRegex = Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>")
        val bfRangeArrayRegex = Regex("<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL)
        bfRangeSectionRegex.findAll(cmap).forEach { section ->
            val body = section.groupValues[1]
            bfRangeArrayRegex.findAll(body).forEach { match ->
                val startHex = match.groupValues[1].uppercase()
                val endHex = match.groupValues[2].uppercase()
                val width = startHex.length
                val startCode = startHex.toIntOrNull(16) ?: return@forEach
                val endCode = endHex.toIntOrNull(16) ?: return@forEach
                val targets = Regex("<([0-9A-Fa-f]+)>").findAll(match.groupValues[3]).map { it.groupValues[1] }.toList()
                val count = minOf(endCode - startCode + 1, targets.size, 1024)
                for (offset in 0 until count) {
                    val srcKey = (startCode + offset).toString(16).uppercase().padStart(width, '0')
                    val decoded = decodeUtf16BeHex(targets[offset])
                    if (decoded.isNotEmpty()) out[srcKey] = decoded
                }
            }
            val bodyWithoutArrays = bfRangeArrayRegex.replace(body, "")
            bfRangeTripleRegex.findAll(bodyWithoutArrays).forEach { match ->
                val startHex = match.groupValues[1].uppercase()
                val endHex = match.groupValues[2].uppercase()
                val dstHex = match.groupValues[3].uppercase()
                val width = startHex.length
                val startCode = startHex.toIntOrNull(16) ?: return@forEach
                val endCode = endHex.toIntOrNull(16) ?: return@forEach
                val dstStart = dstHex.toIntOrNull(16) ?: return@forEach
                val count = (endCode - startCode + 1).coerceIn(0, 1024)
                for (offset in 0 until count) {
                    val srcKey = (startCode + offset).toString(16).uppercase().padStart(width, '0')
                    val dstCode = dstStart + offset
                    if (dstCode in 0x20..0xFFFF) {
                        out[srcKey] = dstCode.toChar().toString()
                    }
                }
            }
        }
    }

    private fun decodeUtf16BeHex(hex: String): String {
        val padded = if (hex.length % 4 == 0) hex else hex.padStart(((hex.length + 3) / 4) * 4, '0')
        val sb = StringBuilder()
        var i = 0
        while (i + 3 < padded.length) {
            val code = padded.substring(i, i + 4).toIntOrNull(16) ?: 0
            if (code in 0x20..0xFFFF) sb.append(code.toChar())
            i += 4
        }
        return sb.toString()
    }

    private fun parseContentStreamText(stream: String, unicodeMap: Map<String, String>): String {
        val sb = StringBuilder()
        var i = 0
        val len = stream.length
        while (i < len) {
            when (stream[i]) {
                '(' -> {
                    val end = findClosingParen(stream, i + 1)
                    val literal = decodePdfLiteral(stream.substring(i + 1, end))
                    val after = stream.substring(end + 1, minOf(len, end + 10)).trimStart()
                    if (after.startsWith("Tj") || after.startsWith("'") || after.startsWith("\"")) {
                        sb.append(literal)
                        if (after.startsWith("'")) sb.append("\n")
                    }
                    i = end + 1
                }
                '[' -> {
                    val closeBracket = stream.indexOf(']', i + 1)
                    if (closeBracket > i) {
                        val after = stream.substring(closeBracket + 1, minOf(len, closeBracket + 10)).trimStart()
                        if (after.startsWith("TJ")) {
                            val inside = stream.substring(i + 1, closeBracket)
                            sb.append(parseTjArray(inside, unicodeMap))
                        }
                        i = closeBracket + 1
                    } else {
                        i++
                    }
                }
                '<' -> {
                    if (i + 1 < len && stream[i + 1] != '<') {
                        val closeHex = stream.indexOf('>', i + 1)
                        if (closeHex > i) {
                            val after = stream.substring(closeHex + 1, minOf(len, closeHex + 10)).trimStart()
                            if (after.startsWith("Tj") || after.startsWith("'")) {
                                sb.append(decodePdfHexString(stream.substring(i + 1, closeHex), unicodeMap))
                            }
                            i = closeHex + 1
                        } else i++
                    } else {
                        i += 2
                    }
                }
                'T' -> {
                    if (i + 1 < len && (stream[i + 1] == '*' || stream[i + 1] == 'D' || stream[i + 1] == 'd')) {
                        if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append("\n")
                        i += 2
                    } else i++
                }
                'E' -> {
                    if (i + 1 < len && stream[i + 1] == 'T') {
                        if (sb.isNotEmpty() && !sb.endsWith("\n\n")) sb.append("\n")
                        i += 2
                    } else i++
                }
                else -> i++
            }
        }
        return sb.toString()
            .replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), "")
            .replace(Regex(" {2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
    }

    private fun parseTjArray(inside: String, unicodeMap: Map<String, String>): String {
        val sb = StringBuilder()
        var idx = 0
        while (idx < inside.length) {
            when (inside[idx]) {
                '(' -> {
                    val end = findClosingParen(inside, idx + 1)
                    sb.append(decodePdfLiteral(inside.substring(idx + 1, end)))
                    idx = end + 1
                }
                '<' -> {
                    val end = inside.indexOf('>', idx + 1)
                    if (end > idx) {
                        sb.append(decodePdfHexString(inside.substring(idx + 1, end), unicodeMap))
                        idx = end + 1
                    } else idx++
                }
                '-' -> {
                    // Negative kerning > 120 usually indicates a space
                    val numEnd = (idx + 1 until inside.length).takeWhile { inside[it].isDigit() || inside[it] == '.' }
                    if (numEnd.isNotEmpty()) {
                        val valNum = inside.substring(idx + 1, idx + 1 + numEnd.size).toDoubleOrNull() ?: 0.0
                        if (valNum >= 140.0 && sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(" ")
                        idx += 1 + numEnd.size
                    } else idx++
                }
                else -> idx++
            }
        }
        return sb.toString()
    }

    private fun findClosingParen(s: String, start: Int): Int {
        var depth = 1
        var i = start
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i += 2
                '(' -> { depth++; i++ }
                ')' -> {
                    depth--
                    if (depth == 0) return i
                    i++
                }
                else -> i++
            }
        }
        return s.length
    }

    private fun decodePdfLiteral(raw: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    '(', ')', '\\' -> { sb.append(next); i += 2 }
                    in '0'..'7' -> {
                        val oct = raw.substring(i + 1, minOf(raw.length, i + 4)).takeWhile { it in '0'..'7' }
                        sb.append(oct.toInt(8).toChar())
                        i += 1 + oct.length
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                sb.append(raw[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun decodePdfHexString(hexRaw: String, unicodeMap: Map<String, String>): String {
        val clean = hexRaw.filter { !it.isWhitespace() }.uppercase()
        if (clean.isEmpty()) return ""
        if (unicodeMap.isNotEmpty()) {
            val sb = StringBuilder()
            var i = 0
            val step = if (unicodeMap.keys.any { it.length == 4 }) 4 else 2
            while (i + step <= clean.length) {
                val key = clean.substring(i, i + step)
                val mapped = unicodeMap[key]
                if (mapped != null) {
                    sb.append(mapped)
                } else {
                    val code = key.toIntOrNull(16) ?: 32
                    if (code in 32..126) sb.append(code.toChar())
                }
                i += step
            }
            if (sb.isNotEmpty()) return sb.toString()
        }
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < clean.length) {
            val code = clean.substring(i, i + 2).toIntOrNull(16) ?: 0
            if (code in 32..126) sb.append(code.toChar())
            i += 2
        }
        return sb.toString()
    }

    /**
     * Merges multiple PDF files into one combined PDF page-by-page.
     * Renders and recycles each page individually to keep peak memory low on constrained devices.
     */
    fun mergePdfs(
        pdfFiles: List<File>,
        outputFile: File,
        lowRam: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Int {
        require(pdfFiles.size >= 2) { "Select at least 2 PDF files to merge" }
        val maxRenderSide = if (lowRam) 1150 else 1700
        val pdfDocument = PdfDocument()
        var mergedPages = 0
        try {
            pdfFiles.forEachIndexed { fileIdx, srcFile ->
                val baseProgress = fileIdx.toFloat() / pdfFiles.size.toFloat()
                val sliceWeight = 1f / pdfFiles.size.toFloat()
                synchronized(pdfRendererLock) {
                    val pfd = ParcelFileDescriptor.open(srcFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    pfd.use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            val count = renderer.pageCount
                            for (pageIdx in 0 until count) {
                                renderer.openPage(pageIdx).use { page ->
                                    val pageW = page.width.coerceAtLeast(1)
                                    val pageH = page.height.coerceAtLeast(1)
                                    val scale = (maxRenderSide.toFloat() / maxOf(pageW, pageH).toFloat()).coerceIn(1f, 2f)
                                    val bmpW = (pageW * scale).toInt().coerceIn(320, maxRenderSide)
                                    val bmpH = (pageH * scale).toInt().coerceIn(320, maxRenderSide)
                                    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                                    try {
                                        bmp.eraseColor(Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        mergedPages++
                                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, mergedPages).create()
                                        val outPage = pdfDocument.startPage(pageInfo)
                                        val dest = RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                                        outPage.canvas.drawBitmap(bmp, null, dest, Paint(Paint.FILTER_BITMAP_FLAG))
                                        pdfDocument.finishPage(outPage)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                                val frac = baseProgress + sliceWeight * ((pageIdx + 1).toFloat() / count.coerceAtLeast(1))
                                onProgress(frac.coerceIn(0.05f, 0.96f), "Merging ${srcFile.name} (${pageIdx + 1}/$count)…")
                            }
                        }
                    }
                }
            }
            require(mergedPages > 0) { "No renderable pages found in selected PDFs" }
            outputFile.outputStream().use { out ->
                pdfDocument.writeTo(out)
            }
            onProgress(1f, "Done")
            return mergedPages
        } finally {
            pdfDocument.close()
        }
    }
}
