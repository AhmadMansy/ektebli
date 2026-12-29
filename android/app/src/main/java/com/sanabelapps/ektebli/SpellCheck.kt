package com.sanabelapps.ektebli

import android.service.textservice.SpellCheckerService
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import com.sanabelapps.ektebli.kb.Learned
import com.sanabelapps.ektebli.kb.Suggest
import java.io.File

/** Red lines under wrong words, also while another keyboard is in use. Off until chosen in Android's settings. */
class SpellCheck : SpellCheckerService() {
    override fun createSession() = object : Session() {
        private val prefs = Prefs(this@SpellCheck)
        private val words = (application as App).words
        private var options = Suggest.Options("en", listOf("en"))

        /** Like everything here, off the main thread. */
        override fun onCreate() {
            val lang = locale.orEmpty().take(2).takeIf { it in prefs.langs } ?: prefs.lang
            options = Suggest.Options(lang, prefs.langs, shortcuts = prefs.shortcuts.mapKeys { it.key.lowercase() }, hidden = prefs.hidden)
            synchronized(words) {
                for (l in prefs.langs) words.load(l, prefs.arabic)
                if (words.learned == null) words.learned = Learned(File(filesDir, "keyboard/words.tsv"))
            }
        }

        override fun onGetSuggestions(info: TextInfo, most: Int): SuggestionsInfo {
            val fixes = words.judge(info.text.trim(), options) ?: return SuggestionsInfo(0, null)
            return SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO, fixes.take(most).toTypedArray())
        }
    }
}
