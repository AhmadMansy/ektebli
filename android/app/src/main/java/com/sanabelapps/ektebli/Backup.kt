package com.sanabelapps.ektebli

import android.content.Context
import android.net.Uri
import com.sanabelapps.ektebli.kb.Clips
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Everything in one zip file: notes with their recordings, settings, shortcuts, ready messages, pinned texts, learned words. */
object Backup {
    private const val HEAD = "ektebli.json"
    private val NOTE = Regex("notes/([0-9]{1,20})\\.(json|txt|tsv|aac|media)")

    /** These are read into memory at once. */
    private const val MOST_JSON = 32L * 1024 * 1024

    /** Free space that a restore never touches, whatever the file claims to hold. */
    private const val SPARE = 100L * 1024 * 1024

    /** Gives how many notes went in without their sound: the file it is in was moved, deleted, or cannot be read. */
    fun write(ctx: Context, to: OutputStream): Int = ZipOutputStream(to.buffered()).use { z ->
        fun put(name: String, from: InputStream) { z.putNextEntry(ZipEntry(name)); from.use { it.copyTo(z) }; z.closeEntry() }
        val notes = Notes.of(ctx)
        var missing = 0
        val pins = Clips(File(ctx.filesDir, "clips.bin")).list().filter { it.pinned }.map { it.text }
        val head = JSONObject().put("ektebli", 1).put("made", System.currentTimeMillis()).put("settings", Prefs(ctx).all()).put("pinned", JSONArray(pins))
        put(HEAD, head.toString().byteInputStream())
        for (n in notes.list()) {
            if (n.state == Notes.State.QUEUED || n.state == Notes.State.WORKING) continue
            for (f in notes.files(n.id)) put("notes/${f.name}", f.inputStream())
            // a file chosen on this phone is only an address: another phone needs the sound itself
            if (n.source == null || notes.soundSize(n.id) > 0) continue
            val sound = runCatching { ctx.contentResolver.openInputStream(Uri.parse(n.source)) }.getOrNull()
            if (sound == null) { missing++; continue } // one lost file must not cost the whole backup
            z.putNextEntry(ZipEntry("notes/${n.id}.media"))
            sound.use { if (!pour(it, z)) missing++ }
            z.closeEntry()
        }
        File(ctx.filesDir, "keyboard/words.tsv").let { if (it.exists()) put("words.tsv", it.inputStream()) }
        Prefs.photo(ctx).let { if (it.exists()) put("photo.jpg", it.inputStream()) }
        missing
    }

    /** False if [from] broke off; a failure of [to] is thrown. */
    private fun pour(from: InputStream, to: OutputStream): Boolean {
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = try { from.read(buf) } catch (e: Exception) { return false }
            if (n < 0) return true
            to.write(buf, 0, n)
        }
    }

    /** Adds what is in the file to what is here; of a note that is in both, the newer stays. Gives how many notes came. */
    fun read(ctx: Context, from: InputStream): Int {
        val dir = File(ctx.cacheDir, "backup").apply { deleteRecursively(); mkdirs() }
        try {
            ZipInputStream(from.buffered()).use { z ->
                val buf = ByteArray(64 * 1024)
                // only names we write ourselves: a zip can name files outside its folder
                while (true) {
                    val e = z.nextEntry ?: break
                    val name = when { e.name in setOf(HEAD, "words.tsv", "photo.jpg") -> e.name; NOTE.matches(e.name) -> e.name.substringAfter('/'); else -> continue }
                    // a small zip can unpack to any size, and what it says about its sizes may be untrue: count
                    val most = if (name.endsWith(".json")) MOST_JSON else Long.MAX_VALUE
                    var size = 0L
                    File(dir, name).outputStream().use { out ->
                        while (true) {
                            val n = z.read(buf)
                            if (n < 0) break
                            size += n
                            if (size > most) throw IOException("$name is too large")
                            if (dir.usableSpace < SPARE + n) throw IOException("no room for the backup")
                            out.write(buf, 0, n)
                        }
                    }
                }
            }
            val head = File(dir, HEAD).takeIf { it.exists() }?.let { JSONObject(it.readText()) }
            if (head == null || head.optInt("ektebli") < 1) throw IOException("not a backup")
            val n = Notes.of(ctx).take(dir)
            val prefs = Prefs(ctx)
            head.optJSONObject("settings")?.let(prefs::restore)
            // the keyboard has these in its memory: it takes them in when it next opens
            val kb = File(ctx.filesDir, "keyboard").apply { mkdirs() }
            head.optJSONArray("pinned")?.takeIf { it.length() > 0 }?.let { File(ctx.filesDir, VoiceKeyboard.PINS).writeText(it.toString()) }
            File(dir, "words.tsv").let { if (it.exists()) it.copyTo(File(ctx.filesDir, Typing.RESTORED), true) }
            File(dir, "photo.jpg").let { if (it.exists()) { it.copyTo(File(kb, "photo.jpg"), true); prefs.photo = System.currentTimeMillis() } }
            return n
        } finally {
            dir.deleteRecursively()
        }
    }
}
