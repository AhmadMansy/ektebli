package com.sanabelapps.ektebli.kb

/** Typing on twelve keys: each has several letters, and the word list tells which were meant. Knows nothing of Android. */
class Taps(private val words: Words, private val lang: String) {
    /** One tap: the letters of the key, or a single one that was chosen. */
    class Slot(val letters: String, val upper: Boolean = false)

    /** [sure]: the first is a whole word of the list, not a guess at one. */
    class Found(val words: List<String>, val sure: Boolean)

    private val codes: Array<String>
    private val at: IntArray

    init {
        val all = ArrayList<Pair<String, Int>>(words.size + 4000)
        for (i in 0 until words.size) if (words.weight(i) > 0f) for (c in codesOf(words.word(i), lang)) all += c to i
        all.sortBy { it.first }
        codes = Array(all.size) { all[it].first }
        at = IntArray(all.size) { all[it].second }
    }

    /** What [taps] may spell, best first: whole words, then beginnings. [own]: the person's words. */
    fun find(taps: List<Slot>, own: List<String> = emptyList(), hidden: Set<String> = emptySet(), count: Int = 5, bonus: (String) -> Float = { 0f }): Found {
        val code = buildString { for (t in taps) append(digit(t.letters[0], lang) ?: return Found(emptyList(), false)) }
        val whole = ArrayList<Hit>()
        val longer = ArrayList<Hit>()
        fun offer(word: String, length: Int, weight: Float) {
            if (length > code.length && weight < 3f || !fits(word, taps)) return
            if (length == code.length) whole += Hit(word, weight) else longer += Hit(word, weight - 1.5f - 0.25f * minOf(length - code.length, 6))
        }
        var lo = 0
        var hi = codes.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (codes[mid] < code) lo = mid + 1 else hi = mid }
        while (lo < codes.size && codes[lo].startsWith(code)) { offer(words.word(at[lo]), codes[lo].length, words.weight(at[lo])); lo++ }
        for (w in own) for (c in codesOf(w, lang)) if (c.startsWith(code) && words.weight(w) == 0f) offer(w, c.length, 4f)
        // one key begins thousands of words, and looking up what the person prefers takes time: only for the likeliest
        fun best(l: List<Hit>) = l.sortedByDescending { it.score }.take(40).filter { it.word.lowercase() !in hidden }.map { Hit(it.word, it.score + bonus(it.word)) }.sortedByDescending { it.score }
        // a common longer word may go before the rare whole ones, but never first
        val exact = best(whole)
        val rest = (exact.drop(1) + best(longer)).sortedByDescending { it.score }
        // إن and أن are one choice, as in the other suggestions
        return Found((exact.take(1) + rest).map { it.word }.distinctBy { w -> w.map { if (it in "أإآٱ") 'ا' else it.lowercaseChar() } }.take(count).map { cased(it, taps) }, exact.isNotEmpty())
    }
    private class Hit(val word: String, val score: Float)

    companion object {
        /** The letters of keys 2 to 9, as on the old phones (ETSI ES 202 130). */
        private val ARABIC = listOf("بتةث", "اأإآءٱ", "سشصض", "دذرز", "جحخ", "نهويىئؤ", "فقكلم", "طظعغ")
        private val LATIN = listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz")
        fun keys(lang: String) = if (lang == "ar") ARABIC else LATIN

        private const val SKIP = '-'
        /** The key of every letter: '2' to '9', [SKIP] for marks without a key, 0 for what can't be tapped. */
        private val TABLES = HashMap<Boolean, CharArray>()
        private fun table(lang: String) = synchronized(TABLES) {
            TABLES.getOrPut(lang == "ar") {
                CharArray(0x700) { code ->
                    val c = code.toChar().lowercaseChar()
                    val f = fold("$c")
                    var i = keys(lang).indexOfFirst { c in it }
                    if (i < 0 && f.isNotEmpty()) i = keys(lang).indexOfFirst { f[0] in it }
                    if (f.isEmpty()) SKIP else if (i < 0) '\u0000' else '2' + i
                }
            }
        }
        private fun digit(c: Char, lang: String): Char? = if (c == '’') SKIP else table(lang).getOrNull(c.code)?.takeIf { it != '\u0000' }

        /** The letters that take a tap: no apostrophes or tashkeel. */
        fun letters(word: String) = word.filter { fold("$it").isNotEmpty() }

        private fun codesOf(word: String, lang: String): List<String> {
            val code = StringBuilder(word.length)
            var last = ' '
            for (c in word) { val d = digit(c, lang) ?: return emptyList(); if (d != SKIP) { code.append(d); last = c } }
            if (code.isEmpty()) return emptyList()
            // many write ه for ة, which is on another key
            return if (last == 'ة') listOf("$code", code.dropLast(1).toString() + digit('ه', lang)) else listOf("$code")
        }

        /** Letters that were chosen one by one must be there. */
        private fun fits(word: String, taps: List<Slot>): Boolean {
            if (taps.none { it.letters.length == 1 }) return true
            val l = letters(word)
            return taps.withIndex().all { (i, t) -> t.letters.length > 1 || i < l.length && fold("${l[i]}") == fold(t.letters) }
        }

        private fun cased(word: String, taps: List<Slot>) =
            if (taps.size > 1 && taps.all { it.upper }) word.uppercase() else if (taps[0].upper) word.replaceFirstChar(Char::uppercaseChar) else word
    }
}
