package com.sanabelapps.ektebli.kb

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

/** A word as the keyboard compares it: no accents, tashkeel, hamza seats or apostrophes. */
fun fold(s: CharSequence): String {
    val b = StringBuilder(s.length)
    for (ch in s) {
        val c = ch.lowercaseChar()
        when {
            c == '\'' || c == '’' || c == 'ـ' || c in '\u064b'..'\u0652' || c == '\u0670' -> {}
            c.code < 0x80 -> b.append(c)
            c in "أإآٱ" -> b.append('ا')
            c == 'ة' -> b.append('ه')
            c == 'ى' || c == 'ئ' -> b.append('ي')
            c == 'ؤ' -> b.append('و')
            c.code in 0xC0..0x17F -> b.append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0])
            else -> b.append(c)
        }
    }
    return b.toString()
}

fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’' || c == 'ـ' || c.category == CharCategory.NON_SPACING_MARK

/** The word that ends at the cursor. */
fun lastWord(before: CharSequence): String {
    var i = before.length
    while (i > 0 && isWordChar(before[i - 1])) i--
    return before.substring(i).trimStart('\'', '’')
}

/** The word before [lastWord], if only spaces are between them: what the next word depends on. */
fun previousWord(before: CharSequence): String {
    val rest = before.substring(0, before.length - lastWord(before).length)
    return if (rest.endsWith(' ')) lastWord(rest.trimEnd(' ')) else ""
}

/** "hello" for "Hel" is "Hello", for "HEL" "HELLO". */
fun matchCase(typed: String, word: String) = when {
    typed.length > 1 && typed.any { it.isLetter() } && typed.none { it.isLowerCase() } && typed != typed.lowercase() -> word.uppercase()
    typed.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercaseChar() }
    else -> word
}

/** One language's word list ("word TAB frequency" lines) and the search for what was probably meant. */
class Words(lines: Sequence<String>, private val near: Set<Int> = emptySet()) {
    private val words: Array<String>
    private val keys: Array<String>
    private val weight: FloatArray
    private val shared: IntArray // letters in common with the key before

    init {
        class Row(val key: String, val word: String, val weight: Float)
        val rows = ArrayList<Row>(45_000)
        for (l in lines) {
            val tab = l.indexOf('\t')
            if (tab <= 0) continue
            val w = l.substring(0, tab)
            val f = fold(w)
            if (f.isNotEmpty() && f.length <= LONGEST) rows += Row(if (f == w) w else f, w, l.substring(tab + 1).trim().toInt() / 20f)
        }
        rows.sortWith { a, b -> a.key.compareTo(b.key) }
        words = Array(rows.size) { rows[it].word }
        keys = Array(rows.size) { rows[it].key }
        weight = FloatArray(rows.size) { rows[it].weight }
        shared = IntArray(rows.size) { if (it == 0) 0 else keys[it - 1].commonPrefixWith(keys[it]).length }
    }

    class Hit(val word: String, val score: Float, val weight: Float, val cost: Float, val whole: Boolean)

    val size get() = keys.size
    fun key(i: Int) = keys[i]
    fun word(i: Int) = words[i]
    fun weight(i: Int) = weight[i]

    /** How common [word] is, or 0 when it isn't in the list. */
    fun weight(word: String): Float {
        val f = fold(word)
        var best = 0f
        var i = from(f)
        while (i < keys.size && keys[i] == f) { if (words[i].equals(word.replace('’', '\''), ignoreCase = true)) best = max(best, weight[i]); i++ }
        return best
    }

    /** How common the commonest word with the folded form [key] is. */
    fun keyWeight(key: String): Float {
        var best = 0f
        var i = from(key)
        while (i < keys.size && keys[i] == key) best = max(best, weight[i++])
        return best
    }

    /** Where keys that start with [prefix] begin. */
    fun from(prefix: String, start: Int = 0, end: Int = keys.size): Int {
        var lo = start
        var hi = end
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (keys[mid] < prefix) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** The word as the list spells it ("i'm" is "I'm"), or null when it isn't there. */
    fun find(word: String): String? {
        val f = fold(word)
        if (f.isEmpty()) return null
        val plain = word.replace('’', '\'')
        var found: String? = null
        var i = from(f)
        while (i < keys.size && keys[i] == f) {
            if (words[i] == plain) return words[i]
            if (words[i].equals(plain, ignoreCase = true)) found = words[i]
            i++
        }
        return found
    }

    /** Completions and corrections of [typed], best first. */
    fun search(typed: String, count: Int = 8): List<Hit> {
        val t = fold(typed)
        val n = t.length
        if (n == 0 || n > LONGEST - 2) return emptyList()
        val most = if (n <= 2) 0f else if (n <= 5) 1f else 1.9f // how wrong a whole word may be
        val mostPrefix = if (n <= 3) 0f else 1f
        val plain = typed.lowercase().replace('’', '\'')
        val best = ArrayList<Hit>()
        val rows = Array(LONGEST + 1) { FloatArray(n + 1) }
        for (j in 1..n) rows[0][j] = j * EXTRA
        val prefix = FloatArray(LONGEST + 1) { Float.MAX_VALUE }
        var dead = Int.MAX_VALUE
        for (i in keys.indices) {
            val lcp = shared[i]
            if (lcp >= dead) continue
            dead = Int.MAX_VALUE
            val k = keys[i]
            for (d in lcp + 1..k.length) {
                val up = rows[d - 1]
                val row = rows[d]
                val c = k[d - 1]
                row[0] = d * MISSING
                var least = row[0]
                for (j in 1..n) {
                    val u = t[j - 1]
                    var v = up[j - 1] + if (u == c) 0f else if (near.contains(pair(u, c))) 0.6f else 1f
                    v = min(v, up[j] + if (d > 1 && k[d - 2] == c) 0.5f else MISSING)
                    v = min(v, row[j - 1] + if (j > 1 && t[j - 2] == u) 0.5f else EXTRA)
                    if (d > 1 && j > 1 && c == t[j - 2] && k[d - 2] == u) v = min(v, rows[d - 2][j - 2] + 0.7f)
                    row[j] = v
                    least = min(least, v)
                }
                prefix[d] = min(prefix[d - 1], row[n])
                if (least > most && prefix[d] > mostPrefix) { dead = d; break }
            }
            if (dead != Int.MAX_VALUE || weight[i] == 0f) continue
            val whole = rows[k.length][n]
            val start = prefix[k.length]
            var score = -100f
            var cost = 0f
            if (whole <= most) {
                cost = whole
                score = weight[i] - 2.2f * whole + (if (whole == 0f) 3f else 0f)
                if (whole == 0f && !words[i].equals(plain, ignoreCase = true)) { score -= 0.5f; cost = 0.1f }
            }
            if (k.length > n && start <= mostPrefix) {
                val s = weight[i] - 0.25f * min(k.length - n, 6) - 2.2f * start - 0.3f
                if (s > score) { score = s; cost = -1f }
            }
            if (score > -100f) offer(best, Hit(words[i], score, weight[i], cost, cost >= 0f), count)
        }
        return best
    }

    /** What to write instead of [typed] when it is finished; null to leave it alone. */
    fun correct(typed: String): String? {
        if (typed.any { it.isDigit() } || typed.drop(1).any { it.isUpperCase() }) return null
        val known = find(typed)
        if (known != null && known != typed && known.any(Char::isUpperCase) && typed.none(Char::isUpperCase)) return known
        val hits = search(typed, 12)
        val hit = hits.firstOrNull { it.whole && (known == null || it.word != known) } ?: return null
        if (known != null) {
            // the list has a few common typos ("yhe"): rare, and one slip away from one of the commonest words
            val own = hits.firstOrNull { it.word == known }?.weight ?: return null
            return if (own < 2.6f && hit.weight > 6.4f && hit.cost <= 0.7f) matchCase(typed, hit.word) else null
        }
        if (hit.weight < 3f) return null
        return matchCase(typed, hit.word)
    }

    /** Calls [f] with each word whose first key is [first]. */
    fun startingWith(first: Char, f: (word: String, key: String, weight: Float) -> Unit) {
        var i = from(first.toString())
        while (i < keys.size && keys[i][0] == first) { if (weight[i] > 0f) f(words[i], keys[i], weight[i]); i++ }
    }

    companion object {
        private const val LONGEST = 24
        private const val EXTRA = 0.9f // a letter too many
        private const val MISSING = 0.8f
        fun pair(a: Char, b: Char) = (max(a.code, b.code) shl 16) or min(a.code, b.code)

        private fun offer(best: ArrayList<Hit>, h: Hit, count: Int) {
            if (best.size == count && best.last().score >= h.score) return
            var at = best.size
            while (at > 0 && best[at - 1].score < h.score) at--
            best.add(at, h)
            if (best.size > count) best.removeAt(count)
        }
    }
}
