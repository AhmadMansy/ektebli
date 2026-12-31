package com.sanabelapps.ektebli.kb

import java.io.File
import kotlin.math.ln

/** The words this person uses and which follow which. Stays in one small file on the phone. */
class Learned(private val file: File) {
    private class Word(var form: String, var count: Int)

    private val words = HashMap<String, Word>() // lower case -> as written
    private val pairs = HashMap<String, HashMap<String, Int>>()
    private var pairCount = 0
    private var dirty = false

    init {
        if (file.exists()) for (l in file.readLines()) {
            val p = l.split('\t')
            val n = p.getOrNull(1)?.toIntOrNull() ?: continue
            if (p.size == 2) words[p[0].lowercase()] = Word(p[0], n)
            else if (p.size == 3) { pairs.getOrPut(p[0]) { HashMap() }[p[2]] = n; pairCount++ }
        }
    }

    /** [start]: the capital may only be there because a sentence starts. */
    @Synchronized
    fun add(word: String, previous: String, start: Boolean, times: Int = 1) {
        if (word.length !in 2..24 || word.none { it.isLetter() } || word.any { it.isDigit() }) return
        val key = word.lowercase()
        val w = words.getOrPut(key) { Word(if (start) key else word, 0) }
        if (!start) w.form = word
        w.count += times
        if (previous.length in 1..24 && previous.none { it.isDigit() }) {
            val next = pairs.getOrPut(previous.lowercase()) { HashMap() }
            if (next.put(key, (next[key] ?: 0) + 1) == null) pairCount++
        }
        dirty = true
        if (words.size > MOST || pairCount > MOST * 3) fade()
    }

    /** Typed at least twice, or insisted on. */
    @Synchronized
    fun knows(word: String) = (words[word.lowercase()]?.count ?: 0) >= 2

    @Synchronized
    fun form(word: String) = words[word.lowercase()]?.takeIf { it.count >= 2 }?.form

    /** How much to prefer [word] after [previous]. */
    @Synchronized
    fun bonus(word: String, previous: String): Float {
        val key = word.lowercase()
        val own = words[key]?.count ?: 0
        val after = pairs[previous.lowercase()]?.get(key) ?: 0
        return 0.35f * ln(1f + own) + 1.3f * ln(1f + after)
    }

    @Synchronized
    fun startingWith(typed: String): List<Pair<String, Int>> {
        val t = fold(typed)
        return words.values.filter { it.count >= 2 && fold(it.form).startsWith(t) }.map { it.form to it.count }
    }

    /** Words that count as this person's. */
    @Synchronized
    fun often() = words.values.filter { it.count >= 2 }.map { it.form }

    @Synchronized
    fun after(previous: String, count: Int): List<String> =
        pairs[previous.lowercase()]?.entries?.sortedByDescending { it.value }?.take(count)?.map { words[it.key]?.form ?: it.key }.orEmpty()

    @Synchronized
    fun forget(word: String) {
        val key = word.lowercase()
        words.remove(key)
        pairs.remove(key)
        for (n in pairs.values) n.remove(key)
        dirty = true
    }

    private fun fade() {
        words.values.forEach { it.count /= 2 }
        words.values.removeAll { it.count == 0 }
        for (n in pairs.values) { n.entries.forEach { it.setValue(it.value / 2) }; n.values.removeAll { it == 0 } }
        pairs.values.removeAll { it.isEmpty() }
        pairCount = pairs.values.sumOf { it.size }
    }

    /** Takes in the words of a backup. */
    @Synchronized
    fun merge(other: File) {
        val more = Learned(other)
        for ((k, w) in more.words) words.getOrPut(k) { Word(w.form, 0) }.let { it.count = maxOf(it.count, w.count) }
        for ((a, n) in more.pairs) { val mine = pairs.getOrPut(a) { HashMap() }; for ((b, c) in n) if (mine.put(b, maxOf(c, mine[b] ?: 0)) == null) pairCount++ }
        dirty = true
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        val b = StringBuilder()
        for (w in words.values) b.append(w.form).append('\t').append(w.count).append('\n')
        for ((a, n) in pairs) for ((w, c) in n) b.append(a).append('\t').append(c).append('\t').append(w).append('\n')
        replace(file, b.toString().toByteArray())
        dirty = false
    }

    companion object {
        private const val MOST = 6000

        /** Never leaves half a file behind. */
        fun replace(file: File, bytes: ByteArray) {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }
}
