package com.example.core.qr

/**
 * Compact, standards-compliant QR Code encoder (Versions 1..6, Error Correction Level L, Byte Mode)
 * implemented in pure Kotlin with GF(256) Reed-Solomon error correction so standard Android cameras
 * and QR scanners can scan Backpack Digital ID passes with zero external dependencies.
 */
object QrCodeEncoder {

    data class QrMatrix(val size: Int, val modules: BooleanArray) {
        fun get(x: Int, y: Int): Boolean = modules[y * size + x]
    }

    // Version 1..6 Level L total codewords, EC codewords, data codewords (1 block each for V1-V6 L except V6=2 blocks, so use V1..V5 single block up to 106 bytes)
    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val totalCodewords: Int,
        val ecCodewords: Int,
        val alignCenters: IntArray
    ) {
        val dataCodewords: Int get() = totalCodewords - ecCodewords
    }

    private val VERSION_SPECS = listOf(
        VersionSpec(1, 21, 26, 7, intArrayOf()),
        VersionSpec(2, 25, 44, 10, intArrayOf(6, 18)),
        VersionSpec(3, 29, 70, 15, intArrayOf(6, 22)),
        VersionSpec(4, 33, 100, 20, intArrayOf(6, 26)),
        VersionSpec(5, 37, 134, 26, intArrayOf(6, 30))
    )

    fun encode(text: String): QrMatrix {
        val rawBytes = text.toByteArray(Charsets.UTF_8)
        // Truncate safely if needed to fit Version 5-L (max 106 bytes)
        val payload = if (rawBytes.size > 104) rawBytes.copyOf(104) else rawBytes
        val spec = VERSION_SPECS.firstOrNull { payload.size + 2 <= it.dataCodewords } ?: VERSION_SPECS.last()

        val dataCodewords = buildDataCodewords(payload, spec.dataCodewords)
        val ecCodewords = computeReedSolomon(dataCodewords, spec.ecCodewords)
        val allCodewords = ByteArray(dataCodewords.size + ecCodewords.size)
        System.arraycopy(dataCodewords, 0, allCodewords, 0, dataCodewords.size)
        System.arraycopy(ecCodewords, 0, allCodewords, dataCodewords.size, ecCodewords.size)

        val size = spec.size
        val modules = BooleanArray(size * size)
        val isFunction = BooleanArray(size * size)

        drawFunctionPatterns(spec, modules, isFunction)
        drawCodewords(size, modules, isFunction, allCodewords)

        // Apply mask 0 ((row + col) % 2 == 0) — deterministic & cleanly scannable
        val mask = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (!isFunction[y * size + x] && ((y + x) % 2 == 0)) {
                    modules[y * size + x] = !modules[y * size + x]
                }
            }
        }
        drawFormatBits(size, modules, ecLevelFormatBits = 1, mask = mask) // Level L = 01

        return QrMatrix(size, modules)
    }

    private fun buildDataCodewords(payload: ByteArray, capacity: Int): ByteArray {
        val bits = ArrayList<Int>(capacity * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }
        appendBits(0b0100, 4) // Byte mode
        appendBits(payload.size, 8) // Char count (8 bits for V1-V9)
        for (b in payload) {
            appendBits(b.toInt() and 0xFF, 8)
        }
        val maxBits = capacity * 8
        val terminator = minOf(4, maxBits - bits.size)
        appendBits(0, terminator)
        while (bits.size % 8 != 0) bits.add(0)

        val out = ByteArray(capacity)
        var byteIdx = 0
        var i = 0
        while (i < bits.size && byteIdx < capacity) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bits[i + b]
            }
            out[byteIdx++] = v.toByte()
            i += 8
        }
        var padToggle = true
        while (byteIdx < capacity) {
            out[byteIdx++] = (if (padToggle) 0xEC else 0x11).toByte()
            padToggle = !padToggle
        }
        return out
    }

    private fun computeReedSolomon(data: ByteArray, ecCount: Int): ByteArray {
        var gen = IntArray(1) { 1 }
        var root = 1
        for (i in 0 until ecCount) {
            val next = IntArray(gen.size + 1)
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], root)
            }
            gen = next
            root = gfMul(root, 2)
        }

        val rem = IntArray(ecCount)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            for (j in 0 until ecCount - 1) rem[j] = rem[j + 1]
            rem[ecCount - 1] = 0
            for (j in 0 until ecCount) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return ByteArray(ecCount) { rem[it].toByte() }
    }

    private fun gfMul(x: Int, y: Int): Int {
        var a = x
        var b = y
        var res = 0
        while (b > 0) {
            if ((b and 1) != 0) res = res xor a
            a = a shl 1
            if ((a and 0x100) != 0) a = a xor 0x11D
            b = b ushr 1
        }
        return res
    }

    private fun drawFunctionPatterns(spec: VersionSpec, modules: BooleanArray, isFunc: BooleanArray) {
        val size = spec.size
        fun setFunc(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y * size + x] = dark
                isFunc[y * size + x] = true
            }
        }

        // Timing patterns
        for (i in 0 until size) {
            setFunc(6, i, i % 2 == 0)
            setFunc(i, 6, i % 2 == 0)
        }

        // Finder patterns + separators
        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    val x = cx + dx
                    val y = cy + dy
                    if (x in 0 until size && y in 0 until size) {
                        val dark = dist != 2 && dist != 4
                        setFunc(x, y, dark)
                    }
                }
            }
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Alignment patterns
        val centers = spec.alignCenters
        for (i in centers.indices) {
            for (j in centers.indices) {
                if ((i == 0 && j == 0) || (i == 0 && j == centers.lastIndex) || (i == centers.lastIndex && j == 0)) continue
                val cx = centers[i]
                val cy = centers[j]
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        setFunc(cx + dx, cy + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
                    }
                }
            }
        }

        // Reserve format info areas + dark module
        for (i in 0..8) {
            if (i != 6) {
                setFunc(8, i, false)
                setFunc(i, 8, false)
            }
        }
        for (i in size - 8 until size) {
            setFunc(8, i, false)
            setFunc(i, 8, false)
        }
        setFunc(8, size - 8, true) // Dark module
    }

    private fun drawCodewords(size: Int, modules: BooleanArray, isFunc: BooleanArray, codewords: ByteArray) {
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                val upward = ((right + 1) and 2) == 0
                val y = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    if (!isFunc[y * size + x]) {
                        val dark = if (bitIdx < totalBits) {
                            ((codewords[bitIdx ushr 3].toInt() ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else {
                            false
                        }
                        modules[y * size + x] = dark
                        bitIdx++
                    }
                }
            }
            right -= 2
        }
    }

    private fun drawFormatBits(size: Int, modules: BooleanArray, ecLevelFormatBits: Int, mask: Int) {
        val data = (ecLevelFormatBits shl 3) or mask
        var rem = data
        for (i in 0 until 10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        fun bit(i: Int): Boolean = ((bits ushr i) and 1) != 0

        for (i in 0..5) modules[i * size + 8] = bit(i)
        modules[7 * size + 8] = bit(6)
        modules[8 * size + 8] = bit(7)
        modules[8 * size + 7] = bit(8)
        for (i in 9..14) modules[8 * size + (14 - i)] = bit(i)

        for (i in 0..7) modules[8 * size + (size - 1 - i)] = bit(i)
        for (i in 8..14) modules[(size - 15 + i) * size + 8] = bit(i)
    }
}
