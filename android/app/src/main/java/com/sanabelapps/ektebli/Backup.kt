package com.sanabelapps.ektebli

import android.content.Context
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

    fun write(ctx: Context, to: OutputStream) = ZipOutputStream(to.buffered()).use { z ->
        fun put(name: String, from: InputStream) { z.putNextEntry(ZipEntry(name)); from.use { it.copyTo(z) }; z.closeEntry() }
        val pins = Clips(File(ctx.filesDir, "clips.bin")).list().filter { it.pinned }.map { it.text }
        val head = JSONObject().put("ektebli", 1).put("made", System.currentTimeMillis()).put("settings", Prefs(ctx).all()).put("pinned", JSONArray(pins))
        put(HEAD, head.toString().byteInputStream())
        for (f in Notes.of(ctx).files()) put("notes/${f.name}", f.inputStream())
        File(ctx.filesDir, "keyboard/words.tsv").let { if (it.exists()) put("words.tsv", it.inputStream()) }
        Prefs.photo(ctx).let { if (it.exists()) put("photo.jpg", it.inputStream()) }
    }

    /** Adds what is in the file to what is here; of a note that is in both, the newer stays. Gives how many notes came. */
    fun read(ctx: Context, from: InputStream): Int {
        val dir = File(ctx.cacheDir, "backup").apply { deleteRecursively(); mkdirs() }
        try {
            ZipInputStream(from.buffered()).use { z ->
                // only names we write ourselves: a zip can name files outside its folder
                while (true) {
                    val e = z.nextEntry ?: break
                    val name = when { e.name in setOf(HEAD, "words.tsv", "photo.jpg") -> e.name; NOTE.matches(e.name) -> e.name.substringAfter('/'); else -> continue }
                    File(dir, name).outputStream().use { z.copyTo(it) }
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
