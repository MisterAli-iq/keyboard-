package com.example.engine

import android.icu.util.IslamicCalendar
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class QuickDateTimeChip(
    val id: String,
    val label: String,
    val value: String
)

/**
 * Generates ready-to-insert Gregorian date, Arabic date, Hijri date, and current time snippets.
 */
object DateTimeQuickInserter {

    private val hijriMonthsAr = arrayOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر",
        "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان",
        "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )

    private val gregorianMonthsAr = arrayOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    fun buildQuickChips(nowMillis: Long = System.currentTimeMillis()): List<QuickDateTimeChip> {
        val date = Date(nowMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }

        val numericDate = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(date)
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val year = cal.get(Calendar.YEAR)
        val arabicGregorian = "$day ${gregorianMonthsAr[monthIdx]} $year"

        val hour24 = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val amPmAr = if (hour24 < 12) "ص" else "م"
        val timeAr = String.format(Locale.US, "%d:%02d %s", hour12, minute, amPmAr)

        val hijriText = formatHijriDate(nowMillis)

        return listOf(
            QuickDateTimeChip("time", "الوقت", timeAr),
            QuickDateTimeChip("greg_num", "ميلادي", numericDate),
            QuickDateTimeChip("greg_ar", "تاريخ عربي", arabicGregorian),
            QuickDateTimeChip("hijri", "هجري", hijriText)
        )
    }

    fun formatHijriDate(nowMillis: Long = System.currentTimeMillis()): String {
        return try {
            val islamic = IslamicCalendar().apply { timeInMillis = nowMillis }
            val hDay = islamic.get(IslamicCalendar.DAY_OF_MONTH)
            val hMonth = islamic.get(IslamicCalendar.MONTH).coerceIn(0, 11)
            val hYear = islamic.get(IslamicCalendar.YEAR)
            "$hDay ${hijriMonthsAr[hMonth]} $hYear هـ"
        } catch (_: Throwable) {
            try {
                val instant = java.time.Instant.ofEpochMilli(nowMillis)
                val localDate = instant.atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                val hijrah = java.time.chrono.HijrahDate.from(localDate)
                val hDay = hijrah.get(java.time.temporal.ChronoField.DAY_OF_MONTH)
                val hMonth = (hijrah.get(java.time.temporal.ChronoField.MONTH_OF_YEAR) - 1).coerceIn(0, 11)
                val hYear = hijrah.get(java.time.temporal.ChronoField.YEAR)
                "$hDay ${hijriMonthsAr[hMonth]} $hYear هـ"
            } catch (_: Throwable) {
                SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(nowMillis))
            }
        }
    }
}
