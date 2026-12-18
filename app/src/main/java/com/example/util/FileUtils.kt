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

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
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
        val sdf = SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault())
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
            ext in setOf("zip", "gz", "gzip", "tgz", "tar", "7z", "rar") ||
                folderLower.contains("converted") -> FileCategory.ARCHIVES
            ext in setOf("pdf", "doc", "docx", "txt", "md", "markdown", "html", "htm", "csv", "tsv", "json", "xml", "rtf", "xlsx", "xls", "pptx", "ppt", "log", "tex", "ltx", "bib", "cls", "sty") ->
                FileCategory.DOCUMENTS
            folderLower.contains("download") -> FileCategory.DOWNLOADS
            else -> FileCategory.DOCUMENTS
        }
    }

    fun bestReadableUri(file: ManagedFile): Uri {
        if (file.uriString.startsWith("content://")) {
            return Uri.parse(file.uriString)
        }
        val rawPath = file.uriString.removePrefix("file://")
        val diskFile = File(rawPath)
        if (diskFile.exists() && diskFile.canRead()) {
            return Uri.parse(file.uriString)
        }
        if (file.mediaContentUri.startsWith("content://")) {
            return Uri.parse(file.mediaContentUri)
        }
        return Uri.parse(file.uriString)
    }

    fun resolveSharableUri(context: Context, file: ManagedFile): Uri {
        val authority = "${context.packageName}.fileprovider"
        val diskCandidates = listOfNotNull(
            file.uriString.takeIf { it.isNotBlank() && !it.startsWith("content://") }?.removePrefix("file://"),
            file.id.takeIf { it.isNotBlank() && !it.startsWith("content://") }
        ).distinct()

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

        val fallbackPath = file.uriString.removePrefix("file://").ifBlank { file.id }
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
}
