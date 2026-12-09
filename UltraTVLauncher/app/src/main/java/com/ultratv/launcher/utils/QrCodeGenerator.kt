package com.ultratv.launcher.utils

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Pure-Kotlin QR Code generator (Versions 1-4, Byte mode, ECC Level M)
 * with zero external dependencies. Produces scannable QR Bitmaps.
 */
object QrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecPerBlock: Int,
        val blocks: Int,
        val alignment: IntArray
    )

    private val SPECS = listOf(
        VersionSpec(1, 21, 16, 10, 1, intArrayOf()),
        VersionSpec(2, 25, 28, 16, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 44, 26, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 64, 18, 2, intArrayOf(6, 26))
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x >= 256) x = x xor 0x11d
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    fun generate(text: String, pixelSize: Int = 400): Bitmap {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val spec = SPECS.firstOrNull { bytes.size <= it.dataCodewords - 2 } ?: SPECS.last()
        val dataLen = bytes.size.coerceAtMost(spec.dataCodewords - 2)

        // Encode bits: mode=0100 (byte), count (8 bits for V1-V9), data, terminator, padding
        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        appendBits(bits, 0b0100, 4)
        appendBits(bits, dataLen, 8)
        for (i in 0 until dataLen) {
            appendBits(bits, bytes[i].toInt() and 0xFF, 8)
        }
        val totalDataBits = spec.dataCodewords * 8
        val termLen = minOf(4, totalDataBits - bits.size)
        repeat(termLen) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        var padIndex = 0
        while (bits.size < totalDataBits) {
            appendBits(bits, if (padIndex % 2 == 0) 0xEC else 0x11, 8)
            padIndex++
        }

        val dataBytes = IntArray(spec.dataCodewords) { i ->
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bits[i * 8 + b]
            }
            v
        }

        // Split into blocks and compute Reed-Solomon EC codewords
        val blockDataSize = spec.dataCodewords / spec.blocks
        val dataBlocks = Array(spec.blocks) { b ->
            dataBytes.copyOfRange(b * blockDataSize, (b + 1) * blockDataSize)
        }
        val ecBlocks = Array(spec.blocks) { b ->
            computeReedSolomon(dataBlocks[b], spec.ecPerBlock)
        }

        // Interleave data and EC codewords
        val finalBytes = ArrayList<Int>(spec.dataCodewords + spec.blocks * spec.ecPerBlock)
        for (i in 0 until blockDataSize) {
            for (b in 0 until spec.blocks) finalBytes.add(dataBlocks[b][i])
        }
        for (i in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.blocks) finalBytes.add(ecBlocks[b][i])
        }

        val n = spec.size
        val matrix = Array(n) { IntArray(n) { -1 } } // -1 unset, 0 white, 1 black
        val isFunction = Array(n) { BooleanArray(n) }

        placeFinder(matrix, isFunction, 0, 0)
        placeFinder(matrix, isFunction, n - 7, 0)
        placeFinder(matrix, isFunction, 0, n - 7)
        placeTiming(matrix, isFunction, n)
        placeAlignment(matrix, isFunction, spec.alignment)
        // Dark module
        matrix[n - 8][8] = 1
        isFunction[n - 8][8] = true

        // Reserve format info areas
        reserveFormatInfo(isFunction, n)

        // Place data bits in zig-zag
        val bitStream = ArrayList<Int>(finalBytes.size * 8 + 8)
        for (b in finalBytes) appendBits(bitStream, b, 8)
        repeat(7) { bitStream.add(0) }

        var bitIdx = 0
        var upward = true
        var col = n - 1
        while (col > 0) {
            if (col == 6) col--
            for (i in 0 until n) {
                val row = if (upward) n - 1 - i else i
                for (dx in 0..1) {
                    val c = col - dx
                    if (!isFunction[row][c]) {
                        val bit = if (bitIdx < bitStream.size) bitStream[bitIdx++] else 0
                        matrix[row][c] = bit
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Try all 8 masks and pick lowest penalty
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestMatrix = matrix

        for (mask in 0 until 8) {
            val masked = Array(n) { r ->
                IntArray(n) { c ->
                    val v = matrix[r][c]
                    if (isFunction[r][c]) v else if (applyMask(mask, r, c)) v xor 1 else v
                }
            }
            writeFormatInfo(masked, n, mask)
            val penalty = evaluatePenalty(masked, n)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestMatrix = masked
            }
        }
        writeFormatInfo(bestMatrix, n, bestMask)

        // Render with 2-module quiet zone
        val quiet = 2
        val totalModules = n + quiet * 2
        val scale = (pixelSize / totalModules).coerceAtLeast(4)
        val bmpSize = totalModules * scale
        val pixels = IntArray(bmpSize * bmpSize) { Color.WHITE }

        for (r in 0 until n) {
            for (c in 0 until n) {
                if (bestMatrix[r][c] == 1) {
                    val startY = (r + quiet) * scale
                    val startX = (c + quiet) * scale
                    for (py in startY until startY + scale) {
                        val rowOffset = py * bmpSize
                        for (px in startX until startX + scale) {
                            pixels[rowOffset + px] = Color.BLACK
                        }
                    }
                }
            }
        }

        val bitmap = Bitmap.createBitmap(bmpSize, bmpSize, Bitmap.Config.RGB_565)
        bitmap.setPixels(pixels, 0, bmpSize, 0, 0, bmpSize, bmpSize)
        return Bitmap.createScaledBitmap(bitmap, pixelSize, pixelSize, false)
    }

    private fun appendBits(out: MutableList<Int>, value: Int, length: Int) {
        for (i in length - 1 downTo 0) {
            out.add((value ushr i) and 1)
        }
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun computeReedSolomon(data: IntArray, ecCount: Int): IntArray {
        var gen = intArrayOf(1)
        for (i in 0 until ecCount) {
            val next = IntArray(gen.size + 1)
            val root = GF_EXP[i]
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], root)
            }
            gen = next
        }

        val rem = IntArray(ecCount)
        for (b in data) {
            val factor = b xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecCount - 1)
            rem[ecCount - 1] = 0
            for (j in 0 until ecCount) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return rem
    }

    private fun placeFinder(m: Array<IntArray>, fn: Array<BooleanArray>, row: Int, col: Int) {
        val n = m.size
        for (r in -1..7) {
            for (c in -1..7) {
                val rr = row + r
                val cc = col + c
                if (rr !in 0 until n || cc !in 0 until n) continue
                val black = r in 0..6 && c in 0..6 && (
                    r == 0 || r == 6 || c == 0 || c == 6 || (r in 2..4 && c in 2..4)
                )
                m[rr][cc] = if (black) 1 else 0
                fn[rr][cc] = true
            }
        }
    }

    private fun placeTiming(m: Array<IntArray>, fn: Array<BooleanArray>, n: Int) {
        for (i in 8 until n - 8) {
            val bit = if (i % 2 == 0) 1 else 0
            if (!fn[6][i]) {
                m[6][i] = bit
                fn[6][i] = true
            }
            if (!fn[i][6]) {
                m[i][6] = bit
                fn[i][6] = true
            }
        }
    }

    private fun placeAlignment(m: Array<IntArray>, fn: Array<BooleanArray>, coords: IntArray) {
        if (coords.isEmpty()) return
        for (cy in coords) {
            for (cx in coords) {
                if (fn[cy][cx]) continue
                for (r in -2..2) {
                    for (c in -2..2) {
                        val black = r == -2 || r == 2 || c == -2 || c == 2 || (r == 0 && c == 0)
                        m[cy + r][cx + c] = if (black) 1 else 0
                        fn[cy + r][cx + c] = true
                    }
                }
            }
        }
    }

    private fun reserveFormatInfo(fn: Array<BooleanArray>, n: Int) {
        for (i in 0..8) {
            if (i != 6) {
                fn[8][i] = true
                fn[i][8] = true
            }
        }
        for (i in n - 8 until n) {
            fn[8][i] = true
            fn[i][8] = true
        }
    }

    private fun writeFormatInfo(m: Array<IntArray>, n: Int, mask: Int) {
        // ECC Level M = 00
        val data = (0b00 shl 3) or mask
        var rem = data shl 10
        for (i in 4 downTo 0) {
            if ((rem ushr (i + 10)) and 1 != 0) {
                rem = rem xor (0x537 shl i)
            }
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) {
            val bit = (bits ushr i) and 1
            m[8][i] = bit
            m[n - 1 - i][8] = bit
        }
        m[8][7] = (bits ushr 6) and 1
        m[n - 7][8] = (bits ushr 6) and 1

        m[8][8] = (bits ushr 7) and 1
        m[8][n - 8] = (bits ushr 7) and 1

        m[7][8] = (bits ushr 8) and 1
        m[8][n - 7] = (bits ushr 8) and 1

        for (i in 9..14) {
            val bit = (bits ushr i) and 1
            m[14 - i][8] = bit
            m[8][n - 15 + i] = bit
        }
    }

    private fun applyMask(mask: Int, r: Int, c: Int): Boolean = when (mask) {
        0 -> (r + c) % 2 == 0
        1 -> r % 2 == 0
        2 -> c % 3 == 0
        3 -> (r + c) % 3 == 0
        4 -> (r / 2 + c / 3) % 2 == 0
        5 -> (r * c) % 2 + (r * c) % 3 == 0
        6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0
        else -> ((r + c) % 2 + (r * c) % 3) % 2 == 0
    }

    private fun evaluatePenalty(m: Array<IntArray>, n: Int): Int {
        var penalty = 0
        for (r in 0 until n) {
            var run = 1
            for (c in 1 until n) {
                if (m[r][c] == m[r][c - 1]) {
                    run++
                    if (run == 5) penalty += 3 else if (run > 5) penalty++
                } else {
                    run = 1
                }
            }
        }
        for (c in 0 until n) {
            var run = 1
            for (r in 1 until n) {
                if (m[r][c] == m[r - 1][c]) {
                    run++
                    if (run == 5) penalty += 3 else if (run > 5) penalty++
                } else {
                    run = 1
                }
            }
        }
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val v = m[r][c]
                if (v == m[r][c + 1] && v == m[r + 1][c] && v == m[r + 1][c + 1]) {
                    penalty += 3
                }
            }
        }
        return penalty
    }
}
