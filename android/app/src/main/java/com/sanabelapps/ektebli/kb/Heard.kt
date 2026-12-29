package com.sanabelapps.ektebli.kb

/** Tidies what the engine heard: the person's own names and terms, and, if wanted, no filler words. */
class Heard(own: List<String>, private val fillers: Boolean, private val common: (String) -> Boolean = { false }) {
    private class Own(val text: String, val key: String, val words: Int)
    private val own = own.map(String::trim).filter { it.isNotEmpty() }.map { Own(it, bare(it), it.split(Regex("\\s+")).size) }.filter { it.key.length >= 3 }
    val idle get() = own.isEmpty() && !fillers

    fun fix(text: String): String {
        var t = text
        if (fillers) t = FILLERS.replace(t) { m -> if (m.value.startsWith(" ") && m.range.last + 1 < t.length) " " else "" }.replace(Regex(" {2,}"), " ").replace(Regex(" (?=[،,.؟?!])"), "").let { if (text.startsWith(' ')) it else it.trimStart() }
        return if (own.isEmpty()) t else names(t)
    }

    private fun names(text: String): String {
        val words = Regex("[\\p{L}\\p{M}\\p{N}'’]+").findAll(text).toList()
        val out = StringBuilder()
        var from = 0
        var i = 0
        while (i < words.size) {
            var best: Own? = null
            var lead = ""
            var count = 1
            var least = 9
            // a name may come out in one word more or less: "صنابل اب" for "سنابل آبس", "you topia" for "Utopia"
            for (n in 1..4) {
                if (i + n > words.size) break
                if (n > 1 && text.substring(words[i + n - 2].range.last + 1, words[i + n - 1].range.first).isNotBlank()) break
                val said = text.substring(words[i].range.first, words[i + n - 1].range.last + 1)
                val key = bare(said)
                for (o in own) {
                    if (kotlin.math.abs(n - o.words) > 1) continue
                    for (p in LEADS) {
                        if (p.isNotEmpty() && (!isArabic(o.text) || !key.startsWith(p))) continue
                        val rest = key.removePrefix(p)
                        val allowed = if (o.key.length < 4) 0 else if (o.key.length < 8) 1 else 2
                        val d = distance(rest, o.key, allowed)
                        if (d > allowed || d > 0 && (rest.firstOrNull() != o.key[0] && allowed < 2)) continue
                        // a real word that only sounds near stays
                        if (d > 0 && n == 1 && common(said)) continue
                        val cost = d * 2 + (if (p.isEmpty()) 0 else 1)
                        if (cost < least) { least = cost; best = o; lead = said.take(p.length); count = n }
                    }
                }
            }
            val b = best
            if (b == null) { i++; continue }
            out.append(text, from, words[i].range.first).append(lead).append(b.text)
            from = words[i + count - 1].range.last + 1
            i += count
        }
        return out.append(text, from, text.length).toString()
    }

    companion object {
        private val LEADS = listOf("", "و", "ف", "ب", "ل", "ك")
        private val FILLERS = Regex("(?:^| )(?:um+|uh+|uhm|erm+|hm+|mm+|آه+|اه+|أه+|إه+|امم+|اممم*|مم+|يعني)[،,…]?(?=\\s|[.؟?!]|$)", RegexOption.IGNORE_CASE)

        private fun bare(s: String) = fold(s).filter { it.isLetterOrDigit() }.map { SOUND[it] ?: it }.joinToString("")
        /** Letters the engine confuses in names. */
        private val SOUND = mapOf('ث' to 'س', 'ص' to 'س', 'ذ' to 'ز', 'ظ' to 'ز', 'ض' to 'د', 'ط' to 'ت', 'ڤ' to 'ف', 'پ' to 'ب', 'چ' to 'ج')

        /** Letters to change, or more than [most]. */
        fun distance(a: String, b: String, most: Int): Int {
            if (kotlin.math.abs(a.length - b.length) > most) return most + 1
            var up = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val row = IntArray(b.length + 1)
                row[0] = i
                for (j in 1..b.length) row[j] = minOf(up[j] + 1, row[j - 1] + 1, up[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                up = row
            }
            return up[b.length]
        }
    }
}
