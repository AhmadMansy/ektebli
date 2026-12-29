package com.sanabelapps.ektebli.kb

/** The links, addresses, codes and phone numbers in a copied text. */
object Picks {
    private val LINK = Regex("(?:https?://|www\\.)[^\\s<>\"«»،؛]+", RegexOption.IGNORE_CASE)
    private val MAIL = Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+")
    private val PHONE = Regex("(?<![\\d.])(?:\\+|00)?\\d[\\d \\-()]{5,18}\\d(?![\\d.])")
    private val CODE = Regex("(?<![\\w/.:,-])\\d{4,8}(?![\\w/:-]|[.,]\\d)")

    /** In the order of the text, without repeats; empty when the text is nothing but the one thing. */
    fun of(text: String, most: Int = 4): List<String> {
        val west = text.take(5000).map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")
        val taken = ArrayList<IntRange>()
        val out = ArrayList<Pair<Int, String>>()
        fun take(r: Regex, ok: (String) -> String?) {
            for (m in r.findAll(west)) if (taken.none { it.first <= m.range.last && m.range.first <= it.last }) ok(m.value)?.let { taken += m.range; out += m.range.first to it }
        }
        take(LINK) { it.trimEnd('.', ',', ')', '!', '?', ':', ';') }
        take(MAIL) { it }
        take(PHONE) { p -> p.trim().takeIf { p.count(Char::isDigit) in 8..15 && !Regex("\\d{1,4}[- ]\\d{1,2}[- ]\\d{1,4}").matches(p.trim()) } }
        take(CODE) { it }
        return out.sortedBy { it.first }.map { it.second }.distinct().filter { it != text.trim() }.take(most)
    }
}
