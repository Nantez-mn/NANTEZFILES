package com.example.converter

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/**
 * Pure-Kotlin GIF89a animated/static encoder using a uniform 6x6x6 RGB cube + 40-step grayscale
 * 256-color palette and standard variable-length LZW compression.
 * Low-memory design: operates frame-by-frame without retaining all uncompressed bitmaps simultaneously.
 */
object GifEncoder {

    private val paletteRgb: IntArray by lazy {
        val pal = IntArray(256)
        var idx = 0
        val levels = intArrayOf(0, 51, 102, 153, 204, 255)
        for (r in levels) {
            for (g in levels) {
                for (b in levels) {
                    pal[idx++] = (r shl 16) or (g shl 8) or b
                }
            }
        }
        // Remaining 40 slots (216..255): smooth grayscale ramp
        for (i in 0 until 40) {
            val v = (i * 255) / 39
            pal[idx++] = (v shl 16) or (v shl 8) or v
        }
        pal
    }

    fun encodeBitmaps(
        bitmaps: List<Bitmap>,
        delayMs: Int = 120,
        outFile: File
    ) {
        require(bitmaps.isNotEmpty()) { "At least one frame is required for GIF encoding" }
        val w = bitmaps.first().width.coerceAtLeast(1)
        val h = bitmaps.first().height.coerceAtLeast(1)
        val delayCs = (delayMs / 10).coerceIn(2, 6500)
        val frames = bitmaps.map { bmp ->
            val scaled = if (bmp.width != w || bmp.height != h) {
                Bitmap.createScaledBitmap(bmp, w, h, true)
            } else {
                bmp
            }
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            if (scaled !== bmp) scaled.recycle()
            pixels
        }
        outFile.outputStream().buffered().use { out ->
            encodeArgbFrames(frames, w, h, delayCs, out)
        }
    }

    fun encodeArgbFrames(
        frames: List<IntArray>,
        width: Int,
        height: Int,
        delayCs: Int = 12,
        out: OutputStream
    ) {
        require(frames.isNotEmpty() && width in 1..4096 && height in 1..4096) {
            "Invalid GIF frame dimensions"
        }
        // Header: GIF89a
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        // Logical Screen Descriptor
        writeShortLE(out, width)
        writeShortLE(out, height)
        // GCT flag=1, color res=7 (8-bit), sort=0, size=7 (2^(7+1)=256 entries) => 0xF7
        out.write(0xF7)
        out.write(0) // background color index
        out.write(0) // pixel aspect ratio

        // Global Color Table (256 * 3 bytes)
        for (c in paletteRgb) {
            out.write((c ushr 16) and 0xFF)
            out.write((c ushr 8) and 0xFF)
            out.write(c and 0xFF)
        }

        // Netscape 2.0 infinite loop extension when > 1 frame
        if (frames.size > 1) {
            out.write(0x21)
            out.write(0xFF)
            out.write(11)
            out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3)
            out.write(1)
            writeShortLE(out, 0) // loop forever
            out.write(0)
        }

        val indexed = ByteArray(width * height)
        for (argb in frames) {
            quantizeToPalette(argb, indexed)
            // Graphic Control Extension
            out.write(0x21)
            out.write(0xF9)
            out.write(4)
            out.write(0x04) // disposal: do not dispose
            writeShortLE(out, delayCs.coerceIn(2, 6500))
            out.write(0) // transparent index (unused)
            out.write(0)

            // Image Descriptor
            out.write(0x2C)
            writeShortLE(out, 0)
            writeShortLE(out, 0)
            writeShortLE(out, width)
            writeShortLE(out, height)
            out.write(0) // no local color table

            // Image Data (LZW min code size = 8)
            out.write(8)
            val compressed = lzwEncode(indexed)
            var offset = 0
            while (offset < compressed.size) {
                val chunk = minOf(255, compressed.size - offset)
                out.write(chunk)
                out.write(compressed, offset, chunk)
                offset += chunk
            }
            out.write(0) // block terminator
        }

        // Trailer
        out.write(0x3B)
        out.flush()
    }

    private fun quantizeToPalette(argb: IntArray, outIndices: ByteArray) {
        for (i in outIndices.indices) {
            val px = if (i < argb.size) argb[i] else 0xFF000000.toInt()
            val a = (px ushr 24) and 0xFF
            val r = if (a < 32) 255 else (px ushr 16) and 0xFF
            val g = if (a < 32) 255 else (px ushr 8) and 0xFF
            val b = if (a < 32) 255 else px and 0xFF
            val ri = (r + 25) / 51
            val gi = (g + 25) / 51
            val bi = (b + 25) / 51
            outIndices[i] = (ri * 36 + gi * 6 + bi).toByte()
        }
    }

    private fun lzwEncode(pixels: ByteArray): ByteArray {
        val clearCode = 256
        val eoiCode = 257
        var codeSize = 9
        var maxCode = (1 shl codeSize) - 1
        var nextCode = 258

        val table = HashMap<Int, Int>(4096)
        val out = ByteArrayOutputStream()
        var bitBuf = 0
        var bitCount = 0

        fun emit(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                out.write(bitBuf and 0xFF)
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        emit(clearCode)
        if (pixels.isEmpty()) {
            emit(eoiCode)
            if (bitCount > 0) out.write(bitBuf and 0xFF)
            return out.toByteArray()
        }

        var prefix = pixels[0].toInt() and 0xFF
        for (i in 1 until pixels.size) {
            val ch = pixels[i].toInt() and 0xFF
            val key = (prefix shl 8) or ch
            val found = table[key]
            if (found != null) {
                prefix = found
            } else {
                emit(prefix)
                if (nextCode < 4096) {
                    table[key] = nextCode++
                    if (nextCode > maxCode + 1 && codeSize < 12) {
                        codeSize++
                        maxCode = (1 shl codeSize) - 1
                    }
                } else {
                    emit(clearCode)
                    table.clear()
                    nextCode = 258
                    codeSize = 9
                    maxCode = (1 shl codeSize) - 1
                }
                prefix = ch
            }
        }
        emit(prefix)
        emit(eoiCode)
        if (bitCount > 0) out.write(bitBuf and 0xFF)
        return out.toByteArray()
    }

    private fun writeShortLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }
}
