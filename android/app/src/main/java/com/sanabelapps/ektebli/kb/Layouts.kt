package com.sanabelapps.ektebli.kb

import com.sanabelapps.ektebli.R
import kotlin.math.abs

/** What a key does when it doesn't write its label. */
enum class Act {
    GAP, SHIFT, DELETE, ENTER, SPACE, LANG, ABC, SYM, SYM2, NUMPAD, VOICE,
    UNDO, REDO, ALL, CUT, COPY, PASTE, SELECT, WORD, UP, DOWN, LEFT, RIGHT, HOME, END,
    WORD_LEFT, WORD_RIGHT, TOP, BOTTOM, FORWARD_DELETE, ESC, TAB, CTRL, ALT;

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
    val hold: Act? = null,
    val holdIcon: Int = 0,
    /** One of twelve keys: the letters it may mean. */
    val letters: String = "",
    val dim: Boolean = act != null && act != Act.SPACE && act != Act.ENTER,
)

class Layout(val rows: List<List<Key>>, val letters: Boolean = false)

/** Everything but the order of the Arabic letters follows the ASUS ZenUI keyboard, which its users know by heart. */
object Layouts {
    private val LATIN = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val ROWS = mapOf(
        "en" to LATIN,
        "es" to listOf("qwertyuiop", "asdfghjklñ", "zxcvbnm"),
        "it" to LATIN,
        "pt" to LATIN,
    )
    /** [dhal]: ذ stands beside 1, as on a computer. ﻻ (one character) is the key that writes لا. */
    private class Arabic(val columns: Int, val dhal: Boolean, vararg val rows: String)

    /** Arabic letter orders; Prefs.ARABIC lists them for the settings. */
    private val ARABIC_ROWS = mapOf(
        // Windows' order in eleven columns: only د moves, to the place of لا
        "ektebli" to Arabic(11, true, "ضصثقفغعهخحج", "شسيبلاتنمكط", "ئءؤردىةوزظ"),
        "windows" to Arabic(12, true, "ضصثقفغعهخحجد", "شسيبلاتنمكط", "ئءؤرﻻىةوزظ"),
        // ZenUI 1.7.10.2 (2018) on phones
        "asus" to Arabic(12, false, "ضصثقفغعهخحج", "شسيبلاتنمكط", "ئءؤرذدىةوزظ"),
        // Google's order, and Samsung's (read from Samsung Keyboard 5.9.12)
        "android" to Arabic(11, false, "ضصثقفغعهخحج", "شسيبلاتنمكط", "ذءؤرىةوزظد"),
        // Apple's "Arabic - Standard" in iOS 27
        "iphone" to Arabic(11, false, "ضصثقفغعهخحج", "شسيبلاتنمكة", "ءظطذدزروى"),
        // ZenUI 1.7.10.2 on tablets: delete and enter at the end of the upper rows
        "tablet" to Arabic(13, false, "ضصثقفغعهخحج", "شسيبلاتنمكطد", "ئءؤرذىةوزظ"),
        // Windows' "Arabic (102) AZERTY", of North Africa: ذ after ط, French signs with the digits
        "azerty" to Arabic(12, false, "ضصثقفغعهخحجد", "شسيبلاتنمكطذ", "ئءؤرﻻىةوزظ"),
        // the Mac's phonetic order: each letter where English has its sound; ض ظ ء ى, which it hides, at the ends
        "phonetic" to Arabic(11, false, "قشعرتطويهةث", "اسدفغحجكلضظ", "زخصذبنمءى"),
        // read from the right
        "alphabet" to Arabic(11, false, "زرذدخحجثتبا", "كقفغعظطضصشس", "ىةءيوهنمل"),
        // ten columns in ZenUI's order; ئ ء ؤ ى are held for
        "wide" to Arabic(10, false, "ضصقفغعهخحج", "شسيبلاتنمك", "طثرذدةوزظ"),
        // ours, from a search for the shortest way between letters that follow each other
        "invented" to Arabic(11, false, "ضزقفونكهذىظ", "طةدريالتشغء", "ثخجحبمعسصئ"),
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
        'ا' to listOf("إ", "أ", "آ", "ء", "ٱ"), 'ي' to listOf("ى", "ئ"), 'ى' to listOf("ئ", "ي"), 'ل' to listOf("لا", "لأ", "لإ", "لآ"),
        'ه' to listOf("ة", "ﷺ"), 'و' to listOf("ؤ"), 'ء' to listOf("أ", "إ", "ئ", "ؤ"), 'ج' to listOf("چ"), 'ب' to listOf("پ"), 'ف' to listOf("ڤ"),
        'ك' to listOf("گ"), 'ز' to listOf("ژ"),
    )
    private val TASHKEEL = "\u0651\u064E\u064B\u064F\u064C\u0650\u064D\u0640\u0652".map { "$it" }
    private val ALL_TASHKEEL = "\u0651\u064B\u064C\u064D\u0652\u0654\u0655\u0640\u064E\u064F\u0650\u0653\u0670\u0656".map { "$it" }
    /** What a held Latin key writes, shown small in its corner. */
    private val CORNER = mapOf(
        '1' to "!", '2' to "@", '3' to "#", '4' to "$", '5' to "%", '6' to "^", '7' to "&", '8' to "*", '9' to "(", '0' to ")",
        'q' to "[", 'w' to "]", 'p' to "+", 'h' to ":", 'j' to ";", 'k' to "\"", 'l' to "'", 'v' to "_", 'b' to "-", 'n' to "?", 'm' to "/",
    )
    private const val FRENCH = "&é\"'(-è_çà"
    private const val WESTERN = "1234567890"
    private const val EASTERN = "١٢٣٤٥٦٧٨٩٠"

    class Options(val lang: String, val numberRow: Boolean, val easternDigits: Boolean, val languages: Boolean, val field: Field = Field.TEXT, val arabic: String = "ektebli", val computer: Boolean = false,
        /** Twelve keys for the Latin letters. */
        val keypad: Boolean = false,
        /** In two halves, for screens wider than two thumbs. */
        val split: Boolean = false)
    enum class Field { TEXT, EMAIL, WEB }

    private fun digits(o: Options): List<Key> {
        val eastern = o.lang == "ar" && o.easternDigits
        val (main, other) = if (eastern) EASTERN to WESTERN else WESTERN to EASTERN
        return main.indices.map {
            val corner = if (o.lang == "ar") "" else CORNER.getValue(main[it])
            Key("${main[it]}", alts = listOf(corner.ifEmpty { "${other[it]}" }), hint = corner)
        }
    }

    private fun delete(w: Float) = Key("", Act.DELETE, weight = w, icon = R.drawable.ic_backspace, say = R.string.delete)
    private fun enter(w: Float) = Key("", Act.ENTER, weight = w, icon = R.drawable.ic_enter, say = R.string.enter)
    private fun space(w: Float) = Key("", Act.SPACE, weight = w, icon = R.drawable.ic_space, say = R.string.space)
    private fun code(lang: String) = lang.replaceFirstChar(Char::uppercaseChar)
    private fun gap(w: Float) = Key("", Act.GAP, weight = w)
    private fun chars(s: String) = s.map { Key("$it") }

    private fun bottom(o: Options, switches: List<Key>, enter: Boolean = true): List<Key> {
        val ar = o.lang == "ar"
        val left = when (o.field) {
            Field.EMAIL -> Key("@", alts = listOf("_", "-", if (ar) "،" else ","))
            Field.WEB -> Key("/", alts = listOf(":", "-", "_", "www.", "https://"))
            Field.TEXT -> if (ar) Key("،", alts = listOf("!", "؟", "؛", ":", "'", "-", "/", "\""), hint = "…") else Key(",", alts = listOf(";", ":", "'", "\""))
        }
        val dot = when {
            o.field != Field.TEXT -> Key(".", alts = listOf(".com", ".net", ".org", ".eg", "-", "_"), hint = "…")
            ar -> Key(".", alts = ALL_TASHKEEL, hint = "…")
            else -> Key(".", alts = listOf("…", "?", "!", ":", ";", ")", "(", "_", "-", "/"), hint = "…")
        }
        return if (enter) switches + left + space(4.3f) + dot + enter(2f) else switches + left + space(6.3f) + dot
    }

    /** Fills a short row with empty space: at its end ([left]) or on both sides. */
    private fun pad(keys: List<Key>, columns: Int, left: Boolean): List<Key> {
        val spare = columns - keys.sumOf { it.weight.toDouble() }.toFloat()
        return if (spare <= 0) keys else if (left) keys + gap(spare) else listOf(gap(spare / 2)) + keys + gap(spare / 2)
    }

    fun letters(o: Options): Layout = (if (if (o.lang == "ar") o.arabic == "keypad" else o.keypad) keypad(o) else (if (o.lang == "ar") arabic(o) else latin(o)).let { if (o.split) split(it) else it }).let { if (o.computer) Layout(listOf(computer()) + it.rows, letters = true) else it }

    /** The letters move to the sides; the row of the space bar stays whole, for either thumb. */
    private fun split(l: Layout) = Layout(l.rows.mapIndexed { r, row ->
        if (r == l.rows.lastIndex) return@mapIndexed row
        val all = row.sumOf { it.weight.toDouble() }.toFloat()
        var x = 0f
        val at = row.indexOfFirst { x += it.weight; x > all / 2 + 0.01f }
        row.take(at) + gap(all * 0.3f) + row.drop(at)
    }, letters = true)

    /** The twelve keys of the old phones. Tapped once each, they spell a word; held, they give one letter. */
    private fun keypad(o: Options): Layout {
        val ar = o.lang == "ar"
        val digits = digits(o)
        val faces = if (ar) listOf("ب ت ة ث", "ا ء", "س ش ص ض", "د ذ ر ز", "ج ح خ", "ن ه و ي", "ف ق ك ل م", "ط ظ ع غ") else Taps.keys(o.lang).map { it.toList().joinToString(" ") }
        val keys = Taps.keys(o.lang).mapIndexed { i, s ->
            val d = digits[i + 1].label
            Key(faces[i], alts = (if (ar) s.replace("ٱ", "") else s + s.flatMap { c -> alts(c, o.lang).filter { it.length == 1 && it[0].isLetter() } }.joinToString("").let { if (o.lang == "en") "" else it }).map { "$it" } + d, hint = d, letters = s)
        }
        fun side(k: Key) = Key(k.label, k.act, k.alts, SIDE, k.icon, k.say, hint = k.hint)
        val one = Key(if (ar) "؟" else "?", alts = listOf("!", ":", if (ar) "؛" else ";", "\"", "'", digits[0].label), hint = digits[0].label)
        val zero = digits[9].label.let { Key(it, alts = listOf(if (it == "0") "٠" else "0", "+", "*", "#")) }
        // capitals; in Arabic there are none, and "-" takes the place (in English it is under the full stop)
        val last = if (!ar) Key("", Act.SHIFT, weight = SIDE, icon = R.drawable.ic_shift, say = R.string.shift) else Key("-", alts = listOf("_", "/", "@", "(", ")"), hint = "…")
        return Layout(listOf(listOf(one, keys[0], keys[1], delete(SIDE)), keys.subList(2, 5) + side(zero), keys.subList(5, 8) + side(last), bottom(o, switches(o))), letters = true)
    }
    private const val SIDE = 0.7f

    /** The keys only a computer has, for terminals and remote desktops. */
    private fun computer() = listOf(
        Key("Esc", Act.ESC, weight = 1.2f), Key("Tab", Act.TAB, weight = 1.2f, say = R.string.tab), Key("Ctrl", Act.CTRL, weight = 1.3f), Key("Alt", Act.ALT, weight = 1.2f),
        Key("|", alts = listOf("\\", "~", "`"), hint = "\\"),
        Key("", Act.LEFT, icon = R.drawable.ic_left, say = R.string.left), Key("", Act.UP, icon = R.drawable.ic_up, say = R.string.up),
        Key("", Act.DOWN, icon = R.drawable.ic_down, say = R.string.down), Key("", Act.RIGHT, icon = R.drawable.ic_right, say = R.string.right),
    )

    private const val ARABIC_KEYS = "ضصثقفغعهخحجدشسيبلاتنمكطئءؤرىةوزظذ"
    private const val LATIN_KEYS = "qwertyuiop[]asdfghjkl;'zxcvnm,./`"
    /** The Latin letter on the same key of a computer: Ctrl with ؤ is Ctrl+C. */
    fun latin(c: Char) = ARABIC_KEYS.indexOf(c).let { if (it < 0) c else LATIN_KEYS[it] }

    private fun switches(o: Options) = listOf(
        Key(code(o.lang), Act.LANG, say = R.string.next_language, hint = "‥"),
        Key("1@#", Act.SYM, say = R.string.symbols, hold = Act.VOICE, holdIcon = R.drawable.ic_mic),
    )

    private fun arabic(o: Options): Layout {
        val a = ARABIC_ROWS[o.arabic] ?: ARABIC_ROWS.getValue("ektebli")
        val tablet = o.arabic == "tablet"
        // without the digits delete comes down, and enter with it
        val enterUp = tablet && o.numberRow
        val digits = digits(o).let { d -> if (o.arabic != "azerty") d else d.mapIndexed { i, k -> Key(k.label, alts = listOf("${FRENCH[i]}") + k.alts, hint = "${FRENCH[i]}") } }
        val out = ArrayList<List<Key>>()
        if (o.numberRow) {
            var top = if (a.dhal) listOf(Key("ذ")) + digits else digits
            if (tablet) top = top + delete(3f)
            out += pad(top, a.columns, a.dhal)
        }
        a.rows.forEachIndexed { r, s ->
            var keys = s.mapIndexed { i, c ->
                if (c == 'ﻻ') return@mapIndexed Key("لا", alts = listOf("لأ", "لإ", "لآ"))
                val digit = if (r == 0 && !o.numberRow && i < 10) digits[i].label else ""
                val dhal = if (c == 'د' && a.dhal) listOf("ذ") else emptyList()
                Key("$c", alts = (if (digit.isEmpty()) emptyList() else listOf(digit)) + dhal + ARABIC[c].orEmpty(),
                    // the wide keys, and د without a number row, tell which letter lies under them
                    hint = digit.ifEmpty { if (o.arabic == "wide" && c in "ايو") ARABIC.getValue(c).first() else if (!o.numberRow) dhal.firstOrNull().orEmpty() else "" })
            }
            if (r == 0 && (tablet || o.arabic == "asus")) keys = keys + Key("\u064B", alts = TASHKEEL, weight = a.columns - 11f)
            if (r == 1 && tablet) keys = listOf(Key("Tab", Act.TAB, say = R.string.tab)) + keys
            if (r == 2) (a.columns - keys.size).toFloat().let { keys = keys + if (enterUp) enter(it) else delete(it) }
            out += pad(keys, a.columns, a.dhal)
        }
        out += bottom(o, switches(o), !enterUp)
        return Layout(out, letters = true)
    }

    private fun latin(o: Options): Layout {
        val digits = digits(o)
        val out = ArrayList<List<Key>>()
        if (o.numberRow) out += digits
        (ROWS[o.lang] ?: LATIN).forEachIndexed { r, s ->
            val keys = s.mapIndexed { i, c ->
                val corner = (if (r == 0 && !o.numberRow && i < 10) digits[i].label else "").ifEmpty { CORNER[c].orEmpty() }
                Key("$c", alts = (if (corner.isEmpty()) emptyList() else listOf(corner)) + alts(c, o.lang), hint = corner)
            }
            out += if (r == 2) listOf(Key("", Act.SHIFT, weight = 1.5f, icon = R.drawable.ic_shift, say = R.string.shift)) + keys + delete(1.5f)
            else pad(keys, 10, false)
        }
        out += bottom(o, switches(o))
        return Layout(out, letters = true)
    }

    private fun alts(c: Char, lang: String): List<String> {
        val a = ACCENTS[c].orEmpty().map { "$it" }
        val first = FIRST[lang].orEmpty()
        return a.sortedBy { it !in first }
    }

    /** Brackets in Arabic text are drawn mirrored: the key shows what will be seen. */
    private fun bracket(open: String, close: String, ar: Boolean) = if (ar) listOf(Key(open, text = close), Key(close, text = open)) else listOf(Key(open), Key(close))

    fun symbols(o: Options, second: Boolean): Layout {
        val ar = o.lang == "ar"
        fun word(s: String) = Key(s, weight = 1.9f)
        val rows = if (!second) listOf(
            chars(WESTERN),
            listOf(Key("!", alts = listOf("¡"))) + chars("@#") + Key("$", alts = listOf("£", "€", "ج.م", "﷼")) + chars("%^&*") + bracket("(", ")", ar),
            listOf(Key("~")) + bracket("[", "]", ar) + Key("-", alts = listOf("–", "—", "·")) + Key("+", alts = listOf("±", "×", "÷")) + Key("=", alts = listOf("≠", "≈")) + Key(":") +
                Key(if (ar) "؛" else ";") + Key("\"", alts = listOf("«", "»", "“", "”")) + Key("'", alts = listOf("‘", "’")),
            listOf(Key("1/2", Act.SYM2, weight = 1.4f, say = R.string.more_symbols)) + bracket("{", "}", ar) + bracket("<", ">", ar) + Key("_") +
                Key(if (ar) "؟" else "?", alts = listOf(if (ar) "?" else "¿")) + Key("/", alts = listOf("|")) + delete(1.4f),
        ) else listOf(
            chars("$€¥") + Key("ريال") + chars("βμ℃℉¦\\"),
            chars("©※√º²§★☆♡÷"),
            chars("`—") + word(":-D") + word(":-P") + word(":'-(") + word("°_°"),
            listOf(Key("2/2", Act.SYM, weight = 1.9f, say = R.string.symbols), word("^_^"), word(";^)"), word(">\"<"), delete(1.9f)),
        )
        return Layout(rows + listOf(bottom(o, listOf(Key(code(o.lang), Act.ABC, weight = 2f, say = R.string.letters)))))
    }

    /** Always western digits: phone numbers, codes and sums. */
    fun numpad(): Layout {
        fun d(s: String) = Key(s, weight = 1.6f, alts = if (s in WESTERN) listOf("${EASTERN[WESTERN.indexOf(s)]}") else emptyList())
        return Layout(
            listOf(
                listOf(Key("+", alts = listOf("-", "=", "×", "÷")), d("1"), d("2"), d("3"), Key(",")),
                listOf(Key("("), d("4"), d("5"), d("6"), Key(";", alts = listOf(":"), hint = ":")),
                listOf(Key(")", alts = listOf("-"), hint = "-"), d("7"), d("8"), d("9"), delete(1f)),
                listOf(Key(".", alts = listOf("/", "%"), hint = "/"), Key("*", weight = 1.6f), d("0"), Key("#", weight = 1.6f), enter(1f)),
            ),
        )
    }

    /** The cross of arrows is ZenUI's; the four keys in its empty corners are ours. */
    fun control(): Layout {
        fun k(act: Act, say: Int, icon: Int = 0, w: Float = 1f, hold: Act? = null, dim: Boolean = false) = Key("", act, icon = icon, say = say, weight = w, hold = hold, dim = dim)
        return Layout(
            listOf(
                listOf(k(Act.CUT, R.string.cut), k(Act.UNDO, R.string.undo, R.drawable.ic_undo, dim = true), k(Act.UP, R.string.up, R.drawable.ic_up), k(Act.REDO, R.string.redo, R.drawable.ic_redo, dim = true), delete(1f)),
                listOf(k(Act.COPY, R.string.copy), k(Act.LEFT, R.string.left, R.drawable.ic_left), k(Act.SELECT, R.string.select, hold = Act.WORD), k(Act.RIGHT, R.string.right, R.drawable.ic_right), k(Act.ALL, R.string.select_all)),
                listOf(k(Act.PASTE, R.string.paste), k(Act.WORD_LEFT, R.string.word_left, R.drawable.ic_word_left, dim = true), k(Act.DOWN, R.string.down, R.drawable.ic_down), k(Act.WORD_RIGHT, R.string.word_right, R.drawable.ic_word_right, dim = true), space(1f)),
                listOf(k(Act.ABC, R.string.letters, R.drawable.ic_letters), k(Act.HOME, R.string.line_start, R.drawable.ic_home, 1.5f, Act.TOP), k(Act.END, R.string.line_end, R.drawable.ic_end, 1.5f, Act.BOTTOM), enter(1f)),
            ),
        )
    }

    /** Letters whose keys touch, for guessing slips. Accents and hamzas count as their key. */
    fun near(lang: String, arabic: String = "ektebli"): Set<Int> {
        val out = HashSet<Int>()
        val at = if (lang == "ar") letters(Options(lang, true, false, false, arabic = arabic)).rows.flatMapIndexed { r, row ->
            var x = 0f
            row.mapNotNull { k -> (if (k.act == null && k.label.length == 1 && k.label[0].isLetter()) Triple(fold(k.label).first(), x + k.weight / 2, r) else null).also { x += k.weight } }
        } else (ROWS[lang] ?: LATIN).flatMapIndexed { r, s -> s.mapIndexed { i, c -> Triple(fold("$c").firstOrNull() ?: c, i + r * 0.5f, r) } }
        for (a in at) for (b in at) if (a.first != b.first && abs(a.third - b.third) <= 1 && abs(a.second - b.second) <= 1f) out += Words.pair(a.first, b.first)
        return out
    }

    val NAMES = mapOf("ar" to "العربية", "en" to "English", "es" to "Español", "it" to "Italiano", "pt" to "Português")
}
