package com.sanabelapps.ektebli

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.getcapacitor.JSObject
import com.sanabelapps.ektebli.asr.Engine

class App : Application() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) Engine.release()
    }
}

/** Settings shared by the app and the keyboard. */
class Prefs(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("ektebli", Context.MODE_PRIVATE)
    /** The languages the user speaks, in the order the keyboard switches through. */
    var langs: List<String>
        get() = p.getString("langs", null)?.split(',')?.filter { it in Engine.languages }?.ifEmpty { null } ?: listOf("ar", "en")
        set(v) = p.edit().putString("langs", v.filter { it in Engine.languages }.ifEmpty { listOf("ar") }.joinToString(",")).apply()
    var lang: String
        get() = p.getString("lang", null)?.takeIf { it in langs } ?: langs.first()
        set(v) = p.edit().putString("lang", v).apply()
}

/** Events from the services to the web page, while it is open. */
object Bus {
    @Volatile var sink: ((String, JSObject) -> Unit)? = null
    fun send(event: String, data: JSObject) { sink?.invoke(event, data) }
}
