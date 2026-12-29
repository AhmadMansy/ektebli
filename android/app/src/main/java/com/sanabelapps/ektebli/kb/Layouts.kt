package com.sanabelapps.ektebli.kb

import com.sanabelapps.ektebli.R
import kotlin.math.abs

/** What a key does when it doesn't write its label. */
enum class Act {
    GAP, SHIFT, DELETE, ENTER, SPACE, LANG, ABC, SYM, SYM2, NUMPAD,
    UNDO, REDO, ALL, CUT, COPY, PASTE, SELECT, WORD, UP, DOWN, LEFT, RIGHT, HOME, END,
    WORD_LEFT, WORD_RIGHT, TOP, BOTTOM, FORWARD_DELETE, ESC, TAB;

    val repeats get() = this in setOf(DELETE, FORWARD_DELETE, UP, DOWN, LEFT, RIGHT, WORD_LEFT, WORD_RIGHT)
}

/** [say]: a string resource: the caption of a key without a letter, and what a screen reader says. */
class Key(
    val label: String,
    val act: Act? = null,
    val alts: List<String> = emptyList(),
    val weight: Float = 1f,
    val icon: Int = 0,
    val say: Int = 0,
    val text: String = label,
    val hint: String = "",
    val dim: Boolean = act != null && act != Act.SPACE,
)

class Layout(val rows: List<List<Key>>, val letters: Boolean = false)

object Layouts {
    private val LATIN = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val ROWS = mapOf(
        "ar" to listOf("ضصثقفغعهخحج", "شسيبلاتنمكط", "ذءؤرىةوزظد"),
        "en" to LATIN,
        "es" to listOf("qwertyuiop", "asdfghjklñ", "zxcvbnm"),
        "it" to LATIN,
        "pt" to LATIN,
    )
    private val ACCENTS = mapOf(
        'a' to "áàâãäåæª", 'e' to "éèêëę€", 'i' to "íìîï", 'o' to "óòôõöøœº", 'u' to "úùûü", 'c' to "çć", 'n' to "ñń", 's' to "ß\$", 'y' to "ýÿ",
        'l' to "£", 'z' to "ž",
    )
    /** The accent each language uses most comes first. */
    private val FIRST = mapOf(
        "es" to "áéíóúü", "it" to "àèìòù", "pt" to "ãéíõúç",
    )
    private val ARABIC = mapOf(
        'ا' to listOf("أ", "إ", "آ", "ٱ"), 'ي' to listOf("ى", "ئ"), 'ى' to listOf("ئ", "ي"), 'ل' to listOf("لا", "لأ", "لإ", "لآ"),
        'ه' to listOf("ة", "ﷺ"), 'و' to listOf("ؤ"), 'ء' to listOf("أ", "إ", "ئ", "ؤ"), 'ج' to listOf("چ"), 'ب' to listOf("پ"), 'ف' to listOf("ڤ"),
        'ك' to listOf("گ"), 'ز' to listOf("ژ"),
    )
    private val TASHKEEL = listOf("،", "؟", "!", "َ", "ُ", "ِ", "ْ", "ّ", "ً", "ٌ", "ٍ", "ـ")
    private const val WESTERN = "1234567890"
    private const val EASTERN = "١٢٣٤٥٦٧٨٩٠"

    class Options(val lang: String, val numberRow: Boolean, val easternDigits: Boolean, val languages: Boolean, val field: Field = Field.TEXT)
    enum class Field { TEXT, EMAIL, WEB }

    private fun digits(o: Options): List<Key> {
        val eastern = o.lang == "ar" && o.easternDigits
        val (main, other) = if (eastern) EASTERN to WESTERN else WESTERN to EASTERN
        return main.indices.map { Key("${main[it]}", alts = if (o.lang == "ar") listOf("${other[it]}") else emptyList()) }
    }

    private fun delete(w: Float) = Key("", Act.DELETE, weight = w, icon = R.drawable.ic_backspace, say = R.string.delete)
    private fun enter(w: Float) = Key("", Act.ENTER, weight = w, icon = R.drawable.ic_enter, say = R.string.enter)
    private fun space(w: Float, label: String = "") = Key(label, Act.SPACE, weight = w, say = R.string.space)
    private fun abc(w: Float, ar: Boolean) = Key(if (ar) "أبج" else "ABC", Act.ABC, weight = w, say = R.string.letters)
    private fun gap(w: Float) = Key("", Act.GAP, weight = w)
    private fun chars(s: String) = s.map { Key("$it") }

    private fun bottom(o: Options, switch: Key): List<Key> {
        val ar = o.lang == "ar"
        val left = when (o.field) {
            Field.EMAIL -> Key("@", alts = listOf("_", "-", if (ar) "،" else ","))
            Field.WEB -> Key("/", alts = listOf(":", "-", "_", "www.", "https://"))
            Field.TEXT -> if (ar) Key("،", alts = listOf("؛", ":", ",")) else Key(",", alts = listOf(";", ":", "-", "'", "\""))
        }
        val dot = when {
            o.field != Field.TEXT -> Key(".", alts = listOf(".com", ".net", ".org", ".eg", "-", "_"))
            ar -> Key(".", alts = TASHKEEL, hint = "ـَ")
            else -> Key(".", alts = listOf("?", "!", ",", "'", "\"", "…", "¿", "¡"))
        }
        val globe = Key("", Act.LANG, icon = R.drawable.ic_globe, say = R.string.next_language)
        return listOf(switch) + (if (o.languages) listOf(globe) else emptyList()) + left + space(if (o.languages) 4f else 5f, NAMES[o.lang].orEmpty()) + dot + enter(1.5f)
    }

    fun letters(o: Options): Layout {
        val rows = ROWS[o.lang] ?: LATIN
        val digits = digits(o)
        val out = ArrayList<List<Key>>()
        if (o.numberRow) out += digits
        rows.forEachIndexed { r, s ->
            var keys = s.mapIndexed { i, c ->
                val digit = if (r == 0 && !o.numberRow && i < 10) digits[i].label else ""
                Key("$c", alts = (if (digit.isEmpty()) emptyList() else listOf(digit)) + alts(c, o.lang), hint = digit)
            }
            if (o.lang == "ar") {
                if (r == 2) keys = keys + delete(1f)
            } else {
                if (r == 2) keys = listOf(Key("", Act.SHIFT, weight = 1.5f, icon = R.drawable.ic_shift, say = R.string.shift)) + keys + delete(1.5f)
                else if (s.length < 10) keys = listOf(gap(0.5f)) + keys + gap(0.5f)
            }
            out += keys
        }
        out += bottom(o, Key(if (o.lang == "ar") "؟123" else "?123", Act.SYM, weight = 1.5f, say = R.string.symbols))
        return Layout(out, letters = true)
    }

    private fun alts(c: Char, lang: String): List<String> {
        if (lang == "ar") return ARABIC[c].orEmpty()
        val a = ACCENTS[c].orEmpty().map { "$it" }
        val first = FIRST[lang].orEmpty()
        return a.sortedBy { it !in first }
    }

    /** Brackets in Arabic text are drawn mirrored: the key shows what will be seen. */
    private fun bracket(open: String, close: String, ar: Boolean) = if (ar) listOf(Key(open, text = close), Key(close, text = open)) else listOf(Key(open), Key(close))

    fun symbols(o: Options, second: Boolean): Layout {
        val ar = o.lang == "ar"
        val rows = if (!second) listOf(
            digits(o),
            listOf(Key("@"), Key("#"), Key("$", alts = listOf("£", "€", "ج.م", "﷼", "¥", "¢")), Key("_"), Key("&"), Key("-", alts = listOf("–", "—", "·")), Key("+", alts = listOf("±"))) +
                bracket("(", ")", ar) + Key("/"),
            listOf(Key("=\\<", Act.SYM2, weight = 1.5f, say = R.string.more_symbols)) +
                (if (ar) listOf(Key("*", alts = listOf("★", "†")), Key("\""), Key("'"), Key(":"), Key("؛"), Key("!"), Key("؟", alts = listOf("?")))
                else listOf(Key("*", alts = listOf("★", "†")), Key("\"", alts = listOf("“", "”", "«", "»")), Key("'", alts = listOf("‘", "’")), Key(":"), Key(";"), Key("!", alts = listOf("¡")), Key("?", alts = listOf("¿")))) +
                delete(1.5f),
        ) else listOf(
            chars("~`|•√π÷×§∆"),
            chars("£€¥¢^°=") + bracket("{", "}", ar) + Key("\\"),
            listOf(Key("?123", Act.SYM, weight = 1.5f, say = R.string.symbols)) + chars("%©™") + bracket("[", "]", ar) + bracket("«", "»", ar) + delete(1.5f),
        )
        return Layout(rows + listOf(bottom(o, abc(1.5f, ar))))
    }

    /** Always western digits: phone numbers, codes and sums. */
    fun numpad(ar: Boolean): Layout {
        fun d(s: String) = Key(s, weight = 1.6f, alts = listOf("${EASTERN[WESTERN.indexOf(s)]}"))
        fun s(s: String, vararg alts: String) = Key(s, alts = alts.toList(), dim = true)
        return Layout(
            listOf(
                listOf(s("+"), s("-", "–"), d("1"), d("2"), d("3"), delete(1.3f)),
                listOf(s("*", "×"), s("/", "÷", ":"), d("4"), d("5"), d("6"), Key("", Act.SPACE, weight = 1.3f, icon = R.drawable.ic_space, say = R.string.space, dim = true)),
                listOf(s("("), s(")"), d("7"), d("8"), d("9"), Key("#", weight = 1.3f, alts = listOf("$", "€", "£"), dim = true)),
                listOf(abc(1f, ar), s("%", "="), Key(",", weight = 1.6f, alts = listOf(";")), d("0"), Key(".", weight = 1.6f, alts = listOf(":")), enter(1.3f)),
            ),
        )
    }

    fun control(ar: Boolean): Layout {
        fun k(act: Act, say: Int, icon: Int = 0, w: Float = 1f) = Key("", act, icon = icon, say = say, weight = w)
        return Layout(
            listOf(
                listOf(k(Act.UNDO, R.string.undo, R.drawable.ic_undo), k(Act.REDO, R.string.redo, R.drawable.ic_redo), k(Act.ALL, R.string.select_all, w = 1.3f), k(Act.CUT, R.string.cut), k(Act.COPY, R.string.copy), k(Act.PASTE, R.string.paste)),
                listOf(k(Act.SELECT, R.string.select, w = 1.3f), k(Act.HOME, R.string.line_start, R.drawable.ic_home), k(Act.UP, R.string.up, R.drawable.ic_up), k(Act.END, R.string.line_end, R.drawable.ic_end), delete(1.3f)),
                listOf(k(Act.WORD, R.string.select_word, w = 1.3f), k(Act.LEFT, R.string.left, R.drawable.ic_left), k(Act.DOWN, R.string.down, R.drawable.ic_down), k(Act.RIGHT, R.string.right, R.drawable.ic_right), k(Act.FORWARD_DELETE, R.string.forward_delete, R.drawable.ic_forward_delete, 1.3f)),
                listOf(k(Act.TOP, R.string.top), k(Act.WORD_LEFT, R.string.word_left, R.drawable.ic_word_left), k(Act.WORD_RIGHT, R.string.word_right, R.drawable.ic_word_right), k(Act.BOTTOM, R.string.bottom)),
                listOf(abc(1.3f, ar), Key("Esc", Act.ESC), Key("Tab", Act.TAB), space(2f), enter(1.3f)),
            ),
        )
    }

    /** Letters whose keys touch, for guessing slips. Accents and hamzas count as their key. */
    fun near(lang: String): Set<Int> {
        val out = HashSet<Int>()
        val rows = ROWS[lang] ?: LATIN
        val at = rows.flatMapIndexed { r, s -> s.mapIndexed { i, c -> Triple(fold("$c").firstOrNull() ?: c, i + (if (lang == "ar") 0f else r * 0.5f), r) } }
        for (a in at) for (b in at) if (a.first != b.first && abs(a.third - b.third) <= 1 && abs(a.second - b.second) <= 1f) out += Words.pair(a.first, b.first)
        return out
    }

    val NAMES = mapOf("ar" to "العربية", "en" to "English", "es" to "Español", "it" to "Italiano", "pt" to "Português")
}
