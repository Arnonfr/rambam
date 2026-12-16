package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ReadingStateManager
import com.example.data.local.ContentReadingAnchorManager
import com.example.data.local.SavedReadingAnchor
import com.example.data.local.StudyDayRecord
import com.example.data.local.StudyEnrollment
import com.example.data.local.StudyHistoryStore
import com.example.domain.journal.HebrewMonth
import com.example.domain.journal.StudyDayStatus
import com.example.domain.journal.StudyJournalRules
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StudyHistoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val sunday = LocalDate.of(2026, 12, 13)
    private val today = LocalDate.of(2026, 12, 16)

    private fun anchor(track: String, date: String, index: Int) =
        SavedReadingAnchor(false, track, "ויגש", "aliya_1", 1, "verse_$index", index, 0f, date, index.toLong() + 1)

    @Test fun positionsAndCompletionsOfTwoDaysStayApart() {
        val store = StudyHistoryStore.get(context)
        store.savePosition(anchor("chumash", "2026-12-13", 6), "פסוק כ״ד")
        store.markStarted("chumash", "2026-12-13")
        store.savePosition(anchor("chumash", "2026-12-14", 2), "פסוק ל״ג")
        store.setCompleted("chumash", "2026-12-14", true)
        assertEquals(6, store.record("chumash", "2026-12-13")!!.position!!.halachaIndex)
        assertTrue(store.record("chumash", "2026-12-13")!!.isPartial)
        assertTrue(store.record("chumash", "2026-12-14")!!.isCompleted)
        // A later position write never clears a completion.
        store.savePosition(anchor("chumash", "2026-12-14", 0), "פסוק ל״א")
        assertTrue(store.record("chumash", "2026-12-14")!!.isCompleted)
    }

    @Test fun openingALessonWithoutMovingIsNotProgress() {
        val store = StudyHistoryStore.get(context)
        store.savePosition(anchor("tanya", "2026-12-13", 0), "")
        assertFalse(store.record("tanya", "2026-12-13")!!.isPartial)
    }

    @Test fun previousVersionIsImportedOnceAndAnUndoIsNotRevived() {
        context.getSharedPreferences("rambam_reading_anchor", Context.MODE_PRIVATE).edit()
            .putString("completed_tanya", "2026-12-13").putString("completed_chumash", "")
            .putString("study_date_chumash", "2026-12-13").putString("chapter_id_chumash", "ויגש")
            .putInt("halacha_index_chumash", 6).putString("halacha_id_chumash", "verse_x").commit()
        context.getSharedPreferences("content_reading_anchors_v2", Context.MODE_PRIVATE).edit()
            .putString("anchor_viewport_chumash_1", """{"contentId":"viewport_chumash_1","assignmentDate":"2026-12-13","sectionId":"viewport","blockId":"b","blockIndex":7,"textOffset":44,"updatedAt":5}""").commit()
        val manager = ReadingStateManager(context)
        assertTrue(manager.isCompleted("tanya", "2026-12-13"))
        assertFalse(manager.isCompleted("chumash", "2026-12-13"))
        assertEquals(6, manager.getSavedAnchor("chumash", "2026-12-13")!!.halachaIndex)
        assertEquals(44, ContentReadingAnchorManager(context).get("viewport_chumash_1", "2026-12-13")!!.textOffset)
        manager.setCompleted("tanya", "2026-12-13", false)
        StudyHistoryStore.get(context).importCompleted(listOf("tanya" to "2026-12-13", "tanya" to "2026-12-12"))
        assertFalse(manager.isCompleted("tanya", "2026-12-13"))
        assertTrue(manager.isCompleted("tanya", "2026-12-12"))
    }

    @Test fun restoringADayReturnsItToPartialOrToNothing() {
        val store = StudyHistoryStore.get(context)
        store.savePosition(anchor("chumash", "2026-12-12", 3), "פסוק ד׳"); store.markStarted("chumash", "2026-12-12")
        val partial = store.record("chumash", "2026-12-12")
        store.setCompleted("chumash", "2026-12-12", true); store.setCompleted("tanya", "2026-12-12", true)
        store.restoreDay("chumash", "2026-12-12", partial); store.restoreDay("tanya", "2026-12-12", null)
        assertTrue(store.record("chumash", "2026-12-12")!!.isPartial)
        assertNull(store.record("chumash", "2026-12-12")!!.completed)
        assertNull(store.record("tanya", "2026-12-12"))
    }

    @Test fun removingAndReturningATrackLeavesNoDebtForTheGap() {
        val store = StudyHistoryStore.get(context)
        store.syncEnrollment(setOf("tanya", "chumash"), "2026-12-01")
        store.syncEnrollment(setOf("tanya"), "2026-12-05")
        store.syncEnrollment(setOf("tanya", "chumash"), "2026-12-10")
        val periods = store.enrollments()
        fun on(day: Int) = StudyJournalRules.enrolledOn(LocalDate.of(2026, 12, day), today, periods)
        assertEquals(setOf("tanya", "chumash"), on(4))
        assertEquals(setOf("tanya"), on(5)); assertEquals(setOf("tanya"), on(9))
        assertEquals(setOf("tanya", "chumash"), on(10))
        assertEquals(emptySet<String>(), on(17))
    }

    @Test fun calendarNeverInventsMissingLessons() {
        val visible = setOf("chumash", "tanya")
        val joined = listOf(StudyEnrollment("chumash", "2026-12-14", null), StudyEnrollment("tanya", "2026-12-14", null))
        val before = StudyJournalRules.summary(sunday, today, emptyList(), joined, visible)
        assertTrue(before.remaining.isEmpty()); assertFalse(before.documented); assertFalse(before.allDone)
        assertEquals(StudyDayStatus.NO_RECORD, StudyJournalRules.status(sunday, today, null, false))
        val enrolled = StudyJournalRules.summary(today, today, listOf(StudyDayRecord("tanya", today.toString(), completed = true)), joined, visible)
        assertEquals(listOf("chumash"), enrolled.remaining)
        val future = StudyJournalRules.summary(today.plusDays(1), today, emptyList(), joined, visible)
        assertTrue(future.remaining.isEmpty()); assertFalse(future.documented)
        val manual = StudyJournalRules.summary(sunday, today, visible.map { StudyDayRecord(it, sunday.toString(), completed = true) }, joined, visible)
        assertTrue(manual.allDone)
    }

    @Test fun unfinishedLineCountsOnlyStartedLessonsOfEarlierDays() {
        fun partial(track: String, date: LocalDate) = StudyDayRecord(track, date.toString(), started = true)
        val visible = setOf("chumash", "tanya")
        assertNull(StudyJournalRules.unfinished(listOf(partial("chumash", today)), today, visible))
        assertEquals("נותרו 2 שיעורים להשלמה מאתמול", StudyJournalRules.unfinished(
            listOf(partial("chumash", today.minusDays(1)), partial("tanya", today.minusDays(1)), partial("one", today.minusDays(1))), today, visible)!!.text)
        val several = StudyJournalRules.unfinished(listOf(partial("chumash", sunday), partial("tanya", today.minusDays(1))), today, visible)!!
        assertEquals("2 שיעורים להמשך", several.text); assertEquals(today.minusDays(1), several.latestDate)
    }

    @Test fun hebrewMonthsCoverShortFullAndLeapMonths() {
        val tevet = HebrewMonth.of(sunday)
        assertEquals("טבת תשפ״ז", tevet.title); assertEquals(29, tevet.length)
        assertEquals(LocalDate.of(2026, 12, 11), tevet.firstDay); assertEquals(5, tevet.leadingBlanks)
        assertEquals(3, HebrewMonth.dayOfMonth(sunday))
        var month = tevet
        val names = (1..9).map { month = month.next(); month.name }
        assertEquals(listOf("שבט", "אדר א׳", "אדר ב׳", "ניסן", "אייר", "סיוון", "תמוז", "אב", "אלול"), names)
        assertEquals("תשרי תשפ״ח", month.next().title)
        assertEquals(30, HebrewMonth.of(LocalDate.of(2027, 2, 8)).length)
        assertEquals("אדר", HebrewMonth.of(LocalDate.of(2026, 3, 1)).name)
        assertEquals(tevet, tevet.next().previous())
    }
}
