package com.sanabelapps.ektebli

import com.sanabelapps.ektebli.kb.Act
import com.sanabelapps.ektebli.kb.Erase
import com.sanabelapps.ektebli.kb.Clips
import com.sanabelapps.ektebli.kb.Glide
import com.sanabelapps.ektebli.kb.Layouts
import com.sanabelapps.ektebli.kb.Learned
import com.sanabelapps.ektebli.kb.Words
import com.sanabelapps.ektebli.kb.fold
import com.sanabelapps.ektebli.kb.lastWord
import com.sanabelapps.ektebli.kb.matchCase
import com.sanabelapps.ektebli.kb.previousWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random

class KeyboardTest {
    companion object {
        private fun load(lang: String, arabic: String = "ektebli") = File("src/main/assets/kb/$lang.txt").useLines { Words(it, Layouts.near(lang, arabic)) }
        val en by lazy { load("en") }
        val ar by lazy { load("ar") }
    }

    private fun temp() = File.createTempFile("ektebli", null).also { it.delete(); it.deleteOnExit() }

    @Test
    fun corrects() {
        val wrong = mapOf(
            "teh" to "the", "recieve" to "receive", "dont" to "don't", "im" to "I'm", "i" to "I", "Becuase" to "Because", "tomorow" to "tomorrow",
            "definately" to "definitely", "wierd" to "weird", "freind" to "friend", "helllo" to "hello", "thsi" to "this", "yhe" to "the",
        )
        val bad = wrong.mapNotNull { (t, w) -> en.correct(t).takeIf { it != w }?.let { "$t -> $it" } ?: if (en.correct(t) == null) "$t -> null" else null }
        assertEquals(emptyList<String>(), bad)
    }

    @Test
    fun leavesGoodWordsAlone() {
        for (w in listOf("hello", "Cairo", "well", "were", "its", "ill", "NASA", "iPhone", "x2", "ok", "Hello")) assertNull(w, en.correct(w))
    }

    @Test
    fun completes() {
        assertTrue("hello" in en.search("hel", 4).map { it.word })
        assertTrue("because" in en.search("becau", 3).map { it.word })
        val a = ar.search("احم", 6).map { it.word }
        assertTrue("$a", a.any { fold(it) == "احمد" })
        assertTrue(ar.search("عشا", 6).any { it.word == "عشان" })
        assertEquals("إزاي", ar.search("إزاي", 3).first().word)
    }

    @Test
    fun everyLanguageLoads() {
        for (l in Layouts.NAMES.keys) assertTrue(l, load(l).search(if (l == "ar") "ال" else "co").isNotEmpty())
    }

    @Test
    fun searchIsQuick() {
        en.search("warm")
        repeat(20) { en.search("recieveing") }
        val t = System.nanoTime()
        repeat(20) { en.search("recieveing"); ar.search("المستشفي") }
        val ms = (System.nanoTime() - t) / 40e6
        println("search: $ms ms")
        assertTrue("$ms ms", ms < 40)
    }

    @Test
    fun wordsAroundTheCursor() {
        assertEquals("don't", lastWord("I don't"))
        assertEquals("", lastWord("hello "))
        assertEquals("مَدرسة", lastWord("في مَدرسة"))
        assertEquals("good", previousWord("good mor"))
        assertEquals("good", previousWord("good "))
        assertEquals("", previousWord("good. Mor"))
        assertEquals("HELLO", matchCase("HEL", "hello"))
        assertEquals("Hello", matchCase("H", "hello"))
    }

    @Test
    fun learns() {
        val f = temp()
        val l = Learned(f)
        l.add("Mansy", "ahmed", start = false)
        assertFalse(l.knows("mansy"))
        l.add("Mansy", "ahmed", start = false)
        l.add("صباح", "", start = false)
        l.save()
        val again = Learned(f)
        assertTrue(again.knows("mansy"))
        assertEquals(listOf("Mansy"), again.after("Ahmed", 3))
        assertEquals(listOf("Mansy" to 2), again.startingWith("man"))
        again.forget("mansy")
        assertEquals(emptyList<String>(), again.after("ahmed", 3))
    }

    @Test
    fun clipboard() {
        val f = temp()
        val c = Clips(f)
        for (i in 1..60) c.add("t$i", i.toLong())
        assertEquals(Clips.MOST, c.list().size)
        c.pin("t20")
        for (i in 61..130) c.add("t$i", i.toLong())
        c.add("t100", 200)
        val l = Clips(f).list()
        assertEquals(listOf("t20", "t100", "t130"), l.take(3).map { it.text })
        assertEquals(Clips.MOST + 1, l.size)
        c.clear()
        assertEquals(listOf("t20"), Clips(f).list().map { it.text })
    }

    /** Key centers as KeyboardView makes them: in key widths, rows 1.35 apart. */
    private fun centers(lang: String, arabic: String): Glide.Map {
        val m = HashMap<Char, FloatArray>()
        Layouts.letters(Layouts.Options(lang, true, false, true, arabic = arabic)).rows.forEachIndexed { r, row ->
            var x = 0f
            for (k in row) {
                val c = fold(k.label).firstOrNull()
                if (k.act == null && k.label.length == 1 && c != null && (c !in m || k.label[0] == c)) m[c] = floatArrayOf(x + k.weight / 2, r * 1.35f)
                x += k.weight
            }
        }
        return Glide.Map(m)
    }

    @Test
    fun everyArabicOrderHasEveryLetter() {
        for (order in Prefs.ARABIC) for (numbers in listOf(true, false)) {
            val rows = Layouts.letters(Layouts.Options("ar", numbers, true, true, arabic = order)).rows
            val keys = rows.flatten()
            assertEquals("$order: one delete and one enter", listOf(1, 1), listOf(Act.DELETE, Act.ENTER).map { a -> keys.count { it.act == a } })
            assertEquals("$order: rows of one width", 1, rows.dropLast(1).map { r -> r.sumOf { it.weight.toDouble() } }.distinct().size)
            val all = keys.flatMap { listOf(it.label) + it.alts }
            for (c in "ابتثجحخدذرزسشصضطظعغفقكلمنهويءأإآؤئةى") assertTrue("$order $c", "$c" in all)
        }
    }

    @Test
    fun oldClipsGoButPinnedStay() {
        val c = Clips(File.createTempFile("clips", null).also { it.delete(); it.deleteOnExit() })
        c.add("old", 1_000); c.add("kept", 1_000); c.pin("kept"); c.add("new", 3_000_000)
        c.expire(Long.MAX_VALUE, 9_000_000)
        assertEquals(3, c.list().size)
        c.expire(3_600_000, 3_601_000)
        assertEquals(listOf("kept", "new"), c.list().map { it.text })
    }

    @Test
    fun slidingFromDeleteTakesWords() {
        fun left(s: String, n: Int) = s.take(Erase.keep(s, n).first)
        assertEquals("See you ", left("See you Friday after work", 3))
        assertEquals("See you Friday after work", left("See you Friday after work", 0))
        assertEquals("أشوفك ", left("أشوفك يوم الجمعة، ", 2))
        assertEquals("ok ", left("ok 😂😂", 1))
        assertEquals(0 to 2, Erase.keep("two words", 9))
    }

    @Test
    fun glides() {
        val rnd = Random(7)
        val latin = "hello world this keyboard morning thanks please tomorrow where going coffee night friend message really because"
        val arabic = "السلام عليكم صباح الخير النهارده عشان مدرسة موبايل حبيبي شكرا كتير فلوس القاهرة محمد"
        for ((lang, order) in listOf("en" to "") + Prefs.ARABIC.map { "ar" to it }) {
            val words = if (lang == "en") en else load("ar", order)
            val list = if (lang == "en") latin else arabic
            val map = centers(lang, order)
            var first = 0
            var top = 0
            val all = list.split(" ")
            val missed = ArrayList<String>()
            repeat(5) {
                for (w in all) {
                    val pts = fold(w).map { map.centers.getValue(it) }.map { floatArrayOf(it[0] + rnd.nextGaussian().toFloat() * 0.22f, it[1] + rnd.nextGaussian().toFloat() * 0.22f) }
                    val xs = ArrayList<Float>()
                    val ys = ArrayList<Float>()
                    for (i in 1 until pts.size) for (s in 0..7) { xs += pts[i - 1][0] + (pts[i][0] - pts[i - 1][0]) * s / 8; ys += pts[i - 1][1] + (pts[i][1] - pts[i - 1][1]) * s / 8 }
                    xs += pts.last()[0]; ys += pts.last()[1]
                    val got = Glide.decode(xs.toFloatArray(), ys.toFloatArray(), map, words).map(::fold)
                    if (got.firstOrNull() == fold(w)) first++ else missed += "$w->$got"
                    if (fold(w) in got) top++
                }
            }
            println("glide $lang $order: first $first, top5 $top of ${all.size * 5}; $missed")
            assertTrue("$lang $order $first/${all.size * 5}", first > all.size * 5 * 0.75)
            assertTrue("$lang $order $top", top > all.size * 5 * 0.9)
        }
    }
}
