package com.sanabelapps.ektebli.asr

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.sanabelapps.ektebli.BuildConfig
import java.io.Closeable
import java.io.File
import kotlin.math.min
import kotlin.math.sqrt

/** Microphone to text, live. Callbacks come on the main thread; none after [cancel]. */
class Dictation(context: Context, private val lang: String, private val listener: Listener) {
    interface Listener {
        /** Loudness 0..1, ten times a second. */
        fun onLevel(level: Float)
        /** [commit]: final text to append. [partial]: text that may still change, replaces the last one. */
        fun onText(commit: String, partial: String)
        /** The last call. [whole]: all of the text again in paragraphs (long dictations). */
        fun onEnd(whole: String?, error: String?)
        /** The microphone is open but Android sends pure silence, as it does while another app holds it; or no longer. */
        fun onMuted(muted: Boolean) {}
        /** The sound itself, on the recording thread. */
        fun onSound(pcm: FloatArray, n: Int) {}
    }

    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var stopping = false
    @Volatile private var cancelled = false

    fun start() = apply { Thread(::run, "dictation").start() }

    /** Finishes the last sentence, then [Listener.onEnd]. */
    fun stop() { stopping = true }

    /** Ends at once and drops what isn't final. */
    fun cancel() { cancelled = true; stopping = true }

    private fun post(f: Listener.() -> Unit) = main.post { if (!cancelled) listener.f() }

    private fun run() {
        var live = 0L
        var whole: String? = null
        var error: String? = null
        try {
            // the microphone first: it buffers while the model loads, so the first words are not lost
            var mic = openMic(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            try {
                live = Engine.live(ctx, lang, Native.pinThread())
                val buf = FloatArray(Engine.SAMPLE_RATE / 10)
                var silent = 0
                var again = mic.real
                while (!stopping) {
                    val n = mic.read(buf)
                    if (n <= 0) continue
                    // a real microphone always has some noise: exact zeros mean that Android muted us
                    val mute = mic.muted || (0 until n).all { buf[it] == 0f }
                    if (!mute && silent >= MUTED) post { onMuted(false) }
                    silent = if (mute) silent + n else 0
                    if (!mute) again = mic.real // a recorder that starts later gets its own answer
                    if (silent >= MUTED && silent - n < MUTED) {
                        Log.w("Ektebli", "microphone muted by Android (source ${mic.source})")
                        if (again) { // the one that opens it last goes first, and another way in may not be blocked
                            again = false
                            silent = 0
                            mic.close()
                            mic = openMic(if (Build.VERSION.SDK_INT == 29) MediaRecorder.AudioSource.CAMCORDER else MediaRecorder.AudioSource.MIC)
                            continue
                        }
                        post { onMuted(true) }
                    }
                    hear(live, buf, n)
                }
                while (!cancelled) {
                    val n = mic.rest(buf)
                    if (n <= 0) break
                    hear(live, buf, n)
                }
            } finally {
                mic.close()
            }
            if (!cancelled) whole = emit(Native.liveFinish(live))
        } catch (e: Exception) {
            Log.e("Ektebli", "dictation", e)
            error = e.message ?: e.javaClass.simpleName
        } finally {
            Native.liveFree(live)
        }
        post { onEnd(whole, error) }
    }

    private fun hear(live: Long, buf: FloatArray, n: Int) {
        var sum = 0f
        for (i in 0 until n) sum += buf[i] * buf[i]
        val level = min(1f, sqrt(sum / n) * 8f)
        post { onLevel(level) }
        if (!cancelled) listener.onSound(buf, n)
        Native.livePush(live, buf, n)?.let(::emit)
    }

    private fun emit(update: String): String? {
        val p = update.split('\u0001')
        post { onText(p[0], p[1]) }
        return p.getOrNull(2)
    }

    private interface Mic : Closeable {
        val real get() = true
        val source: Int
        val muted: Boolean
        /** Waits for audio. */
        fun read(buf: FloatArray): Int
        /** What is already recorded, without waiting; 0 at the end. */
        fun rest(buf: FloatArray): Int
    }

    @SuppressLint("MissingPermission") // asked by the callers; without it AudioRecord fails to initialize
    private fun openMic(source: Int): Mic {
        // Tests on the emulator: a 16 kHz s16 file instead of the microphone (debug builds only)
        val fake = File(ctx.filesDir, "fake-mic.raw")
        if (BuildConfig.DEBUG && fake.exists()) return FakeMic(fake)
        val format = AudioFormat.Builder().setSampleRate(Engine.SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()
        val rec = try {
            AudioRecord.Builder().setAudioSource(source).setAudioFormat(format)
                .setBufferSizeInBytes(Engine.SAMPLE_RATE * 4 * 10)
                // While the screen is recorded with sound, Android gives us silence: the recorder counts as the app in
                // front. A private recording goes before it. (Android 10 has no such switch: there CAMCORDER is private.)
                .apply { if (Build.VERSION.SDK_INT >= 30) setPrivacySensitive(true) }
                .build()
        } catch (e: UnsupportedOperationException) {
            throw IllegalStateException("Microphone unavailable", e)
        }
        rec.startRecording()
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            rec.release()
            throw IllegalStateException("Microphone is busy")
        }
        return object : Mic {
            override val source = source
            override val muted get() = Build.VERSION.SDK_INT >= 29 && rec.activeRecordingConfiguration?.isClientSilenced == true
            override fun read(buf: FloatArray) = rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                .also { check(it >= 0) { "Microphone error $it" } }
            override fun rest(buf: FloatArray) = rec.read(buf, 0, buf.size, AudioRecord.READ_NON_BLOCKING)
                .let { if (it < buf.size) 0 else it }
            override fun close() { runCatching { rec.stop() }; rec.release() }
        }
    }

    private companion object { const val MUTED = Engine.SAMPLE_RATE * 3 / 2 }

    private class FakeMic(f: File) : Mic {
        override val real get() = false
        override val source = -1
        override val muted = false
        private val pcm = f.readBytes()
        private var at = 0
        override fun read(buf: FloatArray): Int {
            Thread.sleep(100)
            for (i in buf.indices) {
                buf[i] = if (at + 1 < pcm.size) ((pcm[at + 1].toInt() shl 8) or (pcm[at].toInt() and 255)) / 32768f else 0f
                at += 2
            }
            return buf.size
        }
        override fun rest(buf: FloatArray) = 0
        override fun close() {}
    }
}
