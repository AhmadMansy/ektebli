package com.sanabelapps.ektebli

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.sanabelapps.ektebli.asr.Dictation

/**
 * The voice keyboard: speak, and the words go into whatever field has the cursor, in any app.
 * Words that may still change are "composing" text (underlined by the app); final words are committed.
 */
class VoiceKeyboard : InputMethodService() {
    private enum class State { IDLE, LISTENING, FINISHING }

    private val main = Handler(Looper.getMainLooper())
    private val pause = Runnable { stopListening() }
    private lateinit var prefs: Prefs

    private var state = State.IDLE
    private var ear: Ear? = null
    private var composing = ""
    private var typed = false // this dictation has committed text
    private var lead: String? = null // the space between the text already there and ours
    private var sawText = false // the app answers when asked for its text

    private var status: TextView? = null
    private var mic: MicButton? = null
    private var langKey: TextView? = null
    private var enterKey: ImageView? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
    }

    override fun onDestroy() {
        ear?.dictation?.cancel()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---- the field

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        langKey?.text = label(prefs.lang)
        enterKey?.setImageResource(
            when (action()) {
                EditorInfo.IME_ACTION_SEARCH -> R.drawable.ic_search
                EditorInfo.IME_ACTION_SEND -> R.drawable.ic_send
                else -> R.drawable.ic_enter
            },
        )
        if (restarting && state == State.LISTENING) {
            if (cleared()) restart()
        } else if (!restarting && !secret()) {
            listen()
        } else {
            show()
        }
    }

    override fun onFinishInputView(finishing: Boolean) {
        settle()
        super.onFinishInputView(finishing)
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, compStart: Int, compEnd: Int) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, compStart, compEnd)
        // the user tapped elsewhere in the text: what was said stays where it is, go on from the new place
        if (state == State.LISTENING && composing.isNotEmpty() && compStart >= 0 && (start < compStart || end > compEnd)) restart()
    }

    override fun onEvaluateFullscreenMode() = false

    /** Also with a physical keyboard attached: whoever chose this keyboard wants to speak. */
    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    private fun action(): Int {
        val o = currentInputEditorInfo?.imeOptions ?: return EditorInfo.IME_ACTION_NONE
        return if (o and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE else o and EditorInfo.IME_MASK_ACTION
    }

    private fun variation(): Int = (currentInputEditorInfo?.inputType ?: 0) and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)

    /** Never listens by itself in a password field. */
    private fun secret() = variation() in setOf(
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
    )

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

    // ---- keys

    private fun micTapped() = when (state) {
        State.LISTENING -> stopListening()
        State.FINISHING -> {}
        State.IDLE ->
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
            else startActivity(Intent(this, MainActivity::class.java).putExtra("setup", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun nextLanguage() {
        val l = prefs.langs
        prefs.lang = l[(l.indexOf(prefs.lang) + 1) % l.size]
        langKey?.text = label(prefs.lang)
        if (state != State.IDLE) { settle(); listen() }
    }

    private fun space() {
        if (composing.isNotEmpty()) { settle(); currentInputConnection?.commitText(" ", 1); listen() } else currentInputConnection?.commitText(" ", 1)
    }

    /** While words are still forming, erases them; else what is before the cursor. */
    private fun delete() {
        if (composing.isNotEmpty()) {
            currentInputConnection?.setComposingText("", 1)
            composing = ""
            if (state == State.LISTENING) restart() else forget()
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }

    private fun enter() {
        settle()
        val a = action()
        if (a == EditorInfo.IME_ACTION_NONE || a == EditorInfo.IME_ACTION_UNSPECIFIED) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        else currentInputConnection?.performEditorAction(a)
    }

    private fun back() {
        settle()
        val imm = getSystemService(InputMethodManager::class.java)
        @Suppress("DEPRECATION")
        val done = if (Build.VERSION.SDK_INT >= 28) switchToPreviousInputMethod() || switchToNextInputMethod(false)
        else window.window?.attributes?.token?.let { imm.switchToLastInputMethod(it) } == true
        if (!done) imm.showInputMethodPicker()
    }

    // ---- view

    private fun label(lang: String) = if (lang == "ar") "ع" else lang.uppercase()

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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.board))
            layoutDirection = View.LAYOUT_DIRECTION_LTR // keys stay where thumbs expect them
        }
        status = TextView(this).apply {
            setTextColor(getColor(R.color.ink_soft))
            textSize = 15f
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(40)))
        mic = MicButton(this).apply { setOnClickListener { tick(it); micTapped() } }
        root.addView(FrameLayout(this).apply { addView(mic, FrameLayout.LayoutParams(dp(124), dp(124), Gravity.CENTER)) }, LinearLayout.LayoutParams(-1, dp(132)))

        val row = LinearLayout(this).apply { isBaselineAligned = false; setPadding(dp(4), dp(4), dp(4), dp(8)) }
        fun put(v: View, weight: Float) = row.addView(v, LinearLayout.LayoutParams(0, dp(48), weight).apply { setMargins(dp(3), 0, dp(3), 0) })
        put(icon(R.drawable.ic_keyboard, R.string.back_to_keyboard) { back() }, 1.3f)
        langKey = TextView(this).apply {
            text = label(prefs.lang)
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(getColor(R.color.ink))
            setBackgroundResource(R.drawable.key)
            contentDescription = getString(R.string.language)
            setOnClickListener { tick(it); nextLanguage() }
        }
        put(langKey!!, 1.1f)
        put(TextView(this).apply {
            setBackgroundResource(R.drawable.key)
            contentDescription = getString(R.string.space)
            setOnClickListener { tick(it); space() }
        }, 3.2f)
        put(icon(R.drawable.ic_backspace, R.string.delete) {}.also(::repeating), 1.3f)
        enterKey = icon(R.drawable.ic_enter, R.string.enter) { enter() }
        put(enterKey!!, 1.3f)
        root.addView(row)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, i ->
            v.setPadding(0, 0, 0, i.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.mandatorySystemGestures()).bottom)
            i
        }
        window.window?.let {
            val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            WindowCompat.getInsetsController(it, root).isAppearanceLightNavigationBars = !night
        }
        show()
        return root
    }

    private fun tick(v: View) = v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

    private fun icon(image: Int, description: Int, tap: () -> Unit) = ImageView(this).apply {
        setImageResource(image)
        scaleType = ImageView.ScaleType.CENTER
        setBackgroundResource(R.drawable.key)
        contentDescription = getString(description)
        setOnClickListener { tick(it); tap() }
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

    /** The microphone, with a halo that follows the voice. */
    private class MicButton(ctx: Context) : View(ctx) {
        var on = false
            set(v) { field = v; if (!v) level = 0f; invalidate() }
        var level = 0f
            set(v) { field = v; invalidate() }
        private var halo = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val micIcon = ctx.getDrawable(R.drawable.ic_mic)!!.mutate().apply { setTint(ctx.getColor(R.color.on_pen)) }
        private val stopIcon = ctx.getDrawable(R.drawable.ic_stop)!!.mutate().apply { setTint(ctx.getColor(R.color.on_pen)) }

        init { isClickable = true; isFocusable = true }

        override fun onDraw(c: Canvas) {
            val (x, y) = width / 2f to height / 2f
            val r = width * 0.32f
            halo += (level - halo) * 0.35f
            if (on) {
                paint.color = context.getColor(R.color.marker)
                c.drawCircle(x, y, r + (width / 2f - r) * (0.15f + 0.85f * halo), paint)
            }
            paint.color = context.getColor(if (on) R.color.record else R.color.pen)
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
