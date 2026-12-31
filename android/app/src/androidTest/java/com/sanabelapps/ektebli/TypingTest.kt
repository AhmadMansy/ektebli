package com.sanabelapps.ektebli

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.text.Spanned
import android.text.style.LocaleSpan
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
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class TypingTest : Fingers() {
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
        val a = n.actionList.first { it.label?.toString() == "ذ" }
        n.performAction(a.id)
        becomes("ذ")
    }

    /** On an English phone, a screen reader must know that an Arabic letter is Arabic, or it says only "button". */
    @Test
    fun screenReadersHearArabicAsArabic() {
        assumeTrue(Locale.getDefault().language != "ar")
        fun arabic(t: CharSequence) = (t as? Spanned)?.getSpans(0, t.length, LocaleSpan::class.java).orEmpty().any { it.locale?.language == "ar" }
        Prefs(ctx).lang = "ar"
        open()
        val n = key("د")
        assertTrue(arabic(n.contentDescription))
        assertTrue(arabic(n.actionList.first { it.label?.toString() == "ذ" }.label))
        assertFalse(arabic(key("Delete").contentDescription))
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
    fun aFlickOverSpaceSwitchesAndASlowSwipeMoves() {
        open()
        type("abcdefgh")
        becomes("Abcdefgh")
        val cursor = { var at = -1; scenario!!.onActivity { at = it.field.selectionStart }; at }
        swipe("Space", -90 * density, 900)
        wait("a moved cursor") { cursor().takeIf { it in 1..4 } }
        key("a")
        val at = cursor()
        swipe("Space", -90 * density, 100)
        key("ض")
        assertEquals("a flick leaves the cursor", at, cursor())
        swipe("Space", 90 * density, 100)
        key("a")
        assertEquals("Abcdefgh", text())
        assertEquals(at, cursor())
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
        finger("Back to the letters keyboard")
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
