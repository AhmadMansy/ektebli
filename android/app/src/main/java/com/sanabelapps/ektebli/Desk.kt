package com.sanabelapps.ektebli

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.sanabelapps.ektebli.kb.Layouts
import com.sanabelapps.ektebli.kb.Strip

/** What the keyboard lends to [Typing] and [Speaking]: the settings, and the field being written in. */
interface Desk {
    val prefs: Prefs
    val connection: InputConnection?
    val field: Field
    /** Text is selected. */
    val selected: Boolean
    fun offer(items: List<Strip.Item>)
    /** Something changed: look again at the text before the cursor. */
    fun lookSoon()
    /** An ordinary word, which speech recognition need not take for a name. */
    fun common(word: String) = false
}

inline fun InputConnection.batch(f: (InputConnection) -> Unit) {
    beginBatchEdit()
    f(this)
    endBatchEdit()
}

/** What an app says about the field at the cursor. */
class Field(info: EditorInfo?) {
    val type = info?.inputType ?: 0
    private val options = info?.imeOptions ?: EditorInfo.IME_ACTION_NONE
    private val kind = type and InputType.TYPE_MASK_CLASS
    private val variation = type and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)

    val action = if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE else options and EditorInfo.IME_MASK_ACTION
    val text = kind == InputType.TYPE_CLASS_TEXT
    val numeric = kind in setOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME)
    val manyLines = text && type and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0

    /** A password: never listens by itself, suggests, or remembers. */
    val secret = variation in setOf(
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
    )

    /** A private tab, or a password: nothing written or copied here is remembered. */
    val forgetful = secret || options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0

    val keys = when (variation) {
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Layouts.Field.EMAIL
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI -> Layouts.Field.WEB
        else -> Layouts.Field.TEXT
    }

    /** Ordinary writing, where words can be suggested and corrected. */
    val prose = text && !secret && keys == Layouts.Field.TEXT && type and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0

    /** A search box or address bar: "weather in Cairo", not "Weather in Cairo." */
    val query = action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_GO || keys == Layouts.Field.WEB
}
