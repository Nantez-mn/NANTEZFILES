package com.example.converter

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import com.example.data.FileRepository
import com.example.model.ManagedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

enum class VideoAspectCrop(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE("1:1 Square", 1f),
    PORTRAIT_9_16("9:16 Vertical", 9f / 16f),
    LANDSCAPE_16_9("16:9 Wide", 16f / 9f),
    FOUR_THREE("4:3 Classic", 4f / 3f)
}

enum class TrimRegionMode(val label: String) {
    TRIM_SIDES("Trim sides"),
    TRIM_MIDDLE("Trim middle")
}

enum class VideoExportQuality(val label: String, val maxDimension: Int, val bitrate: Int) {
    ORIGINAL("Original", 0, 0),
    UHD_4K("4K (2160p)", 2160, 16_000_000),
    FHD_1080P("1080p HD", 1080, 7_500_000),
    HD_720P("720p HD", 720, 3_800_000),
    SD_480P("480p Balanced", 480, 1_800_000),
    LOW_360P("360p Small", 360, 1_000_000)
}

enum class VideoExportFormat(val ext: String, val label: String) {
    MP4("mp4", "MP4 (.mp4)"),
    MOV("mov", "MOV (.mov)"),
    THREE_GP("3gp", "3GP (.3gp)"),
    GIF("gif", "GIF (.gif)")
}

enum class AudioExportQuality(val label: String, val bitrateBps: Int) {
    KBPS_320("320 kbps", 320_000),
    KBPS_256("256 kbps", 256_000),
    KBPS_192("192 kbps", 192_000),
    KBPS_128("128 kbps", 128_000),
    KBPS_96("96 kbps", 96_000)
}

enum class AudioExportFormat(val ext: String, val label: String) {
    M4A("m4a", "M4A (.m4a)"),
    WAV("wav", "WAV (.wav)"),
    AAC("aac", "AAC (.aac)"),
    MP3("mp3", "MP3 (.mp3)")
}

enum class RingtoneOutcome {
    SUCCESS,
    NEEDS_WRITE_SETTINGS
}

data class MediaMetaInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasVideo: Boolean,
    val hasAudio: Boolean
)

/**
 * On-device Media Studio processor (Video/Audio cutter, trimmer, cropper, merger, speed,
 * compressor, Video/Image -> GIF & Sticker WebP, image brightness/saturation save, and Set Ringtone).
 * Strict resource cleanup + low-RAM bitmap downsampling for 0.5 GB RAM compatibility.
 */
class MediaToolsEngine(
    private val context: Context,
    private val fileRepository: FileRepository
) {

    fun probeMedia(file: ManagedFile): MediaMetaInfo {
        val local = fileRepository.resolveLocalTempCopy(file)
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(local.absolutePath)
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val hasV = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") || w > 0
            val hasA = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes") || !hasV
            MediaMetaInfo(dur.coerceAtLeast(1000L), w, h, hasV, hasA)
        } catch (_: Exception) {
            MediaMetaInfo(10_000L, 0, 0, hasVideo = false, hasAudio = true)
        } finally {
            runCatching { mmr.release() }
        }
    }

    suspend fun extractAudioWaveform(source: ManagedFile, bars: Int = 72): List<Float> = withContext(Dispatchers.IO) {
        val fallback = List(bars) { i -> 0.25f + 0.55f * kotlin.math.abs(kotlin.math.sin(i * 0.45f)) }
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val ex = MediaExtractor()
            try {
                ex.setDataSource(local.absolutePath)
                var audioIdx = -1
                var durUs = 0L
                for (i in 0 until ex.trackCount) {
                    val fmt = ex.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioIdx = i
                        durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
                        break
                    }
                }
                if (audioIdx < 0 || durUs <= 0L) return@runCatching fallback
                ex.selectTrack(audioIdx)
                val buf = ByteBuffer.allocate(8192)
                val amps = ArrayList<Float>(bars)
                for (b in 0 until bars) {
                    val tUs = (durUs * b) / bars.coerceAtLeast(1)
                    ex.seekTo(tUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    val read = ex.readSampleData(buf, 0)
                    if (read <= 0) {
                        amps.add(0.18f)
                    } else {
                        var sum = 0L
                        val step = maxOf(1, read / 48)
                        var cnt = 0
                        var idx = 0
                        while (idx < read) {
                            val v = (buf.get(idx).toInt() and 0xFF) - 128
                            sum += kotlin.math.abs(v)
                            cnt++
                            idx += step
                        }
                        val norm = ((sum.toFloat() / cnt.coerceAtLeast(1)) / 64f).coerceIn(0.12f, 1.0f)
                        amps.add(norm)
                    }
                    buf.clear()
                }
                amps
            } finally {
                ex.release()
            }
        }.getOrDefault(fallback)
    }

    suspend fun extractAudioToM4a(
        source: ManagedFile,
        onProgress: (Float, String) -> Unit
    ): Result<File> = extractAudioWithOptions(
        source = source,
        audioFormat = AudioExportFormat.M4A,
        audioQuality = AudioExportQuality.KBPS_192,
        onProgress = onProgress
    )

    suspend fun extractAudioWithOptions(
        source: ManagedFile,
        audioFormat: AudioExportFormat,
        audioQuality: AudioExportQuality,
        onProgress: (Float, String) -> Unit
    ): Result<File> = trimAudioAdvanced(
        source = source,
        startMs = 0L,
        endMs = Long.MAX_VALUE / 1000L,
        trimMode = TrimRegionMode.TRIM_SIDES,
        speed = 1f,
        fadeInSec = 0f,
        volumeBoost = 1f,
        audioQuality = audioQuality,
        audioFormat = audioFormat,
        onProgress = onProgress
    )

    suspend fun trimMedia(
        source: ManagedFile,
        isVideo: Boolean,
        startMs: Long,
        endMs: Long,
        speed: Float = 1f,
        crop: VideoAspectCrop = VideoAspectCrop.ORIGINAL,
        onProgress: (Float, String) -> Unit
    ): Result<File> = if (isVideo) {
        trimVideoAdvanced(
            source = source,
            startMs = startMs,
            endMs = endMs,
            trimMode = TrimRegionMode.TRIM_SIDES,
            speed = speed,
            crop = crop,
            videoQuality = VideoExportQuality.ORIGINAL,
            videoFormat = VideoExportFormat.MP4,
            onProgress = onProgress
        )
    } else {
        trimAudioAdvanced(
            source = source,
            startMs = startMs,
            endMs = endMs,
            trimMode = TrimRegionMode.TRIM_SIDES,
            speed = speed,
            fadeInSec = 0f,
            volumeBoost = 1f,
            audioQuality = AudioExportQuality.KBPS_192,
            audioFormat = AudioExportFormat.M4A,
            onProgress = onProgress
        )
    }

    suspend fun trimAudioAdvanced(
        source: ManagedFile,
        startMs: Long,
        endMs: Long,
        trimMode: TrimRegionMode,
        speed: Float,
        fadeInSec: Float,
        volumeBoost: Float,
        audioQuality: AudioExportQuality,
        audioFormat: AudioExportFormat,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val startUs = (startMs.coerceAtLeast(0L)) * 1000L
            val endUs = (if (endMs >= Long.MAX_VALUE / 1000L) Long.MAX_VALUE else endMs.coerceAtLeast(startMs + 500L) * 1000L)
            val noEffects = fadeInSec <= 0.05f && kotlin.math.abs(volumeBoost - 1f) < 0.04f && kotlin.math.abs(speed - 1f) < 0.04f

            // Fast lossless path for MP3 cut when source is MP3 and no PCM DSP requested
            if (audioFormat == AudioExportFormat.MP3 && source.extension.equals("mp3", true) && noEffects) {
                val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_cut.mp3")
                onProgress(0.2f, "Trimming MP3 frames…")
                copyMp3Packets(local, outFile, startUs, endUs, trimMode, onProgress)
                return@runCatching outFile
            }

            // Fast lossless path for M4A when source has AAC track and no DSP requested at default quality
            if (audioFormat == AudioExportFormat.M4A && noEffects && trimMode == TrimRegionMode.TRIM_SIDES && audioQuality == AudioExportQuality.KBPS_192) {
                val canDirectMux = runCatching {
                    val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_cut.m4a")
                    muxSingleTrack(local, outFile, wantVideo = false, startUs = startUs, endUs = endUs, speed = 1f, onProgress = onProgress)
                    outFile
                }.getOrNull()
                if (canDirectMux != null) return@runCatching canDirectMux
            }

            // General PCM decode -> trim/cut-middle/fade/gain/speed -> WAV or AAC (M4A/AAC) encode
            val actualExt = when (audioFormat) {
                AudioExportFormat.WAV -> "wav"
                AudioExportFormat.AAC -> "aac"
                AudioExportFormat.MP3 -> if (source.extension.equals("mp3", true) && noEffects) "mp3" else "m4a"
                AudioExportFormat.M4A -> "m4a"
            }
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_edited.$actualExt")
            if (actualExt == "wav") {
                transcodeAudioToWav(
                    srcFile = local,
                    outFile = outFile,
                    startUs = startUs,
                    endUs = endUs,
                    trimMode = trimMode,
                    speed = speed,
                    fadeInSec = fadeInSec,
                    volumeBoost = volumeBoost,
                    onProgress = onProgress
                )
            } else {
                transcodeAudioToAac(
                    srcFile = local,
                    outFile = outFile,
                    asAdtsAac = (actualExt == "aac"),
                    bitrateBps = audioQuality.bitrateBps,
                    startUs = startUs,
                    endUs = endUs,
                    trimMode = trimMode,
                    speed = speed,
                    fadeInSec = fadeInSec,
                    volumeBoost = volumeBoost,
                    onProgress = onProgress
                )
            }
            outFile
        }
    }

    suspend fun trimVideoAdvanced(
        source: ManagedFile,
        startMs: Long,
        endMs: Long,
        trimMode: TrimRegionMode,
        speed: Float,
        crop: VideoAspectCrop,
        videoQuality: VideoExportQuality,
        videoFormat: VideoExportFormat,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (videoFormat == VideoExportFormat.GIF) {
                return@runCatching convertVideoToGif(
                    source = source,
                    startMs = startMs,
                    maxDurationMs = (endMs - startMs).coerceIn(500L, 8000L),
                    onProgress = onProgress
                ).getOrThrow()
            }

            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val ext = videoFormat.ext
            val tag = buildString {
                append(if (trimMode == TrimRegionMode.TRIM_MIDDLE) "cutmid" else "trimmed")
                if (crop != VideoAspectCrop.ORIGINAL) append("_crop")
                if (videoQuality != VideoExportQuality.ORIGINAL) append("_${videoQuality.maxDimension}p")
                if (kotlin.math.abs(speed - 1f) > 0.05f) append("_${speed}x")
            }
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_$tag.$ext")
            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = (if (endMs >= Long.MAX_VALUE / 1000L) Long.MAX_VALUE else endMs.coerceAtLeast(startMs + 500L) * 1000L)
            val muxFormat = when (videoFormat) {
                VideoExportFormat.THREE_GP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_3GPP
                } else {
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                }
                else -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            }

            val needTranscode = crop != VideoAspectCrop.ORIGINAL || videoQuality != VideoExportQuality.ORIGINAL
            if (needTranscode) {
                val maxDim = videoQuality.maxDimension.takeIf { it > 0 } ?: 720
                val bitrate = videoQuality.bitrate.takeIf { it > 0 } ?: 2_400_000
                onProgress(0.10f, "Encoding ${videoQuality.label} (${videoFormat.ext.uppercase()})…")
                val ok = runCatching {
                    MediaCodecSurfaceTranscoder.transcodeVideo(
                        srcFile = local,
                        outFile = outFile,
                        startUs = startUs,
                        endUs = endUs,
                        trimMode = trimMode,
                        targetAspect = crop.ratio,
                        maxDimension = maxDim,
                        requestedBitrate = bitrate,
                        speed = speed,
                        muxerOutputFormat = muxFormat,
                        onProgress = onProgress
                    )
                    true
                }.getOrDefault(false)
                if (!ok) {
                    val fallbackOk = runCatching {
                        transcodeCroppedOrScaledVideo(
                            srcFile = local,
                            outFile = outFile,
                            startUs = startUs,
                            endUs = endUs,
                            trimMode = trimMode,
                            targetAspect = crop.ratio,
                            maxDimension = maxDim,
                            bitrate = bitrate,
                            speed = speed,
                            muxerOutputFormat = muxFormat,
                            onProgress = onProgress
                        )
                        true
                    }.getOrDefault(false)
                    if (!fallbackOk) {
                        muxTracksRange(local, outFile, includeVideo = true, startUs = startUs, endUs = endUs, trimMode = trimMode, speed = speed, muxerOutputFormat = muxFormat, onProgress = onProgress)
                    }
                }
            } else {
                onProgress(0.2f, "Processing tracks…")
                muxTracksRange(local, outFile, includeVideo = true, startUs = startUs, endUs = endUs, trimMode = trimMode, speed = speed, muxerOutputFormat = muxFormat, onProgress = onProgress)
            }
            outFile
        }
    }

    suspend fun changeSpeed(
        source: ManagedFile,
        isVideo: Boolean,
        speedFactor: Float,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val ext = if (isVideo) "mp4" else "m4a"
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_${speedFactor}x.$ext")
            onProgress(0.2f, "Adjusting playback timestamps (${speedFactor}x)…")
            muxTracksRange(
                srcFile = local,
                outFile = outFile,
                includeVideo = isVideo,
                startUs = 0L,
                endUs = Long.MAX_VALUE,
                speed = speedFactor.coerceIn(0.25f, 4f),
                onProgress = onProgress
            )
            outFile
        }
    }

    suspend fun compressVideo(
        source: ManagedFile,
        qualityPreset: String,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_compressed.mp4")
            val (maxDim, bitrate) = when {
                qualityPreset.contains("4K", ignoreCase = true) || qualityPreset.contains("2160") -> 2160 to 16_000_000
                qualityPreset.contains("1080") -> 1080 to 7_500_000
                qualityPreset.contains("720") -> 720 to 3_800_000
                qualityPreset.contains("360") -> 360 to 1_000_000
                else -> 480 to 1_800_000
            }
            onProgress(0.10f, "Compressing video ($qualityPreset)…")
            val ok = runCatching {
                MediaCodecSurfaceTranscoder.transcodeVideo(
                    srcFile = local,
                    outFile = outFile,
                    startUs = 0L,
                    endUs = Long.MAX_VALUE,
                    trimMode = TrimRegionMode.TRIM_SIDES,
                    targetAspect = null,
                    maxDimension = maxDim,
                    requestedBitrate = bitrate,
                    speed = 1f,
                    muxerOutputFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                    onProgress = onProgress
                )
                true
            }.getOrDefault(false)
            if (!ok) {
                val fallbackOk = runCatching {
                    transcodeCroppedOrScaledVideo(
                        srcFile = local,
                        outFile = outFile,
                        startUs = 0L,
                        endUs = Long.MAX_VALUE,
                        trimMode = TrimRegionMode.TRIM_SIDES,
                        targetAspect = null,
                        maxDimension = maxDim,
                        bitrate = bitrate,
                        speed = 1f,
                        muxerOutputFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                        onProgress = onProgress
                    )
                    true
                }.getOrDefault(false)
                if (!fallbackOk) {
                    muxTracksRange(local, outFile, includeVideo = true, startUs = 0L, endUs = Long.MAX_VALUE, speed = 1f, onProgress = onProgress)
                }
            }
            outFile
        }
    }

    suspend fun mergeMediaFiles(
        sources: List<ManagedFile>,
        isVideo: Boolean,
        outputName: String,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(sources.size >= 2) { "Select at least 2 files to merge" }
            val ext = if (isVideo) "mp4" else "m4a"
            val cleanBase = outputName.trim().ifBlank { if (isVideo) "Merged_Video" else "Merged_Audio" }
                .substringBeforeLast('.', outputName.trim().ifBlank { if (isVideo) "Merged_Video" else "Merged_Audio" })
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "$cleanBase.$ext")

            val firstLocal = fileRepository.resolveLocalTempCopy(sources.first())
            val templateExtractor = MediaExtractor()
            val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerStarted = false

            try {
                templateExtractor.setDataSource(firstLocal.absolutePath)
                var videoFormat: MediaFormat? = null
                var audioFormat: MediaFormat? = null
                for (i in 0 until templateExtractor.trackCount) {
                    val f = templateExtractor.getTrackFormat(i)
                    val m = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (isVideo && m.startsWith("video/") && videoFormat == null) videoFormat = f
                    if (m.startsWith("audio/") && audioFormat == null) audioFormat = f
                }
                val outVideoTrack = videoFormat?.let { muxer.addTrack(it) } ?: -1
                val outAudioTrack = audioFormat?.let { muxer.addTrack(it) } ?: -1
                require(outVideoTrack >= 0 || outAudioTrack >= 0) { "No compatible tracks found in ${sources.first().name}" }
                muxer.start()
                muxerStarted = true

                var globalOffsetUs = 0L
                val buf = ByteBuffer.allocate(256 * 1024)
                val info = MediaCodec.BufferInfo()

                sources.forEachIndexed { idx, mf ->
                    onProgress(0.1f + 0.85f * (idx.toFloat() / sources.size), "Merging ${mf.name} (${idx + 1}/${sources.size})…")
                    val local = fileRepository.resolveLocalTempCopy(mf)
                    val ex = MediaExtractor()
                    try {
                        ex.setDataSource(local.absolutePath)
                        var srcVideoIdx = -1
                        var srcAudioIdx = -1
                        for (t in 0 until ex.trackCount) {
                            val m = ex.getTrackFormat(t).getString(MediaFormat.KEY_MIME) ?: ""
                            if (outVideoTrack >= 0 && m.startsWith("video/") && srcVideoIdx < 0) srcVideoIdx = t
                            if (outAudioTrack >= 0 && m.startsWith("audio/") && srcAudioIdx < 0) srcAudioIdx = t
                        }
                        if (srcVideoIdx >= 0) ex.selectTrack(srcVideoIdx)
                        if (srcAudioIdx >= 0) ex.selectTrack(srcAudioIdx)

                        var maxTrackPts = 0L
                        while (true) {
                            val track = ex.sampleTrackIndex
                            if (track < 0) break
                            val size = ex.readSampleData(buf, 0)
                            if (size < 0) break
                            val pts = ex.sampleTime.coerceAtLeast(0L)
                            if (pts > maxTrackPts) maxTrackPts = pts
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = globalOffsetUs + pts
                            info.flags = extractorSampleFlagsToBufferFlags(ex.sampleFlags)
                            when (track) {
                                srcVideoIdx -> if (outVideoTrack >= 0) muxer.writeSampleData(outVideoTrack, buf, info)
                                srcAudioIdx -> if (outAudioTrack >= 0) muxer.writeSampleData(outAudioTrack, buf, info)
                            }
                            ex.advance()
                        }
                        globalOffsetUs += maxTrackPts + 33_333L
                    } finally {
                        ex.release()
                    }
                }
                onProgress(1f, "Done")
                outFile
            } finally {
                runCatching { templateExtractor.release() }
                if (muxerStarted) runCatching { muxer.stop() }
                runCatching { muxer.release() }
            }
        }
    }

    suspend fun convertVideoToGif(
        source: ManagedFile,
        startMs: Long = 0L,
        maxDurationMs: Long = 6000L,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_anim.gif")
            val mmr = MediaMetadataRetriever()
            val bitmaps = mutableListOf<Bitmap>()
            try {
                mmr.setDataSource(local.absolutePath)
                val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
                val safeStart = startMs.coerceIn(0L, (durMs - 300L).coerceAtLeast(0L))
                val span = minOf(maxDurationMs, (durMs - safeStart).coerceAtLeast(300L))
                val frameCount = (span / 200L).toInt().coerceIn(4, 18)
                val stepUs = (span * 1000L) / frameCount

                for (i in 0 until frameCount) {
                    onProgress(0.1f + 0.6f * (i.toFloat() / frameCount), "Extracting frame ${i + 1}/$frameCount…")
                    val tUs = (safeStart * 1000L) + i * stepUs
                    val raw = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                    val scaled = scaleDownBitmap(raw, 280)
                    if (scaled !== raw) raw.recycle()
                    bitmaps.add(scaled)
                }
                require(bitmaps.isNotEmpty()) { "Could not decode frames from ${source.name}" }
                onProgress(0.8f, "Encoding animated GIF…")
                GifEncoder.encodeBitmaps(bitmaps, delayMs = 180, outFile = outFile)
                onProgress(1f, "Done")
                outFile
            } finally {
                bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                runCatching { mmr.release() }
            }
        }
    }

    suspend fun convertImageToGif(
        source: ManagedFile,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "$base.gif")
            onProgress(0.3f, "Decoding image…")
            val bmp = decodeBoundedBitmap(local, 480) ?: error("Unable to decode ${source.name}")
            try {
                onProgress(0.7f, "Encoding GIF…")
                GifEncoder.encodeBitmaps(listOf(bmp), delayMs = 500, outFile = outFile)
                onProgress(1f, "Done")
                outFile
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    suspend fun convertToStickerWebp(
        source: ManagedFile,
        isVideo: Boolean,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_sticker.webp")
            onProgress(0.25f, "Creating 512×512 sticker…")
            val rawBmp = if (isVideo) {
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(local.absolutePath)
                    mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: error("Could not extract video frame")
                } finally {
                    runCatching { mmr.release() }
                }
            } else {
                decodeBoundedBitmap(local, 1024) ?: error("Unable to decode image")
            }

            val sticker = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(sticker)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                val rect = RectF(12f, 12f, 500f, 500f)
                canvas.drawRoundRect(rect, 76f, 76f, paint)
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

                // Center-crop source bitmap into 512x512 sticker
                val scale = maxOf(512f / rawBmp.width, 512f / rawBmp.height)
                val dw = rawBmp.width * scale
                val dh = rawBmp.height * scale
                val left = (512f - dw) / 2f
                val top = (512f - dh) / 2f
                canvas.drawBitmap(rawBmp, null, RectF(left, top, left + dw, top + dh), paint)

                val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                onProgress(0.75f, "Saving sticker WebP…")
                var quality = 88
                var bytes: ByteArray
                do {
                    val baos = ByteArrayOutputStream()
                    sticker.compress(fmt, quality, baos)
                    bytes = baos.toByteArray()
                    quality -= 12
                } while (bytes.size > 100 * 1024 && quality >= 30)
                outFile.writeBytes(bytes)
                onProgress(1f, "Done")
                outFile
            } finally {
                if (!rawBmp.isRecycled) rawBmp.recycle()
                if (!sticker.isRecycled) sticker.recycle()
            }
        }
    }

    suspend fun saveAdjustedImage(
        source: ManagedFile,
        brightness: Float,
        saturation: Float
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_edited.jpg")
            val srcBmp = decodeBoundedBitmap(local, 1920) ?: error("Unable to decode image")
            val outBmp = Bitmap.createBitmap(srcBmp.width, srcBmp.height, Bitmap.Config.ARGB_8888)
            try {
                val satMatrix = ColorMatrix().apply { setSaturation(saturation.coerceIn(0f, 2.5f)) }
                val b = brightness.coerceIn(-0.5f, 0.5f) * 255f
                val brightMatrix = ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, b,
                        0f, 1f, 0f, 0f, b,
                        0f, 0f, 1f, 0f, b,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                satMatrix.postConcat(brightMatrix)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(satMatrix)
                }
                Canvas(outBmp).drawBitmap(srcBmp, 0f, 0f, paint)
                outFile.outputStream().use { outBmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                outFile
            } finally {
                if (!srcBmp.isRecycled) srcBmp.recycle()
                if (!outBmp.isRecycled) outBmp.recycle()
            }
        }
    }

    data class CropRectNorm(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        fun isFullFrame(): Boolean =
            left <= 0.005f && top <= 0.005f && right >= 0.995f && bottom >= 0.995f
    }

    /**
     * Full RAM-safe image editor export supporting manual crop rect, crop aspect ratio, rotation/flip,
     * filter presets (NONE, GRAYSCALE, DARK, WARM, COOL, VINTAGE, VIVID, CONTRAST),
     * brightness/contrast/saturation, and fast box blur.
     */
    suspend fun saveEditedImage(
        source: ManagedFile,
        brightness: Float = 0f,
        contrast: Float = 1f,
        saturation: Float = 1f,
        blurLevel: Int = 0,
        filterPreset: String = "NONE",
        cropAspectRatio: Float? = null,
        cropRectNorm: CropRectNorm? = null,
        rotationDegrees: Float = 0f,
        flipH: Boolean = false,
        flipV: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_edited.jpg")
            val decoded = decodeBoundedBitmap(local, 1920) ?: error("Unable to decode image")
            var working = decoded
            try {
                // 1. Rotate / flip if requested
                val normRot = ((rotationDegrees % 360f) + 360f) % 360f
                if (normRot != 0f || flipH || flipV) {
                    val mat = android.graphics.Matrix().apply {
                        if (normRot != 0f) postRotate(normRot)
                        if (flipH || flipV) {
                            postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
                        }
                    }
                    val transformed = Bitmap.createBitmap(working, 0, 0, working.width, working.height, mat, true)
                    if (transformed !== working) {
                        working.recycle()
                        working = transformed
                    }
                }

                // 2. Manual freehand crop rect takes precedence over preset center crop
                if (cropRectNorm != null && !cropRectNorm.isFullFrame()) {
                    val l = cropRectNorm.left.coerceIn(0f, 0.98f)
                    val t = cropRectNorm.top.coerceIn(0f, 0.98f)
                    val r = cropRectNorm.right.coerceIn(l + 0.02f, 1f)
                    val b = cropRectNorm.bottom.coerceIn(t + 0.02f, 1f)
                    val cx = (l * working.width).toInt().coerceIn(0, working.width - 1)
                    val cy = (t * working.height).toInt().coerceIn(0, working.height - 1)
                    val cw = ((r - l) * working.width).toInt().coerceIn(1, working.width - cx)
                    val ch = ((b - t) * working.height).toInt().coerceIn(1, working.height - cy)
                    if (cw < working.width || ch < working.height) {
                        val cropped = Bitmap.createBitmap(working, cx, cy, cw, ch)
                        if (cropped !== working) {
                            working.recycle()
                            working = cropped
                        }
                    }
                } else if (cropAspectRatio != null && cropAspectRatio > 0.1f) {
                    val curAspect = working.width.toFloat() / working.height.coerceAtLeast(1).toFloat()
                    val (cw, ch) = if (curAspect > cropAspectRatio) {
                        ((working.height * cropAspectRatio).toInt().coerceIn(1, working.width)) to working.height
                    } else {
                        working.width to ((working.width / cropAspectRatio).toInt().coerceIn(1, working.height))
                    }
                    val cx = ((working.width - cw) / 2).coerceAtLeast(0)
                    val cy = ((working.height - ch) / 2).coerceAtLeast(0)
                    if (cw < working.width || ch < working.height) {
                        val cropped = Bitmap.createBitmap(working, cx, cy, cw, ch)
                        if (cropped !== working) {
                            working.recycle()
                            working = cropped
                        }
                    }
                }

                // 3. Apply color matrix (preset + adjust sliders)
                val outBmp = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
                try {
                    val matrix = buildImageEditColorMatrix(brightness, contrast, saturation, filterPreset)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        colorFilter = ColorMatrixColorFilter(matrix)
                    }
                    Canvas(outBmp).drawBitmap(working, 0f, 0f, paint)
                    working.recycle()
                    working = outBmp
                } catch (t: Throwable) {
                    if (!outBmp.isRecycled) outBmp.recycle()
                    throw t
                }

                // 4. Optional lightweight downscale-upscale blur (RAM-safe and instant)
                if (blurLevel > 0) {
                    val factor = (blurLevel.coerceIn(1, 10) * 1.8f).coerceAtLeast(2f)
                    val bw = (working.width / factor).toInt().coerceAtLeast(16)
                    val bh = (working.height / factor).toInt().coerceAtLeast(16)
                    val small = Bitmap.createScaledBitmap(working, bw, bh, true)
                    val blurred = Bitmap.createScaledBitmap(small, working.width, working.height, true)
                    if (small !== blurred && !small.isRecycled) small.recycle()
                    if (blurred !== working) {
                        working.recycle()
                        working = blurred
                    }
                }

                outFile.outputStream().use { working.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                outFile
            } finally {
                if (!working.isRecycled) working.recycle()
            }
        }
    }

    private fun buildImageEditColorMatrix(
        brightness: Float,
        contrast: Float,
        saturation: Float,
        preset: String
    ): ColorMatrix {
        val result = ColorMatrix()
        when (preset.uppercase()) {
            "GRAYSCALE", "GREY" -> result.setSaturation(0f)
            "DARK" -> {
                result.set(
                    floatArrayOf(
                        0.72f, 0f, 0f, 0f, -24f,
                        0f, 0.72f, 0f, 0f, -24f,
                        0f, 0f, 0.78f, 0f, -18f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            "WARM" -> {
                result.set(
                    floatArrayOf(
                        1.14f, 0f, 0f, 0f, 10f,
                        0f, 1.02f, 0f, 0f, 4f,
                        0f, 0f, 0.86f, 0f, -8f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            "COOL" -> {
                result.set(
                    floatArrayOf(
                        0.90f, 0f, 0f, 0f, -6f,
                        0f, 1.02f, 0f, 0f, 2f,
                        0f, 0f, 1.18f, 0f, 12f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            "VINTAGE" -> {
                result.set(
                    floatArrayOf(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            "VIVID" -> {
                result.setSaturation(1.45f)
            }
            "CONTRAST" -> {
                val c = 1.38f
                val t = (-0.5f * c + 0.5f) * 255f
                result.set(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
        }
        val satM = ColorMatrix().apply { setSaturation(saturation.coerceIn(0f, 2.5f)) }
        result.postConcat(satM)
        val c = contrast.coerceIn(0.4f, 2.2f)
        val t = (-0.5f * c + 0.5f) * 255f + (brightness.coerceIn(-0.6f, 0.6f) * 255f)
        val bcM = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        result.postConcat(bcM)
        return result
    }

    suspend fun setAsRingtone(
        source: ManagedFile,
        startMs: Long = 0L,
        endMs: Long = Long.MAX_VALUE
    ): Result<RingtoneOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(context)) {
                return@runCatching RingtoneOutcome.NEEDS_WRITE_SETTINGS
            }
            val meta = probeMedia(source)
            val safeStart = startMs.coerceIn(0L, (meta.durationMs - 500L).coerceAtLeast(0L))
            val safeEnd = if (endMs == Long.MAX_VALUE) meta.durationMs else endMs.coerceIn(safeStart + 500L, meta.durationMs)
            val needsTrim = safeStart > 200L || (meta.durationMs > 1000L && safeEnd < meta.durationMs - 300L)

            val localToRegister: File
            val displayName: String
            val mimeToUse: String
            val useExistingContentUri: Boolean

            if (needsTrim) {
                val base = source.name.substringBeforeLast('.', source.name)
                val outClip = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_ringtone.m4a")
                val srcLocal = fileRepository.resolveLocalTempCopy(source)
                transcodeAudioToAac(
                    srcFile = srcLocal,
                    outFile = outClip,
                    asAdtsAac = false,
                    bitrateBps = 192_000,
                    startUs = safeStart * 1000L,
                    endUs = safeEnd * 1000L,
                    trimMode = TrimRegionMode.TRIM_SIDES,
                    speed = 1f,
                    fadeInSec = 0.25f,
                    volumeBoost = 1f,
                    onProgress = { _, _ -> }
                )
                localToRegister = outClip
                displayName = outClip.name
                mimeToUse = "audio/mp4"
                useExistingContentUri = false
            } else {
                localToRegister = fileRepository.resolveLocalTempCopy(source)
                displayName = source.name
                mimeToUse = source.mimeType.ifBlank { "audio/mpeg" }
                useExistingContentUri = source.mediaContentUri.startsWith("content://")
            }

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.TITLE, displayName.substringBeforeLast('.'))
                put(MediaStore.MediaColumns.MIME_TYPE, mimeToUse)
                put(MediaStore.Audio.Media.IS_RINGTONE, true)
                put(MediaStore.Audio.Media.IS_MUSIC, false)
            }
            val uri: Uri = if (useExistingContentUri) {
                val existing = Uri.parse(source.mediaContentUri)
                runCatching { resolver.update(existing, values, null, null) }
                existing
            } else {
                val inserted = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not register audio in MediaStore")
                resolver.openOutputStream(inserted)?.use { out ->
                    localToRegister.inputStream().use { it.copyTo(out) }
                }
                inserted
            }
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri)
            RingtoneOutcome.SUCCESS
        }
    }

    // --- Internal Muxer & Transcoder Helpers ---
    private fun muxSingleTrack(
        srcFile: File,
        outFile: File,
        wantVideo: Boolean,
        startUs: Long,
        endUs: Long,
        speed: Float,
        onProgress: (Float, String) -> Unit
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            extractor.setDataSource(srcFile.absolutePath)
            var trackIdx = -1
            var trackFmt: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if ((wantVideo && mime.startsWith("video/")) || (!wantVideo && mime.startsWith("audio/"))) {
                    trackIdx = i
                    trackFmt = f
                    break
                }
            }
            require(trackIdx >= 0 && trackFmt != null) { "Required media track not found" }
            extractor.selectTrack(trackIdx)
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val dstTrack = muxer.addTrack(trackFmt)
            muxer.start()
            started = true

            val buf = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            var basePts = -1L
            while (true) {
                val sampleSize = extractor.readSampleData(buf, 0)
                if (sampleSize < 0) break
                val rawPts = extractor.sampleTime
                if (rawPts > endUs) break
                if (basePts < 0L) basePts = rawPts
                val relPts = (rawPts - basePts).coerceAtLeast(0L)
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = (relPts / speed).toLong()
                info.flags = extractorSampleFlagsToBufferFlags(extractor.sampleFlags)
                muxer.writeSampleData(dstTrack, buf, info)
                extractor.advance()
            }
            onProgress(1f, "Done")
        } finally {
            extractor.release()
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun copyMp3Packets(
        srcFile: File,
        outFile: File,
        startUs: Long,
        endUs: Long,
        trimMode: TrimRegionMode,
        onProgress: (Float, String) -> Unit
    ) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(srcFile.absolutePath)
            var audioIdx = -1
            for (i in 0 until ex.trackCount) {
                val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (m.startsWith("audio/")) {
                    audioIdx = i
                    break
                }
            }
            require(audioIdx >= 0) { "No audio track found" }
            ex.selectTrack(audioIdx)
            if (trimMode == TrimRegionMode.TRIM_SIDES && startUs > 0L) {
                ex.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }
            val buf = ByteBuffer.allocate(64 * 1024)
            outFile.outputStream().buffered().use { out ->
                while (true) {
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0) break
                    val pts = ex.sampleTime
                    if (trimMode == TrimRegionMode.TRIM_SIDES) {
                        if (pts > endUs) break
                        if (pts >= startUs - 50_000L) {
                            val bytes = ByteArray(size)
                            buf.position(0)
                            buf.get(bytes, 0, size)
                            out.write(bytes)
                        }
                    } else {
                        if (pts <= startUs || pts >= endUs) {
                            val bytes = ByteArray(size)
                            buf.position(0)
                            buf.get(bytes, 0, size)
                            out.write(bytes)
                        }
                    }
                    buf.clear()
                    ex.advance()
                }
            }
            onProgress(1f, "Done")
        } finally {
            ex.release()
        }
    }

    private fun decodeAndProcessAudioPcm(
        srcFile: File,
        startUs: Long,
        endUs: Long,
        trimMode: TrimRegionMode,
        speed: Float,
        fadeInSec: Float,
        volumeBoost: Float,
        onProgress: (Float, String) -> Unit,
        onFormatReady: (sampleRate: Int, channelCount: Int) -> Unit,
        onPcmChunk: (ByteArray, Int) -> Unit
    ) {
        val ex = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            ex.setDataSource(srcFile.absolutePath)
            var audioIdx = -1
            var inFmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioIdx = i
                    inFmt = f
                    break
                }
            }
            require(audioIdx >= 0 && inFmt != null) { "No audio track found in ${srcFile.name}" }
            val mime = inFmt.getString(MediaFormat.KEY_MIME) ?: "audio/mp4a-latm"
            val totalDurUs = if (inFmt.containsKey(MediaFormat.KEY_DURATION)) inFmt.getLong(MediaFormat.KEY_DURATION) else 60_000_000L
            ex.selectTrack(audioIdx)
            if (trimMode == TrimRegionMode.TRIM_SIDES && startUs > 0L) {
                ex.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inFmt, null, null, 0)
            decoder.start()

            var sampleRate = if (inFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) inFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var channelCount = if (inFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var formatReported = false
            var inputDone = false
            var outputDone = false
            val info = MediaCodec.BufferInfo()
            var emittedSamples = 0L
            val fadeTotalSamples = (fadeInSec.coerceIn(0f, 10f) * sampleRate).toLong()
            val safeSpeed = speed.coerceIn(0.5f, 2.0f)
            var speedAccum = 0.0

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sz = ex.readSampleData(inBuf, 0)
                        val pts = ex.sampleTime
                        if (sz < 0 || (trimMode == TrimRegionMode.TRIM_SIDES && pts > endUs)) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sz, pts, 0)
                            ex.advance()
                            if (totalDurUs > 0) {
                                onProgress((0.15f + 0.7f * (pts.toFloat() / totalDurUs.toFloat())).coerceIn(0.15f, 0.85f), "Processing audio…")
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 5_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = decoder.outputFormat
                        sampleRate = if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else sampleRate
                        channelCount = if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else channelCount
                        if (!formatReported) {
                            onFormatReady(sampleRate, channelCount)
                            formatReported = true
                        }
                    }
                    outIdx >= 0 -> {
                        if (!formatReported) {
                            onFormatReady(sampleRate, channelCount)
                            formatReported = true
                        }
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        val pts = info.presentationTimeUs
                        val keepChunk = if (trimMode == TrimRegionMode.TRIM_SIDES) {
                            pts >= startUs - 30_000L && pts <= endUs + 30_000L
                        } else {
                            pts <= startUs || pts >= endUs
                        }
                        if (outBuf != null && info.size > 0 && keepChunk) {
                            val rawBytes = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(rawBytes, 0, info.size)

                            val frames = rawBytes.size / (2 * channelCount.coerceAtLeast(1))
                            val outChunk = ByteArray(rawBytes.size)
                            var outBytePos = 0
                            for (f in 0 until frames) {
                                speedAccum += 1.0
                                if (safeSpeed > 1f) {
                                    // Drop extra frames cleanly to speed up without pitch-buffer bloat
                                    if (speedAccum >= safeSpeed) {
                                        speedAccum -= safeSpeed
                                    } else {
                                        continue
                                    }
                                }
                                val repeat = if (safeSpeed < 1f) {
                                    val r = (1f / safeSpeed).toInt().coerceIn(1, 2)
                                    r
                                } else 1
                                for (rep in 0 until repeat) {
                                    if (outBytePos + 2 * channelCount > outChunk.size) break
                                    val fadeMul = if (fadeTotalSamples > 0 && emittedSamples < fadeTotalSamples) {
                                        emittedSamples.toFloat() / fadeTotalSamples.toFloat()
                                    } else 1f
                                    val totalMul = fadeMul * volumeBoost
                                    for (ch in 0 until channelCount) {
                                        val bIdx = (f * channelCount + ch) * 2
                                        val lo = rawBytes[bIdx].toInt() and 0xFF
                                        val hi = rawBytes[bIdx + 1].toInt()
                                        val sample = (hi shl 8) or lo
                                        val scaled = (sample * totalMul).toInt().coerceIn(-32768, 32767)
                                        outChunk[outBytePos++] = (scaled and 0xFF).toByte()
                                        outChunk[outBytePos++] = ((scaled shr 8) and 0xFF).toByte()
                                    }
                                    emittedSamples++
                                }
                            }
                            if (outBytePos > 0) {
                                onPcmChunk(outChunk, outBytePos)
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            ex.release()
        }
    }

    private fun transcodeAudioToWav(
        srcFile: File,
        outFile: File,
        startUs: Long,
        endUs: Long,
        trimMode: TrimRegionMode,
        speed: Float,
        fadeInSec: Float,
        volumeBoost: Float,
        onProgress: (Float, String) -> Unit
    ) {
        var sr = 44100
        var ch = 2
        val tmpPcm = File(outFile.parentFile, "${outFile.nameWithoutExtension}_tmp.pcm")
        try {
            tmpPcm.outputStream().buffered().use { pcmOut ->
                decodeAndProcessAudioPcm(
                    srcFile = srcFile,
                    startUs = startUs,
                    endUs = endUs,
                    trimMode = trimMode,
                    speed = speed,
                    fadeInSec = fadeInSec,
                    volumeBoost = volumeBoost,
                    onProgress = onProgress,
                    onFormatReady = { r, c -> sr = r; ch = c },
                    onPcmChunk = { bytes, len -> pcmOut.write(bytes, 0, len) }
                )
            }
            val dataLen = tmpPcm.length().toInt().coerceAtLeast(0)
            onProgress(0.92f, "Writing WAV header…")
            outFile.outputStream().buffered().use { out ->
                writeWavHeader(out, dataLen, sr, ch, 16)
                tmpPcm.inputStream().buffered().use { it.copyTo(out) }
            }
            onProgress(1f, "Done")
        } finally {
            tmpPcm.delete()
        }
    }

    private fun writeWavHeader(out: java.io.OutputStream, totalAudioLen: Int, sampleRate: Int, channels: Int, bitsPerSample: Int) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val totalDataLen = totalAudioLen + 36
        val hdr = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            (totalDataLen and 0xff).toByte(), ((totalDataLen shr 8) and 0xff).toByte(),
            ((totalDataLen shr 16) and 0xff).toByte(), ((totalDataLen shr 24) and 0xff).toByte(),
            'W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte(),
            'f'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), ' '.code.toByte(),
            16, 0, 0, 0, 1, 0,
            channels.toByte(), 0,
            (sampleRate and 0xff).toByte(), ((sampleRate shr 8) and 0xff).toByte(),
            ((sampleRate shr 16) and 0xff).toByte(), ((sampleRate shr 24) and 0xff).toByte(),
            (byteRate and 0xff).toByte(), ((byteRate shr 8) and 0xff).toByte(),
            ((byteRate shr 16) and 0xff).toByte(), ((byteRate shr 24) and 0xff).toByte(),
            (channels * bitsPerSample / 8).toByte(), 0,
            bitsPerSample.toByte(), 0,
            'd'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte(),
            (totalAudioLen and 0xff).toByte(), ((totalAudioLen shr 8) and 0xff).toByte(),
            ((totalAudioLen shr 16) and 0xff).toByte(), ((totalAudioLen shr 24) and 0xff).toByte()
        )
        out.write(hdr)
    }

    private fun transcodeAudioToAac(
        srcFile: File,
        outFile: File,
        asAdtsAac: Boolean,
        bitrateBps: Int,
        startUs: Long,
        endUs: Long,
        trimMode: TrimRegionMode,
        speed: Float,
        fadeInSec: Float,
        volumeBoost: Float,
        onProgress: (Float, String) -> Unit
    ) {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var adtsOut: java.io.OutputStream? = null
        var encTrack = -1
        var sr = 44100
        var ch = 2
        var totalSamples = 0L
        val encInfo = MediaCodec.BufferInfo()

        fun drainEncoder(eos: Boolean) {
            val enc = encoder ?: return
            if (eos) {
                val idx = enc.dequeueInputBuffer(5_000)
                if (idx >= 0) {
                    enc.queueInputBuffer(idx, 0, 0, (totalSamples * 1_000_000L) / sr.coerceAtLeast(1), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
            }
            while (true) {
                val outIdx = enc.dequeueOutputBuffer(encInfo, if (eos) 5_000 else 0)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !asAdtsAac && !muxerStarted -> {
                        encTrack = muxer!!.addTrack(enc.outputFormat)
                        muxer!!.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = enc.getOutputBuffer(outIdx)
                        if (outBuf != null && (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && encInfo.size > 0) {
                            outBuf.position(encInfo.offset)
                            outBuf.limit(encInfo.offset + encInfo.size)
                            if (asAdtsAac) {
                                val pkt = ByteArray(encInfo.size)
                                outBuf.get(pkt)
                                val adts = createAdtsHeader(pkt.size, sr, ch)
                                adtsOut?.write(adts)
                                adtsOut?.write(pkt)
                            } else if (muxerStarted) {
                                muxer!!.writeSampleData(encTrack, outBuf, encInfo)
                            }
                        }
                        enc.releaseOutputBuffer(outIdx, false)
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                    else -> break
                }
            }
        }

        try {
            if (asAdtsAac) {
                adtsOut = outFile.outputStream().buffered()
            } else {
                muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }
            decodeAndProcessAudioPcm(
                srcFile = srcFile,
                startUs = startUs,
                endUs = endUs,
                trimMode = trimMode,
                speed = speed,
                fadeInSec = fadeInSec,
                volumeBoost = volumeBoost,
                onProgress = onProgress,
                onFormatReady = { rate, chans ->
                    sr = rate
                    ch = chans
                    val encFmt = MediaFormat.createAudioFormat("audio/mp4a-latm", sr, ch).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
                    }
                    encoder = MediaCodec.createEncoderByType("audio/mp4a-latm").apply {
                        configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        start()
                    }
                },
                onPcmChunk = { bytes, len ->
                    val enc = encoder ?: return@decodeAndProcessAudioPcm
                    var offset = 0
                    while (offset < len) {
                        val inIdx = enc.dequeueInputBuffer(5_000)
                        if (inIdx >= 0) {
                            val inBuf = enc.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            val chunk = minOf(len - offset, inBuf.capacity())
                            inBuf.put(bytes, offset, chunk)
                            val ptsUs = (totalSamples * 1_000_000L) / sr.coerceAtLeast(1)
                            enc.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                            totalSamples += chunk / (2 * ch.coerceAtLeast(1))
                            offset += chunk
                        }
                        drainEncoder(false)
                    }
                }
            )
            drainEncoder(true)
            onProgress(1f, "Done")
        } finally {
            runCatching { adtsOut?.flush(); adtsOut?.close() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun createAdtsHeader(packetLen: Int, sampleRate: Int, channelCount: Int): ByteArray {
        val fullLen = packetLen + 7
        val freqIdx = when (sampleRate) {
            96000 -> 0; 88200 -> 1; 64000 -> 2; 48000 -> 3; 44100 -> 4; 32000 -> 5
            24000 -> 6; 22050 -> 7; 16000 -> 8; 12000 -> 9; 11025 -> 10; 8000 -> 11
            else -> 4
        }
        val chCfg = channelCount.coerceIn(1, 7)
        return byteArrayOf(
            0xFF.toByte(),
            0xF9.toByte(),
            (((2 - 1) shl 6) + (freqIdx shl 2) + (chCfg shr 2)).toByte(),
            (((chCfg and 3) shl 6) + (fullLen shr 11)).toByte(),
            ((fullLen and 0x7FF) shr 3).toByte(),
            (((fullLen and 7) shl 5) + 0x1F).toByte(),
            0xFC.toByte()
        )
    }

    private fun muxTracksRange(
        srcFile: File,
        outFile: File,
        includeVideo: Boolean,
        startUs: Long,
        endUs: Long,
        trimMode: TrimRegionMode = TrimRegionMode.TRIM_SIDES,
        speed: Float,
        muxerOutputFormat: Int = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
        onProgress: (Float, String) -> Unit
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            extractor.setDataSource(srcFile.absolutePath)
            val trackMap = HashMap<Int, Int>()
            muxer = MediaMuxer(outFile.absolutePath, muxerOutputFormat)
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                val accept = (includeVideo && mime.startsWith("video/")) || mime.startsWith("audio/")
                if (accept) {
                    val dst = runCatching { muxer.addTrack(f) }.getOrNull() ?: continue
                    trackMap[i] = dst
                    extractor.selectTrack(i)
                }
            }
            require(trackMap.isNotEmpty()) { "No supported tracks found in ${srcFile.name}" }
            if (trimMode == TrimRegionMode.TRIM_SIDES && startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            muxer.start()
            started = true
            val buf = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            var basePts = -1L
            val cutSpanUs = (endUs - startUs).coerceAtLeast(0L)

            while (true) {
                val srcIdx = extractor.sampleTrackIndex
                if (srcIdx < 0) break
                val size = extractor.readSampleData(buf, 0)
                if (size < 0) break
                val rawPts = extractor.sampleTime
                if (trimMode == TrimRegionMode.TRIM_SIDES) {
                    if (rawPts > endUs) break
                    if (basePts < 0L) basePts = rawPts
                    val dstIdx = trackMap[srcIdx]
                    if (dstIdx != null) {
                        val relPts = (rawPts - basePts).coerceAtLeast(0L)
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = (relPts / speed).toLong()
                        info.flags = extractorSampleFlagsToBufferFlags(extractor.sampleFlags)
                        muxer.writeSampleData(dstIdx, buf, info)
                    }
                } else {
                    if (rawPts <= startUs || rawPts >= endUs) {
                        if (basePts < 0L) basePts = rawPts
                        val adjusted = if (rawPts >= endUs) rawPts - cutSpanUs else rawPts
                        val relPts = (adjusted - basePts).coerceAtLeast(0L)
                        val dstIdx = trackMap[srcIdx]
                        if (dstIdx != null) {
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = (relPts / speed).toLong()
                            info.flags = extractorSampleFlagsToBufferFlags(extractor.sampleFlags)
                            muxer.writeSampleData(dstIdx, buf, info)
                        }
                    }
                }
                extractor.advance()
            }
            onProgress(1f, "Done")
        } finally {
            extractor.release()
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun transcodeCroppedOrScaledVideo(
        srcFile: File,
        outFile: File,
        startUs: Long,
        endUs: Long,
        trimMode: TrimRegionMode = TrimRegionMode.TRIM_SIDES,
        targetAspect: Float?,
        maxDimension: Int,
        bitrate: Int,
        speed: Float,
        muxerOutputFormat: Int = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
        onProgress: (Float, String) -> Unit
    ) {
        val mmr = MediaMetadataRetriever()
        val tempVideoOnly = File(outFile.parentFile, "${outFile.nameWithoutExtension}_vtmp.mp4")
        try {
            mmr.setDataSource(srcFile.absolutePath)
            val totalDurUs = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L) * 1000L
            val rotationHint = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val safeStart = startUs.coerceIn(0L, totalDurUs)
            val safeEnd = minOf(endUs, totalDurUs).coerceAtLeast(safeStart + 500_000L)
            val fps = 24
            val frameTimestamps: List<Long> = if (trimMode == TrimRegionMode.TRIM_SIDES) {
                val spanUs = (safeEnd - safeStart).coerceAtLeast(500_000L)
                val cnt = ((spanUs / 1_000_000.0) * fps).toInt().coerceIn(12, 360)
                val step = spanUs / cnt
                (0 until cnt).map { i -> safeStart + i * step }
            } else {
                val keepUs = (safeStart + (totalDurUs - safeEnd)).coerceAtLeast(500_000L)
                val cnt = ((keepUs / 1_000_000.0) * fps).toInt().coerceIn(12, 360)
                val step = keepUs / cnt
                (0 until cnt).map { i ->
                    val logical = i * step
                    if (logical <= safeStart) logical else safeEnd + (logical - safeStart)
                }
            }
            val frameCount = frameTimestamps.size.coerceAtLeast(1)
            val totalOutputSpanUs = if (trimMode == TrimRegionMode.TRIM_SIDES) {
                (safeEnd - safeStart).coerceAtLeast(500_000L)
            } else {
                (safeStart + (totalDurUs - safeEnd)).coerceAtLeast(500_000L)
            }

            var outW = 0
            var outH = 0
            var argbScratch: IntArray? = null
            val encoder = MediaCodec.createEncoderByType("video/avc")
            var muxer: MediaMuxer? = null
            var videoTrack = -1
            var muxerStarted = false

            try {
                for (i in 0 until frameCount) {
                    val tUs = frameTimestamps[i]
                    onProgress(0.15f + 0.72f * (i.toFloat() / frameCount), "Encoding frame ${i + 1}/$frameCount…")
                    val raw = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: continue
                    val processed = cropAndScaleBitmap(raw, targetAspect, maxDimension)
                    if (processed !== raw) raw.recycle()

                    if (outW == 0) {
                        outW = ((processed.width / 2) * 2).coerceAtLeast(16)
                        outH = ((processed.height / 2) * 2).coerceAtLeast(16)
                        val encFormat = MediaFormat.createVideoFormat("video/avc", outW, outH).apply {
                            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                        }
                        encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        encoder.start()
                        muxer = MediaMuxer(tempVideoOnly.absolutePath, muxerOutputFormat)
                        if (rotationHint != 0) runCatching { muxer.setOrientationHint(rotationHint) }
                        argbScratch = IntArray(outW * outH)
                    }

                    val exact = if (processed.width != outW || processed.height != outH) {
                        Bitmap.createScaledBitmap(processed, outW, outH, true).also { processed.recycle() }
                    } else processed

                    val logicalUs = (i.toDouble() / frameCount.coerceAtLeast(1)) * totalOutputSpanUs
                    val ptsUs = (logicalUs / speed).toLong()
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        MediaCodecSurfaceTranscoder.queueBitmapToVideoEncoder(
                            encoder = encoder,
                            inIdx = inIdx,
                            bitmap = exact,
                            width = outW,
                            height = outH,
                            ptsUs = ptsUs,
                            argbScratch = argbScratch!!
                        )
                    }
                    exact.recycle()

                    val bufInfo = MediaCodec.BufferInfo()
                    while (true) {
                        val outIdx = encoder.dequeueOutputBuffer(bufInfo, 5_000)
                        when {
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxerStarted -> {
                                videoTrack = muxer!!.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                            outIdx >= 0 -> {
                                val outBuf = encoder.getOutputBuffer(outIdx)
                                if (outBuf != null && muxerStarted && (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufInfo.size > 0) {
                                    outBuf.position(bufInfo.offset)
                                    outBuf.limit(bufInfo.offset + bufInfo.size)
                                    muxer!!.writeSampleData(videoTrack, outBuf, bufInfo)
                                }
                                encoder.releaseOutputBuffer(outIdx, false)
                            }
                            else -> break
                        }
                    }
                }

                val eosIdx = encoder.dequeueInputBuffer(10_000)
                if (eosIdx >= 0) {
                    encoder.queueInputBuffer(eosIdx, 0, 0, (totalOutputSpanUs / speed).toLong(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
                val bufInfo = MediaCodec.BufferInfo()
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(bufInfo, 10_000)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxerStarted) {
                        videoTrack = muxer!!.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        if (outBuf != null && muxerStarted && (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufInfo.size > 0) {
                            outBuf.position(bufInfo.offset)
                            outBuf.limit(bufInfo.offset + bufInfo.size)
                            muxer!!.writeSampleData(videoTrack, outBuf, bufInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    } else {
                        break
                    }
                }
                require(muxerStarted) { "Encoder produced no frames" }
            } finally {
                runCatching { encoder.stop() }
                runCatching { encoder.release() }
                if (muxerStarted) runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
            }

            // Re-attach original audio when full-span 1x trim is used
            val canCopyAudio = trimMode == TrimRegionMode.TRIM_SIDES && startUs == 0L && kotlin.math.abs(speed - 1f) < 0.05f
            if (!canCopyAudio || !MediaCodecSurfaceTranscoder.remuxVideoWithOriginalAudio(tempVideoOnly, srcFile, outFile, rotationHint)) {
                tempVideoOnly.copyTo(outFile, overwrite = true)
            }
            onProgress(1f, "Done")
        } finally {
            tempVideoOnly.delete()
            runCatching { mmr.release() }
        }
    }

    private fun cropAndScaleBitmap(src: Bitmap, targetAspect: Float?, maxDim: Int): Bitmap {
        var working = src
        if (targetAspect != null && targetAspect > 0f) {
            val curAspect = src.width.toFloat() / src.height.toFloat()
            val (cropW, cropH) = if (curAspect > targetAspect) {
                (src.height * targetAspect).toInt() to src.height
            } else {
                src.width to (src.width / targetAspect).toInt()
            }
            val x = ((src.width - cropW) / 2).coerceAtLeast(0)
            val y = ((src.height - cropH) / 2).coerceAtLeast(0)
            working = Bitmap.createBitmap(src, x, y, cropW.coerceAtLeast(2), cropH.coerceAtLeast(2))
        }
        val scaled = scaleDownBitmap(working, maxDim)
        if (working !== src && working !== scaled) working.recycle()
        return scaled
    }

    private fun bitmapToNv21(bmp: Bitmap, width: Int, height: Int): ByteArray {
        val argb = IntArray(width * height)
        bmp.getPixels(argb, 0, width, 0, 0, width, height)
        val yuv = ByteArray(width * height * 3 / 2)
        var yIndex = 0
        var uvIndex = width * height
        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yuv[yIndex++] = y.coerceIn(0, 255).toByte()
                if (j % 2 == 0 && i % 2 == 0 && uvIndex + 1 < yuv.size) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    yuv[uvIndex++] = u.coerceIn(0, 255).toByte()
                    yuv[uvIndex++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return yuv
    }

    private fun decodeBoundedBitmap(file: File, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return BitmapFactory.decodeFile(file.absolutePath)
        var sample = 1
        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
            sample *= 2
        }
        val dec = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, dec)
    }

    private fun scaleDownBitmap(bmp: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(bmp.width, bmp.height)
        if (longest <= maxDim) return bmp
        val ratio = maxDim.toFloat() / longest.toFloat()
        val w = (bmp.width * ratio).toInt().coerceAtLeast(2)
        val h = (bmp.height * ratio).toInt().coerceAtLeast(2)
        return Bitmap.createScaledBitmap(bmp, w, h, true)
    }
}
