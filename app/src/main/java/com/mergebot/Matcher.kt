package com.mergebot

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.sqrt

const val G = 16                      // each slot is shrunk to a 16x16 colour thumbnail

class Board(val n: Int) {
    val sigs = arrayOfNulls<FloatArray>(n)
    val empty = BooleanArray(n)
}

/**
 * Game-agnostic logic: no per-game templates. A slot is "empty" if it is a flat colour,
 * and two slots are "the same item" if their thumbnails look (almost) identical.
 */
object Matcher {
    private var emptySig: FloatArray? = null
    /** Smallest distance between any two non-empty slots in the last findPair call (for the status line). */
    var closest = -1f

    fun signature(bmp: Bitmap, cx: Int, cy: Int, hx: Int, hy: Int): FloatArray {
        val x0 = (cx - hx).coerceIn(0, bmp.width - 1)
        val y0 = (cy - hy).coerceIn(0, bmp.height - 1)
        val w = minOf(2 * hx, bmp.width - x0)
        val h = minOf(2 * hy, bmp.height - y0)
        val out = FloatArray(G * G * 3)
        if (w < G || h < G) return out
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, x0, y0, w, h)
        val cnt = IntArray(G * G)
        for (y in 0 until h) {
            val gy = y * G / h
            for (x in 0 until w) {
                val k = gy * G + x * G / w
                val c = px[y * w + x]
                out[k * 3] += ((c shr 16) and 255).toFloat()
                out[k * 3 + 1] += ((c shr 8) and 255).toFloat()
                out[k * 3 + 2] += (c and 255).toFloat()
                cnt[k]++
            }
        }
        for (k in 0 until G * G) {
            val c = maxOf(1, cnt[k]).toFloat()
            out[k * 3] /= c; out[k * 3 + 1] /= c; out[k * 3 + 2] /= c
        }
        return out
    }

    fun dist(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += abs(a[i] - b[i])
        return s / a.size
    }

    private fun lumStd(s: FloatArray): Float {
        val n = s.size / 3
        val l = FloatArray(n) { 0.299f * s[it * 3] + 0.587f * s[it * 3 + 1] + 0.114f * s[it * 3 + 2] }
        val m = l.average().toFloat()
        var v = 0f
        for (x in l) v += (x - m) * (x - m)
        return sqrt(v / n)
    }

    fun classify(board: Board) {
        // a flat-coloured slot is an empty slot; remember what "empty" looks like in this game
        for (i in 0 until board.n) {
            val s = board.sigs[i] ?: continue
            if (lumStd(s) < 8f) emptySig = s
        }
        for (i in 0 until board.n) {
            val s = board.sigs[i] ?: continue
            val e = emptySig
            board.empty[i] = lumStd(s) < 8f || (e != null && dist(s, e) < 6f)
        }
    }

    /** Best (most identical) pair of non-empty slots, skipping pairs already known not to merge. */
    fun findPair(b: Board, tol: Float, failed: Set<Int>): IntArray? {
        var best: IntArray? = null
        var bd = Float.MAX_VALUE
        var any = Float.MAX_VALUE
        for (i in 0 until b.n) {
            if (b.empty[i]) continue
            for (j in i + 1 until b.n) {
                if (b.empty[j] || (i * 64 + j) in failed) continue
                val d = dist(b.sigs[i]!!, b.sigs[j]!!)
                if (d < any) any = d
                if (d < tol && d < bd) { bd = d; best = intArrayOf(i, j) }
            }
        }
        closest = if (any == Float.MAX_VALUE) -1f else any
        return best
    }
}
