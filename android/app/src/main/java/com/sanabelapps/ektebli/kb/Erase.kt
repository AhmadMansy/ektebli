package com.sanabelapps.ektebli.kb

/** The words a slide from the delete key takes away. */
object Erase {
    /** How much of [text] stays after its last [words] words go, and how many words there really were. */
    fun keep(text: CharSequence, words: Int): Pair<Int, Int> {
        var at = text.length
        var n = 0
        while (n < words && at > 0) {
            while (at > 0 && text[at - 1].isWhitespace()) at--
            while (at > 0 && !text[at - 1].isWhitespace()) at--
            n++
        }
        return at to n
    }
}
