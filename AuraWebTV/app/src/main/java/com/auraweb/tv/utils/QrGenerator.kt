package com.auraweb.tv.utils

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Pure-Kotlin QR Code generator (Versions 1-4, Byte mode, ECC Level M) with zero dependencies.
 */
object QrGenerator {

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

    fun generate(text: String, pixelSize: Int = 360): Bitmap? {
        val dataBytes = text.toByteArray(Charsets.UTF_8)
        val spec = SPECS.firstOrNull { dataBytes.size + 2 <= it.dataCodewords } ?: return null
        val size = spec.size

        val bits = ArrayList<Int>(spec.dataCodewords * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
        }

        pushBits(0b0100, 4) // Byte mode
        pushBits(dataBytes.size, 8)
        for (b in dataBytes) pushBits(b.toInt() and 0xFF, 8)

        val capacityBits = spec.dataCodewords * 8
        val termLen = minOf(4, capacityBits - bits.size)
        pushBits(0, termLen)
        while (bits.size % 8 != 0) bits.add(0)
        var padIdx = 0
        while (bits.size < capacityBits) {
            pushBits(if (padIdx % 2 == 0) 0xEC else 0x11, 8)
            padIdx++
        }

        val dataCw = IntArray(spec.dataCodewords) { idx ->
            var v = 0
            for (b in 0 until 8) v = (v shl 1) or bits[idx * 8 + b]
            v
        }

        val blockSize = spec.dataCodewords / spec.blocks
        val dataBlocks = Array(spec.blocks) { i ->
            dataCw.copyOfRange(i * blockSize, (i + 1) * blockSize)
        }
        val ecBlocks = Array(spec.blocks) { i ->
            reedSolomonRemainder(dataBlocks[i], spec.ecPerBlock)
        }

        val finalBits = ArrayList<Int>((spec.dataCodewords + spec.blocks * spec.ecPerBlock) * 8 + 8)
        for (col in 0 until blockSize) {
            for (b in 0 until spec.blocks) {
                val cw = dataBlocks[b][col]
                for (bit in 7 downTo 0) finalBits.add((cw ushr bit) and 1)
            }
        }
        for (col in 0 until spec.ecPerBlock) {
            for (b in 0 until spec.blocks) {
                val cw = ecBlocks[b][col]
                for (bit in 7 downTo 0) finalBits.add((cw ushr bit) and 1)
            }
        }

        val modules = Array(size) { IntArray(size) { -1 } }
        val reserved = Array(size) { BooleanArray(size) }

        fun setReserved(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                modules[r][c] = if (dark) 1 else 0
                reserved[r][c] = true
            }
        }

        fun placeFinder(top: Int, left: Int) {
            for (r in -1..7) {
                for (c in -1..7) {
                    val rr = top + r
                    val cc = left + c
                    if (rr !in 0 until size || cc !in 0 until size) continue
                    val border = r == -1 || r == 7 || c == -1 || c == 7
                    val outer = r == 0 || r == 6 || c == 0 || c == 6
                    val inner = r in 2..4 && c in 2..4
                    setReserved(rr, cc, !border && (outer || inner))
                }
            }
        }

        placeFinder(0, 0)
        placeFinder(0, size - 7)
        placeFinder(size - 7, 0)

        for (i in 8 until size - 8) {
            setReserved(6, i, i % 2 == 0)
            setReserved(i, 6, i % 2 == 0)
        }

        for (ar in spec.alignment) {
            for (ac in spec.alignment) {
                if (reserved[ar][ac]) continue
                for (r in -2..2) {
                    for (c in -2..2) {
                        val dark = r == -2 || r == 2 || c == -2 || c == 2 || (r == 0 && c == 0)
                        setReserved(ar + r, ac + c, dark)
                    }
                }
            }
        }

        for (i in 0..8) {
            if (i != 6) {
                setReserved(8, i, false)
                setReserved(i, 8, false)
            }
        }
        for (i in 0..7) {
            setReserved(8, size - 1 - i, false)
            setReserved(size - 1 - i, 8, false)
        }
        setReserved(size - 8, 8, true)

        var bitIdx = 0
        var upward = true
        var col = size - 1
        while (col > 0) {
            if (col == 6) col--
            val rows = if (upward) (size - 1 downTo 0) else (0 until size)
            for (r in rows) {
                for (dx in 0..1) {
                    val cc = col - dx
                    if (!reserved[r][cc]) {
                        val bit = if (bitIdx < finalBits.size) finalBits[bitIdx++] else 0
                        val masked = if ((r + cc) % 2 == 0) bit xor 1 else bit
                        modules[r][cc] = masked
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        val formatBits = computeFormatInfo(0b00, 0) // ECC M (00) + Mask 0
        for (i in 0..5) setFormatBit(modules, i, 8, (formatBits ushr (14 - i)) and 1)
        setFormatBit(modules, 7, 8, (formatBits ushr 8) and 1)
        setFormatBit(modules, 8, 8, (formatBits ushr 7) and 1)
        setFormatBit(modules, 8, 7, (formatBits ushr 6) and 1)
        for (i in 0..5) setFormatBit(modules, 8, 5 - i, (formatBits ushr i) and 1)
        for (i in 0..6) setFormatBit(modules, size - 1 - i, 8, (formatBits ushr (14 - i)) and 1)
        for (i in 0..7) setFormatBit(modules, 8, size - 8 + i, (formatBits ushr (7 - i)) and 1)

        val quiet = 2
        val total = size + quiet * 2
        val scale = maxOf(1, pixelSize / total)
        val bmpSize = total * scale
        val bmp = Bitmap.createBitmap(bmpSize, bmpSize, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)

        val pixels = IntArray(bmpSize * bmpSize) { Color.WHITE }
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (modules[r][c] == 1) {
                    val y0 = (r + quiet) * scale
                    val x0 = (c + quiet) * scale
                    for (dy in 0 until scale) {
                        val rowStart = (y0 + dy) * bmpSize + x0
                        for (dx in 0 until scale) pixels[rowStart + dx] = Color.BLACK
                    }
                }
            }
        }
        bmp.setPixels(pixels, 0, bmpSize, 0, 0, bmpSize, bmpSize)
        return bmp
    }

    private fun setFormatBit(modules: Array<IntArray>, r: Int, c: Int, bit: Int) {
        modules[r][c] = bit
    }

    private fun computeFormatInfo(ecBits: Int, mask: Int): Int {
        val data = (ecBits shl 3) or mask
        var d = data shl 10
        val gen = 0b10100110111
        for (i in 14 downTo 10) {
            if (((d ushr i) and 1) != 0) d = d xor (gen shl (i - 10))
        }
        return ((data shl 10) or d) xor 0b101010000010010
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun reedSolomonRemainder(data: IntArray, ecLen: Int): IntArray {
        var gen = intArrayOf(1)
        for (i in 0 until ecLen) {
            val next = IntArray(gen.size + 1)
            val root = GF_EXP[i]
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], root)
            }
            gen = next
        }
        val rem = IntArray(data.size + ecLen)
        System.arraycopy(data, 0, rem, 0, data.size)
        for (i in data.indices) {
            val factor = rem[i]
            if (factor != 0) {
                for (j in gen.indices) rem[i + j] = rem[i + j] xor gfMul(gen[j], factor)
            }
        }
        return rem.copyOfRange(data.size, rem.size)
    }
}
