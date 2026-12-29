package com.sanabelapps.ektebli

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.sanabelapps.ektebli.asr.Dictation
import com.sanabelapps.ektebli.kb.Erase
import com.sanabelapps.ektebli.kb.Act
import com.sanabelapps.ektebli.kb.Clips
import com.sanabelapps.ektebli.kb.Glide
import com.sanabelapps.ektebli.kb.Key
import com.sanabelapps.ektebli.kb.KeyboardView
import com.sanabelapps.ektebli.kb.Layouts
import com.sanabelapps.ektebli.kb.Learned
import com.sanabelapps.ektebli.kb.Panels
import com.sanabelapps.ektebli.kb.Parts
import com.sanabelapps.ektebli.kb.PopView
import com.sanabelapps.ektebli.kb.Shift
import com.sanabelapps.ektebli.kb.Skin
import com.sanabelapps.ektebli.kb.Strip
import com.sanabelapps.ektebli.kb.Words
import com.sanabelapps.ektebli.kb.isWordChar
import com.sanabelapps.ektebli.kb.lastWord
import com.sanabelapps.ektebli.kb.matchCase
import com.sanabelapps.ektebli.kb.previousWord
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * The keyboard: letters, symbols, numbers, a control panel, copied texts, emoji and voice, in any app.
 *
 * Typed text is committed letter by letter, and the word at the cursor is read back from the app when
 * it is needed: nothing can go out of step. Only voice uses "composing" text, for words that may still change.
 * The class keeps its first name: renaming it would turn the keyboard off on every phone that has it.
 */
class VoiceKeyboard : InputMethodService(), KeyboardView.Listener {
    private enum class State { IDLE, LISTENING, FINISHING }
    private enum class Panel { LETTERS, SYMBOLS, SYMBOLS2, NUMPAD, CONTROL, CLIPS, EMOJI, MENU, SIZE, VOICE }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val pause = Runnable { stopListening() }
    private lateinit var prefs: Prefs
    private lateinit var clips: Clips

    private var state = State.IDLE
    private var ear: Ear? = null
    private var composing = ""
    private var typed = false // this dictation has committed text
    private var lead: String? = null // the space between the text already there and ours
    private var sawText = false // the app answers when asked for its text

    private var panel = Panel.LETTERS
    private var alone = false // opened as the voice keyboard: "back" leaves to the one before
    private var selecting = false
    private var selStart = 0
    private var selEnd = 0

    private class Fix(val typed: String, val written: String)
    private var fix: Fix? = null // the last word was changed: delete brings the typed one back
    private var glided: List<String> = emptyList() // the last word was swiped; first is what was written
    private var autoSpace = false // the space before the cursor was ours
    private var lastSpace = 0L
    private var handShift = false // the person pressed shift
    private var shiftAt = 0L
    private var copied: Pair<String, Long>? = null
    private var asked = 0

    private var skin: Skin? = null
    private var parts: Parts? = null
    private var root: FrameLayout? = null
    private var body: FrameLayout? = null
    private var strip: Strip? = null
    private var keys: KeyboardView? = null
    private var pop: PopView? = null
    private var status: TextView? = null
    private var mic: MicButton? = null
    private var langKey: TextView? = null
    private var enterKey: ImageView? = null
    private var builtFor = ""

    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private val onCopy = ClipboardManager.OnPrimaryClipChangedListener { copied() }
    private val look = Runnable { look() }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        clips = Clips(File(filesDir, "clips.bin"))
        clipboard.addPrimaryClipChangedListener(onCopy)
    }

    override fun onDestroy() {
        ear?.dictation?.cancel()
        clipboard.removePrimaryClipChangedListener(onCopy)
        main.removeCallbacksAndMessages(null)
        worker.execute { learned?.save() }
        worker.shutdown()
        super.onDestroy()
    }

    // ---- the field

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        marked = null
        super.onStartInputView(info, restarting)
        prefs.reload()
        if (looks() != builtFor) setInputView(onCreateInputView())
        selStart = info.initialSelStart
        selEnd = info.initialSelEnd
        loadWords()
        if (restarting && panel == Panel.VOICE) {
            show()
            if (state == State.LISTENING && cleared()) restart()
            return
        }
        if (!restarting) {
            fix = null; glided = emptyList(); autoSpace = false; selecting = false; handShift = false
            keys?.shift = Shift.OFF
            alone = false
            if (voiceMode() && !secret()) { openVoice(); alone = true; return }
            open(if (numeric()) Panel.NUMPAD else Panel.LETTERS)
        } else {
            enterIcons()
        }
        look()
    }

    override fun onCurrentInputMethodSubtypeChanged(subtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(subtype)
        if (isInputViewShown && subtype?.mode == "voice" && !secret()) { openVoice(); alone = true }
    }

    override fun onFinishInputView(finishing: Boolean) {
        settle()
        main.removeCallbacks(look)
        worker.execute { learned?.save() }
        super.onFinishInputView(finishing)
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, compStart: Int, compEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, compStart, compEnd)
        selStart = start
        selEnd = end
        // the user tapped elsewhere in the text: what was said stays where it is, go on from the new place
        if (state == State.LISTENING && composing.isNotEmpty() && compStart >= 0 && (start < compStart || end > compEnd)) restart()
        if (marked == null) lookSoon()
    }

    override fun onEvaluateFullscreenMode() = false

    /** Also with a physical keyboard attached, when it was opened to speak. */
    override fun onEvaluateInputViewShown() = super.onEvaluateInputViewShown() || voiceMode()

    /** Another keyboard's mic key, or the person, chose the voice half of Ektebli. */
    private fun voiceMode() = getSystemService(InputMethodManager::class.java).currentInputMethodSubtype?.mode == "voice"

    private fun action(): Int {
        val o = currentInputEditorInfo?.imeOptions ?: return EditorInfo.IME_ACTION_NONE
        return if (o and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE else o and EditorInfo.IME_MASK_ACTION
    }

    private fun input() = currentInputEditorInfo?.inputType ?: 0
    private fun variation(): Int = input() and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
    private fun numeric() = input() and InputType.TYPE_MASK_CLASS in setOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME)

    /** A password: never listens by itself, suggests, or remembers. */
    private fun secret() = variation() in setOf(
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
    )

    private fun field() = when (variation()) {
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Layouts.Field.EMAIL
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI -> Layouts.Field.WEB
        else -> Layouts.Field.TEXT
    }

    /** Ordinary writing, where words can be suggested and corrected. */
    private fun prose() = input() and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !secret() && field() == Layouts.Field.TEXT &&
        input() and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

    private fun mayLearn() = prefs.on("learn") && prose() && (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0

    /** A search box or address bar: "weather in Cairo", not "Weather in Cairo." */
    private fun query() = action() == EditorInfo.IME_ACTION_SEARCH || action() == EditorInfo.IME_ACTION_GO ||
        variation() == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI

    /** The app emptied the field under us (the message was sent). */
    private fun cleared(): Boolean {
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(1, 0) ?: return false
        val after = ic.getTextAfterCursor(1, 0) ?: return false
        if (before.isNotEmpty() || after.isNotEmpty()) { sawText = true; return false }
        return sawText && (composing.isNotEmpty() || typed)
    }

    // ---- listening

    private inner class Ear : Dictation.Listener {
        lateinit var dictation: Dictation

        override fun onLevel(level: Float) { if (ear === this && state == State.LISTENING) mic?.level = level }

        override fun onText(commit: String, partial: String) {
            if (ear !== this) return
            if (cleared()) return if (state == State.LISTENING) restart() else forget()
            if (state == State.LISTENING) resetPause()
            write(commit, partial)
        }

        override fun onEnd(whole: String?, error: String?) {
            if (ear !== this) return
            settle()
            if (error != null) status?.setText(R.string.mic_error)
        }
    }

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            state = State.IDLE
            show()
            status?.setText(R.string.mic_needed)
            return
        }
        forget()
        val e = Ear()
        ear = e
        state = State.LISTENING
        e.dictation = Dictation(this, prefs.lang, e).start()
        resetPause()
        show()
    }

    /** Lets the last words come, then rests. */
    private fun stopListening() {
        if (state != State.LISTENING) return
        state = State.FINISHING
        main.removeCallbacks(pause)
        ear?.dictation?.stop()
        show()
    }

    /** Ends now; words on screen stay as they are. */
    private fun settle() {
        if (composing.isNotEmpty()) currentInputConnection?.commitText(composing.removeSuffix("..."), 1)
        forget()
        show()
    }

    private fun restart() {
        currentInputConnection?.finishComposingText()
        listen()
    }

    private fun forget() {
        ear?.dictation?.cancel()
        ear = null
        state = State.IDLE
        composing = ""
        typed = false
        lead = null
        sawText = false
        main.removeCallbacks(pause)
    }

    /** Nothing said for a while: rest the microphone (and the battery). */
    private fun resetPause() {
        main.removeCallbacks(pause)
        main.postDelayed(pause, 25_000)
    }

    private fun write(commit: String, partial: String) {
        val ic = currentInputConnection ?: return
        val space = lead ?: ic.getTextBeforeCursor(1, 0).let { if (it.isNullOrEmpty() || it.last().isWhitespace() || it.last() in "([{«\"'") "" else " " }.also { lead = it }
        val final = if (query()) commit.trimEnd('.', '،', ',') else commit
        ic.beginBatchEdit()
        if (final.isNotEmpty()) {
            ic.commitText((if (typed) "" else space) + final, 1)
            typed = true
            composing = ""
        }
        val next = if (partial.isEmpty()) "" else (if (typed) "" else space) + partial
        if (next.isNotEmpty() || composing.isNotEmpty()) ic.setComposingText(next, 1)
        composing = next
        ic.endBatchEdit()
    }

    private fun micTapped() = when (state) {
        State.LISTENING -> stopListening()
        State.FINISHING -> {}
        State.IDLE -> if (micAllowed()) listen() else openApp()
    }

    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun openApp() = startActivity(Intent(this, MainActivity::class.java).putExtra("setup", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    // ---- words

    private val dictionaries = ConcurrentHashMap<String, Words>()
    @Volatile private var learned: Learned? = null
    private var nearFor = ""
    private var shortcuts = emptyMap<String, String>()

    private fun loadWords() {
        val lang = prefs.lang
        val arabic = prefs.arabic
        if (arabic != nearFor) { nearFor = arabic; dictionaries.remove("ar") } // other keys are neighbours now
        shortcuts = prefs.shortcuts.mapKeys { it.key.lowercase() }
        // the app can empty this file ("forget my words"): then what is in memory goes too
        val file = File(filesDir, "keyboard/words.tsv")
        if (prefs.forget) { prefs.forget = false; file.delete(); learned = null }
        if (learned == null) learned = Learned(file)
        if (!dictionaries.containsKey(lang)) worker.execute {
            if (!dictionaries.containsKey(lang)) dictionaries[lang] = assets.open("kb/$lang.txt").bufferedReader().useLines { Words(it, Layouts.near(lang, arabic)) }
            main.post { lookSoon() }
        }
    }

    private fun before(n: Int = 64): String = if (secret()) "" else currentInputConnection?.getTextBeforeCursor(n, 0)?.toString().orEmpty()
    private fun atSentenceStart(before: String, word: String) = before.dropLast(word.length).trimEnd(' ').let { it.isEmpty() || it.last() in ".!?؟\n" }

    private fun replaceWord(old: String, new: String) = edit {
        it.deleteSurroundingText(old.length, 0)
        it.commitText(new, 1)
    }

    private inline fun edit(f: (InputConnection) -> Unit) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        f(ic)
        ic.endBatchEdit()
    }

    private fun lookSoon() {
        main.removeCallbacks(look)
        main.postDelayed(look, 25)
    }

    /** After every change: capitals and suggestions for where the cursor is now. */
    private fun look() {
        if (!isInputViewShown || panel == Panel.VOICE) return
        val ic = currentInputConnection
        val k = keys
        if (k != null && !handShift && k.shift != Shift.LOCK) {
            val caps = prefs.on("capitals") && prefs.lang != "ar" && input() and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
                field() == Layouts.Field.TEXT && !secret() && (ic?.getCursorCapsMode(input()) ?: 0) != 0
            k.shift = if (caps) Shift.ON else Shift.OFF
        }
        val mine = ++asked
        if (panel != Panel.LETTERS) { strip?.show(emptyList()); return } // the tools stay at hand
        val fresh = copied?.takeIf { SystemClock.elapsedRealtime() - it.second < 60_000 && !secret() }
        val clip = listOfNotNull(fresh?.let { Strip.Item(it.first, Strip.Kind.CLIP) })
        if (!prose() || !prefs.on("suggest") || selStart != selEnd) { strip?.show(clip); return }
        val before = before()
        val word = lastWord(before)
        val previous = previousWord(before)
        if (glided.firstOrNull() == word && word.isNotEmpty()) { strip?.show(glided.take(4).mapIndexed { i, w -> Strip.Item(w, strong = i == 0) }); return }
        val lang = prefs.lang
        val mayCorrect = prefs.on("correct") && lang != "ar"
        worker.execute {
            val items = suggest(word, previous, lang, mayCorrect)
            main.post { if (mine == asked) strip?.show(if (word.isEmpty()) (clip + items).take(3) else items) }
        }
    }

    private fun suggest(word: String, previous: String, lang: String, mayCorrect: Boolean): List<Strip.Item> {
        val own = learned ?: return emptyList()
        if (word.isEmpty()) return if (previous.isEmpty()) emptyList() else own.after(previous, 3).map { Strip.Item(it) }
        val out = ArrayList<Strip.Item>()
        shortcuts[word.lowercase()]?.let { out += Strip.Item(it, Strip.Kind.PHRASE, strong = true) }
        val words = dictionaries[lang] ?: return out
        val fixed = if (mayCorrect && out.isEmpty() && !own.knows(word)) words.correct(word) else null
        if (fixed != null) {
            out += Strip.Item(word, Strip.Kind.LITERAL)
            out += Strip.Item(fixed, strong = true)
        }
        val scores = LinkedHashMap<String, Float>()
        for (h in words.search(word)) scores[h.word] = h.score + own.bonus(h.word, previous)
        for ((w, n) in own.startingWith(word)) scores[w] = maxOf(scores[w] ?: 0f, 4f + own.bonus(w, previous) + minOf(n, 10) * 0.1f)
        scores.entries.sortedByDescending { it.value }.map { matchCase(word, it.key) }.distinct()
            .filter { w -> out.none { it.text == w } }.take(3 - out.size.coerceAtMost(2)).forEach { out += Strip.Item(it) }
        return out
    }

    private fun picked(i: Strip.Item) {
        val before = before()
        val word = lastWord(before)
        when (i.kind) {
            Strip.Kind.CLIP -> { copied = null; currentInputConnection?.commitText(i.text, 1) }
            Strip.Kind.LITERAL -> { learned?.add(word, previousWord(before), false, 2); write(" "); autoSpace = true }
            else -> {
                if (mayLearn() && i.kind == Strip.Kind.WORD) learned?.add(i.text, previousWord(before), atSentenceStart(before, word))
                replaceWord(word, i.text + " ")
                autoSpace = true
            }
        }
        glided = emptyList(); fix = null
        typedLetter()
        lookSoon()
    }

    /** Holding a suggestion forgets it, if it was learned. */
    private fun heldSuggestion(i: Strip.Item) {
        if (i.kind == Strip.Kind.WORD) { learned?.forget(i.text); lookSoon() }
        if (i.kind == Strip.Kind.CLIP) { copied = null; clips.remove(i.text); lookSoon() }
    }

    /** The word is complete: expand, correct, remember. [end]: what completes it. */
    private fun finishWord(end: String) {
        fix = null
        if (secret() || numeric() || selStart != selEnd) return
        val before = before()
        val word = lastWord(before)
        if (word.isEmpty()) return
        val phrase = shortcuts[word.lowercase()] // the person's own: also where nothing is suggested
        val own = learned
        val better = phrase ?: if (prose() && prefs.on("correct") && prefs.lang != "ar" && own?.knows(word) != true && glided.firstOrNull() != word) dictionaries[prefs.lang]?.correct(word) else null
        if (better != null && better != word) {
            replaceWord(word, better)
            fix = Fix(word, better + end)
        }
        if (mayLearn() && phrase == null) own?.add(better ?: word, previousWord(before), atSentenceStart(before, word))
    }

    private fun write(s: String) { currentInputConnection?.commitText(s, 1) }

    private fun typedLetter() {
        handShift = false
        if (keys?.shift == Shift.ON) keys?.shift = Shift.OFF
    }

    override fun onText(text: String) {
        selecting(false)
        val c = text[0]
        val letter = c.isLetter()
        if (letter && glided.isNotEmpty() && prose()) write(" ")
        if (!isWordChar(c)) {
            if (c in ".,!?:;،؟؛)" && autoSpace && before(1) == " ") edit { it.deleteSurroundingText(1, 0) }
            finishWord(text)
        } else {
            fix = null
        }
        glided = emptyList()
        autoSpace = false
        lastSpace = 0
        write(text)
        if (letter) typedLetter()
        lookSoon()
    }

    override fun onGlide(xs: FloatArray, ys: FloatArray, map: Glide.Map) {
        val words = dictionaries[prefs.lang] ?: return
        val before = before()
        val last = lastWord(before)
        val previous = last.ifEmpty { previousWord(before) }
        val own = learned
        val shift = keys?.shift ?: Shift.OFF
        val found = Glide.decode(xs, ys, map, words, { own?.bonus(it, previous) ?: 0f })
            .map { if (shift == Shift.LOCK) it.uppercase() else if (shift == Shift.ON) it.replaceFirstChar(Char::uppercaseChar) else it }
        if (found.isEmpty()) return
        selecting(false)
        if (mayLearn() && glided.firstOrNull() == last && last.isNotEmpty()) own?.add(last, previousWord(before), atSentenceStart(before, last))
        write(if (before.isNotEmpty() && (isWordChar(before.last()) || before.last() in ".,!?:;،؟؛")) " ${found[0]}" else found[0])
        fix = null; autoSpace = false
        glided = found
        typedLetter()
        lookSoon()
    }

    // ---- keys

    override fun onPress(key: Key) {
        keys?.let(::tick)
    }

    override fun onAct(act: Act, repeat: Int) {
        when (act) {
            Act.GAP -> {}
            Act.SHIFT -> shift()
            Act.DELETE -> if (repeat > 25) { if (repeat % 5 == 0) onDeleteWord() } else delete()
            Act.ENTER -> enter()
            Act.SPACE -> space()
            Act.LANG -> nextLanguage()
            Act.ABC -> open(Panel.LETTERS)
            Act.SYM -> open(Panel.SYMBOLS)
            Act.SYM2 -> open(Panel.SYMBOLS2)
            Act.VOICE -> openVoice()
            Act.NUMPAD -> open(Panel.NUMPAD)
            Act.UNDO -> press(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            Act.REDO -> press(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or SHIFTED)
            Act.ALL -> currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
            Act.CUT -> { currentInputConnection?.performContextMenuAction(android.R.id.cut); selecting(false) }
            Act.COPY -> { currentInputConnection?.performContextMenuAction(android.R.id.copy); selecting(false) }
            Act.PASTE -> { currentInputConnection?.performContextMenuAction(android.R.id.paste); selecting(false) }
            Act.SELECT -> selecting(!selecting)
            Act.WORD -> selectWord()
            Act.UP -> go(KeyEvent.KEYCODE_DPAD_UP)
            Act.DOWN -> go(KeyEvent.KEYCODE_DPAD_DOWN)
            Act.LEFT -> onSlide(-1)
            Act.RIGHT -> onSlide(1)
            Act.HOME -> go(KeyEvent.KEYCODE_MOVE_HOME)
            Act.END -> go(KeyEvent.KEYCODE_MOVE_END)
            Act.WORD_LEFT -> go(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            Act.WORD_RIGHT -> go(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            Act.TOP -> go(KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            Act.BOTTOM -> go(KeyEvent.KEYCODE_MOVE_END, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            Act.FORWARD_DELETE -> { press(KeyEvent.KEYCODE_FORWARD_DEL); selecting(false) }
            Act.ESC -> press(KeyEvent.KEYCODE_ESCAPE)
            Act.TAB -> press(KeyEvent.KEYCODE_TAB)
        }
    }

    private fun shift() {
        val k = keys ?: return
        val now = SystemClock.uptimeMillis()
        k.shift = when {
            k.shift == Shift.LOCK -> Shift.OFF
            now - shiftAt < 350 -> Shift.LOCK
            k.shift == Shift.ON -> Shift.OFF
            else -> Shift.ON
        }
        handShift = true
        shiftAt = now
    }

    private fun selecting(on: Boolean) { selecting = on; keys?.selecting = on }

    /** A key as a physical keyboard would send it. */
    private fun press(code: Int, meta: Int = 0) {
        val ic = currentInputConnection ?: return
        val t = SystemClock.uptimeMillis()
        fun send(action: Int, c: Int, m: Int) = ic.sendKeyEvent(
            KeyEvent(t, SystemClock.uptimeMillis(), action, c, 0, m, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE),
        )
        // text fields only extend a selection after they saw shift itself go down
        val shifted = meta and KeyEvent.META_SHIFT_ON != 0
        if (shifted) send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, SHIFTED)
        send(KeyEvent.ACTION_DOWN, code, meta)
        send(KeyEvent.ACTION_UP, code, meta)
        if (shifted) send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0)
    }

    /** Moves the cursor, or the end of the selection while selecting. */
    private fun go(code: Int, meta: Int = 0) {
        fix = null; glided = emptyList(); autoSpace = false
        // at the edge of the text an arrow would jump to another button of the app
        if (!selecting && selStart == selEnd && atEdge(code)) return
        press(code, if (selecting) meta or SHIFTED else meta)
    }

    /**
     * Moves the cursor that many characters to the right, or to the left if negative. Not with arrow keys: in an
     * Arabic app they run backwards through English text. False: this field or a selection needs the keys.
     */
    private fun step(steps: Int): Boolean {
        val ic = currentInputConnection ?: return true
        if (selecting || input() == InputType.TYPE_NULL) return false
        val at = selection(ic) ?: return false
        if (at.first != at.second) return false
        fix = null; glided = emptyList(); autoSpace = false
        val forward = (steps > 0) != rtl(ic)
        val n = kotlin.math.abs(steps)
        val text = (if (forward) ic.getTextAfterCursor(n * 16, 0) else ic.getTextBeforeCursor(n * 16, 0))?.toString() ?: return false
        // whole characters: never into the middle of an emoji or between a letter and its tashkeel
        val chars = BreakIterator.getCharacterInstance().apply { setText(text) }
        var to = if (forward) chars.first() else chars.last()
        for (k in 1..n) { val x = if (forward) chars.next() else chars.previous(); if (x == BreakIterator.DONE) break; to = x }
        val by = if (forward) to else to - text.length
        return by == 0 || ic.setSelection(at.first + by, at.first + by)
    }

    private fun atEdge(code: Int): Boolean {
        val ic = currentInputConnection ?: return true
        if (input() == InputType.TYPE_NULL) return false // a terminal: arrows are its business
        val first = ic.getTextBeforeCursor(1, 0)?.isEmpty() == true
        val last = ic.getTextAfterCursor(1, 0)?.isEmpty() == true
        if (first && last) return true
        val rtl by lazy { rtl(ic) }
        return when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> first
            KeyEvent.KEYCODE_DPAD_DOWN -> last
            KeyEvent.KEYCODE_DPAD_LEFT -> if (rtl) last else first
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (rtl) first else last
            else -> false
        }
    }

    /** The direction of the cursor's paragraph: that of its first letter. */
    private fun rtl(ic: InputConnection): Boolean {
        val line = ic.getTextBeforeCursor(2000, 0).toString().substringAfterLast('\n') + ic.getTextAfterCursor(200, 0).toString().substringBefore('\n')
        for (c in line) when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
        }
        return false
    }

    /** The word at the cursor, or the last one before it. */
    private fun selectWord() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        val at = selection(ic) ?: return
        val b = ic.getTextAfterCursor(64, 0)?.takeWhile(::isWordChar)?.length ?: 0
        val gap = if (b > 0) 0 else before.length - before.trimEnd { !isWordChar(it) }.length
        val a = before.dropLast(gap).takeLastWhile(::isWordChar).length
        if (a + b > 0) ic.setSelection(at.first - gap - a, at.first - gap + b)
    }

    private fun selection(ic: InputConnection): Pair<Int, Int>? {
        ic.getExtractedText(ExtractedTextRequest(), 0)?.let { if (it.selectionStart >= 0) return it.startOffset + minOf(it.selectionStart, it.selectionEnd) to it.startOffset + maxOf(it.selectionStart, it.selectionEnd) }
        return if (selStart >= 0) minOf(selStart, selEnd) to maxOf(selStart, selEnd) else null
    }

    override fun onSlide(steps: Int) {
        if (step(steps)) return
        repeat(kotlin.math.abs(steps)) { go(if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT) }
    }

    private class Marked(val text: String, val end: Int)
    private var marked: Marked? = null

    /** The words are selected, so every app shows what is about to go. */
    override fun onErase(words: Int): Int {
        val ic = currentInputConnection ?: return -1
        val m = marked ?: run {
            if (composing.isNotEmpty() || input() == InputType.TYPE_NULL) return -1
            val at = selection(ic) ?: return -1
            if (at.first != at.second) return -1
            Marked(ic.getTextBeforeCursor(2000, 0)?.toString() ?: return -1, at.first).also { marked = it }
        }
        val (keep, n) = Erase.keep(m.text, words)
        ic.setSelection(m.end - (m.text.length - keep), m.end)
        return n
    }

    override fun onErased(delete: Boolean) {
        val m = marked ?: return
        marked = null
        val ic = currentInputConnection ?: return
        if (delete) {
            fix = null; glided = emptyList(); autoSpace = false
            selecting(false)
            ic.commitText("", 1)
        } else ic.setSelection(m.end, m.end)
        lookSoon()
    }

    override fun onDeleteWord() {
        fix = null; glided = emptyList()
        if (selStart != selEnd || secret()) return delete()
        val b = before(100)
        val kept = b.trimEnd().let { t -> if (t.isNotEmpty() && isWordChar(t.last())) t.dropLastWhile(::isWordChar) else t.dropLast(1) }
        // a surrogate pair or an unreadable field: let the app delete what it sees as one character
        if (b.isEmpty() || b.trimEnd().lastOrNull()?.isSurrogate() == true) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        else edit { it.deleteSurroundingText(b.length - kept.length, 0) }
        lookSoon()
    }

    override fun onHoldLanguage() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()

    override fun onSwipeLanguage(forward: Boolean) = nextLanguage(if (forward) 1 else -1)

    private fun neighbour(by: Int) = prefs.langs.let { it[(it.indexOf(prefs.lang) + by + it.size) % it.size] }

    private fun nextLanguage(by: Int = 1) {
        prefs.lang = neighbour(by)
        langKey?.text = label(prefs.lang)
        glided = emptyList()
        loadWords()
        if (panel == Panel.VOICE) { if (state != State.IDLE) { settle(); listen() } } else open(panel)
        lookSoon()
    }

    private fun space() {
        if (panel == Panel.VOICE) {
            if (composing.isNotEmpty()) { settle(); write(" "); listen() } else write(" ")
            return
        }
        selecting(false)
        finishWord(" ")
        val now = SystemClock.uptimeMillis()
        val b = if (now - lastSpace < 700 && prose() && prefs.on("period")) before(2) else ""
        if (b.length == 2 && b[1] == ' ' && b[0].isLetterOrDigit()) {
            edit { it.deleteSurroundingText(1, 0); it.commitText(". ", 1) }
            lastSpace = 0
        } else if (!(autoSpace && before(1) == " ")) {
            write(" ")
            lastSpace = now
        }
        // now, not when the app answers: the next letter may come sooner
        if (prefs.on("capitals") && prefs.lang != "ar" && prose() && before(2).let { it.length == 2 && it[0] in ".!?" }) keys?.shift = Shift.ON
        autoSpace = false
        glided = emptyList()
        if (panel == Panel.SYMBOLS || panel == Panel.SYMBOLS2) open(Panel.LETTERS)
        lookSoon()
    }

    /** While spoken words are still forming, erases them; else what is before the cursor. */
    private fun delete() {
        if (composing.isNotEmpty()) {
            currentInputConnection?.setComposingText("", 1)
            composing = ""
            if (state == State.LISTENING) restart() else forget()
            return
        }
        val f = fix
        val g = glided.firstOrNull()
        fix = null; glided = emptyList(); autoSpace = false
        selecting(false)
        if (selStart == selEnd) {
            if (f != null && before().endsWith(f.written)) {
                replaceWord(f.written, f.typed + f.written.last())
                if (mayLearn()) learned?.add(f.typed, "", false, 2) // meant it: don't correct it again
                return lookSoon()
            }
            if (g != null && before().endsWith(g)) { replaceWord(g, ""); return lookSoon() }
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        lookSoon()
    }

    private fun enter() {
        settle()
        val a = action()
        finishWord("\n")
        fix = null; glided = emptyList(); autoSpace = false
        if (a == EditorInfo.IME_ACTION_NONE || a == EditorInfo.IME_ACTION_UNSPECIFIED) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        else currentInputConnection?.performEditorAction(a)
        lookSoon()
    }

    /** From voice to the letters; or, when another keyboard's mic key brought us here, back to that keyboard. */
    private fun back() {
        settle()
        if (!alone) { open(Panel.LETTERS); return lookSoon() }
        @Suppress("DEPRECATION")
        val done = if (Build.VERSION.SDK_INT >= 28) switchToPreviousInputMethod()
        else window.window?.attributes?.token?.let { getSystemService(InputMethodManager::class.java).switchToLastInputMethod(it) } == true
        if (!done) { alone = false; open(Panel.LETTERS); lookSoon() }
    }

    // ---- copied texts

    private fun copied() {
        if (!prefs.on("clips")) return
        val c = runCatching { clipboard.primaryClip }.getOrNull() ?: return
        val d = c.description
        if (d.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return // password managers mark theirs
        if (!d.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) && !d.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)) return
        val text = (if (c.itemCount > 0) c.getItemAt(0).text?.toString() else null) ?: return
        // copied out of a password field we are typing in
        if (text.isBlank() || isInputViewShown && secret()) return
        clips.add(text, System.currentTimeMillis())
        copied = text to SystemClock.elapsedRealtime()
        if (panel == Panel.CLIPS && isInputViewShown) open(panel) else lookSoon()
    }

    // ---- view

    private fun label(lang: String) = if (lang == "ar") "ع" else lang.uppercase()
    private fun abc() = if (prefs.lang == "ar") "أبج" else "ABC"

    private fun show() {
        status?.setText(
            when (state) {
                State.LISTENING -> R.string.speak
                State.FINISHING -> R.string.finishing
                State.IDLE -> R.string.tap_to_speak
            },
        )
        mic?.let {
            it.on = state == State.LISTENING
            it.contentDescription = getString(if (it.on) R.string.stop else R.string.tap_to_speak)
        }
    }

    private fun wide() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    /** A sideways phone has no height to spare. */
    private fun numberRow() = prefs.on("numberRow") && !wide()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Everything that needs a new view when it changes. */
    private fun looks() = listOf(prefs.theme, prefs.height, prefs.hand, prefs.on("numberRow"), resources.configuration.uiMode, resources.configuration.orientation, resources.configuration.locales).joinToString()

    override fun onCreateInputView(): View {
        val skin = Skin(this, prefs.theme).also { skin = it }
        val p = Parts(this, skin, ::tick).also { parts = it }
        builtFor = looks()
        val column = p.column()
        val strip = Strip(
            p,
            { requestHideSelf(0) },
            listOf(
                Triple(R.drawable.ic_emoji, R.string.emoji) { toggle(Panel.EMOJI) },
                Triple(R.drawable.ic_123, R.string.numpad) { toggle(Panel.NUMPAD) },
                Triple(R.drawable.ic_control, R.string.control) { toggle(Panel.CONTROL) },
                Triple(R.drawable.ic_clipboard, R.string.clipboard) { toggle(Panel.CLIPS) },
                Triple(R.drawable.ic_mic, R.string.voice) { if (panel == Panel.VOICE) back() else openVoice() },
                Triple(R.drawable.ic_menu, R.string.tools) { toggle(Panel.MENU) },
            ),
            ::picked, ::heldSuggestion,
        ).also { strip = it }
        column.addView(strip, LinearLayout.LayoutParams(-1, dp(38)))
        strip.setBackgroundColor(skin.strip)
        val height = dp((if (wide()) 42 else 49) * (if (numberRow()) 5 else 4)) * prefs.height / 100
        val body = FrameLayout(this).also { body = it }
        column.addView(body, LinearLayout.LayoutParams(-1, height))

        val main = p.row().apply { setBackgroundColor(skin.board); layoutDirection = View.LAYOUT_DIRECTION_LTR } // keys stay where thumbs expect them
        if (prefs.hand == 0) main.addView(column, LinearLayout.LayoutParams(-1, -2))
        else {
            fun hand(h: Int) { prefs.hand = h; rebuild() }
            val side = p.column().apply {
                gravity = Gravity.CENTER
                if (prefs.hand > 0) addView(p.icon(R.drawable.ic_left, R.string.left_hand) { hand(-1) }, LinearLayout.LayoutParams(-1, dp(56)))
                else addView(p.icon(R.drawable.ic_right, R.string.right_hand) { hand(1) }, LinearLayout.LayoutParams(-1, dp(56)))
                addView(p.icon(R.drawable.ic_expand, R.string.full_width) { hand(0) }, LinearLayout.LayoutParams(-1, dp(56)))
            }
            if (prefs.hand > 0) main.addView(side, LinearLayout.LayoutParams(0, -1, 0.2f))
            main.addView(column, LinearLayout.LayoutParams(0, -2, 0.8f))
            if (prefs.hand < 0) main.addView(side, LinearLayout.LayoutParams(0, -1, 0.2f))
        }
        val pop = PopView(this).also { pop = it }
        keys = KeyboardView(this, skin, pop, this)
        val root = FrameLayout(this).also { root = it }
        root.addView(main, FrameLayout.LayoutParams(-1, -2))
        root.addView(pop, FrameLayout.LayoutParams(-1, -1))

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, i ->
            main.setPadding(0, 0, 0, i.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.mandatorySystemGestures()).bottom)
            i
        }
        window.window?.let { WindowCompat.getInsetsController(it, root).isAppearanceLightNavigationBars = !skin.dark }
        open(panel)
        return root
    }

    private fun rebuild() {
        setInputView(onCreateInputView())
        root?.requestApplyInsets()
        lookSoon()
    }

    private fun toggle(p: Panel) = open(if (panel == p) Panel.LETTERS else p)

    private fun openVoice() {
        alone = false
        open(Panel.VOICE)
        listen()
    }

    private fun open(next: Panel) {
        if (panel == Panel.VOICE && next != Panel.VOICE) settle()
        panel = next
        val body = body ?: return
        val p = parts ?: return
        val k = keys ?: return
        status = null; mic = null; langKey = null; enterKey = null
        val o = Layouts.Options(prefs.lang, numberRow(), prefs.on("eastern") && !secret(), prefs.langs.size > 1, field(), prefs.arabic)
        val layout = when (next) {
            Panel.LETTERS -> Layouts.letters(o)
            Panel.SYMBOLS -> Layouts.symbols(o, false)
            Panel.SYMBOLS2 -> Layouts.symbols(o, true)
            Panel.NUMPAD -> Layouts.numpad()
            Panel.CONTROL -> Layouts.control()
            else -> null
        }
        val back = { open(Panel.LETTERS); lookSoon() }
        val view = if (layout != null) k.apply {
            this.layout = layout
            glide = prefs.on("glide") && !secret()
            this.next = if (prefs.langs.size > 1 && !prefs.on("cursor")) neighbour(1).replaceFirstChar(Char::uppercaseChar) else ""
            preview = prefs.on("preview") && !secret()
        } else when (next) {
            Panel.CLIPS -> Panels.clips(p, clips, prefs.on("clips"), abc(), ::write, back)
            Panel.EMOJI -> Panels.emoji(p, prefs, emoji, abc(), ::write, deleteKey(p), back)
            Panel.MENU -> Panels.menu(p, listOf(
                Triple(R.drawable.ic_mic, getString(R.string.voice)) { openVoice() },
                Triple(R.drawable.ic_resize, getString(R.string.size)) { open(Panel.SIZE) },
                Triple(R.drawable.ic_globe, Layouts.NAMES[neighbour(1)].orEmpty()) { nextLanguage(); open(Panel.LETTERS) },
                Triple(R.drawable.ic_keyboard, getString(R.string.other_keyboard)) { onHoldLanguage() },
                Triple(R.drawable.ic_settings, getString(R.string.keyboard_settings)) { openApp() },
            ))
            Panel.SIZE -> Panels.size(p, prefs, abc(), ::rebuild, back)
            else -> voice(p)
        }
        if (next != Panel.CONTROL) selecting(false)
        if (body.getChildAt(0) !== view) { body.removeAllViews(); body.addView(view, FrameLayout.LayoutParams(-1, -1)) }
        enterIcons()
        lookSoon()
    }

    private val emoji by lazy { assets.open("kb/emoji.txt").bufferedReader().readLines().filter { it.isNotEmpty() }.map { it.split(' ') } }

    private fun enterIcons() {
        val image = when (action()) {
            EditorInfo.IME_ACTION_SEARCH -> R.drawable.ic_search
            EditorInfo.IME_ACTION_SEND -> R.drawable.ic_send
            else -> R.drawable.ic_enter
        }
        keys?.enterIcon = image
        enterKey?.setImageResource(image)
    }

    private fun voice(p: Parts): View {
        val skin = p.skin
        val column = p.column()
        status = TextView(this).apply {
            setTextColor(skin.soft)
            textSize = 15f
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        column.addView(status, LinearLayout.LayoutParams(-1, dp(30)))
        mic = MicButton(this, skin).apply { setOnClickListener { tick(it); micTapped() } }
        column.addView(FrameLayout(this).apply { addView(mic, FrameLayout.LayoutParams(dp(124), -1, Gravity.CENTER)) }, LinearLayout.LayoutParams(-1, 0, 1f))
        val row = p.row()
        row.addView(p.icon(R.drawable.ic_keyboard, R.string.back_to_keyboard, skin.key) { back() }, p.even(3, 1.3f))
        langKey = p.button(label(prefs.lang)) { nextLanguage() }.apply { textSize = 17f; contentDescription = getString(R.string.language) }
        row.addView(langKey, p.even(3, 1.1f))
        row.addView(p.button("") { space() }.apply { contentDescription = getString(R.string.space) }, p.even(3, 3.2f))
        row.addView(deleteKey(p), p.even(3, 1.3f))
        enterKey = p.icon(R.drawable.ic_enter, R.string.enter, skin.key) { enter() }
        row.addView(enterKey, p.even(3, 1.3f))
        column.addView(row, LinearLayout.LayoutParams(-1, dp(52)))
        show()
        return column
    }

    private fun deleteKey(p: Parts) = p.icon(R.drawable.ic_backspace, R.string.delete, p.skin.key) {}.also(::repeating)

    private fun tick(v: View) {
        if (prefs.on("vibrate")) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (prefs.on("sound")) getSystemService(AudioManager::class.java).playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.4f)
    }

    /** Hold to go on deleting. The click itself is handled too, for screen readers. */
    @SuppressLint("ClickableViewAccessibility")
    private fun repeating(v: View) {
        val again = object : Runnable {
            override fun run() { delete(); main.postDelayed(this, 60) }
        }
        v.setOnClickListener { tick(it); delete() }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.isPressed = true; tick(v); delete(); main.postDelayed(again, 400) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; main.removeCallbacks(again) }
            }
            true
        }
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) = main.removeCallbacks(again)
        })
    }

    private companion object { const val SHIFTED = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON }

    /** The microphone, with a halo that follows the voice. */
    private class MicButton(ctx: Context, private val skin: Skin) : View(ctx) {
        var on = false
            set(v) { field = v; if (!v) level = 0f; invalidate() }
        var level = 0f
            set(v) { field = v; invalidate() }
        private var halo = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val micIcon = ctx.getDrawable(R.drawable.ic_mic)!!.mutate().apply { setTint(skin.onPen) }
        private val stopIcon = ctx.getDrawable(R.drawable.ic_stop)!!.mutate().apply { setTint(skin.onPen) }

        init { isClickable = true; isFocusable = true }

        override fun onDraw(c: Canvas) {
            val (x, y) = width / 2f to height / 2f
            val size = minOf(width, height)
            val r = size * 0.32f
            halo += (level - halo) * 0.35f
            if (on) {
                paint.color = skin.marker
                c.drawCircle(x, y, r + (size / 2f - r) * (0.15f + 0.85f * halo), paint)
            }
            paint.color = if (on) skin.record else skin.pen
            c.drawCircle(x, y, r, paint)
            val s = (r * 0.52f).toInt()
            val icon = if (on) stopIcon else micIcon
            icon.setBounds(x.toInt() - s, y.toInt() - s, x.toInt() + s, y.toInt() + s)
            icon.draw(c)
            if (on && kotlin.math.abs(level - halo) > 0.01f) postInvalidateOnAnimation()
        }

        override fun getAccessibilityClassName(): CharSequence = "android.widget.Button"
    }
}
