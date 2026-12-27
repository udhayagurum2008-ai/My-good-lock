package com.example.core

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

/**
 * Pure-Kotlin, zero-dependency ISO/IEC 18004 QR Code encoder
 * supporting Byte mode, ECC Level L, Versions 1–5 (up to 106 UTF-8 bytes).
 * Plenty of capacity for local Wi-Fi QR Share URLs.
 */
object QrCodeEncoder {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecCodewords: Int,
        val alignmentCenter: Int?,
    )

    // Single-block ECC-L specs per ISO/IEC 18004 Table 9
    private val VERSION_SPECS = listOf(
        VersionSpec(1, 21, 19, 7, null),
        VersionSpec(2, 25, 34, 10, 18),
        VersionSpec(3, 29, 55, 15, 22),
        VersionSpec(4, 33, 80, 20, 26),
        VersionSpec(5, 37, 108, 26, 30),
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    fun encodeToBitmap(
        content: String,
        targetSizePx: Int = 640,
        quietZoneModules: Int = 4,
    ): Bitmap? {
        val matrix = encodeMatrix(content) ?: return null
        val modules = matrix.size
        val totalModules = modules + quietZoneModules * 2
        val scale = (targetSizePx / totalModules).coerceAtLeast(4)
        val dim = totalModules * scale
        val pixels = IntArray(dim * dim) { Color.WHITE }

        for (y in 0 until modules) {
            for (x in 0 until modules) {
                if (matrix[y][x]) {
                    val startX = (x + quietZoneModules) * scale
                    val startY = (y + quietZoneModules) * scale
                    for (py in startY until startY + scale) {
                        val rowOffset = py * dim
                        for (px in startX until startX + scale) {
                            pixels[rowOffset + px] = Color.BLACK
                        }
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, dim, dim, Bitmap.Config.ARGB_8888)
    }

    fun encodeMatrix(content: String): Array<BooleanArray>? {
        val bytes = content.toByteArray(Charsets.UTF_8)
        // Byte mode header (4 bits) + char count (8 bits for V1-V9) + data + terminator (4 bits)
        val spec = VERSION_SPECS.firstOrNull { bytes.size + 2 <= it.dataCodewords } ?: return null
        val dataBytes = buildDataCodewords(bytes, spec.dataCodewords)
        val ecBytes = computeReedSolomonEc(dataBytes, spec.ecCodewords)
        val allBytes = ByteArray(dataBytes.size + ecBytes.size)
        System.arraycopy(dataBytes, 0, allBytes, 0, dataBytes.size)
        System.arraycopy(ecBytes, 0, allBytes, dataBytes.size, ecBytes.size)

        val size = spec.size
        val base = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        drawFinderPattern(base, isFunction, 0, 0)
        drawFinderPattern(base, isFunction, size - 7, 0)
        drawFinderPattern(base, isFunction, 0, size - 7)

        // Separators are already marked function/white inside drawFinderPattern
        // Timing patterns
        for (i in 8 until size - 8) {
            val dark = i % 2 == 0
            setFunc(base, isFunction, i, 6, dark)
            setFunc(base, isFunction, 6, i, dark)
        }

        // Alignment pattern (single center for V2-V5)
        spec.alignmentCenter?.let { c ->
            drawAlignmentPattern(base, isFunction, c, c)
        }

        // Dark module
        setFunc(base, isFunction, 8, size - 8, true)

        // Reserve format info modules
        reserveFormatBits(isFunction, size)

        // Place data + EC bits in zigzag columns
        placeCodewords(base, isFunction, allBytes)

        // Evaluate all 8 mask patterns and pick lowest penalty score
        var bestMask = 0
        var bestScore = Int.MAX_VALUE
        var bestMatrix = base

        for (mask in 0 until 8) {
            val candidate = Array(size) { r -> base[r].clone() }
            applyMask(candidate, isFunction, mask)
            writeFormatBits(candidate, mask) // ECC Level L = 01
            val score = penaltyScore(candidate)
            if (score < bestScore) {
                bestScore = score
                bestMask = mask
                bestMatrix = candidate
            }
        }
        // Keep bestMask referenced cleanly
        if (bestMask < 0) return null
        return bestMatrix
    }

    private fun buildDataCodewords(bytes: ByteArray, capacity: Int): ByteArray {
        val bits = StringBuilder(capacity * 8)
        // Byte mode indicator: 0100
        bits.append("0100")
        // 8-bit length (valid for versions 1..9)
        bits.append(bytes.size.toString(2).padStart(8, '0'))
        for (b in bytes) {
            bits.append((b.toInt() and 0xFF).toString(2).padStart(8, '0'))
        }
        // Terminator up to 4 zeros
        val maxBits = capacity * 8
        val termLen = minOf(4, maxBits - bits.length)
        repeat(termLen) { bits.append('0') }
        // Pad to byte boundary
        while (bits.length % 8 != 0) bits.append('0')

        val out = ByteArray(capacity)
        var idx = 0
        var pos = 0
        while (pos < bits.length && idx < capacity) {
            out[idx++] = bits.substring(pos, pos + 8).toInt(2).toByte()
            pos += 8
        }
        // Pad codewords 0xEC, 0x11 alternating
        var padToggle = true
        while (idx < capacity) {
            out[idx++] = if (padToggle) 0xEC.toByte() else 0x11.toByte()
            padToggle = !padToggle
        }
        return out
    }

    private fun computeReedSolomonEc(data: ByteArray, ecLen: Int): ByteArray {
        val gen = rsGeneratorPoly(ecLen)
        val result = IntArray(ecLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor result[0]
            System.arraycopy(result, 1, result, 0, ecLen - 1)
            result[ecLen - 1] = 0
            if (factor != 0) {
                for (i in 0 until ecLen) {
                    result[i] = result[i] xor gfMul(gen[i + 1], factor)
                }
            }
        }
        return ByteArray(ecLen) { result[it].toByte() }
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val root = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
            }
            poly = next
        }
        return poly
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun setFunc(
        grid: Array<BooleanArray>,
        isFunc: Array<BooleanArray>,
        x: Int,
        y: Int,
        dark: Boolean,
    ) {
        if (y !in grid.indices || x !in grid.indices) return
        grid[y][x] = dark
        isFunc[y][x] = true
    }

    private fun drawFinderPattern(
        grid: Array<BooleanArray>,
        isFunc: Array<BooleanArray>,
        startX: Int,
        startY: Int,
    ) {
        for (dy in -1..7) {
            for (dx in -1..7) {
                val x = startX + dx
                val y = startY + dy
                if (x !in grid.indices || y !in grid.indices) continue
                val inBox = dx in 0..6 && dy in 0..6
                val dark = inBox && (
                    dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
                        (dx in 2..4 && dy in 2..4)
                    )
                setFunc(grid, isFunc, x, y, dark)
            }
        }
    }

    private fun drawAlignmentPattern(
        grid: Array<BooleanArray>,
        isFunc: Array<BooleanArray>,
        centerX: Int,
        centerY: Int,
    ) {
        for (dy in -2..2) {
            for (dx in -2..2) {
                val dark = maxOf(abs(dx), abs(dy)) != 1
                setFunc(grid, isFunc, centerX + dx, centerY + dy, dark)
            }
        }
    }

    private fun reserveFormatBits(isFunc: Array<BooleanArray>, size: Int) {
        for (i in 0..8) {
            if (i != 6) {
                isFunc[8][i] = true
                isFunc[i][8] = true
            }
        }
        for (i in 0..7) {
            isFunc[size - 1 - i][8] = true
            isFunc[8][size - 1 - i] = true
        }
    }

    private fun writeFormatBits(grid: Array<BooleanArray>, mask: Int) {
        val size = grid.size
        // ECC Level L = 01 (bits 1 in high position)
        val data = (0b01 shl 3) or mask
        var rem = data shl 10
        for (i in 14 downTo 10) {
            if ((rem ushr i) and 1 != 0) {
                rem = rem xor (0x537 shl (i - 10))
            }
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        // Copy 1 (around top-left finder)
        for (i in 0..5) grid[8][i] = ((bits ushr (14 - i)) and 1) != 0
        grid[8][7] = ((bits ushr 8) and 1) != 0
        grid[8][8] = ((bits ushr 7) and 1) != 0
        grid[7][8] = ((bits ushr 6) and 1) != 0
        for (i in 9..14) grid[14 - i][8] = ((bits ushr (14 - i)) and 1) != 0

        // Copy 2 (split between bottom-left and top-right)
        for (i in 0..7) grid[8][size - 1 - i] = ((bits ushr i) and 1) != 0
        for (i in 8..14) grid[size - 15 + i][8] = ((bits ushr i) and 1) != 0
    }

    private fun placeCodewords(
        grid: Array<BooleanArray>,
        isFunc: Array<BooleanArray>,
        codewords: ByteArray,
    ) {
        val size = grid.size
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var up = true
        var rightCol = size - 1

        while (rightCol > 0) {
            if (rightCol == 6) rightCol--
            val rows = if (up) (size - 1 downTo 0) else (0 until size)
            for (y in rows) {
                for (dx in 0..1) {
                    val x = rightCol - dx
                    if (!isFunc[y][x]) {
                        val dark = if (bitIdx < totalBits) {
                            val byte = codewords[bitIdx ushr 3].toInt() and 0xFF
                            ((byte ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else {
                            false
                        }
                        grid[y][x] = dark
                        bitIdx++
                    }
                }
            }
            up = !up
            rightCol -= 2
        }
    }

    private fun applyMask(grid: Array<BooleanArray>, isFunc: Array<BooleanArray>, mask: Int) {
        val size = grid.size
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (isFunc[y][x]) continue
                val invert = when (mask) {
                    0 -> (y + x) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (y + x) % 3 == 0
                    4 -> ((y / 2) + (x / 3)) % 2 == 0
                    5 -> ((y * x) % 2) + ((y * x) % 3) == 0
                    6 -> (((y * x) % 2) + ((y * x) % 3)) % 2 == 0
                    else -> (((y + x) % 2) + ((y * x) % 3)) % 2 == 0
                }
                if (invert) grid[y][x] = !grid[y][x]
            }
        }
    }

    private fun penaltyScore(grid: Array<BooleanArray>): Int {
        val size = grid.size
        var score = 0
        // Rule 1: horizontal & vertical runs >= 5
        for (y in 0 until size) {
            var run = 1
            for (x in 1 until size) {
                if (grid[y][x] == grid[y][x - 1]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else {
                    run = 1
                }
            }
        }
        for (x in 0 until size) {
            var run = 1
            for (y in 1 until size) {
                if (grid[y][x] == grid[y - 1][x]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score++
                } else {
                    run = 1
                }
            }
        }
        // Rule 2: 2x2 blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = grid[y][x]
                if (c == grid[y][x + 1] && c == grid[y + 1][x] && c == grid[y + 1][x + 1]) {
                    score += 3
                }
            }
        }
        // Rule 4: dark ratio balance
        var darkCount = 0
        for (y in 0 until size) for (x in 0 until size) if (grid[y][x]) darkCount++
        val pct = (darkCount * 100) / (size * size)
        score += (abs(pct - 50) / 5) * 10
        return score
    }
}
