package com.example

import com.example.converter.ConversionCatalog
import com.example.converter.ConversionFormat
import com.example.converter.DocumentEditorEngine
import com.example.converter.DocumentTemplates
import com.example.converter.DocxBlock
import com.example.converter.DocxRun
import com.example.converter.EditableWordBlock
import com.example.converter.OoxmlBuilders
import com.example.converter.SpreadsheetFormulaEngine
import com.example.data.FileRepository
import com.example.model.FileCategory
import com.example.util.FileUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class VioletFilesConverterTest {

    @Test
    fun `docx write and read roundtrip preserves headings paragraphs and tables`() {
        val dir = createTempDirectory("violet_test").toFile()
        val outFile = File(dir, "roundtrip_test.docx")
        val blocks = listOf(
            DocxBlock.Heading(1, "Quarterly Invoice"),
            DocxBlock.Paragraph(listOf(DocxRun("Total due: ", bold = true), DocxRun("$420.00"))),
            DocxBlock.Table(listOf(listOf("Item", "Qty"), listOf("Design", "2")))
        )

        OoxmlBuilders.writeDocx(blocks, outFile)
        assertTrue(outFile.exists() && outFile.length() > 500)

        val parsed = OoxmlBuilders.readDocx(outFile)
        assertTrue(parsed.any { it is DocxBlock.Heading && it.text == "Quarterly Invoice" })
        assertTrue(parsed.any { it is DocxBlock.Paragraph && it.runs.joinToString("") { r -> r.text }.contains("$420.00") })
        assertTrue(parsed.any { it is DocxBlock.Table && it.rows.size == 2 })
        dir.deleteRecursively()
    }

    @Test
    fun `xlsx write and read roundtrip preserves spreadsheet rows and formulas`() {
        val dir = createTempDirectory("violet_xlsx").toFile()
        val outFile = File(dir, "sheet_test.xlsx")
        val rows = listOf(
            listOf("Name", "Amount"),
            listOf("Server", "125.5"),
            listOf("Storage", "40"),
            listOf("Total", "=SUM(B2:B3)")
        )

        OoxmlBuilders.writeXlsx(rows, outFile)
        assertTrue(outFile.exists() && outFile.length() > 500)

        val parsed = OoxmlBuilders.readXlsx(outFile)
        assertEquals(4, parsed.size)
        assertEquals("Name", parsed[0][0])
        assertEquals("125.5", parsed[1][1])
        assertEquals("=SUM(B2:B3)", parsed[3][1])
        dir.deleteRecursively()
    }

    @Test
    fun `pptx write and read roundtrip preserves slides titles subtitles and bullets`() {
        val dir = createTempDirectory("violet_pptx").toFile()
        val outFile = File(dir, "deck_test.pptx")
        val slides = listOf(
            OoxmlBuilders.PptxSlide(
                title = "Launch Plan",
                subtitle = "2026 Roadmap",
                bullets = listOf("Build Writer & Sheets", "Support MP3 & MP4 playback"),
                accentHex = "6535CA"
            ),
            OoxmlBuilders.PptxSlide(
                title = "Summary",
                subtitle = "Next Steps",
                bullets = listOf("Ship beta"),
                accentHex = "00695C"
            )
        )

        OoxmlBuilders.writePptx(slides, outFile)
        assertTrue(outFile.exists() && outFile.length() > 800)

        val parsed = OoxmlBuilders.readPptx(outFile)
        assertEquals(2, parsed.size)
        assertEquals("Launch Plan", parsed[0].title)
        assertEquals("2026 Roadmap", parsed[0].subtitle)
        assertEquals(2, parsed[0].bullets.size)
        assertEquals("Summary", parsed[1].title)
        dir.deleteRecursively()
    }

    @Test
    fun `spreadsheet formula engine evaluates SUM AVERAGE arithmetic MIN MAX and COUNT`() {
        val rows = DocumentTemplates.sheetRowsForTemplate("excel_budget")
        assertEquals("0", SpreadsheetFormulaEngine.evaluateDisplay("=B2-C2", rows))
        assertEquals("60", SpreadsheetFormulaEngine.evaluateDisplay("=B3-C3", rows))
        assertEquals("2230", SpreadsheetFormulaEngine.evaluateDisplay("=SUM(B2:B5)", rows))
        assertEquals("2105", SpreadsheetFormulaEngine.evaluateDisplay("=SUM(C2:C5)", rows))
        assertEquals("125", SpreadsheetFormulaEngine.evaluateDisplay("=SUM(D2:D5)", rows))
        assertEquals("557.50", SpreadsheetFormulaEngine.evaluateDisplay("=AVERAGE(B2:B5)", rows))
        assertEquals("180", SpreadsheetFormulaEngine.evaluateDisplay("=MIN(B2:B5)", rows))
        assertEquals("1400", SpreadsheetFormulaEngine.evaluateDisplay("=MAX(B2:B5)", rows))
        assertEquals("4", SpreadsheetFormulaEngine.evaluateDisplay("=COUNT(B2:B5)", rows))
    }

    @Test
    fun `wps templates generate populated word excel and presentation structures`() {
        val resumeBlocks = DocumentTemplates.wordBlocksForTemplate("word_resume")
        assertTrue(resumeBlocks.any { it is EditableWordBlock.Heading })
        assertTrue(resumeBlocks.any { it is EditableWordBlock.Table })

        val invoiceBlocks = DocumentTemplates.wordBlocksForTemplate("word_invoice")
        assertTrue(invoiceBlocks.any { it is EditableWordBlock.Table && it.rows.size >= 3 })

        val pitchSlides = DocumentTemplates.slidesForTemplate("pptx_pitch")
        assertEquals(4, pitchSlides.size)
    }

    @Test
    fun `document editor engine saves edited word docx and spreadsheet xlsx and csv`() {
        val dir = createTempDirectory("violet_editor").toFile()
        val docxFile = File(dir, "edited_report.docx")
        val blocks = listOf(
            EditableWordBlock.Heading(1L, 1, "Edited Title"),
            EditableWordBlock.Paragraph(2L, "Updated paragraph body", bold = true),
            EditableWordBlock.Paragraph(3L, "Bullet point", isBullet = true),
            EditableWordBlock.Table(4L, listOf(listOf("Task", "Status"), listOf("Review", "Done")))
        )

        DocumentEditorEngine.saveWordDocx(blocks, docxFile)
        val reloaded = DocumentEditorEngine.fromDocxBlocks(OoxmlBuilders.readDocx(docxFile))
        assertEquals(4, reloaded.size)
        assertEquals("Edited Title", (reloaded[0] as EditableWordBlock.Heading).text)
        assertTrue((reloaded[1] as EditableWordBlock.Paragraph).bold)
        assertTrue((reloaded[2] as EditableWordBlock.Paragraph).isBullet)
        assertEquals("Done", (reloaded[3] as EditableWordBlock.Table).rows[1][1])

        val xlsxFile = File(dir, "edited_sheet.xlsx")
        val sheetRows = listOf(listOf("Product", "Price"), listOf("Pro Plan", "29.99"))
        DocumentEditorEngine.saveSpreadsheet(sheetRows, xlsxFile)
        val reloadedSheet = OoxmlBuilders.readXlsx(xlsxFile)
        assertEquals("Pro Plan", reloadedSheet[1][0])
        assertEquals("29.99", reloadedSheet[1][1])

        val csvFile = File(dir, "edited_sheet.csv")
        DocumentEditorEngine.saveSpreadsheet(listOf(listOf("City, State", "Pop"), listOf("Austin", "980000")), csvFile)
        val csvText = csvFile.readText()
        assertTrue(csvText.contains("\"City, State\",Pop"))

        dir.deleteRecursively()
    }

    @Test
    fun `conversion catalog supports pdf to docx and docx to pdf and all major formats`() {
        val pdfTargets = ConversionCatalog.availableTargetsFor("pdf").map { it.target }
        assertTrue(pdfTargets.contains(ConversionFormat.DOCX))
        assertTrue(pdfTargets.contains(ConversionFormat.TXT))
        assertTrue(pdfTargets.contains(ConversionFormat.PNG))

        val docxTargets = ConversionCatalog.availableTargetsFor("docx").map { it.target }
        assertTrue(docxTargets.contains(ConversionFormat.PDF))
        assertTrue(docxTargets.contains(ConversionFormat.MD))
        assertTrue(docxTargets.contains(ConversionFormat.HTML))

        val csvTargets = ConversionCatalog.availableTargetsFor("csv").map { it.target }
        assertTrue(csvTargets.contains(ConversionFormat.XLSX))
        assertTrue(csvTargets.contains(ConversionFormat.JSON))

        val mp4Targets = ConversionCatalog.availableTargetsFor("mp4").map { it.target }
        assertTrue(mp4Targets.contains(ConversionFormat.M4A))
        assertTrue(mp4Targets.contains(ConversionFormat.ZIP))
    }

    @Test
    fun `file utils formats sizes infers mime types and classifies extended media formats`() {
        assertEquals("1.5 KB", FileUtils.formatFileSize(1536L))
        assertEquals("application/pdf", FileUtils.inferMimeType("report.pdf"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            FileUtils.inferMimeType("contract.docx")
        )
        assertEquals("audio/wav", FileUtils.inferMimeType("voice.wav"))
        assertEquals("audio/flac", FileUtils.inferMimeType("studio.flac"))
        assertEquals("video/x-matroska", FileUtils.inferMimeType("clip.mkv"))
        assertEquals(FileCategory.AUDIO, FileUtils.classifyCategory("opus", "audio/opus", "Music"))
        assertEquals(FileCategory.VIDEOS, FileUtils.classifyCategory("webm", "video/webm", "Movies"))
        assertEquals(FileCategory.DOCUMENTS, FileUtils.classifyCategory("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "Documents"))
    }

    @Test
    fun `file repository normalizes sdcard aliases and ignores trash and virtual chroot paths`() {
        assertEquals(
            "/storage/emulated/0/Download/report.pdf",
            FileRepository.normalizeStoragePath("/sdcard/Download/report.pdf", "/storage/emulated/0")
        )
        assertEquals(
            "/storage/emulated/0",
            FileRepository.normalizeStoragePath("/sdcard", "/storage/emulated/0")
        )

        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/.\$Trash\$/old.mp4"))
        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/.trash-storage/item.jpg"))
        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/Android/data/com.foo/file.txt"))
        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/linux/proc/1/status"))
        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/linux/sys/class"))
        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/AppProjects/demo/.git/HEAD"))
        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/AppProjects/web/node_modules/pkg/index.js"))
        assertTrue(FileRepository.isIgnoredSystemPath("/storage/emulated/0/AppProjects/android/.gradle/caches/x"))
        assertFalse(FileRepository.isIgnoredSystemPath("/storage/emulated/0/Download/invoice.pdf"))
        assertFalse(FileRepository.isIgnoredSystemPath("/storage/emulated/0/ACODE/index.html"))
        assertFalse(FileRepository.isIgnoredSystemPath("/storage/emulated/0/.nomedia_notes.txt"))
    }

    @Test
    fun `audio playback presets and media format helpers cover audio vs video cleanly`() {
        val presets = com.example.media.ReverbPresetOption.entries
        assertTrue(presets.any { it.label == "Small Room" })
        assertTrue(presets.any { it.label == "Middle Room" })
        assertTrue(presets.any { it.label == "Large Room" })
        assertTrue(presets.any { it.label == "Medium Hall" })
        assertTrue(presets.any { it.label == "Large Hall" })
        assertTrue(presets.any { it.label == "Plate" })
        assertTrue(presets.any { it.label == "Vocals" })
        assertEquals(48L * 60L * 60L * 1000L, FileRepository.TRASH_TTL_MS)

        val mp3File = com.example.model.ManagedFile(
            id = "/storage/emulated/0/Music/song.mp3",
            name = "song.mp3",
            extension = "mp3",
            mimeType = "audio/mpeg",
            sizeBytes = 1024L,
            lastModified = 1000L,
            uriString = "file:///storage/emulated/0/Music/song.mp3",
            parentFolder = "Music",
            relativePath = "Music/song.mp3",
            category = FileCategory.AUDIO,
            origin = com.example.model.FileOrigin.EXTERNAL_STORAGE
        )
        val mp4File = mp3File.copy(
            id = "/storage/emulated/0/Movies/clip.mp4",
            name = "clip.mp4",
            extension = "mp4",
            mimeType = "video/mp4",
            category = FileCategory.VIDEOS
        )
        assertTrue(com.example.ui.components.MediaFormats.isAudio(mp3File))
        assertFalse(com.example.ui.components.MediaFormats.isVideo(mp3File))
        assertTrue(com.example.ui.components.MediaFormats.isVideo(mp4File))
        assertFalse(com.example.ui.components.MediaFormats.isAudio(mp4File))
    }

    @Test
    fun `gif encoder produces valid GIF89a header and trailer`() {
        val w = 8
        val h = 8
        val frame1 = IntArray(w * h) { 0xFF6B38D8.toInt() }
        val frame2 = IntArray(w * h) { 0xFFB08DF7.toInt() }
        val out = java.io.ByteArrayOutputStream()
        com.example.converter.GifEncoder.encodeArgbFrames(listOf(frame1, frame2), w, h, delayCs = 12, out = out)
        val bytes = out.toByteArray()
        assertTrue(bytes.size > 40)
        assertEquals("GIF89a", String(bytes, 0, 6))
        assertEquals(0x3B.toByte(), bytes.last())
    }

    @Test
    fun `latex engine parses title author sections math and lists`() {
        val tex = """
            \title{Linear Algebra Notes}
            \author{NANTEZ Research}
            \begin{document}
            \section{Eigenvalues}
            Let \textbf{A} satisfy A x = \lambda x with \sum_{i=1}^n \alpha_i.
            \begin{itemize}
            \item First property
            \item Second property
            \end{itemize}
            \end{document}
        """.trimIndent()
        val parsed = com.example.converter.LatexEngine.parse(tex)
        assertEquals("Linear Algebra Notes", parsed.title)
        assertEquals("NANTEZ Research", parsed.author)
        assertTrue(parsed.renderedPlainText.contains("λ"))
        assertTrue(parsed.renderedPlainText.contains("∑"))
        assertTrue(parsed.renderedPlainText.contains("First property"))
    }

    @Test
    fun `archive inspector lists entries in zip and gzip archives`() {
        val dir = createTempDirectory("violet_arch").toFile()
        val zipFile = File(dir, "bundle.zip")
        java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("notes/readme.txt"))
            zos.write("hello nantez".toByteArray())
            zos.closeEntry()
        }
        val zipEntries = com.example.converter.UniversalConverterEngine.inspectArchiveEntries(zipFile)
        assertEquals(1, zipEntries.size)
        assertEquals("notes/readme.txt", zipEntries[0].name)

        val gzFile = File(dir, "sample.txt.gz")
        java.util.zip.GZIPOutputStream(gzFile.outputStream()).use { gzos ->
            gzos.write("compressed content".toByteArray())
        }
        val gzEntries = com.example.converter.UniversalConverterEngine.inspectArchiveEntries(gzFile)
        assertEquals(1, gzEntries.size)
        assertEquals("sample.txt", gzEntries[0].name)

        assertTrue(ConversionCatalog.availableTargetsFor("gz").any { it.target == ConversionFormat.UNZIP })
        assertTrue(ConversionCatalog.availableTargetsFor("tex").any { it.target == ConversionFormat.PDF })
        dir.deleteRecursively()
    }

    @Test
    fun `word editor font family and size roundtrip through docx xml`() {
        val dir = createTempDirectory("violet_word_fonts").toFile()
        val docxFile = File(dir, "styled_doc.docx")
        val blocks = listOf(
            EditableWordBlock.Heading(
                uid = 1L,
                level = 1,
                text = "Formal Report",
                fontFamily = "Times New Roman",
                fontSizeSp = 24f
            ),
            EditableWordBlock.Paragraph(
                uid = 2L,
                text = "Body paragraph with custom serif typography.",
                bold = true,
                fontFamily = "Georgia",
                fontSizeSp = 18f
            )
        )

        DocumentEditorEngine.saveWordDocx(blocks, docxFile)
        val reloaded = DocumentEditorEngine.fromDocxBlocks(OoxmlBuilders.readDocx(docxFile))
        assertEquals(2, reloaded.size)
        val heading = reloaded[0] as EditableWordBlock.Heading
        val para = reloaded[1] as EditableWordBlock.Paragraph
        assertEquals("Times New Roman", heading.fontFamily)
        assertEquals(24f, heading.fontSizeSp)
        assertEquals("Georgia", para.fontFamily)
        assertEquals(18f, para.fontSizeSp)
        assertTrue(para.bold)
        dir.deleteRecursively()
    }

    @Test
    fun `sorting options, playback cycle modes, auto rescan interval, and studio presets behave as expected`() {
        val sortOptions = com.example.model.SortOption.entries
        assertTrue(sortOptions.contains(com.example.model.SortOption.DATE_ASC))
        assertTrue(sortOptions.contains(com.example.model.SortOption.NAME_DESC))
        assertTrue(sortOptions.contains(com.example.model.SortOption.SIZE_ASC))
        assertTrue(sortOptions.contains(com.example.model.SortOption.RANDOM))

        var mode = com.example.media.PlaybackPlayMode.OFF
        mode = mode.next()
        assertEquals(com.example.media.PlaybackPlayMode.LOOP_ONE, mode)
        mode = mode.next()
        assertEquals(com.example.media.PlaybackPlayMode.FOLLOW_ORDER, mode)
        mode = mode.next()
        assertEquals(com.example.media.PlaybackPlayMode.SHUFFLE, mode)
        mode = mode.next()
        assertEquals(com.example.media.PlaybackPlayMode.OFF, mode)

        assertEquals(60L * 60L * 1000L, FileRepository.AUTO_RESCAN_INTERVAL_MS)
        val now = 2_000_000L
        assertTrue(FileRepository.shouldAutoScanOnLaunch(0, true, now - 1000L, now))
        assertTrue(FileRepository.shouldAutoScanOnLaunch(50, false, now - 1000L, now))
        assertFalse(FileRepository.shouldAutoScanOnLaunch(50, true, now - 60_000L, now))
        assertFalse(FileRepository.shouldAutoScanOnLaunch(50, true, now - FileRepository.AUTO_RESCAN_INTERVAL_MS, now))
        assertTrue(FileRepository.isIgnoredSystemPath("/data/user/0/com.app/files/nantez_trash/sample.mp4"))
        assertTrue(FileRepository.isIgnoredSystemPath("/data/user/0/com.app/files/nantez_safe/secret.jpg"))
        assertEquals(18, com.example.ui.screens.VIDEO_STUDIO_GRID_TOOLS.size)
        assertEquals(18, com.example.ui.screens.VIDEO_STUDIO_GRID_TOOLS.distinct().size)

        assertTrue(com.example.converter.VideoExportQuality.entries.any { it.maxDimension == 2160 })
        assertTrue(com.example.converter.VideoExportQuality.entries.any { it.maxDimension == 1080 })
        assertTrue(com.example.converter.VideoExportQuality.entries.any { it.maxDimension == 720 })
        assertTrue(com.example.converter.AudioExportQuality.entries.any { it.bitrateBps == 256_000 })
        assertTrue(com.example.converter.AudioExportQuality.entries.any { it.bitrateBps == 128_000 })
        assertTrue(com.example.converter.AudioExportFormat.entries.any { it.ext == "mp3" })
        assertTrue(com.example.converter.AudioExportFormat.entries.any { it.ext == "wav" })
        assertTrue(com.example.converter.VideoExportFormat.entries.any { it.ext == "mp4" })
        assertEquals(2, com.example.converter.TrimRegionMode.entries.size)
    }

    @Test
    fun `audio playback state defaults support background video, star sync, and manual pause only`() {
        val state = com.example.media.AudioPlaybackState()
        assertFalse(state.isVideo)
        assertFalse(state.backgroundVideoPlay)
        assertFalse(state.isFirstVideoFrameRendered)
        assertEquals("All Tracks", state.activeQueueTitle)

        val videoBgState = state.copy(isVideo = true, backgroundVideoPlay = true, autoScrollVideo = true)
        assertTrue(videoBgState.isVideo)
        assertTrue(videoBgState.backgroundVideoPlay)
        assertTrue(videoBgState.autoScrollVideo)
    }

    @Test
    fun `zero byte filter, transfer result, and enum name persistence behave cleanly`() {
        assertTrue(FileRepository.isZeroByteFile(0L))
        assertTrue(FileRepository.isZeroByteFile(-5L))
        assertFalse(FileRepository.isZeroByteFile(1L))
        assertFalse(FileRepository.isZeroByteFile(4096L))

        val transfer = FileRepository.TransferResult(
            transferredCount = 2,
            alreadyInTargetCount = 1,
            failedCount = 0,
            targetLabel = "Download/Converted"
        )
        assertEquals(2, transfer.transferredCount)
        assertEquals(1, transfer.alreadyInTargetCount)
        assertEquals("Download/Converted", transfer.targetLabel)

        val restoredSort = runCatching { com.example.model.SortOption.valueOf("NAME_DESC") }.getOrNull()
        assertEquals(com.example.model.SortOption.NAME_DESC, restoredSort)

        val restoredMode = runCatching { com.example.media.PlaybackPlayMode.valueOf("SHUFFLE") }.getOrNull()
        assertEquals(com.example.media.PlaybackPlayMode.SHUFFLE, restoredMode)

        assertEquals("application/vnd.android.package-archive", FileUtils.inferMimeType("nantezfiles_update.apk"))
    }

    @Test
    fun `media preloader computes 3 back and 5 front indices without duplicates`() {
        assertEquals(3, com.example.media.MEDIA_PRELOAD_BACK_COUNT)
        assertEquals(5, com.example.media.MEDIA_PRELOAD_FRONT_COUNT)

        // Middle of list: index 4 in 15 items -> +1(5), -1(3), +2(6), -2(2), +3(7), -3(1), +4(8), +5(9)
        val middle = com.example.media.computeMediaPreloadIndices(
            currentIndex = 4,
            listSize = 15
        )
        assertEquals(listOf(5, 3, 6, 2, 7, 1, 8, 9), middle)
        assertEquals(8, middle.toSet().size)
        assertFalse(middle.contains(4))

        // Start of list: index 0 in 10 items -> +1..+5 only
        assertEquals(
            listOf(1, 2, 3, 4, 5),
            com.example.media.computeMediaPreloadIndices(0, 10)
        )

        // End of list: index 9 in 10 items -> -1..-3 only
        assertEquals(
            listOf(8, 7, 6),
            com.example.media.computeMediaPreloadIndices(9, 10)
        )

        // Edge cases
        assertTrue(com.example.media.computeMediaPreloadIndices(0, 1).isEmpty())
        assertTrue(com.example.media.computeMediaPreloadIndices(-1, 5).isEmpty())
    }

    @Test
    fun `per-scope sorting operates independently and FilesUiState resolves section sort keys`() {
        val f1 = com.example.model.ManagedFile(
            id = "/tmp/b.mp4", name = "b.mp4", extension = "mp4", mimeType = "video/mp4",
            sizeBytes = 500L, lastModified = 200L, uriString = "file:///tmp/b.mp4",
            parentFolder = "Movies", relativePath = "Movies/b.mp4",
            category = FileCategory.VIDEOS, origin = com.example.model.FileOrigin.EXTERNAL_STORAGE
        )
        val f2 = f1.copy(id = "/tmp/a.mp4", name = "a.mp4", sizeBytes = 9000L, lastModified = 100L)
        val f3 = f1.copy(id = "/tmp/c.mp4", name = "c.mp4", sizeBytes = 100L, lastModified = 300L)

        val state = com.example.ui.FilesUiState(
            sortOption = com.example.model.SortOption.DATE_DESC,
            scopeSorts = mapOf(
                "VIDEOS" to com.example.model.SortOption.SIZE_DESC,
                "IMAGES" to com.example.model.SortOption.NAME_ASC
            )
        )
        assertEquals(com.example.model.SortOption.SIZE_DESC, state.sortForScope("VIDEOS"))
        assertEquals(com.example.model.SortOption.NAME_ASC, state.sortForScope("IMAGES"))
        assertEquals(com.example.model.SortOption.DATE_DESC, state.sortForScope("AUDIO"))

        val videoSorted = com.example.ui.FilesViewModel.sortFiles(listOf(f1, f2, f3), state.sortForScope("VIDEOS"), 42L)
        assertEquals(listOf("a.mp4", "b.mp4", "c.mp4"), videoSorted.map { it.name })

        val nameSorted = com.example.ui.FilesViewModel.sortFiles(listOf(f1, f3, f2), state.sortForScope("IMAGES"), 42L)
        assertEquals(listOf("a.mp4", "b.mp4", "c.mp4"), nameSorted.map { it.name })

        val dateSorted = com.example.ui.FilesViewModel.sortFiles(listOf(f1, f2, f3), state.sortForScope("AUDIO"), 42L)
        assertEquals(listOf("c.mp4", "b.mp4", "a.mp4"), dateSorted.map { it.name })

        val oldestSorted = com.example.ui.FilesViewModel.sortFiles(listOf(f1, f2, f3), com.example.model.SortOption.DATE_ASC, 42L)
        assertEquals(listOf("a.mp4", "b.mp4", "c.mp4"), oldestSorted.map { it.name })

        // Delete neighbor picks next when available, else previous, else null
        assertEquals(f3.id, com.example.ui.pickSiblingAfterDelete(listOf(f1, f2, f3), f2.id)?.id)
        assertEquals(f2.id, com.example.ui.pickSiblingAfterDelete(listOf(f1, f2, f3), f3.id)?.id)
        assertEquals(f2.id, com.example.ui.pickSiblingAfterDelete(listOf(f1, f2, f3), f1.id)?.id)
        assertEquals(null, com.example.ui.pickSiblingAfterDelete(listOf(f1), f1.id))
    }

    @Test
    fun `folder filter chips keep All permanently first and sort remaining folders by lastModified`() {
        val base = com.example.model.ManagedFile(
            id = "/tmp/1", name = "1.mp3", extension = "mp3", mimeType = "audio/mpeg",
            sizeBytes = 1024L, lastModified = 100L, uriString = "file:///tmp/1",
            parentFolder = "Music", relativePath = "Music/1.mp3",
            category = FileCategory.AUDIO, origin = com.example.model.FileOrigin.EXTERNAL_STORAGE
        )
        val camOld = base.copy(id = "/tmp/2", parentFolder = "Camera", lastModified = 200L)
        val dlNewest = base.copy(id = "/tmp/3", parentFolder = "Downloads", lastModified = 900L)
        val recMid = base.copy(id = "/tmp/4", parentFolder = "Recordings", lastModified = 500L)
        val musicNewer = base.copy(id = "/tmp/5", parentFolder = "music", lastModified = 700L)

        val chips = com.example.ui.screens.buildFolderChipsPermanentAllSortedByRecent(
            listOf(base, camOld, dlNewest, recMid, musicNewer)
        )
        assertEquals("All", chips.first())
        assertEquals(listOf("All", "Downloads", "music", "Recordings", "Camera"), chips)
        assertEquals(listOf("All"), com.example.ui.screens.buildFolderChipsPermanentAllSortedByRecent(emptyList()))

        val scanningState = com.example.ui.FilesUiState(
            isScanning = true,
            scanProgress = 0.64f,
            scanStatus = "Loading audio tracks…"
        )
        assertEquals(0.64f, scanningState.scanProgress, 0.001f)
        assertEquals("Loading audio tracks…", scanningState.scanStatus)
    }

    @Test
    fun `video transcode math protects 720p HD quality without upscaling and edge taps classify accurately`() {
        val br720 = com.example.converter.VideoTranscodeMath.recommendedBitrateForPreset("720p HD", 720, 0)
        assertTrue("Expected >= 3.5 Mbps for 720p HD, got $br720", br720 >= 3_500_000)

        val br1080 = com.example.converter.VideoTranscodeMath.recommendedBitrateForPreset("1080p HD", 1080, 0)
        assertTrue("Expected >= 7 Mbps for 1080p HD, got $br1080", br1080 >= 7_000_000)

        val capped720 = com.example.converter.VideoTranscodeMath.recommendedBitrateForPreset("720p HD", 720, 3_600_000)
        assertTrue(capped720 in 2_000_000..3_800_000)

        // Never upscale smaller source (640x360 targeted at 720p stays 640x360)
        val noUpscale = com.example.converter.VideoTranscodeMath.computeOutputDimensions(640, 360, null, 720)
        assertEquals(640, noUpscale.width)
        assertEquals(360, noUpscale.height)
        assertEquals(0f, noUpscale.uCropInset, 0.001f)
        assertEquals(0f, noUpscale.vCropInset, 0.001f)

        // Downscale 1920x1080 to 720p longest side -> 720x406 (even aligned)
        val downscale = com.example.converter.VideoTranscodeMath.computeOutputDimensions(1920, 1080, null, 720)
        assertEquals(720, downscale.width)
        assertEquals(0, downscale.height % 2)
        assertTrue(downscale.height in 404..408)

        // Square crop from 16:9 computes positive horizontal UV crop inset
        val squareCrop = com.example.converter.VideoTranscodeMath.computeOutputDimensions(1280, 720, 1f, 720)
        assertEquals(squareCrop.width, squareCrop.height)
        assertTrue(squareCrop.uCropInset > 0.1f)
        assertEquals(0f, squareCrop.vCropInset, 0.001f)

        // Edge-tap zones
        assertEquals(-1, com.example.ui.components.classifyVideoEdgeTap(0.05f))
        assertEquals(-1, com.example.ui.components.classifyVideoEdgeTap(0.17f))
        assertEquals(0, com.example.ui.components.classifyVideoEdgeTap(0.30f))
        assertEquals(0, com.example.ui.components.classifyVideoEdgeTap(0.50f))
        assertEquals(0, com.example.ui.components.classifyVideoEdgeTap(0.75f))
        assertEquals(1, com.example.ui.components.classifyVideoEdgeTap(0.83f))
        assertEquals(1, com.example.ui.components.classifyVideoEdgeTap(0.98f))
    }

    @Test
    fun `special character video paths with hash percent plus question and spaces resolve cleanly`() {
        val dir = createTempDirectory("violet_special_uri").toFile()
        val trickyName = "She_is_so_busy.__#zokeshorts___100%+free?clip (1).mp4"
        val realFile = File(dir, trickyName).apply { writeText("video") }

        val encodedUri = "file://${realFile.absolutePath}"
            .replace("%", "%25")
            .replace("#", "%23")
            .replace("?", "%3F")
            .replace(" ", "%20")

        // Decode preserves literal '+' and reverses %23 / %3F / %20 / %25
        assertEquals(
            "file://${realFile.absolutePath}",
            FileUtils.percentDecodePath(encodedUri)
        )

        // When id is raw path and uriString is percent-encoded (MediaStore scan case)
        val fromMediaStore = com.example.model.ManagedFile(
            id = realFile.absolutePath,
            name = trickyName,
            extension = "mp4",
            mimeType = "video/mp4",
            sizeBytes = realFile.length(),
            lastModified = realFile.lastModified(),
            uriString = encodedUri,
            parentFolder = dir.name,
            relativePath = trickyName,
            category = FileCategory.VIDEOS,
            origin = com.example.model.FileOrigin.MEDIA_STORE
        )
        assertEquals(realFile.absolutePath, FileUtils.resolveExistingLocalFile(fromMediaStore)?.absolutePath)

        // When id is content:// and only percent-encoded file:// uriString is present
        val encodedOnly = fromMediaStore.copy(id = "content://media/external/video/media/999")
        assertEquals(realFile.absolutePath, FileUtils.resolveExistingLocalFile(encodedOnly)?.absolutePath)

        // When file:// uriString contains an unencoded literal '#'
        val unencodedOnly = fromMediaStore.copy(
            id = "content://media/external/video/media/1000",
            uriString = "file://${realFile.absolutePath}"
        )
        assertEquals(realFile.absolutePath, FileUtils.resolveExistingLocalFile(unencodedOnly)?.absolutePath)

        // When file has been deleted externally, resolveExistingLocalFile returns null cleanly
        realFile.delete()
        assertEquals(null, FileUtils.resolveExistingLocalFile(fromMediaStore))
        dir.deleteRecursively()
    }
}
