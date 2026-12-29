package com.sanabelapps.ektebli

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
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

    // "shared" and "setup" can come before the page listens
    override fun load() { Bus.sink = { e, d -> notifyListeners(e, d, e == "shared" || e == "setup") } }

    override fun handleOnDestroy() { Bus.sink = null }

    private fun meta(n: Notes.Note) = JSObject().put("id", n.id).put("kind", n.kind).put("title", n.title).put("lang", n.lang)
        .put("state", n.state.name).put("created", n.created).put("seconds", n.seconds).put("error", n.error)

    @PluginMethod
    fun list(call: PluginCall) {
        val a = JSArray()
        for (n in notes.list(call.getString("query").orEmpty())) a.put(meta(n).put("preview", notes.preview(n.id)))
        call.resolve(JSObject().put("notes", a))
    }

    @PluginMethod
    fun get(call: PluginCall) {
        val n = notes.get(call.getString("id")!!) ?: return call.reject("gone")
        call.resolve(meta(n).put("text", notes.text(n.id)).put("subtitles", notes.hasSubtitles(n.id)))
    }

    @PluginMethod
    fun save(call: PluginCall) {
        val id = call.getString("id") ?: notes.create("text", "", prefs.lang, Notes.State.DONE).id
        call.getString("text")?.let { notes.setText(id, it) }
        notes.update(id) { it.copy(title = call.getString("title") ?: it.title, updated = System.currentTimeMillis()) }
        call.resolve(JSObject().put("id", id))
    }

    @PluginMethod
    fun remove(call: PluginCall) {
        val id = call.getString("id")!!
        TranscribeService.cancel(id)
        notes.delete(id)
        call.resolve()
    }

    /** format: "text" (into a chat), "txt" or "srt" (a file). */
    @PluginMethod
    fun share(call: PluginCall) {
        val n = notes.get(call.getString("id")!!) ?: return call.reject("gone")
        val format = call.getString("format", "text")!!
        val text = if (format == "srt") notes.srt(n.id) else listOf(n.title, notes.text(n.id)).filter { it.isNotBlank() }.joinToString("\n\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        // Android refuses intents near 1 MB: a book always goes as a file
        if (format == "text" && text.length < 60_000) {
            send.putExtra(Intent.EXTRA_TEXT, text)
        } else {
            val ext = if (format == "srt") "srt" else "txt"
            val name = n.title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(60).ifEmpty { "ektebli-${n.id}" }
            val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
            val file = File(dir, "$name.$ext").apply { writeText(text) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(null, uri)
        }
        activity.startActivity(Intent.createChooser(send, null))
        call.resolve()
    }

    @PluginMethod
    fun record(call: PluginCall) {
        if (getPermissionState("mic") != PermissionState.GRANTED) return requestPermissionForAlias("mic", call, "micAnswer")
        val lang = call.getString("lang") ?: prefs.lang
        prefs.lang = lang
        context.startForegroundService(Intent(context, RecordService::class.java).putExtra("lang", lang))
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
        call.resolve(JSObject().put("switches", switches).put("shortcuts", shortcuts).put("theme", prefs.theme).put("arabic", prefs.arabic).put("arabicLayouts", layouts)
            .put("keep", prefs.keep).put("hidden", JSArray(prefs.hidden)))
    }

    @PluginMethod
    fun setKeyboardOptions(call: PluginCall) {
        call.getObject("switches")?.let { o -> for (k in o.keys()) prefs.set(k, o.getBoolean(k)) }
        call.getObject("shortcuts")?.let { o -> prefs.shortcuts = o.keys().asSequence().associateWith { o.getString(it).orEmpty() } }
        call.getString("theme")?.let { prefs.theme = it }
        call.getString("arabic")?.let { prefs.arabic = it }
        call.getString("keep")?.let { prefs.keep = it }
        call.getArray("hidden")?.let { prefs.hidden = it.toList<String>().toSet() }
        call.resolve()
    }

    @PluginMethod
    fun forgetWords(call: PluginCall) {
        File(context.filesDir, "keyboard/words.tsv").delete()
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
}
