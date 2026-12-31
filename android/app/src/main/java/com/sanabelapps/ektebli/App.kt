package com.sanabelapps.ektebli

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.getcapacitor.JSObject
import com.sanabelapps.ektebli.asr.Engine
import com.sanabelapps.ektebli.kb.Suggest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class App : Application() {
    /** The words, shared by the keyboard and the spell checker, which live in one process. */
    val words by lazy { Suggest { assets.open("kb/$it").bufferedReader() } }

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

    /** The app's own theme (the keyboard has another): auto, light or dark. */
    var look: String
        get() = p.getString("look", null) ?: "auto"
        set(v) = edit { putString("look", v) }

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
    /** Twelve keys, with several letters each, for the other languages. */
    var keypad: Boolean
        get() = p.getBoolean("kb.keypad", false)
        set(v) = edit { putBoolean("kb.keypad", v) }
    /** The keys of the language in use are twelve. */
    val twelve get() = if (lang == "ar") arabic == "keypad" else keypad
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
    /** Percent of the normal size of the letters on the keys. */
    var letters: Int
        get() = p.getInt("kb.letters", 100)
        set(v) = edit { putInt("kb.letters", v.coerceIn(80, 140)) }
    /** Space between the keys, in thirds of the normal gap. */
    var gap: Int
        get() = p.getInt("kb.gap", 3)
        set(v) = edit { putInt("kb.gap", v.coerceIn(0, 9)) }
    /** The buttons of the bar, in order. The menu always ends it, or its tools would be out of reach. */
    var tools: List<String>
        get() = (p.getString("kb.tools", null)?.split(',')?.filter { it in TOOLS && it != "menu" }?.distinct()?.take(MOST_TOOLS) ?: USUAL_TOOLS) + "menu"
        set(v) = edit { putString("kb.tools", v.filter { it != "menu" }.joinToString(",")) }
    /** The person's own colours, for the "own" theme: the board and the accent. */
    var colors: List<Int>
        get() = p.getString("kb.colors", null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: listOf(0xFFF7D9C4.toInt(), 0xFFB3341F.toInt())
        set(v) = edit { putString("kb.colors", v.joinToString(",")) }
    /** Changes with every new picture behind the keys, so the keyboard knows to read it again. */
    var photo: Long
        get() = p.getLong("kb.photo", 0)
        set(v) = edit { putLong("kb.photo", v) }
    /** The keyboard floats over the app; where, as parts of the free space. */
    var floating: Boolean
        get() = p.getBoolean("kb.floating", false)
        set(v) = edit { putBoolean("kb.floating", v) }
    var floatAt: Pair<Float, Float>
        get() = p.getFloat("kb.floatX", 0.5f) to p.getFloat("kb.floatY", 0.8f)
        set(v) = edit { putFloat("kb.floatX", v.first.coerceIn(0f, 1f)); putFloat("kb.floatY", v.second.coerceIn(0f, 1f)) }
    /** Ready messages, in folders. */
    var phrases: List<Pair<String, List<String>>>
        get() = runCatching {
            val a = JSONArray(p.getString("kb.phrases", "[]")!!)
            List(a.length()) { i -> a.getJSONObject(i).let { o -> o.getString("name") to o.getJSONArray("items").let { t -> List(t.length(), t::getString) } } }
        }.getOrDefault(emptyList())
        set(v) = edit { putString("kb.phrases", JSONArray(v.map { (n, t) -> JSONObject().put("name", n).put("items", JSONArray(t)) }).toString()) }
    /** Names and terms that speech recognition should get right. */
    var names: List<String>
        get() = p.getString("names", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        set(v) = edit { putString("names", v.map { it.trim().replace('\n', ' ') }.filter { it.isNotEmpty() }.distinct().take(300).joinToString("\n")) }

    /** Everything, for a backup; [restore] takes it back. */
    fun all() = JSONObject().apply { for ((k, v) in p.all) if (k in PASSING) continue else put(k, if (v is Float) JSONObject().put("f", v.toDouble()) else if (v is Long) JSONObject().put("l", v) else v) }
    fun restore(o: JSONObject) = edit {
        for (k in o.keys()) if (k !in PASSING && (k.startsWith("kb.") || k in setOf("langs", "lang", "names"))) when (val v = o.get(k)) {
            is Boolean -> putBoolean(k, v)
            is Int -> putInt(k, v)
            is String -> putString(k, v)
            is JSONObject -> if (v.has("f")) putFloat(k, v.getDouble("f").toFloat()) else putLong(k, v.getLong("l"))
        }
    }

    /** The person asked for their learned words to be deleted; the keyboard does it when it next opens. */
    var forget: Boolean
        get() = p.getBoolean("kb.forget", false)
        set(v) = edit { putBoolean("kb.forget", v) }

    companion object {
        val ARABIC = listOf("ektebli", "windows", "asus", "android", "iphone", "wide", "phonetic", "azerty", "alphabet", "tablet", "keypad", "invented")
        val KEEP = mapOf("hour" to 3_600_000L, "day" to 86_400_000L, "always" to Long.MAX_VALUE)
        val THEMES = listOf("classic", "auto", "light", "dark", "black", "blend", "own", "photo")
        val TOOLS = listOf("emoji", "numpad", "control", "clips", "voice", "phrases", "text", "size", "language", "float", "undo", "menu")
        val USUAL_TOOLS = listOf("emoji", "numpad", "control", "clips", "voice")
        const val MOST_TOOLS = 7
        /** Not settings: they mean something only here and now. */
        private val PASSING = setOf("kb.forget", "kb.photo")
        /** The picture behind the keys. */
        fun photo(ctx: Context) = File(ctx.filesDir, "keyboard/photo.jpg")
        val SWITCHES = mapOf(
            "suggest" to true, "correct" to true, "glide" to true, "learn" to true, "clips" to true, "numberRow" to true, "eastern" to true,
            "capitals" to true, "period" to true, "preview" to true, "vibrate" to true, "sound" to false, "cursor" to true, "mixed" to true, "commands" to true,
            "keys" to false, "thumb" to true, "fillers" to false, "audio" to false, "split" to false,
        )
    }
}

/** Events from the services to the web page, while it is open. */
object Bus {
    @Volatile var sink: ((String, JSObject) -> Unit)? = null
    fun send(event: String, data: JSObject) { sink?.invoke(event, data) }
}
