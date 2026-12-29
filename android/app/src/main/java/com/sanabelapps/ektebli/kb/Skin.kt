package com.sanabelapps.ektebli.kb

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable

/** The keyboard's colours; it can be dark while the phone is light. */
class Skin(ctx: Context, theme: String) {
    val dark = theme == "dark" || theme == "black" ||
        theme == "auto" && ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val black = theme == "black"
    val board = if (black) 0xFF000000.toInt() else if (dark) 0xFF141A28.toInt() else 0xFFE6EAF2.toInt()
    val key = if (black) 0xFF1C2130.toInt() else if (dark) 0xFF263048.toInt() else 0xFFFFFFFF.toInt()
    val dim = if (black) 0xFF10141F.toInt() else if (dark) 0xFF1C2437.toInt() else 0xFFCDD4E3.toInt()
    val ink = if (dark) 0xFFEDF0F7.toInt() else 0xFF16213A.toInt()
    val soft = if (dark) 0xFFA3AEC6.toInt() else 0xFF55607A.toInt()
    val pen = if (dark) 0xFF8FA4FF.toInt() else 0xFF2346E0.toInt()
    val onPen = if (dark) 0xFF0E1320.toInt() else 0xFFFFFFFF.toInt()
    val marker = if (dark) 0xFF8A7100.toInt() else 0xFFFFE04A.toInt()
    val record = if (dark) 0xFFFF8078.toInt() else 0xFFD42F28.toInt()
    val press = if (dark) 0x448FA4FF else 0x332346E0
    val pop = if (dark) 0xFF35415F.toInt() else 0xFFFFFFFF.toInt()

    private val density = ctx.resources.displayMetrics.density

    /** A touchable surface; [color] 0 shows only while pressed. */
    fun surface(color: Int): Drawable {
        val shape = GradientDrawable().apply { setColor(color); cornerRadius = 10 * density }
        val mask = GradientDrawable().apply { setColor(-1); cornerRadius = 10 * density }
        return RippleDrawable(ColorStateList.valueOf(press), if (color == 0) null else shape, mask)
    }
}
