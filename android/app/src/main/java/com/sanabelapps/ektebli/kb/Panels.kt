package com.sanabelapps.ektebli.kb

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.sanabelapps.ektebli.Prefs
import com.sanabelapps.ektebli.R

/** A small picture of a layout, drawn from the keys themselves. */
@SuppressLint("ViewConstructor")
private class Picture(ctx: Context, private val skin: Skin, private val rows: List<List<Key>>) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onDraw(c: Canvas) {
        val dp = resources.displayMetrics.density
        val high = height.toFloat() / rows.size
        rows.forEachIndexed { r, row ->
            val unit = width / row.sumOf { it.weight.toDouble() }.toFloat()
            var x = 0f
            for (k in row) {
                val wide = k.weight * unit
                if (k.act != Act.GAP) {
                    paint.color = if (k.act == null) skin.key else skin.dim
                    c.drawRoundRect(x + dp / 2, r * high + dp / 2, x + wide - dp / 2, (r + 1) * high - dp / 2, 2 * dp, 2 * dp, paint)
                    if (k.act == null) {
                        paint.color = skin.ink
                        paint.textSize = high * 0.62f
                        val room = wide - 2 * dp
                        paint.measureText(k.label).let { if (it > room) paint.textSize *= room / it }
                        c.drawText(k.label, x + wide / 2, (r + 0.5f) * high - (paint.ascent() + paint.descent()) / 2, paint)
                    }
                }
                x += wide
            }
        }
    }
}

/** Small views in the keyboard's colours. */
class Parts(val ctx: Context, val skin: Skin, private val tick: (View) -> Unit) {
    fun feel(v: View) = tick(v)

    fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun icon(image: Int, say: Int, color: Int = 0, tap: () -> Unit) = ImageView(ctx).apply {
        setImageResource(image)
        imageTintList = ColorStateList.valueOf(skin.ink)
        scaleType = ImageView.ScaleType.CENTER
        background = skin.surface(color)
        contentDescription = ctx.getString(say)
        setOnClickListener { tick(it); tap() }
    }

    /** The way back to the letters, the same in every panel. */
    fun back(run: () -> Unit) = icon(R.drawable.ic_letters, R.string.back_to_keyboard, skin.key, run)

    fun button(label: String, color: Int = skin.key, tap: () -> Unit) = TextView(ctx).apply {
        text = aloud(label)
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(skin.ink)
        setPadding(dp(6), 0, dp(6), 0)
        maxLines = 2
        background = skin.surface(color)
        setOnClickListener { tick(it); tap() }
    }

    fun note(text: Int) = TextView(ctx).apply {
        setText(text)
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(skin.soft)
        setPadding(dp(24), dp(24), dp(24), dp(24))
    }

    fun row() = LinearLayout(ctx).apply { isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }
    fun column() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun even(margin: Int = 3, weight: Float = 1f) = LinearLayout.LayoutParams(0, -1, weight).apply { setMargins(dp(margin), dp(margin), dp(margin), dp(margin)) }
}

/** The bar over the keys: suggestions while writing, the tools otherwise. */
@SuppressLint("ViewConstructor")
class Strip(private val p: Parts, hide: () -> Unit, tools: List<Tool>, private val pick: (Item) -> Unit, private val hold: (Item) -> Unit) : LinearLayout(p.ctx) {
    enum class Kind { WORD, LITERAL, PHRASE, REPAIR, CLIP, UNHIDE, SUM, RESTORE }
    /** A button of the bar. [held] and [let]: what holding it does, and letting go after that. */
    class Tool(val image: Int, val say: Int, val run: () -> Unit, val held: (() -> Unit)? = null, val let: () -> Unit = {})
    /** [strong]: what the space bar will write, or the likeliest. [over]: the text it replaces, when that is not the last word. */
    class Item(val text: String, val kind: Kind = Kind.WORD, val strong: Boolean = false, val over: String? = null)

    private val toolRow = p.row()
    private val words = p.row()
    private var forced = false
    private val filled = p.row()
    private var finder: View? = null
    private var items = emptyList<Item>()
    private val toggle = p.icon(R.drawable.ic_tools, R.string.tools) { forced = !forced; update() }

    init {
        isBaselineAligned = false
        // always there, also while suggestions cover the tools
        addView(p.icon(R.drawable.ic_hide, R.string.hide, tap = hide).apply { if (p.skin.classic) imageTintList = ColorStateList.valueOf(p.skin.soft) }, LayoutParams(p.dp(50), -1))
        addView(toggle, LayoutParams(p.dp(40), -1))
        val holder = FrameLayout(p.ctx)
        for (t in tools) toolRow.addView(p.icon(t.image, t.say) { forced = false; update(); t.run() }.apply {
            if (p.skin.classic) imageTintList = ColorStateList.valueOf(p.skin.soft)
            if (t.held != null) holding(this, t)
        }, LayoutParams(0, -1, 1f))
        holder.addView(toolRow, FrameLayout.LayoutParams(-1, -1))
        holder.addView(words, FrameLayout.LayoutParams(-1, -1))
        holder.addView(filled, FrameLayout.LayoutParams(-1, -1))
        addView(holder, LayoutParams(0, -1, 1f))
        update()
    }

    @SuppressLint("ClickableViewAccessibility") // a click does the same, without holding
    private fun holding(v: View, t: Tool) {
        var down = false
        v.setOnLongClickListener { p.feel(v); down = true; forced = false; update(); t.held!!(); true }
        v.setOnTouchListener { _, e ->
            if (down && (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)) { down = false; t.let() }
            false
        }
    }

    fun show(next: List<Item>) {
        if (next.isEmpty() && items.isEmpty()) return
        items = next
        words.removeAllViews()
        for (i in next) words.addView(TextView(p.ctx).apply {
            text = aloud(if (i.kind == Kind.LITERAL) "“${i.text}”" else if (i.kind == Kind.UNHIDE) p.ctx.getString(R.string.hidden_word, i.text) else if (i.kind == Kind.SUM) "= ${i.text}" else if (i.kind == Kind.RESTORE) "↶ ${i.text.trim().replace('\n', ' ').take(60)}" else i.text.replace('\n', ' '))
            textSize = if (i.kind == Kind.WORD || i.kind == Kind.LITERAL || i.kind == Kind.SUM) 17f else 14f
            typeface = if (i.strong) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            setTextColor(if (i.strong) p.skin.pen else p.skin.ink)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(p.dp(6), 0, p.dp(6), 0)
            background = p.skin.surface(0)
            if (i.kind == Kind.RESTORE) contentDescription = p.ctx.getString(R.string.undo).let { u -> if (i.text == u) u else aloud("${p.ctx.getString(R.string.bring_back)}: ${i.text.take(100)}") }
            if (i.kind == Kind.CLIP) contentDescription = aloud("${p.ctx.getString(R.string.paste)}: ${i.text.take(100)}")
            setOnClickListener { pick(i) }
            setOnLongClickListener { hold(i); true }
        }, LayoutParams(0, -1, 1f))
        update()
    }

    /** What a password manager offers for this field: its own views, which the keyboard cannot read. */
    fun fill(views: List<View>) {
        filled.removeAllViews()
        for (v in views) filled.addView(v)
        update()
    }

    /** A search over the whole bar, for an emoji or ([wide]) a copied text; null closes it. */
    fun find(query: String?, found: List<String> = emptyList(), wide: Boolean = false, write: (String) -> Unit = {}, close: () -> Unit = {}) {
        finder?.let(::removeView)
        for (i in 0 until childCount) getChildAt(i).visibility = if (query == null) VISIBLE else GONE
        finder = if (query == null) null else p.row().apply {
            addView(p.icon(R.drawable.ic_close, R.string.close, tap = close), LayoutParams(p.dp(40), -1))
            addView(TextView(p.ctx).apply {
                text = aloud(query.ifEmpty { p.ctx.getString(if (wide) R.string.find_clip else R.string.find_emoji) })
                textSize = 15f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.START
                gravity = Gravity.CENTER
                setTextColor(if (query.isEmpty()) p.skin.soft else p.skin.ink)
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }, LayoutParams(p.dp(if (query.isEmpty()) 200 else 110), -1))
            val row = p.row()
            for (e in found) if (wide) row.addView(p.button(e.trim().replace('\n', ' ').take(60)) { write(e) }.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = p.dp(170) }, LayoutParams(-2, p.dp(32)).apply { setMargins(p.dp(2), 0, p.dp(2), 0) })
            else row.addView(p.button(e, 0) { write(e) }.apply { textSize = 24f; setPadding(0, 0, 0, 0) }, LayoutParams(p.dp(44), -1))
            if (found.isEmpty() && query.isNotEmpty()) row.addView(p.note(R.string.nothing_found).apply { setPadding(p.dp(8), 0, p.dp(8), 0) }, LayoutParams(-2, -1))
            addView(HorizontalScrollView(p.ctx).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true; addView(row, FrameLayout.LayoutParams(-2, -1)) }, LayoutParams(0, -1, 1f))
        }.also { addView(it, LayoutParams(-1, -1)) }
        if (query == null) update()
    }

    private fun update() {
        val fill = !forced && filled.childCount > 0
        filled.visibility = if (fill) VISIBLE else GONE
        val tools = forced || items.isEmpty() && !fill
        toolRow.visibility = if (tools) VISIBLE else GONE
        words.visibility = if (tools || fill) GONE else VISIBLE
        // no suggestions: the bar is all tools, as in ZenUI
        toggle.visibility = if (items.isEmpty() && filled.childCount == 0) GONE else VISIBLE
        toggle.imageTintList = ColorStateList.valueOf(if (tools) p.skin.pen else p.skin.soft)
    }
}

@SuppressLint("ClickableViewAccessibility") // whatever a swipe does, a button does too
object Panels {
    /** Keys that every panel needs to get back to writing. */
    private fun foot(p: Parts, keys: List<View>) = p.row().apply { for (k in keys) addView(k, p.even()) }

    fun clips(p: Parts, clips: Clips, on: Boolean, write: (String) -> Unit, find: () -> Unit, back: () -> Unit): View {
        val list = p.column()
        val root = p.column()
        fun fill() {
            list.removeAllViews()
            val all = clips.list()
            if (all.isEmpty()) list.addView(p.note(if (on) R.string.clips_empty else R.string.clips_off))
            for (c in all) {
                val row = p.row()
                row.setBackgroundColor(p.skin.key)
                row.addView(TextView(p.ctx).apply {
                    text = aloud(c.text.take(200).replace('\n', ' '))
                    textSize = 15f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(p.skin.ink)
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                    setPadding(p.dp(12), p.dp(10), p.dp(4), p.dp(10))
                    background = p.skin.surface(0)
                    setOnClickListener { write(c.text) }
                    // ZenUI's way to delete: swipe the text to the left
                    var swiped = false
                    val swipe = GestureDetector(p.ctx, object : GestureDetector.SimpleOnGestureListener() {
                        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
                            swiped = vx < -p.dp(300) && -vx > 2 * kotlin.math.abs(vy)
                            return swiped
                        }
                    })
                    setOnTouchListener { v, e ->
                        swipe.onTouchEvent(e)
                        if (swiped) { v.isPressed = false; clips.remove(c.text); v.post { fill() } }
                        swiped
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(p.icon(if (c.pinned) R.drawable.ic_pinned else R.drawable.ic_pin, if (c.pinned) R.string.unpin else R.string.pin) { clips.pin(c.text); fill() }
                    .apply { if (c.pinned) imageTintList = ColorStateList.valueOf(p.skin.pen) }, LinearLayout.LayoutParams(p.dp(44), p.dp(48)))
                row.addView(p.icon(R.drawable.ic_close, R.string.delete) { clips.remove(c.text); fill() }, LinearLayout.LayoutParams(p.dp(44), p.dp(48)))
                list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, p.dp(1)) })
                // the code, link or number inside it, without the rest
                val picks = Picks.of(c.text)
                if (picks.isNotEmpty()) list.addView(HorizontalScrollView(p.ctx).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(p.row().apply { for (x in picks) addView(p.button(x) { write(x) }.apply { textSize = 13f; maxLines = 1; maxWidth = p.dp(220); ellipsize = TextUtils.TruncateAt.END; setPadding(p.dp(12), 0, p.dp(12), 0) },
                        LinearLayout.LayoutParams(-2, p.dp(34)).apply { setMargins(p.dp(6), p.dp(3), 0, p.dp(5)) }) })
                }, LinearLayout.LayoutParams(-1, -2))
            }
        }
        fill()
        root.addView(ScrollView(p.ctx).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(foot(p, listOf(p.back(back), p.icon(R.drawable.ic_search, R.string.find_clip, p.skin.key, find), p.button(p.ctx.getString(R.string.clear_clips)) { clips.clear(); fill() })), LinearLayout.LayoutParams(-1, p.dp(46)))
        return root
    }

    /** What the phone's font can draw. */
    val glyphs = Paint()

    /** [emoji] in that skin tone, if it has one. */
    fun toned(emoji: String, tone: Int) = if (tone == 0) emoji else EmojiNames.toned(emoji)[tone - 1].takeIf(glyphs::hasGlyph) ?: emoji

    fun emoji(p: Parts, prefs: Prefs, groups: List<List<String>>, pick: (String) -> Unit, write: (String) -> Unit, delete: View, search: () -> Unit, back: () -> Unit): View {
        val root = p.column()
        val yellow by lazy { groups.flatten().associateBy(EmojiNames::plain) }
        val tabs = p.row()
        val tones = p.row().apply { visibility = View.GONE }
        var open: (Int) -> Unit = {}
        var tab = 0
        fun choose(e: String): Boolean {
            val base = yellow[EmojiNames.plain(e)] ?: return false
            val all = (0..5).map { toned(base, it) }
            if (all.distinct().size < 6) return false
            tones.removeAllViews()
            all.forEachIndexed { i, t -> tones.addView(p.button(t, p.skin.key) { prefs.tone = i; pick(t); open(tab) }.apply { textSize = 24f; setPadding(0, 0, 0, 0) }, p.even(1)) }
            tones.addView(p.icon(R.drawable.ic_close, R.string.close) { open(tab) }, p.even(1))
            tabs.visibility = View.GONE
            tones.visibility = View.VISIBLE
            return true
        }
        var shown = emptyList<String>()
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View = ((old as? TextView) ?: TextView(p.ctx).apply {
                textSize = 26f
                gravity = Gravity.CENTER
                setTextColor(p.skin.ink)
                layoutParams = android.widget.AbsListView.LayoutParams(-1, p.dp(46))
            }).apply { text = shown[i] }
        }
        val empty = p.note(R.string.recent_empty)
        val grid = GridView(p.ctx).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = p.dp(46)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            this.adapter = adapter
            emptyView = empty
            setOnItemClickListener { _, v, i, _ ->
                v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                pick(shown[i])
            }
            setOnItemLongClickListener { _, _, i, _ -> choose(shown[i]) }
        }
        open = { next ->
            tab = next
            tones.visibility = View.GONE
            tabs.visibility = View.VISIBLE
            shown = if (tab == 0) prefs.emoji else groups[tab - 1].filter(glyphs::hasGlyph).map { toned(it, prefs.tone) }
            for (i in 1 until tabs.childCount) tabs.getChildAt(i).background = p.skin.surface(if (i == tab + 1) p.skin.key else 0)
            adapter.notifyDataSetChanged()
            grid.setSelection(0)
        }
        tabs.addView(p.icon(R.drawable.ic_search, R.string.find_emoji, tap = search), p.even(1))
        tabs.addView(p.icon(R.drawable.ic_recent, R.string.recent) { open(0) }, p.even(1))
        groups.forEachIndexed { i, g -> tabs.addView(p.button(g.first(), 0) { open(i + 1) }.apply { textSize = 18f; setPadding(0, 0, 0, 0) }, p.even(1)) }
        root.addView(tabs, LinearLayout.LayoutParams(-1, p.dp(40)))
        root.addView(tones, LinearLayout.LayoutParams(-1, p.dp(40)))
        root.addView(FrameLayout(p.ctx).apply { addView(grid); addView(empty) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(foot(p, listOf(p.back(back), p.button("␣") { write(" ") }, delete)), LinearLayout.LayoutParams(-1, p.dp(46)))
        open(if (prefs.emoji.isEmpty()) 1 else 0)
        return root
    }

    /** The rest of the tools, with their names. */
    fun menu(p: Parts, entries: List<Triple<Int, String, () -> Unit>>): View = p.column().apply {
        for (three in entries.chunked(if (entries.size > 9) 4 else 3)) {
            val row = p.row()
            for ((image, name, run) in three) row.addView(p.column().apply {
                gravity = Gravity.CENTER
                background = p.skin.surface(0)
                addView(ImageView(p.ctx).apply { setImageResource(image); imageTintList = ColorStateList.valueOf(p.skin.ink) }, LinearLayout.LayoutParams(p.dp(28), p.dp(28)))
                addView(TextView(p.ctx).apply { text = name; textSize = 13f; gravity = Gravity.CENTER; setTextColor(p.skin.ink); setPadding(0, p.dp(6), 0, 0) })
                setOnClickListener { p.feel(it); run() }
            }, p.even())
            addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    class Choice(val name: Int, val rows: List<List<Key>>, val on: Boolean, val pick: () -> Unit)

    private val LAYOUT_NAMES = mapOf(
        "ektebli" to R.string.keyboard_letters, "windows" to R.string.layout_windows, "asus" to R.string.layout_asus, "android" to R.string.layout_android,
        "iphone" to R.string.layout_iphone, "wide" to R.string.layout_wide, "phonetic" to R.string.layout_phonetic, "azerty" to R.string.layout_azerty,
        "alphabet" to R.string.layout_alphabet, "tablet" to R.string.layout_tablet, "keypad" to R.string.layout_keypad, "invented" to R.string.layout_invented,
    )
    fun layoutName(id: String) = LAYOUT_NAMES.getValue(id)

    /** The orders of the letters, as pictures. */
    fun layouts(p: Parts, choices: List<Choice>, back: () -> Unit): View {
        val on = if (p.skin.dark) p.skin.marker else 0xFFFFE04A.toInt()
        val list = p.column()
        val across = if (p.ctx.resources.configuration.screenWidthDp >= 600) 3 else 2
        for (some in choices.chunked(across)) {
            val row = p.row()
            for (c in some) row.addView(p.column().apply {
                background = p.skin.surface(if (c.on) on else 0)
                isSelected = c.on
                contentDescription = p.ctx.getString(c.name)
                setPadding(p.dp(6), p.dp(6), p.dp(6), p.dp(4))
                addView(Picture(p.ctx, p.skin, c.rows), LinearLayout.LayoutParams(-1, p.dp(60)))
                addView(TextView(p.ctx).apply { setText(c.name); textSize = 13f; gravity = Gravity.CENTER; setTextColor(p.skin.ink); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, p.dp(4), 0, 0) }, LinearLayout.LayoutParams(-1, -2))
                setOnClickListener { p.feel(it); c.pick() }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(p.dp(3), p.dp(3), p.dp(3), p.dp(3)) })
            repeat(across - some.size) { row.addView(View(p.ctx), p.even()) }
            list.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        val root = p.column()
        root.addView(ScrollView(p.ctx).apply { isScrollbarFadingEnabled = false; addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(foot(p, listOf(p.back(back))), LinearLayout.LayoutParams(-1, p.dp(46)))
        return root
    }

    fun size(p: Parts, prefs: Prefs, changed: () -> Unit, back: () -> Unit): View {
        fun s(id: Int) = p.ctx.getString(id)
        val on = if (p.skin.dark) p.skin.marker else 0xFFFFE04A.toInt()
        fun set(f: () -> Unit) = { f(); changed() }
        fun step(label: Int, value: String, less: () -> Unit, more: () -> Unit) = listOf(
            p.button("−", tap = set(less)).apply { textSize = 20f; contentDescription = "${s(label)} −" }, p.button("${s(label)} $value", 0) {}, p.button("+", tap = set(more)).apply { textSize = 20f; contentDescription = "${s(label)} +" })
        val theme = when (prefs.theme) { "own" -> R.string.theme_own; "photo" -> R.string.theme_photo; "blend" -> R.string.theme_blend; "classic" -> R.string.theme_classic; "light" -> R.string.theme_light; "dark" -> R.string.theme_dark; "black" -> R.string.theme_black; else -> R.string.theme_auto }
        val rows = listOf(
            step(R.string.key_height, "${prefs.height}%", { prefs.height -= 5 }, { prefs.height += 5 }),
            step(R.string.letter_size, "${prefs.letters}%", { prefs.letters -= 10 }, { prefs.letters += 10 }) + step(R.string.key_gap, "${prefs.gap}", { prefs.gap -= 1 }, { prefs.gap += 1 }),
            listOf(-1 to R.string.left_hand, 0 to R.string.full_width, 1 to R.string.right_hand).map { (h, t) ->
                p.button(s(t), if (prefs.hand == h) on else p.skin.key, set { prefs.hand = h })
            },
            listOf(
                p.button(s(R.string.number_row), if (prefs.on("numberRow")) on else p.skin.key, set { prefs.set("numberRow", !prefs.on("numberRow")) }),
                p.button("${s(R.string.theme)}: ${s(theme)}", tap = set { Prefs.THEMES.filter { it != "photo" || Prefs.photo(p.ctx).exists() }.let { all -> prefs.theme = all[(all.indexOf(prefs.theme) + 1) % all.size] } }),
            ),
            listOf(p.back(back)),
        )
        return p.column().apply { for (r in rows) addView(foot(p, r), LinearLayout.LayoutParams(-1, 0, 1f)) }
    }

    /** Ready messages, by folder. */
    fun phrases(p: Parts, folders: List<Pair<String, List<String>>>, write: (String) -> Unit, edit: () -> Unit, back: () -> Unit): View {
        val root = p.column()
        val list = p.column()
        val tabs = p.row()
        fun open(at: Int) {
            for (i in 0 until tabs.childCount) tabs.getChildAt(i).background = p.skin.surface(if (i == at) p.skin.key else 0)
            list.removeAllViews()
            for (t in folders[at].second) list.addView(TextView(p.ctx).apply {
                text = aloud(t)
                textSize = 15f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(p.skin.ink)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                setPadding(p.dp(12), p.dp(10), p.dp(12), p.dp(10))
                background = p.skin.surface(p.skin.key)
                setOnClickListener { p.feel(it); write(t) }
            }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(p.dp(4), p.dp(2), p.dp(4), p.dp(2)) })
        }
        if (folders.isEmpty()) list.addView(p.note(R.string.phrases_empty))
        else {
            folders.forEachIndexed { i, f -> tabs.addView(p.button(f.first, 0) { open(i) }.apply { maxLines = 1; setPadding(p.dp(16), 0, p.dp(16), 0) }, LinearLayout.LayoutParams(-2, -1)) }
            if (folders.size > 1) root.addView(HorizontalScrollView(p.ctx).apply { isHorizontalScrollBarEnabled = false; addView(tabs, FrameLayout.LayoutParams(-2, -1)) }, LinearLayout.LayoutParams(-1, p.dp(40)))
            open(0)
        }
        root.addView(ScrollView(p.ctx).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(foot(p, listOf(p.back(back), p.button(p.ctx.getString(R.string.edit_phrases)) { edit() })), LinearLayout.LayoutParams(-1, p.dp(46)))
        return root
    }

    /** Changes to the selected text, or to all of it. */
    fun text(p: Parts, entries: List<Pair<Int, () -> Unit>>, back: () -> Unit): Pair<View, TextView> {
        val say = TextView(p.ctx).apply {
            setText(R.string.text_hint)
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(p.skin.soft)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val root = p.column()
        root.addView(say, LinearLayout.LayoutParams(-1, p.dp(28)))
        for (two in entries.chunked(2)) root.addView(foot(p, two.map { (name, run) -> p.button(p.ctx.getString(name), tap = run) }), LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(foot(p, listOf(p.back(back))), LinearLayout.LayoutParams(-1, 0, 1f))
        return root to say
    }
}
