package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.model.FileCategory
import com.example.model.ManagedFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FileUtils {

    private val SIZE_UNITS = arrayOf("B", "KB", "MB", "GB", "TB")
    private val DATE_FORMAT_LOCAL: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault())
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        var value = bytes.toDouble()
        var unitIdx = 0
        while (value >= 1024.0 && unitIdx < SIZE_UNITS.lastIndex) {
            value /= 1024.0
            unitIdx++
        }
        val tenths = (value * 10.0 + 0.5).toLong()
        return "${tenths / 10L}.${tenths % 10L} ${SIZE_UNITS[unitIdx]}"
    }

    fun formatCompactStorage(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.1f GB", gb)
        } else {
            val mb = bytes / (1024.0 * 1024.0)
            if (mb >= 1.0) {
                String.format(Locale.US, "%.0f MB", mb)
            } else {
                formatFileSize(bytes)
            }
        }
    }

    fun formatDate(timestamp: Long): String {
        if (timestamp <= 0L) return "Unknown"
        val sdf = DATE_FORMAT_LOCAL.get() ?: SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun getExtension(fileName: String): String {
        val dotIndex = fileName.lastIndexOf('.')
        return if (dotIndex > 0 && dotIndex < fileName.length - 1) {
            fileName.substring(dotIndex + 1).lowercase(Locale.ROOT)
        } else ""
    }

    fun inferMimeType(fileName: String, fallback: String? = null): String {
        val ext = getExtension(fileName)
        return when (ext) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "doc" -> "application/msword"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "xls" -> "application/vnd.ms-excel"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "ppt" -> "application/vnd.ms-powerpoint"
            "txt" -> "text/plain"
            "md", "markdown" -> "text/markdown"
            "html", "htm" -> "text/html"
            "csv" -> "text/csv"
            "tsv" -> "text/tab-separated-values"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "rtf" -> "application/rtf"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "heic", "heif" -> "image/heic"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "ts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            "mp3" -> "audio/mpeg"
            "m4a", "aac", "3ga" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "flac" -> "audio/flac"
            "amr" -> "audio/amr"
            "wma" -> "audio/x-ms-wma"
            "mid", "midi" -> "audio/midi"
            "zip" -> "application/zip"
            "gz", "gzip", "tgz" -> "application/gzip"
            "apk" -> "application/vnd.android.package-archive"
            "tex", "ltx", "bib", "cls", "sty" -> "application/x-tex"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: fallback
                ?: "application/octet-stream"
        }
    }

    fun classifyCategory(extension: String, mimeType: String, parentFolder: String): FileCategory {
        val ext = extension.lowercase(Locale.ROOT)
        val folderLower = parentFolder.lowercase(Locale.ROOT)
        return when {
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg") ||
                mimeType.startsWith("image/") -> FileCategory.IMAGES
            ext in setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts", "flv") ||
                mimeType.startsWith("video/") -> FileCategory.VIDEOS
            ext in setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus", "amr", "wma", "mid", "midi", "3ga") ||
                mimeType.startsWith("audio/") -> FileCategory.AUDIO
            ext in setOf("zip", "gz", "gzip", "tgz", "tar", "7z", "rar") -> FileCategory.ARCHIVES
            ext in setOf("pdf", "doc", "docx", "odt", "txt", "md", "markdown", "html", "htm", "csv", "tsv", "json", "xml", "rtf", "xlsx", "xls", "ods", "pptx", "ppt", "odp", "log", "tex", "ltx", "bib", "cls", "sty", "epub", "yaml", "yml", "ini") ->
                FileCategory.DOCUMENTS
            folderLower.contains("converted") -> FileCategory.ARCHIVES
            folderLower.contains("download") -> FileCategory.DOWNLOADS
            else -> FileCategory.DOCUMENTS
        }
    }

    /**
     * RFC-3986 percent-decoder that leaves literal '+' intact (unlike URLDecoder).
     * Safe to call in pure JVM unit tests without Android Uri stubs.
     */
    internal fun percentDecodePath(value: String): String {
        if ('%' !in value) return value
        val len = value.length
        val out = ByteArray(len)
        var outIdx = 0
        var i = 0
        while (i < len) {
            val ch = value[i]
            if (ch == '%' && i + 2 < len) {
                val hi = value[i + 1].digitToIntOrNull(16)
                val lo = value[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    out[outIdx++] = ((hi shl 4) or lo).toByte()
                    i += 3
                    continue
                }
            }
            val bytes = ch.toString().toByteArray(Charsets.UTF_8)
            var b = 0
            while (b < bytes.size && outIdx < out.size) {
                out[outIdx++] = bytes[b++]
            }
            if (outIdx == out.size && b < bytes.size) {
                return value
            }
            i++
        }
        return String(out, 0, outIdx, Charsets.UTF_8)
    }

    /**
     * Returns ordered, deduplicated absolute local path candidates for a ManagedFile.
     * Prefers raw file.id first (immune to #, %, ?, spaces), then decoded/raw file:// paths.
     */
    fun candidateLocalPaths(file: ManagedFile): List<String> {
        val result = ArrayList<String>(4)
        fun addCandidate(raw: String?) {
            if (raw.isNullOrBlank()) return
            val trimmed = raw.trim()
            if (trimmed.startsWith("content://", ignoreCase = true)) return
            if (trimmed.startsWith("file://", ignoreCase = true)) {
                val fullStripped = trimmed.removePrefix("file://").removePrefix("FILE://")
                val fullDecoded = percentDecodePath(fullStripped)
                if (fullDecoded.startsWith("/") && fullDecoded !in result) result.add(fullDecoded)
                if (fullStripped.startsWith("/") && fullStripped !in result) result.add(fullStripped)
            } else if (trimmed.startsWith("/")) {
                if (trimmed !in result) result.add(trimmed)
                val decoded = percentDecodePath(trimmed)
                if (decoded !in result) result.add(decoded)
            }
        }
        addCandidate(file.id)
        addCandidate(file.uriString)
        addCandidate(file.mediaContentUri)
        return result
    }

    fun resolveExistingLocalFile(file: ManagedFile): File? {
        for (path in candidateLocalPaths(file)) {
            val candidate = File(path)
            if (candidate.exists() && candidate.isFile) {
                return candidate
            }
        }
        return null
    }

    /**
     * Zero-I/O URI resolver safe to call inside Compose lists/grids during scrolling.
     * Avoids synchronous File.exists()/isFile/canRead() syscalls on the UI thread.
     */
    fun fastDisplayUri(file: ManagedFile): Uri {
        val rawUri = file.uriString
        if (rawUri.startsWith("content://") || rawUri.startsWith("file://")) {
            return Uri.parse(rawUri)
        }
        val mediaUri = file.mediaContentUri
        if (mediaUri.startsWith("content://")) {
            return Uri.parse(mediaUri)
        }
        if (file.id.startsWith("/")) {
            return Uri.fromFile(File(file.id))
        }
        return Uri.parse(rawUri.ifBlank { file.id })
    }

    fun bestReadableUri(file: ManagedFile): Uri {
        if (file.uriString.startsWith("content://")) {
            return Uri.parse(file.uriString)
        }
        val diskFile = resolveExistingLocalFile(file)
        if (diskFile != null && diskFile.canRead()) {
            return Uri.fromFile(diskFile)
        }
        if (file.mediaContentUri.startsWith("content://")) {
            return Uri.parse(file.mediaContentUri)
        }
        val fallbackLocal = candidateLocalPaths(file).firstOrNull()
        if (fallbackLocal != null) {
            return Uri.fromFile(File(fallbackLocal))
        }
        return Uri.parse(file.uriString)
    }

    fun resolveSharableUri(context: Context, file: ManagedFile): Uri {
        val authority = "${context.packageName}.fileprovider"
        val diskCandidates = candidateLocalPaths(file)

        for (path in diskCandidates) {
            val javaFile = File(path)
            if (javaFile.exists() && javaFile.isFile && javaFile.canRead()) {
                val fpUri = runCatching { FileProvider.getUriForFile(context, authority, javaFile) }.getOrNull()
                if (fpUri != null) return fpUri
            }
        }

        val contentCandidate = file.uriString.takeIf { it.startsWith("content://") }
            ?: file.mediaContentUri.takeIf { it.startsWith("content://") }
        if (contentCandidate != null) {
            val contentUri = Uri.parse(contentCandidate)
            val stagedFile = copyToShareCache(context, contentUri, file)
            if (stagedFile != null) {
                val fpUri = runCatching { FileProvider.getUriForFile(context, authority, stagedFile) }.getOrNull()
                if (fpUri != null) return fpUri
            }
            return contentUri
        }

        val fallbackPath = diskCandidates.firstOrNull()
            ?: file.uriString.removePrefix("file://").ifBlank { file.id }
        return FileProvider.getUriForFile(context, authority, File(fallbackPath))
    }

    private fun copyToShareCache(context: Context, sourceUri: Uri, file: ManagedFile): File? {
        return runCatching {
            val shareDir = File(context.cacheDir, "shared_media").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - 2 * 60 * 60 * 1000L
            shareDir.listFiles()?.forEach { old ->
                if (old.lastModified() < cutoff) old.delete()
            }
            val rawName = file.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "shared_file" }
            val hasExt = rawName.contains('.') && rawName.substringAfterLast('.').isNotBlank()
            val safeName = if (hasExt || file.extension.isBlank()) rawName else "$rawName.${file.extension}"
            val outFile = File(shareDir, safeName)
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: return null
            if (outFile.exists() && outFile.length() > 0L) outFile else null
        }.getOrNull()
    }

    fun openExternally(context: Context, file: ManagedFile): Result<Unit> = runCatching {
        val uri = resolveSharableUri(context, file)
        val effectiveMime = if (getExtension(file.name) == "apk") {
            "application/vnd.android.package-archive"
        } else {
            file.mimeType.takeIf {
                it.isNotBlank() && it != "*/*" && it != "application/octet-stream"
            } ?: inferMimeType(file.name)
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, effectiveMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (effectiveMime == "application/vnd.android.package-archive") {
            context.startActivity(intent)
        } else {
            context.startActivity(Intent.createChooser(intent, "Open ${file.name}").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    fun shareFile(context: Context, file: ManagedFile): Result<Unit> = runCatching {
        val uri = resolveSharableUri(context, file)
        val effectiveMime = file.mimeType.takeIf {
            it.isNotBlank() && it != "*/*" && it != "application/octet-stream"
        } ?: inferMimeType(file.name)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = effectiveMime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${file.name}").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareFiles(context: Context, files: List<ManagedFile>): Result<Unit> = runCatching {
        if (files.isEmpty()) return@runCatching
        if (files.size == 1) {
            shareFile(context, files.first()).getOrThrow()
            return@runCatching
        }
        val uris = ArrayList<Uri>(files.size)
        val mimeTopTypes = HashSet<String>(4)
        var firstExactMime: String? = null
        var allSameExactMime = true
        for (f in files) {
            val uri = runCatching { resolveSharableUri(context, f) }.getOrNull() ?: continue
            uris.add(uri)
            val m = f.mimeType.takeIf {
                it.isNotBlank() && it != "*/*" && it != "application/octet-stream"
            } ?: inferMimeType(f.name)
            if (firstExactMime == null) {
                firstExactMime = m
            } else if (!firstExactMime.equals(m, ignoreCase = true)) {
                allSameExactMime = false
            }
            val top = m.substringBefore('/', "")
            if (top.isNotBlank()) mimeTopTypes.add(top.lowercase(Locale.ROOT))
        }
        require(uris.isNotEmpty()) { "No readable files available to share." }
        val resolvedMime = when {
            allSameExactMime && !firstExactMime.isNullOrBlank() -> firstExactMime
            mimeTopTypes.size == 1 -> "${mimeTopTypes.first()}/*"
            else -> "*/*"
        }
        val clip = ClipData.newRawUri(files.first().name, uris.first()).apply {
            for (i in 1 until uris.size) {
                addItem(ClipData.Item(uris[i]))
            }
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = resolvedMime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, "${uris.size} files from NANTEZFILES")
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${uris.size} files").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    /**
     * Shares a GIF with explicit image/gif MIME type and also copies its content URI
     * to the clipboard so users can easily paste/attach it in WhatsApp, Telegram, or Gboard.
     */
    fun shareGifForKeyboard(context: Context, file: ManagedFile): Result<Unit> = runCatching {
        val uri = resolveSharableUri(context, file)
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            cm?.setPrimaryClip(ClipData.newUri(context.contentResolver, file.name, uri))
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/gif"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Send GIF or Save to Keyboard").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun resolveManagedFileFromUri(
        context: Context,
        uri: Uri,
        explicitMime: String?,
        knownFiles: List<ManagedFile>
    ): ManagedFile? {
        val uriStr = uri.toString()
        val existing = knownFiles.firstOrNull {
            it.uriString == uriStr || it.mediaContentUri == uriStr || it.id == uri.path
        }
        if (existing != null) return existing

        var name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "media_item"
        var size = 0L
        if (uri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        val sIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                        if (nIdx >= 0) cursor.getString(nIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                        if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx).coerceAtLeast(0L)
                    }
                }
            }
            if (size <= 0L) {
                size = runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
                }.getOrDefault(0L)
            }
        } else if (uri.scheme.equals("file", ignoreCase = true)) {
            val f = uri.path?.let(::File)
            if (f != null && f.exists()) {
                name = f.name
                size = f.length()
            }
        }

        val mime = explicitMime?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: context.contentResolver.getType(uri)
            ?: inferMimeType(name)
        var ext = getExtension(name)
        if (ext.isBlank()) {
            ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase(Locale.ROOT).orEmpty()
            if (ext.isBlank() && mime.equals("application/pdf", ignoreCase = true)) {
                ext = "pdf"
            }
            if (ext.isNotBlank() && !name.endsWith(".$ext", ignoreCase = true)) {
                name = "$name.$ext"
            }
        }
        val category = classifyCategory(ext, mime, "External")
        val id = if (uri.scheme.equals("file", true) && !uri.path.isNullOrBlank()) uri.path!! else uriStr
        return ManagedFile(
            id = id,
            name = name,
            extension = ext,
            mimeType = mime,
            sizeBytes = size.coerceAtLeast(1L),
            lastModified = System.currentTimeMillis(),
            uriString = uriStr,
            mediaContentUri = if (uri.scheme.equals("content", true)) uriStr else "",
            parentFolder = "External",
            relativePath = name,
            category = category,
            origin = com.example.model.FileOrigin.EXTERNAL_STORAGE,
            sourceTag = "External"
        )
    }
}
