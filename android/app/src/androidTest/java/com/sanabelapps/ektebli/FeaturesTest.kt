package com.sanabelapps.ektebli

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeaturesTest : Fingers() {
    private fun put(t: String, from: Int = t.length, to: Int = from) {
        scenario!!.onActivity { it.field.setText(t); it.field.setSelection(from, to) }
        SystemClock.sleep(400)
    }
    private fun copy(t: String) { scenario!!.onActivity { it.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", t)) }; SystemClock.sleep(400) }
    /** Late suggestions take the place of the bar, so it is opened until the menu is there. */
    private fun tool(name: String) {
        wait("the menu") {
            if (seen("Keyboard settings") != null) return@wait true
            val next = if (seen("Menu") != null) "Menu" else "Tools"
            SystemClock.sleep(300) // a text copied by the test before may be about to cover it
            if ((seen("Menu") != null) == (next == "Menu")) finger(next)
            SystemClock.sleep(500)
            null
        }
        finger(name)
    }
    private fun shot(name: String) { SystemClock.sleep(500); sh("screencap -p /data/local/tmp/$name.png") }

    @Test
    fun aBigDeleteComesBack() {
        open()
        type("one two three")
        finger("Delete", dx = -(16 + 26 + 13) * density)
        becomes("One ")
        finger("Bring back: two three")
        becomes("One two three")
    }

    @Test
    fun sumsAreWorkedOut() {
        open()
        put("I paid 12+30=")
        finger("= 42")
        becomes("I paid 12+30=42")
        put("150*3")
        finger("= 450")
        becomes("450")
    }

    @Test
    fun todayIsOffered() {
        open()
        put("date")
        val year = java.time.LocalDate.now().year.toString()
        val n = wait("today's date") { all().firstOrNull { it.text?.endsWith(year) == true } }
        finger(n.text.toString())
        wait("the date in the field") { text().takeIf { year in it } }
    }

    @Test
    fun textToolsChangeAllOfIt() {
        open()
        put("رقم ١٢٣")
        tool("Text tools")
        finger("Digits: ١٢٣ → 123")
        becomes("رقم 123")
        finger("Undo")
        becomes("رقم ١٢٣")
        put("ذهب الولد إلى المدرسة")
        finger("Add tashkeel")
        val t = wait("tashkeel") { text().takeIf { '\u064e' in it } }
        assertEquals("ذهب الولد إلى المدرسة", t.filter { it !in '\u064b'..'\u0652' })
        shot("text")
        finger("Remove tashkeel")
        becomes("ذهب الولد إلى المدرسة")
    }

    @Test
    fun shiftChangesSelectedCapitals() {
        open()
        put("say hello now", 4, 9)
        finger("Capital letters")
        becomes("say Hello now")
        finger("Capital letters")
        becomes("say HELLO now")
    }

    @Test
    fun copiedTextsAreSearchedAndPicked() {
        open()
        copy("your code is 482913, valid for 5 minutes")
        finger("Paste: 482913")
        becomes("482913")
        copy("مواعيد العيادة")
        copy("something else")
        put("")
        if (seen("Copied texts") == null) finger("Tools")
        finger("Copied texts")
        shot("clips")
        finger("Search copied texts")
        type("code")
        finger("your code is 482913, valid for 5 minutes")
        becomes("your code is 482913, valid for 5 minutes")
    }

    @Test
    fun readyMessagesAndACustomBar() {
        Prefs(ctx).apply { phrases = listOf("Work" to listOf("Thank you for waiting."), "Home" to listOf("On my way {time}")); tools = listOf("phrases", "undo", "clips") }
        open()
        if (seen("Ready messages") == null) finger("Tools") // a copied text is in the bar
        finger("Ready messages")
        shot("phrases")
        finger("Thank you for waiting.")
        becomes("Thank you for waiting.")
        finger("Home")
        finger("On my way {time}")
        wait("the time") { text().takeIf { "On my way 1" in it || Regex("On my way \\d+:\\d\\d").containsMatchIn(it) } }
        assertEquals(null, seen("Emoji"))
    }

    @Test
    fun computerKeysReachTheApp() {
        Prefs(ctx).set("keys", true)
        open()
        put("some text")
        shot("computer")
        finger("Ctrl")
        type("a")
        SystemClock.sleep(200)
        type("x")
        wait("the text replaced") { if (text().equals("x", true)) true else null }
        Prefs(ctx).lang = "ar"
        open()
        put("some text")
        finger("Ctrl")
        type("ش") // the key of A
        SystemClock.sleep(200)
        type("م")
        becomes("م")
    }

    @Test
    fun floatingItLeavesTheAppItsSpace() {
        Prefs(ctx).floating = true
        open()
        type("hi")
        becomes("Hi")
        shot("floating")
        var h = 0
        scenario!!.onActivity { h = it.field.rootView.height - (it.field.parent as android.view.View).paddingBottom }
        val (_, before) = middle(key("Space"))
        val (x, y) = middle(key("Drag to move"))
        val t = SystemClock.uptimeMillis()
        touch(android.view.MotionEvent.ACTION_DOWN, t, x, y)
        for (i in 1..10) { touch(android.view.MotionEvent.ACTION_MOVE, t, x, y - i * 40f); SystemClock.sleep(15) }
        touch(android.view.MotionEvent.ACTION_UP, t, x, y - 400f)
        wait("a higher keyboard") { if (middle(key("Space")).second < before - 200) true else null }
        type("a")
        becomes("Hia")
        assertTrue("room $h", h > ctx.resources.displayMetrics.heightPixels * 3 / 4)
        finger("Back to the edge")
        wait("a docked keyboard") { if (seen("Drag to move") == null && seen("Space") != null) true else null }
        assertFalse(Prefs(ctx).floating)
    }

    @Test
    fun themesOfOnesOwn() {
        Prefs(ctx).apply { theme = "own"; colors = listOf(0xFF0B3D2E.toInt(), 0xFFFFC857.toInt()); letters = 130; gap = 5 }
        open(); shot("own")
        val b = android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888)
        for (y in 0 until 300) for (x in 0 until 400) b.setPixel(x, y, android.graphics.Color.rgb(x / 2, y / 2 + 60, 200 - x / 3))
        Prefs.photo(ctx).apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        Prefs(ctx).apply { theme = "photo"; photo = 1; letters = 100; gap = 3 }
        open(); shot("photo")
        Prefs(ctx).theme = "blend"
        open(); shot("blend")
        type("a")
        becomes("A")
        tool("Size and look"); shot("size")
    }

    @Test
    fun spellCheckerMarksOnlyMistakes() {
        sh("settings put secure spell_checker_enabled 1")
        sh("settings put secure selected_spell_checker com.sanabelapps.ektebli/.SpellCheck")
        SystemClock.sleep(500)
        open()
        val got = HashMap<Int, SuggestionsInfo>()
        val words = listOf("hello", "wrold", "Zorblax", "انشاءالله", "كتاب", "هيستنوك")
        var session: SpellCheckerSession? = null
        scenario!!.onActivity { a ->
            session = a.getSystemService(TextServicesManager::class.java).newSpellCheckerSession(null, Locale.ENGLISH, object : SpellCheckerSession.SpellCheckerSessionListener {
                override fun onGetSuggestions(r: Array<out SuggestionsInfo>?) { r?.forEach { got[it.sequence] = it } }
                override fun onGetSentenceSuggestions(r: Array<out SentenceSuggestionsInfo>?) { r?.forEach { s -> for (i in 0 until s.suggestionsCount) s.getSuggestionsInfoAt(i).let { got[it.sequence] = it } } }
            }, false)
        }
        assertTrue("a session", session != null)
        @Suppress("DEPRECATION")
        words.forEachIndexed { i, w -> session!!.getSuggestions(TextInfo(w, 7, i + 1), 3) }
        wait("answers") { if (got.size == words.size) true else null }
        val typo = got.filterValues { it.suggestionsAttributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO != 0 }.keys.map { words[it - 1] }
        assertEquals(listOf("wrold", "انشاءالله"), typo.sortedBy(words::indexOf))
        assertEquals("world", got[2]!!.getSuggestionAt(0))
        session!!.close()
        sh("settings delete secure selected_spell_checker")
    }

    @Test
    fun aRecordingIsKeptGoneOnWithAndBackedUp() {
        sh("pm grant com.sanabelapps.ektebli android.permission.RECORD_AUDIO")
        ins.context.assets.open("speech.raw").use { i -> File(ctx.filesDir, "fake-mic.raw").outputStream().use { i.copyTo(it) } }
        Prefs(ctx).set("audio", true)
        open()
        val notes = Notes.of(ctx)
        fun record(id: String?, ms: Long): String {
            scenario!!.onActivity { it.startForegroundService(Intent(it, RecordService::class.java).putExtra("lang", "en").putExtra("id", id)) }
            val now = wait("a recording") { RecordService.current }
            SystemClock.sleep(ms)
            scenario!!.onActivity { it.startService(Intent(it, RecordService::class.java).setAction(RecordService.STOP)) }
            wait("the end", 20_000) { if (RecordService.current == null && notes.get(now)?.state != Notes.State.WORKING) true else null }
            return now
        }
        val id = record(null, 9000)
        val first = notes.text(id)
        assertTrue("heard “$first”", first.length > 5)
        val one = seconds(id)
        assertTrue("$one s", one > 6)
        assertEquals(id, record(id, 9000))
        val both = notes.text(id)
        assertTrue(both, both.startsWith("$first\n\n") && both.length > first.length + 5)
        val two = seconds(id)
        assertTrue("$one then $two s", two > one + 6)
        val from = notes.pieces(id).map { it.substringBefore('\t').toDouble() }
        assertTrue("$from", from.isNotEmpty() && from == from.sorted() && from.last() in one - 0.5..two)
        assertTrue(notes.vtt(id).startsWith("WEBVTT\n\n"))

        notes.update(id) { it.copy(pinned = true, tags = listOf("work")) }
        val file = ByteArrayOutputStream().also { Backup.write(ctx, it) }.toByteArray()
        notes.delete(id)
        assertFalse(notes.recorded(id).exists())
        assertTrue(Backup.read(ctx, file.inputStream()) >= 1)
        assertEquals(both, notes.text(id))
        assertEquals(listOf("work"), notes.get(id)!!.tags)
        assertEquals(two, seconds(id), 0.1)
        assertEquals("nothing twice", 0, Backup.read(ctx, file.inputStream()))
        assertTrue(runCatching { Backup.read(ctx, "not a zip".byteInputStream()) }.isFailure)
        notes.delete(id)
        File(ctx.filesDir, "fake-mic.raw").delete()
    }

    private fun zip(vararg parts: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> for ((name, body) in parts) { z.putNextEntry(ZipEntry(name)); z.write(body); z.closeEntry() } }
    }.toByteArray()

    @Test
    fun backupHoldsTheSoundOfChosenFiles() {
        val notes = Notes.of(ctx)
        val file = File(ctx.cacheDir, "chosen.mp3").apply { writeBytes(ByteArray(200_000) { it.toByte() }) }
        val here = notes.create("file", "chosen", "ar", Notes.State.DONE).let { n -> notes.update(n.id) { it.copy(source = Uri.fromFile(file).toString()) }!! }
        val lost = notes.create("file", "lost", "ar", Notes.State.DONE).let { n -> notes.update(n.id) { it.copy(source = "file:///nowhere.mp3") }!! }
        notes.setText(lost.id, "words")
        try {
            val out = ByteArrayOutputStream()
            assertEquals("one lost file is told, and stops nothing", 1, Backup.write(ctx, out))
            notes.delete(here.id); notes.delete(lost.id)
            assertTrue(Backup.read(ctx, out.toByteArray().inputStream()) >= 2)
            assertArrayEquals(file.readBytes(), notes.media(here.id).readBytes())
            assertNull(notes.get(here.id)!!.source)
            assertEquals(Uri.fromFile(notes.media(here.id)), notes.sound(here.id))
            assertEquals("words", notes.text(lost.id))
        } finally { notes.delete(here.id); notes.delete(lost.id); file.delete() }
    }

    @Test
    fun aRestoreThatFailsLeavesTheNote() {
        val notes = Notes.of(ctx)
        val n = notes.create("text", "mine", "ar", Notes.State.DONE)
        val coming = File(ctx.filesDir, "notes-coming")
        try {
            notes.setText(n.id, "old words")
            notes.media(n.id).writeText("old sound")
            val json = File(ctx.filesDir, "notes/${n.id}.json").readText().replace("\"updated\":${n.updated}", "\"updated\":${n.updated + 5}").replace("mine", "theirs")
            val newer = zip("ektebli.json" to "{\"ektebli\":1}".toByteArray(), "other/thing" to ByteArray(9), "notes/${n.id}.json" to json.toByteArray(), "notes/${n.id}.txt" to "new words".toByteArray())
            // no way to prepare the new note: a file is where its folder should be
            coming.deleteRecursively(); coming.writeText("")
            assertTrue(runCatching { Backup.read(ctx, newer.inputStream()) }.isFailure)
            assertEquals("mine", notes.get(n.id)!!.title)
            assertEquals("old words", notes.text(n.id))
            assertEquals("old sound", notes.media(n.id).readText())
            coming.delete()
            assertEquals(1, Backup.read(ctx, newer.inputStream()))
            assertEquals("theirs", notes.get(n.id)!!.title)
            assertEquals("new words", notes.text(n.id))
            assertFalse("the newer one had no sound", notes.media(n.id).exists())

            // cut off halfway through the exchange, then the app opens again
            val ready = File(coming, "${n.id}.ready").apply { mkdirs() }
            File(ready, "json").writeText(json.replace("theirs", "third"))
            File(ready, "tsv.gone").writeText("")
            File(coming, "123").mkdirs()
            notes.finishRestore()
            assertEquals("third", notes.get(n.id)!!.title)
            assertEquals("new words", notes.text(n.id))
            assertEquals(0, coming.list()!!.size)
        } finally { coming.deleteRecursively(); notes.delete(n.id) }
    }

    @Test
    fun aBackupThatUnpacksTooLargeIsRefused() {
        val o = ByteArrayOutputStream()
        ZipOutputStream(o).use { z ->
            z.putNextEntry(ZipEntry("ektebli.json"))
            val zeros = ByteArray(1024 * 1024)
            repeat(33) { z.write(zeros) }
            z.closeEntry()
        }
        assertTrue(o.size() < 100_000)
        assertTrue(runCatching { Backup.read(ctx, o.toByteArray().inputStream()) }.exceptionOrNull()?.message.orEmpty().contains("too large"))
        assertFalse(File(ctx.cacheDir, "backup").exists())
    }

    private fun seconds(id: String): Double = MediaMetadataRetriever().run {
        setDataSource(Notes.of(ctx).recorded(id).path)
        (extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0).also { release() }
    }

    @Test
    fun notesBecomeWordAndPdf() {
        val text = List(120) { "الفقرة رقم $it: كلام عربي طويل ومعاه English words عشان نشوف الاتجاه & <الرموز>." }.joinToString("\n")
        val pdf = File(ctx.cacheDir, "t.pdf")
        Export.write("pdf", "عنوان الملاحظة", text, pdf)
        PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertTrue("${r.pageCount} pages", r.pageCount in 4..12)
            r.openPage(0).use { p ->
                val b = android.graphics.Bitmap.createBitmap(p.width, p.height, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                File(ctx.getExternalFilesDir(null), "pdf.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
            }
        }
        val docx = File(ctx.cacheDir, "t.docx")
        Export.write("docx", "عنوان", text, docx)
        ZipFile(docx).use { z ->
            val x = z.getInputStream(z.getEntry("word/document.xml")).readBytes().decodeToString()
            android.util.Xml.newPullParser().apply { setInput(x.reader()); while (next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {} }
            assertEquals(121, Regex("<w:bidi/>").findAll(x).count())
        }
        docx.copyTo(File(ctx.getExternalFilesDir(null), "t.docx"), true)
    }

    @Test
    fun twelveKeysWriteWords() {
        Prefs(ctx).keypad = true
        open()
        SystemClock.sleep(2500) // the word list is read when the keyboard opens
        for (k in listOf("g h i", "d e f", "j k l", "j k l", "m n o")) finger(k)
        becomes("Hello")
        shot("keypad")
        finger("Delete")
        wait("four letters") { if (text().length == 4) true else null }
        finger("m n o")
        becomes("Hello")
        finger("Space")
        for (k in listOf("g h i", "m n o", "m n o", "d e f")) finger(k) // good, home, gone...
        becomes("Hello good")
        SystemClock.sleep(600) // the bar is drawn a moment later
        finger("home")
        becomes("Hello home ")
        finger("Capital letters")
        finger("a b c")
        wait("a capital") { if (text().removePrefix("Hello home ").firstOrNull()?.isUpperCase() == true) true else null }
        open(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        key("q") // no guessing in a password
    }

    @Test
    fun layoutsAreChosenOnTheKeyboard() {
        open()
        tool("Letter layouts")
        key("Full keyboard (QWERTY)")
        shot("layouts")
        finger("12 keys (abc)")
        key("a b c")
        tool("Letter layouts")
        finger("Windows") // the first Arabic ones are in sight; choosing one changes the language too
        key("لا")
        assertEquals("ar" to "windows", Prefs(ctx).run { lang to arabic })
        shot("layouts-windows")
        type("سلام")
        becomes("سلام")
        tool("Letter layouts")
        shot("layouts-ar")
        finger("Ektebli")
        wait("the usual letters") { if (seen("Letter layouts") == null && seen("لا") == null && seen("ض") != null) true else null }
    }

    @Test
    fun arabicLettersInOtherOrders() {
        Prefs(ctx).apply { lang = "ar"; arabic = "keypad" }
        open()
        SystemClock.sleep(2500)
        for (k in listOf("س ش ص ض", "ف ق ك ل م", "د ذ ر ز", "ا ء")) finger(k)
        becomes("شكرا")
        shot("keypad-ar")
        for (order in listOf("phonetic", "azerty", "alphabet", "tablet")) {
            Prefs(ctx).arabic = order
            open()
            type("سلام")
            becomes("سلام")
            shot("order-$order")
        }
    }

    @Test
    fun splitOnAWideScreen() {
        Prefs(ctx).set("split", true)
        open()
        sh("settings put system accelerometer_rotation 0")
        sh("settings put system user_rotation 1")
        try {
            wait("a gap in the middle") { val t = seen("t")?.let(::middle); val y = seen("y")?.let(::middle); if (t != null && y != null && y.first - t.first > 3 * (middle(key("y")).first.let { middle(key("u")).first - it })) true else null }
            shot("split")
            type("hi")
            wait("hi") { if (text().equals("hi", true)) true else null }
        } finally { sh("settings put system user_rotation 0"); SystemClock.sleep(1500) }
    }
}
