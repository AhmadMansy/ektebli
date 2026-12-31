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
abstract class Fingers {
    protected val ins = InstrumentationRegistry.getInstrumentation()
    protected val ui = ins.uiAutomation
    protected val ctx = ins.targetContext
    protected var scenario: ActivityScenario<TestField>? = null
    protected val prose = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE

    protected fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(c)).use { it.readBytes().decodeToString() }

    @Before
    open fun setUp() {
        assertTrue("only on an emulator", sh("getprop ro.kernel.qemu").trim() == "1" || sh("getprop ro.boot.qemu").trim() == "1")
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        sh("am kill com.sanabelapps.ektebli:keyboard")
        File(ctx.filesDir, "clips.bin").delete()
        Prefs(ctx).apply { langs = listOf("ar", "en"); lang = "en"; hidden = emptySet(); forget = true; arabic = "ektebli"; keypad = false; emoji = emptyList(); tone = 0; floating = false; floatAt = 0.5f to 0.8f; theme = "classic"; tools = Prefs.USUAL_TOOLS; phrases = emptyList(); names = emptyList(); for ((k, v) in Prefs.SWITCHES) set(k, v) }
        sh("settings put secure show_ime_with_hard_keyboard 1") // an emulator has a real keyboard
        sh("ime enable com.sanabelapps.ektebli/.VoiceKeyboard")
        sh("ime set com.sanabelapps.ektebli/.VoiceKeyboard")
    }

    @After
    fun tearDown() { scenario?.close(); sh("settings delete secure autofill_service") }

    protected fun open(type: Int = prose, options: Int = 0, fill: String? = null) {
        scenario?.close()
        scenario = ActivityScenario.launch(Intent(ctx, TestField::class.java).putExtra("type", type).putExtra("options", options).putExtra("fill", fill))
        // until it has slid into place
        var last = 0f
        wait("a resting keyboard") { val y = middle(key("Space")).second; (y == last).also { last = y; SystemClock.sleep(120) }.takeIf { it } }
    }

    protected fun text(): String { var t = ""; scenario!!.onActivity { t = it.field.text.toString() }; return t }

    protected fun <T : Any> wait(what: String, ms: Long = 8000, f: () -> T?): T {
        val end = SystemClock.uptimeMillis() + ms
        while (true) {
            f()?.let { return it }
            if (SystemClock.uptimeMillis() > end) throw AssertionError("no $what; field: “${runCatching { text() }.getOrNull()}”; keyboard: ${all().mapNotNull { it.contentDescription ?: it.text }}")
            SystemClock.sleep(40)
        }
    }

    protected fun becomes(want: String) = wait("“$want”") { if (text() == want) true else null }

    protected fun all(): List<AccessibilityNodeInfo> {
        val out = ArrayList<AccessibilityNodeInfo>()
        fun add(n: AccessibilityNodeInfo?) { n ?: return; out += n; for (i in 0 until n.childCount) add(n.getChild(i)) }
        ui.windows.filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }.forEach { add(it.root) }
        return out
    }

    protected fun seen(name: String) = all().firstOrNull { n -> (n.contentDescription?.toString() ?: n.text?.toString()).equals(name, ignoreCase = true) && n.isVisibleToUser }
    protected fun key(name: String) = wait("key $name") { seen(name) }
    protected fun middle(n: AccessibilityNodeInfo) = Rect().also(n::getBoundsInScreen).let { it.exactCenterX() to it.exactCenterY() }

    protected fun touch(action: Int, down: Long, x: Float, y: Float) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        ui.injectInputEvent(e, true)
        e.recycle()
    }

    /** Down on a key, [dx] pixels sideways, up. [hold]: rest before moving. */
    protected fun finger(name: String, hold: Long = 0, dx: Float = 0f) {
        val (x, y) = middle(key(name))
        val t = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, t, x, y)
        if (hold > 0) SystemClock.sleep(hold)
        if (dx != 0f) for (i in 1..12) { touch(MotionEvent.ACTION_MOVE, t, x + dx * i / 12, y); SystemClock.sleep(12) }
        touch(MotionEvent.ACTION_UP, t, x + dx, y)
    }

    /** Along a key, [dx] pixels in about [ms]. */
    protected fun swipe(name: String, dx: Float, ms: Long) {
        val (x, y) = middle(key(name))
        val t = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, t, x, y)
        for (i in 1..5) { SystemClock.sleep(maxOf(0, t + ms * i / 5 - SystemClock.uptimeMillis())); touch(MotionEvent.ACTION_MOVE, t, x + dx * i / 5, y) }
        touch(MotionEvent.ACTION_UP, t, x + dx, y)
        android.util.Log.i("Fingers", "swipe asked $ms took ${SystemClock.uptimeMillis() - t}")
    }

    protected fun type(s: String) { for (c in s) finger(if (c == ' ') "Space" else c.toString()) }
    protected val density get() = ctx.resources.displayMetrics.density
    protected fun words() = File(ctx.filesDir, "keyboard/words.tsv").let { if (it.exists()) it.readText() else "" }
}
