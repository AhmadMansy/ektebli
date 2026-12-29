package com.sanabelapps.ektebli.kb

import kotlin.math.abs
import kotlin.math.hypot

/** Swipe typing: finds the words whose keys lie along the finger's path. */
object Glide {
    private const val POINTS = 40

    /** Where the finger must pass for each letter, in key widths. */
    class Map(val centers: kotlin.collections.Map<Char, FloatArray>)

    /** [xs], [ys] in key widths. Best first. */
    fun decode(xs: FloatArray, ys: FloatArray, map: Map, words: Words, bonus: (String) -> Float = { 0f }, count: Int = 5): List<String> {
        if (xs.size < 2) return emptyList()
        val path = resample(xs, ys, xs.size) ?: return emptyList()
        val length = length(xs, ys, xs.size)
        val firsts = map.centers.filter { (_, c) -> hypot(c[0] - xs.first(), c[1] - ys.first()) < 1.2f }.keys
        val lasts = map.centers.filter { (_, c) -> hypot(c[0] - xs.last(), c[1] - ys.last()) < 1.2f }.keys
        val best = ArrayList<Pair<String, Float>>()
        val tx = FloatArray(32)
        val ty = FloatArray(32)
        for (f in firsts) words.startingWith(f) { word, key, weight ->
            if (key.length < 2 || key.last() !in lasts) return@startingWith
            var n = 0
            for (i in key.indices) {
                if (i > 0 && key[i] == key[i - 1]) continue
                val c = map.centers[key[i]] ?: return@startingWith
                tx[n] = c[0]; ty[n] = c[1]; n++
            }
            if (n < 2) return@startingWith
            val l = length(tx, ty, n)
            if (abs(l - length) > 1.5f + 0.35f * length) return@startingWith
            val ideal = resample(tx, ty, n) ?: return@startingWith
            var sum = 0f
            for (i in 0 until POINTS) sum += hypot(ideal[2 * i] - path[2 * i], ideal[2 * i + 1] - path[2 * i + 1])
            var far = 0f // letters the finger never came near
            for (i in 0 until n) {
                var d = Float.MAX_VALUE
                for (j in 0 until POINTS) d = minOf(d, hypot(tx[i] - path[2 * j], ty[i] - path[2 * j + 1]))
                far += maxOf(0f, d - 0.4f)
            }
            best += word to (weight * 0.45f + bonus(word) * 0.5f - 6f * sum / POINTS - 2.5f * far)
        }
        return best.sortedByDescending { it.second }.take(count).filter { it.second > -6f }.map { it.first }
    }

    private fun length(x: FloatArray, y: FloatArray, n: Int): Float {
        var l = 0f
        for (i in 1 until n) l += hypot(x[i] - x[i - 1], y[i] - y[i - 1])
        return l
    }

    /** [POINTS] points at equal distances along the line. */
    private fun resample(x: FloatArray, y: FloatArray, n: Int): FloatArray? {
        val total = length(x, y, n)
        if (total <= 0f) return null
        val out = FloatArray(POINTS * 2)
        var seg = 1
        var before = 0f
        var len = hypot(x[1] - x[0], y[1] - y[0])
        for (i in 0 until POINTS) {
            val at = total * i / (POINTS - 1)
            while (seg < n - 1 && before + len < at) { before += len; seg++; len = hypot(x[seg] - x[seg - 1], y[seg] - y[seg - 1]) }
            val f = if (len == 0f) 0f else ((at - before) / len).coerceIn(0f, 1f)
            out[2 * i] = x[seg - 1] + (x[seg] - x[seg - 1]) * f
            out[2 * i + 1] = y[seg - 1] + (y[seg] - y[seg - 1]) * f
        }
        return out
    }
}
