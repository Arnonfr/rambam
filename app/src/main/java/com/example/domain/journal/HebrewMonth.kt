package com.example.domain.journal

import android.icu.util.HebrewCalendar
import android.icu.util.TimeZone
import com.example.ui.util.HebrewNumberFormatter
import java.time.LocalDate
import java.time.ZoneOffset

/** One month of the Hebrew calendar, mapped to the civil study dates that the app uses. */
data class HebrewMonth(val firstDay: LocalDate, val length: Int, val name: String, val yearName: String) {
    val title: String get() = "$name $yearName"
    val lastDay: LocalDate get() = firstDay.plusDays(length - 1L)
    val days: List<LocalDate> get() = (0 until length).map { firstDay.plusDays(it.toLong()) }
    /** Empty cells before the first day in a week that starts on Sunday. */
    val leadingBlanks: Int get() = firstDay.dayOfWeek.value % 7
    operator fun contains(date: LocalDate): Boolean = date in firstDay..lastDay
    fun next(): HebrewMonth = of(lastDay.plusDays(1))
    fun previous(): HebrewMonth = of(firstDay.minusDays(1))

    companion object {
        private fun calendar(date: LocalDate) = HebrewCalendar(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }

        fun dayOfMonth(date: LocalDate): Int = calendar(date).get(HebrewCalendar.DAY_OF_MONTH)

        fun monthName(date: LocalDate): String = monthName(calendar(date))

        fun of(date: LocalDate): HebrewMonth {
            val calendar = calendar(date)
            return HebrewMonth(date.minusDays(calendar.get(HebrewCalendar.DAY_OF_MONTH) - 1L),
                calendar.getActualMaximum(HebrewCalendar.DAY_OF_MONTH), monthName(calendar),
                yearName(calendar.get(HebrewCalendar.YEAR)))
        }

        private fun yearName(year: Int): String = HebrewNumberFormatter.toHebrewNumeral(year % 1000)
            .let { if (it.length > 1) "${it.dropLast(1)}״${it.last()}" else "$it׳" }

        private fun monthName(calendar: HebrewCalendar): String {
            val year = calendar.get(HebrewCalendar.YEAR)
            val leap = (7 * year + 1) % 19 < 7
            return when (calendar.get(HebrewCalendar.MONTH)) {
                HebrewCalendar.TISHRI -> "תשרי"
                HebrewCalendar.HESHVAN -> "חשוון"
                HebrewCalendar.KISLEV -> "כסלו"
                HebrewCalendar.TEVET -> "טבת"
                HebrewCalendar.SHEVAT -> "שבט"
                HebrewCalendar.ADAR_1 -> "אדר א׳"
                HebrewCalendar.ADAR -> if (leap) "אדר ב׳" else "אדר"
                HebrewCalendar.NISAN -> "ניסן"
                HebrewCalendar.IYAR -> "אייר"
                HebrewCalendar.SIVAN -> "סיוון"
                HebrewCalendar.TAMUZ -> "תמוז"
                HebrewCalendar.AV -> "אב"
                else -> "אלול"
            }
        }
    }
}
