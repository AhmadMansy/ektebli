package com.sanabelapps.ektebli.kb

/** Finds emoji by name, in Arabic and English at once. Lines: "emoji TAB Arabic words TAB English words", the name first. */
class EmojiNames(lines: Sequence<String>) {
    private class Row(val emoji: String, val words: List<List<String>>)
    private val rows = lines.filter { it.isNotEmpty() }.map { l -> l.split('\t').let { Row(it[0], it.drop(1).map { w -> w.split(' ') }) } }.toList()

    fun search(query: String, count: Int = 40): List<String> {
        val asked = query.trim().split(Regex("\\s+")).map(::fold).filter { it.isNotEmpty() }.map { EGYPTIAN[it] ?: it }
        if (asked.isEmpty()) return emptyList()
        // lower is better: whole words before beginnings, the name before what it is also about
        fun cost(row: Row): Int = row.words.minOf { words ->
            asked.sumOf { q ->
                words.indices.minOfOrNull { i ->
                    val w = words[i].let { if (it.length > 4 && it.startsWith("ال") && !q.startsWith("ال")) it.drop(2) else it }
                    if (w == q) minOf(i, 9) else if (w.startsWith(q)) 20 + minOf(i, 9) + (w.length - q.length) else NEVER
                } ?: NEVER
            }
        }
        return rows.map { it to cost(it) }.filter { it.second < NEVER }.sortedBy { it.second }.take(count).map { it.first.emoji }
    }

    companion object {
        private const val NEVER = 100_000
        /** Unicode's Arabic names are in standard Arabic. */
        private val EGYPTIAN = ("كورة=كرة عربية=سيارة عربيه=سيارة موبايل=هاتف فلوس=مال عياط=بكاء بيعيط=يبكي زعلان=حزين فرحان=سعيد مبسوط=سعيد عيش=خبز مية=ماء مايه=ماء " +
            "طيارة=طائرة قطر=قطار تورتة=كعكة لبن=حليب فراخ=دجاجة جزمة=حذاء نضارة=نظارة بوسة=قبلة ايد=يد بيضحك=ضحك هههه=ضحك متعصب=غاضب عيان=مريض نايم=نوم بطيخ=بطيخ").split(' ')
            .associate { fold(it.substringBefore('=')) to fold(it.substringAfter('=')) }
        private val TONES = listOf("🏻", "🏼", "🏽", "🏾", "🏿")

        /** Without its skin tone. */
        fun plain(emoji: String) = TONES.fold(emoji.replace("\uFE0F", "")) { e, t -> e.replace(t, "") }

        /** The emoji in each skin tone; not every one has them: the caller asks the font. */
        fun toned(emoji: String): List<String> {
            val first = emoji.codePointAt(0)
            val n = Character.charCount(first)
            val rest = emoji.substring(n).removePrefix("\uFE0F")
            return TONES.map { emoji.substring(0, n) + it + rest }
        }
    }
}
