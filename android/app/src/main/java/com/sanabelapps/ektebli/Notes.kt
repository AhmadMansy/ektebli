package com.sanabelapps.ektebli

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Notes as plain files: `<id>.json` (title, dates, state), `<id>.txt` (the text) and, for transcribed files,
 * `<id>.tsv` (start, end, text of each piece, for subtitles and for listening). The sound, when it is kept, is
 * `<id>.aac` (recorded) or `<id>.media` (a copy of a shared file). Files and not a database, because the text of an
 * audiobook is larger than a SQLite cursor window, and appending keeps what is written if the app is killed.
 */
class Notes private constructor(private val app: Context, private val dir: File) {
    enum class State { QUEUED, WORKING, DONE, STOPPED, ERROR }

    data class Note(
        val id: String,
        val kind: String, // "voice", "file" or "text"
        val title: String,
        val lang: String,
        val state: State,
        val created: Long,
        val updated: Long,
        val seconds: Double = 0.0,
        val error: String? = null,
        val pinned: Boolean = false,
        val tags: List<String> = emptyList(),
        /** When it was thrown away; it is really deleted a little later. 0: it wasn't. */
        val deleted: Long = 0,
        /** The chosen file, which we may go on reading. */
        val source: String? = null,
    )

    private fun f(id: String, ext: String): File {
        require(id.matches(Regex("[0-9]+"))) { "bad id" }
        return File(dir, "$id.$ext")
    }

    @Synchronized
    fun create(kind: String, title: String, lang: String, state: State): Note {
        val now = System.currentTimeMillis()
        var id = now
        while (f("$id", "json").exists()) id++
        return Note("$id", kind, title, lang, state, now, now).also(::put)
    }

    @Synchronized
    fun put(n: Note) {
        val j = JSONObject().put("kind", n.kind).put("title", n.title).put("lang", n.lang).put("state", n.state.name)
            .put("created", n.created).put("updated", n.updated).put("seconds", n.seconds).putOpt("error", n.error)
            .put("pinned", n.pinned).put("tags", JSONArray(n.tags)).put("deleted", n.deleted).putOpt("source", n.source)
        write(f(n.id, "json"), j.toString())
    }

    @Synchronized
    fun get(id: String): Note? {
        val file = f(id, "json")
        if (!file.exists()) return null
        return read(id, file)
    }

    private fun read(id: String, file: File): Note {
        val j = JSONObject(String(AtomicFile(file).readFully()))
        return Note(
            id, j.getString("kind"), j.getString("title"), j.getString("lang"), State.valueOf(j.getString("state")),
            j.getLong("created"), j.getLong("updated"), j.getDouble("seconds"), j.optString("error").ifEmpty { null },
            j.optBoolean("pinned"), j.optJSONArray("tags")?.let { a -> List(a.length(), a::getString) }.orEmpty(), j.optLong("deleted"), j.optString("source").ifEmpty { null },
        )
    }

    /** Changes a note if it still exists (it can be deleted while being written). */
    @Synchronized
    fun update(id: String, change: (Note) -> Note): Note? = get(id)?.let(change)?.also(::put)

    /** Pinned ones first, then the newest; with [query], those whose title, text or tags have it. */
    fun list(query: String = "", tag: String = ""): List<Note> {
        val q = fold(query.trim())
        purge()
        return dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { runCatching { get(it.nameWithoutExtension) }.getOrNull() }
            .filter { it.deleted == 0L && (tag.isEmpty() || tag in it.tags) }
            .filter { q.isEmpty() || it.tags.any { t -> fold(t).contains(q) } || fold(it.title).contains(q) || fold(text(it.id)).contains(q) }
            .sortedWith(compareBy<Note> { !it.pinned }.thenByDescending { it.created })
    }

    fun text(id: String): String = f(id, "txt").let { if (it.exists()) it.readText() else "" }

    fun preview(id: String): String = f(id, "txt").let { file ->
        if (!file.exists()) "" else file.reader().use { r ->
            val b = CharArray(160)
            String(b, 0, r.read(b).coerceAtLeast(0))
        }
    }

    @Synchronized
    fun setText(id: String, text: String) { if (f(id, "json").exists()) write(f(id, "txt"), text) }

    @Synchronized
    fun append(id: String, text: String) { if (f(id, "json").exists()) f(id, "txt").appendText(text) }

    @Synchronized
    fun appendPiece(id: String, start: Double, end: Double, text: String) {
        if (!f(id, "json").exists()) return
        append(id, text)
        f(id, "tsv").appendText("$start\t$end\t${text.replace(Regex("\\s+"), " ").trim()}\n")
    }

    fun hasSubtitles(id: String) = f(id, "tsv").exists()

    fun srt(id: String): String = toSrt(pieces(id))
    fun vtt(id: String): String = "WEBVTT\n\n" + toSrt(pieces(id)).replace(Regex("(\\d\\d:\\d\\d:\\d\\d),(\\d{3})"), "$1.$2")

    @Synchronized
    fun delete(id: String) {
        get(id)?.source?.let { s -> runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(s), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        for (e in PARTS) AtomicFile(f(id, e)).delete()
    }

    /** Really deletes what was thrown away long enough ago that no "undo" is on the screen. */
    private fun purge() = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
        .mapNotNull { runCatching { get(it.nameWithoutExtension) }.getOrNull() }
        .filter { it.deleted > 0 && System.currentTimeMillis() - it.deleted > 60_000 }.forEach { delete(it.id) }

    fun recorded(id: String) = f(id, "aac")
    fun media(id: String) = f(id, "media")

    /** What to play for this note. */
    fun sound(id: String): Uri? = recorded(id).takeIf { it.length() > 0 }?.let(Uri::fromFile) ?: media(id).takeIf { it.exists() }?.let(Uri::fromFile)
        ?: get(id)?.source?.let(Uri::parse)?.takeIf { u -> runCatching { app.contentResolver.openFileDescriptor(u, "r")?.use { true } }.getOrNull() == true }

    /** Bytes the sound takes in our storage. */
    fun soundSize(id: String) = recorded(id).length() + media(id).length()

    @Synchronized
    fun dropSound(id: String) { recorded(id).delete(); media(id).delete() }

    fun pieces(id: String): List<String> = f(id, "tsv").let { if (it.exists()) it.readLines() else emptyList() }

    /** Every file worth a backup. */
    fun files(): List<File> = list().filter { it.state != State.QUEUED && it.state != State.WORKING }.flatMap { n -> PARTS.map { f(n.id, it) } }.filter { it.exists() }

    /** Takes in the notes of a backup from [from]. */
    @Synchronized
    fun take(from: File): Int {
        var n = 0
        for (j in from.listFiles { f -> f.name.endsWith(".json") && f.name[0].isDigit() }.orEmpty()) {
            val id = j.nameWithoutExtension
            val theirs = runCatching { read(id, j) }.getOrNull() ?: continue
            val mine = get(id)
            if (mine != null && mine.deleted == 0L && mine.updated >= theirs.updated) continue
            if (mine != null) delete(id)
            for (e in PARTS) if (e != "json") File(from, "$id.$e").let { if (it.exists()) it.copyTo(f(id, e), true) }
            put(theirs.copy(deleted = 0, source = null, state = if (theirs.state == State.QUEUED || theirs.state == State.WORKING) State.STOPPED else theirs.state)) // the file it came from is on the other phone
            n++
        }
        return n
    }

    /** Work that was cut off when the app was killed. Call once, before any job starts. */
    fun markInterrupted() = list().filter { it.state == State.QUEUED || it.state == State.WORKING }
        .forEach { put(it.copy(state = State.STOPPED)) }

    private fun write(file: File, s: String) {
        val a = AtomicFile(file)
        val o = a.startWrite()
        try {
            o.write(s.toByteArray())
            a.finishWrite(o)
        } catch (e: Exception) {
            a.failWrite(o)
            throw e
        }
    }

    companion object {
        private val PARTS = listOf("json", "txt", "tsv", "aac", "media")
        @Volatile private var one: Notes? = null
        fun of(ctx: Context): Notes = one ?: synchronized(this) {
            one ?: Notes(ctx.applicationContext, File(ctx.applicationContext.filesDir, "notes").apply { mkdirs() }).also { it.markInterrupted(); one = it }
        }

        /** Search form: no diacritics or tatweel, one alef, one ya, ha for ta marbuta. */
        fun fold(s: String): String = buildString(s.length) {
            for (c in s.lowercase(Locale.ROOT)) when (c) {
                in '\u064B'..'\u0652', '\u0670', '\u0640' -> {}
                'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                'ى' -> append('ي')
                'ة' -> append('ه')
                else -> append(c)
            }
        }

        fun toSrt(rows: List<String>): String = buildString {
            var n = 0
            for (row in rows) {
                val p = row.split('\t', limit = 3)
                if (p.size < 3 || p[2].isEmpty()) continue
                append(++n).append('\n').append(time(p[0].toDouble())).append(" --> ").append(time(p[1].toDouble()))
                    .append('\n').append(p[2]).append("\n\n")
            }
        }

        private fun time(s: Double): String {
            val ms = (s * 1000).toLong()
            return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
        }
    }
}
