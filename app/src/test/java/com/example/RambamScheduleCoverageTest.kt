package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.domain.schedule.DailyScheduleEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Dates missing from the bundled schedule silently fall back to an unrelated chapter. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RambamScheduleCoverageTest {
    private val engine = DailyScheduleEngine(ApplicationProvider.getApplicationContext())
    private fun lesson(date: LocalDate, track: String) = engine.getDailyLesson(
        date.atTime(12, 0).atZone(ZoneId.of("Asia/Jerusalem")).toInstant(), ZoneId.of("Asia/Jerusalem"), track)

    @Test fun scheduleContinuesThroughTheNextYearsAsOnChabadOrg() {
        val first = LocalDate.of(2027, 1, 1)
        assertEquals("כ״ב בטבת תשפ״ז", lesson(first, "one").hebrewDate)
        assertEquals(listOf("nedarim" to 9), lesson(first, "one").chapters.map { it.sectionId to it.chapterNumber })
        assertEquals(listOf(6, 7, 8), lesson(first, "three").chapters.map { it.chapterNumber })
        assertEquals("kiddush_hachodesh", lesson(LocalDate.of(2027, 3, 10), "three").chapters.first().sectionId)
        assertEquals("א׳ באדר ב׳ תשפ״ז", lesson(LocalDate.of(2027, 3, 10), "three").hebrewDate)
        assertEquals("י״ג בטבת תשפ״ט", lesson(LocalDate.of(2028, 12, 31), "one").hebrewDate)
    }

    @Test fun namesWithCommasKeepTheirChapterNumbers() {
        // "Tefillin, Mezuzah and the Torah Scroll 3" was read as chapter 1 plus a stray entry.
        assertEquals(listOf("tefillin" to 3), lesson(LocalDate.of(2026, 4, 23), "one").chapters.map { it.sectionId to it.chapterNumber })
    }

    @Test fun orderOfPrayerUsesItsOwnFiveParts() {
        val first = LocalDate.of(2027, 2, 11)
        val parts = (0L..2L).flatMap { lesson(first.plusDays(it), "three").chapters }
        assertEquals(
            listOf("milah_2", "milah_3", "order_of_prayer_1", "order_of_prayer_2", "order_of_prayer_3",
                "order_of_prayer_4", "order_of_prayer_5", "shabbat_1", "shabbat_2"),
            parts.map { "${it.sectionId}_${it.chapterNumber}" }
        )
        assertEquals(
            listOf("חלק א׳", "חלק ב׳", "חלק ג׳", "חלק ד׳", "חלק ה׳"),
            parts.filter { it.sectionId == "order_of_prayer" }.map { it.chapterHebrew }
        )
    }
}
