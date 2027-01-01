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
import com.example.converter.PdfEngine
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
    val targetPx = if (size >= 48.dp) 224 else 160
    val cacheKey = "${file.id}_${file.lastModified}"
    var videoCover by remember(cacheKey, targetPx) {
        mutableStateOf(
            if (isVideo) videoThumbCache.get(cacheKey)?.takeIf { !it.isRecycled && maxOf(it.width, it.height) >= targetPx / 2 }
            else null
        )
    }

    LaunchedEffect(cacheKey, isVideo, targetPx) {
        if (isVideo && (videoCover == null || videoCover?.isRecycled == true)) {
            videoCover = loadVideoCoverThumbnail(context, file, cacheKey, targetPx)
        }
    }

    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.16f)
    ) {
        val safeVideoCover = videoCover?.takeIf { !it.isRecycled }
        when {
            isImage -> {
                val imageRequest = remember(cacheKey, targetPx, file.uriString, file.mediaContentUri) {
                    ImageRequest.Builder(context)
                        .data(FileUtils.fastDisplayUri(file))
                        .size(targetPx)
                        .bitmapConfig(if (IS_CONSTRAINED_THUMB_DEVICE) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                        .allowRgb565(IS_CONSTRAINED_THUMB_DEVICE)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                )
            }
            isVideo && safeVideoCover != null -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = safeVideoCover.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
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

    val targetDim = when {
        compactThumb -> 288
        IS_CONSTRAINED_THUMB_DEVICE -> 320
        else -> 440
    }
    val cacheKey = "${file.id}_${file.lastModified}"
    var pdfPreview by remember(cacheKey) {
        mutableStateOf(pdfCoverCache.get(cacheKey)?.takeIf { !it.isRecycled })
    }
    var videoCover by remember(cacheKey, targetDim) {
        mutableStateOf(
            if (isVideo) videoThumbCache.get(cacheKey)?.takeIf { !it.isRecycled && maxOf(it.width, it.height) >= (targetDim * 0.65f).toInt() }
            else null
        )
    }

    LaunchedEffect(cacheKey, ext, isVideo, targetDim) {
        if (ext == "pdf" && (pdfPreview == null || pdfPreview?.isRecycled == true)) {
            if (failedThumbCache.get("pdf_$cacheKey") == true) return@LaunchedEffect
            pdfPreview = withContext(Dispatchers.IO) {
                pdfCoverCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }
                pdfThumbSemaphore.withPermit {
                    coroutineContext.ensureActive()
                    pdfCoverCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withPermit it }
                    val rendered = runCatching {
                        synchronized(PdfEngine.pdfRendererLock) {
                            val pfd = openPdfDescriptor(context, file) ?: return@synchronized null
                            val targetW = if (compactThumb) 200 else 280
                            val targetH = if (compactThumb) 270 else 380
                            pfd.use { descriptor ->
                                PdfRenderer(descriptor).use { renderer ->
                                    if (renderer.pageCount > 0) {
                                        renderer.openPage(0).use { page ->
                                            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                            bmp.eraseColor(android.graphics.Color.WHITE)
                                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                            val stored = if (IS_CONSTRAINED_THUMB_DEVICE) {
                                                runCatching { bmp.copy(Bitmap.Config.RGB_565, false) }.getOrNull() ?: bmp
                                            } else bmp
                                            pdfCoverCache.put(cacheKey, stored)
                                            stored
                                        }
                                    } else null
                                }
                            }
                        }
                    }.getOrNull()
                    if (rendered == null) failedThumbCache.put("pdf_$cacheKey", true)
                    rendered
                }
            }
        } else if (isVideo) {
            val currentCover = videoCover
            val needsLoad = currentCover == null ||
                currentCover.isRecycled ||
                maxOf(currentCover.width, currentCover.height) < (targetDim * 0.65f).toInt()
            if (needsLoad) {
                videoCover = loadVideoCoverThumbnail(context, file, cacheKey, targetDim)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val safeVideoCover = videoCover?.takeIf { !it.isRecycled }
        val safePdfPreview = pdfPreview?.takeIf { !it.isRecycled }
        when {
            isImage -> {
                val imageRequest = remember(cacheKey, targetDim, file.uriString, file.mediaContentUri) {
                    ImageRequest.Builder(context)
                        .data(FileUtils.fastDisplayUri(file))
                        .size(targetDim)
                        .bitmapConfig(if (IS_CONSTRAINED_THUMB_DEVICE) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
                        .allowRgb565(IS_CONSTRAINED_THUMB_DEVICE)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            isVideo && safeVideoCover != null -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = safeVideoCover.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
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
            safePdfPreview != null -> {
                Image(
                    bitmap = safePdfPreview.asImageBitmap(),
                    contentDescription = file.name,
                    contentScale = ContentScale.Crop,
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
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
    return videoThumbCache.get(cacheKey)?.takeIf { !it.isRecycled }
}

fun peekFullVideoCoverFromMemory(file: ManagedFile): Bitmap? {
    val cacheKey = "${file.id}_${file.lastModified}"
    return fullVideoCoverCache.get(cacheKey)?.takeIf { !it.isRecycled && maxOf(it.width, it.height) >= 320 }
        ?: videoThumbCache.get(cacheKey)?.takeIf { !it.isRecycled && maxOf(it.width, it.height) >= 320 }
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

fun evictThumbnailForIds(ids: Set<String>) {
    if (ids.isEmpty()) return
    fun evictFrom(cache: android.util.LruCache<String, Bitmap>) {
        runCatching {
            val keys = cache.snapshot().keys.filter { key -> ids.any { id -> key.startsWith("${id}_") || key == id } }
            keys.forEach { cache.remove(it) }
        }
    }
    evictFrom(videoThumbCache)
    evictFrom(fullVideoCoverCache)
    evictFrom(pdfCoverCache)
}

@Volatile
private var thumbDirReady = false

private fun resolutionBucket(maxDimPx: Int): Int = when {
    maxDimPx <= 240 -> 240
    maxDimPx <= 384 -> 384
    else -> 480
}

private fun diskThumbFile(context: Context, cacheKey: String, maxDimPx: Int): File {
    val dir = File(context.cacheDir, "vthumbs")
    if (!thumbDirReady) {
        if (!dir.exists()) dir.mkdirs()
        thumbDirReady = true
    }
    val h1 = cacheKey.hashCode().toUInt().toString(16)
    val h2 = cacheKey.reversed().hashCode().toUInt().toString(16)
    val h3 = cacheKey.length.toString(16)
    val bucket = resolutionBucket(maxDimPx)
    return File(dir, "vt_${h1}_${h2}_${h3}_b${bucket}.jpg")
}

private fun decodeDiskThumb(thumbFile: File): Bitmap? {
    if (!thumbFile.exists() || thumbFile.length() <= 0L) return null
    val opts = BitmapFactory.Options().apply {
        inPreferredConfig = if (IS_CONSTRAINED_THUMB_DEVICE) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        inDither = false
    }
    return runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath, opts) }.getOrNull()
        ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
}

private fun saveDiskThumb(thumbFile: File, bitmap: Bitmap) {
    if (bitmap.isRecycled) return
    runCatching {
        thumbFile.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
        }
    }
}

private fun isMostlyBlackFrame(bmp: Bitmap): Boolean {
    if (bmp.isRecycled) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bmp.config == Bitmap.Config.HARDWARE) {
        return false
    }
    val w = bmp.width
    val h = bmp.height
    if (w < 4 || h < 4) return false
    return runCatching {
        val xs = intArrayOf(w / 4, w / 2, (w * 3) / 4)
        val ys = intArrayOf(h / 4, h / 2, (h * 3) / 4)
        for (y in ys) {
            for (x in xs) {
                val px = bmp.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                if (r > 18 || g > 18 || b > 18) return@runCatching false
            }
        }
        true
    }.getOrDefault(false)
}

suspend fun loadVideoCoverThumbnail(
    context: Context,
    file: ManagedFile,
    cacheKey: String = "${file.id}_${file.lastModified}",
    maxDimPx: Int = 384,
    forFullscreen: Boolean = false
): Bitmap? = withContext(Dispatchers.IO) {
    if (file.sizeBytes <= 0L) return@withContext null
    val bucketDim = resolutionBucket(maxDimPx)
    val failKey = if (forFullscreen) "vf_$cacheKey" else "v_${cacheKey}_b$bucketDim"
    if (failedThumbCache.get(failKey) == true) return@withContext null
    val minAcceptDim = (maxDimPx * 0.65f).toInt().coerceAtLeast(96)
    if (forFullscreen) {
        fullVideoCoverCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }
    } else {
        videoThumbCache.get(cacheKey)?.takeIf { !it.isRecycled && maxOf(it.width, it.height) >= minAcceptDim }?.let { return@withContext it }
    }
    // Fast path 1: resolution-matched JPEG on internal cache for crisp grid thumbnails
    val thumbFile = diskThumbFile(context, cacheKey, bucketDim)
    if (!forFullscreen) {
        decodeDiskThumb(thumbFile)?.let { cachedBmp ->
            videoThumbCache.put(cacheKey, cachedBmp)
            return@withContext cachedBmp
        }
    }

    thumbSemaphore.withPermit {
        coroutineContext.ensureActive()
        if (forFullscreen) {
            fullVideoCoverCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withPermit it }
        } else {
            videoThumbCache.get(cacheKey)?.takeIf { !it.isRecycled && maxOf(it.width, it.height) >= minAcceptDim }?.let { return@withPermit it }
            decodeDiskThumb(thumbFile)?.let { cachedBmp ->
                videoThumbCache.put(cacheKey, cachedBmp)
                return@withPermit cachedBmp
            }
        }

        val diskFileObj = FileUtils.resolveExistingLocalFile(file)
        val reqDim = if (forFullscreen) maxDimPx.coerceAtLeast(480) else bucketDim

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
                        Size(reqDim, reqDim),
                        null
                    )
                }.getOrNull()
            }
            if (raw == null && diskFileObj != null) {
                raw = runCatching {
                    ThumbnailUtils.createVideoThumbnail(diskFileObj, Size(reqDim, reqDim), null)
                }.getOrNull()
            }
        }

        // Convert HARDWARE bitmap immediately if returned by MediaStore so scaling/saving never crashes
        if (raw != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && raw.config == Bitmap.Config.HARDWARE) {
            val targetCfg = if (IS_CONSTRAINED_THUMB_DEVICE) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            val swCopy = runCatching { raw.copy(targetCfg, false) }.getOrNull()
            raw = swCopy
        }

        // Fast path 3: MediaMetadataRetriever with frame 0 sync keyframe first (fastest seek)
        if (raw == null || raw.isRecycled) {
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
                                reqDim,
                                reqDim
                            )
                        }.getOrNull()
                    } else {
                        runCatching { retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
                    }

                    raw = if (zeroFrame != null && !isMostlyBlackFrame(zeroFrame)) {
                        zeroFrame
                    } else {
                        val oneSecFrame: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            runCatching {
                                retriever.getScaledFrameAtTime(
                                    1_000_000L,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    reqDim,
                                    reqDim
                                )
                            }.getOrNull()
                        } else {
                            runCatching { retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
                        }
                        if (oneSecFrame != null) {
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

        val usableRaw = raw?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        if (usableRaw != null) {
            val maxSide = maxOf(usableRaw.width, usableRaw.height).coerceAtLeast(1)
            val scaled = if (maxSide > reqDim) {
                val scale = reqDim.toFloat() / maxSide.toFloat()
                val w = (usableRaw.width * scale).toInt().coerceAtLeast(1)
                val h = (usableRaw.height * scale).toInt().coerceAtLeast(1)
                runCatching { Bitmap.createScaledBitmap(usableRaw, w, h, true) }.getOrNull() ?: usableRaw
            } else {
                usableRaw
            }
            val desiredConfig = if (IS_CONSTRAINED_THUMB_DEVICE) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            val finalBmp = if (scaled.config != desiredConfig && !scaled.isRecycled) {
                runCatching { scaled.copy(desiredConfig, false) }.getOrNull() ?: scaled
            } else {
                scaled
            }
            if (finalBmp.isRecycled) {
                failedThumbCache.put(failKey, true)
                return@withPermit null
            }
            if (forFullscreen) {
                fullVideoCoverCache.put(cacheKey, finalBmp)
            } else {
                videoThumbCache.put(cacheKey, finalBmp)
                saveDiskThumb(thumbFile, finalBmp)
            }
            finalBmp
        } else {
            failedThumbCache.put(failKey, true)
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

private val MAX_HEAP_KB: Int = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(32_768)

private val IS_CONSTRAINED_THUMB_DEVICE: Boolean =
    Runtime.getRuntime().maxMemory() <= 128L * 1024L * 1024L ||
        Runtime.getRuntime().availableProcessors() <= 4

private val MAX_PDF_CACHE_KB: Int = (MAX_HEAP_KB / 32).coerceIn(1024, 4096)
private val MAX_VIDEO_CACHE_KB: Int = (MAX_HEAP_KB / 16).coerceIn(2048, 8192)
private val MAX_FULL_VIDEO_CACHE_KB: Int = (MAX_HEAP_KB / 24).coerceIn(2048, 6144)

private val pdfCoverCache = object : LruCache<String, Bitmap>(MAX_PDF_CACHE_KB) {
    override fun sizeOf(key: String, value: Bitmap): Int =
        if (value.isRecycled) 1 else (value.allocationByteCount / 1024).coerceAtLeast(1)
}

private val videoThumbCache = object : LruCache<String, Bitmap>(MAX_VIDEO_CACHE_KB) {
    override fun sizeOf(key: String, value: Bitmap): Int =
        if (value.isRecycled) 1 else (value.allocationByteCount / 1024).coerceAtLeast(1)
}

private val fullVideoCoverCache = object : LruCache<String, Bitmap>(MAX_FULL_VIDEO_CACHE_KB) {
    override fun sizeOf(key: String, value: Bitmap): Int =
        if (value.isRecycled) 1 else (value.allocationByteCount / 1024).coerceAtLeast(1)
}

private val failedThumbCache = LruCache<String, Boolean>(256)

// Bound native video thumbnail decoding to avoid contention and memory spikes while keeping scrolling responsive
private val thumbSemaphore = Semaphore(if (IS_CONSTRAINED_THUMB_DEVICE) 1 else 2)
private val pdfThumbSemaphore = Semaphore(1)

