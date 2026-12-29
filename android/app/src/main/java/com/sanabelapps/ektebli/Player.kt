package com.sanabelapps.ektebli

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.getcapacitor.JSObject

/** Plays a note's recording for the page, and tells it where it is. Main thread only. */
class Player(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var id = ""
    private var ready = false
    private val tell = object : Runnable { override fun run() { send(); if (player?.isPlaying == true) main.postDelayed(this, 200) } }

    private fun send(playing: Boolean = player?.isPlaying == true) {
        val p = player?.takeIf { ready } ?: return
        Bus.send("playing", JSObject().put("id", id).put("playing", playing).put("at", p.currentPosition / 1000.0).put("length", p.duration.coerceAtLeast(0) / 1000.0))
    }

    fun play(note: String, at: Double?) {
        if (note != id || player == null) {
            stop()
            id = note
            val uri = Notes.of(ctx).sound(note) ?: throw java.io.IOException("no sound")
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(ctx, uri)
                setOnCompletionListener { send(false) }
                prepare()
            }
            ready = true
        }
        player?.let { p ->
            if (at != null) p.seekTo((at * 1000).toLong(), MediaPlayer.SEEK_CLOSEST)
            p.start()
            main.removeCallbacks(tell); main.post(tell)
        }
    }

    fun pause() { player?.takeIf { ready && it.isPlaying }?.pause(); send() }

    fun stop() {
        main.removeCallbacks(tell)
        player?.release()
        player = null
        ready = false
    }
}
