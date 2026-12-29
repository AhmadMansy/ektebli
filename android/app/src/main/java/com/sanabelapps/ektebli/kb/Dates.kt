package com.sanabelapps.ektebli.kb

import java.time.LocalDateTime
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.util.Locale

/** Today, for a word like "date" or a {date} in a shortcut. Western digits, like the rest of what phones write in Egypt. */
object Dates {
    private val HIJRI_AR = "محرم,صفر,ربيع الأول,ربيع الآخر,جمادى الأولى,جمادى الآخرة,رجب,شعبان,رمضان,شوال,ذو القعدة,ذو الحجة".split(',')
    private val HIJRI_EN = "Muharram,Safar,Rabi al-Awwal,Rabi al-Thani,Jumada al-Ula,Jumada al-Akhirah,Rajab,Shaban,Ramadan,Shawwal,Dhu al-Qadah,Dhu al-Hijjah".split(',')
    private val MONTH_AR = "يناير,فبراير,مارس,أبريل,مايو,يونيو,يوليو,أغسطس,سبتمبر,أكتوبر,نوفمبر,ديسمبر".split(',')
    private val DAY_AR = "الاثنين,الثلاثاء,الأربعاء,الخميس,الجمعة,السبت,الأحد".split(',')

    fun date(now: LocalDateTime, ar: Boolean): String =
        if (ar) "${now.dayOfMonth} ${MONTH_AR[now.monthValue - 1]} ${now.year}" else now.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))

    /** Umm al-Qura; the day may differ by one from a local sighting. */
    fun hijri(now: LocalDateTime, ar: Boolean): String = HijrahDate.from(now).let {
        "${it[ChronoField.DAY_OF_MONTH]} ${(if (ar) HIJRI_AR else HIJRI_EN)[it[ChronoField.MONTH_OF_YEAR] - 1]} ${it[ChronoField.YEAR]}${if (ar) " هـ" else " AH"}"
    }

    fun time(now: LocalDateTime, ar: Boolean): String {
        val h = now.hour.let { if (it % 12 == 0) 12 else it % 12 }
        return "$h:%02d ".format(Locale.ROOT, now.minute) + if (ar) (if (now.hour < 12) "ص" else "م") else if (now.hour < 12) "AM" else "PM"
    }

    fun day(now: LocalDateTime, ar: Boolean): String = if (ar) DAY_AR[now.dayOfWeek.value - 1] else now.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))

    private val DATE = setOf("تاريخ", "التاريخ", "date").map(::fold)
    private val HIJRI = setOf("هجري", "الهجري", "hijri").map(::fold)
    private val TIME = setOf("الساعة", "الوقت", "time").map(::fold)

    /** What [word] may stand for now; offered in the bar, never written by itself. */
    fun offers(word: String, now: LocalDateTime): List<String> {
        val f = fold(word)
        val ar = isArabic(word)
        return when (f) {
            in DATE -> listOf(date(now, ar), hijri(now, ar))
            in HIJRI -> listOf(hijri(now, ar))
            in TIME -> listOf(time(now, ar))
            else -> emptyList()
        }
    }

    /** Fills {date}, {hijri}, {time} and {day} in a person's own text, in the language of the text around them. */
    fun fill(text: String, now: LocalDateTime): String {
        if ('{' !in text) return text
        val ar = isArabic(text.replace(MARK, "")) || AR.containsMatchIn(text)
        return MARK.replace(text) {
            when (it.groupValues[1].lowercase()) {
                "date", "تاريخ" -> date(now, ar)
                "hijri", "هجري" -> hijri(now, ar)
                "time", "ساعة" -> time(now, ar)
                "day", "يوم" -> day(now, ar)
                else -> it.value
            }
        }
    }
    private val MARK = Regex("\\{([^{}\\s]{2,8})\\}")
    private val AR = Regex("\\{(تاريخ|هجري|ساعة|يوم)\\}")
}
