package com.example.ui.components

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.FileCategory
import com.example.model.ManagedFile
import com.example.ui.theme.AccentArchive
import com.example.ui.theme.AccentAudio
import com.example.ui.theme.AccentCode
import com.example.ui.theme.AccentDocx
import com.example.ui.theme.AccentImage
import com.example.ui.theme.AccentPdf
import com.example.ui.theme.AccentSheet
import com.example.ui.theme.AccentVideo
import com.example.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v")
private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

fun fileAccentColor(extension: String): Color {
    return when (extension.lowercase()) {
        "pdf" -> AccentPdf
        "docx", "doc", "rtf", "txt", "md" -> AccentDocx
        "xlsx", "csv", "tsv" -> AccentSheet
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg" -> AccentImage
        "mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v" -> AccentVideo
        "mp3", "m4a", "aac", "wav", "ogg", "flac" -> AccentAudio
        "zip", "gz", "gzip", "tgz", "tar", "7z" -> AccentArchive
        "json", "xml", "html", "htm", "tex", "ltx", "bib", "cls", "sty" -> AccentCode
        else -> Color(0xFF8B5CF6)
    }
}

fun fileTypeIcon(extension: String, category: FileCategory): ImageVector {
    return when (extension.lowercase()) {
        "pdf" -> Icons.Rounded.PictureAsPdf
        "docx", "doc", "txt", "md", "rtf" -> Icons.Rounded.Description
        "xlsx", "csv", "tsv" -> Icons.Rounded.TableChart
        "json", "xml", "html", "htm", "tex", "ltx", "bib", "cls", "sty" -> Icons.Rounded.Code
        "zip", "gz", "gzip", "tgz", "tar", "7z" -> Icons.Rounded.FolderZip
        "mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v" -> Icons.Rounded.VideoFile
        "mp3", "m4a", "aac", "wav", "ogg", "flac" -> Icons.Rounded.AudioFile
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg" -> Icons.Rounded.Image
        else -> when (category) {
            FileCategory.IMAGES -> Icons.Rounded.Image
            FileCategory.VIDEOS -> Icons.Rounded.VideoFile
            FileCategory.AUDIO -> Icons.Rounded.AudioFile
            FileCategory.ARCHIVES -> Icons.Rounded.FolderZip
            else -> Icons.Rounded.InsertDriveFile
        }
    }
}

@Composable
fun FileTypeBadgeIcon(
    file: ManagedFile,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    val ext = file.extension.lowercase()
    val accent = fileAccentColor(ext)
    val context = LocalContext.current
    val isImage = ext in IMAGE_EXTENSIONS
    val isVideo = ext in VIDEO_EXTENSIONS || file.category == FileCategory.VIDEOS
    val cacheKey = "${file.id}_${file.lastModified}"
    var videoCover by remember(cacheKey) { mutableStateOf(if (isVideo) videoThumbCache.get(cacheKey) else null) }

    LaunchedEffect(cacheKey, isVideo) {
        if (isVideo && videoCover == null) {
            videoCover = loadVideoCoverThumbnail(context, file, cacheKey, 128)
        }
    }

    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.16f)
    ) {
        when {
            isImage -> {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(FileUtils.bestReadableUri(file))
                        .size(128)
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .allowRgb565(true)
                        .crossfade(false)
                        .build(),
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                )
            }
            isVideo && videoCover != null -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = videoCover!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(size * 0.44f)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(size * 0.30f)
                        )
                    }
                }
            }
            else -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = fileTypeIcon(ext, file.category),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(size * 0.54f)
                    )
                }
            }
        }
    }
}

@Composable
fun RecentCardPreview(
    file: ManagedFile,
    modifier: Modifier = Modifier,
    compactThumb: Boolean = false
) {
    val context = LocalContext.current
    val ext = file.extension.lowercase()
    val accent = fileAccentColor(ext)
    val isImage = ext in IMAGE_EXTENSIONS
    val isVideo = ext in VIDEO_EXTENSIONS || file.category == FileCategory.VIDEOS

    val cacheKey = "${file.id}_${file.lastModified}"
    var pdfPreview by remember(cacheKey) { mutableStateOf(pdfCoverCache.get(cacheKey)) }
    var videoCover by remember(cacheKey) { mutableStateOf(if (isVideo) videoThumbCache.get(cacheKey) else null) }

    LaunchedEffect(cacheKey, ext, isVideo, compactThumb) {
        if (ext == "pdf" && pdfPreview == null) {
            pdfPreview = withContext(Dispatchers.IO) {
                pdfCoverCache.get(cacheKey)?.let { return@withContext it }
                runCatching {
                    val pfd = openPdfDescriptor(context, file) ?: return@runCatching null
                    val targetW = if (compactThumb) 140 else 200
                    val targetH = if (compactThumb) 190 else 270
                    pfd.use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            if (renderer.pageCount > 0) {
                                renderer.openPage(0).use { page ->
                                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    pdfCoverCache.put(cacheKey, bmp)
                                    bmp
                                }
                            } else null
                        }
                    }
                }.getOrNull()
            }
        } else if (isVideo && videoCover == null) {
            videoCover = loadVideoCoverThumbnail(context, file, cacheKey, if (compactThumb) 144 else 220)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            isImage -> {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(FileUtils.bestReadableUri(file))
                        .size(if (compactThumb) 160 else 280)
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .allowRgb565(true)
                        .crossfade(false)
                        .build(),
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            isVideo && videoCover != null -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = videoCover!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            pdfPreview != null -> {
                Image(
                    bitmap = pdfPreview!!.asImageBitmap(),
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.28f),
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (isVideo) Icons.Rounded.PlayCircleFilled else fileTypeIcon(ext, file.category),
                            contentDescription = null,
                            tint = if (isVideo) Color.White.copy(alpha = 0.92f) else accent,
                            modifier = Modifier.size(44.dp)
                        )
                        if (ext.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = ext.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

fun peekVideoCoverFromMemory(file: ManagedFile): Bitmap? {
    val cacheKey = "${file.id}_${file.lastModified}"
    return videoThumbCache.get(cacheKey)
}

fun peekFullVideoCoverFromMemory(file: ManagedFile): Bitmap? {
    val cacheKey = "${file.id}_${file.lastModified}"
    return fullVideoCoverCache.get(cacheKey)?.takeIf { maxOf(it.width, it.height) >= 320 }
        ?: videoThumbCache.get(cacheKey)?.takeIf { maxOf(it.width, it.height) >= 320 }
}

fun trimThumbnailCaches(level: Int) {
    when {
        level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
            videoThumbCache.evictAll()
            fullVideoCoverCache.evictAll()
            pdfCoverCache.evictAll()
        }
        level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
            videoThumbCache.trimToSize(MAX_VIDEO_CACHE_KB / 2)
            fullVideoCoverCache.trimToSize(MAX_FULL_VIDEO_CACHE_KB / 2)
            pdfCoverCache.trimToSize(MAX_PDF_CACHE_KB / 2)
        }
    }
}

@Volatile
private var thumbDirReady = false

private fun diskThumbFile(context: Context, cacheKey: String): File {
    val dir = File(context.cacheDir, "vthumbs")
    if (!thumbDirReady) {
        if (!dir.exists()) dir.mkdirs()
        thumbDirReady = true
    }
    val h1 = cacheKey.hashCode().toUInt().toString(16)
    val h2 = cacheKey.length.toString(16)
    return File(dir, "vt_${h1}_${h2}.jpg")
}

private fun decodeDiskThumb(thumbFile: File): Bitmap? {
    if (!thumbFile.exists() || thumbFile.length() <= 0L) return null
    val opts = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.RGB_565
        inDither = false
    }
    return runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath, opts) }.getOrNull()
}

private fun saveDiskThumb(thumbFile: File, bitmap: Bitmap) {
    runCatching {
        thumbFile.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 74, out)
        }
    }
}

private fun isMostlyBlackFrame(bmp: Bitmap): Boolean {
    val w = bmp.width
    val h = bmp.height
    if (w < 4 || h < 4) return false
    val xs = intArrayOf(w / 4, w / 2, (w * 3) / 4)
    val ys = intArrayOf(h / 4, h / 2, (h * 3) / 4)
    for (y in ys) {
        for (x in xs) {
            val px = bmp.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            if (r > 18 || g > 18 || b > 18) return false
        }
    }
    return true
}

suspend fun loadVideoCoverThumbnail(
    context: Context,
    file: ManagedFile,
    cacheKey: String = "${file.id}_${file.lastModified}",
    maxDimPx: Int = 200,
    forFullscreen: Boolean = false
): Bitmap? = withContext(Dispatchers.IO) {
    if (file.sizeBytes <= 0L) return@withContext null
    if (forFullscreen) {
        fullVideoCoverCache.get(cacheKey)?.let { return@withContext it }
    } else {
        videoThumbCache.get(cacheKey)?.let { return@withContext it }
    }

    // Fast path 1: small RGB_565 JPEG on internal cache for grid thumbnails
    val thumbFile = diskThumbFile(context, cacheKey)
    if (!forFullscreen) {
        decodeDiskThumb(thumbFile)?.let { cachedBmp ->
            videoThumbCache.put(cacheKey, cachedBmp)
            return@withContext cachedBmp
        }
    }

    thumbSemaphore.withPermit {
        coroutineContext.ensureActive()
        if (forFullscreen) {
            fullVideoCoverCache.get(cacheKey)?.let { return@withPermit it }
        } else {
            videoThumbCache.get(cacheKey)?.let { return@withPermit it }
            decodeDiskThumb(thumbFile)?.let { cachedBmp ->
                videoThumbCache.put(cacheKey, cachedBmp)
                return@withPermit cachedBmp
            }
        }

        val diskFileObj = FileUtils.resolveExistingLocalFile(file)

        // Fast path 2 (Android 10+): System cached video thumbnail / ThumbnailUtils
        var raw: Bitmap? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentUriStr = when {
                file.mediaContentUri.startsWith("content://") -> file.mediaContentUri
                file.uriString.startsWith("content://") -> file.uriString
                else -> null
            }
            if (contentUriStr != null) {
                raw = runCatching {
                    context.contentResolver.loadThumbnail(
                        Uri.parse(contentUriStr),
                        Size(maxDimPx, maxDimPx),
                        null
                    )
                }.getOrNull()
            }
            if (raw == null && diskFileObj != null) {
                raw = runCatching {
                    ThumbnailUtils.createVideoThumbnail(diskFileObj, Size(maxDimPx, maxDimPx), null)
                }.getOrNull()
            }
        }

        // Fast path 3: MediaMetadataRetriever with frame 0 sync keyframe first (fastest seek)
        if (raw == null) {
            val retriever = MediaMetadataRetriever()
            try {
                var opened = false
                if (diskFileObj != null) {
                    opened = runCatching {
                        retriever.setDataSource(diskFileObj.absolutePath)
                        true
                    }.getOrDefault(false)
                    if (!opened) {
                        opened = runCatching {
                            FileInputStream(diskFileObj).use { fis ->
                                retriever.setDataSource(fis.fd)
                            }
                            true
                        }.getOrDefault(false)
                    }
                }
                if (!opened && file.mediaContentUri.startsWith("content://")) {
                    opened = runCatching {
                        retriever.setDataSource(context, Uri.parse(file.mediaContentUri))
                        true
                    }.getOrDefault(false)
                }
                if (!opened && file.uriString.startsWith("content://")) {
                    opened = runCatching {
                        retriever.setDataSource(context, Uri.parse(file.uriString))
                        true
                    }.getOrDefault(false)
                }
                if (opened) {
                    val zeroFrame: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        runCatching {
                            retriever.getScaledFrameAtTime(
                                0L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                maxDimPx,
                                maxDimPx
                            )
                        }.getOrNull()
                    } else {
                        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }

                    raw = if (zeroFrame != null && !isMostlyBlackFrame(zeroFrame)) {
                        zeroFrame
                    } else {
                        val oneSecFrame: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            runCatching {
                                retriever.getScaledFrameAtTime(
                                    1_000_000L,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    maxDimPx,
                                    maxDimPx
                                )
                            }.getOrNull()
                        } else {
                            retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        }
                        if (oneSecFrame != null) {
                            if (zeroFrame != null && zeroFrame !== oneSecFrame) zeroFrame.recycle()
                            oneSecFrame
                        } else {
                            zeroFrame
                        }
                    }
                }
            } catch (_: Throwable) {
                // Ignore extraction failure
            } finally {
                runCatching { retriever.release() }
            }
        }

        if (raw != null) {
            val maxSide = maxOf(raw.width, raw.height).coerceAtLeast(1)
            val scaled = if (maxSide > maxDimPx) {
                val scale = maxDimPx.toFloat() / maxSide.toFloat()
                val w = (raw.width * scale).toInt().coerceAtLeast(1)
                val h = (raw.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, w, h, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
            val lowRamBmp = if (scaled.config != Bitmap.Config.RGB_565) {
                scaled.copy(Bitmap.Config.RGB_565, false)?.also {
                    if (it !== scaled) scaled.recycle()
                } ?: scaled
            } else {
                scaled
            }
            if (forFullscreen) {
                fullVideoCoverCache.put(cacheKey, lowRamBmp)
            } else {
                videoThumbCache.put(cacheKey, lowRamBmp)
                saveDiskThumb(thumbFile, lowRamBmp)
            }
            lowRamBmp
        } else {
            null
        }
    }
}

private fun openPdfDescriptor(context: Context, file: ManagedFile): ParcelFileDescriptor? {
    FileUtils.resolveExistingLocalFile(file)?.let { javaFile ->
        if (javaFile.canRead()) {
            runCatching { return ParcelFileDescriptor.open(javaFile, ParcelFileDescriptor.MODE_READ_ONLY) }
        }
    }
    if (file.uriString.startsWith("content://")) {
        runCatching {
            context.contentResolver.openFileDescriptor(Uri.parse(file.uriString), "r")?.let { return it }
        }
    }
    if (file.mediaContentUri.startsWith("content://")) {
        runCatching {
            context.contentResolver.openFileDescriptor(Uri.parse(file.mediaContentUri), "r")?.let { return it }
        }
    }
    return null
}

private val IS_CONSTRAINED_THUMB_DEVICE: Boolean =
    Runtime.getRuntime().maxMemory() <= 128L * 1024L * 1024L ||
        Runtime.getRuntime().availableProcessors() <= 4

private val MAX_PDF_CACHE_KB: Int = if (IS_CONSTRAINED_THUMB_DEVICE) 256 else 512
private val MAX_VIDEO_CACHE_KB: Int = if (IS_CONSTRAINED_THUMB_DEVICE) 512 else 1024
private val MAX_FULL_VIDEO_CACHE_KB: Int = if (IS_CONSTRAINED_THUMB_DEVICE) 1024 else 2048

private val pdfCoverCache = object : LruCache<String, Bitmap>(MAX_PDF_CACHE_KB) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
}

private val videoThumbCache = object : LruCache<String, Bitmap>(MAX_VIDEO_CACHE_KB) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
}

private val fullVideoCoverCache = object : LruCache<String, Bitmap>(MAX_FULL_VIDEO_CACHE_KB) {
    override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
}

private val thumbSemaphore = Semaphore(if (IS_CONSTRAINED_THUMB_DEVICE) 1 else 2)

