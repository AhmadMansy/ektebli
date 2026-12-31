package com.sanabelapps.ektebli.kb

import android.text.SpannableString
import android.text.Spanned
import android.text.style.LocaleSpan
import java.util.Locale

private val ARABIC = Regex("\\p{InArabic}+(?:[\\s\\p{Punct}]+\\p{InArabic}+)*")

/**
 * The text with its Arabic marked as Arabic. A screen reader speaks the phone's language, and an English voice
 * passes over Arabic letters in silence: all one hears of a key is "button".
 */
fun aloud(text: String): CharSequence {
    if (Locale.getDefault().language == "ar" || !ARABIC.containsMatchIn(text)) return text
    return SpannableString(text).apply {
        for (m in ARABIC.findAll(text)) setSpan(LocaleSpan(Locale.forLanguageTag("ar")), m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
