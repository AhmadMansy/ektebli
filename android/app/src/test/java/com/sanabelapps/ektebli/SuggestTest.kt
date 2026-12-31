package com.sanabelapps.ektebli

import com.sanabelapps.ektebli.kb.EmojiNames
import com.sanabelapps.ektebli.kb.Learned
import com.sanabelapps.ektebli.kb.Sounds
import com.sanabelapps.ektebli.kb.Spoken
import com.sanabelapps.ektebli.kb.Strip
import com.sanabelapps.ektebli.kb.Suggest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SuggestTest {
    companion object {
        private fun open(name: String) = File("src/main/assets/kb/$name").bufferedReader()
        private fun temp() = File.createTempFile("ektebli", null).also { it.delete(); it.deleteOnExit() }
        val s by lazy { Suggest(::open).apply { for (l in listOf("ar", "en", "es")) load(l, "ektebli"); learned = Learned(temp()) } }
        val en = Suggest.Options("en", listOf("ar", "en"))
        val ar = Suggest.Options("ar", listOf("ar", "en"))
    }

    private fun bar(before: String, o: Suggest.Options) = s.items(before, o).map { it.text }

    /** Counts how many expectations hold and names those that don't. */
    private fun all(name: String, least: Int, checks: List<Pair<String, Boolean>>) {
        val bad = checks.filter { !it.second }.map { it.first }
        println("$name: ${checks.size - bad.size} of ${checks.size}; missed $bad")
        assertTrue("$name $bad", (checks.size - bad.size) * 100 >= least * checks.size)
    }

    @Test
    fun nextWordFromTheFirstDay() {
        for ((b, w) in listOf("صباح " to "الخير", "إن شاء " to "الله")) assertTrue("$b ${bar(b, ar)}", w in bar(b, ar))
        for ((b, w) in listOf("thank " to "you", "good " to "at", "how " to "to")) assertTrue("$b ${bar(b, en)}", w in bar(b, en))
        assertEquals(emptyList<String>(), bar("", ar))
        assertEquals(emptyList<String>(), bar("done. ", en))
    }

    @Test
    fun everydayEgyptianIsKnown() {
        val list = ("بقا منين بتاعة بنعمل رحت والنبي واتساب مواصلات اوبر اوردر هيبعتلك ماتنساش مشفتش مكنتش متقلقش هستناك عايز ازيك النهارده بكره امبارح دلوقتي " +
            "فلوس شغل زهقت تعبان مبسوط زعلان جعان عطشان صاحبي صحابي مراتي جوزي ماما بابا اخويا اختي خالتي عمتي تيتا جدو الكلية المحاضرة الامتحان النتيجة " +
            "المترو الميكروباص التاكسي الزحمة المطار الفندق البحر الساحل المصيف الفطار الغدا العشا السحور القهوة الشاي العصير الكشري الفول الطعمية الجبنة العيش " +
            "حاضر معلش متشكر العفو سلام باي مبروك عقبالك وحشتني بحبك هكلمك كلمني ابعتلي استناني جايلك نازل واصل وصلت قربت اتأخرت مستعجل فاضي مشغول").split(" ")
        all("everyday words", 98, list.map { it to ((s.words("ar")!!.search(it, 1).firstOrNull()?.cost ?: 9f) in 0f..0.2f) })
    }

    @Test
    fun rightHamzaAndYehComeFirst() {
        val list = "علي=على الي=إلى احمد=أحمد انا=أنا اكتر=أكتر ادارة=إدارة اسبوع=أسبوع مستشفي=مستشفى ازاي=إزاي ايه=إيه اول=أول الاهلي=الأهلي اجازة=إجازة مسؤل=مسؤول اوضة=أوضة متاخر=متأخر سؤالي=سؤالي فى=في هدى=هدى امتى=إمتى"
        all("hamza and ى", 90, list.split(" ").map { it.split("=") }.map { (t, w) -> "$t->${bar(t, ar)}" to (w in bar(t, ar).take(2)) })
        val i = s.items("بكرة انشاء الله", ar).first()
        assertEquals("إن شاء الله" to "انشاء الله", i.text to i.over)
        assertEquals(Strip.Kind.REPAIR, i.kind)
        assertFalse(s.items("بكرة إن شاء الله", ar).any { it.kind == Strip.Kind.REPAIR && it.over == it.text })
        assertNull(s.correct("علي", "", ar)) // offered, never forced
    }

    private val franco = ("3amel=عامل eh=إيه ezayak=إزيك 3ayez=عايز ana=أنا mesh=مش 7aga=حاجة delwa2ty=دلوقتي 2oltelak=قلتلك el7amdulelah=الحمدلله habibi=حبيبي 7abibi=حبيبي " +
        "shokran=شكرا sabah=صباح el5eer=الخير bokra=بكرة emta=إمتى feen=فين leh=ليه 3ashan=عشان keda=كده tayeb=طيب 5alas=خلاص khalas=خلاص yalla=يلا m3lesh=معلش ma3lesh=معلش " +
        "inshallah=إن_شاء_الله we7sha=وحشة gamed=جامد 2awy=قوي awy=أوي 3arabeya=عربية mwaslat=مواصلات shoghl=شغل bet=بيت madrasa=مدرسة 3andy=عندي ma3aya=معايا 7elw=حلو kwayes=كويس " +
        "enta=إنت enty=إنتي howa=هو heya=هي e7na=إحنا kolo=كله dah=ده 3la=على fe=في ra7=راح gay=جاي 3amla=عاملة bt2ol=بتقول sa7by=صاحبي").split(" ").map { it.split("=") }

    @Test
    fun franco() {
        val alef = Regex("[أإآ]")
        fun same(a: String, b: String) = a.replace(alef, "ا").replace('ة', 'ه') == b.replace(alef, "ا").replace('ة', 'ه')
        // in the middle of an Arabic sentence, as people chat
        val rest = franco.filter { it[1].none { c -> c == '_' } }
        all("franco", 85, rest.map { (t, w) -> bar("طيب $t", en).let { b -> "$t->$b" to b.any { same(it, w) } } })
        all("franco first", 60, rest.map { (t, w) -> bar("طيب $t", en).let { b -> "$t->$b" to same(b.firstOrNull().orEmpty(), w) } })
    }

    @Test
    fun englishStaysEnglish() {
        val text = "the men went home and said hello to their friends because they were very tired after a long day at work but nobody was there so we made some tea fish soup rice bread with salt and butter"
        all("no arabic in english", 100, text.split(" ").map { w -> "$w->${bar("we $w", en)}" to bar("we $w", en).none { it.any { c -> c in 'ء'..'ي' } } })
        val typos = "teh=the recieve=receive tomorow=tomorrow wierd=weird freind=friend thsi=this becuase=because adress=address beleive=believe wich=which untill=until realy=really hapy=happy poeple=people"
        all("typos", 85, typos.split(" ").map { it.split("=") }.map { (t, w) -> "$t->${s.correct(t, "", en)}" to (s.correct(t, "", en) == w) })
        for (w in listOf("ezayak", "shokran", "habibi", "3ayez")) assertNull(w, s.correct(w, "", en))
    }

    @Test
    fun englishInArabicLetters() {
        val list = "ميتنج=meeting بروجكت=project ديزاين=design باسورد=password داتا=data فايل=file بريزنتيشن=presentation ديدلاين=deadline سكرينشوت=screenshot فيدباك=feedback مانجر=manager كومبيوتر=computer"
        all("loans", 60, list.split(" ").map { it.split("=") }.map { (t, w) -> "$t->${bar(t, ar)}" to (w in bar(t, ar)) })
        all("no english in arabic", 95, "عايز اروح البيت دلوقتي عشان تعبان جدا وبعدين نتكلم بكرة المدرسة الشغل موبايل".split(" ").map { "$it->${bar(it, ar)}" to bar(it, ar).none { w -> w.any { c -> c in 'a'..'z' } } })
    }

    @Test
    fun twoLatinLanguagesAtOnce() {
        val both = Suggest.Options("en", listOf("ar", "en", "es"))
        assertNull(s.correct("trabajo", "", both))
        assertTrue("${bar("maña", both)}", "mañana" in bar("maña", both))
    }

    @Test
    fun hiddenWordsStayAway() {
        assertTrue("الخير" in bar("صباح ", ar))
        val o = Suggest.Options("ar", listOf("ar", "en"), hidden = setOf("الخير"))
        assertFalse("الخير" in bar("صباح ", o))
        assertFalse("الخير" in bar("صباح الخي", o))
        assertNull(s.correct("teh", "", Suggest.Options("en", listOf("en"), hidden = setOf("the"))))
    }

    @Test
    fun quick() {
        bar("hi 3amel", en)
        val t = System.nanoTime()
        repeat(10) { bar("طيب mwaslat", en); bar("طيب el7amdulelah", en); bar("بريزنتيشن", ar) }
        println("suggest: ${(System.nanoTime() - t) / 30e6} ms")
    }

    @Test
    fun spokenCommands() {
        fun hear(vararg t: String) = Spoken(true).let { s -> t.flatMapIndexed { i, x -> s.hear(x, i == t.lastIndex) } }
        assertEquals(listOf(Spoken.Text("Dear Sara,"), Spoken.Lines(1), Spoken.Text(" how are you")), hear("Dear Sara, new line how are you"))
        assertEquals(listOf(Spoken.Text("إنت فين."), Spoken.Mark("؟")), hear("إنت فين. علامة استفهام."))
        // a command may arrive in two parts
        assertEquals(listOf(Spoken.Text("تمام"), Spoken.Lines(1), Spoken.Text(" وبعدين")), hear("تمام سطر", " جديد", " وبعدين"))
        assertEquals("كتبت سطر", hear("كتبت سطر", "").joinToString("") { (it as Spoken.Text).text })
        assertEquals("كتبت سطر واحد", hear("كتبت سطر", " واحد").joinToString("") { (it as Spoken.Text).text })
        assertEquals(listOf(Spoken.DeleteThat), hear("Delete that."))
        assertEquals(listOf(Spoken.DeleteThat), hear("احذف هذا."))
        assertEquals(listOf(Spoken.Text("a new line")), Spoken(false).hear("a new line", true))
    }

    @Test
    fun deleteThatTakesTheLastSentence() {
        assertEquals("أول جملة.", "أول جملة. تاني جملة.".let { it.take(Spoken.beforeLastSentence(it)) })
        assertEquals(0, Spoken.beforeLastSentence("كلام من غير نقطة"))
        assertEquals("سطر\n", "سطر\nكمان ".let { it.take(Spoken.beforeLastSentence(it)) })
    }

    @Test
    fun emojiSearch() {
        val e = open("emoji-names.txt").useLines { EmojiNames(it) }
        for ((q, want) in listOf("قلب" to "❤️", "heart" to "❤️", "مصر" to "🇪🇬", "egypt" to "🇪🇬", "قطة" to "🐱", "pizza" to "🍕", "كورة" to "⚽", "عربية" to "🚗", "بيتزا" to "🍕", "fire" to "🔥", "نار" to "🔥")) {
            val got = e.search(q)
            assertTrue("$q $got", want in got)
        }
        assertEquals("👍🏽", EmojiNames.toned("👍")[2])
        assertEquals("👩🏽‍🚀", EmojiNames.toned("👩‍🚀")[2])
    }
}
