package com.sanabelapps.ektebli.kb

import java.io.File

/** Where this person's finger really lands on each key, so near misses go to the key that was meant. */
class Thumb(private val file: File) {
    private class Spot(var x: Float, var n: Int)
    private val spots = HashMap<String, Spot>()
    private var last: Pair<String, Float>? = null
    private var dirty = false

    init {
        if (file.exists()) for (l in file.readLines()) {
            val p = l.split('\t')
            if (p.size == 3) spots[p[0]] = Spot(p[1].toFloatOrNull() ?: continue, p[2].toIntOrNull() ?: continue)
        }
    }

    /** How far from the middle of [key] the finger usually lands, in key widths; 0 until it is known. */
    fun shift(key: String): Float = spots[key]?.let { (it.x * minOf(it.n, SURE) / SURE).coerceIn(-MOST, MOST) } ?: 0f

    /** A tap [x] key widths from the middle of [key]. It counts once the next tap shows it was no mistake. */
    fun tapped(key: String, x: Float) { keep(); if (x in -0.8f..0.8f) last = key to x }

    /** The last tap was taken back. */
    fun wrong() { last = null }

    private fun keep() {
        val (key, x) = last ?: return
        last = null
        val s = spots.getOrPut(key) { Spot(0f, 0) }
        s.n++
        s.x += (x - s.x) / minOf(s.n, 60)
        dirty = true
    }

    fun save() {
        keep()
        if (!dirty) return
        Learned.replace(file, spots.entries.joinToString("") { "${it.key}\t${it.value.x}\t${it.value.n}\n" }.toByteArray())
        dirty = false
    }

    fun forget() { spots.clear(); last = null; dirty = false; file.delete() }

    private companion object {
        const val MOST = 0.18f
        /** Taps before a key's habit counts in full. */
        const val SURE = 25
    }
}
