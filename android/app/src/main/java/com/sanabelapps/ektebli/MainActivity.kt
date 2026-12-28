package com.sanabelapps.ektebli

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import com.getcapacitor.BridgeActivity
import com.getcapacitor.JSObject
import kotlin.concurrent.thread

class MainActivity : BridgeActivity() {
    private var created = false

    override fun onCreate(state: Bundle?) {
        registerPlugin(EktebliPlugin::class.java)
        super.onCreate(state) // Capacitor calls onNewIntent in here with the launch intent, also when restoring
        created = true
        val again = state != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!again) shared(intent)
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
