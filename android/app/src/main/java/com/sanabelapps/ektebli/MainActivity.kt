package com.sanabelapps.ektebli

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.IntentCompat
import com.getcapacitor.BridgeActivity
import com.getcapacitor.JSObject
import kotlin.concurrent.thread

class MainActivity : BridgeActivity() {
    private var created = false

    /** The theme goes first: the colours of this window are settled in here. */
    override fun attachBaseContext(base: Context) {
        night(base)
        super.attachBaseContext(base)
    }

    override fun onCreate(state: Bundle?) {
        registerPlugin(EktebliPlugin::class.java)
        super.onCreate(state) // Capacitor calls onNewIntent in here with the launch intent, also when restoring
        created = true
        paint()
        val again = state != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!again) shared(intent)
    }

    /** The chosen theme for what Android draws around the page: the strips behind the system's bars. */
    fun night(ctx: Context = this) = AppCompatDelegate.setDefaultNightMode(when (Prefs(ctx).look) {
        "light" -> AppCompatDelegate.MODE_NIGHT_NO
        "dark" -> AppCompatDelegate.MODE_NIGHT_YES
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    })
    /** Under the page until it is drawn, and behind the system's bars: the window keeps the colour it was opened with. */
    private fun paint() {
        bridge.webView.setBackgroundColor(getColor(R.color.page))
        window.setBackgroundDrawable(ColorDrawable(getColor(R.color.page)))
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        paint()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (created) shared(intent)
    }

    /** "Share" from another app (a WhatsApp voice message, a recording...): transcribe it. */
    private fun shared(i: Intent) {
        if (i.getBooleanExtra("setup", false)) return Bus.send("setup", JSObject())
        val uris = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }
        // only files another app hands over, never a path into our own storage
        val safe = uris.filter { it.scheme == "content" && it.authority?.startsWith(packageName) != true }
        thread {
            for (u in safe) {
                val r = runCatching { TranscribeService.add(this, u, "auto") }
                Bus.send("shared", JSObject().put("id", r.getOrNull()?.id))
            }
        }
    }
}
