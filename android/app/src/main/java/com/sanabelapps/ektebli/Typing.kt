package com.sanabelapps.ektebli

import android.os.Handler
import android.os.Looper
import com.sanabelapps.ektebli.kb.Dates
import com.sanabelapps.ektebli.kb.Glide
import com.sanabelapps.ektebli.kb.Learned
import com.sanabelapps.ektebli.kb.Shift
import com.sanabelapps.ektebli.kb.Strip
import com.sanabelapps.ektebli.kb.Suggest
import com.sanabelapps.ektebli.kb.Taps
import com.sanabelapps.ektebli.kb.isWordChar
import com.sanabelapps.ektebli.kb.lastWord
import com.sanabelapps.ektebli.kb.previousWord
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.Executors

/** The words: what the bar offers, corrections, swiped words, and what is learned. */
class Typing(private val desk: Desk, files: File, private val suggest: Suggest) {
    private class Fix(val typed: String, val written: String)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val file = File(files, "keyboard/words.tsv")
    private val restored = File(files, RESTORED) // words from a backup
    private val learned get() = suggest.learned
    private var options = Suggest.Options("en", listOf("en"))
    private var asked = 0

    private var fix: Fix? = null // the last word was changed: delete brings the typed one back
    private var glided: List<String> = emptyList() // the last word was swiped; first is what was written
    private val taps = ArrayList<Taps.Slot>() // the word came from the twelve keys, one of these for each letter
    private var tapped = Taps.Found(emptyList(), false) // what they may mean; first is what was written
    private var autoSpace = false // the space before the cursor was ours

    /** Takes in the settings, and reads the word lists that are missing. */
    fun load() {
        val p = desk.prefs
        options = Suggest.Options(p.lang, p.langs, p.on("correct"), p.on("mixed"), p.shortcuts.entries.associate { it.key.lowercase() to Dates.fill(it.value, LocalDateTime.now()) }, p.hidden)
        // the app can empty this file ("forget my words"): then what is in memory goes too
        if (p.forget) { p.forget = false; file.delete(); suggest.learned = null }
        if (learned == null) suggest.learned = Learned(file)
        if (restored.exists()) worker.execute { learned?.merge(restored); restored.delete() }
        val arabic = p.arabic
        for (lang in if (p.on("mixed")) (listOf(p.lang) + p.langs).distinct() else listOf(p.lang)) if (!suggest.ready(lang, arabic)) worker.execute {
            suggest.load(lang, arabic)
            main.post { desk.lookSoon() }
        }
        if (p.twelve) p.lang.let { l -> if (suggest.taps(l) == null) worker.execute { suggest.loadTaps(l) } }
    }

    fun save() = worker.execute { learned?.save() }

    fun close() {
        main.removeCallbacksAndMessages(null)
        save()
        worker.shutdown()
    }

    /** The cursor went elsewhere: what was known about the last word no longer holds. */
    fun reset() { fix = null; glided = emptyList(); autoSpace = false; untap() }
    private fun untap() { taps.clear(); tapped = Taps.Found(emptyList(), false) }
    private fun guessed(word: String) = word.isNotEmpty() && tapped.words.firstOrNull() == word

    fun before(n: Int = 64): String = if (desk.field.secret) "" else desk.connection?.getTextBeforeCursor(n, 0)?.toString().orEmpty()
    private fun atSentenceStart(before: String, word: String) = before.dropLast(word.length).trimEnd(' ').let { it.isEmpty() || it.last() in ".!?؟\n" }
    private fun mayLearn() = desk.prefs.on("learn") && desk.field.prose && !desk.field.forgetful
    private fun write(s: String) { desk.connection?.commitText(s, 1) }

    private fun replaceWord(old: String, new: String) {
        desk.connection?.batch {
            it.deleteSurroundingText(old.length, 0)
            it.commitText(new, 1)
        }
    }

    /** Suggestions for where the cursor is now. [first]: what goes before them, [clip]: what was just copied. */
    fun look(first: List<Strip.Item>, clip: List<Strip.Item>) {
        val mine = ++asked
        // the choice between words is part of typing on twelve keys, not a suggestion
        if (tapped.words.isNotEmpty() && desk.field.prose && !desk.selected && guessed(lastWord(before()))) return desk.offer(tapped.words.mapIndexed { i, w -> Strip.Item(w, strong = i == 0) })
        if (!desk.field.prose || !desk.prefs.on("suggest") || desk.selected) return desk.offer((first + clip).take(MOST))
        val before = before()
        val word = lastWord(before)
        if (glided.firstOrNull() == word && word.isNotEmpty()) return desk.offer(glided.take(4).mapIndexed { i, w -> Strip.Item(w, strong = i == 0) })
        val o = options
        val now = Dates.offers(word, LocalDateTime.now()).map { Strip.Item(it, Strip.Kind.PHRASE) }
        worker.execute {
            val items = suggest.items(before, o)
            main.post { if (mine == asked) desk.offer(if (word.isEmpty()) (first + clip + items).take(MOST) else if (first.isEmpty() && now.isEmpty()) items else (first + now + items).take(MOST)) }
        }
    }

    /** The bar shows something else: an answer still on its way comes too late. */
    fun lookAway() { asked++ }

    fun picked(i: Strip.Item) {
        val before = before()
        val word = lastWord(before)
        when (i.kind) {
            Strip.Kind.UNHIDE -> { desk.prefs.hidden -= i.text.lowercase(); load() }
            Strip.Kind.LITERAL -> { if (mayLearn()) learned?.add(word, previousWord(before), false, 2); write(" "); autoSpace = true }
            Strip.Kind.REPAIR -> if (i.over != null && before.endsWith(i.over)) { replaceWord(i.over, i.text + " "); autoSpace = true }
            else -> {
                if (mayLearn() && i.kind == Strip.Kind.WORD) learned?.add(i.text, previousWord(before), atSentenceStart(before, word))
                replaceWord(word, i.text + " ")
                autoSpace = true
            }
        }
        glided = emptyList(); fix = null; untap()
        desk.lookSoon()
    }

    /** Holding a suggestion: never offer it again, and forget it if it was learned. */
    fun hide(i: Strip.Item) {
        if (i.kind != Strip.Kind.WORD && i.kind != Strip.Kind.REPAIR) return
        desk.prefs.hidden += i.text.lowercase()
        learned?.forget(i.text)
        glided = emptyList(); untap()
        load()
        lookAway()
        desk.offer(listOf(Strip.Item(i.text, Strip.Kind.UNHIDE)))
    }

    /** The word is complete: expand, correct, remember. [end]: what completes it. */
    fun finishWord(end: String) {
        fix = null
        val f = desk.field
        if (f.secret || f.numeric || desk.selected) return
        val before = before()
        val word = lastWord(before)
        if (word.isEmpty()) return
        val guess = guessed(word)
        // half a word, because the list has none for these keys, is not worth remembering; letters chosen one by one are
        val known = !guess || tapped.sure || taps.any { it.letters.length == 1 }
        untap()
        val phrase = options.shortcuts[word.lowercase()] // the person's own: also where nothing is suggested
        val better = phrase ?: if (f.prose && glided.firstOrNull() != word && !guess) suggest.correct(word, previousWord(before), options) else null
        if (better != null && better != word) {
            replaceWord(word, better)
            fix = Fix(word, better + end)
        }
        if (mayLearn() && phrase == null && known) learned?.add(better ?: word, previousWord(before), atSentenceStart(before, word))
    }

    /** One of the twelve keys, or ([letters] being one) a letter chosen from it. */
    fun tap(letters: String, upper: Boolean) {
        if (desk.selected) { write(""); untap() }
        if (glided.isNotEmpty()) { write(" "); glided = emptyList() }
        val before = before()
        val word = lastWord(before)
        // going on with a word that was not tapped: its letters are certain
        if (!guessed(word)) { untap(); Taps.letters(word).mapTo(taps) { Taps.Slot("$it", it.isUpperCase()) } }
        fix = null
        autoSpace = false
        taps += Taps.Slot(letters, upper)
        guess(word, previousWord(before))
    }

    private fun guess(old: String, previous: String) {
        val own = learned
        val usual = suggest.usual(previous, desk.prefs.lang)
        val found = suggest.taps(desk.prefs.lang)?.find(taps, own?.often().orEmpty(), options.hidden) { (own?.bonus(it, previous) ?: 0f) + (if (it in usual) 1.5f else 0f) } ?: Taps.Found(emptyList(), false)
        // nothing whole: the beginning of the likeliest longer word, else what stood there and the key's first letter
        val text = if (found.sure) found.words[0] else {
            val start = found.words.firstOrNull()?.let { w -> var n = 0; w.takeWhile { c -> if (Taps.letters("$c").isNotEmpty()) n++; n <= taps.size } }
            start ?: if (taps.size == 1 || old.length >= taps.size) old.take(taps.size).ifEmpty { first(taps[0]) } else old + first(taps.last())
        }
        replaceWord(old, text)
        tapped = Taps.Found(listOf(text) + found.words.filter { it != text }, found.sure)
    }
    private fun first(s: Taps.Slot) = s.letters.take(1).let { if (s.upper) it.uppercase() else it }

    fun type(text: String) {
        val c = text[0]
        if (taps.isNotEmpty() && text.length == 1 && c.isLetter()) return tap(text, c.isUpperCase())
        if (c.isLetter() && glided.isNotEmpty() && desk.field.prose) write(" ")
        if (!isWordChar(c)) {
            if (c in ".,!?:;،؟؛)" && autoSpace && before(1) == " ") desk.connection?.deleteSurroundingText(1, 0)
            finishWord(text)
        } else {
            fix = null
        }
        glided = emptyList(); untap()
        autoSpace = false
        write(text)
    }

    /** False: the space was there already, ours. */
    fun space(): Boolean {
        val there = autoSpace && before(1) == " "
        if (!there) write(" ")
        autoSpace = false
        glided = emptyList()
        return !there
    }

    fun common(word: String) = suggest.common(word)

    /** The words a swipe may mean, best first. */
    fun decode(xs: FloatArray, ys: FloatArray, map: Glide.Map, shift: Shift = Shift.OFF): List<String> {
        val words = suggest.words(desk.prefs.lang) ?: return emptyList()
        val before = before()
        val previous = lastWord(before).ifEmpty { previousWord(before) }
        return Glide.decode(xs, ys, map, words, { learned?.bonus(it, previous) ?: 0f }).filter { it.lowercase() !in options.hidden }
            .map { if (shift == Shift.LOCK) it.uppercase() else if (shift == Shift.ON) it.replaceFirstChar(Char::uppercaseChar) else it }
    }

    fun glide(found: List<String>) {
        val before = before()
        val last = lastWord(before)
        if (mayLearn() && glided.firstOrNull() == last && last.isNotEmpty()) learned?.add(last, previousWord(before), atSentenceStart(before, last))
        write(if (before.isNotEmpty() && (isWordChar(before.last()) || before.last() in ".,!?:;،؟؛")) " ${found[0]}" else found[0])
        reset()
        glided = found
    }

    /** Delete right after a correction or a swiped word takes that back. False: there is nothing to take back. */
    fun undo(): Boolean {
        val f = fix
        val g = glided.firstOrNull()
        val word = lastWord(before())
        if (!desk.selected && taps.isNotEmpty() && guessed(word)) { // the last tap, not the last letter: the word may change
            taps.removeAt(taps.lastIndex)
            if (taps.isEmpty()) { replaceWord(word, ""); reset() } else guess(word, previousWord(before()))
            return true
        }
        reset()
        if (desk.selected) return false
        if (f != null && before().endsWith(f.written)) {
            replaceWord(f.written, f.typed + f.written.last())
            if (mayLearn()) learned?.add(f.typed, "", false, 2) // meant it: don't correct it again
            return true
        }
        if (g != null && before().endsWith(g)) { replaceWord(g, ""); return true }
        return false
    }

    companion object {
        /** Where the app leaves the words of a backup for the keyboard. */
        const val RESTORED = "keyboard/words-in.tsv"
        private const val MOST = 3
    }
}
