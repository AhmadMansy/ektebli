package com.sanabelapps.ektebli.kb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.sanabelapps.ektebli.R
import kotlin.math.abs
import kotlin.math.hypot

enum class Shift { OFF, ON, LOCK }

/** Any set of keys: letters, symbols, numbers, or the control panel. Draws them and turns fingers into keys. */
@SuppressLint("ViewConstructor")
class KeyboardView(ctx: Context, private val skin: Skin, private val pop: PopView, private val on: Listener) : View(ctx) {
    interface Listener {
        /** Finger down, for the click and the vibration. */
        fun onPress(key: Key)
        fun onText(text: String)
        /** A key with several letters: one of them is meant. */
        fun onLetters(letters: String, upper: Boolean)
        fun onAct(act: Act, repeat: Int)
        /** Slid along the space bar: move the cursor. */
        fun onSlide(steps: Int)
        /** Swiped over the space bar: another language. */
        fun onSwipeLanguage(forward: Boolean)
        /** Slid left from the delete key: mark that many words. Gives how many there were, or -1: can't mark here. */
        fun onErase(words: Int): Int
        /** The end of that slide: delete what is marked, or leave it. */
        fun onErased(delete: Boolean)
        fun onDeleteWord()
        /** Held the language key. */
        fun onHoldLanguage()
        /** A path over the letters, in key widths. */
        fun onGlide(xs: FloatArray, ys: FloatArray, map: Glide.Map)
    }

    private class Box(val key: Key, val hit: RectF, val face: RectF)

    private inner class Touch(var box: Box, val x: Float, val y: Float) {
        var lastX = x
        var done = false // already acted; the release means nothing
        var sliding = false
        var steering = false // the space bar moves the cursor
        val start = now
        /** The slide was no flick after all: the cursor goes where the finger is, then follows it. */
        val steer = Runnable { if (sliding && !done && !steering) { steering = true; steer(this) } }
        var holding = false // choosing in the pop-up
        var repeats = 0
        var words = 0 // marked by sliding from the delete key
        var blind = false // the field can't mark: words go at once
        var at = x
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        var gliding = false
        val hold = Runnable { held(this) }
        val again = object : Runnable {
            override fun run() { on.onAct(box.key.act!!, ++repeats); postDelayed(this, 50) }
        }
    }

    var layout = Layout(emptyList())
        set(v) { field = v; release(); arrange() }
    var shift = Shift.OFF
        set(v) { if (field != v) { field = v; invalidate(); helper.invalidateRoot() } }
    var selecting = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var enterIcon = R.drawable.ic_enter
        set(v) { field = v; invalidate() }
    var glide = false
    /** The language that holding the space bar brings, short and in full; empty: there is only one. */
    var next = ""
    var nextName = ""
    /** Any swipe over the space bar changes the language, not only a flick; the cursor moves after holding it. */
    var swipeLanguage = false
    private var now = 0L // when the finger did what we are handling
    var preview = true
    /** Size of the letters and of the gaps, 1 being the usual. */
    var letterSize = 1f
        set(v) { field = v; invalidate() }
    var gap = 1f
        set(v) { if (field != v) { field = v; arrange() } }
    /** Where the finger lands on each key; null: don't learn it. [tag] tells one arrangement of keys from another. */
    var thumb: Thumb? = null
    var tag = ""
    /** Ctrl and Alt wait for the next key. */
    var held = emptySet<Act>()
        set(v) { if (field != v) { field = v; invalidate() } }

    private val density = resources.displayMetrics.density
    private val scaled = density * resources.configuration.fontScale.coerceIn(0.9f, 1.15f)
    private val boxes = ArrayList<Box>()
    private val touches = HashMap<Int, Touch>()
    private var keyWidth = 1f
    private var map = Glide.Map(emptyMap())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = density * 0.7f }
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 7 * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = skin.pen; alpha = 150
    }
    private val icons = HashMap<Int, Drawable>()
    private val helper = Reader()

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        ViewCompat.setAccessibilityDelegate(this, helper)
    }

    // ---- geometry

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = arrange()

    private fun arrange() {
        boxes.clear()
        if (width == 0 || layout.rows.isEmpty()) return
        val side = 2 * density
        val w = width - 2 * side
        val h = height.toFloat() / layout.rows.size
        val gx = 1.5f * density * gap
        val gy = (1.5f + 2.5f * gap) * density
        layout.rows.forEachIndexed { r, row ->
            val unit = w / row.sumOf { it.weight.toDouble() }.toFloat()
            var x = side
            for (k in row) {
                val hit = RectF(x, r * h, x + k.weight * unit, (r + 1) * h)
                if (k.act != Act.GAP) boxes += Box(k, hit, RectF(hit.left + gx, hit.top + gy, hit.right - gx, hit.bottom - gy))
                x += k.weight * unit
            }
        }
        if (layout.letters) {
            keyWidth = w / layout.rows.maxOf { row -> row.sumOf { it.weight.toDouble() }.toFloat() }
            val centers = HashMap<Char, FloatArray>()
            for (b in boxes) if (b.key.act == null && b.key.label.length == 1) { // not لا
                val c = fold(b.key.label).firstOrNull() ?: continue
                // the plain letter wins its place over the hamza key that folds to it
                if (c.isLetter() && (c !in centers || b.key.label[0] == c)) centers[c] = floatArrayOf(b.hit.centerX() / keyWidth, b.hit.centerY() / keyWidth)
            }
            map = Glide.Map(centers)
        }
        helper.invalidateRoot()
        invalidate()
    }

    /** The key under the finger, or the nearest one in that row: gaps don't swallow taps. */
    private fun at(x: Float, y: Float): Box? {
        if (boxes.isEmpty()) return null
        val row = (y / (height.toFloat() / layout.rows.size)).toInt().coerceIn(0, layout.rows.size - 1)
        val mid = (row + 0.5f) * height / layout.rows.size
        return boxes.filter { mid in it.hit.top..it.hit.bottom }.minByOrNull {
            // between two letters, the edge lies where this person's finger tends to part them
            val by = if (layout.letters && it.key.act == null) (thumb?.shift(tag + it.key.label) ?: 0f) * it.hit.width() else 0f
            abs(x - by - it.hit.centerX()) - it.hit.width() / 2
        }
    }

    // ---- fingers

    @SuppressLint("ClickableViewAccessibility") // screen readers go through Reader
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        now = e.eventTime
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // fast typing: the next finger lands before the last one lifts
                for (t in touches.values.toList()) if (!t.done && !t.holding && !t.sliding && (t.box.key.act == null || t.box.key.act == Act.DELETE && t.repeats == 0)) { finish(t); end(t); t.done = true }
                val b = at(e.getX(i), e.getY(i)) ?: return true
                val t = Touch(b, e.getX(i), e.getY(i))
                touches[e.getPointerId(i)] = t
                press(t)
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) touches[e.getPointerId(p)]?.let { t ->
                if (glide) for (h in 0 until e.historySize) track(t, e.getHistoricalX(p, h), e.getHistoricalY(p, h))
                move(t, e.getX(p), e.getY(p))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> touches.remove(e.getPointerId(i))?.let { t ->
                move(t, e.getX(i), e.getY(i))
                if (!t.done) finish(t)
                end(t)
            }
            MotionEvent.ACTION_CANCEL -> release()
        }
        invalidate()
        return true
    }

    private fun press(t: Touch) {
        val k = t.box.key
        on.onPress(k)
        if (k.act?.repeats == true) {
            // a slide must find the text whole, so a tap on delete counts when the finger lifts
            if (k.act != Act.DELETE) on.onAct(k.act, 0)
            postDelayed(t.again, 400)
            t.repeats = 0
        } else {
            // a thumb rests on the space bar longer than on a letter
            postDelayed(t.hold, if (k.act == Act.SPACE) 450 else 330)
            if (k.act == null && preview) pop.preview(label(k), onPop(t.box.face), skin)
        }
        track(t, t.x, t.y)
    }

    private fun track(t: Touch, x: Float, y: Float) {
        if (layout.letters && t.box.key.act == null && !t.holding) { t.xs += x / keyWidth; t.ys += y / keyWidth }
    }

    private fun move(t: Touch, x: Float, y: Float) {
        if (t.done) return
        val k = t.box.key
        track(t, x, y)
        when {
            t.holding -> pop.point(x + left(), y + top())
            k.act == Act.SPACE -> {
                t.at = x
                if (!t.sliding && abs(x - t.x) > 18 * density) {
                    t.sliding = true; t.lastX = x; removeCallbacks(t.hold); pop.hide()
                    // it may be a flick, to change the language: the cursor waits until that is known
                    if (!swipeLanguage && !t.steering) { if (next.isEmpty() || now - t.start > FLICK / 2) t.steering = true else postDelayed(t.steer, FLICK - (now - t.start)) }
                }
                if (t.sliding && t.steering) steer(t)
            }
            k.act == Act.DELETE -> {
                t.at = x
                if (!t.sliding && t.x - x > START * density) { removeCallbacks(t.again); t.sliding = true }
                if (!t.sliding) return
                val n = if (t.x - x < START * density) 0 else 1 + ((t.x - x - START * density) / (STEP * density)).toInt()
                if (n == t.words || t.blind && n < t.words) return
                val found = if (t.blind) -1 else on.onErase(n)
                if (found < 0) { t.blind = true; repeat(n - t.words) { on.onDeleteWord() } }
                if (found != t.words) on.onPress(k)
                t.words = if (found < 0) n else found
            }
            k.act == null && glide && layout.letters && k.letters.isEmpty() && k.label[0].isLetter() && touches.size == 1 -> {
                if (!t.gliding && hypot(x - t.x, y - t.y) > keyWidth * 0.9f) { t.gliding = true; removeCallbacks(t.hold); pop.hide() }
            }
            k.act == null && !t.box.hit.contains(x, y) -> { // slid to another key: that one counts
                val b = at(x, y) ?: return
                if (b !== t.box && b.key.act == null) {
                    t.box = b
                    removeCallbacks(t.hold); postDelayed(t.hold, 330)
                    if (preview) pop.preview(label(b.key), onPop(b.face), skin)
                }
            }
        }
    }

    private fun steer(t: Touch) {
        val step = 11 * density
        val n = ((t.at - t.lastX) / step).toInt()
        if (n != 0) { t.lastX += n * step; on.onSlide(n) }
    }

    private fun held(t: Touch) {
        val k = t.box.key
        if (k.act == Act.SPACE) { // now lift: another language; or slide: the cursor
            t.steering = true
            on.onPress(k)
            if (next.isNotEmpty()) pop.preview(nextName, onPop(t.box.face), skin)
            return
        }
        if (k.hold != null) { t.done = true; on.onPress(k); on.onAct(k.hold, 0); return }
        if (k.act == Act.LANG) { t.done = true; on.onHoldLanguage() }
        if (k.act != null || k.alts.isEmpty()) return
        t.holding = true
        on.onPress(k)
        pop.choose(k.alts.map(::cased), onPop(t.box.face), skin)
    }

    private fun finish(t: Touch) {
        val k = t.box.key
        pop.hide()
        removeCallbacks(t.hold)
        when {
            t.holding -> pop.chosen()?.let(on::onText)
            t.gliding -> on.onGlide(t.xs.toFloatArray(), t.ys.toFloatArray(), map)
            t.sliding && k.act == Act.SPACE && !t.steering -> {
                t.done = true
                if (swipeLanguage || now - t.start <= FLICK && abs(t.at - t.x) >= FAR * density) on.onSwipeLanguage(t.at > t.x) else steer(t)
            }
            t.steering && t.sliding -> {}
            t.steering && next.isNotEmpty() -> { t.done = true; on.onSwipeLanguage(true) }
            t.sliding && k.act == Act.DELETE -> if (!t.blind) on.onErased(t.words > 0)
            k.act == Act.DELETE && t.repeats == 0 -> { thumb?.wrong(); run(k) }
            t.sliding || k.act?.repeats == true -> {}
            else -> {
                if (k.act == null && layout.letters && t.box.hit.contains(t.x, t.box.hit.centerY())) thumb?.tapped(tag + k.label, (t.x - t.box.hit.centerX()) / t.box.hit.width())
                run(k)
            }
        }
    }

    private fun run(k: Key) = if (k.act != null) on.onAct(k.act, 0) else if (k.letters.isNotEmpty()) on.onLetters(k.letters, shift != Shift.OFF) else on.onText(cased(k.text))

    private fun end(t: Touch) { removeCallbacks(t.hold); removeCallbacks(t.steer); removeCallbacks(t.again) }

    private fun release() {
        touches.values.forEach(::end)
        if (touches.values.any { it.sliding && !it.done && !it.blind && it.box.key.act == Act.DELETE }) on.onErased(false)
        touches.clear()
        pop.hide()
    }

    override fun onDetachedFromWindow() { release(); super.onDetachedFromWindow() }

    private fun cased(s: String) = if (layout.letters && shift != Shift.OFF && s.length <= 2 && s != "ß") s.uppercase() else s
    private fun label(k: Key) = if (k.letters.isNotEmpty() && shift != Shift.OFF) k.label.uppercase() else if (k.act == null) cased(k.label) else k.label

    private fun left(): Float { val a = IntArray(2); val b = IntArray(2); getLocationInWindow(a); pop.getLocationInWindow(b); return (a[0] - b[0]).toFloat() }
    private fun top(): Float { val a = IntArray(2); val b = IntArray(2); getLocationInWindow(a); pop.getLocationInWindow(b); return (a[1] - b[1]).toFloat() }
    private fun onPop(r: RectF) = RectF(r).apply { offset(left(), top()) }

    // ---- drawing

    override fun onDraw(c: Canvas) {
        val down = touches.values.filter { !it.done && !it.gliding }.map { it.box }
        for (b in boxes) {
            val k = b.key
            val lit = k.act == Act.SELECT && selecting || k.act in held
            val strong = lit || k.act == Act.ENTER && !skin.classic
            paint.color = if (strong) skin.pen else if (k.dim) skin.dim else skin.key
            c.drawRoundRect(b.face, skin.radius * density, skin.radius * density, paint)
            if (skin.outline != 0) {
                line.color = skin.outline
                c.drawRoundRect(b.face, skin.radius * density, skin.radius * density, line)
            }
            if (b in down) { paint.color = skin.press; c.drawRoundRect(b.face, skin.radius * density, skin.radius * density, paint) }
            val ink = if (strong) skin.onPen else skin.ink
            val icon = when (k.act) {
                Act.ENTER -> enterIcon
                Act.SHIFT -> when (shift) { Shift.OFF -> R.drawable.ic_shift; Shift.ON -> R.drawable.ic_shift_on; Shift.LOCK -> R.drawable.ic_shift_lock }
                else -> k.icon
            }
            if (icon != 0) {
                val d = icons.getOrPut(icon) { context.getDrawable(icon)!!.mutate() }
                val s = (minOf(12 * density, b.face.height() * 0.34f)).toInt()
                val x = b.face.centerX().toInt()
                val y = b.face.centerY().toInt()
                d.setTint(if (k.act == Act.SHIFT && shift != Shift.OFF) skin.pen else ink)
                d.setBounds(x - s, y - s, x + s, y + s)
                d.draw(c)
                if (k.act == Act.SPACE && layout.letters) {
                    text.typeface = Typeface.DEFAULT
                    text.textSize = 13 * scaled
                    text.color = skin.soft
                    c.drawText("◂", b.face.left + 12 * density, y + 5 * density, text)
                    if (swipeLanguage) c.drawText("$next ▸", b.face.right - 20 * density, y + 5 * density, text)
                    else {
                        c.drawText("▸", b.face.right - 12 * density, y + 5 * density, text)
                        text.textSize = 10.5f * scaled
                        c.drawText(next, b.face.right - 12 * density, b.face.top + 11 * density, text)
                    }
                }
                continue
            }
            val s = label(k).let { if (it.length == 1 && it[0].category == CharCategory.NON_SPACING_MARK) "ـ$it" else it }.ifEmpty { if (k.act == Act.SPACE) "" else if (k.say != 0) context.getString(k.say) else "" }
            val size = if (k.act == Act.SPACE) 13f else if (k.act != null) 14f else if (layout.letters) 22f * letterSize else if (k.weight > 1.5f) 26f else 21f
            text.typeface = if (k.act != null && k.act != Act.SPACE) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            text.textSize = minOf(size * scaled, b.face.height() * 0.62f)
            val room = b.face.width() - 4 * density
            val wide = text.measureText(s)
            if (wide > room && wide > 0) text.textSize *= room / wide
            text.color = if (k.act == Act.SPACE) skin.soft else ink
            val m = text.fontMetrics
            c.drawText(s, b.face.centerX(), b.face.centerY() - (m.ascent + m.descent) / 2, text)
            if (k.hint.isNotEmpty()) {
                text.textSize = 10.5f * scaled
                text.color = skin.soft
                // what a held key writes sits low, like ZenUI's; "there is more" sits high
                val more = k.hint == "…" || k.hint == "‥"
                c.drawText(k.hint, b.face.right - 7 * density, if (more) b.face.top + 9 * density else b.face.bottom - 4 * density, text)
            }
            if (k.holdIcon != 0) {
                val d = icons.getOrPut(-k.holdIcon) { context.getDrawable(k.holdIcon)!!.mutate() }
                val e = (11 * density).toInt()
                val x = (b.face.right - 2 * density).toInt()
                val y = (b.face.top + 2 * density).toInt()
                d.setTint(skin.soft)
                d.setBounds(x - e, y, x, y + e)
                d.draw(c)
            }
        }
        touches.values.firstOrNull { it.sliding && !it.done && it.box.key.act == Act.DELETE }?.let { slider(c, it) }
        touches.values.firstOrNull { it.gliding && !it.done }?.let { t ->
            val p = Path()
            val from = maxOf(0, t.xs.size - 60)
            for (i in from until t.xs.size) if (i == from) p.moveTo(t.xs[i] * keyWidth, t.ys[i] * keyWidth) else p.lineTo(t.xs[i] * keyWidth, t.ys[i] * keyWidth)
            c.drawPath(p, trail)
        }
    }

    /** The delete key as a handle on its row: every tick is a word. */
    private fun slider(c: Canvas, t: Touch) {
        val f = t.box.face
        val r = RectF(boxes.filter { it.hit.top == t.box.hit.top }.minOf { it.hit.left } + 3 * density, f.top, f.right, f.bottom)
        val round = maxOf(skin.radius, 7f) * density
        val half = minOf(f.width() / 2, 22 * density)
        val x = (f.centerX() + t.at - t.x).coerceIn(r.left + half, r.right - half)
        fun area(from: Float, color: Int) { paint.color = color; c.drawRoundRect(from, r.top, r.right, r.bottom, round, round, paint) }
        area(r.left, skin.board)
        area(r.left, skin.soft and 0xFFFFFF or 0x40000000)
        area(x - half, skin.board)
        area(x - half, skin.pen and 0xFFFFFF or 0x40000000)
        var tick = f.centerX() - START * density
        var i = 1
        while (tick > r.left + 6 * density) {
            paint.color = (if (tick > x) skin.pen else skin.soft) and 0xFFFFFF or 0x99000000.toInt()
            val tall = r.height() * (if (i % 4 == 0) 0.2f else 0.1f)
            c.drawRoundRect(tick - density, r.centerY() - tall, tick + density, r.centerY() + tall, density, density, paint)
            tick -= STEP * density
            i++
        }
        paint.color = skin.pen
        c.drawRoundRect(x - half, r.top, x + half, r.bottom, round, round, paint)
        val d = icons.getOrPut(R.drawable.ic_backspace) { context.getDrawable(R.drawable.ic_backspace)!!.mutate() }
        val s = (12 * density).toInt()
        d.setTint(skin.onPen)
        d.setBounds(x.toInt() - s, r.centerY().toInt() - s, x.toInt() + s, r.centerY().toInt() + s)
        d.draw(c)
    }

    private companion object {
        /** Sliding from the delete key, in dp: to the first word, and from word to word. */
        const val START = 16f
        const val STEP = 26f
        /** A flick over the space bar: over within these ms, and at least so many dp long. */
        const val FLICK = 300L
        const val FAR = 60f
        /** The first of the screen reader actions for held letters. */
        const val HELD = 0x7E000000
    }

    // ---- screen readers

    override fun dispatchHoverEvent(e: MotionEvent) = helper.dispatchHoverEvent(e) || super.dispatchHoverEvent(e)

    private inner class Reader : ExploreByTouchHelper(this) {
        /** What a finger gets by holding the key: name, and what it does. */
        private fun holds(k: Key?): List<Pair<String, () -> Unit>> = when {
            k == null -> emptyList()
            k.hold != null -> listOf(context.getString(if (k.hold == Act.VOICE) R.string.voice else R.string.select_word) to { on.onAct(k.hold, 0) })
            k.act == Act.SPACE && next.isNotEmpty() -> listOf(context.getString(R.string.next_language) to { on.onSwipeLanguage(true) })
            k.act == Act.LANG -> listOf(context.getString(R.string.other_keyboard) to { on.onHoldLanguage() })
            k.act == null -> k.alts.map(::cased).map { a -> a to { on.onText(a) } }
            else -> emptyList()
        }

        override fun getVirtualViewAt(x: Float, y: Float) = at(x, y)?.let(boxes::indexOf) ?: INVALID_ID
        override fun getVisibleVirtualViews(ids: MutableList<Int>) { ids += boxes.indices }
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val b = boxes.getOrNull(id)
            node.contentDescription = b?.key?.let { if (it.say != 0) context.getString(it.say) else label(it) }?.ifEmpty { " " }?.let(::aloud) ?: " "
            node.className = "android.widget.Button"
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            for ((i, h) in holds(b?.key).withIndex()) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(HELD + i, aloud(h.first)))
            val r = Rect()
            b?.hit?.round(r)
            if (r.isEmpty) r.set(0, 0, 1, 1)
            @Suppress("DEPRECATION")
            node.setBoundsInParent(r)
        }
        override fun onPerformActionForVirtualView(id: Int, action: Int, args: Bundle?): Boolean {
            val k = (boxes.getOrNull(id) ?: return false).key
            if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) run(k)
            else (holds(k).getOrNull(action - HELD) ?: return false).second()
            return true
        }
    }
}

/** Lies over the whole keyboard: the enlarged letter, and the choices of a held key. */
class PopView(ctx: Context) : View(ctx) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var skin: Skin? = null
    private var items = emptyList<String>()
    private var cells = emptyList<RectF>()
    private var chosen = -1

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** As big as the keyboard, never the reason for its size. */
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(
        if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) MeasureSpec.getSize(w) else 0,
        if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else 0,
    )

    fun preview(label: String, key: RectF, skin: Skin) {
        val h = 54 * density
        val w = maxOf(key.width(), 44 * density)
        show(listOf(label), listOf(RectF(0f, 0f, w, h).apply { place(this, key) }), -1, skin)
    }

    fun choose(alts: List<String>, key: RectF, skin: Skin) {
        text.textSize = 21 * density
        val w = maxOf(42 * density, alts.maxOf { text.measureText(it) } + 14 * density)
        val h = 46 * density
        val columns = minOf(if (alts.size > 6) (alts.size + 1) / 2 else alts.size, (width / w).toInt()).coerceAtLeast(1)
        val rows = (alts.size + columns - 1) / columns
        val all = RectF(0f, 0f, columns * w, rows * h).apply { place(this, key) }
        // the first choice, usually the wanted one, sits closest to the finger
        val start = ((key.centerX() - all.left) / w).toInt().coerceIn(0, columns - 1)
        val order = (0 until columns).sortedBy { kotlin.math.abs(it - start) }
        show(alts, alts.indices.map { i ->
            val x = all.left + order[i % columns] * w
            val y = all.bottom - (i / columns + 1) * h
            RectF(x, y, x + w, y + h)
        }, 0, skin)
    }

    private fun place(r: RectF, key: RectF) {
        r.offsetTo((key.centerX() - r.width() / 2).coerceIn(0f, maxOf(0f, width - r.width())), maxOf(0f, key.top - r.height() - 4 * density))
    }

    private fun show(items: List<String>, cells: List<RectF>, chosen: Int, skin: Skin) {
        this.items = items; this.cells = cells; this.chosen = chosen; this.skin = skin
        invalidate()
    }

    fun point(x: Float, y: Float) {
        // the finger hides the choices, so it steers from below them
        val bottom = cells.maxOfOrNull { it.bottom } ?: return
        val near = cells.indices.minByOrNull { i -> val c = cells[i]; hypot(c.centerX() - x, (c.centerY() - minOf(y, bottom - 10 * density))) }
        if (near != null && near != chosen) { chosen = near; invalidate() }
    }

    fun chosen(): String? = last.also { last = null }
    private var last: String? = null

    fun hide() {
        last = items.getOrNull(chosen)
        if (items.isEmpty()) return
        items = emptyList(); cells = emptyList(); chosen = -1
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val skin = skin ?: return
        if (items.isEmpty()) return
        val all = RectF(cells[0]).apply { cells.forEach { union(it) } }
        if (skin.frame != 0 && chosen >= 0) all.inset(-5 * density, -5 * density)
        paint.color = if (skin.frame != 0 && chosen >= 0) skin.frame else skin.pop
        paint.setShadowLayer(5 * density, 0f, 2 * density, 0x55000000)
        c.drawRoundRect(all, 10 * density, 10 * density, paint)
        paint.clearShadowLayer()
        items.forEachIndexed { i, s ->
            val r = cells[i]
            if (skin.frame != 0 && chosen >= 0) {
                val cell = RectF(r).apply { inset(2 * density, 2 * density) }
                paint.color = if (i == chosen) skin.chosen else skin.key
                c.drawRoundRect(cell, 4 * density, 4 * density, paint)
            } else if (i == chosen) { paint.color = skin.chosen; c.drawRoundRect(r, 10 * density, 10 * density, paint) }
            text.color = if (i == chosen) skin.onChosen else skin.ink
            text.textSize = (if (chosen < 0) 28 else 21) * density
            val m = text.fontMetrics
            // a lone tashkeel mark needs something to sit on
            c.drawText(if (s.length == 1 && s[0].category == CharCategory.NON_SPACING_MARK) "ـ$s" else s, r.centerX(), r.centerY() - (m.ascent + m.descent) / 2, text)
        }
    }
}
