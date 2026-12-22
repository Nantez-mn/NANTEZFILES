package com.example.converter

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import com.example.data.FileRepository
import com.example.model.ManagedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

enum class VideoFilterPreset(val label: String) {
    VIVID("Vivid"),
    BLACK_WHITE("B&W"),
    WARM("Warm"),
    COOL("Cool"),
    VINTAGE("Vintage"),
    DRAMATIC("Dramatic")
}

enum class VideoFlipRotateOption(val label: String, val degrees: Float, val flipH: Boolean, val flipV: Boolean) {
    ROTATE_90("Rotate 90°", 90f, false, false),
    ROTATE_180("Rotate 180°", 180f, false, false),
    ROTATE_270("Rotate 270°", 270f, false, false),
    FLIP_HORIZONTAL("Flip H", 0f, true, false),
    FLIP_VERTICAL("Flip V", 0f, false, true)
}

enum class BlurStrength(val label: String, val scaleFactor: Float) {
    LIGHT("Light", 0.28f),
    MEDIUM("Medium", 0.16f),
    STRONG("Strong", 0.08f)
}

/**
 * Low-RAM on-device video effects & editing engine backing the 18-tool Media Studio grid:
 * Resize, Blur, Filter, Adjust, Flip & Rotate, Reverse, Video-to-Image, Split, Loop, and Add Music.
 * Reuses NV21/ARGB conversion buffers across frames to keep heap allocations minimal.
 */
class VideoEffectsEngine(
    private val fileRepository: FileRepository
) {

    suspend fun resizeVideo(
        source: ManagedFile,
        maxDimension: Int,
        bitrate: Int,
        aspectRatio: Float? = null,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_${maxDimension}p.mp4")
            val ok = runCatching {
                MediaCodecSurfaceTranscoder.transcodeVideo(
                    srcFile = local,
                    outFile = outFile,
                    startUs = 0L,
                    endUs = Long.MAX_VALUE,
                    trimMode = TrimRegionMode.TRIM_SIDES,
                    targetAspect = aspectRatio,
                    maxDimension = maxDimension.coerceIn(240, 2160),
                    requestedBitrate = bitrate.coerceIn(850_000, 16_000_000),
                    speed = 1f,
                    muxerOutputFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                    onProgress = onProgress
                )
                true
            }.getOrDefault(false)
            if (!ok) {
                encodeTransformedVideo(
                    srcFile = local,
                    outFile = outFile,
                    maxDimension = maxDimension.coerceIn(240, 1080),
                    bitrate = bitrate.coerceIn(950_000, 7_500_000),
                    fps = 24,
                    maxFrames = 360,
                    reverseOrder = false,
                    onProgress = onProgress
                ) { raw ->
                    cropAndScale(raw, aspectRatio, maxDimension)
                }
            }
            outFile
        }
    }

    suspend fun blurVideo(
        source: ManagedFile,
        strength: BlurStrength,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_blur.mp4")
            encodeTransformedVideo(
                srcFile = local,
                outFile = outFile,
                maxDimension = 640,
                bitrate = 2_600_000,
                fps = 20,
                maxFrames = 300,
                reverseOrder = false,
                onProgress = onProgress
            ) { raw ->
                val scaled = scaleDown(raw, 640)
                val blurred = applyFastBoxBlur(scaled, strength.scaleFactor)
                if (scaled !== raw && scaled !== blurred) scaled.recycle()
                blurred
            }
            outFile
        }
    }

    suspend fun applyVideoFilter(
        source: ManagedFile,
        preset: VideoFilterPreset,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val tag = preset.name.lowercase()
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_$tag.mp4")
            val matrix = colorMatrixForPreset(preset)
            encodeTransformedVideo(
                srcFile = local,
                outFile = outFile,
                maxDimension = 720,
                bitrate = 3_800_000,
                fps = 24,
                maxFrames = 360,
                reverseOrder = false,
                onProgress = onProgress
            ) { raw ->
                val scaled = scaleDown(raw, 720)
                val filtered = applyColorMatrix(scaled, matrix)
                if (scaled !== raw && scaled !== filtered) scaled.recycle()
                filtered
            }
            outFile
        }
    }

    suspend fun adjustVideo(
        source: ManagedFile,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_adjusted.mp4")
            val matrix = buildAdjustMatrix(brightness, contrast, saturation)
            encodeTransformedVideo(
                srcFile = local,
                outFile = outFile,
                maxDimension = 720,
                bitrate = 3_800_000,
                fps = 24,
                maxFrames = 360,
                reverseOrder = false,
                onProgress = onProgress
            ) { raw ->
                val scaled = scaleDown(raw, 720)
                val adjusted = applyColorMatrix(scaled, matrix)
                if (scaled !== raw && scaled !== adjusted) scaled.recycle()
                adjusted
            }
            outFile
        }
    }

    suspend fun flipOrRotateVideo(
        source: ManagedFile,
        option: VideoFlipRotateOption,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val tag = option.name.lowercase()
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_$tag.mp4")
            encodeTransformedVideo(
                srcFile = local,
                outFile = outFile,
                maxDimension = 720,
                bitrate = 3_800_000,
                fps = 24,
                maxFrames = 360,
                reverseOrder = false,
                onProgress = onProgress
            ) { raw ->
                val scaled = scaleDown(raw, 720)
                val transformed = applyFlipRotate(scaled, option)
                if (scaled !== raw && scaled !== transformed) scaled.recycle()
                transformed
            }
            outFile
        }
    }

    suspend fun reverseVideo(
        source: ManagedFile,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_reversed.mp4")
            encodeTransformedVideo(
                srcFile = local,
                outFile = outFile,
                maxDimension = 640,
                bitrate = 1_800_000,
                fps = 10,
                maxFrames = 120,
                reverseOrder = true,
                onProgress = onProgress
            ) { raw ->
                scaleDown(raw, 640)
            }
            outFile
        }
    }

    suspend fun extractImages(
        source: ManagedFile,
        frameCount: Int,
        atPercent: Float = 0.25f,
        onProgress: (Float, String) -> Unit
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val count = frameCount.coerceIn(1, 5)
            val mmr = MediaMetadataRetriever()
            val outputs = mutableListOf<File>()
            try {
                mmr.setDataSource(local.absolutePath)
                val durUs = (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L) * 1000L
                val safeDur = durUs.coerceAtLeast(500_000L)
                for (i in 0 until count) {
                    onProgress((i + 1).toFloat() / count, "Extracting image ${i + 1}/$count…")
                    val targetUs = if (count == 1) {
                        (safeDur * atPercent.coerceIn(0f, 0.98f)).toLong()
                    } else {
                        ((safeDur * (i + 1)) / (count + 1)).coerceIn(0L, safeDur)
                    }
                    val frame = mmr.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: mmr.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: continue
                    try {
                        val outFile = fileRepository.uniqueTargetFile(
                            fileRepository.convertedDir,
                            "${base}_frame${i + 1}.jpg"
                        )
                        outFile.outputStream().buffered().use { out ->
                            frame.compress(Bitmap.CompressFormat.JPEG, 92, out)
                        }
                        if (outFile.exists() && outFile.length() > 0L) outputs.add(outFile)
                    } finally {
                        if (!frame.isRecycled) frame.recycle()
                    }
                }
                require(outputs.isNotEmpty()) { "Could not extract any frames from ${source.name}" }
                outputs
            } finally {
                runCatching { mmr.release() }
            }
        }
    }

    suspend fun splitVideo(
        source: ManagedFile,
        parts: Int,
        onProgress: (Float, String) -> Unit
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            val safeParts = parts.coerceIn(2, 4)
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val mmr = MediaMetadataRetriever()
            val durUs = try {
                mmr.setDataSource(local.absolutePath)
                (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
            } finally {
                runCatching { mmr.release() }
            }
            require(durUs >= 1_000_000L) { "Video is too short to split into $safeParts parts" }
            val segUs = durUs / safeParts
            val outputs = mutableListOf<File>()
            for (i in 0 until safeParts) {
                val startUs = i * segUs
                val endUs = if (i == safeParts - 1) Long.MAX_VALUE else (i + 1) * segUs
                val outFile = fileRepository.uniqueTargetFile(
                    fileRepository.convertedDir,
                    "${base}_part${i + 1}.mp4"
                )
                onProgress(i.toFloat() / safeParts, "Creating part ${i + 1}/$safeParts…")
                muxRangeWithAudio(local, outFile, startUs, endUs)
                if (outFile.exists() && outFile.length() > 0L) {
                    outputs.add(outFile)
                }
            }
            require(outputs.isNotEmpty()) { "Could not split ${source.name}" }
            onProgress(1f, "Done")
            outputs
        }
    }

    suspend fun loopVideo(
        source: ManagedFile,
        repeatCount: Int,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val loops = repeatCount.coerceIn(2, 5)
            val local = fileRepository.resolveLocalTempCopy(source)
            val base = source.name.substringBeforeLast('.', source.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_loop${loops}x.mp4")

            val templateExtractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            var started = false
            try {
                templateExtractor.setDataSource(local.absolutePath)
                var videoFmt: MediaFormat? = null
                var audioFmt: MediaFormat? = null
                for (i in 0 until templateExtractor.trackCount) {
                    val f = templateExtractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("video/") && videoFmt == null) videoFmt = f
                    if (mime.startsWith("audio/") && audioFmt == null) audioFmt = f
                }
                require(videoFmt != null) { "No video track found in ${source.name}" }

                muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outVideoTrack = muxer.addTrack(videoFmt)
                val outAudioTrack = audioFmt?.let { runCatching { muxer.addTrack(it) }.getOrNull() } ?: -1
                muxer.start()
                started = true

                val buf = ByteBuffer.allocate(192 * 1024)
                val info = MediaCodec.BufferInfo()
                var globalOffsetUs = 0L

                for (pass in 0 until loops) {
                    onProgress(pass.toFloat() / loops, "Looping pass ${pass + 1}/$loops…")
                    val ex = MediaExtractor()
                    try {
                        ex.setDataSource(local.absolutePath)
                        var srcV = -1
                        var srcA = -1
                        for (t in 0 until ex.trackCount) {
                            val mime = ex.getTrackFormat(t).getString(MediaFormat.KEY_MIME) ?: ""
                            if (mime.startsWith("video/") && srcV < 0) srcV = t
                            if (outAudioTrack >= 0 && mime.startsWith("audio/") && srcA < 0) srcA = t
                        }
                        if (srcV >= 0) ex.selectTrack(srcV)
                        if (srcA >= 0) ex.selectTrack(srcA)

                        var maxPts = 0L
                        while (true) {
                            val track = ex.sampleTrackIndex
                            if (track < 0) break
                            buf.clear()
                            val sz = ex.readSampleData(buf, 0)
                            if (sz < 0) break
                            val pts = ex.sampleTime.coerceAtLeast(0L)
                            if (pts > maxPts) maxPts = pts
                            info.offset = 0
                            info.size = sz
                            info.presentationTimeUs = globalOffsetUs + pts
                            info.flags = extractorSampleFlagsToBufferFlags(ex.sampleFlags)
                            when (track) {
                                srcV -> muxer.writeSampleData(outVideoTrack, buf, info)
                                srcA -> if (outAudioTrack >= 0) muxer.writeSampleData(outAudioTrack, buf, info)
                            }
                            ex.advance()
                        }
                        globalOffsetUs += maxPts + 33_333L
                    } finally {
                        ex.release()
                    }
                }
                onProgress(1f, "Done")
                outFile
            } finally {
                runCatching { templateExtractor.release() }
                if (started) runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
            }
        }
    }

    suspend fun addMusicToVideo(
        videoSource: ManagedFile,
        audioSource: ManagedFile,
        audioStartMs: Long = 0L,
        audioEndMs: Long = Long.MAX_VALUE,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val videoLocal = fileRepository.resolveLocalTempCopy(videoSource)
            val audioLocal = fileRepository.resolveLocalTempCopy(audioSource)
            val base = videoSource.name.substringBeforeLast('.', videoSource.name)
            val outFile = fileRepository.uniqueTargetFile(fileRepository.convertedDir, "${base}_music.mp4")

            val vEx = MediaExtractor()
            val aEx = MediaExtractor()
            var muxer: MediaMuxer? = null
            var started = false
            try {
                vEx.setDataSource(videoLocal.absolutePath)
                aEx.setDataSource(audioLocal.absolutePath)

                var vTrack = -1
                var vFmt: MediaFormat? = null
                var videoDurUs = 0L
                for (i in 0 until vEx.trackCount) {
                    val f = vEx.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("video/")) {
                        vTrack = i
                        vFmt = f
                        if (f.containsKey(MediaFormat.KEY_DURATION)) videoDurUs = f.getLong(MediaFormat.KEY_DURATION)
                        break
                    }
                }
                require(vTrack >= 0 && vFmt != null) { "No video track found in ${videoSource.name}" }

                var aTrack = -1
                var aFmt: MediaFormat? = null
                for (i in 0 until aEx.trackCount) {
                    val f = aEx.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        aTrack = i
                        aFmt = f
                        break
                    }
                }
                require(aTrack >= 0 && aFmt != null) { "No audio track found in ${audioSource.name}" }

                val aMime = aFmt.getString(MediaFormat.KEY_MIME) ?: ""
                muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outV = muxer.addTrack(vFmt)
                val directAudioAdd = if (aMime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                    runCatching { muxer.addTrack(aFmt) }.getOrNull()
                } else null

                if (directAudioAdd != null) {
                    muxer.start()
                    started = true
                    vEx.selectTrack(vTrack)
                    aEx.selectTrack(aTrack)
                    val buf = ByteBuffer.allocate(192 * 1024)
                    val info = MediaCodec.BufferInfo()
                    var maxVPts = 0L
                    onProgress(0.2f, "Copying video track…")
                    while (true) {
                        buf.clear()
                        val sz = vEx.readSampleData(buf, 0)
                        if (sz < 0) break
                        val pts = vEx.sampleTime.coerceAtLeast(0L)
                        if (pts > maxVPts) maxVPts = pts
                        info.offset = 0
                        info.size = sz
                        info.presentationTimeUs = pts
                        info.flags = extractorSampleFlagsToBufferFlags(vEx.sampleFlags)
                        muxer.writeSampleData(outV, buf, info)
                        vEx.advance()
                    }
                    val startUs = (audioStartMs.coerceAtLeast(0L)) * 1000L
                    val userEndUs = if (audioEndMs == Long.MAX_VALUE) Long.MAX_VALUE else (audioEndMs.coerceAtLeast(audioStartMs + 500L)) * 1000L
                    val capUs = if (videoDurUs > 0L) videoDurUs else maxVPts
                    val maxSourceAudioUs = if (userEndUs == Long.MAX_VALUE) {
                        if (capUs > 0L) startUs + capUs else Long.MAX_VALUE
                    } else {
                        minOf(userEndUs, if (capUs > 0L) startUs + capUs else userEndUs)
                    }
                    if (startUs > 0L) {
                        runCatching { aEx.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC) }
                    }
                    onProgress(0.6f, "Adding music track…")
                    while (true) {
                        buf.clear()
                        val sz = aEx.readSampleData(buf, 0)
                        if (sz < 0) break
                        val rawPts = aEx.sampleTime.coerceAtLeast(0L)
                        if (rawPts < startUs) {
                            aEx.advance()
                            continue
                        }
                        if (maxSourceAudioUs != Long.MAX_VALUE && rawPts > maxSourceAudioUs) break
                        val outPts = (rawPts - startUs).coerceAtLeast(0L)
                        if (capUs > 0L && outPts > capUs) break
                        info.offset = 0
                        info.size = sz
                        info.presentationTimeUs = outPts
                        info.flags = extractorSampleFlagsToBufferFlags(aEx.sampleFlags)
                        muxer.writeSampleData(directAudioAdd, buf, info)
                        aEx.advance()
                    }
                } else {
                    // Non-AAC audio (e.g. MP3/OGG/WAV): transcode audio to AAC into temp M4A, then mux cleanly
                    runCatching { muxer.release() }
                    muxer = null
                    val tempAudio = File(fileRepository.convertedDir, "${base}_tmp_aac.m4a")
                    try {
                        onProgress(0.25f, "Preparing audio track…")
                        val startUs = audioStartMs.coerceAtLeast(0L) * 1000L
                        val vCapUs = videoDurUs.takeIf { it > 0L } ?: 180_000_000L
                        val userEndUs = if (audioEndMs == Long.MAX_VALUE) startUs + vCapUs else (audioEndMs.coerceAtLeast(audioStartMs + 500L)) * 1000L
                        val effectiveEndUs = minOf(userEndUs, startUs + vCapUs)
                        transcodeAudioFileToM4a(audioLocal, tempAudio, startUs = startUs, maxDurUs = effectiveEndUs)
                        val a2 = MediaExtractor()
                        try {
                            a2.setDataSource(tempAudio.absolutePath)
                            var tA = -1
                            var fA: MediaFormat? = null
                            for (i in 0 until a2.trackCount) {
                                val f = a2.getTrackFormat(i)
                                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                                    tA = i; fA = f; break
                                }
                            }
                            require(tA >= 0 && fA != null) { "Could not encode music track" }
                            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            val outV2 = muxer.addTrack(vFmt)
                            val outA2 = muxer.addTrack(fA)
                            muxer.start()
                            started = true
                            vEx.selectTrack(vTrack)
                            a2.selectTrack(tA)
                            val buf = ByteBuffer.allocate(192 * 1024)
                            val info = MediaCodec.BufferInfo()
                            var maxVPts = 0L
                            onProgress(0.55f, "Combining video & music…")
                            while (true) {
                                buf.clear()
                                val sz = vEx.readSampleData(buf, 0)
                                if (sz < 0) break
                                val pts = vEx.sampleTime.coerceAtLeast(0L)
                                if (pts > maxVPts) maxVPts = pts
                                info.offset = 0; info.size = sz; info.presentationTimeUs = pts; info.flags = extractorSampleFlagsToBufferFlags(vEx.sampleFlags)
                                muxer.writeSampleData(outV2, buf, info)
                                vEx.advance()
                            }
                            val capUs = if (videoDurUs > 0L) videoDurUs else maxVPts
                            while (true) {
                                buf.clear()
                                val sz = a2.readSampleData(buf, 0)
                                if (sz < 0) break
                                val pts = a2.sampleTime.coerceAtLeast(0L)
                                if (capUs > 0L && pts > capUs) break
                                info.offset = 0; info.size = sz; info.presentationTimeUs = pts; info.flags = extractorSampleFlagsToBufferFlags(a2.sampleFlags)
                                muxer.writeSampleData(outA2, buf, info)
                                a2.advance()
                            }
                        } finally {
                            a2.release()
                        }
                    } finally {
                        tempAudio.delete()
                    }
                }
                onProgress(1f, "Done")
                outFile
            } finally {
                vEx.release()
                aEx.release()
                if (started) runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
            }
        }
    }

    private fun transcodeAudioFileToM4a(src: File, out: File, startUs: Long = 0L, maxDurUs: Long) {
        val ex = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var started = false
        var encTrack = -1
        try {
            ex.setDataSource(src.absolutePath)
            var aIdx = -1
            var inFmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    aIdx = i; inFmt = f; break
                }
            }
            require(aIdx >= 0 && inFmt != null) { "No audio stream found" }
            val mime = inFmt.getString(MediaFormat.KEY_MIME)!!
            ex.selectTrack(aIdx)
            if (startUs > 0L) {
                runCatching { ex.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC) }
            }

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inFmt, null, null, 0)
            decoder.start()

            var sr = if (inFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) inFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (inFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var totalSamples = 0L
            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()

            fun ensureEncoder(rate: Int, chans: Int) {
                if (encoder != null) return
                sr = rate; ch = chans
                val encFmt = MediaFormat.createAudioFormat("audio/mp4a-latm", sr, ch).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
                }
                encoder = MediaCodec.createEncoderByType("audio/mp4a-latm").apply {
                    configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
                muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }

            fun drainEnc(eos: Boolean) {
                val enc = encoder ?: return
                if (eos) {
                    val idx = enc.dequeueInputBuffer(5_000)
                    if (idx >= 0) {
                        enc.queueInputBuffer(idx, 0, 0, (totalSamples * 1_000_000L) / sr.coerceAtLeast(1), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                }
                while (true) {
                    val o = enc.dequeueOutputBuffer(encInfo, if (eos) 5_000 else 0)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !started) {
                        encTrack = muxer!!.addTrack(enc.outputFormat)
                        muxer!!.start()
                        started = true
                    } else if (o >= 0) {
                        val b = enc.getOutputBuffer(o)
                        if (b != null && started && (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && encInfo.size > 0) {
                            b.position(encInfo.offset)
                            b.limit(encInfo.offset + encInfo.size)
                            muxer!!.writeSampleData(encTrack, b, encInfo)
                        }
                        enc.releaseOutputBuffer(o, false)
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    } else break
                }
            }

            var inDone = false
            var outDone = false
            while (!outDone) {
                if (!inDone) {
                    val i = decoder.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val b = decoder.getInputBuffer(i)!!
                        val sz = ex.readSampleData(b, 0)
                        val pts = ex.sampleTime
                        if (sz < 0 || pts > maxDurUs) {
                            decoder.queueInputBuffer(i, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            decoder.queueInputBuffer(i, 0, sz, pts, 0)
                            ex.advance()
                        }
                    }
                }
                val o = decoder.dequeueOutputBuffer(decInfo, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val fmt = decoder.outputFormat
                    ensureEncoder(
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else sr,
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else ch
                    )
                } else if (o >= 0) {
                    ensureEncoder(sr, ch)
                    val outBuf = decoder.getOutputBuffer(o)
                    if (outBuf != null && decInfo.size > 0) {
                        val raw = ByteArray(decInfo.size)
                        outBuf.position(decInfo.offset)
                        outBuf.get(raw, 0, decInfo.size)
                        val enc = encoder!!
                        var off = 0
                        while (off < raw.size) {
                            val idx = enc.dequeueInputBuffer(5_000)
                            if (idx >= 0) {
                                val eb = enc.getInputBuffer(idx)!!
                                eb.clear()
                                val chunk = minOf(raw.size - off, eb.capacity())
                                eb.put(raw, off, chunk)
                                enc.queueInputBuffer(idx, 0, chunk, (totalSamples * 1_000_000L) / sr.coerceAtLeast(1), 0)
                                totalSamples += chunk / (2 * ch.coerceAtLeast(1))
                                off += chunk
                            }
                            drainEnc(false)
                        }
                    }
                    decoder.releaseOutputBuffer(o, false)
                    if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
            drainEnc(true)
        } finally {
            runCatching { decoder?.stop(); decoder?.release() }
            runCatching { encoder?.stop(); encoder?.release() }
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            ex.release()
        }
    }

    private fun muxRangeWithAudio(srcFile: File, outFile: File, startUs: Long, endUs: Long) {
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            ex.setDataSource(srcFile.absolutePath)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val map = HashMap<Int, Int>()
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    val dst = runCatching { muxer.addTrack(f) }.getOrNull() ?: continue
                    map[i] = dst
                    ex.selectTrack(i)
                }
            }
            require(map.isNotEmpty()) { "No supported tracks" }
            if (startUs > 0L) ex.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            muxer.start()
            started = true
            val buf = ByteBuffer.allocate(192 * 1024)
            val info = MediaCodec.BufferInfo()
            var basePts = -1L
            while (true) {
                val t = ex.sampleTrackIndex
                if (t < 0) break
                buf.clear()
                val sz = ex.readSampleData(buf, 0)
                if (sz < 0) break
                val pts = ex.sampleTime
                if (pts > endUs) break
                if (basePts < 0L) basePts = pts
                val dst = map[t] ?: continue
                info.offset = 0
                info.size = sz
                info.presentationTimeUs = (pts - basePts).coerceAtLeast(0L)
                info.flags = extractorSampleFlagsToBufferFlags(ex.sampleFlags)
                muxer.writeSampleData(dst, buf, info)
                ex.advance()
            }
        } finally {
            ex.release()
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun encodeTransformedVideo(
        srcFile: File,
        outFile: File,
        maxDimension: Int,
        bitrate: Int,
        fps: Int,
        maxFrames: Int,
        reverseOrder: Boolean,
        onProgress: (Float, String) -> Unit,
        transform: (Bitmap) -> Bitmap
    ) {
        val mmr = MediaMetadataRetriever()
        val tempVideoOnly = File(outFile.parentFile, "${outFile.nameWithoutExtension}_vtmp.mp4")
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var videoTrack = -1
        var argbBuf: IntArray? = null
        try {
            mmr.setDataSource(srcFile.absolutePath)
            val totalDurUs = ((mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L) * 1000L)
                .coerceAtLeast(500_000L)
            val rotationHint = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val frameCount = ((totalDurUs / 1_000_000.0) * fps).toInt().coerceIn(8, maxFrames)
            val stepUs = totalDurUs / frameCount
            val timestamps = (0 until frameCount).map { i ->
                if (reverseOrder) totalDurUs - (i * stepUs) else i * stepUs
            }

            var outW = 0
            var outH = 0
            val bufInfo = MediaCodec.BufferInfo()
            for (i in timestamps.indices) {
                val tUs = timestamps[i].coerceIn(0L, totalDurUs)
                onProgress(0.1f + 0.78f * (i.toFloat() / frameCount), "Processing frame ${i + 1}/$frameCount…")
                val raw = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: continue
                val processed = transform(raw)
                if (processed !== raw) raw.recycle()

                if (outW == 0) {
                    outW = ((processed.width.coerceAtMost(maxDimension)) / 2) * 2
                    outH = ((processed.height.coerceAtMost(maxDimension)) / 2) * 2
                    outW = outW.coerceAtLeast(16)
                    outH = outH.coerceAtLeast(16)
                    val encFmt = MediaFormat.createVideoFormat("video/avc", outW, outH).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                        setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    }
                    encoder = MediaCodec.createEncoderByType("video/avc").apply {
                        configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        start()
                    }
                    muxer = MediaMuxer(tempVideoOnly.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    if (rotationHint != 0) runCatching { muxer.setOrientationHint(rotationHint) }
                    argbBuf = IntArray(outW * outH)
                }

                val exact = if (processed.width != outW || processed.height != outH) {
                    Bitmap.createScaledBitmap(processed, outW, outH, true).also { processed.recycle() }
                } else processed

                val ptsUs = (i.toLong() * 1_000_000L) / fps
                val enc = encoder!!
                val inIdx = enc.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    MediaCodecSurfaceTranscoder.queueBitmapToVideoEncoder(
                        encoder = enc,
                        inIdx = inIdx,
                        bitmap = exact,
                        width = outW,
                        height = outH,
                        ptsUs = ptsUs,
                        argbScratch = argbBuf!!
                    )
                }
                exact.recycle()

                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(bufInfo, 5_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxerStarted -> {
                            videoTrack = muxer!!.addTrack(enc.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val ob = enc.getOutputBuffer(outIdx)
                            if (ob != null && muxerStarted && (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufInfo.size > 0) {
                                ob.position(bufInfo.offset)
                                ob.limit(bufInfo.offset + bufInfo.size)
                                muxer!!.writeSampleData(videoTrack, ob, bufInfo)
                            }
                            enc.releaseOutputBuffer(outIdx, false)
                        }
                        else -> break
                    }
                }
            }

            val enc = encoder ?: error("No frames decoded from video")
            val eosIdx = enc.dequeueInputBuffer(10_000)
            if (eosIdx >= 0) {
                enc.queueInputBuffer(eosIdx, 0, 0, (frameCount.toLong() * 1_000_000L) / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            while (true) {
                val outIdx = enc.dequeueOutputBuffer(bufInfo, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxerStarted) {
                    videoTrack = muxer!!.addTrack(enc.outputFormat)
                    muxer.start()
                    muxerStarted = true
                } else if (outIdx >= 0) {
                    val ob = enc.getOutputBuffer(outIdx)
                    if (ob != null && muxerStarted && (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufInfo.size > 0) {
                        ob.position(bufInfo.offset)
                        ob.limit(bufInfo.offset + bufInfo.size)
                        muxer!!.writeSampleData(videoTrack, ob, bufInfo)
                    }
                    enc.releaseOutputBuffer(outIdx, false)
                    if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else break
            }
            require(muxerStarted) { "Encoder produced no video output" }
            runCatching { encoder?.stop(); encoder?.release() }
            encoder = null
            if (muxerStarted) runCatching { muxer?.stop() }
            muxerStarted = false
            runCatching { muxer?.release() }
            muxer = null

            // Preserve original audio on forward transformations
            if (reverseOrder || !MediaCodecSurfaceTranscoder.remuxVideoWithOriginalAudio(tempVideoOnly, srcFile, outFile, rotationHint)) {
                tempVideoOnly.copyTo(outFile, overwrite = true)
            }
            onProgress(1f, "Done")
        } finally {
            runCatching { encoder?.stop(); encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            tempVideoOnly.delete()
            runCatching { mmr.release() }
        }
    }

    private fun cropAndScale(src: Bitmap, targetAspect: Float?, maxDim: Int): Bitmap {
        var working = src
        if (targetAspect != null && targetAspect > 0f) {
            val curAspect = src.width.toFloat() / src.height.toFloat().coerceAtLeast(1f)
            val (cropW, cropH) = if (curAspect > targetAspect) {
                (src.height * targetAspect).toInt() to src.height
            } else {
                src.width to (src.width / targetAspect).toInt()
            }
            val x = ((src.width - cropW) / 2).coerceAtLeast(0)
            val y = ((src.height - cropH) / 2).coerceAtLeast(0)
            working = Bitmap.createBitmap(src, x, y, cropW.coerceAtLeast(2), cropH.coerceAtLeast(2))
        }
        val scaled = scaleDown(working, maxDim)
        if (working !== src && working !== scaled) working.recycle()
        return scaled
    }

    private fun scaleDown(bmp: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(bmp.width, bmp.height)
        if (longest <= maxDim) return bmp
        val ratio = maxDim.toFloat() / longest.toFloat()
        val w = (bmp.width * ratio).toInt().coerceAtLeast(2)
        val h = (bmp.height * ratio).toInt().coerceAtLeast(2)
        return Bitmap.createScaledBitmap(bmp, w, h, true)
    }

    private fun applyFastBoxBlur(src: Bitmap, scaleFactor: Float): Bitmap {
        val sw = (src.width * scaleFactor).toInt().coerceAtLeast(8)
        val sh = (src.height * scaleFactor).toInt().coerceAtLeast(8)
        val tiny = Bitmap.createScaledBitmap(src, sw, sh, true)
        val out = Bitmap.createScaledBitmap(tiny, src.width, src.height, true)
        if (tiny !== out) tiny.recycle()
        return out
    }

    private fun applyColorMatrix(src: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun applyFlipRotate(src: Bitmap, option: VideoFlipRotateOption): Bitmap {
        val m = Matrix()
        val cx = src.width / 2f
        val cy = src.height / 2f
        if (option.flipH || option.flipV) {
            m.postScale(if (option.flipH) -1f else 1f, if (option.flipV) -1f else 1f, cx, cy)
        }
        if (option.degrees != 0f) {
            m.postRotate(option.degrees)
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun colorMatrixForPreset(preset: VideoFilterPreset): ColorMatrix {
        return when (preset) {
            VideoFilterPreset.VIVID -> ColorMatrix().apply { setSaturation(1.55f) }
            VideoFilterPreset.BLACK_WHITE -> ColorMatrix().apply { setSaturation(0f) }
            VideoFilterPreset.WARM -> ColorMatrix(
                floatArrayOf(
                    1.12f, 0f, 0f, 0f, 12f,
                    0f, 1.02f, 0f, 0f, 4f,
                    0f, 0f, 0.88f, 0f, -8f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            VideoFilterPreset.COOL -> ColorMatrix(
                floatArrayOf(
                    0.90f, 0f, 0f, 0f, -8f,
                    0f, 1.00f, 0f, 0f, 4f,
                    0f, 0f, 1.15f, 0f, 14f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            VideoFilterPreset.VINTAGE -> ColorMatrix(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            VideoFilterPreset.DRAMATIC -> buildAdjustMatrix(brightness = -0.06f, contrast = 1.38f, saturation = 0.82f)
        }
    }

    private fun buildAdjustMatrix(brightness: Float, contrast: Float, saturation: Float): ColorMatrix {
        val c = contrast.coerceIn(0.5f, 2.0f)
        val t = (1f - c) * 128f + brightness.coerceIn(-0.4f, 0.4f) * 255f
        val sat = ColorMatrix().apply { setSaturation(saturation.coerceIn(0f, 2.2f)) }
        val bc = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        sat.postConcat(bc)
        return sat
    }

    private fun fillNv21(bmp: Bitmap, width: Int, height: Int, argb: IntArray, yuv: ByteArray) {
        bmp.getPixels(argb, 0, width, 0, 0, width, height)
        var yIndex = 0
        var uvIndex = width * height
        for (j in 0 until height) {
            for (i in 0 until width) {
                val p = argb[j * width + i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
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
    }
}
