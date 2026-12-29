package com.sanabelapps.ektebli

import com.sanabelapps.ektebli.kb.Dates
import com.sanabelapps.ektebli.kb.Heard
import com.sanabelapps.ektebli.kb.Picks
import com.sanabelapps.ektebli.kb.Stems
import com.sanabelapps.ektebli.kb.Sums
import com.sanabelapps.ektebli.kb.Thumb
import com.sanabelapps.ektebli.kb.Tidy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class ToolsTest {
    @Test
    fun sums() {
        for ((q, a) in listOf(
            "250*3" to "750", "كام 250×3" to "750", "12.5+7.5" to "20", "(2+3)*4" to "20", "2+3*4" to "14", "10/4" to "2.5", "1/3" to "0.3333", "200+10%" to "220", "200*10%" to "20",
            "1,500+250" to "1750", "٢٥٠×٣" to "٧٥٠", "٧÷٢" to "٣٫٥", "100-30" to "70", "5 + 6 =" to "11", "-5+3" to "-2", "3*-2" to "-6", "50%" to "0.5", "0.1+0.2" to "0.3",
        )) assertEquals(q, a, Sums.of(q)?.answer)
        for (q in listOf("29/12/2026", "2026-12-29", "010-1234-5678", "0100", "250", "abc", "5*", "5/0", "", "a-5", "v1.2-3", "https://x.com/5-3", "3:20-4", "(5", "100-200-3000")) assertNull(q, Sums.of(q))
        assertTrue(Sums.of("5+6=")!!.asked)
        assertEquals("5+6", Sums.of("كده 5+6")!!.over)
    }

    @Test
    fun dates() {
        val now = LocalDateTime.of(2026, 12, 29, 18, 5)
        assertEquals(listOf("29 ديسمبر 2026", "20 رجب 1448 هـ"), Dates.offers("تاريخ", now))
        assertEquals("29 December 2026", Dates.offers("date", now)[0])
        assertEquals(listOf("6:05 م"), Dates.offers("الساعة", now))
        assertEquals("12:00 AM", Dates.time(LocalDateTime.of(2026, 1, 1, 0, 0), false))
        assertEquals("النهارده الثلاثاء 29 ديسمبر 2026", Dates.fill("النهارده {day} {date}", now))
        assertEquals("Cairo, 29 December 2026 {x} {what}", Dates.fill("Cairo, {date} {x} {what}", now))
        assertEquals("29 ديسمبر 2026", Dates.fill("{تاريخ}", now))
    }

    @Test
    fun picks() {
        assertEquals(listOf("482913"), Picks.of("Your code is 482913. Don't share it"))
        assertEquals(listOf("https://a.co/x?y=1", "+20 100 123 4567"), Picks.of("شوف https://a.co/x?y=1، وكلمني على +20 100 123 4567"))
        assertEquals(listOf("01001234567", "me@site.com"), Picks.of("رقمي ٠١٠٠١٢٣٤٥٦٧ أو me@site.com"))
        assertEquals(emptyList<String>(), Picks.of("https://a.co"))
        assertEquals(emptyList<String>(), Picks.of("يوم 29-12-2026 بسعر 1,250 جنيه و 12.5000"))
    }

    @Test
    fun tidying() {
        assertEquals("السلام عليكم", Tidy.plain("السَّلامُ عَلَيْكُمْ"))
        assertEquals("one two three\n\nfour", Tidy.joined("one two\nthree\n\nfour"))
        assertEquals("رقم 123", Tidy.western("رقم ١٢٣"))
        assertEquals("رقم ١٢٣", Tidy.eastern("رقم 123"))
        assertEquals(listOf("Hello World", "HELLO WORLD", "hello world"), generateSequence(Tidy.nextCase("hello world"), Tidy::nextCase).take(3).toList())
        assertEquals("a", Tidy.nextCase("A")); assertEquals("A", Tidy.nextCase("a"))
        assertEquals("سلام", Tidy.nextCase("سلام"))
    }

    @Test
    fun ownWordsAndFillers() {
        val h = Heard(listOf("سنابل آبس", "Ektebli", "مصطفى", "نقاء"), false) { it in setOf("مصفى", "نقاش") }
        assertEquals("شغال على Ektebli النهارده", h.fix("شغال على ektebly النهارده"))
        assertEquals("تطبيق سنابل آبس الجديد", h.fix("تطبيق صنابل ابس الجديد"))
        assertEquals("قلت لمصطفى ومصطفى", h.fix("قلت لمصطفي ومصطفي"))
        assertEquals("مصفى الزيت نقاش", h.fix("مصفى الزيت نقاش")) // real words
        assertEquals("كلام عادي، من غير أسماء.", h.fix("كلام عادي، من غير أسماء."))
        val f = Heard(emptyList(), true)
        assertEquals("I think it works.", f.fix("um I think uh, it works."))
        assertEquals(" أنا رايح البيت", f.fix(" يعني أنا آه رايح البيت"))
        assertEquals("human hummus معناه", f.fix("human hummus معناه"))
        assertTrue(Heard(emptyList(), false).idle)
    }

    @Test
    fun thumbLearnsAndForgets() {
        val file = File.createTempFile("thumb", null)
        val t = Thumb(file)
        repeat(40) { t.tapped("a", 0.3f) }
        t.tapped("b", 0.5f); t.wrong()
        t.save()
        val again = Thumb(file)
        assertTrue(again.shift("a") in 0.1f..0.18f)
        assertEquals(0f, again.shift("b"))
        again.forget()
        assertEquals(0f, Thumb(file).shift("a"))
    }

    @Test
    fun attachedParts() {
        val words = SuggestTest.s.words("ar")!!
        for (w in "هيبعتلك وبيتكلموا بالعربية هنشوفها ومدرستها للشركة هتكلمها وصاحبي".split(' ')) assertTrue(w, Stems.known(w, words))
        for (w in "خقغضش ظظبلم ثثقفغ".split(' ')) assertFalse(w, Stems.known(w, words))
        val bar = { t: String -> SuggestTest.s.items(t, SuggestTest.ar).map { it.text } }
        val list = "وبالمدر=وبالمدرسة هيستنا=هيستناك والمستشف=والمستشفى هتشترو=هتشتروا وبالتليف=وبالتليفون".split(' ').map { it.split('=') }
        for ((t, w) in list) println("$t -> ${bar(t)} want $w")
        assertTrue(list.count { (t, w) -> w in bar(t) } >= 3)
    }
}
