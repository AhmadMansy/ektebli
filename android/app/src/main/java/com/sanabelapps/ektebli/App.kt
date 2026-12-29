package com.sanabelapps.ektebli

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.getcapacitor.JSObject
import com.sanabelapps.ektebli.asr.Engine
import org.json.JSONObject

class App : Application() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) Engine.release()
    }
}

/**
 * Settings shared by the app and the keyboard, which run in two processes. Each write first takes in what the
 * other process wrote, and is on disk when it returns; the keyboard calls [reload] whenever it opens.
 */
class Prefs(ctx: Context) {
    private val app = ctx.applicationContext
    private val p: SharedPreferences = reload()

    @Suppress("DEPRECATION") // it reloads a changed file, which is all that is needed here
    fun reload(): SharedPreferences = app.getSharedPreferences("ektebli", Context.MODE_MULTI_PROCESS)

    private fun edit(f: SharedPreferences.Editor.() -> Unit) { reload().edit().apply(f).commit() }

    /** The languages the user speaks, in the order the keyboard switches through. */
    var langs: List<String>
        get() = p.getString("langs", null)?.split(',')?.filter { it in Engine.languages }?.ifEmpty { null } ?: listOf("ar", "en")
        set(v) = edit { putString("langs", v.filter { it in Engine.languages }.ifEmpty { listOf("ar") }.joinToString(",")) }
    var lang: String
        get() = p.getString("lang", null)?.takeIf { it in langs } ?: langs.first()
        set(v) = edit { putString("lang", v) }

    // ---- the keyboard

    fun on(name: String) = p.getBoolean("kb.$name", SWITCHES.getValue(name))
    fun set(name: String, on: Boolean) { if (name in SWITCHES) edit { putBoolean("kb.$name", on) } }

    /** Percent of the normal key height. */
    var height: Int
        get() = p.getInt("kb.height", 100)
        set(v) = edit { putInt("kb.height", v.coerceIn(80, 140)) }
    /** -1: small, on the left. 0: full width. 1: small, on the right. */
    var hand: Int
        get() = p.getInt("kb.hand", 0)
        set(v) = edit { putInt("kb.hand", v) }
    var theme: String
        get() = p.getString("kb.theme", null)?.takeIf { it in THEMES } ?: "classic"
        set(v) = edit { putString("kb.theme", v) }
    /** The order of the Arabic letters: see Layouts. */
    var arabic: String
        get() = p.getString("kb.arabic", null)?.takeIf { it in ARABIC } ?: "ektebli"
        set(v) = edit { putString("kb.arabic", v) }
    var emoji: List<String>
        get() = p.getString("kb.emoji", null)?.split(' ')?.filter { it.isNotEmpty() }.orEmpty()
        set(v) = edit { putString("kb.emoji", v.take(48).joinToString(" ")) }
    /** Short text -> what it becomes, as a JSON object. */
    var shortcuts: Map<String, String>
        get() = runCatching { JSONObject(p.getString("kb.shortcuts", "{}")!!).let { o -> o.keys().asSequence().associateWith(o::getString) } }.getOrDefault(emptyMap())
        set(v) = edit { putString("kb.shortcuts", JSONObject(v).toString()) }

    /** Words never to suggest, in lower case. */
    var hidden: Set<String>
        get() = p.getString("kb.hidden", null)?.split('\n')?.filter { it.isNotEmpty() }?.toSet().orEmpty()
        set(v) = edit { putString("kb.hidden", v.joinToString("\n")) }
    /** Skin tone of emoji: 0 yellow, 1 light to 5 dark. */
    var tone: Int
        get() = p.getInt("kb.tone", 0)
        set(v) = edit { putInt("kb.tone", v.coerceIn(0, 5)) }
    /** How long copied texts are kept: see KEEP. */
    var keep: String
        get() = p.getString("kb.keep", null)?.takeIf { it in KEEP } ?: "always"
        set(v) = edit { putString("kb.keep", v) }
    val clipLife get() = KEEP.getValue(keep)

    /** The person asked for their learned words to be deleted; the keyboard does it when it next opens. */
    var forget: Boolean
        get() = p.getBoolean("kb.forget", false)
        set(v) = edit { putBoolean("kb.forget", v) }

    companion object {
        val ARABIC = listOf("ektebli", "windows", "asus", "tablet", "wide", "android", "invented")
        val KEEP = mapOf("hour" to 3_600_000L, "day" to 86_400_000L, "always" to Long.MAX_VALUE)
        val THEMES = listOf("classic", "auto", "light", "dark", "black")
        val SWITCHES = mapOf(
            "suggest" to true, "correct" to true, "glide" to true, "learn" to true, "clips" to true, "numberRow" to true, "eastern" to true,
            "capitals" to true, "period" to true, "preview" to true, "vibrate" to true, "sound" to false, "cursor" to true, "mixed" to true, "commands" to true,
        )
    }
}

/** Events from the services to the web page, while it is open. */
object Bus {
    @Volatile var sink: ((String, JSObject) -> Unit)? = null
    fun send(event: String, data: JSObject) { sink?.invoke(event, data) }
}
