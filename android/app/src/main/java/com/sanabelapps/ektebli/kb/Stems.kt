package com.sanabelapps.ektebli.kb

/** Arabic words with something attached: و، ال، هي... before, ها، لي... after. No list can hold them all. */
object Stems {
    private val BEFORE = listOf("وبال", "وهي", "وهن", "وهت", "وبي", "وبن", "وبت", "وال", "فال", "بال", "كال", "ولل", "هي", "هت", "هن", "ها", "بي", "بن", "بت", "لل", "ال", "ما", "و", "ف", "ب", "ل", "ك", "ه", "ح", "م", "ا", "ي", "ت", "ن")
    private val AFTER = listOf("تهالكم", "هالكم", "هالي", "هالك", "هاله", "لكم", "لها", "لهم", "لنا", "ناها", "ناهم", "وها", "وهم", "وني", "كم", "ها", "هم", "نا", "ني", "لي", "لك", "له", "وا", "ين", "ات", "ش", "ك", "ه", "ي", "و")

    /** [word] is a common word with parts attached. */
    fun known(word: String, list: Words): Boolean {
        val w = fold(word)
        fun root(s: String) = s.length >= 3 && (list.keyWeight(s) >= 3.2f || s.endsWith('ت') && list.keyWeight(s.dropLast(1) + "ه") >= 3.2f) // مدرستها is مدرسة
        val heads = listOf("") + BEFORE.filter { w.startsWith(it) && w.length - it.length >= 3 }
        for (h in heads) {
            val rest = w.substring(h.length)
            if (root(rest)) return true
            for (t in AFTER) if (rest.endsWith(t) && root(rest.dropLast(t.length))) return true
        }
        return false
    }

    /** Longer or whole words that [typed] may become, made of known parts. */
    fun search(typed: String, list: Words, count: Int = 3): List<Words.Hit> {
        val w = fold(typed)
        if (w.length < 4) return emptyList()
        val out = HashMap<String, Words.Hit>()
        fun offer(s: String, score: Float, weight: Float) { if ((out[s]?.score ?: -99f) < score) out[s] = Words.Hit(s, score, weight, 0f, true) }
        for (h in BEFORE) {
            if (!w.startsWith(h) || w.length - h.length < 3) continue
            val rest = w.substring(h.length)
            val lead = typed.take(h.length)
            for (x in list.search(rest, 4)) if (x.weight >= 3.2f && fold(x.word).startsWith(rest)) offer(lead + x.word, x.score - 1.6f, x.weight)
        }
        for (t in AFTER) for (cut in minOf(t.length, w.length - 3) downTo 1) {
            // the start of the ending is typed already: "هبعتل" is "هبعت" and the ل of "لك"
            if (!w.endsWith(t.take(cut))) continue
            val stem = typed.dropLast(cut)
            val f = fold(stem)
            val weight = maxOf(list.keyWeight(f), BEFORE.filter { f.startsWith(it) && f.length - it.length >= 3 }.maxOfOrNull { list.keyWeight(f.substring(it.length)) - 1f } ?: 0f)
            if (weight >= 3.2f) offer(stem + t, weight - 1.4f - 0.4f * (t.length - cut) + (if (cut == t.length) 2f else 0f), weight)
        }
        return out.values.sortedByDescending { it.score }.take(count)
    }
}
