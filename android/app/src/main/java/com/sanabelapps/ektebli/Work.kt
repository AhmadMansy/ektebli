package com.sanabelapps.ektebli

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.getcapacitor.JSObject
import com.sanabelapps.ektebli.Notes.State
import com.sanabelapps.ektebli.asr.AacFile
import com.sanabelapps.ektebli.asr.AudioDecoder
import com.sanabelapps.ektebli.asr.Dictation
import com.sanabelapps.ektebli.asr.Engine
import com.sanabelapps.ektebli.asr.Native
import com.sanabelapps.ektebli.kb.Heard
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

private const val CHANNEL = "work"

private fun notification(ctx: Context, title: String, text: String?, stop: Intent, progress: Int?): Notification {
    ctx.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    return NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle(title).setContentText(text)
        .setOngoing(true).setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), flags))
        .addAction(0, ctx.getString(R.string.stop), PendingIntent.getService(ctx, 1, stop, flags))
        .apply { if (progress != null) setProgress(100, progress, progress == 0) }.build()
}

private fun Service.wakeLock(name: String) = getSystemService(PowerManager::class.java)
    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ektebli:$name").apply { setReferenceCounted(false) }

/** The person's names and terms put right; slow the first time, when it reads the word list. */
private fun Context.heard(lang: String): Heard {
    val p = Prefs(this)
    val words = (applicationContext as App).words
    if (p.names.isNotEmpty()) words.load(lang, p.arabic)
    return Heard(p.names, p.on("fillers"), words::common)
}

/** Records a voice note; goes on with the screen off. */
class RecordService : Service(), Dictation.Listener {
    private lateinit var notes: Notes
    private val lock by lazy { wakeLock("record") }
    private var dictation: Dictation? = null
    private var note: Notes.Note? = null
    private var partial = ""
    private var base = "" // the note's text before this recording
    private var gap = "" // between that and what is said now
    private var from = 0L
    @Volatile private var sound: AacFile? = null
    private var pieceFrom = 0.0
    @Volatile private var heard = Heard(emptyList(), false)

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == STOP) { dictation?.stop() ?: stopSelf(); return START_NOT_STICKY }
        val stop = Intent(this, RecordService::class.java).setAction(STOP)
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, 1, notification(this, getString(R.string.recording), null, stop, null), type)
        if (dictation != null) return START_NOT_STICKY
        notes = Notes.of(this)
        val lang = i?.getStringExtra("lang") ?: Prefs(this).lang
        // go on with a note, or start one
        val old = i?.getStringExtra("id")?.let { id -> notes.update(id) { it.copy(state = State.WORKING, lang = lang) } }
        base = old?.let { notes.text(it.id) }.orEmpty()
        gap = if (base.isBlank()) "" else "\n\n"
        from = System.currentTimeMillis()
        val n = old ?: notes.create("voice", "", lang, State.WORKING)
        note = n
        current = n.id
        if (Prefs(this).on("audio")) sound = runCatching { AacFile(notes.recorded(n.id)) }.onFailure { Log.e("Ektebli", "sound", it) }.getOrNull()
        pieceFrom = sound?.seconds ?: 0.0
        thread { heard = heard(lang) }
        lock.acquire(6 * 3_600_000L)
        dictation = Dictation(this, lang, this).start()
        return START_NOT_STICKY
    }

    override fun onLevel(level: Float) = Bus.send("level", JSObject().put("level", level.toDouble()))

    override fun onSound(pcm: FloatArray, n: Int) {
        try { sound?.write(pcm, n) } catch (e: Exception) { Log.e("Ektebli", "sound", e); sound = null } // a full phone must not cost the text
    }

    override fun onMuted(muted: Boolean) = Bus.send("muted", JSObject().put("muted", muted))

    override fun onText(commit: String, partial: String) {
        this.partial = if (heard.idle) partial else heard.fix(partial)
        val id = note!!.id
        var add = if (heard.idle) commit else heard.fix(commit)
        if (add.isNotEmpty()) {
            if (gap.isNotEmpty()) { add = gap + add.trimStart(); gap = "" }
            val s = sound
            if (s == null) notes.append(id, add) else { notes.appendPiece(id, pieceFrom, s.seconds, add); pieceFrom = s.seconds }
        }
        Bus.send("live", JSObject().put("id", id).put("commit", add).put("partial", this.partial))
    }

    override fun onEnd(whole: String?, error: String?) = end(whole, error)

    private fun end(whole: String?, error: String?) {
        val n = note ?: return
        note = null
        dictation = null
        current = null
        sound?.close()
        sound = null
        if (!whole.isNullOrBlank()) notes.setText(n.id, (if (base.isBlank()) "" else "$base\n\n") + heard.fix(whole))
        val now = System.currentTimeMillis()
        val fresh = n.created >= from
        val empty = if (fresh) notes.preview(n.id).isBlank() else notes.text(n.id) == base
        if (empty && fresh) notes.delete(n.id)
        else notes.update(n.id) { it.copy(state = State.DONE, updated = if (empty) it.updated else now, seconds = n.seconds + if (empty) 0.0 else (now - from) / 1000.0) }
        Bus.send("recorded", JSObject().put("id", n.id).put("empty", empty).put("kept", !fresh).put("error", error))
        lock.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // killed by the system mid-sentence: keep the words on screen too
        note?.let {
            dictation?.cancel()
            if (partial.isNotEmpty()) notes.append(it.id, partial)
            end(null, null)
        }
        super.onDestroy()
    }

    companion object {
        const val STOP = "stop"
        /** The note being recorded. */
        @Volatile var current: String? = null
            private set
    }
}

/** Turns audio and video files into notes, one after the other. */
class TranscribeService : Service() {
    private class Job(val note: Notes.Note, val fd: AssetFileDescriptor, val temp: File?)

    private lateinit var notes: Notes
    private val lock by lazy { wakeLock("transcribe") }
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        notes = Notes.of(this)
        show(getString(R.string.transcribing), 0)
        if (i?.action == STOP) stopping = current
        if (worker == null) {
            lock.acquire(6 * 3_600_000L)
            worker = Thread(::work, "transcribe").apply { start() }
        }
        return START_NOT_STICKY
    }

    private fun show(title: String, percent: Int) {
        val type = when {
            Build.VERSION.SDK_INT >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        val stop = Intent(this, TranscribeService::class.java).setAction(STOP)
        val n = notification(this, title, if (percent > 0) "$percent%" else null, stop, percent)
        // not ServiceCompat: it drops the mediaProcessing type, and Android 15+ then refuses to start
        if (Build.VERSION.SDK_INT >= 29) startForeground(2, n, type) else startForeground(2, n)
    }

    /** Android's limit for this kind of service (6 hours a day): keep what is written. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        queue.forEach { stopped += it.note.id }
        stopping = current
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun work() {
        val cores = Native.pinThread()
        while (true) {
            val job = queue.poll() ?: break
            current = job.note.id
            var state = State.DONE
            var error: String? = null
            try {
                if (stopped.remove(job.note.id) || !transcribe(job, cores)) state = State.STOPPED
            } catch (e: AudioDecoder.NoAudio) {
                state = State.ERROR; error = "no-audio"
            } catch (e: Exception) {
                Log.e("Ektebli", "transcribe", e)
                state = State.ERROR; error = "unreadable"
            } finally {
                job.fd.close()
                job.temp?.delete()
            }
            if (state == State.DONE && notes.preview(job.note.id).isBlank()) { state = State.ERROR; error = "no-speech" }
            current = null
            stopping = null
            notes.update(job.note.id) { it.copy(state = state, error = error, updated = System.currentTimeMillis()) }
            Bus.send("job", JSObject().put("id", job.note.id).put("state", state.name).put("progress", 1))
        }
        main.post {
            worker = null
            if (queue.isNotEmpty()) {
                worker = Thread(::work, "transcribe").apply { start() }
            } else {
                lock.release()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    /** False when the user stopped it. */
    private fun transcribe(job: Job, cores: Int): Boolean {
        val id = job.note.id
        notes.update(id) { it.copy(state = State.WORKING) }
        val names = heard(job.note.lang.takeIf { it != "auto" } ?: Prefs(this).lang)
        var h = 0L
        var seconds = 0.0
        var heard = 0L
        var shown = 0L
        val head = ArrayList<FloatArray>() // the first minute, kept until the language is known
        var headSize = 0
        val go = { stopping != id }

        fun drain() {
            while (go()) {
                val p = (Native.fileNext(h) ?: return).split('\u0001', limit = 3)
                val text = if (names.idle) p[2] else names.fix(p[2])
                notes.appendPiece(id, p[0].toDouble(), p[1].toDouble(), text)
                val progress = if (seconds > 0) (p[1].toDouble() / seconds).coerceIn(0.0, 1.0) else 0.0
                Bus.send("job", JSObject().put("id", id).put("state", "WORKING").put("append", text).put("progress", progress))
                val now = System.currentTimeMillis()
                if (now - shown > 1500) {
                    shown = now
                    main.post { if (worker != null && current == id) show(job.note.title.ifEmpty { getString(R.string.transcribing) }, (progress * 100).toInt()) }
                }
            }
        }

        fun open() {
            var lang = job.note.lang
            if (lang == "auto") {
                val pcm = FloatArray(headSize)
                var at = 0
                for (x in head) { x.copyInto(pcm, at); at += x.size }
                val langs = Prefs(this).langs
                lang = (if (langs.size == 1) null else Engine.detect(this, pcm, pcm.size, langs)) ?: langs.first()
                notes.update(id) { it.copy(lang = lang) }
            }
            h = Engine.recording(this, lang, cores)
            for (x in head) Native.filePush(h, x, x.size)
            head.clear()
        }

        try {
            AudioDecoder.decode(job.fd.fileDescriptor, job.fd.startOffset, job.fd.length.let { if (it < 0) Long.MAX_VALUE shr 2 else it }, { s ->
                seconds = s
                notes.update(id) { it.copy(seconds = s) }
            }) { pcm ->
                heard += pcm.size
                if (h == 0L) {
                    head += pcm
                    headSize += pcm.size
                    if (headSize >= (if (job.note.lang == "auto") 60 else 1) * Engine.SAMPLE_RATE) { open(); drain() }
                } else {
                    Native.filePush(h, pcm, pcm.size)
                    drain()
                }
                go()
            }
            if (!go()) return false
            if (h == 0L) open()
            Native.filePush(h, FloatArray(0), -1)
            drain()
            if (seconds == 0.0) notes.update(id) { it.copy(seconds = heard.toDouble() / Engine.SAMPLE_RATE) }
            return go()
        } finally {
            Native.fileFree(h)
        }
    }

    companion object {
        private const val STOP = "stop"
        private val queue = ConcurrentLinkedQueue<Job>()
        private val stopped = java.util.Collections.synchronizedSet(HashSet<String>())
        @Volatile private var current: String? = null
        @Volatile private var stopping: String? = null

        fun cancel(id: String) { if (current == id) stopping = id else stopped += id }

        /**
         * Queues a file; call off the main thread while the app is on screen. The file is opened here, while we have
         * the right to read it (a shared file's permission ends with the activity).
         */
        fun add(ctx: Context, uri: Uri, lang: String): Notes.Note {
            // a file chosen here may be read again later, to listen to it; one shared by an app may not
            val again = runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
            var fd = ctx.contentResolver.openAssetFileDescriptor(uri, "r") ?: throw java.io.IOException("cannot open")
            var temp: File? = null
            val seekable = runCatching { Os.lseek(fd.fileDescriptor, 0, OsConstants.SEEK_CUR) }.isSuccess
            if (!seekable) { // a stream from another app: the decoder needs to seek
                temp = File.createTempFile("in", null, ctx.cacheDir)
                fd.createInputStream().use { i -> temp.outputStream().use { i.copyTo(it) } }
                fd = AssetFileDescriptor(ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY), 0, temp.length())
            }
            val notes = Notes.of(ctx)
            var note = notes.create("file", name(ctx, uri), lang, State.QUEUED)
            if (again) note = notes.update(note.id) { it.copy(source = uri.toString()) } ?: note
            else if (Prefs(ctx).on("audio")) runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { i -> notes.media(note.id).outputStream().use { i.copyTo(it) } }
            }.onFailure { notes.media(note.id).delete() } // no room for it
            queue += Job(note, fd, temp)
            ctx.startForegroundService(Intent(ctx, TranscribeService::class.java))
            return note
        }

        private fun name(ctx: Context, uri: Uri): String {
            val n = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull() ?: uri.lastPathSegment.orEmpty()
            return n.substringAfterLast('/').substringBeforeLast('.')
        }
    }
}
