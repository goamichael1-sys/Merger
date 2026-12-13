package com.mergebot

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Works out how many slots lie between two slot centres by looking for the repeating pattern
 * (item, gap, item, gap...) in the screenshot. Game-agnostic, no templates.
 */
object Grid {
    /**
     * [a]..[b] = centre of the first and last slot along the axis being counted, [c0]..[c1] = the other axis,
     * all in bitmap pixels. Returns the slot count (1..12), or null if no clear pattern was found.
     */
    fun count(bmp: Bitmap, a: Float, b: Float, c0: Float, c1: Float, horizontal: Boolean): Int? {
        val len = abs(b - a)
        if (len < 20f) return 1
        val axisMax = (if (horizontal) bmp.width else bmp.height) - 2
        val crossMax = (if (horizontal) bmp.height else bmp.width) - 2
        val lo = (min(a, b) - 0.1f * len).toInt().coerceIn(0, axisMax - 8)
        val hi = (max(a, b) + 0.1f * len).toInt().coerceIn(lo + 8, axisMax)
        var cmin = min(c0, c1); var cmax = max(c0, c1)
        if (cmax - cmin < 60f) { val m = (cmin + cmax) / 2; cmin = m - 30; cmax = m + 30 }
        val cl = cmin.toInt().coerceIn(0, crossMax - 8)
        val ch = cmax.toInt().coerceIn(cl + 8, crossMax)

        val x0 = if (horizontal) lo else cl
        val y0 = if (horizontal) cl else lo
        val w = if (horizontal) hi - lo else ch - cl
        val h = if (horizontal) ch - cl else hi - lo
        if (w < 8 || h < 8) return null
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, x0, y0, w, h)
        fun gray(i: Int): Float {
            val c = px[i]
            return 0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)
        }

        // 1-D "how busy is the picture here" profile along the axis
        val n = hi - lo
        val prof = FloatArray(n)
        if (horizontal) {
            var y = 0
            while (y < h) { for (x in 0 until w - 1) prof[x] += abs(gray(y * w + x + 1) - gray(y * w + x)); y += 3 }
        } else {
            var x = 0
            while (x < w) { for (y in 0 until h - 1) prof[y] += abs(gray((y + 1) * w + x) - gray(y * w + x)); x += 3 }
        }
        // smooth, remove mean
        val sm = FloatArray(n)
        for (i in 0 until n) { var s = 0f; var k = 0; for (j in max(0, i - 2)..min(n - 1, i + 2)) { s += prof[j]; k++ }; sm[i] = s / k }
        val mean = sm.average().toFloat()
        for (i in 0 until n) sm[i] -= mean
        var v = 0f; for (x in sm) v += x * x
        val variance = v / n
        if (variance <= 1e-6f) return null

        fun corr(lag: Int): Float {
            if (lag <= 0 || lag >= n - 1) return -1f
            var s = 0f
            for (i in 0 until n - lag) s += sm[i] * sm[i + lag]
            return s / (n - lag) / variance
        }

        // try every possible count; the true one makes the profile line up with itself at that spacing
        val scores = HashMap<Int, Float>()
        for (c in 2..12) {
            val lag = len / (c - 1)
            if (lag < 30f) continue
            val l0 = lag.roundToInt()
            var best = -1f
            for (l in l0 - 2..l0 + 2) best = max(best, corr(l))
            val overlap = ((n - lag) / n).coerceAtLeast(0f)
            scores[c] = best * sqrt(overlap)
        }
        val top = scores.values.maxOrNull() ?: return null
        if (top < 0.25f) return null
        // the smallest spacing that still lines up is the real one (bigger spacings are just multiples of it)
        return scores.filter { it.value >= 0.8f * top }.keys.maxOrNull()
    }
}
