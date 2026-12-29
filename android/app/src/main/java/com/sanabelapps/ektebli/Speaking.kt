package com.sanabelapps.ektebli

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.InputConnection
import com.sanabelapps.ektebli.asr.Dictation
import com.sanabelapps.ektebli.kb.Erase
import com.sanabelapps.ektebli.kb.Heard
import com.sanabelapps.ektebli.kb.Skin
import com.sanabelapps.ektebli.kb.Spoken

/** One dictation after another into the field, with spoken commands. Words that may still change are "composing" text. */
class Speaking(private val ctx: Context, private val desk: Desk, private val screen: Screen) {
    enum class State { IDLE, LISTENING, FINISHING }

    interface Screen {
        fun show(state: State)
        fun level(level: Float)
        fun failed()
        /** Android gives another app the sound. */
        fun muted(muted: Boolean) {}
    }

    private val main = Handler(Looper.getMainLooper())
    private val pause = Runnable { stop() }

    var state = State.IDLE
        private set
    private var ear: Ear? = null
    private var spoken = Spoken(false)
    private var heard = Heard(emptyList(), false)
    private var composing = ""
    private val said = StringBuilder() // what this dictation wrote before the cursor
    private var typed = false // the engine's next text brings its own space
    private var newLine = false // just started one: no space, and a capital
    private var lead: String? = null // the space between the text already there and ours
    private var sawText = false // the app answers when asked for its text

    /** Words are on the screen that may still change. */
    val forming get() = composing.isNotEmpty()

    private inner class Ear : Dictation.Listener {
        lateinit var dictation: Dictation

        override fun onLevel(level: Float) { if (ear === this && state == State.LISTENING) screen.level(level) }

        override fun onText(commit: String, partial: String) {
            if (ear !== this) return
            if (cleared()) return if (state == State.LISTENING) restart() else forget()
            if (state == State.LISTENING) resetPause()
            if (heard.idle) write(commit, partial) else write(heard.fix(commit), heard.fix(partial))
        }

        override fun onMuted(muted: Boolean) { if (ear === this && state == State.LISTENING) screen.muted(muted) }

        override fun onEnd(whole: String?, error: String?) {
            if (ear !== this) return
            settle()
            if (error != null) screen.failed()
        }
    }

    fun listen() {
        forget()
        obeyCommands()
        heard = Heard(desk.prefs.names, desk.prefs.on("fillers"), desk::common)
        val e = Ear()
        ear = e
        state = State.LISTENING
        e.dictation = Dictation(ctx, desk.prefs.lang, e).start()
        resetPause()
        screen.show(state)
    }

    internal fun obeyCommands() { spoken = Spoken(desk.prefs.on("commands")) }

    /** Lets the last words come, then rests. */
    fun stop() {
        if (state != State.LISTENING) return
        state = State.FINISHING
        main.removeCallbacks(pause)
        ear?.dictation?.stop()
        screen.show(state)
    }

    /** Ends now; words on screen stay as they are, and commands among them are done. */
    fun settle() {
        val ic = desk.connection
        if (composing.isNotEmpty() && ic != null) {
            // a command only half said is ordinary words; they are part of what is composing
            val pieces = Spoken(desk.prefs.on("commands")).hear(composing.removeSuffix("..."), end = true)
            if (pieces.all { it is Spoken.Text }) ic.commitText(composing.removeSuffix("..."), 1)
            else { typed = true; pieces.forEach { obey(ic, it) } }
        }
        forget()
        screen.show(state)
    }

    fun restart() {
        desk.connection?.finishComposingText()
        listen()
    }

    fun forget() {
        ear?.dictation?.cancel()
        ear = null
        state = State.IDLE
        composing = ""
        said.setLength(0)
        typed = false
        newLine = false
        lead = null
        sawText = false
        main.removeCallbacks(pause)
    }

    /** While spoken words are still forming, erases them. */
    fun erase(): Boolean {
        if (composing.isEmpty()) return false
        desk.connection?.setComposingText("", 1)
        composing = ""
        if (state == State.LISTENING) restart() else forget()
        return true
    }

    /** The person tapped elsewhere in the text: what was said stays where it is, go on from the new place. */
    fun moved(start: Int, end: Int, compStart: Int, compEnd: Int) {
        if (state == State.LISTENING && composing.isNotEmpty() && compStart >= 0 && (start < compStart || end > compEnd)) restart()
    }

    /** The app emptied the field under us (the message was sent). */
    fun cleared(): Boolean {
        val ic = desk.connection ?: return false
        val before = ic.getTextBeforeCursor(1, 0) ?: return false
        val after = ic.getTextAfterCursor(1, 0) ?: return false
        if (before.isNotEmpty() || after.isNotEmpty()) { sawText = true; return false }
        return sawText && (composing.isNotEmpty() || typed)
    }

    /** Nothing said for a while: rest the microphone (and the battery). */
    private fun resetPause() {
        main.removeCallbacks(pause)
        main.postDelayed(pause, 25_000)
    }

    /** [commit] is final, [partial] may still change. */
    internal fun write(commit: String, partial: String) {
        val ic = desk.connection ?: return
        ic.batch {
            if (commit.isNotEmpty()) for (p in spoken.hear(commit)) obey(ic, p)
            val next = joined(ic, spoken.held + partial)
            if (next.isNotEmpty() || composing.isNotEmpty()) ic.setComposingText(next, 1)
            composing = next
        }
    }

    /** [text] with the space or capital that its place asks for. */
    private fun joined(ic: InputConnection, text: String): String {
        val t = if (typed && !newLine) text else text.trimStart()
        if (t.isBlank()) return ""
        if (newLine) return if (desk.prefs.on("capitals")) t.replaceFirstChar(Char::uppercaseChar) else t
        if (typed) return t
        val space = lead ?: ic.getTextBeforeCursor(1, 0).let { if (it.isNullOrEmpty() || it.last().isWhitespace() || it.last() in "([{«\"'") "" else " " }.also { lead = it }
        return space + t
    }

    private fun put(ic: InputConnection, text: String) {
        ic.commitText(text, 1) // in place of what was composing
        said.append(text)
        composing = ""
    }

    private fun cut(ic: InputConnection, count: Int) {
        ic.deleteSurroundingText(count, 0)
        said.setLength(maxOf(0, said.length - count))
        typed = false; newLine = false; lead = null
    }

    private fun obey(ic: InputConnection, piece: Spoken.Piece) {
        if (piece is Spoken.Text) {
            val text = joined(ic, if (desk.field.query) piece.text.trimEnd('.', '،', ',') else piece.text)
            if (text.isEmpty()) return
            put(ic, text)
            typed = true; newLine = false
            return
        }
        if (composing.isNotEmpty()) { ic.setComposingText("", 1); composing = "" }
        val before = ic.getTextBeforeCursor(200, 0)?.toString().orEmpty()
        when (piece) {
            is Spoken.Mark -> {
                val extra = before.length - before.trimEnd { it == ' ' || it in ".,،؛:!?؟" }.length
                if (extra > 0) cut(ic, extra)
                put(ic, piece.text)
                typed = true; newLine = false
            }
            is Spoken.Lines -> if (desk.field.manyLines) {
                val extra = before.length - before.trimEnd(' ').length
                if (extra > 0) cut(ic, extra)
                put(ic, "\n".repeat(piece.count))
                typed = true; newLine = true
            }
            Spoken.DeleteWord -> cut(ic, before.length - Erase.keep(before, 1).first)
            // only what was said just now, and only while it is still there
            Spoken.DeleteThat -> if (before.endsWith(said.takeLast(200))) cut(ic, said.length - Spoken.beforeLastSentence(said))
            is Spoken.Text -> {}
        }
    }
}

/** The microphone, with a halo that follows the voice. */
class MicButton(ctx: Context, private val skin: Skin) : View(ctx) {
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
