package com.sanabelapps.ektebli

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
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
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.sanabelapps.ektebli.kb.Erase
import com.sanabelapps.ektebli.kb.Act
import com.sanabelapps.ektebli.kb.Clips
import com.sanabelapps.ektebli.kb.EmojiNames
import com.sanabelapps.ektebli.kb.Glide
import com.sanabelapps.ektebli.kb.Key
import com.sanabelapps.ektebli.kb.KeyboardView
import com.sanabelapps.ektebli.kb.Layouts
import com.sanabelapps.ektebli.kb.Panels
import com.sanabelapps.ektebli.kb.Parts
import com.sanabelapps.ektebli.kb.PopView
import com.sanabelapps.ektebli.kb.Shift
import com.sanabelapps.ektebli.kb.Skin
import com.sanabelapps.ektebli.kb.Strip
import com.sanabelapps.ektebli.kb.isWordChar
import java.io.File

/**
 * The keyboard: letters, symbols, numbers, a control panel, copied texts, emoji and voice, in any app.
 *
 * Typed text is committed letter by letter, and the word at the cursor is read back from the app when
 * it is needed: nothing can go out of step. Only voice uses "composing" text, for words that may still change.
 * The class keeps its first name: renaming it would turn the keyboard off on every phone that has it.
 */
class VoiceKeyboard : InputMethodService(), KeyboardView.Listener, Desk {
    private enum class Panel { LETTERS, SYMBOLS, SYMBOLS2, NUMPAD, CONTROL, CLIPS, EMOJI, MENU, SIZE, VOICE }

    private val main = Handler(Looper.getMainLooper())
    override lateinit var prefs: Prefs
        private set
    private lateinit var clips: Clips
    private lateinit var typing: Typing
    private val speaking by lazy { Speaking(this, this, screen) }

    private var panel = Panel.LETTERS
    private var alone = false // opened as the voice keyboard: "back" leaves to the one before
    private var selecting = false
    private var selStart = 0
    private var selEnd = 0

    private var lastSpace = 0L
    private var handShift = false // the person pressed shift
    private var shiftAt = 0L
    private var copied: Pair<String, Long>? = null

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
        clips.expire(prefs.clipLife, System.currentTimeMillis())
        typing = Typing(this, filesDir) { assets.open("kb/$it").bufferedReader() }
        clipboard.addPrimaryClipChangedListener(onCopy)
    }

    override fun onDestroy() {
        speaking.forget()
        clipboard.removePrimaryClipChangedListener(onCopy)
        main.removeCallbacksAndMessages(null)
        typing.close()
        super.onDestroy()
    }

    // ---- the field

    override val connection: InputConnection? get() = currentInputConnection
    override val field get() = Field(currentInputEditorInfo)
    override val selected get() = selStart != selEnd

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        marked = null
        super.onStartInputView(info, restarting)
        prefs.reload()
        if (looks() != builtFor) setInputView(onCreateInputView())
        selStart = info.initialSelStart
        selEnd = info.initialSelEnd
        typing.load()
        clips.expire(prefs.clipLife, System.currentTimeMillis())
        if (restarting && panel == Panel.VOICE) {
            show()
            if (speaking.state == Speaking.State.LISTENING && speaking.cleared()) speaking.restart()
            return
        }
        if (!restarting) {
            typing.reset(); selecting = false; handShift = false
            keys?.shift = Shift.OFF
            alone = false
            if (voiceMode() && !field.secret) { openVoice(); alone = true; return }
            open(if (field.numeric) Panel.NUMPAD else Panel.LETTERS)
        } else {
            enterIcons()
        }
        look()
    }

    override fun onCurrentInputMethodSubtypeChanged(subtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(subtype)
        if (isInputViewShown && subtype?.mode == "voice" && !field.secret) { openVoice(); alone = true }
    }

    override fun onFinishInputView(finishing: Boolean) {
        speaking.settle()
        main.removeCallbacks(look)
        typing.save()
        strip?.fill(emptyList())
        super.onFinishInputView(finishing)
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, compStart: Int, compEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, compStart, compEnd)
        selStart = start
        selEnd = end
        speaking.moved(start, end, compStart, compEnd)
        if (marked == null) lookSoon()
    }

    override fun onEvaluateFullscreenMode() = false

    /** Also with a physical keyboard attached, when it was opened to speak. */
    override fun onEvaluateInputViewShown() = super.onEvaluateInputViewShown() || voiceMode()

    /** Another keyboard's mic key, or the person, chose the voice half of Ektebli. */
    private fun voiceMode() = getSystemService(InputMethodManager::class.java).currentInputMethodSubtype?.mode == "voice"

    // ---- voice

    private val screen = object : Speaking.Screen {
        override fun show(state: Speaking.State) = this@VoiceKeyboard.show()
        override fun level(level: Float) { mic?.level = level }
        override fun failed() { status?.setText(R.string.mic_error) }
    }

    private fun listen() {
        if (micAllowed()) return speaking.listen()
        speaking.forget()
        show()
        status?.setText(R.string.mic_needed)
    }

    private fun micTapped() = when (speaking.state) {
        Speaking.State.LISTENING -> speaking.stop()
        Speaking.State.FINISHING -> {}
        Speaking.State.IDLE -> if (micAllowed()) listen() else openApp()
    }

    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun openApp() = startActivity(Intent(this, MainActivity::class.java).putExtra("setup", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    // ---- words

    override fun offer(items: List<Strip.Item>) { strip?.show(items) }

    override fun lookSoon() {
        main.removeCallbacks(look)
        main.postDelayed(look, 25)
    }

    /** After every change: capitals and suggestions for where the cursor is now. */
    private fun look() {
        if (!isInputViewShown || panel == Panel.VOICE) return
        val f = field
        val k = keys
        if (k != null && !handShift && k.shift != Shift.LOCK) {
            val caps = finding == null && prefs.on("capitals") && prefs.lang != "ar" && f.text && f.keys == Layouts.Field.TEXT && !f.secret &&
                (currentInputConnection?.getCursorCapsMode(f.type) ?: 0) != 0
            k.shift = if (caps) Shift.ON else Shift.OFF
        }
        if (panel != Panel.LETTERS || finding != null) { typing.lookAway(); offer(emptyList()); return } // the tools stay at hand
        val fresh = copied?.takeIf { SystemClock.elapsedRealtime() - it.second < 60_000 && !f.secret }
        typing.look(listOfNotNull(fresh?.let { Strip.Item(it.first, Strip.Kind.CLIP) }))
    }

    private fun picked(i: Strip.Item) {
        if (i.kind == Strip.Kind.CLIP) { copied = null; typing.reset(); write(i.text); lookSoon() } else typing.picked(i)
        if (i.kind != Strip.Kind.UNHIDE) typedLetter()
    }

    private fun heldSuggestion(i: Strip.Item) {
        if (i.kind == Strip.Kind.CLIP) { copied = null; clips.remove(i.text); lookSoon() } else typing.hide(i)
    }

    private fun write(s: String) { currentInputConnection?.commitText(s, 1) }

    private fun typedLetter() {
        handShift = false
        if (keys?.shift == Shift.ON) keys?.shift = Shift.OFF
    }

    override fun onText(text: String) {
        if (find { it + text }) return
        selecting(false)
        lastSpace = 0
        typing.type(text)
        if (text[0].isLetter()) typedLetter()
        lookSoon()
    }

    override fun onGlide(xs: FloatArray, ys: FloatArray, map: Glide.Map) {
        val found = typing.decode(xs, ys, map, keys?.shift ?: Shift.OFF).ifEmpty { return }
        if (find { "$it ${found[0]}".trim() }) return
        selecting(false)
        typing.glide(found)
        typedLetter()
        lookSoon()
    }

    // ---- finding an emoji by its name

    private var finding: String? = null
    private val names by lazy { assets.open("kb/emoji-names.txt").bufferedReader().useLines { EmojiNames(it) } }

    /** Changes what is searched for; false: no search is open. */
    private fun find(change: (String) -> String): Boolean {
        val next = change(finding ?: return false).trimStart()
        finding = next
        typedLetter()
        strip?.find(next, names.search(next).filter(Panels.glyphs::hasGlyph).map { Panels.toned(it, prefs.tone) }, ::emojiPicked) { toggle(Panel.EMOJI) }
        return true
    }

    private fun findEmoji() {
        open(Panel.LETTERS)
        finding = ""
        find { it }
        look()
    }

    private fun emojiPicked(e: String) {
        if (!field.forgetful) prefs.emoji = listOf(e) + prefs.emoji.filter { it != e }
        typing.reset()
        write(e)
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
        typing.reset()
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
        if (selecting || field.type == InputType.TYPE_NULL) return false
        val at = selection(ic) ?: return false
        if (at.first != at.second) return false
        typing.reset()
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
        if (field.type == InputType.TYPE_NULL) return false // a terminal: arrows are its business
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
        if (finding != null || step(steps)) return
        repeat(kotlin.math.abs(steps)) { go(if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT) }
    }

    private class Marked(val text: String, val end: Int)
    private var marked: Marked? = null

    /** The words are selected, so every app shows what is about to go. */
    override fun onErase(words: Int): Int {
        val ic = currentInputConnection ?: return -1
        val m = marked ?: run {
            if (finding != null || speaking.forming || field.type == InputType.TYPE_NULL) return -1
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
            typing.reset()
            selecting(false)
            ic.commitText("", 1)
        } else ic.setSelection(m.end, m.end)
        lookSoon()
    }

    override fun onDeleteWord() {
        if (find { it.trimEnd().substringBeforeLast(' ', "") }) return
        typing.reset()
        if (selected || field.secret) return delete()
        val b = typing.before(100)
        val kept = b.trimEnd().let { t -> if (t.isNotEmpty() && isWordChar(t.last())) t.dropLastWhile(::isWordChar) else t.dropLast(1) }
        // a surrogate pair or an unreadable field: let the app delete what it sees as one character
        if (b.isEmpty() || b.trimEnd().lastOrNull()?.isSurrogate() == true) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        else currentInputConnection?.deleteSurroundingText(b.length - kept.length, 0)
        lookSoon()
    }

    override fun onHoldLanguage() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()

    override fun onSwipeLanguage(forward: Boolean) = nextLanguage(if (forward) 1 else -1)

    private fun neighbour(by: Int) = prefs.langs.let { it[(it.indexOf(prefs.lang) + by + it.size) % it.size] }

    private fun nextLanguage(by: Int = 1) {
        prefs.lang = neighbour(by)
        langKey?.text = label(prefs.lang)
        typing.reset()
        typing.load()
        val query = finding
        if (panel != Panel.VOICE) open(panel) else if (speaking.state != Speaking.State.IDLE) { speaking.settle(); listen() }
        if (query != null) { finding = query; find { it } }
        lookSoon()
    }

    private fun space() {
        if (panel == Panel.VOICE) {
            if (speaking.forming) { speaking.settle(); write(" "); listen() } else write(" ")
            return
        }
        if (find { "$it " }) return
        selecting(false)
        typing.finishWord(" ")
        val now = SystemClock.uptimeMillis()
        val b = if (now - lastSpace < 700 && field.prose && prefs.on("period")) typing.before(2) else ""
        if (b.length == 2 && b[1] == ' ' && b[0].isLetterOrDigit()) {
            typing.reset()
            currentInputConnection?.batch { it.deleteSurroundingText(1, 0); it.commitText(". ", 1) }
            lastSpace = 0
        } else if (typing.space()) lastSpace = now
        // now, not when the app answers: the next letter may come sooner
        if (prefs.on("capitals") && prefs.lang != "ar" && field.prose && typing.before(2).let { it.length == 2 && it[0] in ".!?" }) keys?.shift = Shift.ON
        if (panel == Panel.SYMBOLS || panel == Panel.SYMBOLS2) open(Panel.LETTERS)
        lookSoon()
    }

    /** While spoken words are still forming, erases them; else what is before the cursor. */
    private fun delete() {
        if (finding?.isEmpty() == true) return toggle(Panel.EMOJI)
        if (find { it.dropLast(1) } || speaking.erase()) return
        selecting(false)
        if (!typing.undo()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        lookSoon()
    }

    private fun enter() {
        if (finding != null) return toggle(Panel.EMOJI)
        speaking.settle()
        val a = field.action
        typing.finishWord("\n")
        typing.reset()
        if (a == EditorInfo.IME_ACTION_NONE || a == EditorInfo.IME_ACTION_UNSPECIFIED) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        else currentInputConnection?.performEditorAction(a)
        lookSoon()
    }

    /** From voice to the letters; or, when another keyboard's mic key brought us here, back to that keyboard. */
    private fun back() {
        speaking.settle()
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
        // copied out of a password field or a private tab we are typing in
        if (text.isBlank() || isInputViewShown && field.forgetful) return
        clips.expire(prefs.clipLife, System.currentTimeMillis())
        clips.add(text, System.currentTimeMillis())
        copied = text to SystemClock.elapsedRealtime()
        if (panel == Panel.CLIPS && isInputViewShown) open(panel) else lookSoon()
    }

    // ---- view

    private fun label(lang: String) = if (lang == "ar") "ع" else lang.uppercase()
    private fun abc() = if (prefs.lang == "ar") "أبج" else "ABC"

    private fun show() {
        status?.setText(
            when (speaking.state) {
                Speaking.State.LISTENING -> R.string.speak
                Speaking.State.FINISHING -> R.string.finishing
                Speaking.State.IDLE -> R.string.tap_to_speak
            },
        )
        mic?.let {
            it.on = speaking.state == Speaking.State.LISTENING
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

    // ---- password managers

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        super.onStartInput(info, restarting)
        if (!restarting) strip?.fill(emptyList())
    }

    override fun onCreateInlineSuggestionsRequest(extras: Bundle): InlineSuggestionsRequest? =
        if (Build.VERSION.SDK_INT >= 30) Autofill.request(this, skin ?: Skin(this, prefs.theme)) else null

    @RequiresApi(30)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        Autofill.inflate(this, response) { strip?.fill(it) }
        return true
    }

    private fun openVoice() {
        alone = false
        open(Panel.VOICE)
        listen()
    }

    private fun open(next: Panel) {
        if (panel == Panel.VOICE && next != Panel.VOICE) speaking.settle()
        panel = next
        if (finding != null) { finding = null; strip?.find(null) }
        val body = body ?: return
        val p = parts ?: return
        val k = keys ?: return
        status = null; mic = null; langKey = null; enterKey = null
        val o = Layouts.Options(prefs.lang, numberRow(), prefs.on("eastern") && !field.secret, prefs.langs.size > 1, field.keys, prefs.arabic)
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
            glide = prefs.on("glide") && !field.secret
            val several = prefs.langs.size > 1
            this.next = if (several) neighbour(1).replaceFirstChar(Char::uppercaseChar) else ""
            nextName = if (several) Layouts.NAMES[neighbour(1)].orEmpty() else ""
            swipeLanguage = several && !prefs.on("cursor")
            preview = prefs.on("preview") && !field.secret
        } else when (next) {
            Panel.CLIPS -> { clips.expire(prefs.clipLife, System.currentTimeMillis()); Panels.clips(p, clips, prefs.on("clips"), abc(), ::write, back) }
            Panel.EMOJI -> Panels.emoji(p, prefs, emoji, abc(), ::emojiPicked, ::write, deleteKey(p), ::findEmoji, back)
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
        val image = when (field.action) {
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
}
