package com.example.share

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Pure-Kotlin standards-compliant QR Code generator (Byte mode, ECC Level L, Versions 1–6).
 * Keeps APK size tiny with zero external barcode dependencies.
 */
object QrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val numBlocks: Int,
        val alignmentCenters: IntArray
    )

    // ISO/IEC 18004 Table 7 / Table 9 — ECC Level L (single block for V1–V5, 2 blocks for V6)
    private val VERSION_SPECS = listOf(
        VersionSpec(1, 21, 19, 7, 1, intArrayOf()),
        VersionSpec(2, 25, 34, 10, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 55, 15, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 80, 20, 1, intArrayOf(6, 26)),
        VersionSpec(5, 37, 108, 26, 1, intArrayOf(6, 30)),
        VersionSpec(6, 41, 136, 18, 2, intArrayOf(6, 34))
    )

    // GF(256) log/exp tables with primitive polynomial 0x11D
    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            gfExp[i] = gfExp[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return gfExp[gfLog[a] + gfLog[b]]
    }

    fun encodeMatrix(text: String): Array<BooleanArray>? {
        val payload = text.toByteArray(Charsets.UTF_8)
        // Byte mode header: 4 bits mode (0100) + 8 bits length (for V1–V9) + 8*N payload bits
        val spec = VERSION_SPECS.firstOrNull { payload.size + 2 <= it.dataCodewords } ?: return null

        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }

        // Mode indicator: Byte (0100)
        pushBits(0b0100, 4)
        // Character count indicator: 8 bits for versions 1–9
        pushBits(payload.size, 8)
        for (b in payload) {
            pushBits(b.toInt() and 0xFF, 8)
        }

        val maxDataBits = spec.dataCodewords * 8
        // Terminator (up to 4 zero bits)
        repeat(minOf(4, maxDataBits - bits.size)) { bits.add(0) }
        // Pad to byte boundary
        while (bits.size % 8 != 0) bits.add(0)

        val dataBytes = ByteArray(spec.dataCodewords)
        var byteIdx = 0
        var bitIdx = 0
        while (bitIdx + 8 <= bits.size && byteIdx < dataBytes.size) {
            var v = 0
            for (k in 0 until 8) {
                v = (v shl 1) or bits[bitIdx + k]
            }
            dataBytes[byteIdx++] = v.toByte()
            bitIdx += 8
        }
        // Pad codewords 0xEC, 0x11 alternating
        var padToggle = true
        while (byteIdx < dataBytes.size) {
            dataBytes[byteIdx++] = (if (padToggle) 0xEC else 0x11).toByte()
            padToggle = !padToggle
        }

        // Split into blocks & compute Reed-Solomon EC codewords
        val blockSize = spec.dataCodewords / spec.numBlocks
        val dataBlocks = Array(spec.numBlocks) { i ->
            dataBytes.copyOfRange(i * blockSize, (i + 1) * blockSize)
        }
        val ecBlocks = Array(spec.numBlocks) { i ->
            computeReedSolomon(dataBlocks[i], spec.ecCodewordsPerBlock)
        }

        // Interleave data and EC codewords
        val interleaved = ArrayList<Int>(spec.dataCodewords + spec.numBlocks * spec.ecCodewordsPerBlock)
        for (c in 0 until blockSize) {
            for (b in 0 until spec.numBlocks) {
                interleaved.add(dataBlocks[b][c].toInt() and 0xFF)
            }
        }
        for (c in 0 until spec.ecCodewordsPerBlock) {
            for (b in 0 until spec.numBlocks) {
                interleaved.add(ecBlocks[b][c].toInt() and 0xFF)
            }
        }

        val allBits = BooleanArray(interleaved.size * 8)
        for (i in interleaved.indices) {
            val cw = interleaved[i]
            for (k in 0 until 8) {
                allBits[i * 8 + k] = ((cw ushr (7 - k)) and 1) == 1
            }
        }

        val size = spec.size
        val baseModules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFn(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                baseModules[r][c] = dark
                isFunction[r][c] = true
            }
        }

        // Finder patterns + separators
        val finderOrigins = listOf(0 to 0, 0 to (size - 7), (size - 7) to 0)
        for ((fr, fc) in finderOrigins) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val rr = fr + dr
                    val cc = fc + dc
                    if (rr !in 0 until size || cc !in 0 until size) continue
                    val inBox = dr in 0..6 && dc in 0..6
                    val dark = inBox && (
                        dr == 0 || dr == 6 || dc == 0 || dc == 6 ||
                            (dr in 2..4 && dc in 2..4)
                        )
                    setFn(rr, cc, dark)
                }
            }
        }

        // Timing patterns
        for (i in 8 until size - 8) {
            val dark = (i % 2 == 0)
            setFn(6, i, dark)
            setFn(i, 6, dark)
        }

        // Alignment patterns
        for (ar in spec.alignmentCenters) {
            for (ac in spec.alignmentCenters) {
                if (isFunction[ar][ac]) continue
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dark = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc)) != 1
                        setFn(ar + dr, ac + dc, dark)
                    }
                }
            }
        }

        // Reserve format info areas & dark module
        for (i in 0..8) {
            if (!isFunction[8][i]) setFn(8, i, false)
            if (!isFunction[i][8]) setFn(i, 8, false)
        }
        for (i in 0 until 8) {
            setFn(8, size - 1 - i, false)
            if (i < 7) setFn(size - 1 - i, 8, false)
        }
        setFn(size - 8, 8, true) // Dark module

        // Place data bits in zig-zag columns
        var dataPos = 0
        var col = size - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col-- // Skip vertical timing column
            for (step in 0 until size) {
                val r = if (upward) size - 1 - step else step
                for (dx in 0..1) {
                    val c = col - dx
                    if (!isFunction[r][c]) {
                        baseModules[r][c] = if (dataPos < allBits.size) allBits[dataPos++] else false
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Evaluate all 8 masks and pick the lowest penalty
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestGrid = baseModules
        for (mask in 0 until 8) {
            val candidate = Array(size) { r ->
                BooleanArray(size) { c ->
                    val bit = baseModules[r][c]
                    if (isFunction[r][c]) bit else (bit xor maskMatches(mask, r, c))
                }
            }
            applyFormatInfo(candidate, size, mask)
            val penalty = computePenalty(candidate, size)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestGrid = candidate
            }
        }
        applyFormatInfo(bestGrid, size, bestMask)
        return bestGrid
    }

    fun renderBitmap(text: String, pixelSize: Int = 520, quietZoneModules: Int = 3): Bitmap? {
        val matrix = encodeMatrix(text) ?: return null
        val n = matrix.size
        val totalModules = n + quietZoneModules * 2
        val scale = maxOf(4, pixelSize / totalModules)
        val dim = totalModules * scale
        val pixels = IntArray(dim * dim) { Color.WHITE }

        for (r in 0 until n) {
            val yStart = (r + quietZoneModules) * scale
            for (c in 0 until n) {
                if (!matrix[r][c]) continue
                val xStart = (c + quietZoneModules) * scale
                for (dy in 0 until scale) {
                    val rowOff = (yStart + dy) * dim + xStart
                    for (dx in 0 until scale) {
                        pixels[rowOff + dx] = Color.BLACK
                    }
                }
            }
        }

        return Bitmap.createBitmap(pixels, dim, dim, Bitmap.Config.ARGB_8888)
    }

    private fun maskMatches(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> ((r / 2) + (c / 3)) % 2 == 0
        5 -> ((r * c) % 2 + (r * c) % 3) == 0
        6 -> (((r * c) % 2 + (r * c) % 3) % 2) == 0
        else -> (((r + c) % 2 + (r * c) % 3) % 2) == 0
    }

    // Format info bits for ECC Level L (01) + 3-bit mask, BCH(15,5) + mask 0x5412
    private fun applyFormatInfo(grid: Array<BooleanArray>, size: Int, mask: Int) {
        val data = (0b01 shl 3) or mask
        var rem = data shl 10
        for (i in 14 downTo 10) {
            if ((rem ushr i) and 1 != 0) {
                rem = rem xor (0b10100110111 shl (i - 10))
            }
        }
        val bits = ((data shl 10) or rem) xor 0b101010000010010

        // Copy 1: around top-left finder
        for (i in 0..5) grid[8][i] = ((bits ushr (14 - i)) and 1) == 1
        grid[8][7] = ((bits ushr 8) and 1) == 1
        grid[8][8] = ((bits ushr 7) and 1) == 1
        grid[7][8] = ((bits ushr 6) and 1) == 1
        for (i in 9..14) grid[14 - i][8] = ((bits ushr (14 - i)) and 1) == 1

        // Copy 2: top-right & bottom-left
        for (i in 0..7) grid[8][size - 1 - i] = ((bits ushr i) and 1) == 1
        for (i in 0..6) grid[size - 1 - i][8] = ((bits ushr (14 - i)) and 1) == 1
    }

    private fun computeReedSolomon(data: ByteArray, ecCount: Int): ByteArray {
        var gen = intArrayOf(1)
        for (i in 0 until ecCount) {
            val factor = intArrayOf(1, gfExp[i])
            val next = IntArray(gen.size + 1)
            for (j in gen.indices) {
                for (k in factor.indices) {
                    next[j + k] = next[j + k] xor gfMul(gen[j], factor[k])
                }
            }
            gen = next
        }

        val rem = IntArray(ecCount)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecCount - 1)
            rem[ecCount - 1] = 0
            for (i in 0 until ecCount) {
                rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
            }
        }
        return ByteArray(ecCount) { rem[it].toByte() }
    }

    private fun computePenalty(grid: Array<BooleanArray>, size: Int): Int {
        var penalty = 0
        // Rule 1: adjacent same-color runs
        for (r in 0 until size) {
            var runLen = 1
            for (c in 1 until size) {
                if (grid[r][c] == grid[r][c - 1]) runLen++
                else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (c in 0 until size) {
            var runLen = 1
            for (r in 1 until size) {
                if (grid[r][c] == grid[r - 1][c]) runLen++
                else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        // Rule 2: 2x2 blocks
        for (r in 0 until size - 1) {
            for (c in 0 until size - 1) {
                val v = grid[r][c]
                if (grid[r][c + 1] == v && grid[r + 1][c] == v && grid[r + 1][c + 1] == v) penalty += 3
            }
        }
        return penalty
    }
}
