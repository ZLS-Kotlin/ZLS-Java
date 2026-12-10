package com.zephy.zls.seymour

import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln1p
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object SeymourHelper {
    const val VERSION = 2

    const val FLAG_FADE = 1
    const val FLAG_ANALYZER = 2

    const val MODE_CIE_76 = 0
    const val MODE_CAM16_UCS = 1

    const val OUT_BEST_INDEX = 0
    const val OUT_BEST_ABS = 1
    const val OUT_BEST_VIS = 2
    const val OUT_BEST_TIER = 3
    const val OUT_HIT_COUNT = 4
    const val OUT_HEADER = 5
    const val HIT_STRIDE = 4

    private const val PARALLEL_BATCH_THRESHOLD = 64

    private val GAMMA_LUT = DoubleArray(256) { i ->
        val v = i / 255.0
        if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private const val CIE_E = 216.0 / 24389.0
    private const val CIE_K = 24389.0 / 27.0
    private const val REF_X = 0.95047
    private const val REF_Y = 1.0
    private const val REF_Z = 1.08883

    private const val X_W = 95.047
    private const val Y_W = 100.0
    private const val Z_W = 108.883
    private const val L_A = (64.0 / PI) / 5.0
    private const val Y_B = 20.0
    private const val F_SURROUND = 1.0
    private const val C_SURROUND = 0.69
    private const val N_C = 1.0

    private val COS_2 = cos(2.0)
    private val SIN_2 = sin(2.0)

    private val N_BG = Y_B / Y_W
    private val Z_BG = 1.48 + sqrt(N_BG)
    private val N_BB = 0.725 * N_BG.pow(-0.2)
    private val N_CB = N_BB
    private val CZ = C_SURROUND * Z_BG
    private val ALPHA_SCALE = (1.64 - 0.29.pow(N_BG)).pow(0.73)
    private val T_SCALE = (50000.0 / 13.0) * N_C * N_CB

    private val F_L: Double
    private val F_L_ROOT: Double
    private val A_W: Double

    private val F00: Double
    private val F01: Double
    private val F02: Double
    private val F10: Double
    private val F11: Double
    private val F12: Double
    private val F20: Double
    private val F21: Double
    private val F22: Double

    init {
        val m16 = arrayOf(
            doubleArrayOf(0.401288, 0.650173, -0.051461),
            doubleArrayOf(-0.250268, 1.204414, 0.045854),
            doubleArrayOf(-0.002079, 0.048952, 0.953127),
        )
        val srgbToXyz = arrayOf(
            doubleArrayOf(0.4124564, 0.3575761, 0.1804375),
            doubleArrayOf(0.2126729, 0.7151522, 0.0721750),
            doubleArrayOf(0.0193339, 0.1191920, 0.9503041),
        )

        val rW = m16[0][0] * X_W + m16[0][1] * Y_W + m16[0][2] * Z_W
        val gW = m16[1][0] * X_W + m16[1][1] * Y_W + m16[1][2] * Z_W
        val bW = m16[2][0] * X_W + m16[2][1] * Y_W + m16[2][2] * Z_W

        val dAdapt = (F_SURROUND * (1.0 - (1.0 / 3.6) * exp((-L_A - 42.0) / 92.0))).coerceIn(0.0, 1.0)
        val dR = dAdapt * (Y_W / rW) + 1.0 - dAdapt
        val dG = dAdapt * (Y_W / gW) + 1.0 - dAdapt
        val dB = dAdapt * (Y_W / bW) + 1.0 - dAdapt

        val k = 1.0 / (5.0 * L_A + 1.0)
        val k4 = k * k * k * k
        F_L = 0.2 * k4 * (5.0 * L_A) + 0.1 * (1.0 - k4) * (1.0 - k4) * cbrt(5.0 * L_A)
        F_L_ROOT = F_L.pow(0.25)

        val rWa = compressCone(F_L * dR * rW / 100.0)
        val gWa = compressCone(F_L * dG * gW / 100.0)
        val bWa = compressCone(F_L * dB * bW / 100.0)
        A_W = (2.0 * rWa + gWa + bWa / 20.0) * N_BB

        val dVec = doubleArrayOf(dR, dG, dB)
        val fused = Array(3) { row ->
            DoubleArray(3) { col ->
                val sum = m16[row][0] * srgbToXyz[0][col] +
                    m16[row][1] * srgbToXyz[1][col] +
                    m16[row][2] * srgbToXyz[2][col]
                sum * dVec[row] * F_L
            }
        }
        F00 = fused[0][0]; F01 = fused[0][1]; F02 = fused[0][2]
        F10 = fused[1][0]; F11 = fused[1][1]; F12 = fused[1][2]
        F20 = fused[2][0]; F21 = fused[2][1]; F22 = fused[2][2]
    }

    private fun compressCone(vFl: Double): Double {
        if (vFl >= 0.0) {
            val t = vFl.pow(0.42)
            return 400.0 * t / (t + 27.13)
        }
        val t = (-vFl).pow(0.42)
        return -400.0 * t / (t + 27.13)
    }

    private class Rgb3Cache {
        companion object {
            const val BITS = 14
            const val SIZE = 1 shl BITS
            const val SHIFT = 32 - BITS
        }

        val keys = IntArray(SIZE) { -1 }
        val c0 = DoubleArray(SIZE)
        val c1 = DoubleArray(SIZE)
        val c2 = DoubleArray(SIZE)

        inline fun lookupCam16(rgb24: Int): Int {
            val slot = (rgb24 * -1640531527) ushr SHIFT
            if (keys[slot] == rgb24) return slot
            computeCam16UcsInto(rgb24, slot, c0, c1, c2)
            keys[slot] = rgb24
            return slot
        }

        inline fun lookupLab(rgb24: Int): Int {
            val slot = (rgb24 * -1640531527) ushr SHIFT
            if (keys[slot] == rgb24) return slot
            computeLabInto(rgb24, slot, c0, c1, c2)
            keys[slot] = rgb24
            return slot
        }
    }

    private val cam16ThreadCache = ThreadLocal.withInitial { Rgb3Cache() }
    private val labThreadCache = ThreadLocal.withInitial { Rgb3Cache() }

    private fun computeCam16UcsInto(rgb24: Int, idx: Int, outJ: DoubleArray, outA: DoubleArray, outB: DoubleArray) {
        val rl = GAMMA_LUT[(rgb24 ushr 16) and 0xFF]
        val gl = GAMMA_LUT[(rgb24 ushr 8) and 0xFF]
        val bl = GAMMA_LUT[rgb24 and 0xFF]

        val rFl = F00 * rl + F01 * gl + F02 * bl
        val gFl = F10 * rl + F11 * gl + F12 * bl
        val bFl = F20 * rl + F21 * gl + F22 * bl

        val rA = compressCone(rFl)
        val gA = compressCone(gFl)
        val bA = compressCone(bFl)

        val a = rA + (-12.0 * gA + bA) / 11.0
        val b = (rA + gA - 2.0 * bA) / 9.0
        val u = (20.0 * rA + 20.0 * gA + 21.0 * bA) / 20.0
        val p2 = (40.0 * rA + 20.0 * gA + bA) / 20.0
        val achrom = p2 * N_BB
        if (achrom <= 0.0) {
            outJ[idx] = 0.0
            outA[idx] = 0.0
            outB[idx] = 0.0
            return
        }

        val j = 100.0 * (achrom / A_W).pow(CZ)
        val jPrime = (1.7 * j) / (1.0 + 0.007 * j)
        val hypot = sqrt(a * a + b * b)
        if (hypot == 0.0) {
            outJ[idx] = jPrime
            outA[idx] = 0.0
            outB[idx] = 0.0
            return
        }

        val cosH = a / hypot
        val sinH = b / hypot
        val eT = 0.25 * (cosH * COS_2 - sinH * SIN_2 + 3.8)
        val t = T_SCALE * eT * hypot / (u + 0.305)
        val alpha = t.pow(0.9) * ALPHA_SCALE
        val chroma = alpha * sqrt(j / 100.0)
        val colorfulness = chroma * F_L_ROOT
        val mPrime = ln1p(0.0228 * colorfulness) / 0.0228

        outJ[idx] = jPrime
        outA[idx] = mPrime * cosH
        outB[idx] = mPrime * sinH
    }

    private fun labF(value: Double): Double =
        if (value > CIE_E) cbrt(value) else (CIE_K * value + 16.0) / 116.0

    private fun computeLabInto(rgb24: Int, idx: Int, outL: DoubleArray, outA: DoubleArray, outB: DoubleArray) {
        val rl = GAMMA_LUT[(rgb24 ushr 16) and 0xFF]
        val gl = GAMMA_LUT[(rgb24 ushr 8) and 0xFF]
        val bl = GAMMA_LUT[rgb24 and 0xFF]

        val fx = labF((0.4124 * rl + 0.3576 * gl + 0.1805 * bl) / REF_X)
        val fy = labF((0.2126 * rl + 0.7152 * gl + 0.0722 * bl) / REF_Y)
        val fz = labF((0.0193 * rl + 0.1192 * gl + 0.9505 * bl) / REF_Z)

        outL[idx] = 116.0 * fy - 16.0
        outA[idx] = 500.0 * (fx - fy)
        outB[idx] = 200.0 * (fy - fz)
    }

    private fun packRgb(r: Int, g: Int, b: Int): Int =
        ((r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255))

    class Table internal constructor(
        r: DoubleArray, g: DoubleArray, b: DoubleArray,
        l: DoubleArray, a: DoubleArray, bLab: DoubleArray,
        flags: ByteArray,
    ) {
        val size: Int = r.size
        internal val rInt = IntArray(size) { r[it].toInt().coerceIn(0, 255) }
        internal val gInt = IntArray(size) { g[it].toInt().coerceIn(0, 255) }
        internal val bInt = IntArray(size) { b[it].toInt().coerceIn(0, 255) }
        internal val l = l.copyOf()
        internal val a = a.copyOf()
        internal val bLab = bLab.copyOf()
        internal val jCam = DoubleArray(size)
        internal val aCam = DoubleArray(size)
        internal val bCam = DoubleArray(size)
        internal val flags = flags.copyOf()

        init {
            for (i in 0 until size) {
                computeCam16UcsInto(
                    (rInt[i] shl 16) or (gInt[i] shl 8) or bInt[i],
                    i,
                    jCam, aCam, bCam,
                )
            }
        }
    }

    @JvmStatic
    fun createTable(
        r: DoubleArray, g: DoubleArray, b: DoubleArray,
        l: DoubleArray, a: DoubleArray, bLab: DoubleArray,
        flags: ByteArray,
    ): Table {
        val n = r.size
        require(g.size == n && b.size == n && l.size == n && a.size == n && bLab.size == n && flags.size == n) {
            "SeymourHelper table arrays differ in length"
        }
        return Table(r, g, b, l, a, bLab, flags)
    }

    @JvmStatic
    fun newDoubleArray(size: Int): DoubleArray = DoubleArray(size)

    @JvmStatic
    fun newIntArray(size: Int): IntArray = IntArray(size)

    @JvmStatic
    fun newByteArray(size: Int): ByteArray = ByteArray(size)

    @JvmStatic
    fun cam16ucsFromRgb(r: Int, g: Int, b: Int): DoubleArray {
        val rgb24 = packRgb(r, g, b)
        val cache = cam16ThreadCache.get()
        val slot = cache.lookupCam16(rgb24)
        return doubleArrayOf(cache.c0[slot], cache.c1[slot], cache.c2[slot])
    }

    @JvmStatic
    fun cam16ucsDistanceRgb(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Double {
        val rgb1 = packRgb(r1, g1, b1)
        val rgb2 = packRgb(r2, g2, b2)
        if (rgb1 == rgb2) return 0.0
        val cache = cam16ThreadCache.get()
        val s1 = cache.lookupCam16(rgb1)
        val j1 = cache.c0[s1]; val a1 = cache.c1[s1]; val b1c = cache.c2[s1]
        val s2 = cache.lookupCam16(rgb2)
        val dj = j1 - cache.c0[s2]
        val da = a1 - cache.c1[s2]
        val db = b1c - cache.c2[s2]
        return sqrt(dj * dj + da * da + db * db)
    }

    @JvmStatic
    fun cam16ucsDistance(j1: Double, a1: Double, b1: Double, j2: Double, a2: Double, b2: Double): Double {
        val dj = j1 - j2
        val da = a1 - a2
        val db = b1 - b2
        return sqrt(dj * dj + da * da + db * db)
    }

    @JvmStatic
    fun cie76Distance(l1: Double, a1: Double, b1: Double, l2: Double, a2: Double, b2: Double): Double {
        val dl = l1 - l2
        val da = a1 - a2
        val db = b1 - b2
        return sqrt(dl * dl + da * da + db * db)
    }

    @JvmStatic
    fun scan(
        table: Table, mode: Int,
        r1: Double, g1: Double, b1: Double,
        l1: Double, a1: Double, bLab1: Double,
        passes: ByteArray?, analyzerOnly: Boolean,
        t0: Double, t1: Double, t2: Double, t3: Double,
        normalAbsTol: Double, normalVisTol: Double, fadeAbsTol: Double, fadeVisTol: Double,
    ): DoubleArray {
        val ri = r1.toInt().coerceIn(0, 255)
        val gi = g1.toInt().coerceIn(0, 255)
        val bi = b1.toInt().coerceIn(0, 255)
        val c0: Double
        val c1: Double
        val c2: Double
        if (mode == MODE_CIE_76) {
            c0 = l1; c1 = a1; c2 = bLab1
        } else {
            val cache = cam16ThreadCache.get()
            val slot = cache.lookupCam16((ri shl 16) or (gi shl 8) or bi)
            c0 = cache.c0[slot]; c1 = cache.c1[slot]; c2 = cache.c2[slot]
        }
        return scanInternal(
            table, mode,
            ri, gi, bi, c0, c1, c2,
            passes, analyzerOnly,
            sqTol(t0), sqTol(t1), sqTol(t2), sqTol(t3),
            normalAbsTol, sqTol(normalVisTol), fadeAbsTol, sqTol(fadeVisTol),
        )
    }

    @JvmStatic
    fun scanBatch(
        table: Table, mode: Int,
        rgb24s: IntArray,
        passes: ByteArray?, analyzerOnly: Boolean,
        t0: Double, t1: Double, t2: Double, t3: Double,
        normalAbsTol: Double, normalVisTol: Double, fadeAbsTol: Double, fadeVisTol: Double,
    ): Array<DoubleArray> {
        val count = rgb24s.size
        val results = arrayOfNulls<DoubleArray>(count)
        if (count == 0) return emptyArray()

        val t0Sq = sqTol(t0)
        val t1Sq = sqTol(t1)
        val t2Sq = sqTol(t2)
        val t3Sq = sqTol(t3)
        val normalVisTolSq = sqTol(normalVisTol)
        val fadeVisTolSq = sqTol(fadeVisTol)
        val isCie76 = mode == MODE_CIE_76

        val runOne = { idx: Int ->
            val rgb24 = rgb24s[idx] and 0xFFFFFF
            val ri = (rgb24 ushr 16) and 0xFF
            val gi = (rgb24 ushr 8) and 0xFF
            val bi = rgb24 and 0xFF
            val cache = if (isCie76) labThreadCache.get() else cam16ThreadCache.get()
            val slot = if (isCie76) cache.lookupLab(rgb24) else cache.lookupCam16(rgb24)
            results[idx] = scanInternal(
                table, mode,
                ri, gi, bi, cache.c0[slot], cache.c1[slot], cache.c2[slot],
                passes, analyzerOnly,
                t0Sq, t1Sq, t2Sq, t3Sq,
                normalAbsTol, normalVisTolSq, fadeAbsTol, fadeVisTolSq,
            )
        }

        if (count >= PARALLEL_BATCH_THRESHOLD) {
            IntStream.range(0, count).parallel().forEach(runOne)
        } else {
            for (idx in 0 until count) runOne(idx)
        }

        @Suppress("UNCHECKED_CAST")
        return results as Array<DoubleArray>
    }

    private fun sqTol(v: Double): Double = if (v < 0.0) -1.0 else v * v

    private fun scanInternal(
        table: Table, mode: Int,
        r1: Int, g1: Int, b1: Int,
        c0: Double, c1: Double, c2: Double,
        passes: ByteArray?, analyzerOnly: Boolean,
        t0Sq: Double, t1Sq: Double, t2Sq: Double, t3Sq: Double,
        normalAbsTol: Double, normalVisTolSq: Double, fadeAbsTol: Double, fadeVisTolSq: Double,
    ): DoubleArray {
        val n = table.size
        val rs = table.rInt
        val gs = table.gInt
        val bs = table.bInt
        val arr0: DoubleArray
        val arr1: DoubleArray
        val arr2: DoubleArray
        if (mode == MODE_CIE_76) {
            arr0 = table.l
            arr1 = table.a
            arr2 = table.bLab
        } else {
            arr0 = table.jCam
            arr1 = table.aCam
            arr2 = table.bCam
        }
        val flags = table.flags

        var out = DoubleArray(OUT_HEADER + HIT_STRIDE * 16)
        var hits = 0

        var bestIndex = -1
        var bestAbs = 0
        var bestVisSq = 0.0
        var bestTier = 0
        var bestPriority = 0

        for (i in 0 until n) {
            val f = flags[i].toInt()
            if (analyzerOnly && (f and FLAG_ANALYZER) == 0) continue
            val isFade = (f and FLAG_FADE) != 0

            val d0 = c0 - arr0[i]
            val d1 = c1 - arr1[i]
            val d2 = c2 - arr2[i]
            val visSq = d0 * d0 + d1 * d1 + d2 * d2
            val tier = if (visSq <= t0Sq) 0 else if (visSq <= t1Sq) 1 else if (visSq <= t2Sq) 2 else if (visSq <= t3Sq) 3 else 4

            val priority = if (tier >= 3) -1 else if (isFade) 1 else 2
            val becomesBest = when {
                bestIndex < 0 -> true
                priority != bestPriority -> priority > bestPriority
                else -> visSq < bestVisSq
            }

            var absDist = -1
            if (becomesBest) {
                absDist = abs(r1 - rs[i]) + abs(g1 - gs[i]) + abs(b1 - bs[i])
                bestIndex = i
                bestAbs = absDist
                bestVisSq = visSq
                bestTier = tier
                bestPriority = priority
            }

            if (passes != null && passes[i].toInt() == 0) continue
            val visTolSq = if (isFade) fadeVisTolSq else normalVisTolSq
            val matched = if (visSq <= visTolSq) {
                if (absDist < 0) absDist = abs(r1 - rs[i]) + abs(g1 - gs[i]) + abs(b1 - bs[i])
                true
            } else {
                val absTol = if (isFade) fadeAbsTol else normalAbsTol
                if (absDist >= 0) {
                    absDist <= absTol
                } else {
                    val dr = abs(r1 - rs[i])
                    if (dr <= absTol) {
                        val drg = dr + abs(g1 - gs[i])
                        if (drg <= absTol) {
                            absDist = drg + abs(b1 - bs[i])
                            absDist <= absTol
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                }
            }

            if (matched) {
                val at = OUT_HEADER + hits * HIT_STRIDE
                if (at + HIT_STRIDE > out.size) out = out.copyOf(out.size * 2)
                out[at] = i.toDouble()
                out[at + 1] = absDist.toDouble()
                out[at + 2] = sqrt(visSq)
                out[at + 3] = tier.toDouble()
                hits++
            }
        }

        out[OUT_BEST_INDEX] = bestIndex.toDouble()
        out[OUT_BEST_ABS] = bestAbs.toDouble()
        out[OUT_BEST_VIS] = if (bestIndex >= 0) sqrt(bestVisSq) else 0.0
        out[OUT_BEST_TIER] = bestTier.toDouble()
        out[OUT_HIT_COUNT] = hits.toDouble()
        return out.copyOf(OUT_HEADER + hits * HIT_STRIDE)
    }
}
