package com.sanabelapps.ektebli.asr

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Streaming mono resampler to 16 kHz: windowed-sinc low-pass, one filter per output phase. */
class Resampler(from: Int, to: Int = 16000) {
    private val g = gcd(from, to)
    private val up = to / g
    private val down = from / g
    private val half: Int
    private val filters: Array<FloatArray>
    private var buf: FloatArray
    private var have: Int
    private var pos: Int // input index of the next output, within buf
    private var phase = 0

    init {
        val cut = min(1.0, to.toDouble() / from) * 0.94
        half = ceil(12 / cut).toInt()
        filters = Array(up) { p ->
            val f = DoubleArray(2 * half) { i ->
                val x = i - half + 1 - p.toDouble() / up
                val w = x / half
                if (w <= -1 || w >= 1) 0.0
                else (if (x == 0.0) cut else sin(PI * cut * x) / (PI * x)) * (0.42 + 0.5 * cos(PI * w) + 0.08 * cos(2 * PI * w))
            }
            val s = f.sum()
            FloatArray(f.size) { (f[it] / s).toFloat() }
        }
        buf = FloatArray(8192)
        have = half - 1 // silence before the start
        pos = half - 1
    }

    /** Hands resampled audio to [out] (a new array each time). */
    fun push(x: FloatArray, n: Int, out: (FloatArray) -> Unit) {
        if (up == down) return out(x.copyOf(n))
        if (have + n > buf.size) buf = buf.copyOf(max(buf.size * 2, have + n))
        System.arraycopy(x, 0, buf, have, n)
        have += n
        val y = FloatArray((n.toLong() * up / down).toInt() + half + 2)
        var k = 0
        while (pos + half < have) {
            val f = filters[phase]
            val b = pos - half + 1
            var s = 0f
            for (i in f.indices) s += f[i] * buf[b + i]
            y[k++] = s
            phase += down
            pos += phase / up
            phase %= up
        }
        val drop = min(pos - half + 1, have)
        System.arraycopy(buf, drop, buf, 0, have - drop)
        have -= drop
        pos -= drop
        if (k > 0) out(y.copyOf(k))
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
