package com.sanabelapps.ektebli

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sanabelapps.ektebli.kb.Strip
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Fingers on the real keyboard, in a real field: `gradlew connectedDebugAndroidTest`. Only on an emulator:
 * it makes Ektebli the keyboard and empties its learned words and copied texts.
 */
@RunWith(AndroidJUnit4::class)
class TypingTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ui = ins.uiAutomation
    private val ctx = ins.targetContext
    private var scenario: ActivityScenario<TestField>? = null
    private val prose = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE

    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(c)).use { it.readBytes().decodeToString() }

    @Before
    fun setUp() {
        assertTrue("only on an emulator", sh("getprop ro.kernel.qemu").trim() == "1" || sh("getprop ro.boot.qemu").trim() == "1")
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        sh("am kill com.sanabelapps.ektebli:keyboard")
        File(ctx.filesDir, "clips.bin").delete()
        Prefs(ctx).apply { langs = listOf("ar", "en"); lang = "en"; hidden = emptySet(); forget = true; arabic = "ektebli"; emoji = emptyList(); tone = 0 }
        sh("settings put secure show_ime_with_hard_keyboard 1") // an emulator has a real keyboard
        sh("ime enable com.sanabelapps.ektebli/.VoiceKeyboard")
        sh("ime set com.sanabelapps.ektebli/.VoiceKeyboard")
    }

    @After
    fun tearDown() { scenario?.close(); sh("settings delete secure autofill_service") }

    private fun open(type: Int = prose, options: Int = 0, fill: String? = null) {
        scenario?.close()
        scenario = ActivityScenario.launch(Intent(ctx, TestField::class.java).putExtra("type", type).putExtra("options", options).putExtra("fill", fill))
        // until it has slid into place
        var last = 0f
        wait("a resting keyboard") { val y = middle(key("Space")).second; (y == last).also { last = y; SystemClock.sleep(120) }.takeIf { it } }
    }

    private fun text(): String { var t = ""; scenario!!.onActivity { t = it.field.text.toString() }; return t }

    private fun <T : Any> wait(what: String, ms: Long = 8000, f: () -> T?): T {
        val end = SystemClock.uptimeMillis() + ms
        while (true) {
            f()?.let { return it }
            if (SystemClock.uptimeMillis() > end) throw AssertionError("no $what; field: “${runCatching { text() }.getOrNull()}”; keyboard: ${all().mapNotNull { it.contentDescription ?: it.text }}")
            SystemClock.sleep(40)
        }
    }

    private fun becomes(want: String) = wait("“$want”") { if (text() == want) true else null }

    private fun all(): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun add(n: AccessibilityNodeInfo?) { n ?: return; out += n; for (i in 0 until n.childCount) add(n.getChild(i)) }
        ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }.forEach { add(it.root) }
        return out
    }

    private fun seen(name: String) = all().firstOrNull { n -> (n.contentDescription?.toString() ?: n.text?.toString()).equals(name, ignoreCase = true) && n.isVisibleToUser }
    private fun key(name: String) = wait("key $name") { seen(name) }
    private fun middle(n: AccessibilityNodeInfo) = Rect().also(n::getBoundsInScreen).let { it.exactCenterX() to it.exactCenterY() }

    private fun touch(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        ui.injectInputEvent(e, true)
        e.recycle()
    }

    /** Down on a key, [dx] pixels sideways, up. [hold]: rest before moving. */
    private fun finger(name: String, hold: Long = 0, dx: Float = 0f) {
        val (x, y) = middle(key(name))
        val t = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, t, x, y)
        if (hold > 0) SystemClock.sleep(hold)
        if (dx != 0f) for (i in 1..12) { touch(MotionEvent.ACTION_MOVE, t, x + dx * i / 12, y); SystemClock.sleep(12) }
        touch(MotionEvent.ACTION_UP, t, x + dx, y)
    }

    private fun type(s: String) { for (c in s) finger(if (c == ' ') "Space" else c.toString()) }
    private val density get() = ctx.resources.displayMetrics.density
    private fun words() = File(ctx.filesDir, "keyboard/words.tsv").let { if (it.exists()) it.readText() else "" }

    @Test
    fun tapsWriteAndCorrect() {
        open()
        type("teh ")
        becomes("The ")
        finger("Delete")
        becomes("Teh ") // delete takes the correction back
    }

    @Test
    fun holdingGivesTheOtherLetter() {
        Prefs(ctx).lang = "ar"
        open()
        finger("د", hold = 600)
        becomes("ذ")
    }

    @Test
    fun screenReadersReachHeldLetters() {
        Prefs(ctx).lang = "ar"
        open()
        val n = key("د")
        val a = n.actionList.first { it.label == "ذ" }
        n.performAction(a.id)
        becomes("ذ")
    }

    @Test
    fun slidingFromDeleteTakesWords() {
        open()
        type("one two three")
        becomes("One two three")
        finger("Delete", dx = -(16 + 26 + 13) * density)
        becomes("One ")
    }

    @Test
    fun theSpaceBarMovesAndSwitches() {
        open()
        type("ab")
        becomes("Ab")
        finger("Space", dx = -(18 + 11 + 5) * density)
        SystemClock.sleep(300)
        type("x")
        wait("a moved cursor") { text().takeIf { it != "Ab" && it != "Abx" } }
        finger("Space", hold = 700)
        key("ض")
    }

    @Test
    fun theNextWordIsOffered() {
        Prefs(ctx).lang = "ar"
        open()
        type("صباح ")
        finger("الخير")
        becomes("صباح الخير ")
    }

    @Test
    fun francoBecomesArabic() {
        open()
        type("3amel")
        finger("عامل")
        becomes("عامل ")
    }

    @Test
    fun aHeldSuggestionStaysAway() {
        Prefs(ctx).lang = "ar"
        open()
        type("صباح ")
        finger("الخير", hold = 900)
        val undo = key("Won’t suggest “الخير” · Undo")
        wait("the hidden word") { if ("الخير" in Prefs(ctx).hidden) true else null }
        middle(undo)
        finger("Won’t suggest “الخير” · Undo")
        key("الخير")
        wait("the word back") { if (Prefs(ctx).hidden.isEmpty()) true else null }
    }

    @Test
    fun privateFieldsLeaveNothingBehind() {
        val copy = { t: String -> scenario!!.onActivity { it.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", t)) } }
        open(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        type("wrold")
        finger("“wrold”") // insists on it
        type("zorblax zorblax ")
        copy("private copy")
        SystemClock.sleep(500)
        open()
        type("quibblo quibblo ")
        copy("ordinary copy")
        SystemClock.sleep(500)
        scenario!!.close(); scenario = null
        val kept = wait("learned words") { words().takeIf { "quibblo" in it } }
        assertFalse(kept, "wrold" in kept.lowercase() || "zorblax" in kept.lowercase())
        val clips = File(ctx.filesDir, "clips.bin").readBytes().decodeToString()
        assertTrue("ordinary copy" in clips)
        assertFalse("private copy" in clips)
    }

    @Test
    fun emojiAreFoundByName() {
        open()
        if (seen("Emoji") == null) finger("Tools") // a copied text is in the bar
        finger("Emoji")
        finger("Find an emoji")
        type("pizza")
        finger("🍕")
        becomes("🍕")
        finger("Close")
        key("Find an emoji")
        finger("ABC")
        key("Space")
        type("a")
        wait("a letter") { if (text().endsWith("a", ignoreCase = true)) true else null }
    }

    @Test
    fun passwordManagersFillFromTheBar() {
        sh("settings put secure autofill_service com.sanabelapps.ektebli/.TestFiller")
        SystemClock.sleep(500)
        open(fill = "username")
        finger("sara@test")
        becomes("sara@test")
    }

    @Test
    fun spokenCommandsEditTheField() {
        open()
        var said = ""
        fun say(field: Int, vararg parts: String): String {
            scenario!!.onActivity { a ->
                a.field.inputType = field
                a.field.setText("Before")
                a.field.setSelection(6)
                val info = EditorInfo()
                val ic = a.field.onCreateInputConnection(info)!!
                val desk = object : Desk {
                    override val prefs = Prefs(ctx)
                    override val connection: InputConnection = ic
                    override val field = Field(info)
                    override val selected = false
                    override fun offer(items: List<Strip.Item>) {}
                    override fun lookSoon() {}
                }
                val s = Speaking(ctx, desk, object : Speaking.Screen {
                    override fun show(state: Speaking.State) {}
                    override fun level(level: Float) {}
                    override fun failed() {}
                })
                s.obeyCommands()
                for (p in parts) s.write(p, "")
                s.settle()
                said = a.field.text.toString()
            }
            return said
        }
        assertEquals("Before hello.\nHow are you?", say(prose, "hello.", " new line", " how are you.", " question mark"))
        assertEquals("Before one two ", say(prose, "one two three", " delete last word"))
        assertEquals("Before one two four", say(prose, "one two three", " delete last word", " four"))
        assertEquals("Before First one.", say(prose, "First one.", " Second one.", " delete that"))
        assertEquals("Before", say(prose, "wrong words", " delete that").trim())
        assertEquals("Before أهلا\nوبعدين", say(prose, "أهلا سطر", " جديد", " وبعدين"))
        assertEquals("Before a new", say(prose, "a new")) // half a command is ordinary words
        assertEquals("Before one two", say(InputType.TYPE_CLASS_TEXT, "one", " new line", " two"))
    }
}
