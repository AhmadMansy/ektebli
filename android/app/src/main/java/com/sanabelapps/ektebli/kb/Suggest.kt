package com.sanabelapps.ektebli.kb

import java.io.BufferedReader
import java.util.concurrent.ConcurrentHashMap

fun isArabic(s: CharSequence) = s.any { it in '\u0621'..'\u064a' }

/** Decides what the bar offers and what is corrected. Knows nothing of Android: see SuggestTest. */
class Suggest(private val open: (String) -> BufferedReader) {
    /** [langs]: every language the person writes, [lang]: the one on the keys. */
    class Options(
        val lang: String, val langs: List<String>, val correct: Boolean = true, val mixed: Boolean = true,
        val shortcuts: Map<String, String> = emptyMap(), val hidden: Set<String> = emptySet(),
    )

    private val words = ConcurrentHashMap<String, Words>()
    private val next = ConcurrentHashMap<String, Map<String, String>>()
    @Volatile private var franco: Sounds? = null
    @Volatile private var loans: Sounds? = null
    @Volatile private var order = ""
    @Volatile var learned: Learned? = null

    fun ready(lang: String, arabic: String) = words.containsKey(lang) && (lang != "ar" || order == arabic)

    /** Slow: not on the main thread. [arabic]: the order of the Arabic letters, which decides which slips are likely. */
    fun load(lang: String, arabic: String) {
        if (ready(lang, arabic)) return
        val w = open("$lang.txt").useLines { Words(it, Layouts.near(lang, arabic)) }
        if (lang == "ar") { order = arabic; franco = Sounds.franco(w) }
        if (lang == "en") loans = Sounds.loans(w)
        words[lang] = w
        if (!next.containsKey(lang)) next[lang] = open("$lang.next.txt").useLines { all ->
            all.filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
        }
    }

    fun words(lang: String): Words? = words[lang]

    /** The words that usually come after [previous] in this language. */
    fun usual(previous: String, lang: String): Set<String> = next[lang]?.get(if (lang == "ar") fold(previous) else previous.lowercase())?.split(' ')?.toSet().orEmpty()

    private val taps = ConcurrentHashMap<String, Taps>()
    fun taps(lang: String): Taps? = taps[lang]
    /** Slow: for the twelve keys. */
    fun loadTaps(lang: String) { if (!taps.containsKey(lang)) taps[lang] = Taps(words[lang] ?: return, lang) }

    /** The language of a word: its letters tell Arabic, the keys tell the rest. */
    private fun of(word: String, o: Options) = if (isArabic(word)) "ar" else if (o.lang != "ar") o.lang else o.langs.firstOrNull { it != "ar" } ?: "en"

    /** Languages with the same letters, the one in use first. */
    private fun together(lang: String, o: Options) = if (lang == "ar" || !o.mixed) listOf(lang) else listOf(lang) + o.langs.filter { it != "ar" && it != lang }

    /** The words that usually follow [previous]: the person's own first. */
    private fun after(previous: String, o: Options): List<String> {
        if (previous.isEmpty()) return emptyList()
        val lang = of(previous, o)
        val usual = next[lang]?.get(if (lang == "ar") fold(previous) else previous.lowercase())?.split(' ').orEmpty()
        return (learned?.after(previous, 3).orEmpty() + usual).distinctBy { it.lowercase() }.filter { it.lowercase() !in o.hidden }
    }

    /** What the bar shows when [before] is the text before the cursor. */
    fun items(before: String, o: Options): List<Strip.Item> {
        val word = lastWord(before)
        val previous = previousWord(before)
        if (word.isEmpty()) return after(previous, o).take(3).map { Strip.Item(it) }
        val out = ArrayList<Strip.Item>()
        o.shortcuts[word.lowercase()]?.let { out += Strip.Item(it, Strip.Kind.PHRASE, strong = true) }
        if (isArabic(word)) mistake(before, word, previous)?.let { out += it }
        val lang = of(word, o)
        val arabic = if (lang != "ar" && o.mixed && "ar" in o.langs) franco(word, previous, o) else emptyList()
        if (out.isEmpty() && arabic.isEmpty()) correct(word, previous, o)?.let {
            out += Strip.Item(word, Strip.Kind.LITERAL)
            out += Strip.Item(it, strong = true)
        }
        val own = learned
        val usual = after(previous, o)
        val scores = LinkedHashMap<String, Float>()
        val found = arabic.map { it.word }
        // digits in a word: it can only be Arabic
        if (found.isEmpty() || word.none { it.isDigit() }) {
            // ñ and ã are typed on purpose: not English
            val all = together(lang, o)
            val home = if (lang == "en" && word.any { it > '\u007f' && it.isLetter() }) all.getOrElse(1) { lang } else lang
            for (l in all) for (h in words[l]?.search(word).orEmpty()) {
                val s = h.score + (own?.bonus(h.word, previous) ?: 0f) - (if (l == home) 0f else 1f)
                scores[h.word] = maxOf(scores[h.word] ?: -100f, s)
            }
            // attached parts help where the list itself knows little
            if (lang == "ar" && scores.values.none { it > 5.5f }) words["ar"]?.let { l -> for (h in Stems.search(word, l)) scores[h.word] = maxOf(scores[h.word] ?: -100f, h.score) }
            for ((w, n) in own?.startingWith(word).orEmpty()) scores[w] = maxOf(scores[w] ?: 0f, 4f + own!!.bonus(w, previous) + minOf(n, 10) * 0.1f)
            for ((w, s) in scores) usual.indexOf(w).let { if (it >= 0) scores[w] = s + 1.2f - 0.1f * it }
        }
        // إ and أ of one word are one suggestion, but what was typed letter by letter stays
        fun same(w: String) = if (w == word) "=$w" else w.replace(ALEF, "ا").lowercase()
        val best = scores.entries.sortedByDescending { it.value }.map { matchCase(word, it.key) }.distinctBy(::same)
        val loan = if (lang == "ar" && o.mixed && o.langs.any { it == "en" }) loan(word) else null
        val rest = found.map { Strip.Item(it, strong = false) } + best.map { Strip.Item(it) }
        val room = 3 - out.size.coerceAtMost(2) - (if (loan == null) 0 else 1)
        out += rest.filter { i -> i.text.lowercase() !in o.hidden && out.none { it.text == i.text } }.distinctBy { it.text }.take(room.coerceAtLeast(if (out.isEmpty()) 1 else 0))
        if (loan != null && out.none { it.text == loan } && loan.lowercase() !in o.hidden) out += Strip.Item(loan)
        return out
    }

    /** [word], typed in Latin letters, as Arabic: only when it can hardly be anything else. */
    private fun franco(word: String, previous: String, o: Options): List<Sounds.Hit> {
        if (word.length < 2 || word.all { it.isDigit() } || learned?.knows(word) == true && !isArabic(previous)) return emptyList()
        val digit = word.any { it in "2356789" } && word.any { it.isLetter() }
        val inArabic = isArabic(previous)
        val latin = together(of(word, o), o).maxOf { words[it]?.weight(word) ?: 0f }
        if (!digit && !inArabic && (word.length < 3 || latin >= RARE)) return emptyList()
        val hits = franco?.search(word, 6).orEmpty().filter { it.word.lowercase() !in o.hidden && it.weight > 2.4f }.distinctBy { it.word.replace(ALEF, "ا") }
        val top = hits.firstOrNull() ?: return emptyList()
        if (digit || inArabic) return hits.take(if (digit) 3 else 2)
        if (top.score < 4.3f || top.cost > 0.6f) return emptyList()
        // "teh" and "adress" are slips in English, not Arabic
        val slip = together(of(word, o), o).firstNotNullOfOrNull { l -> words[l]?.search(word, 6)?.firstOrNull { it.whole } }
        if (slip != null && slip.weight - 2.2f * slip.cost > top.score - 0.6f) return emptyList()
        return hits.take(2)
    }

    /** An English word written in Arabic letters. */
    private fun loan(word: String): String? {
        if (word.length < 4 || (words["ar"]?.weight(word) ?: 0f) >= 4.8f) return null
        return loans?.search(word, 1)?.firstOrNull { it.weight >= 3.3f && it.score >= 3f && it.word.length >= 4 }?.word
    }

    /** In one of the loaded lists, often enough to be meant. */
    fun common(word: String) = words.values.any { it.weight(word) >= 3.5f }

    /**
     * For Android's spell checker: null when [word] is fine or simply unknown, else what was probably meant. Careful
     * on purpose: a red line under a right word is worse than none under a wrong one.
     */
    fun judge(word: String, o: Options): List<String>? {
        if (word.length < 3 || word.any { it.isDigit() } || word == word.uppercase() && !isArabic(word)) return null
        if (learned?.knows(word) == true || word.lowercase() in o.shortcuts) return null
        if (isArabic(word)) {
            MISTAKES[fold(word)]?.let { return listOf(it) }
            val list = words["ar"] ?: return null
            if (list.keyWeight(fold(word)) > 0f || Stems.known(word, list) || loan(word) != null) return null
            return list.search(word, 6).filter { it.whole && it.cost <= 0.8f && it.weight >= 4.5f }.map { it.word }.ifEmpty { null }
        }
        val all = together(of(word, o), o).mapNotNull { words[it] }
        if (all.isEmpty() || all.any { it.find(word) != null }) return null
        if (word[0].isUpperCase() && word.drop(1).none { it.isUpperCase() }) return null // a name
        return all[0].search(word, 6).filter { it.whole && it.weight >= 3f && it.word.lowercase() !in o.hidden }.map { matchCase(word, it.word) }.ifEmpty { null }
    }

    /** Common mistakes of two words, or of one that should be two. */
    private fun mistake(before: String, word: String, previous: String): Strip.Item? {
        if (previous.isNotEmpty()) {
            val over = before.substring(before.lastIndexOf(previous, before.length - word.length - 1))
            MISTAKES[fold("$previous $word")]?.takeIf { it != over }?.let { return Strip.Item(it, Strip.Kind.REPAIR, strong = true, over = over) }
        }
        return MISTAKES[fold(word)]?.let { Strip.Item(it, Strip.Kind.REPAIR, strong = true, over = word) }
    }

    /** What to write instead of a finished [word], or null. Arabic is never changed. */
    fun correct(word: String, previous: String, o: Options): String? {
        if (!o.correct || o.lang == "ar" || isArabic(word) || learned?.knows(word) == true) return null
        val lang = of(word, o)
        if (together(lang, o).drop(1).any { (words[it]?.weight(word) ?: 0f) >= 3f }) return null
        val better = words[lang]?.correct(word) ?: return null
        if (better.lowercase() in o.hidden) return null
        if (o.mixed && "ar" in o.langs && franco(word, previous, o).isNotEmpty()) return null
        return better
    }

    private companion object {
        val ALEF = Regex("[أإآٱ]")
        /** Rarer than once in 30,000 words. */
        const val RARE = 4.5f
        val MISTAKES = listOf(
            "إن شاء الله" to "انشاء الله,ان شاء الله,انشاءالله,انشالله,ان شاءالله,انشا الله,إنشاء الله",
            "ما شاء الله" to "ماشاء الله,مشاء الله,ماشاءالله,مشاءالله,ماشالله",
            "الحمد لله" to "الحمدلله,الحمدالله,الحمد الله",
            "لا إله إلا الله" to "لاإله إلاالله,لااله الاالله",
            "لكن" to "لاكن", "هذا" to "هاذا", "هذه" to "هاذه,هاذي", "ذلك" to "ذالك", "أولئك" to "اولائك", "شكرًا" to "شكرن", "طبعًا" to "طبعن", "جدًا" to "جدن",
        ).flatMap { (right, wrong) -> wrong.split(',').map { fold(it) to right } }.toMap()
    }
}
