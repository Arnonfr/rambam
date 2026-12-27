package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StudyHistoryStore
import com.example.domain.journal.StudyDayStatus
import com.example.ui.DailyRambamUiState
import com.example.ui.DailyRambamViewModel
import com.example.ui.HomeTab
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The acceptance scenario, through the real view model and the real local storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StudyJournalFlowTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val sunday = LocalDate.of(2026, 12, 13)
    private val monday = sunday.plusDays(1)
    private lateinit var vm: DailyRambamViewModel
    private val state get() = vm.uiState.value

    private fun await(what: String, predicate: (DailyRambamUiState) -> Boolean) {
        val end = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60))
            if (predicate(state)) return
            Thread.sleep(10)
        }
        fail("Timed out: $what")
    }

    private fun start() {
        vm = DailyRambamViewModel(app)
        await("initial load") { !it.isLoading && it.dailyLesson != null && it.dailyChumash != null && !it.isChumashLoading }
    }

    private fun select(date: LocalDate) {
        vm.setSelectedStudyDate(date)
        await("lessons of $date") { it.dailyChumash?.date == "$date" && it.dailyTanya?.date == "$date" && !it.isChumashLoading && !it.isTanyaLoading }
    }

    private fun openJournal(date: LocalDate) {
        vm.openJournal(date)
        await("journal") { it.journal?.selectedDate == date && it.journal!!.studies.isNotEmpty() }
    }

    private fun study(track: String) = state.journal!!.studies.first { it.track == track }

    private fun readChumash(verseIndex: Int) {
        val lesson = state.dailyChumash!!
        vm.openChumashReader(); await("reader") { it.isChumashReaderOpen }
        val aliya = lesson.todayAliya!!
        vm.saveChumashPosition(aliya.verses[verseIndex], aliya, lesson)
        StudyHistoryStore.get(app).markStarted("chumash", lesson.date)
        vm.closeChumashReader(); await("closed") { !it.isReaderOpen }
    }

    @Before fun setUp() = start()

    @Test fun openingPrayersUpdatesTheSelectedTabAndConsumesTheNewBadge() {
        await("new prayers badge") { it.showNewPrayersBadge }
        repeat(3) { visit ->
            vm.selectHomeTab(HomeTab.PRAYERS)
            assertEquals(HomeTab.PRAYERS, state.selectedTab)
            if (visit < 2) {
                assertTrue(state.showNewPrayersBadge)
                vm.selectHomeTab(HomeTab.STUDY)
            }
        }
        await("prayers badge after three visits") { !it.showNewPrayersBadge }
    }

    @Test fun eachDayKeepsItsPlaceAndItsCheckAfterRestart() {
        select(sunday)
        readChumash(4)
        vm.toggleTanyaCompletion()
        val stopped = state.dailyChumash!!.todayAliya!!.verses[4]
        select(monday)
        readChumash(2)
        vm.toggleTanyaCompletion()
        val mondayVerse = state.dailyChumash!!.todayAliya!!.verses[2]

        androidx.lifecycle.ViewModelStore().apply { put("previous", vm) }.clear()
        start() // a new view model reads only what was stored
        val home = state.selectedStudyDate
        openJournal(sunday)
        assertEquals(StudyDayStatus.COMPLETED, study("tanya").status)
        assertEquals("המשך מפסוק ${stopped.verseHebrew}", study("chumash").resumeText)

        vm.openJournalStudy("chumash"); await("journal reader") { it.isChumashReaderOpen }
        assertEquals("$sunday", state.dailyChumash!!.date)
        assertEquals(stopped.positionId, state.latestChumashPosition!!.halachaId)
        val lesson = state.dailyChumash!!; val aliya = lesson.todayAliya!!
        vm.saveChumashPosition(aliya.verses[6], aliya, lesson)
        vm.closeChumashReader()
        await("updated journal") { !it.isReaderOpen && it.journal?.studies?.any { s -> s.resumeText == "המשך מפסוק ${aliya.verses[6].verseHebrew}" } == true }
        assertEquals(sunday, state.journal!!.selectedDate)

        vm.selectJournalDate(monday)
        await("monday") { it.journal?.selectedDate == monday && it.journal!!.studies.isNotEmpty() }
        assertEquals("המשך מפסוק ${mondayVerse.verseHebrew}", study("chumash").resumeText)
        assertEquals(StudyDayStatus.COMPLETED, study("tanya").status)

        vm.closeJournal(); await("home") { it.journal == null && it.selectedStudyDate == home }
    }

    @Test fun markingAWholeDayCanBeUndoneIncludingPartialRambam() {
        vm.selectTrack("one")
        select(sunday)
        val three = vm.getLessonForDate(sunday, "three")!!
        val first = "${three.chapters[0].sectionId}_${three.chapters[0].chapterNumber}"
        openJournal(sunday)
        // Opening three chapters from the journal does not change the preferred track.
        vm.openJournalStudy("three"); await("three") { it.activeChapter != null && it.activeLesson?.track == "three" }
        assertEquals("one", state.preferences.selectedTrack)
        assertEquals(3, state.activeChaptersList.size)
        vm.markChapterCompleted(first); await("first chapter") { first in it.completedChapterIds }
        vm.closeReader()
        await("partial three") { it.journal?.studies?.any { s -> s.track == "three" && s.status == StudyDayStatus.PARTIAL } == true }
        assertTrue(study("three").subtitle.contains("1 מתוך 3"))
        val before = state.journal!!.studies

        vm.completeJournalDay()
        await("all done") { it.journal!!.undo != null && it.journal!!.studies.all { s -> s.status == StudyDayStatus.COMPLETED } && it.journal!!.summaries[sunday]?.allDone == true }
        assertNotEquals(true, state.journal!!.summaries[monday]?.allDone)
        vm.undoJournalChange()
        await("restored") { it.journal!!.undo == null && it.journal!!.studies == before }
    }

    @Test fun aLateSaveStaysWithItsOwnLesson() {
        select(sunday)
        val old = state.dailyChumash!!
        select(monday)
        vm.saveChumashPosition(old.todayAliya!!.verses[3], old.todayAliya!!, old)
        val history = StudyHistoryStore.get(app)
        assertEquals(3, history.record("chumash", "$sunday")!!.position!!.halachaIndex)
        assertNull(history.record("chumash", "$monday")?.position)
    }
}
