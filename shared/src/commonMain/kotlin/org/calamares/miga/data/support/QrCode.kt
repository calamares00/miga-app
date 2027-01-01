package org.calamares.miga.data.support

import kotlin.math.abs

/**
 * A QR code (ISO/IEC 18004) of a text in bytes, with medium error correction. For iPhone, whose own
 * codes can only be drawn through the graphics system; Android has ZXing.
 */
class QrCode private constructor(private val version: Int, data: IntArray) {
    val size = version * 4 + 17
    private val dark = Array(size) { BooleanArray(size) }
    private val fixed = Array(size) { BooleanArray(size) }

    operator fun get(x: Int, y: Int): Boolean = dark[y][x]

    init {
        drawPatterns()
        drawData(withCorrection(data))
        val best = (0..7).minBy { mask ->
            applyMask(mask)
            drawFormat(mask)
            penalty().also { applyMask(mask) } // Applying it twice takes it away.
        }
        applyMask(best)
        drawFormat(best)
    }

    private fun set(x: Int, y: Int, value: Boolean) {
        dark[y][x] = value
        fixed[y][x] = true
    }

    private fun drawPatterns() {
        for (i in 0 until size) {
            set(6, i, i % 2 == 0)
            set(i, 6, i % 2 == 0)
        }
        for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) {
            for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                val ring = maxOf(abs(dx), abs(dy))
                if (x in 0 until size && y in 0 until size) set(x, y, ring != 2 && ring != 4)
            }
        }
        val centers = alignmentCenters()
        for (cx in centers) for (cy in centers) {
            val onFinder = (cx == 6 && cy == 6) || (cx == 6 && cy == size - 7) || (cx == size - 7 && cy == 6)
            if (!onFinder) for (dy in -2..2) for (dx in -2..2) set(cx + dx, cy + dy, maxOf(abs(dx), abs(dy)) != 1)
        }
        drawFormat(0) // Keeps its place; the real one comes with the mask.
        if (version >= 7) {
            val bits = (version shl 12) or remainder(version, 12, 0x1F25)
            for (i in 0 until 18) {
                val a = size - 11 + i % 3
                set(a, i / 3, bits.bit(i))
                set(i / 3, a, bits.bit(i))
            }
        }
    }

    private fun alignmentCenters(): List<Int> {
        if (version == 1) return emptyList()
        val count = version / 7 + 2
        val step = (version * 8 + count * 3 + 5) / (count * 4 - 4) * 2
        return listOf(6) + List(count - 1) { size - 7 - it * step }
    }

    private fun drawFormat(mask: Int) {
        val bits = ((mask shl 10) or remainder(mask, 10, 0x537)) xor 0x5412
        for (i in 0..5) set(8, i, bits.bit(i))
        set(8, 7, bits.bit(6))
        set(8, 8, bits.bit(7))
        set(7, 8, bits.bit(8))
        for (i in 9..14) set(14 - i, 8, bits.bit(i))
        for (i in 0..7) set(size - 1 - i, 8, bits.bit(i))
        for (i in 8..14) set(8, size - 15 + i, bits.bit(i))
        set(8, size - 8, true)
    }

    /** The data in blocks, each with its correction bytes, all interleaved. */
    private fun withCorrection(data: IntArray): IntArray {
        val blocks = BLOCKS[version]
        val correction = CORRECTION[version]
        val total = totalBytes(version)
        val shortLength = total / blocks - correction
        val shortBlocks = blocks - total % blocks
        val generator = correctionGenerator(correction)
        var from = 0
        val parts = List(blocks) { i ->
            val length = shortLength + if (i < shortBlocks) 0 else 1
            data.copyOfRange(from, from + length).also { from += length }
        }
        val corrections = parts.map { correctionOf(it, generator) }
        val result = ArrayList<Int>(total)
        for (i in 0..shortLength) parts.forEach { part -> if (i < part.size) result += part[i] }
        for (i in 0 until correction) corrections.forEach { result += it[i] }
        return result.toIntArray()
    }

    /** Up and down in columns of two, from the right, skipping the fixed patterns. */
    private fun drawData(bytes: IntArray) {
        var i = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            val upwards = (right + 1) and 2 == 0
            for (step in 0 until size) for (x in listOf(right, right - 1)) {
                val y = if (upwards) size - 1 - step else step
                if (!fixed[y][x] && i < bytes.size * 8) {
                    dark[y][x] = bytes[i / 8].bit(7 - i % 8)
                    i++
                }
            }
            right -= 2
        }
    }

    private fun applyMask(mask: Int) {
        for (y in 0 until size) for (x in 0 until size) {
            val flip = when (mask) {
                0 -> (x + y) % 2
                1 -> y % 2
                2 -> x % 3
                3 -> (x + y) % 3
                4 -> (x / 3 + y / 2) % 2
                5 -> x * y % 2 + x * y % 3
                6 -> (x * y % 2 + x * y % 3) % 2
                else -> ((x + y) % 2 + x * y % 3) % 2
            } == 0
            if (flip && !fixed[y][x]) dark[y][x] = !dark[y][x]
        }
    }

    /** How hard it is to read: long runs, blocks, shapes like the corners and too much of one color. */
    private fun penalty(): Int {
        var result = 0
        for (line in 0 until size) {
            for (cell in listOf({ i: Int -> dark[line][i] }, { i: Int -> dark[i][line] })) {
                var run = 0
                var last = 0 // The last eleven, to find the corners' shape.
                for (i in 0 until size) {
                    run = if (i > 0 && cell(i) == cell(i - 1)) run + 1 else 1
                    if (run == 5) result += 3 else if (run > 5) result++
                    last = ((last shl 1) or (if (cell(i)) 1 else 0)) and 0x7FF
                    if (i >= 10 && (last == 0x5D0 || last == 0x05D)) result += 40
                }
            }
        }
        for (y in 1 until size) for (x in 1 until size) {
            val color = dark[y][x]
            if (color == dark[y - 1][x] && color == dark[y][x - 1] && color == dark[y - 1][x - 1]) result += 3
        }
        val percent = dark.sumOf { row -> row.count { it } } * 100 / (size * size)
        return result + abs(percent - 50) / 5 * 10
    }

    companion object {
        /** Null when the text does not fit in the largest code. */
        fun of(text: String): QrCode? {
            val bytes = text.encodeToByteArray()
            val version = (1..40).firstOrNull { 4 + lengthBits(it) + bytes.size * 8 <= dataBytes(it) * 8 } ?: return null
            val capacity = dataBytes(version)
            val bits = ArrayList<Boolean>(capacity * 8)
            fun add(value: Int, count: Int) { for (i in count - 1 downTo 0) bits += value.bit(i) }
            add(4, 4) // Bytes.
            add(bytes.size, lengthBits(version))
            bytes.forEach { add(it.toInt() and 0xFF, 8) }
            add(0, minOf(4, capacity * 8 - bits.size))
            add(0, (8 - bits.size % 8) % 8)
            var filler = 0xEC
            while (bits.size < capacity * 8) {
                add(filler, 8)
                filler = filler xor 0xEC xor 0x11
            }
            return QrCode(version, IntArray(capacity) { byte -> (0..7).fold(0) { sum, i -> sum * 2 + if (bits[byte * 8 + i]) 1 else 0 } })
        }

        private fun lengthBits(version: Int) = if (version < 10) 8 else 16

        private fun dataBytes(version: Int) = totalBytes(version) - CORRECTION[version] * BLOCKS[version]

        private fun totalBytes(version: Int): Int {
            var modules = (16 * version + 128) * version + 64
            if (version >= 2) {
                val centers = version / 7 + 2
                modules -= (25 * centers - 10) * centers - 55
                if (version >= 7) modules -= 36
            }
            return modules / 8
        }

        private fun Int.bit(i: Int): Boolean = (this shr i) and 1 != 0

        private fun remainder(value: Int, bits: Int, generator: Int): Int =
            (0 until bits).fold(value) { rest, _ -> (rest shl 1) xor ((rest shr (bits - 1)) * generator) }

        private fun multiply(x: Int, y: Int): Int = (7 downTo 0).fold(0) { sum, i ->
            (sum shl 1) xor ((sum shr 7) * 0x11D) xor (((y shr i) and 1) * x)
        }

        private fun correctionGenerator(degree: Int): IntArray {
            val result = IntArray(degree).also { it[degree - 1] = 1 }
            var root = 1
            repeat(degree) {
                for (j in result.indices) {
                    result[j] = multiply(result[j], root) xor (result.getOrNull(j + 1) ?: 0)
                }
                root = multiply(root, 2)
            }
            return result
        }

        private fun correctionOf(data: IntArray, generator: IntArray): IntArray {
            val result = IntArray(generator.size)
            for (byte in data) {
                val factor = byte xor result[0]
                result.copyInto(result, 0, 1)
                result[result.size - 1] = 0
                for (i in result.indices) result[i] = result[i] xor multiply(generator[i], factor)
            }
            return result
        }

        // For medium correction, by version (from 1): correction bytes of each block, and blocks.
        private val CORRECTION = intArrayOf(
            0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26,
            26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28
        )
        private val BLOCKS = intArrayOf(
            0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16,
            17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49
        )
    }
}
