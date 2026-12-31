package com.sanabelapps.ektebli.kb

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import androidx.core.graphics.ColorUtils
import com.sanabelapps.ektebli.Prefs

/** The keyboard's colours; it can be dark while the phone is light. */
class Skin(ctx: Context, theme: String, own: List<Int> = Prefs(ctx).colors) {
    private val picture = if (theme == "photo") Prefs.photo(ctx).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } else if (theme == "blend") blend() else null
    private val mine = theme == "own" || theme == "photo" || theme == "blend"
    private val base = if (theme == "own") own[0] else 0xFF3A4152.toInt()
    val dark = theme == "dark" || theme == "black" || mine && ColorUtils.calculateLuminance(base) < 0.35 ||
        theme == "auto" && ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val black = theme == "black"
    /** The look of the ASUS ZenUI keyboard: white outlined keys on grey, no colour. */
    val classic = theme == "classic"
    val board = if (mine) base else if (classic) 0xFFDEDEDE.toInt() else if (black) 0xFF000000.toInt() else if (dark) 0xFF141A28.toInt() else 0xFFE6EAF2.toInt()
    val key = if (picture != null) 0x8C10141F.toInt() else if (mine) ColorUtils.blendARGB(base, -1, if (dark) 0.14f else 0.72f) else if (black) 0xFF1C2130.toInt() else if (dark) 0xFF263048.toInt() else 0xFFFFFFFF.toInt()
    val dim = if (picture != null) 0xB010141F.toInt() else if (mine) ColorUtils.blendARGB(base, if (dark) -1 else 0xFF000000.toInt(), 0.07f) else if (classic) 0xFFFFFFFF.toInt() else if (black) 0xFF10141F.toInt() else if (dark) 0xFF1C2437.toInt() else 0xFFCDD4E3.toInt()
    val ink = if (mine) (if (dark) 0xFFFFFFFF.toInt() else 0xFF161616.toInt()) else if (classic) 0xFF111111.toInt() else if (dark) 0xFFEDF0F7.toInt() else 0xFF16213A.toInt()
    val soft = if (mine) ColorUtils.blendARGB(ink, base, 0.3f) else if (classic) 0xFF666666.toInt() else if (dark) 0xFFA3AEC6.toInt() else 0xFF55607A.toInt()
    val pen = if (theme == "own") seen(own[1]) else if (dark) 0xFF8FA4FF.toInt() else 0xFF2346E0.toInt()
    val onPen = if (theme == "own") (if (ColorUtils.calculateLuminance(pen) > 0.4) 0xFF111111.toInt() else -1) else if (dark) 0xFF0E1320.toInt() else 0xFFFFFFFF.toInt()
    val marker = if (dark) 0xFF8A7100.toInt() else 0xFFFFE04A.toInt()
    val record = if (dark) 0xFFFF8078.toInt() else 0xFFD42F28.toInt()
    val press = if (classic) 0x40000000 else if (dark) 0x448FA4FF else 0x332346E0
    val strip = if (picture != null) 0x8C10141F.toInt() else if (classic) 0xFFF1F1F1.toInt() else board
    val outline = if (classic) 0xFFC4C4C4.toInt() else 0
    val radius = if (classic) 4f else 7f
    /** The pop-up of a held key: its frame, its cells, the chosen one. */
    val frame = if (classic) 0xFF595959.toInt() else 0
    val chosen = if (classic) 0xFFA3A3A3.toInt() else pen
    val onChosen = if (classic) 0xFFFFFFFF.toInt() else onPen
    val pop = if (mine) ColorUtils.setAlphaComponent(ColorUtils.blendARGB(base, -1, if (dark) 0.2f else 0.9f), 255) else if (dark) 0xFF35415F.toInt() else 0xFFFFFFFF.toInt()

    /** Blue, teal, red and yellow, one in each corner. */
    private fun blend(): Bitmap {
        val (w, h) = 200 to 150
        return Bitmap.createBitmap(IntArray(w * h) { i -> val (x, y) = i % w to i / w; Color.rgb(x, y + 60, 200 - x * 2 / 3) }, w, h, Bitmap.Config.ARGB_8888)
    }

    /** The accent, lighter or darker until it can be read on the keys. */
    private fun seen(c: Int): Int {
        var x = ColorUtils.setAlphaComponent(c, 255)
        val on = ColorUtils.setAlphaComponent(key, 255)
        repeat(12) { if (ColorUtils.calculateContrast(x, on) >= 3.0) return x; x = ColorUtils.blendARGB(x, if (dark) -1 else 0xFF000000.toInt(), 0.15f) }
        return x
    }

    /** What lies behind the keys: a colour, or the person's picture, filling the space. */
    fun ground(): Drawable {
        val b = picture ?: return android.graphics.drawable.ColorDrawable(board)
        return object : Drawable() {
            private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            override fun draw(c: Canvas) {
                val r = bounds
                val s = maxOf(r.width().toFloat() / b.width, r.height().toFloat() / b.height)
                val (w, h) = (r.width() / s).toInt() to (r.height() / s).toInt()
                val (x, y) = (b.width - w) / 2 to (b.height - h) / 2
                c.drawBitmap(b, Rect(x, y, x + w, y + h), r, paint)
            }
            override fun setAlpha(a: Int) {}
            override fun setColorFilter(f: ColorFilter?) {}
            @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
        }
    }
    val pictured get() = picture != null

    private val density = ctx.resources.displayMetrics.density

    /** A touchable surface; [color] 0 shows only while pressed. */
    fun surface(color: Int): Drawable {
        val shape = GradientDrawable().apply { setColor(color); cornerRadius = 10 * density }
        val mask = GradientDrawable().apply { setColor(-1); cornerRadius = 10 * density }
        return RippleDrawable(ColorStateList.valueOf(press), if (color == 0) null else shape, mask)
    }
}
