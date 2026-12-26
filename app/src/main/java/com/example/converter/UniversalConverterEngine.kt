package com.example.converter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.util.Base64
import com.example.data.FileRepository
import com.example.model.ManagedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ArchiveEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean
)

data class ConversionResult(
    val outputFiles: List<File>,
    val summary: String
)

class UniversalConverterEngine(
    private val fileRepository: FileRepository
) {

    suspend fun convertSingleFile(
        source: ManagedFile,
        targetFormat: ConversionFormat,
        pdfToDocxMode: PdfToDocxMode = PdfToDocxMode.SMART_HYBRID,
        imageQuality: Int = 90,
        customOutputDir: File? = null,
        onProgress: (Float, String) -> Unit
    ): Result<ConversionResult> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.08f, "Preparing ${source.name}…")
            val localSource = fileRepository.resolveLocalTempCopy(source)
            val baseName = source.name.substringBeforeLast('.', source.name)
            val srcExt = source.extension.lowercase()
            val outDir = (customOutputDir ?: fileRepository.convertedDir).apply { mkdirs() }

            when (targetFormat) {
                ConversionFormat.UNZIP -> {
                    require(localSource.exists() && localSource.length() >= 4L) {
                        "Archive \"${source.name}\" is empty or incomplete. Please re-download it and try again."
                    }
                    val safeFolderName = sanitizeArchiveFolderName(baseName)
                    val destFolder = fileRepository.uniqueTargetFile(outDir, safeFolderName)
                    val actualDir = if (destFolder.exists() || destFolder.mkdirs()) {
                        destFolder
                    } else {
                        val fallbackDir = fileRepository.uniqueTargetFile(fileRepository.convertedDir, safeFolderName)
                        check(fallbackDir.exists() || fallbackDir.mkdirs()) {
                            "Unable to create extraction folder. Check storage permission or choose another folder."
                        }
                        fallbackDir
                    }
                    val outcome = extractArchiveDetailed(localSource, srcExt, actualDir, onProgress)
                    val summaryMsg = buildString {
                        append("Extracted ${outcome.files.size} file(s) into ${actualDir.name}")
                        if (outcome.skippedCount > 0) {
                            append(" (${outcome.skippedCount} skipped")
                            outcome.firstSkipReason?.let { append(": $it") }
                            append(")")
                        }
                    }
                    ConversionResult(outcome.files, summaryMsg)
                }
                ConversionFormat.ZIP -> {
                    val zipOut = fileRepository.uniqueTargetFile(outDir, "$baseName.zip")
                    onProgress(0.35f, "Compressing ${source.name}…")
                    zipFiles(listOf(localSource to source.name), zipOut)
                    onProgress(1f, "Done")
                    ConversionResult(listOf(zipOut), "Compressed into ${zipOut.name}")
                }
                ConversionFormat.BASE64 -> {
                    val txtOut = fileRepository.uniqueTargetFile(outDir, "${baseName}_base64.txt")
                    onProgress(0.4f, "Encoding Base64…")
                    val encoded = Base64.encodeToString(localSource.readBytes(), Base64.NO_WRAP)
                    txtOut.writeText(encoded)
                    onProgress(1f, "Done")
                    ConversionResult(listOf(txtOut), "Encoded ${source.name} as Base64 text")
                }
                ConversionFormat.DOCX -> convertToDocx(localSource, srcExt, baseName, outDir, pdfToDocxMode, onProgress)
                ConversionFormat.PDF -> convertToPdf(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.TXT -> convertToTxt(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.MD -> convertToMarkdown(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.HTML -> convertToHtml(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.CSV -> convertToCsv(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.XLSX -> convertToXlsx(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.JSON -> convertToJson(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.XML -> convertToXml(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.PNG, ConversionFormat.JPG, ConversionFormat.WEBP ->
                    convertToImage(localSource, srcExt, baseName, targetFormat, imageQuality, outDir, onProgress)
                ConversionFormat.GIF -> convertToGif(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.STICKER_WEBP -> convertToSticker(localSource, srcExt, baseName, outDir, onProgress)
                ConversionFormat.M4A -> extractOrMuxAudio(localSource, baseName, outDir, onProgress)
            }
        }
    }

    suspend fun convertBatchImagesToPdf(
        sources: List<ManagedFile>,
        outputBaseName: String,
        onProgress: (Float, String) -> Unit
    ): Result<ConversionResult> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.15f, "Loading ${sources.size} images…")
            val localFiles = sources.map { fileRepository.resolveLocalTempCopy(it) }
            val pdfOut = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "$outputBaseName.pdf")
            onProgress(0.55f, "Rendering multi-page PDF…")
            PdfEngine.writeImagesToPdf(localFiles, pdfOut)
            onProgress(1f, "Done")
            ConversionResult(listOf(pdfOut), "Combined ${sources.size} image(s) into ${pdfOut.name}")
        }
    }

    suspend fun mergePdfFiles(
        sources: List<ManagedFile>,
        outputBaseName: String,
        onProgress: (Float, String) -> Unit
    ): Result<ConversionResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(sources.size >= 2) { "Select at least 2 PDF files to merge" }
            onProgress(0.08f, "Preparing ${sources.size} PDFs…")
            val localFiles = sources.map { fileRepository.resolveLocalTempCopy(it) }
            val pdfOut = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "$outputBaseName.pdf")
            val lowRam = Runtime.getRuntime().maxMemory() <= 128L * 1024L * 1024L
            val pages = PdfEngine.mergePdfs(localFiles, pdfOut, lowRam = lowRam, onProgress = onProgress)
            ConversionResult(listOf(pdfOut), "Merged ${sources.size} PDFs ($pages pages) into ${pdfOut.name}")
        }
    }

    suspend fun compressBatchToZip(
        sources: List<ManagedFile>,
        outputBaseName: String,
        customOutputDir: File? = null,
        onProgress: (Float, String) -> Unit
    ): Result<ConversionResult> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.2f, "Gathering ${sources.size} files…")
            val pairs = sources.map { fileRepository.resolveLocalTempCopy(it) to it.name }
            val outDir = (customOutputDir ?: fileRepository.convertedDir).apply { mkdirs() }
            val zipOut = fileRepository.uniqueTargetFile(outDir, "$outputBaseName.zip")
            onProgress(0.6f, "Compressing archive…")
            zipFiles(pairs, zipOut)
            onProgress(1f, "Done")
            ConversionResult(listOf(zipOut), "Archived ${sources.size} file(s) into ${zipOut.name}")
        }
    }

    private fun convertToDocx(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        mode: PdfToDocxMode,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.docx")
        if (srcExt == "pdf") {
            onProgress(0.2f, "Extracting PDF structure & pages…")
            val msg = PdfEngine.convertPdfToDocx(source, outFile, mode) { p ->
                onProgress(0.2f + p * 0.78f, "Converting PDF → DOCX…")
            }
            onProgress(1f, "Done")
            return ConversionResult(listOf(outFile), msg)
        }

        onProgress(0.35f, "Building Word document…")
        val blocks: List<DocxBlock> = when (srcExt) {
            in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif") -> {
                val bmp = BitmapFactory.decodeFile(source.absolutePath)
                    ?: error("Could not decode image")
                val baos = java.io.ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 95, baos)
                val w = bmp.width
                val h = bmp.height
                bmp.recycle()
                listOf(
                    DocxBlock.Heading(1, baseName),
                    DocxBlock.EmbeddedImage(baos.toByteArray(), w, h)
                )
            }
            "csv", "tsv" -> {
                val rows = parseCsvRows(source.readText(), if (srcExt == "tsv") '\t' else ',')
                listOf(DocxBlock.Heading(1, baseName), DocxBlock.Table(rows))
            }
            "md", "markdown" -> markdownToBlocks(source.readText())
            "tex", "ltx", "bib", "cls", "sty" -> LatexEngine.parse(source.readText(), baseName).blocks
            "html", "htm" -> htmlToBlocks(source.readText(), baseName)
            "rtf" -> plainTextToBlocks(stripRtf(source.readText()), baseName)
            "json" -> plainTextToBlocks(prettyJson(source.readText()), baseName, isCode = true)
            else -> plainTextToBlocks(source.readText(), baseName)
        }

        OoxmlBuilders.writeDocx(blocks, outFile)
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Converted ${source.name} to Word (.docx)")
    }

    private fun convertToPdf(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.pdf")
        onProgress(0.3f, "Laying out PDF pages…")
        val isZipHeader = hasZipSignature(source)
        when (srcExt) {
            "docx" -> {
                val blocks = if (isZipHeader) {
                    val parsed = runCatching { OoxmlBuilders.readDocx(source) }.getOrNull().orEmpty()
                    if (parsed.isNotEmpty()) parsed
                    else extractFallbackXmlBlocks(source, "word/document.xml", baseName)
                } else {
                    plainTextToBlocks(extractPrintableTextFallback(source, "DOCX"), baseName)
                }
                check(blocks.isNotEmpty()) {
                    "Could not read any text or images from ${source.name}. File may be corrupted or password-protected."
                }
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "odt" -> {
                check(isZipHeader) { "This .odt file appears corrupted or incomplete." }
                val blocks = extractFallbackXmlBlocks(source, "content.xml", baseName)
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "doc" -> {
                val blocks = if (isZipHeader) {
                    val parsed = runCatching { OoxmlBuilders.readDocx(source) }.getOrNull().orEmpty()
                    if (parsed.isNotEmpty()) parsed else extractFallbackXmlBlocks(source, "word/document.xml", baseName)
                } else {
                    plainTextToBlocks(extractPrintableTextFallback(source, "DOC"), baseName)
                }
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif") -> {
                PdfEngine.writeImagesToPdf(listOf(source), outFile)
            }
            "svg" -> {
                val bmp = rasterizeSimpleSvg(source.readText())
                val tmpPng = File.createTempFile("svg_render_", ".png")
                tmpPng.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                PdfEngine.writeImagesToPdf(listOf(tmpPng), outFile)
                tmpPng.delete()
            }
            "xlsx" -> {
                val rows = OoxmlBuilders.readXlsx(source)
                val blocks = listOf(DocxBlock.Heading(1, baseName), DocxBlock.Table(rows))
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "csv", "tsv" -> {
                val rows = parseCsvRows(source.readText(), if (srcExt == "tsv") '\t' else ',')
                val blocks = listOf(DocxBlock.Heading(1, baseName), DocxBlock.Table(rows))
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "md", "markdown" -> {
                val blocks = markdownToBlocks(source.readText())
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "tex", "ltx", "bib", "cls", "sty" -> {
                val blocks = LatexEngine.parse(source.readText(), baseName).blocks
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "html", "htm" -> {
                val blocks = htmlToBlocks(source.readText(), baseName)
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "rtf" -> {
                val blocks = plainTextToBlocks(stripRtf(source.readText()), baseName)
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            "json" -> {
                val blocks = plainTextToBlocks(prettyJson(source.readText()), baseName, isCode = true)
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
            else -> {
                val blocks = plainTextToBlocks(source.readText(), baseName)
                PdfEngine.writeBlocksToPdf(blocks, baseName, outFile)
            }
        }
        check(outFile.exists() && outFile.length() > 0L) {
            "PDF export produced an empty file for ${source.name}. Please try again."
        }
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Converted ${source.name} to PDF (${outFile.name})")
    }

    private fun hasZipSignature(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        val header = ByteArray(4)
        val count = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        return count >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                (header[2] == 0x05.toByte() && header[3] == 0x06.toByte()))
    }

    private fun extractFallbackXmlBlocks(zipFile: File, entryPath: String, baseName: String): List<DocxBlock> {
        val blocks = mutableListOf<DocxBlock>()
        runCatching {
            ZipFile(zipFile).use { zip ->
                val entry = zip.getEntry(entryPath) ?: return emptyList()
                val xml = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                val paraRegex = Regex("<(?:w:p|text:p|text:h)[^>]*>(.*?)</(?:w:p|text:p|text:h)>", RegexOption.DOT_MATCHES_ALL)
                val tagRegex = Regex("<[^>]+>")
                paraRegex.findAll(xml).forEach { m ->
                    val cleaned = tagRegex.replace(m.groupValues[1], "")
                        .replace("&amp;", "&")
                        .replace("&lt;", "<")
                        .replace("&gt;", ">")
                        .replace("&quot;", "\"")
                        .replace("&apos;", "'")
                        .trim()
                    if (cleaned.isNotEmpty()) {
                        blocks.add(DocxBlock.Paragraph(listOf(DocxRun(cleaned))))
                    }
                }
            }
        }
        return if (blocks.isNotEmpty()) blocks else listOf(DocxBlock.Heading(1, baseName))
    }

    private fun extractPrintableTextFallback(file: File, label: String): String {
        val bytes = runCatching { file.readBytes() }.getOrElse { error("Unable to read $label file.") }
        if (bytes.isEmpty()) error("This $label file is empty.")
        val asciiRuns = Regex("[\\x20-\\x7E\\t\\r\\n]{6,}")
            .findAll(String(bytes, Charsets.ISO_8859_1))
            .map { it.value.trim() }
            .filter { s -> s.count { it.isLetterOrDigit() } >= 4 && !s.startsWith("Root Entry") && !s.startsWith("SummaryInformation") }
            .toList()
        if (asciiRuns.isEmpty()) {
            error("This legacy .$label file cannot be decoded automatically (may be encrypted or binary-only).")
        }
        return asciiRuns.joinToString("\n\n")
    }

    private fun convertToTxt(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.txt")
        onProgress(0.35f, "Extracting text…")
        val text = when (srcExt) {
            "pdf" -> PdfEngine.extractPdfText(source).joinToString("\n\n---\n\n")
                .ifBlank { "No selectable text stream found in ${source.name} (file may be image/scanned PDF)." }
            "docx" -> blocksToPlainText(OoxmlBuilders.readDocx(source))
            "xlsx" -> OoxmlBuilders.readXlsx(source).joinToString("\n") { it.joinToString("\t") }
            "html", "htm" -> stripHtmlTags(source.readText())
            "tex", "ltx", "bib", "cls", "sty" -> LatexEngine.parse(source.readText(), baseName).renderedPlainText
            "rtf" -> stripRtf(source.readText())
            "json" -> prettyJson(source.readText())
            "zip", "gz", "gzip", "tgz" -> listZipEntries(source)
            else -> source.readText()
        }
        outFile.writeText(text)
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Extracted text to ${outFile.name}")
    }

    private fun convertToMarkdown(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.md")
        onProgress(0.4f, "Formatting Markdown…")
        val md = when (srcExt) {
            "docx" -> blocksToMarkdown(OoxmlBuilders.readDocx(source))
            "tex", "ltx", "bib", "cls", "sty" -> blocksToMarkdown(LatexEngine.parse(source.readText(), baseName).blocks)
            "html", "htm" -> htmlToMarkdown(source.readText())
            else -> "# $baseName\n\n${source.readText()}"
        }
        outFile.writeText(md)
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Converted ${source.name} to Markdown")
    }

    private fun convertToHtml(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.html")
        onProgress(0.4f, "Generating HTML…")
        val blocks = when (srcExt) {
            "pdf" -> plainTextToBlocks(PdfEngine.extractPdfText(source).joinToString("\n\n"), baseName)
            "docx" -> OoxmlBuilders.readDocx(source)
            "xlsx" -> listOf(DocxBlock.Heading(1, baseName), DocxBlock.Table(OoxmlBuilders.readXlsx(source)))
            "csv", "tsv" -> listOf(DocxBlock.Heading(1, baseName), DocxBlock.Table(parseCsvRows(source.readText(), if (srcExt == "tsv") '\t' else ',')))
            "md", "markdown" -> markdownToBlocks(source.readText())
            "tex", "ltx", "bib", "cls", "sty" -> LatexEngine.parse(source.readText(), baseName).blocks
            "rtf" -> plainTextToBlocks(stripRtf(source.readText()), baseName)
            else -> plainTextToBlocks(source.readText(), baseName, isCode = srcExt in setOf("json", "xml"))
        }
        outFile.writeText(blocksToHtml(blocks, baseName))
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Converted ${source.name} to HTML")
    }

    private fun convertToCsv(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.csv")
        onProgress(0.4f, "Normalizing rows…")
        val rows: List<List<String>> = when (srcExt) {
            "xlsx" -> OoxmlBuilders.readXlsx(source)
            "json" -> jsonToRows(source.readText())
            else -> parseCsvRows(source.readText(), if (srcExt == "tsv") '\t' else ',')
        }
        outFile.writeText(rowsToCsv(rows))
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Exported ${rows.size} row(s) to ${outFile.name}")
    }

    private fun convertToXlsx(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.xlsx")
        onProgress(0.4f, "Building Excel workbook…")
        val rows = when (srcExt) {
            "json" -> jsonToRows(source.readText())
            else -> parseCsvRows(source.readText(), if (srcExt == "tsv") '\t' else ',')
        }
        OoxmlBuilders.writeXlsx(rows, outFile)
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Created Excel workbook (${rows.size} rows)")
    }

    private fun convertToJson(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.json")
        onProgress(0.4f, "Serializing JSON…")
        val jsonText = when (srcExt) {
            "csv", "tsv" -> rowsToJson(parseCsvRows(source.readText(), if (srcExt == "tsv") '\t' else ','))
            "xlsx" -> rowsToJson(OoxmlBuilders.readXlsx(source))
            "xml" -> xmlToJson(source.readText())
            else -> JSONObject().put("filename", source.name).put("content", source.readText()).toString(2)
        }
        outFile.writeText(jsonText)
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Converted ${source.name} to JSON")
    }

    private fun convertToXml(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.xml")
        onProgress(0.4f, "Generating XML…")
        val xmlText = when (srcExt) {
            "csv", "tsv" -> rowsToXml(parseCsvRows(source.readText(), if (srcExt == "tsv") '\t' else ','))
            "json" -> jsonToXml(source.readText())
            else -> "<document name=\"${OoxmlBuilders.escapeXml(source.name)}\">${OoxmlBuilders.escapeXml(source.readText())}</document>"
        }
        outFile.writeText(xmlText)
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Converted ${source.name} to XML")
    }

    private fun convertToImage(
        source: File,
        srcExt: String,
        baseName: String,
        target: ConversionFormat,
        quality: Int,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val compressFmt = when (target) {
            ConversionFormat.PNG -> Bitmap.CompressFormat.PNG
            ConversionFormat.JPG -> Bitmap.CompressFormat.JPEG
            ConversionFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            else -> Bitmap.CompressFormat.PNG
        }

        if (srcExt == "pdf") {
            onProgress(0.2f, "Rendering PDF pages…")
            val pages = PdfEngine.renderPdfToBitmaps(source)
            val outputs = mutableListOf<File>()
            pages.forEachIndexed { idx, bmp ->
                val outFile = fileRepository.uniqueTargetFile(outDir, "${baseName}_page_${idx + 1}.${target.ext}")
                outFile.outputStream().use { bmp.compress(compressFmt, quality.coerceIn(40, 100), it) }
                bmp.recycle()
                outputs.add(outFile)
                onProgress(0.25f + 0.7f * ((idx + 1).toFloat() / pages.size), "Saved page ${idx + 1} of ${pages.size}")
            }
            onProgress(1f, "Done")
            return ConversionResult(outputs, "Rendered ${outputs.size} ${target.ext.uppercase()} page image(s)")
        }

        onProgress(0.35f, "Decoding image…")
        val bmp = if (srcExt == "svg") {
            rasterizeSimpleSvg(source.readText())
        } else {
            BitmapFactory.decodeFile(source.absolutePath)
                ?: error("Unsupported or corrupted image file")
        }

        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.${target.ext}")
        onProgress(0.75f, "Encoding ${target.ext.uppercase()}…")
        outFile.outputStream().use { bmp.compress(compressFmt, quality.coerceIn(40, 100), it) }
        bmp.recycle()
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Converted ${source.name} to ${target.ext.uppercase()}")
    }

    private fun convertToGif(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.gif")
        val isVideo = srcExt in setOf("mp4", "mkv", "mov", "webm", "avi", "m4v", "3gp")
        if (isVideo) {
            val mmr = android.media.MediaMetadataRetriever()
            val frames = mutableListOf<Bitmap>()
            try {
                mmr.setDataSource(source.absolutePath)
                val durMs = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
                val span = minOf(6000L, durMs.coerceAtLeast(300L))
                val count = (span / 250L).toInt().coerceIn(4, 16)
                val stepUs = (span * 1000L) / count
                for (i in 0 until count) {
                    onProgress(0.15f + 0.6f * (i.toFloat() / count), "Sampling frame ${i + 1}/$count…")
                    val raw = mmr.getFrameAtTime(i * stepUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                    val longest = maxOf(raw.width, raw.height)
                    val scaled = if (longest > 280) {
                        val r = 280f / longest
                        Bitmap.createScaledBitmap(raw, (raw.width * r).toInt().coerceAtLeast(2), (raw.height * r).toInt().coerceAtLeast(2), true)
                            .also { raw.recycle() }
                    } else raw
                    frames.add(scaled)
                }
                require(frames.isNotEmpty()) { "Could not decode video frames" }
                onProgress(0.85f, "Encoding GIF…")
                GifEncoder.encodeBitmaps(frames, delayMs = 180, outFile = outFile)
            } finally {
                frames.forEach { if (!it.isRecycled) it.recycle() }
                runCatching { mmr.release() }
            }
        } else {
            val bmp = BitmapFactory.decodeFile(source.absolutePath) ?: error("Unable to decode image")
            try {
                onProgress(0.65f, "Encoding GIF…")
                val longest = maxOf(bmp.width, bmp.height)
                val scaled = if (longest > 480) {
                    val r = 480f / longest
                    Bitmap.createScaledBitmap(bmp, (bmp.width * r).toInt().coerceAtLeast(2), (bmp.height * r).toInt().coerceAtLeast(2), true)
                } else bmp
                GifEncoder.encodeBitmaps(listOf(scaled), delayMs = 400, outFile = outFile)
                if (scaled !== bmp) scaled.recycle()
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Created GIF: ${outFile.name}")
    }

    private fun convertToSticker(
        source: File,
        srcExt: String,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "${baseName}_sticker.webp")
        val isVideo = srcExt in setOf("mp4", "mkv", "mov", "webm", "avi", "m4v", "3gp")
        onProgress(0.3f, "Generating 512×512 sticker…")
        val raw = if (isVideo) {
            val mmr = android.media.MediaMetadataRetriever()
            try {
                mmr.setDataSource(source.absolutePath)
                mmr.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: error("Could not extract video frame")
            } finally {
                runCatching { mmr.release() }
            }
        } else {
            BitmapFactory.decodeFile(source.absolutePath) ?: error("Unable to decode image")
        }

        val sticker = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(sticker)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawRoundRect(android.graphics.RectF(12f, 12f, 500f, 500f), 76f, 76f, paint)
            paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
            val scale = maxOf(512f / raw.width, 512f / raw.height)
            val dw = raw.width * scale
            val dh = raw.height * scale
            canvas.drawBitmap(raw, null, android.graphics.RectF((512f - dw) / 2f, (512f - dh) / 2f, (512f + dw) / 2f, (512f + dh) / 2f), paint)

            val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            onProgress(0.75f, "Saving sticker…")
            outFile.outputStream().use { sticker.compress(fmt, 88, it) }
        } finally {
            if (!raw.isRecycled) raw.recycle()
            if (!sticker.isRecycled) sticker.recycle()
        }
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Created 512×512 Sticker: ${outFile.name}")
    }

    private fun extractOrMuxAudio(
        source: File,
        baseName: String,
        outDir: File,
        onProgress: (Float, String) -> Unit
    ): ConversionResult {
        val outFile = fileRepository.uniqueTargetFile(outDir, "$baseName.m4a")
        onProgress(0.25f, "Reading media tracks…")
        val extractor = MediaExtractor()
        extractor.setDataSource(source.absolutePath)
        var audioTrackIdx = -1
        var audioFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrackIdx = i
                audioFormat = fmt
                break
            }
        }
        require(audioTrackIdx >= 0 && audioFormat != null) { "No audio track found in ${source.name}" }
        extractor.selectTrack(audioTrackIdx)

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val muxerTrack = muxer.addTrack(audioFormat)
        muxer.start()

        val bufferSize = 256 * 1024
        val buffer = ByteBuffer.allocate(bufferSize)
        val info = MediaCodec.BufferInfo()
        onProgress(0.6f, "Muxing audio stream…")
        while (true) {
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = extractor.sampleTime
            info.flags = extractorSampleFlagsToBufferFlags(extractor.sampleFlags)
            muxer.writeSampleData(muxerTrack, buffer, info)
            extractor.advance()
        }
        muxer.stop()
        muxer.release()
        extractor.release()
        onProgress(1f, "Done")
        return ConversionResult(listOf(outFile), "Extracted audio track to ${outFile.name}")
    }

    // --- Archive Helpers ---
    private fun zipFiles(entries: List<Pair<File, String>>, outZip: File) {
        val buf = ByteArray(ARCHIVE_BUFFER_SIZE)
        ZipOutputStream(BufferedOutputStream(outZip.outputStream(), ARCHIVE_BUFFER_SIZE)).use { zos ->
            val usedNames = HashSet<String>(entries.size * 2)
            for ((file, rawName) in entries) {
                if (!file.exists() || !file.canRead()) continue
                val cleanRaw = rawName.replace('\\', '/').trimStart('/').ifBlank { file.name }
                var entryName = cleanRaw
                var c = 1
                while (!usedNames.add(entryName)) {
                    val base = cleanRaw.substringBeforeLast('.', cleanRaw)
                    val ext = cleanRaw.substringAfterLast('.', "")
                    entryName = if (ext.isNotEmpty() && cleanRaw.contains('.')) "${base}_$c.$ext" else "${base}_$c"
                    c++
                }
                zos.putNextEntry(ZipEntry(entryName))
                BufferedInputStream(file.inputStream(), ARCHIVE_BUFFER_SIZE).use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        zos.write(buf, 0, n)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    private data class ExtractOutcome(
        val files: List<File>,
        val skippedCount: Int = 0,
        val firstSkipReason: String? = null
    )

    private fun extractArchiveDetailed(
        archiveFile: File,
        ext: String,
        destDir: File,
        onProgress: (Float, String) -> Unit
    ): ExtractOutcome {
        val lowerExt = ext.lowercase()
        val magic = peekMagicBytes(archiveFile, 8)
        val hasGzipMagic = magic.size >= 2 && magic[0] == 0x1F.toByte() && magic[1] == 0x8B.toByte()
        val hasZipMagic = magic.size >= 4 && magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte()
        val hasRarMagic = magic.size >= 4 && magic[0] == 0x52.toByte() && magic[1] == 0x61.toByte() &&
            magic[2] == 0x72.toByte() && magic[3] == 0x21.toByte()
        val has7zMagic = magic.size >= 6 && magic[0] == 0x37.toByte() && magic[1] == 0x7A.toByte() &&
            magic[2] == 0xBC.toByte() && magic[3] == 0xAF.toByte() &&
            magic[4] == 0x27.toByte() && magic[5] == 0x1C.toByte()

        if (hasRarMagic || (!hasZipMagic && !hasGzipMagic && lowerExt == "rar")) {
            throw IllegalStateException("RAR archives require a dedicated RAR extractor. Please convert or re-pack as ZIP/GZ.")
        }
        if (has7zMagic || (!hasZipMagic && !hasGzipMagic && lowerExt == "7z")) {
            throw IllegalStateException("7z archives are not supported directly yet. Please re-pack as ZIP/GZ.")
        }

        return when {
            hasGzipMagic || (!hasZipMagic && lowerExt in setOf("gz", "gzip", "tgz")) ->
                ExtractOutcome(extractGzipArchive(archiveFile, destDir, onProgress))
            else -> unzipArchiveDetailed(archiveFile, destDir, onProgress)
        }
    }

    private fun extractGzipArchive(
        gzFile: File,
        destDir: File,
        onProgress: (Float, String) -> Unit
    ): List<File> {
        val outFiles = mutableListOf<File>()
        val canonicalRoot = destDir.canonicalPath
        val lowerName = gzFile.name.lowercase()
        val looksLikeTar = lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz")

        GZIPInputStream(gzFile.inputStream().buffered()).use { gzis ->
            if (looksLikeTar) {
                extractTarStream(gzis, destDir, canonicalRoot, outFiles, onProgress)
            } else {
                // Peek first 512 bytes to detect whether inner stream is POSIX tar even if named .gz
                val header = ByteArray(512)
                var read = 0
                while (read < 512) {
                    val n = gzis.read(header, read, 512 - read)
                    if (n <= 0) break
                    read += n
                }
                if (read == 512 && isTarHeader(header)) {
                    val combined = java.io.SequenceInputStream(ByteArrayInputStream(header), gzis)
                    extractTarStream(combined, destDir, canonicalRoot, outFiles, onProgress)
                } else {
                    val innerName = gzFile.name.removeSuffix(".gz").removeSuffix(".gzip")
                        .takeIf { it.isNotBlank() && it != gzFile.name }
                        ?: "${gzFile.name.substringBeforeLast('.')}_decompressed"
                    val outTarget = File(destDir, File(innerName).name)
                    outTarget.outputStream().use { out ->
                        if (read > 0) out.write(header, 0, read)
                        gzis.copyTo(out)
                    }
                    outFiles.add(outTarget)
                }
            }
        }
        onProgress(1f, "Done")
        return outFiles
    }

    private fun extractTarStream(
        stream: InputStream,
        destDir: File,
        canonicalRoot: String,
        outFiles: MutableList<File>,
        onProgress: (Float, String) -> Unit
    ) {
        val canonicalRoot = destDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
        val header = ByteArray(512)
        val buf = ByteArray(ARCHIVE_BUFFER_SIZE)
        while (readFully(stream, header, 512) == 512) {
            if (header.all { it == 0.toByte() }) break
            val name = parseTarString(header, 0, 100)
            val prefix = parseTarString(header, 345, 155)
            val rawFullName = if (prefix.isNotBlank()) "$prefix/$name" else name
            val fullName = normalizeArchiveEntryPath(rawFullName)
            val size = parseTarOctal(header, 124, 12)
            val typeFlag = header[156].toInt().toChar()

            if (fullName.isNotBlank()) {
                val target = File(destDir, fullName)
                val targetCanonical = target.canonicalPath
                require(targetCanonical == destDir.canonicalPath || targetCanonical.startsWith(canonicalRoot)) {
                    "Blocked unsafe archive path: $rawFullName"
                }
                if (typeFlag == '5' || rawFullName.endsWith("/")) {
                    target.mkdirs()
                } else if (typeFlag == '0' || typeFlag == '\u0000') {
                    target.parentFile?.mkdirs()
                    var remaining = size
                    BufferedOutputStream(target.outputStream(), ARCHIVE_BUFFER_SIZE).use { out ->
                        while (remaining > 0) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val n = stream.read(buf, 0, toRead)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            remaining -= n
                        }
                    }
                    outFiles.add(target)
                    onProgress(0.55f, "Extracted ${target.name}")
                } else {
                    skipFully(stream, size)
                }
            } else {
                skipFully(stream, size)
            }
            val pad = ((512 - (size % 512)) % 512)
            if (pad > 0) skipFully(stream, pad)
        }
    }

    private fun unzipArchiveDetailed(
        zipFile: File,
        destDir: File,
        onProgress: (Float, String) -> Unit
    ): ExtractOutcome {
        check(destDir.exists() || destDir.mkdirs()) {
            "Unable to create extraction folder: ${destDir.name}"
        }
        val canonicalBase = destDir.canonicalPath
        val canonicalRootWithSep = canonicalBase.trimEnd(File.separatorChar) + File.separator
        val buf = ByteArray(ARCHIVE_BUFFER_SIZE)

        // Primary path: ZipFile reads Central Directory (best for ZIP64, GitHub artifacts, large APKs)
        val primary = runCatching {
            extractWithZipFile(zipFile, destDir, canonicalBase, canonicalRootWithSep, buf, Charsets.UTF_8, onProgress)
        }
        if (primary.isSuccess) {
            val out = primary.getOrThrow()
            if (out.files.isNotEmpty() || out.skippedCount == 0) {
                onProgress(1f, "Done")
                return out
            }
        }

        // Fallback 1: ZipFile with ISO-8859-1 charset (fixes legacy Windows/non-UTF-8 entry names)
        val firstErr = primary.exceptionOrNull()
        val latin = runCatching {
            extractWithZipFile(zipFile, destDir, canonicalBase, canonicalRootWithSep, buf, Charsets.ISO_8859_1, onProgress)
        }
        if (latin.isSuccess) {
            val out = latin.getOrThrow()
            if (out.files.isNotEmpty() || out.skippedCount == 0) {
                onProgress(1f, "Done")
                return out
            }
        }

        // Fallback 2: Streaming ZipInputStream (handles streamed/partial archives missing END header)
        val streamUtf8 = runCatching {
            extractWithZipInputStream(zipFile, destDir, canonicalBase, canonicalRootWithSep, buf, Charsets.UTF_8, onProgress)
        }
        if (streamUtf8.isSuccess) {
            val out = streamUtf8.getOrThrow()
            if (out.files.isNotEmpty()) {
                onProgress(1f, "Done")
                return out
            }
        }

        val streamLatin = runCatching {
            extractWithZipInputStream(zipFile, destDir, canonicalBase, canonicalRootWithSep, buf, Charsets.ISO_8859_1, onProgress)
        }
        if (streamLatin.isSuccess) {
            val out = streamLatin.getOrThrow()
            if (out.files.isNotEmpty()) {
                onProgress(1f, "Done")
                return out
            }
        }

        val reason = primary.getOrNull()?.firstSkipReason
            ?: streamLatin.exceptionOrNull()?.message
            ?: streamUtf8.exceptionOrNull()?.message
            ?: latin.exceptionOrNull()?.message
            ?: firstErr?.message
            ?: "Corrupted, encrypted, or unsupported archive"
        throw IllegalStateException("Could not unzip ${zipFile.name}: $reason")
    }

    private fun detectCommonTopWrapperFolder(rawPaths: List<String>, archiveFolderName: String): String? {
        val cleaned = rawPaths
            .map { normalizeArchiveEntryPath(it) }
            .filter { it.isNotBlank() && !it.startsWith("__MACOSX/") }
        if (cleaned.size < 2) return null
        val firstSegments = cleaned.mapNotNull { p ->
            val slash = p.indexOf('/')
            if (slash > 0) p.substring(0, slash) else null
        }.toSet()
        if (firstSegments.size != 1) return null
        val onlyRoot = firstSegments.first()
        val allInside = cleaned.all { it == onlyRoot || it.startsWith("$onlyRoot/") }
        if (!allInside) return null
        // Flatten redundant wrapper when it matches the destination folder name (like Phoenix)
        return if (onlyRoot.equals(archiveFolderName, ignoreCase = true)) "$onlyRoot/" else null
    }

    private fun extractWithZipFile(
        zipFile: File,
        destDir: File,
        canonicalBase: String,
        canonicalRootWithSep: String,
        buf: ByteArray,
        charset: Charset,
        onProgress: (Float, String) -> Unit
    ): ExtractOutcome {
        val outFiles = mutableListOf<File>()
        var skipped = 0
        var firstSkipReason: String? = null
        val zip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ZipFile(zipFile, charset) else ZipFile(zipFile)
        zip.use { zf ->
            val entries = zf.entries().toList()
            val stripPrefix = detectCommonTopWrapperFolder(entries.map { it.name }, destDir.name)
            val total = entries.size.coerceAtLeast(1)
            entries.forEachIndexed { idx, entry ->
                try {
                    val normalizedRaw = normalizeArchiveEntryPath(entry.name)
                    if (normalizedRaw.isBlank() || normalizedRaw.startsWith("__MACOSX/")) return@forEachIndexed
                    val stripped = if (stripPrefix != null && normalizedRaw.startsWith(stripPrefix)) {
                        normalizedRaw.removePrefix(stripPrefix)
                    } else {
                        normalizedRaw
                    }
                    val safeRelative = sanitizeRelativeEntryPath(stripped)
                    if (safeRelative.isBlank()) return@forEachIndexed
                    val target = File(destDir, safeRelative)
                    val targetCanonical = target.canonicalPath
                    require(targetCanonical == canonicalBase || targetCanonical.startsWith(canonicalRootWithSep)) {
                        "Unsafe path skipped"
                    }
                    if (entry.isDirectory || entry.name.endsWith("/") || entry.name.endsWith("\\")) {
                        if (target.exists() && target.isFile) {
                            skipped++
                            if (firstSkipReason == null) firstSkipReason = "name conflict for folder ${target.name}"
                        } else {
                            target.mkdirs()
                        }
                    } else {
                        target.parentFile?.let { p ->
                            if (p.exists() && p.isFile) {
                                p.delete()
                            }
                            if (!p.exists()) p.mkdirs()
                        }
                        if (target.exists() && target.isDirectory) {
                            skipped++
                            if (firstSkipReason == null) firstSkipReason = "name conflict for ${target.name}"
                            return@forEachIndexed
                        }
                        BufferedInputStream(zf.getInputStream(entry), ARCHIVE_BUFFER_SIZE).use { input ->
                            BufferedOutputStream(target.outputStream(), ARCHIVE_BUFFER_SIZE).use { out ->
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                }
                            }
                        }
                        if (entry.time > 0L) {
                            runCatching { target.setLastModified(entry.time) }
                        }
                        outFiles.add(target)
                        val p = 0.08f + (idx + 1).toFloat() / total.toFloat() * 0.90f
                        onProgress(p, "Extracted ${target.name}")
                    }
                } catch (t: Throwable) {
                    skipped++
                    if (firstSkipReason == null) {
                        val msg = t.message.orEmpty()
                        firstSkipReason = when {
                            msg.contains("encrypted", ignoreCase = true) ||
                                msg.contains("password", ignoreCase = true) -> "password-protected archive"
                            msg.contains("unknown compression", ignoreCase = true) ||
                                msg.contains("invalid entry", ignoreCase = true) -> "unsupported compression"
                            else -> msg.ifBlank { "corrupted entry" }
                        }
                    }
                }
            }
        }
        return ExtractOutcome(outFiles, skipped, firstSkipReason)
    }

    private fun extractWithZipInputStream(
        zipFile: File,
        destDir: File,
        canonicalBase: String,
        canonicalRootWithSep: String,
        buf: ByteArray,
        charset: Charset,
        onProgress: (Float, String) -> Unit
    ): ExtractOutcome {
        val outFiles = mutableListOf<File>()
        var skipped = 0
        var firstSkipReason: String? = null
        val totalFileBytes = zipFile.length().coerceAtLeast(1L)
        var approxProcessed = 0L
        val bis = BufferedInputStream(zipFile.inputStream(), ARCHIVE_BUFFER_SIZE)
        val zis = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ZipInputStream(bis, charset) else ZipInputStream(bis)
        zis.use { stream ->
            while (true) {
                val entry = runCatching { stream.nextEntry }.getOrNull() ?: break
                try {
                    val normalizedRaw = normalizeArchiveEntryPath(entry.name)
                    if (normalizedRaw.isNotBlank() && !normalizedRaw.startsWith("__MACOSX/")) {
                        val safeRelative = sanitizeRelativeEntryPath(normalizedRaw)
                        if (safeRelative.isNotBlank()) {
                            val target = File(destDir, safeRelative)
                            val targetCanonical = target.canonicalPath
                            require(targetCanonical == canonicalBase || targetCanonical.startsWith(canonicalRootWithSep)) {
                                "Unsafe path skipped"
                            }
                            if (entry.isDirectory || entry.name.endsWith("/") || entry.name.endsWith("\\")) {
                                if (!target.exists() || target.isDirectory) target.mkdirs()
                            } else {
                                target.parentFile?.let { p -> if (!p.exists()) p.mkdirs() }
                                if (!(target.exists() && target.isDirectory)) {
                                    BufferedOutputStream(target.outputStream(), ARCHIVE_BUFFER_SIZE).use { out ->
                                        while (true) {
                                            val n = stream.read(buf)
                                            if (n <= 0) break
                                            out.write(buf, 0, n)
                                            approxProcessed += n
                                        }
                                    }
                                    if (entry.time > 0L) {
                                        runCatching { target.setLastModified(entry.time) }
                                    }
                                    outFiles.add(target)
                                    val p = (0.12f + (approxProcessed.toFloat() / (totalFileBytes.toFloat() * 2f)).coerceAtMost(0.84f))
                                    onProgress(p, "Extracted ${target.name}")
                                }
                            }
                        }
                    }
                } catch (t: Throwable) {
                    skipped++
                    if (firstSkipReason == null) {
                        firstSkipReason = t.message?.ifBlank { "corrupted entry" } ?: "corrupted entry"
                    }
                } finally {
                    runCatching { stream.closeEntry() }
                }
            }
        }
        if (outFiles.isEmpty() && skipped == 0) {
            throw IllegalStateException("No readable files found in archive")
        }
        return ExtractOutcome(outFiles, skipped, firstSkipReason)
    }

    private fun listZipEntries(archiveFile: File): String {
        val entries = inspectArchiveEntries(archiveFile)
        val sb = StringBuilder("Archive contents (${archiveFile.name}):\n\n")
        for (e in entries) {
            val tag = if (e.isDirectory) "[DIR]" else "${e.sizeBytes.coerceAtLeast(0)} bytes"
            sb.append("• ${e.name} ($tag)\n")
        }
        return sb.toString()
    }

    companion object {
        private const val ARCHIVE_BUFFER_SIZE = 64 * 1024

        private fun sanitizeArchiveFolderName(raw: String): String {
            return raw
                .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
                .trim()
                .trimEnd('.')
                .ifBlank { "Extracted_${System.currentTimeMillis() / 1000}" }
                .take(120)
        }

        private fun normalizeArchiveEntryPath(raw: String): String {
            val slashed = raw.replace('\\', '/').trimStart('/').replace(Regex("/+"), "/")
            if (slashed.isBlank() || slashed == "." || slashed == "./") return ""
            return slashed
        }

        private fun sanitizeRelativeEntryPath(raw: String): String {
            val segments = normalizeArchiveEntryPath(raw)
                .trimEnd('/')
                .split('/')
                .filter { it.isNotBlank() && it != "." && it != ".." }
                .map { seg ->
                    seg.replace(Regex("[:*?\"<>|\\x00-\\x1F]"), "_")
                        .trim()
                        .trimEnd('.')
                        .ifBlank { "_" }
                        .take(120)
                }
            return segments.joinToString("/")
        }

        private fun peekMagicBytes(file: File, count: Int): ByteArray {
            if (!file.exists() || file.length() <= 0L) return ByteArray(0)
            return runCatching {
                val buf = ByteArray(count)
                val read = file.inputStream().use { it.read(buf) }
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }.getOrDefault(ByteArray(0))
        }

        fun inspectArchiveEntries(archiveFile: File): List<ArchiveEntryInfo> {
            val ext = archiveFile.extension.lowercase()
            val magic = peekMagicBytes(archiveFile, 4)
            val hasGzipMagic = magic.size >= 2 && magic[0] == 0x1F.toByte() && magic[1] == 0x8B.toByte()
            val hasZipMagic = magic.size >= 4 && magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte()
            return when {
                hasGzipMagic || (!hasZipMagic && ext in setOf("gz", "gzip", "tgz")) ->
                    inspectGzipEntries(archiveFile)
                else -> inspectZipEntries(archiveFile)
            }
        }

        private fun inspectZipEntries(zipFile: File): List<ArchiveEntryInfo> {
            // Fast Central Directory inspection (instant even on huge APK zips!)
            val cdResult = runCatching {
                val list = mutableListOf<ArchiveEntryInfo>()
                val zf = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ZipFile(zipFile, Charsets.UTF_8) else ZipFile(zipFile)
                zf.use { zip ->
                    val en = zip.entries()
                    while (en.hasMoreElements()) {
                        val e = en.nextElement()
                        list.add(ArchiveEntryInfo(e.name, e.size.coerceAtLeast(0L), e.isDirectory))
                    }
                }
                list
            }
            if (cdResult.isSuccess) return cdResult.getOrThrow()

            // Fallback: buffered ZipInputStream (with ISO-8859-1 retry for non-UTF-8 archives)
            val utf8Stream = runCatching {
                val list = mutableListOf<ArchiveEntryInfo>()
                val bis = BufferedInputStream(zipFile.inputStream(), ARCHIVE_BUFFER_SIZE)
                val zis = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ZipInputStream(bis, Charsets.UTF_8) else ZipInputStream(bis)
                zis.use { stream ->
                    var entry = stream.nextEntry
                    while (entry != null) {
                        list.add(ArchiveEntryInfo(entry.name, entry.size.coerceAtLeast(0L), entry.isDirectory))
                        stream.closeEntry()
                        entry = stream.nextEntry
                    }
                }
                list
            }
            if (utf8Stream.isSuccess) return utf8Stream.getOrThrow()

            val latinStream = runCatching {
                val list = mutableListOf<ArchiveEntryInfo>()
                val bis = BufferedInputStream(zipFile.inputStream(), ARCHIVE_BUFFER_SIZE)
                val zis = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ZipInputStream(bis, Charsets.ISO_8859_1) else ZipInputStream(bis)
                zis.use { stream ->
                    var entry = stream.nextEntry
                    while (entry != null) {
                        list.add(ArchiveEntryInfo(entry.name, entry.size.coerceAtLeast(0L), entry.isDirectory))
                        stream.closeEntry()
                        entry = stream.nextEntry
                    }
                }
                list
            }
            return latinStream.getOrThrow()
        }

        private fun inspectGzipEntries(gzFile: File): List<ArchiveEntryInfo> {
            val list = mutableListOf<ArchiveEntryInfo>()
            val lower = gzFile.name.lowercase()
            GZIPInputStream(gzFile.inputStream().buffered()).use { gzis ->
                val header = ByteArray(512)
                var read = 0
                while (read < 512) {
                    val n = gzis.read(header, read, 512 - read)
                    if (n <= 0) break
                    read += n
                }
                val isTar = lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || (read == 512 && isTarHeader(header))
                if (isTar && read == 512) {
                    var cur = header
                    val stream = gzis
                    var first = true
                    while (true) {
                        if (!first) {
                            if (readFully(stream, cur, 512) < 512) break
                        } else {
                            first = false
                        }
                        if (cur.all { it == 0.toByte() }) break
                        val name = parseTarString(cur, 0, 100)
                        val prefix = parseTarString(cur, 345, 155)
                        val fullName = if (prefix.isNotBlank()) "$prefix/$name" else name
                        val size = parseTarOctal(cur, 124, 12)
                        val typeFlag = cur[156].toInt().toChar()
                        if (fullName.isNotBlank()) {
                            list.add(ArchiveEntryInfo(fullName, size, typeFlag == '5' || fullName.endsWith("/")))
                        }
                        val skipTotal = size + ((512 - (size % 512)) % 512)
                        skipFully(stream, skipTotal)
                        cur = ByteArray(512)
                    }
                } else {
                    var totalSize = read.toLong()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = gzis.read(buf)
                        if (n <= 0) break
                        totalSize += n
                    }
                    val innerName = gzFile.name.removeSuffix(".gz").removeSuffix(".gzip")
                        .takeIf { it.isNotBlank() && it != gzFile.name } ?: "compressed_payload"
                    list.add(ArchiveEntryInfo(innerName, totalSize, isDirectory = false))
                }
            }
            return list
        }

        private fun isTarHeader(header: ByteArray): Boolean {
            if (header.size < 263) return false
            val magic = parseTarString(header, 257, 6)
            return magic.startsWith("ustar")
        }

        private fun parseTarString(buf: ByteArray, offset: Int, length: Int): String {
            val end = minOf(buf.size, offset + length)
            var zero = end
            for (i in offset until end) {
                if (buf[i] == 0.toByte()) {
                    zero = i
                    break
                }
            }
            return String(buf, offset, zero - offset, Charsets.UTF_8).trim()
        }

        private fun parseTarOctal(buf: ByteArray, offset: Int, length: Int): Long {
            val raw = parseTarString(buf, offset, length).trim()
            if (raw.isBlank()) return 0L
            return raw.toLongOrNull(8) ?: 0L
        }

        private fun readFully(stream: InputStream, buf: ByteArray, len: Int): Int {
            var total = 0
            while (total < len) {
                val n = stream.read(buf, total, len - total)
                if (n <= 0) break
                total += n
            }
            return total
        }

        private fun skipFully(stream: InputStream, bytes: Long) {
            var rem = bytes
            val sink = ByteArray(4096)
            while (rem > 0) {
                val n = stream.read(sink, 0, minOf(sink.size.toLong(), rem).toInt())
                if (n <= 0) break
                rem -= n
            }
        }
    }

    // --- Document / Markup Helpers ---
    private fun plainTextToBlocks(text: String, title: String, isCode: Boolean = false): List<DocxBlock> {
        val blocks = mutableListOf<DocxBlock>(DocxBlock.Heading(1, title))
        text.split(Regex("\\r?\\n")).forEach { line ->
            if (line.isNotBlank()) {
                blocks.add(DocxBlock.Paragraph(listOf(DocxRun(line, isCode = isCode))))
            }
        }
        return blocks
    }

    private fun markdownToBlocks(md: String): List<DocxBlock> {
        val blocks = mutableListOf<DocxBlock>()
        md.lines().forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.startsWith("### ") -> blocks.add(DocxBlock.Heading(3, line.removePrefix("### ").trim()))
                line.startsWith("## ") -> blocks.add(DocxBlock.Heading(2, line.removePrefix("## ").trim()))
                line.startsWith("# ") -> blocks.add(DocxBlock.Heading(1, line.removePrefix("# ").trim()))
                line.startsWith("- ") || line.startsWith("* ") -> {
                    blocks.add(DocxBlock.Paragraph(parseInlineMdRuns(line.drop(2).trim()), isBullet = true))
                }
                line.isNotBlank() -> {
                    blocks.add(DocxBlock.Paragraph(parseInlineMdRuns(line)))
                }
            }
        }
        return blocks
    }

    private fun parseInlineMdRuns(line: String): List<DocxRun> {
        val runs = mutableListOf<DocxRun>()
        val tokenRegex = Regex("(\\*\\*[^*]+\\*\\*|`[^`]+`|\\*[^*]+\\*)")
        var lastIdx = 0
        for (m in tokenRegex.findAll(line)) {
            if (m.range.first > lastIdx) {
                runs.add(DocxRun(line.substring(lastIdx, m.range.first)))
            }
            val token = m.value
            when {
                token.startsWith("**") -> runs.add(DocxRun(token.removeSurrounding("**"), bold = true))
                token.startsWith("`") -> runs.add(DocxRun(token.removeSurrounding("`"), isCode = true))
                token.startsWith("*") -> runs.add(DocxRun(token.removeSurrounding("*"), italic = true))
            }
            lastIdx = m.range.last + 1
        }
        if (lastIdx < line.length) {
            runs.add(DocxRun(line.substring(lastIdx)))
        }
        return if (runs.isEmpty()) listOf(DocxRun(line)) else runs
    }

    private fun htmlToBlocks(html: String, title: String): List<DocxBlock> {
        val text = stripHtmlTags(html)
        return plainTextToBlocks(text, title)
    }

    private fun stripHtmlTags(html: String): String {
        return html
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("<(br|p|div|h[1-6]|li|tr)[^>]*>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&nbsp;", " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun htmlToMarkdown(html: String): String {
        return html
            .replace(Regex("<h1[^>]*>(.*?)</h1>", RegexOption.IGNORE_CASE), "\n# $1\n")
            .replace(Regex("<h2[^>]*>(.*?)</h2>", RegexOption.IGNORE_CASE), "\n## $1\n")
            .replace(Regex("<h3[^>]*>(.*?)</h3>", RegexOption.IGNORE_CASE), "\n### $1\n")
            .replace(Regex("<strong[^>]*>(.*?)</strong>", RegexOption.IGNORE_CASE), "**$1**")
            .replace(Regex("<b[^>]*>(.*?)</b>", RegexOption.IGNORE_CASE), "**$1**")
            .replace(Regex("<em[^>]*>(.*?)</em>", RegexOption.IGNORE_CASE), "*$1*")
            .replace(Regex("<li[^>]*>(.*?)</li>", RegexOption.IGNORE_CASE), "\n- $1")
            .let { stripHtmlTags(it) }
    }

    private fun stripRtf(rtf: String): String {
        return rtf
            .replace(Regex("\\\\par[d]?\\b"), "\n")
            .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
            .replace("{", "")
            .replace("}", "")
            .trim()
    }

    private fun blocksToPlainText(blocks: List<DocxBlock>): String {
        val sb = StringBuilder()
        for (b in blocks) {
            when (b) {
                is DocxBlock.Heading -> sb.append(b.text).append("\n\n")
                is DocxBlock.Paragraph -> {
                    if (b.isBullet) sb.append("• ")
                    sb.append(b.runs.joinToString("") { it.text }).append("\n")
                }
                is DocxBlock.Table -> {
                    b.rows.forEach { sb.append(it.joinToString(" | ")).append("\n") }
                    sb.append("\n")
                }
                is DocxBlock.EmbeddedImage -> sb.append("[Embedded Image]\n")
                DocxBlock.PageBreak -> sb.append("\n--- Page Break ---\n\n")
            }
        }
        return sb.toString().trim()
    }

    private fun blocksToMarkdown(blocks: List<DocxBlock>): String {
        val sb = StringBuilder()
        for (b in blocks) {
            when (b) {
                is DocxBlock.Heading -> sb.append("#".repeat(b.level)).append(" ").append(b.text).append("\n\n")
                is DocxBlock.Paragraph -> {
                    if (b.isBullet) sb.append("- ")
                    b.runs.forEach { r ->
                        when {
                            r.bold -> sb.append("**${r.text}**")
                            r.italic -> sb.append("*${r.text}*")
                            r.isCode -> sb.append("`${r.text}`")
                            else -> sb.append(r.text)
                        }
                    }
                    sb.append("\n\n")
                }
                is DocxBlock.Table -> {
                    b.rows.forEachIndexed { idx, row ->
                        sb.append("| ").append(row.joinToString(" | ")).append(" |\n")
                        if (idx == 0) {
                            sb.append("| ").append(row.joinToString(" | ") { "---" }).append(" |\n")
                        }
                    }
                    sb.append("\n")
                }
                is DocxBlock.EmbeddedImage -> sb.append("![Embedded Image]()\n\n")
                DocxBlock.PageBreak -> sb.append("\n---\n\n")
            }
        }
        return sb.toString().trim()
    }

    private fun blocksToHtml(blocks: List<DocxBlock>, title: String): String {
        val body = StringBuilder()
        for (b in blocks) {
            when (b) {
                is DocxBlock.Heading -> body.append("<h${b.level}>${OoxmlBuilders.escapeXml(b.text)}</h${b.level}>\n")
                is DocxBlock.Paragraph -> {
                    val tag = if (b.isBullet) "li" else "p"
                    body.append("<$tag>")
                    b.runs.forEach { r ->
                        var content = OoxmlBuilders.escapeXml(r.text)
                        if (r.bold) content = "<strong>$content</strong>"
                        if (r.italic) content = "<em>$content</em>"
                        if (r.isCode) content = "<code>$content</code>"
                        body.append(content)
                    }
                    body.append("</$tag>\n")
                }
                is DocxBlock.Table -> {
                    body.append("<table>\n")
                    b.rows.forEachIndexed { idx, row ->
                        body.append("<tr>")
                        val cellTag = if (idx == 0) "th" else "td"
                        row.forEach { c -> body.append("<$cellTag>${OoxmlBuilders.escapeXml(c)}</$cellTag>") }
                        body.append("</tr>\n")
                    }
                    body.append("</table>\n")
                }
                is DocxBlock.EmbeddedImage -> body.append("<p><em>[Embedded image]</em></p>\n")
                DocxBlock.PageBreak -> body.append("<hr/>\n")
            }
        }
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0"/>
<title>${OoxmlBuilders.escapeXml(title)}</title>
<style>
  body { font-family: system-ui, sans-serif; max-width: 820px; margin: 32px auto; padding: 0 20px; color: #1d192b; line-height: 1.6; }
  h1, h2 { color: #5b34b8; }
  table { border-collapse: collapse; width: 100%; margin: 16px 0; }
  th, td { border: 1px solid #d6ccf0; padding: 8px 12px; text-align: left; }
  th { background: #ede7ff; }
  code { background: #f3eefd; padding: 2px 6px; border-radius: 4px; }
</style>
</head>
<body>
$body
</body>
</html>"""
    }

    // --- Structured Data Helpers ---
    private fun parseCsvRows(csv: String, delimiter: Char = ','): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        for (line in csv.lines()) {
            if (line.isBlank()) continue
            val row = mutableListOf<String>()
            val current = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                when {
                    ch == '"' -> {
                        if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                            current.append('"')
                            i++
                        } else {
                            inQuotes = !inQuotes
                        }
                    }
                    ch == delimiter && !inQuotes -> {
                        row.add(current.toString().trim())
                        current.clear()
                    }
                    else -> current.append(ch)
                }
                i++
            }
            row.add(current.toString().trim())
            rows.add(row)
        }
        return rows
    }

    private fun rowsToCsv(rows: List<List<String>>): String {
        return rows.joinToString("\n") { row ->
            row.joinToString(",") { cell ->
                if (cell.contains(',') || cell.contains('"') || cell.contains('\n')) {
                    "\"${cell.replace("\"", "\"\"")}\""
                } else cell
            }
        }
    }

    private fun rowsToJson(rows: List<List<String>>): String {
        if (rows.isEmpty()) return "[]"
        val headers = rows.first()
        val array = JSONArray()
        for (r in 1 until rows.size) {
            val obj = JSONObject()
            headers.forEachIndexed { idx, h ->
                obj.put(h.ifBlank { "col_$idx" }, rows[r].getOrElse(idx) { "" })
            }
            array.put(obj)
        }
        if (rows.size == 1) {
            headers.forEach { array.put(it) }
        }
        return array.toString(2)
    }

    private fun jsonToRows(jsonStr: String): List<List<String>> {
        val trimmed = jsonStr.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            if (arr.length() == 0) return emptyList()
            val firstObj = arr.optJSONObject(0) ?: return listOf(listOf("value")) + (0 until arr.length()).map { listOf(arr.optString(it)) }
            val headers = firstObj.keys().asSequence().toList()
            val rows = mutableListOf(headers)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                rows.add(headers.map { obj.optString(it, "") })
            }
            return rows
        } else {
            val obj = JSONObject(trimmed)
            val rows = mutableListOf(listOf("Key", "Value"))
            obj.keys().forEach { k -> rows.add(listOf(k, obj.optString(k, ""))) }
            return rows
        }
    }

    private fun prettyJson(raw: String): String {
        return runCatching {
            val t = raw.trim()
            if (t.startsWith("[")) JSONArray(t).toString(2) else JSONObject(t).toString(2)
        }.getOrDefault(raw)
    }

    private fun rowsToXml(rows: List<List<String>>): String {
        val headers = rows.firstOrNull() ?: emptyList()
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<records>\n")
        for (i in 1 until rows.size) {
            sb.append("  <record>\n")
            rows[i].forEachIndexed { cIdx, v ->
                val tag = headers.getOrElse(cIdx) { "field_$cIdx" }
                    .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    .ifBlank { "field_$cIdx" }
                sb.append("    <$tag>${OoxmlBuilders.escapeXml(v)}</$tag>\n")
            }
            sb.append("  </record>\n")
        }
        sb.append("</records>")
        return sb.toString()
    }

    private fun jsonToXml(raw: String): String {
        val t = raw.trim()
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<root>\n")
        if (t.startsWith("[")) {
            val arr = JSONArray(t)
            for (i in 0 until arr.length()) {
                sb.append("  <item>\n")
                val obj = arr.optJSONObject(i)
                if (obj != null) {
                    obj.keys().forEach { k ->
                        val tag = k.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "key" }
                        sb.append("    <$tag>${OoxmlBuilders.escapeXml(obj.optString(k))}</$tag>\n")
                    }
                } else {
                    sb.append("    ${OoxmlBuilders.escapeXml(arr.optString(i))}\n")
                }
                sb.append("  </item>\n")
            }
        } else {
            val obj = JSONObject(t)
            obj.keys().forEach { k ->
                val tag = k.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "key" }
                sb.append("  <$tag>${OoxmlBuilders.escapeXml(obj.optString(k))}</$tag>\n")
            }
        }
        sb.append("</root>")
        return sb.toString()
    }

    private fun xmlToJson(xmlStr: String): String {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(xmlStr.toByteArray(Charsets.UTF_8)))
        val root = doc.documentElement
        val items = JSONArray()
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            val obj = JSONObject()
            val fields = el.childNodes
            var hasNested = false
            for (j in 0 until fields.length) {
                val f = fields.item(j)
                if (f.nodeType == Node.ELEMENT_NODE) {
                    hasNested = true
                    obj.put((f as Element).tagName, f.textContent?.trim() ?: "")
                }
            }
            if (hasNested) {
                items.put(obj)
            } else {
                items.put(JSONObject().put(el.tagName, el.textContent?.trim() ?: ""))
            }
        }
        return items.toString(2)
    }

    private fun rasterizeSimpleSvg(svgSource: String): Bitmap {
        val bmp = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6535CA")
            style = Paint.Style.FILL
            textSize = 38f
        }
        val rectRegex = Regex("<rect[^>]*width=\"(\\d+)\"[^>]*height=\"(\\d+)\"")
        val circleRegex = Regex("<circle[^>]*cx=\"(\\d+)\"[^>]*cy=\"(\\d+)\"[^>]*r=\"(\\d+)\"")
        var drew = false
        circleRegex.findAll(svgSource).forEach { m ->
            val cx = m.groupValues[1].toFloatOrNull() ?: 512f
            val cy = m.groupValues[2].toFloatOrNull() ?: 512f
            val r = m.groupValues[3].toFloatOrNull() ?: 120f
            canvas.drawCircle(cx.coerceIn(40f, 960f), cy.coerceIn(40f, 960f), r.coerceIn(20f, 440f), paint)
            drew = true
        }
        rectRegex.findAll(svgSource).forEach { m ->
            val w = m.groupValues[1].toFloatOrNull() ?: 400f
            val h = m.groupValues[2].toFloatOrNull() ?: 400f
            canvas.drawRect(80f, 80f, (80f + w).coerceAtMost(960f), (80f + h).coerceAtMost(960f), paint)
            drew = true
        }
        if (!drew) {
            canvas.drawText("SVG Vector Export", 120f, 512f, paint)
        }
        return bmp
    }
}
