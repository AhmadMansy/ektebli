package com.sanabelapps.ektebli.kb

/** Small changes to a piece of text. */
object Tidy {
    private fun mark(c: Char) = c in '\u064b'..'\u0655' || c == '\u0670'

    /** Without tashkeel. The Quran's own signs (\u06D6 to \u06ED) go too: what is left is plain text. */
    fun plain(s: String) = s.filterNot { mark(it) || it in '\u06d6'..'\u06ed' || it == '\u0640' }

    /** One paragraph from lines cut by a PDF or an e-mail; empty lines still part paragraphs. */
    fun joined(s: String) = s.replace("\r", "").split(Regex("\n[ \t]*\n+")).joinToString("\n\n") { p -> p.lines().map(String::trim).filter(String::isNotEmpty).joinToString(" ").replace(Regex(" {2,}"), " ") }

    fun western(s: String) = s.map { when (it) { in '٠'..'٩' -> '0' + (it - '٠'); in '۰'..'۹' -> '0' + (it - '۰'); '٫' -> '.'; '٬' -> ','; '٪' -> '%'; else -> it } }.joinToString("")
    fun eastern(s: String) = s.map { if (it in '0'..'9') '٠' + (it - '0') else it }.joinToString("")

    /** hello world, Hello World, HELLO WORLD: the next of the three. */
    fun nextCase(s: String): String {
        val letters = s.filter { it.isLetter() && it.isLowerCase() != it.isUpperCase() }
        if (letters.isEmpty()) return s
        val title = Regex("[\\p{L}\\p{N}'’]+").replace(s.lowercase()) { it.value.replaceFirstChar(Char::uppercaseChar) }
        return when {
            letters.none { it.isUpperCase() } -> if (title == s.uppercase()) s.uppercase() else title
            letters.none { it.isLowerCase() } -> s.lowercase()
            else -> s.uppercase()
        }
    }
}
