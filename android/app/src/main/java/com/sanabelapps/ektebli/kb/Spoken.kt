package com.sanabelapps.ektebli.kb

/** Finds spoken commands ("new line", "علامة استفهام") in what the engine heard. One per dictation. */
class Spoken(private val on: Boolean) {
    sealed interface Piece
    data class Text(val text: String) : Piece
    /** Punctuation: takes the place of what the engine put there itself. */
    data class Mark(val text: String) : Piece
    data class Lines(val count: Int) : Piece
    data object DeleteWord : Piece
    data object DeleteThat : Piece

    /** Words that may be the start of a command; the rest of it comes with the next text. */
    var held = ""
        private set

    /** [commit]: the engine's final text. [end]: nothing comes after it. */
    fun hear(commit: String, end: Boolean = false): List<Piece> {
        val all = held + commit
        held = ""
        if (!on) return if (all.isEmpty()) emptyList() else listOf(Text(all))
        val words = Regex("\\S+").findAll(all).toList()
        val plain = words.map { w -> fold(w.value.filter { it.isLetterOrDigit() }) }
        val out = ArrayList<Piece>()
        var from = 0 // of the text not yet given out
        var i = 0
        fun text(to: Int) { if (to > from) all.substring(from, to).let { if (it.isNotBlank() || out.isEmpty() && !end) out += Text(it) } }
        while (i < words.size) {
            val left = plain.subList(i, plain.size)
            val hit = COMMANDS.filter { (c, _) -> c.size <= left.size && left.subList(0, c.size) == c }.maxByOrNull { it.first.size }
            if (hit != null) {
                text(from + all.substring(from, words[i].range.first).trimEnd().length)
                out += hit.second
                i += hit.first.size
                from = words[i - 1].range.last + 1
            } else if (!end && COMMANDS.any { (c, _) -> c.size > left.size && c.subList(0, left.size) == left }) {
                // keep the space before it with it
                var at = words[i].range.first
                while (at > from && all[at - 1].isWhitespace()) at--
                text(at)
                held = all.substring(at)
                return out
            } else i++
        }
        text(all.length)
        return out
    }

    companion object {
        /** How much of [said] stays when its last sentence goes. */
        fun beforeLastSentence(said: CharSequence): Int {
            val end = said.trimEnd { it.isWhitespace() || it in ENDS }.length
            return said.subSequence(0, end).indexOfLast { it == '\n' || it in ENDS } + 1
        }
        private const val ENDS = ".!?؟"

        private val COMMANDS: List<Pair<List<String>, Piece>> = listOf(
            Lines(1) to "سطر جديد,انزل سطر,new line,nueva línea,nova linha,nuova riga",
            Lines(2) to "فقرة جديدة,new paragraph,nuevo párrafo,novo parágrafo,nuovo paragrafo",
            Mark("؟") to "علامة استفهام", Mark("?") to "question mark,signo de interrogación,ponto de interrogação,punto interrogativo",
            Mark("!") to "علامة تعجب,exclamation mark,exclamation point,signo de exclamación,ponto de exclamação,punto esclamativo",
            Mark(":") to "نقطتين فوق بعض",
            DeleteWord to "امسح آخر كلمة,امسحي آخر كلمة,احذف آخر كلمة,delete last word,delete the last word",
            DeleteThat to "امسح ده,امسح دي,امسح الكلام ده,امسح اللي فات,احذف ده,احذف هذا,امسح هذا,delete that,scratch that",
        ).flatMap { (p, all) -> all.split(',').map { c -> c.split(' ').map(::fold) to p } }
    }
}
