package com.sanabelapps.ektebli

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.ActivityResult
import androidx.core.content.FileProvider
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.PermissionState
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import com.sanabelapps.ektebli.kb.Act
import com.sanabelapps.ektebli.kb.Layouts
import java.io.File
import kotlin.concurrent.thread

/** What the web page can ask of the phone. See src/native.ts for the types. */
@CapacitorPlugin(
    name = "Ektebli",
    permissions = [
        Permission(alias = "mic", strings = [Manifest.permission.RECORD_AUDIO]),
        Permission(alias = "notify", strings = [Manifest.permission.POST_NOTIFICATIONS]),
    ],
)
class EktebliPlugin : Plugin() {
    private val notes get() = Notes.of(context)
    private val prefs get() = Prefs(context)
    private val player by lazy { Player(context) }

    // "shared" and "setup" can come before the page listens
    override fun load() { Bus.sink = { e, d -> notifyListeners(e, d, e == "shared" || e == "setup") } }

    override fun handleOnDestroy() { Bus.sink = null; player.stop() }

    private fun meta(n: Notes.Note) = JSObject().put("id", n.id).put("kind", n.kind).put("title", n.title).put("lang", n.lang)
        .put("state", n.state.name).put("created", n.created).put("seconds", n.seconds).put("error", n.error)
        .put("pinned", n.pinned).put("tags", JSArray(n.tags))

    @PluginMethod
    fun list(call: PluginCall) {
        val a = JSArray()
        for (n in notes.list(call.getString("query").orEmpty(), call.getString("tag").orEmpty())) a.put(meta(n).put("preview", notes.preview(n.id)))
        call.resolve(JSObject().put("notes", a).put("tags", JSArray(notes.list().flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key })))
    }

    @PluginMethod
    fun get(call: PluginCall) {
        val n = notes.get(call.getString("id")!!) ?: return call.reject("gone")
        call.resolve(meta(n).put("text", notes.text(n.id)).put("subtitles", notes.hasSubtitles(n.id))
            .put("sound", notes.sound(n.id) != null).put("soundSize", notes.soundSize(n.id)))
    }

    @PluginMethod
    fun save(call: PluginCall) {
        val id = call.getString("id") ?: notes.create("text", "", prefs.lang, Notes.State.DONE).id
        call.getString("text")?.let { notes.setText(id, it) }
        val write = call.getString("title") != null || call.getString("text") != null
        notes.update(id) { it.copy(title = call.getString("title") ?: it.title, pinned = call.getBoolean("pinned") ?: it.pinned,
            tags = call.getArray("tags")?.toList<String>()?.map(String::trim)?.filter(String::isNotEmpty)?.distinct() ?: it.tags, updated = if (write) System.currentTimeMillis() else it.updated) }
        call.resolve(JSObject().put("id", id))
    }

    @PluginMethod
    fun remove(call: PluginCall) {
        val id = call.getString("id")!!
        // for good at once when nothing is in it, else after a minute: until then "undo" brings it back
        val now = notes.preview(id).isBlank() && notes.get(id)?.title.isNullOrBlank()
        TranscribeService.cancel(id)
        activity.runOnUiThread { player.stop() }
        if (now) notes.delete(id) else notes.update(id) { it.copy(deleted = System.currentTimeMillis()) }
        call.resolve()
    }

    @PluginMethod
    fun restore(call: PluginCall) { notes.update(call.getString("id")!!) { it.copy(deleted = 0) }; call.resolve() }

    @PluginMethod
    fun look(call: PluginCall) {
        prefs.look = call.getString("theme") ?: "auto"
        activity.runOnUiThread { (activity as MainActivity).night(); call.resolve() }
    }

    // ---- listening

    @PluginMethod
    fun pieces(call: PluginCall) {
        val a = JSArray()
        for (l in notes.pieces(call.getString("id")!!)) l.split('\t', limit = 3).let { if (it.size == 3 && it[2].isNotBlank()) a.put(JSArray().put(it[0].toDouble()).put(it[1].toDouble()).put(it[2])) }
        call.resolve(JSObject().put("pieces", a))
    }

    @PluginMethod
    fun play(call: PluginCall) = activity.runOnUiThread {
        try { player.play(call.getString("id")!!, call.getDouble("at")); call.resolve() } catch (e: Exception) { player.stop(); call.reject("no-sound") }
    }

    @PluginMethod
    fun pause(call: PluginCall) { activity.runOnUiThread { if (call.getBoolean("stop", false) == true) player.stop() else player.pause(); call.resolve() } }

    @PluginMethod
    fun dropSound(call: PluginCall) { activity.runOnUiThread(player::stop); notes.dropSound(call.getString("id")!!); call.resolve() }

    // ---- backup

    @PluginMethod
    fun backup(call: PluginCall) = open(call, Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").putExtra(Intent.EXTRA_TITLE, "ektebli-${java.time.LocalDate.now()}.zip"), "backupTo")

    @PluginMethod
    fun restoreBackup(call: PluginCall) = open(call, Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")), "backupFrom")

    /** A picture to lie behind the keys. */
    @PluginMethod
    fun pickPhoto(call: PluginCall) = open(call, Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*"), "photoPicked")

    private fun open(call: PluginCall, i: Intent, back: String) {
        try { startActivityForResult(call, i.addCategory(Intent.CATEGORY_OPENABLE), back) } catch (e: ActivityNotFoundException) { call.reject("no-picker") }
    }

    /** Runs [work] with the chosen file, off the main thread; no file: nothing was done. */
    private fun chosen(call: PluginCall?, r: ActivityResult, work: (Uri) -> JSObject) {
        if (call == null) return
        val uri = r.data?.data?.takeIf { r.resultCode == Activity.RESULT_OK } ?: return call.resolve(JSObject().put("done", false))
        thread { try { call.resolve(work(uri).put("done", true)) } catch (e: Exception) { android.util.Log.e("Ektebli", "file", e); call.reject("failed") } }
    }

    @ActivityCallback
    private fun backupTo(call: PluginCall?, r: ActivityResult) = chosen(call, r) { u ->
        val missing = try { Backup.write(context, context.contentResolver.openOutputStream(u, "wt")!!) } catch (e: Exception) {
            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, u) } // half a backup is worse than none
            throw e
        }
        JSObject().put("missing", missing)
    }

    @ActivityCallback
    private fun backupFrom(call: PluginCall?, r: ActivityResult) = chosen(call, r) { u -> JSObject().put("notes", Backup.read(context, context.contentResolver.openInputStream(u)!!)) }

    @ActivityCallback
    private fun photoPicked(call: PluginCall?, r: ActivityResult) = chosen(call, r) { u ->
        val read = { o: BitmapFactory.Options -> context.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) } }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { read(it) }
        val o = BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit((minOf(size.outWidth, size.outHeight) / 1000).coerceAtLeast(1)) }
        val b = read(o) ?: throw java.io.IOException("not a picture")
        Prefs.photo(context).apply { parentFile?.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        prefs.photo = System.currentTimeMillis()
        prefs.theme = "photo"
        JSObject()
    }

    /** Android has no public way in to this page; most phones have it under this name. */
    @PluginMethod
    fun spellSettings(call: PluginCall) {
        try { activity.startActivity(Intent().setClassName("com.android.settings", "com.android.settings.Settings\$SpellCheckersSettingsActivity")) }
        catch (e: Exception) { activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        call.resolve()
    }

    /** format: "text" (into a chat), or a file: "txt", "docx", "pdf", "srt", "vtt" or "sound". */
    @PluginMethod
    fun share(call: PluginCall) {
        thread { try { send(call) } catch (e: Exception) { android.util.Log.e("Ektebli", "share", e); call.reject("failed") } } // a book takes a while
    }

    private fun send(call: PluginCall) {
        val n = notes.get(call.getString("id")!!) ?: return call.reject("gone")
        val format = call.getString("format", "text")!!
        val body = when (format) { "srt" -> notes.srt(n.id); "vtt" -> notes.vtt(n.id); else -> notes.text(n.id) }
        val title = if (format == "srt" || format == "vtt") "" else n.title
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString("\n\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        // Android refuses intents near 1 MB: a book always goes as a file
        if (format == "text" && text.length < 60_000) {
            send.putExtra(Intent.EXTRA_TEXT, text)
        } else {
            val sound = notes.recorded(n.id).takeIf { format == "sound" }
            val ext = if (sound != null) "aac" else if (format == "text") "txt" else format
            send.type = TYPES[ext] ?: "text/plain"
            val name = n.title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(60).ifEmpty { "ektebli-${n.id}" }
            val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
            val file = File(dir, "$name.$ext").also { if (sound != null) sound.copyTo(it) else Export.write(ext, title, body, it) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(null, uri)
        }
        activity.runOnUiThread { activity.startActivity(Intent.createChooser(send, null)); call.resolve() }
    }

    @PluginMethod
    fun record(call: PluginCall) {
        if (getPermissionState("mic") != PermissionState.GRANTED) return requestPermissionForAlias("mic", call, "micAnswer")
        val lang = call.getString("lang") ?: prefs.lang
        prefs.lang = lang
        context.startForegroundService(Intent(context, RecordService::class.java).putExtra("lang", lang).putExtra("id", call.getString("id")))
        activity.runOnUiThread(player::stop) // or it would hear itself
        call.resolve()
    }

    @PermissionCallback
    private fun micAnswer(call: PluginCall) {
        if (getPermissionState("mic") != PermissionState.GRANTED) return call.reject("no-mic", "no-mic")
        if (call.methodName == "record") record(call) else call.resolve()
    }

    @PluginMethod
    fun stopRecording(call: PluginCall) {
        if (RecordService.current != null) context.startService(Intent(context, RecordService::class.java).setAction(RecordService.STOP))
        call.resolve()
    }

    @PluginMethod
    fun allowMic(call: PluginCall) {
        if (getPermissionState("mic") == PermissionState.GRANTED) call.resolve() else requestPermissionForAlias("mic", call, "micAnswer")
    }

    /** Choose audio or video files. Asks for notifications first: that is where the progress shows. */
    @PluginMethod
    fun pick(call: PluginCall) {
        val state = getPermissionState("notify")
        if (Build.VERSION.SDK_INT >= 33 && (state == PermissionState.PROMPT || state == PermissionState.PROMPT_WITH_RATIONALE)) {
            return requestPermissionForAlias("notify", call, "openPicker")
        }
        openPicker(call)
    }

    @PermissionCallback
    private fun openPicker(call: PluginCall) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*", "application/ogg"))
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try {
            startActivityForResult(call, i, "picked")
        } catch (e: ActivityNotFoundException) {
            call.reject("no-picker")
        }
    }

    @ActivityCallback
    private fun picked(call: PluginCall?, r: ActivityResult) {
        if (call == null) return
        val d = r.data
        val uris = ArrayList<Uri>()
        if (r.resultCode == Activity.RESULT_OK && d != null) {
            d.clipData?.let { c -> for (k in 0 until c.itemCount) uris += c.getItemAt(k).uri } ?: d.data?.let { uris += it }
        }
        val lang = call.getString("lang", "auto")!!
        thread {
            val ids = JSArray()
            var failed = 0
            for (u in uris) runCatching { TranscribeService.add(context, u, lang) }.onSuccess { ids.put(it.id) }.onFailure { failed++ }
            call.resolve(JSObject().put("ids", ids).put("failed", failed))
        }
    }

    @PluginMethod
    fun cancel(call: PluginCall) { TranscribeService.cancel(call.getString("id")!!); call.resolve() }

    @PluginMethod
    fun status(call: PluginCall) {
        val imm = context.getSystemService(InputMethodManager::class.java)
        val enabled = imm.enabledInputMethodList.any { it.packageName == context.packageName }
        val used = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        call.resolve(
            JSObject().put("mic", getPermissionState("mic") == PermissionState.GRANTED).put("keyboard", enabled)
                .put("active", used.startsWith(context.packageName + "/")).put("recording", RecordService.current)
                .put("lang", prefs.lang).put("langs", JSArray(prefs.langs)).put("version", BuildConfig.VERSION_NAME),
        )
    }

    @PluginMethod
    fun setLanguages(call: PluginCall) {
        call.getArray("langs")?.let { prefs.langs = it.toList<String>() }
        call.getString("lang")?.let { prefs.lang = it }
        call.resolve()
    }

    @PluginMethod
    fun keyboardOptions(call: PluginCall) {
        val switches = JSObject()
        for (k in Prefs.SWITCHES.keys) switches.put(k, prefs.on(k))
        val shortcuts = JSObject()
        for ((k, v) in prefs.shortcuts) shortcuts.put(k, v)
        // the letters as [label, width, 0 key | 1 other key | 2 empty], for the pictures in the settings
        val layouts = JSArray()
        for (id in Prefs.ARABIC) {
            val rows = JSArray()
            for (row in Layouts.letters(Layouts.Options("ar", true, prefs.on("eastern"), true, arabic = id)).rows.dropLast(1))
                rows.put(JSArray().apply { for (k in row) put(JSArray().put(if (k.act == null) k.label else "").put(k.weight.toDouble()).put(if (k.act == null) 0 else if (k.act == Act.GAP) 2 else 1)) })
            layouts.put(JSObject().put("id", id).put("rows", rows))
        }
        val phrases = JSArray()
        for ((name, items) in prefs.phrases) phrases.put(JSObject().put("name", name).put("items", JSArray(items)))
        call.resolve(JSObject().put("phrases", phrases).put("names", JSArray(prefs.names)).put("tools", JSArray(prefs.tools)).put("allTools", JSArray(Prefs.TOOLS)).put("mostTools", Prefs.MOST_TOOLS)
            .put("colors", JSArray(prefs.colors.map { "#%06x".format(it and 0xFFFFFF) })).put("photo", Prefs.photo(context).exists()).put("switches", switches).put("shortcuts", shortcuts).put("theme", prefs.theme).put("arabic", prefs.arabic).put("arabicLayouts", layouts).put("keypad", prefs.keypad)
            .put("keep", prefs.keep).put("hidden", JSArray(prefs.hidden)))
    }

    @PluginMethod
    fun setKeyboardOptions(call: PluginCall) {
        call.getObject("switches")?.let { o -> for (k in o.keys()) prefs.set(k, o.getBoolean(k)) }
        call.getObject("shortcuts")?.let { o -> prefs.shortcuts = o.keys().asSequence().associateWith { o.getString(it).orEmpty() } }
        call.getString("theme")?.let { prefs.theme = it }
        call.getString("arabic")?.let { prefs.arabic = it }
        call.getBoolean("keypad")?.let { prefs.keypad = it }
        call.getString("keep")?.let { prefs.keep = it }
        call.getArray("names")?.let { prefs.names = it.toList<String>() }
        call.getArray("tools")?.let { prefs.tools = it.toList<String>() }
        call.getArray("colors")?.let { a -> prefs.colors = a.toList<String>().map { it.removePrefix("#").toInt(16) or (0xFF shl 24) } }
        call.getArray("phrases")?.let { a -> prefs.phrases = List(a.length()) { i -> a.getJSONObject(i).let { o -> o.getString("name") to o.getJSONArray("items").let { t -> List(t.length(), t::getString) } } } }
        call.getArray("hidden")?.let { prefs.hidden = it.toList<String>().toSet() }
        call.resolve()
    }

    @PluginMethod
    fun forgetWords(call: PluginCall) {
        File(context.filesDir, "keyboard/words.tsv").delete()
        File(context.filesDir, "keyboard/thumb.tsv").delete()
        prefs.forget = true
        call.resolve()
    }

    @PluginMethod
    fun keyboardSettings(call: PluginCall) { activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); call.resolve() }

    @PluginMethod
    fun appSettings(call: PluginCall) {
        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        call.resolve()
    }

    @PluginMethod
    fun chooseKeyboard(call: PluginCall) {
        activity.runOnUiThread { context.getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
        call.resolve()
    }

    private companion object {
        val TYPES = mapOf("docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "pdf" to "application/pdf", "srt" to "application/x-subrip", "vtt" to "text/vtt", "aac" to "audio/aac")
    }
}
