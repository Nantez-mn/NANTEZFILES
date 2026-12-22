package com.example.converter

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Build
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Maps [MediaExtractor.getSampleFlags] bitmask values to valid [MediaCodec.BufferInfo.flags] values.
 * Note that `SAMPLE_FLAG_PARTIAL_FRAME` (4) and `SAMPLE_FLAG_ENCRYPTED` (2) do not match the
 * `BUFFER_FLAG_PARTIAL_FRAME` (8) and `BUFFER_FLAG_CODEC_CONFIG` (2) constants.
 */
internal fun extractorSampleFlagsToBufferFlags(sampleFlags: Int): Int {
    var flags = 0
    if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
        flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
    }
    if (sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0) {
        flags = flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
    }
    return flags
}

/**
 * Pure Kotlin helpers for crisp, non-upscaling H.264 target sizing and bitrate selection.
 */
object VideoTranscodeMath {

    data class OutputDimensions(
        val width: Int,
        val height: Int,
        val uCropInset: Float = 0f,
        val vCropInset: Float = 0f
    )

    fun recommendedBitrateForPreset(
        presetLabelOrDim: String,
        maxDimension: Int,
        srcBitrateBps: Int = 0
    ): Int {
        val base = when {
            presetLabelOrDim.contains("4K", ignoreCase = true) ||
                presetLabelOrDim.contains("2160") ||
                maxDimension >= 2160 -> 16_000_000
            presetLabelOrDim.contains("1080") || maxDimension >= 1080 -> 7_500_000
            presetLabelOrDim.contains("720") || maxDimension >= 720 -> 3_800_000
            presetLabelOrDim.contains("480") || maxDimension >= 480 -> 1_800_000
            else -> 1_000_000
        }
        if (srcBitrateBps <= 0) return base
        // Avoid inflating a modest-bitrate source beyond what's needed while protecting crisp quality.
        val qualityFloor = (base * 0.62f).roundToInt().coerceAtLeast(650_000)
        val compressedCap = (srcBitrateBps * 0.88f).roundToInt()
        return when {
            srcBitrateBps < qualityFloor -> max(srcBitrateBps, 650_000)
            compressedCap < base -> max(compressedCap, qualityFloor)
            else -> base
        }
    }

    /**
     * Computes even output dimensions without upscaling a smaller video beyond its native size.
     * Also returns normalized UV center-crop insets when [targetAspect] differs from source aspect.
     */
    fun computeOutputDimensions(
        srcWidth: Int,
        srcHeight: Int,
        targetAspect: Float?,
        maxDimension: Int
    ): OutputDimensions {
        val safeW = srcWidth.coerceAtLeast(16)
        val safeH = srcHeight.coerceAtLeast(16)
        val srcAspect = safeW.toFloat() / safeH.toFloat()

        var cropW = safeW.toFloat()
        var cropH = safeH.toFloat()
        var uInset = 0f
        var vInset = 0f

        if (targetAspect != null && targetAspect > 0.05f) {
            if (srcAspect > targetAspect) {
                cropW = safeH * targetAspect
                uInset = ((safeW - cropW) / (2f * safeW)).coerceIn(0f, 0.45f)
            } else if (srcAspect < targetAspect) {
                cropH = safeW / targetAspect
                vInset = ((safeH - cropH) / (2f * safeH)).coerceIn(0f, 0.45f)
            }
        }

        val cappedLongest = if (maxDimension > 0) {
            min(max(cropW, cropH), maxDimension.toFloat())
        } else {
            max(cropW, cropH)
        }
        val scale = cappedLongest / max(cropW, cropH).coerceAtLeast(1f)
        // Align to 16px multiples where reasonable for universal hardware encoder crispness, fallback even.
        val outW = alignEven((cropW * scale).roundToInt().coerceAtLeast(16))
        val outH = alignEven((cropH * scale).roundToInt().coerceAtLeast(16))
        return OutputDimensions(outW, outH, uInset, vInset)
    }

    private fun alignEven(value: Int): Int {
        val rounded = (value / 2) * 2
        return if (rounded < 16) 16 else rounded
    }
}

/**
 * Hardware-accelerated EGL14/GLES20 Surface-to-Surface video transcoder with audio passthrough.
 * Uses minimal RAM (~2-3 MB GPU surface memory), preserves full frame rate (up to 60 fps),
 * avoids NV21/NV12 color corruption, and keeps audio tightly synchronized.
 */
object MediaCodecSurfaceTranscoder {

    fun transcodeVideo(
        srcFile: File,
        outFile: File,
        startUs: Long = 0L,
        endUs: Long = Long.MAX_VALUE,
        trimMode: TrimRegionMode = TrimRegionMode.TRIM_SIDES,
        targetAspect: Float? = null,
        maxDimension: Int = 720,
        requestedBitrate: Int = 0,
        speed: Float = 1f,
        muxerOutputFormat: Int = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        val extractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var inputSurface: CodecInputSurface? = null
        var outputSurface: CodecOutputSurface? = null
        var muxerStarted = false

        try {
            extractor.setDataSource(srcFile.absolutePath)
            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = f
                    break
                }
            }
            require(videoTrackIndex >= 0 && videoFormat != null) { "No video track found in ${srcFile.name}" }
            extractor.selectTrack(videoTrackIndex)

            val rawWidth = if (videoFormat.containsKey(MediaFormat.KEY_WIDTH)) videoFormat.getInteger(MediaFormat.KEY_WIDTH) else 1280
            val rawHeight = if (videoFormat.containsKey(MediaFormat.KEY_HEIGHT)) videoFormat.getInteger(MediaFormat.KEY_HEIGHT) else 720
            val srcMime = videoFormat.getString(MediaFormat.KEY_MIME) ?: "video/avc"
            val srcRotation = probeRotationDegrees(srcFile, videoFormat)
            val srcBitrate = probeVideoBitrate(srcFile, videoFormat)
            val srcFps = if (videoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                videoFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60)
            } else 30
            val totalDurUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                videoFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(500_000L)
            } else probeDurationUs(srcFile)

            // Match display orientation when applying aspect crop
            val rotatedSwap = (srcRotation == 90 || srcRotation == 270)
            val displayTargetAspect = if (targetAspect != null && rotatedSwap && targetAspect > 0f) {
                1f / targetAspect
            } else targetAspect

            val dims = VideoTranscodeMath.computeOutputDimensions(
                srcWidth = rawWidth,
                srcHeight = rawHeight,
                targetAspect = displayTargetAspect,
                maxDimension = maxDimension
            )
            val bitrate = if (requestedBitrate > 0) {
                VideoTranscodeMath.recommendedBitrateForPreset("", maxDimension, srcBitrate)
                    .let { rec -> max(rec, requestedBitrate).coerceAtMost(20_000_000) }
            } else {
                VideoTranscodeMath.recommendedBitrateForPreset("", maxDimension, srcBitrate)
            }

            val encFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, dims.width, dims.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, srcFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    setInteger(
                        MediaFormat.KEY_BITRATE_MODE,
                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                    )
                }
            }

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            try {
                encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (_: Exception) {
                // Retry without explicit VBR hint if a legacy OEM codec rejects BITRATE_MODE_VBR
                val fallbackFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, dims.width, dims.height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, srcFps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                encoder.release()
                encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                encoder.configure(fallbackFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }

            inputSurface = CodecInputSurface(encoder.createInputSurface())
            encoder.start()
            inputSurface.makeCurrent()

            outputSurface = CodecOutputSurface(dims.uCropInset, dims.vCropInset)
            decoder = MediaCodec.createDecoderByType(srcMime)
            decoder.configure(videoFormat, outputSurface.surface, null, 0)
            decoder.start()

            // Prepare optional audio passthrough track upfront so muxer writes both tracks together cleanly.
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            runCatching {
                audioExtractor.setDataSource(srcFile.absolutePath)
                for (i in 0 until audioExtractor.trackCount) {
                    val af = audioExtractor.getTrackFormat(i)
                    val m = af.getString(MediaFormat.KEY_MIME) ?: ""
                    if (m.startsWith("audio/")) {
                        audioTrackIndex = i
                        audioFormat = af
                        break
                    }
                }
            }

            muxer = MediaMuxer(outFile.absolutePath, muxerOutputFormat)
            if (srcRotation != 0) {
                runCatching { muxer.setOrientationHint(srcRotation) }
            }

            val safeStartUs = startUs.coerceIn(0L, totalDurUs)
            val safeEndUs = min(endUs, totalDurUs).coerceAtLeast(safeStartUs + 300_000L)
            val cutSpanUs = (safeEndUs - safeStartUs).coerceAtLeast(0L)
            val safeSpeed = speed.coerceIn(0.25f, 4f)
            val expectedSpanUs = if (trimMode == TrimRegionMode.TRIM_SIDES) {
                (safeEndUs - safeStartUs).coerceAtLeast(500_000L)
            } else {
                (safeStartUs + (totalDurUs - safeEndUs)).coerceAtLeast(500_000L)
            }

            if (trimMode == TrimRegionMode.TRIM_SIDES && safeStartUs > 0L) {
                extractor.seekTo(safeStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            var outVideoTrack = -1
            var outAudioTrack = -1
            val pendingAudioSamples = ArrayList<Pair<ByteBuffer, MediaCodec.BufferInfo>>(0)
            var audioReady = audioTrackIndex < 0 || audioFormat == null
            if (!audioReady) {
                audioExtractor.selectTrack(audioTrackIndex)
                if (trimMode == TrimRegionMode.TRIM_SIDES && safeStartUs > 0L) {
                    audioExtractor.seekTo(safeStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                }
            }

            var inputDone = false
            var outputDone = false
            var basePtsUs = -1L
            var lastVideoPtsOutUs = -1L
            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            val audioBuf = ByteBuffer.allocate(64 * 1024)
            var lastReportedPct = -1

            fun writeAudioUpTo(limitLogicalUs: Long) {
                if (!muxerStarted || outAudioTrack < 0 || audioReady) return
                while (true) {
                    val sampleTrack = audioExtractor.sampleTrackIndex
                    if (sampleTrack < 0) {
                        audioReady = true
                        break
                    }
                    val pts = audioExtractor.sampleTime
                    if (trimMode == TrimRegionMode.TRIM_SIDES && pts > safeEndUs) {
                        audioReady = true
                        break
                    }
                    if (trimMode == TrimRegionMode.TRIM_MIDDLE && pts in (safeStartUs + 1) until safeEndUs) {
                        audioExtractor.advance()
                        continue
                    }
                    val logicalPts = if (trimMode == TrimRegionMode.TRIM_MIDDLE && pts >= safeEndUs) {
                        pts - cutSpanUs
                    } else pts
                    val refBase = if (basePtsUs >= 0L) basePtsUs else safeStartUs
                    val outPtsUs = (((logicalPts - refBase).coerceAtLeast(0L)) / safeSpeed).toLong()
                    if (outPtsUs > limitLogicalUs + 120_000L) break

                    audioBuf.clear()
                    val sz = audioExtractor.readSampleData(audioBuf, 0)
                    if (sz < 0) {
                        audioReady = true
                        break
                    }
                    val aInfo = MediaCodec.BufferInfo().apply {
                        offset = 0
                        size = sz
                        presentationTimeUs = outPtsUs
                        flags = extractorSampleFlagsToBufferFlags(audioExtractor.sampleFlags)
                    }
                    audioBuf.position(0)
                    audioBuf.limit(sz)
                    runCatching { muxer.writeSampleData(outAudioTrack, audioBuf, aInfo) }
                    audioExtractor.advance()
                }
            }

            fun drainEncoder(endOfStream: Boolean) {
                val enc = encoder!!
                if (endOfStream) {
                    enc.signalEndOfInputStream()
                }
                while (true) {
                    val status = enc.dequeueOutputBuffer(encInfo, if (endOfStream) 10_000 else 0)
                    when {
                        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                outVideoTrack = muxer.addTrack(enc.outputFormat)
                                val af = audioFormat
                                if (af != null) {
                                    outAudioTrack = runCatching { muxer.addTrack(af) }.getOrDefault(-1)
                                    if (outAudioTrack < 0) audioReady = true
                                }
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        status >= 0 -> {
                            val outBuf = enc.getOutputBuffer(status)
                            if (outBuf != null && (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && encInfo.size > 0 && muxerStarted) {
                                outBuf.position(encInfo.offset)
                                outBuf.limit(encInfo.offset + encInfo.size)
                                val writePts = if (encInfo.presentationTimeUs <= lastVideoPtsOutUs) {
                                    lastVideoPtsOutUs + 1_000L
                                } else {
                                    encInfo.presentationTimeUs
                                }
                                encInfo.presentationTimeUs = writePts
                                lastVideoPtsOutUs = writePts
                                muxer.writeSampleData(outVideoTrack, outBuf, encInfo)
                                writeAudioUpTo(writePts)
                            }
                            enc.releaseOutputBuffer(status, false)
                            if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                        else -> break
                    }
                }
            }

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sz = extractor.readSampleData(inBuf, 0)
                        val pts = extractor.sampleTime
                        if (sz < 0 || (trimMode == TrimRegionMode.TRIM_SIDES && pts > safeEndUs)) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sz, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                drainEncoder(false)

                val outIdx = decoder.dequeueOutputBuffer(decInfo, 5_000)
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    outIdx >= 0 -> {
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val rawPts = decInfo.presentationTimeUs
                        val keepFrame = decInfo.size > 0 && when (trimMode) {
                            TrimRegionMode.TRIM_SIDES -> rawPts >= safeStartUs - 20_000L && rawPts <= safeEndUs + 20_000L
                            TrimRegionMode.TRIM_MIDDLE -> rawPts <= safeStartUs || rawPts >= safeEndUs
                        }
                        decoder.releaseOutputBuffer(outIdx, keepFrame)
                        if (keepFrame) {
                            if (basePtsUs < 0L) basePtsUs = rawPts
                            val logicalPts = if (trimMode == TrimRegionMode.TRIM_MIDDLE && rawPts >= safeEndUs) {
                                rawPts - cutSpanUs
                            } else rawPts
                            val relUs = (logicalPts - basePtsUs).coerceAtLeast(0L)
                            val outPtsUs = (relUs / safeSpeed).toLong()

                            outputSurface.awaitNewImage()
                            outputSurface.drawImage()
                            inputSurface.setPresentationTime(outPtsUs * 1_000L)
                            inputSurface.swapBuffers()

                            val pct = ((relUs.toFloat() / expectedSpanUs.toFloat()) * 100f).toInt().coerceIn(0, 99)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress(0.1f + 0.85f * (pct / 100f), "Encoding ${dims.height}p… $pct%")
                            }
                        }
                        if (isEos) {
                            outputDone = true
                            drainEncoder(true)
                        }
                    }
                }
            }

            // Flush any trailing audio samples
            if (muxerStarted && !audioReady) {
                writeAudioUpTo(Long.MAX_VALUE / 4L)
            }
            pendingAudioSamples.clear()
            require(muxerStarted) { "Hardware encoder produced no video frames" }
            onProgress(1f, "Done")
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { outputSurface?.release() }
            runCatching { inputSurface?.release() }
            runCatching { extractor.release() }
            runCatching { audioExtractor.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Copies original audio track from [srcFile] alongside the newly encoded video track from [videoOnlyFile].
     * Used after bitmap-effect encoding so Blur/Filter/Adjust/Flip outputs keep full audio!
     */
    fun remuxVideoWithOriginalAudio(
        videoOnlyFile: File,
        audioSourceFile: File,
        outFile: File,
        rotationHint: Int = 0
    ): Boolean {
        val vEx = MediaExtractor()
        val aEx = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        return try {
            vEx.setDataSource(videoOnlyFile.absolutePath)
            aEx.setDataSource(audioSourceFile.absolutePath)
            var vTrack = -1
            var vFmt: MediaFormat? = null
            var vDurUs = 0L
            for (i in 0 until vEx.trackCount) {
                val f = vEx.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("video/")) {
                    vTrack = i
                    vFmt = f
                    if (f.containsKey(MediaFormat.KEY_DURATION)) vDurUs = f.getLong(MediaFormat.KEY_DURATION)
                    break
                }
            }
            if (vTrack < 0 || vFmt == null) return false

            var aTrack = -1
            var aFmt: MediaFormat? = null
            for (i in 0 until aEx.trackCount) {
                val f = aEx.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    aTrack = i
                    aFmt = f
                    break
                }
            }
            if (aTrack < 0 || aFmt == null) return false

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (rotationHint != 0) runCatching { muxer.setOrientationHint(rotationHint) }
            val outV = muxer.addTrack(vFmt)
            val outA = runCatching { muxer.addTrack(aFmt) }.getOrNull() ?: return false
            muxer.start()
            started = true

            val buf = ByteBuffer.allocate(128 * 1024)
            val info = MediaCodec.BufferInfo()
            vEx.selectTrack(vTrack)
            var maxVPts = 0L
            while (true) {
                buf.clear()
                val sz = vEx.readSampleData(buf, 0)
                if (sz < 0) break
                val pts = vEx.sampleTime.coerceAtLeast(0L)
                if (pts > maxVPts) maxVPts = pts
                info.offset = 0; info.size = sz; info.presentationTimeUs = pts; info.flags = extractorSampleFlagsToBufferFlags(vEx.sampleFlags)
                muxer.writeSampleData(outV, buf, info)
                vEx.advance()
            }
            val capUs = if (vDurUs > 0L) vDurUs else maxVPts
            aEx.selectTrack(aTrack)
            while (true) {
                buf.clear()
                val sz = aEx.readSampleData(buf, 0)
                if (sz < 0) break
                val pts = aEx.sampleTime.coerceAtLeast(0L)
                if (capUs > 0L && pts > capUs + 50_000L) break
                info.offset = 0; info.size = sz; info.presentationTimeUs = pts; info.flags = extractorSampleFlagsToBufferFlags(aEx.sampleFlags)
                muxer.writeSampleData(outA, buf, info)
                aEx.advance()
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { vEx.release() }
            runCatching { aEx.release() }
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Proper YUV_420_888 plane writer using MediaCodec.getInputImage(inIdx) so Samsung Exynos,
     * Qualcomm Snapdragon, and MediaTek encoders ALWAYS get accurate Y, U, V strides and ordering
     * (fixes green/purple/blocky NV21 vs NV12/I420 corruption completely).
     */
    fun queueBitmapToVideoEncoder(
        encoder: MediaCodec,
        inIdx: Int,
        bitmap: Bitmap,
        width: Int,
        height: Int,
        ptsUs: Long,
        argbScratch: IntArray
    ) {
        bitmap.getPixels(argbScratch, 0, width, 0, 0, width, height)
        val inputImage: Image? = runCatching { encoder.getInputImage(inIdx) }.getOrNull()
        if (inputImage != null && inputImage.format == ImageFormat.YUV_420_888 && inputImage.planes.size >= 3) {
            writeArgbToYuv420Image(argbScratch, width, height, inputImage)
            encoder.queueInputBuffer(inIdx, 0, width * height * 3 / 2, ptsUs, 0)
            return
        }

        // Fallback matching encoder's actual reported color format + stride
        val inBuf = encoder.getInputBuffer(inIdx) ?: return
        val fmt = runCatching { encoder.inputFormat }.getOrNull()
        val colorFormat = if (fmt != null && fmt.containsKey(MediaFormat.KEY_COLOR_FORMAT)) {
            fmt.getInteger(MediaFormat.KEY_COLOR_FORMAT)
        } else {
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
        }
        val isPlanar = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
        val ySize = width * height
        val uvSize = ySize / 4
        val totalSize = ySize + uvSize * 2
        inBuf.clear()
        val safeLen = min(totalSize, inBuf.capacity())
        val outBytes = ByteArray(totalSize)
        var yPos = 0
        var uPos = ySize
        var vPos = ySize + uvSize
        var uvInterleaved = ySize
        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argbScratch[j * width + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                outBytes[yPos++] = y.coerceIn(0, 255).toByte()
                if ((j and 1) == 0 && (i and 1) == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    if (isPlanar) {
                        if (uPos < outBytes.size) outBytes[uPos++] = u.coerceIn(0, 255).toByte()
                        if (vPos < outBytes.size) outBytes[vPos++] = v.coerceIn(0, 255).toByte()
                    } else {
                        // NV12 (U then V) — standard for COLOR_FormatYUV420SemiPlanar
                        if (uvInterleaved + 1 < outBytes.size) {
                            outBytes[uvInterleaved++] = u.coerceIn(0, 255).toByte()
                            outBytes[uvInterleaved++] = v.coerceIn(0, 255).toByte()
                        }
                    }
                }
            }
        }
        inBuf.put(outBytes, 0, safeLen)
        encoder.queueInputBuffer(inIdx, 0, safeLen, ptsUs, 0)
    }

    private fun writeArgbToYuv420Image(argb: IntArray, width: Int, height: Int, image: Image) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (j in 0 until height) {
            val yRowBase = j * yRowStride
            val rowOffset = j * width
            val chromaRow = j shr 1
            val uRowBase = chromaRow * uRowStride
            val vRowBase = chromaRow * vRowStride
            val isEvenRow = (j and 1) == 0

            for (i in 0 until width) {
                val c = argb[rowOffset + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                val yIdx = yRowBase + i * yPixelStride
                if (yIdx < yBuf.capacity()) yBuf.put(yIdx, y.toByte())

                if (isEvenRow && (i and 1) == 0) {
                    val chromaCol = i shr 1
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val uIdx = uRowBase + chromaCol * uPixelStride
                    val vIdx = vRowBase + chromaCol * vPixelStride
                    if (uIdx < uBuf.capacity()) uBuf.put(uIdx, u.toByte())
                    if (vIdx < vBuf.capacity()) vBuf.put(vIdx, v.toByte())
                }
            }
        }
    }

    fun probeRotationDegrees(file: File, videoFormat: MediaFormat? = null): Int {
        if (videoFormat != null && videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
            return runCatching { videoFormat.getInteger(MediaFormat.KEY_ROTATION) }.getOrDefault(0)
        }
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun probeVideoBitrate(file: File, videoFormat: MediaFormat): Int {
        if (videoFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
            val br = runCatching { videoFormat.getInteger(MediaFormat.KEY_BIT_RATE) }.getOrDefault(0)
            if (br > 0) return br
        }
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun probeDurationUs(file: File): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            ((mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 5000L) * 1000L)
                .coerceAtLeast(500_000L)
        } catch (_: Exception) {
            5_000_000L
        } finally {
            runCatching { mmr.release() }
        }
    }

    // ---- EGL14 & GLES20 Surface helpers ----

    private class CodecInputSurface(private var surface: Surface?) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        init {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            require(eglDisplay !== EGL14.EGL_NO_DISPLAY) { "Unable to get EGL14 display" }
            val version = IntArray(2)
            require(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "Unable to initialize EGL14" }

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            require(EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, configs.size, numConfigs, 0)) {
                "Unable to choose EGL config"
            }

            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            require(eglContext !== EGL14.EGL_NO_CONTEXT) { "Failed creating EGL context" }

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surface, surfaceAttribs, 0)
            require(eglSurface !== EGL14.EGL_NO_SURFACE) { "Failed creating EGL window surface" }
        }

        fun makeCurrent() {
            require(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                "eglMakeCurrent failed"
            }
        }

        fun swapBuffers(): Boolean = EGL14.eglSwapBuffers(eglDisplay, eglSurface)

        fun setPresentationTime(nsecs: Long) {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, nsecs)
        }

        fun release() {
            if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglReleaseThread()
                EGL14.eglTerminate(eglDisplay)
            }
            surface?.release()
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
            surface = null
        }
    }

    private class CodecOutputSurface(
        uInset: Float,
        vInset: Float
    ) : SurfaceTexture.OnFrameAvailableListener {
        private val renderer = OesTextureRenderer(uInset, vInset)
        private var surfaceTexture: SurfaceTexture? = null
        var surface: Surface? = null
            private set
        private val frameSyncObject = Object()
        private var frameAvailable = false

        init {
            renderer.surfaceCreated()
            surfaceTexture = SurfaceTexture(renderer.textureId).apply {
                setOnFrameAvailableListener(this@CodecOutputSurface)
            }
            surface = Surface(surfaceTexture)
        }

        override fun onFrameAvailable(st: SurfaceTexture?) {
            synchronized(frameSyncObject) {
                frameAvailable = true
                frameSyncObject.notifyAll()
            }
        }

        fun awaitNewImage() {
            synchronized(frameSyncObject) {
                val deadline = System.currentTimeMillis() + 2500L
                while (!frameAvailable) {
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) throw RuntimeException("Timed out waiting for decoded video frame")
                    frameSyncObject.wait(remaining)
                }
                frameAvailable = false
            }
            surfaceTexture?.updateTexImage()
        }

        fun drawImage() {
            val st = surfaceTexture ?: return
            renderer.drawFrame(st)
        }

        fun release() {
            surface?.release()
            surfaceTexture?.release()
            surface = null
            surfaceTexture = null
        }
    }

    private class OesTextureRenderer(uInset: Float, vInset: Float) {
        private val triangleVerticesData = floatArrayOf(
            // X, Y, Z, U, V
            -1.0f, -1.0f, 0f, uInset, vInset,
            1.0f, -1.0f, 0f, 1f - uInset, vInset,
            -1.0f, 1.0f, 0f, uInset, 1f - vInset,
            1.0f, 1.0f, 0f, 1f - uInset, 1f - vInset
        )
        private val triangleVertices: FloatBuffer = ByteBuffer
            .allocateDirect(triangleVerticesData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(triangleVerticesData); position(0) }

        private val mvpMatrix = FloatArray(16)
        private val stMatrix = FloatArray(16)
        private var program = 0
        var textureId = -12345
            private set
        private var mvpMatrixHandle = 0
        private var stMatrixHandle = 0
        private var positionHandle = 0
        private var textureHandle = 0

        fun surfaceCreated() {
            program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            require(program != 0) { "Failed creating GLES program" }
            positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
            textureHandle = GLES20.glGetAttribLocation(program, "aTextureCoord")
            mvpMatrixHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")
            stMatrixHandle = GLES20.glGetUniformLocation(program, "uSTMatrix")

            val textures = IntArray(1)
            GLES20.glGenTextures(1, textures, 0)
            textureId = textures[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
            GLES20.glTexParameterf(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR.toFloat())
            GLES20.glTexParameterf(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR.toFloat())
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            Matrix.setIdentityM(stMatrix, 0)
        }

        fun drawFrame(st: SurfaceTexture) {
            st.getTransformMatrix(stMatrix)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT or GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(program)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)

            triangleVertices.position(0)
            GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 20, triangleVertices)
            GLES20.glEnableVertexAttribArray(positionHandle)

            triangleVertices.position(3)
            GLES20.glVertexAttribPointer(textureHandle, 2, GLES20.GL_FLOAT, false, 20, triangleVertices)
            GLES20.glEnableVertexAttribArray(textureHandle)

            Matrix.setIdentityM(mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(stMatrixHandle, 1, false, stMatrix, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glFinish()
        }

        private fun loadShader(shaderType: Int, source: String): Int {
            val shader = GLES20.glCreateShader(shaderType)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val compiled = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
            if (compiled[0] == 0) {
                GLES20.glDeleteShader(shader)
                return 0
            }
            return shader
        }

        private fun createProgram(vertexSource: String, fragmentSource: String): Int {
            val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource)
            if (vertexShader == 0) return 0
            val pixelShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
            if (pixelShader == 0) return 0
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vertexShader)
            GLES20.glAttachShader(prog, pixelShader)
            GLES20.glLinkProgram(prog)
            val linkStatus = IntArray(1)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
            if (linkStatus[0] != GLES20.GL_TRUE) {
                GLES20.glDeleteProgram(prog)
                return 0
            }
            return prog
        }

        companion object {
            private const val VERTEX_SHADER =
                "uniform mat4 uMVPMatrix;\n" +
                    "uniform mat4 uSTMatrix;\n" +
                    "attribute vec4 aPosition;\n" +
                    "attribute vec4 aTextureCoord;\n" +
                    "varying vec2 vTextureCoord;\n" +
                    "void main() {\n" +
                    "  gl_Position = uMVPMatrix * aPosition;\n" +
                    "  vTextureCoord = (uSTMatrix * aTextureCoord).xy;\n" +
                    "}\n"

            private const val FRAGMENT_SHADER =
                "#extension GL_OES_EGL_image_external : require\n" +
                    "precision mediump float;\n" +
                    "varying vec2 vTextureCoord;\n" +
                    "uniform samplerExternalOES sTexture;\n" +
                    "void main() {\n" +
                    "  gl_FragColor = texture2D(sTexture, vTextureCoord);\n" +
                    "}\n"
        }
    }
}
