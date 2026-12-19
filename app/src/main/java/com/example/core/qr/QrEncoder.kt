package com.example.core.qr

/**
 * Pure JVM zero-dependency ISO/IEC 18004 QR Code matrix generator (Byte mode, ECC level M, Versions 1..4).
 * Supports UTF-8 payloads up to 62 bytes (e.g., `dgszme://zone/29`, `PTW:EQ:342101PA001`).
 * Mirrors web/js/core/qrEncoder.js identically.
 */
object QrEncoder {

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val totalDataCodewords: Int,
        val eccCodewordsPerBlock: Int,
        val alignmentCenters: IntArray
    )

    // Single-block ECC-M specs for Versions 1..4 (ISO/IEC 18004 Table 9)
    private val VERSION_SPECS = arrayOf(
        VersionSpec(1, 21, 16, 10, intArrayOf()),
        VersionSpec(2, 25, 28, 16, intArrayOf(6, 18)),
        VersionSpec(3, 29, 44, 26, intArrayOf(6, 22)),
        VersionSpec(4, 33, 64, 18, intArrayOf(6, 26)) // 2 blocks of 32 data + 18 ecc each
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

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun polyMul(p: IntArray, q: IntArray): IntArray {
        val out = IntArray(p.size + q.size - 1)
        for (i in p.indices) {
            for (j in q.indices) {
                out[i + j] = out[i + j] xor gfMul(p[i], q[j])
            }
        }
        return out
    }

    private fun rsGeneratorPoly(degree: Int): IntArray {
        var g = intArrayOf(1)
        for (i in 0 until degree) {
            g = polyMul(g, intArrayOf(1, GF_EXP[i]))
        }
        return g
    }

    private fun rsComputeEcc(data: IntArray, eccCount: Int): IntArray {
        val gen = rsGeneratorPoly(eccCount)
        val buf = IntArray(data.size + eccCount)
        System.arraycopy(data, 0, buf, 0, data.size)
        for (i in data.indices) {
            val coef = buf[i]
            if (coef != 0) {
                for (j in 1 until gen.size) {
                    buf[i + j] = buf[i + j] xor gfMul(gen[j], coef)
                }
            }
        }
        return buf.copyOfRange(data.size, buf.size)
    }

    fun encode(text: String): Array<BooleanArray> {
        val payload = text.toByteArray(Charsets.UTF_8)
        // Byte mode: 4-bit mode + 8-bit length + payload bytes + terminator <= totalDataCodewords * 8
        val spec = VERSION_SPECS.firstOrNull { (it.totalDataCodewords - 2) >= payload.size }
            ?: error("QR payload too long (${payload.size} bytes; max 62 bytes for v4-M)")

        val bits = ArrayList<Int>(spec.totalDataCodewords * 8)
        fun pushBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
        }

        // Mode indicator: Byte = 0100
        pushBits(0b0100, 4)
        // Character count indicator (8 bits for versions 1..9)
        pushBits(payload.size, 8)
        for (b in payload) pushBits(b.toInt() and 0xFF, 8)

        val capacityBits = spec.totalDataCodewords * 8
        val terminator = minOf(4, capacityBits - bits.size)
        pushBits(0, terminator)
        while (bits.size % 8 != 0) bits.add(0)

        val dataCodewords = IntArray(spec.totalDataCodewords)
        val byteCount = bits.size / 8
        for (i in 0 until byteCount) {
            var v = 0
            for (k in 0 until 8) v = (v shl 1) or bits[i * 8 + k]
            dataCodewords[i] = v
        }
        var padIdx = 0
        for (i in byteCount until spec.totalDataCodewords) {
            dataCodewords[i] = if (padIdx % 2 == 0) 0xEC else 0x11
            padIdx++
        }

        val stream: IntArray = if (spec.version == 4) {
            // Version 4-M uses 2 interleaved blocks of 32 data + 18 ecc codewords
            val b1 = dataCodewords.copyOfRange(0, 32)
            val b2 = dataCodewords.copyOfRange(32, 64)
            val e1 = rsComputeEcc(b1, spec.eccCodewordsPerBlock)
            val e2 = rsComputeEcc(b2, spec.eccCodewordsPerBlock)
            val out = IntArray(dataCodewords.size + e1.size + e2.size)
            var p = 0
            for (i in 0 until 32) {
                out[p++] = b1[i]
                out[p++] = b2[i]
            }
            for (i in e1.indices) {
                out[p++] = e1[i]
                out[p++] = e2[i]
            }
            out
        } else {
            val ecc = rsComputeEcc(dataCodewords, spec.eccCodewordsPerBlock)
            val out = IntArray(dataCodewords.size + ecc.size)
            System.arraycopy(dataCodewords, 0, out, 0, dataCodewords.size)
            System.arraycopy(ecc, 0, out, dataCodewords.size, ecc.size)
            out
        }

        val n = spec.size
        val base = Array(n) { BooleanArray(n) }
        val isFunc = Array(n) { BooleanArray(n) }

        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until n && c in 0 until n) {
                base[r][c] = dark
                isFunc[r][c] = true
            }
        }

        // Finder patterns + separators
        fun placeFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = top + dr
                    val c = left + dc
                    val inBox = dr in 0..6 && dc in 0..6
                    val dark = inBox && (
                        dr == 0 || dr == 6 || dc == 0 || dc == 6 ||
                            (dr in 2..4 && dc in 2..4)
                        )
                    setFunc(r, c, dark)
                }
            }
        }
        placeFinder(0, 0)
        placeFinder(0, n - 7)
        placeFinder(n - 7, 0)

        // Timing patterns
        for (i in 8 until n - 8) {
            val dark = i % 2 == 0
            setFunc(6, i, dark)
            setFunc(i, 6, dark)
        }

        // Alignment patterns
        val centers = spec.alignmentCenters
        if (centers.isNotEmpty()) {
            for (cr in centers) {
                for (cc in centers) {
                    val overlapsFinder =
                        (cr <= 8 && cc <= 8) || (cr <= 8 && cc >= n - 9) || (cr >= n - 9 && cc <= 8)
                    if (overlapsFinder) continue
                    for (dr in -2..2) {
                        for (dc in -2..2) {
                            val d = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
                            setFunc(cr + dr, cc + dc, d != 1)
                        }
                    }
                }
            }
        }

        // Reserve format info + dark module
        for (i in 0..8) {
            if (!isFunc[8][i]) setFunc(8, i, false)
            if (!isFunc[i][8]) setFunc(i, 8, false)
        }
        for (i in 0..7) {
            if (!isFunc[8][n - 1 - i]) setFunc(8, n - 1 - i, false)
            if (!isFunc[n - 1 - i][8]) setFunc(n - 1 - i, 8, false)
        }
        setFunc(n - 8, 8, true)

        // Place data bits in zig-zag columns
        val totalBits = stream.size * 8
        var bitIndex = 0
        var col = n - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col-- // Skip vertical timing pattern
            val rowRange = if (upward) (n - 1 downTo 0) else (0 until n)
            for (r in rowRange) {
                for (offset in 0..1) {
                    val c = col - offset
                    if (!isFunc[r][c]) {
                        val dark = if (bitIndex < totalBits) {
                            val cw = stream[bitIndex ushr 3]
                            ((cw ushr (7 - (bitIndex and 7))) and 1) == 1
                        } else {
                            false
                        }
                        base[r][c] = dark
                        bitIndex++
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Try all 8 masks and pick lowest penalty score
        var bestMatrix = base
        var bestScore = Int.MAX_VALUE
        for (mask in 0 until 8) {
            val mat = Array(n) { r -> base[r].copyOf() }
            for (r in 0 until n) {
                for (c in 0 until n) {
                    if (isFunc[r][c]) continue
                    val invert = when (mask) {
                        0 -> (r + c) % 2 == 0
                        1 -> r % 2 == 0
                        2 -> c % 3 == 0
                        3 -> (r + c) % 3 == 0
                        4 -> ((r / 2) + (c / 3)) % 2 == 0
                        5 -> ((r * c) % 2) + ((r * c) % 3) == 0
                        6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
                        else -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
                    }
                    if (invert) mat[r][c] = !mat[r][c]
                }
            }
            writeFormatBits(mat, mask)
            val score = penaltyScore(mat)
            if (score < bestScore) {
                bestScore = score
                bestMatrix = mat
            }
        }
        return bestMatrix
    }

    private fun formatBitsForMask(mask: Int): Int {
        // Error correction level M = 00
        val data = (0b00 shl 3) or (mask and 0b111)
        var rem = data shl 10
        val poly = 0b10100110111
        for (i in 14 downTo 10) {
            if (((rem ushr i) and 1) != 0) {
                rem = rem xor (poly shl (i - 10))
            }
        }
        return ((data shl 10) or rem) xor 0b101010000010010
    }

    private fun writeFormatBits(mat: Array<BooleanArray>, mask: Int) {
        val n = mat.size
        val bits = formatBitsForMask(mask)
        fun bit(idx: Int): Boolean = ((bits ushr idx) and 1) == 1

        // Top-left copy (MSB = bit 14 -> LSB = bit 0)
        val cCoords = intArrayOf(0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8)
        val rCoords = intArrayOf(8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0)
        for (i in 0 until 15) {
            mat[rCoords[i]][cCoords[i]] = bit(14 - i)
        }
        // Bottom-left and top-right copies
        for (i in 0 until 7) mat[n - 1 - i][8] = bit(14 - i)
        for (i in 0 until 8) mat[8][n - 8 + i] = bit(7 - i)
    }

    private fun penaltyScore(mat: Array<BooleanArray>): Int {
        val n = mat.size
        var score = 0
        // Horizontal & vertical runs
        for (r in 0 until n) {
            var run = 1
            for (c in 1 until n) {
                if (mat[r][c] == mat[r][c - 1]) run++ else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        for (c in 0 until n) {
            var run = 1
            for (r in 1 until n) {
                if (mat[r][c] == mat[r - 1][c]) run++ else {
                    if (run >= 5) score += 3 + (run - 5)
                    run = 1
                }
            }
            if (run >= 5) score += 3 + (run - 5)
        }
        // 2x2 blocks
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val v = mat[r][c]
                if (v == mat[r][c + 1] && v == mat[r + 1][c] && v == mat[r + 1][c + 1]) score += 3
            }
        }
        return score
    }
}
