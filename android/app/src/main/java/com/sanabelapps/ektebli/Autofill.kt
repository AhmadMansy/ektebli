package com.sanabelapps.ektebli

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.Size
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import com.sanabelapps.ektebli.kb.Skin

/** The bar's place for what a password manager offers. The system draws it: the keyboard never learns what it says. */
@RequiresApi(30)
object Autofill {
    private const val MOST = 3
    private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @SuppressLint("RestrictedApi") // the style builders are the library's documented way
    fun request(ctx: Context, skin: Skin): InlineSuggestionsRequest {
        val style = InlineSuggestionUi.newStyleBuilder()
            .setChipStyle(ViewStyle.Builder().setBackground(Icon.createWithResource(ctx, R.drawable.chip).setTint(skin.key)).setPadding(ctx.dp(12), 0, ctx.dp(12), 0).build())
            .setTitleStyle(TextViewStyle.Builder().setTextColor(skin.ink).setTextSize(14f).build())
            .setSubtitleStyle(TextViewStyle.Builder().setTextColor(skin.soft).setTextSize(12f).build())
            .build()
        val styles: Bundle = UiVersions.newStylesBuilder().addStyle(style).build()
        val room = (ctx.resources.displayMetrics.widthPixels - ctx.dp(96)) / 2
        val spec = InlinePresentationSpec.Builder(Size(ctx.dp(48), ctx.dp(32)), Size(room, ctx.dp(36))).setStyle(styles).build()
        return InlineSuggestionsRequest.Builder(listOf(spec)).setMaxSuggestionCount(MOST).build()
    }

    private var last: InlineSuggestionsResponse? = null

    fun inflate(ctx: Context, response: InlineSuggestionsResponse, show: (List<View>) -> Unit) {
        last = response
        val all = response.inlineSuggestions.take(MOST)
        if (all.isEmpty()) return show(emptyList())
        val views = arrayOfNulls<View>(all.size)
        all.forEachIndexed { i, s ->
            s.inflate(ctx, Size(ViewGroup.LayoutParams.WRAP_CONTENT, ctx.dp(36)), ctx.mainExecutor) { v ->
                views[i] = v
                if (last === response && v != null) show(views.filterNotNull())
            }
        }
    }
}
