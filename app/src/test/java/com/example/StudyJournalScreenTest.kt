package com.example

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.chumash.ChumashRepository
import com.example.data.local.SavedReadingAnchor
import com.example.data.local.StudyDayRecord
import com.example.data.local.StudyEnrollment
import com.example.data.local.StudyHistoryStore
import com.example.data.local.UserPreferences
import com.example.domain.journal.*
import com.example.ui.DailyRambamUiState
import com.example.ui.screens.ChumashReaderScreen
import com.example.ui.screens.MainContentList
import com.example.ui.screens.StudyJournalScreen
import com.example.ui.theme.DailyRambamTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "iw-rIL-w390dp-h860dp-xhdpi")
class StudyJournalScreenTest {
    val compose = createComposeRule()
    @get:Rule val host = withComposeHost(compose)
    private val sunday = LocalDate.of(2026, 12, 13)
    private val today = LocalDate.of(2026, 12, 16)
    private val visible = setOf("chumash", "tanya", "hayom_yom")
    private val enrolled = visible.map { StudyEnrollment(it, "2026-12-11", null) }
    private var opened: String? = null
    private var toggled: String? = null
    private var completedDay = 0
    private var undone = 0
    private var selected: LocalDate? = null
    private var forward: Boolean? = null

    private fun journal(undo: JournalUndo? = null, resume: String = "המשך מפסוק כ״ד"): StudyJournalState {
        val month = HebrewMonth.of(sunday)
        fun done(day: Int, vararg tracks: String) = tracks.map { StudyDayRecord(it, "2026-12-$day", completed = true) }
        val records = (done(11, "chumash", "hayom_yom") + done(13, "tanya") + StudyDayRecord("chumash", "2026-12-13", started = true) +
            done(14, "chumash", "tanya", "hayom_yom") + done(15, "tanya", "hayom_yom") + done(16, "hayom_yom")).groupBy { it.studyDate }
        return StudyJournalState(month, sunday, today,
            summaries = month.days.associateWith { StudyJournalRules.summary(it, today, records["$it"].orEmpty(), enrolled, visible) },
            studies = listOf(
                JournalStudy("chumash", "חומש", "פרשת ויגש · ראשון", StudyDayStatus.PARTIAL, resume),
                JournalStudy("tanya", "תניא", "ג׳ בטבת", StudyDayStatus.COMPLETED),
                JournalStudy("hayom_yom", "היום יום", "ג׳ בטבת", StudyDayStatus.NOT_STARTED)), undo = undo)
    }

    private fun show(state: StudyJournalState) = compose.setContent { DailyRambamTheme {
        StudyJournalScreen(state, today, {}, { selected = it }, { forward = it }, { opened = it }, { toggled = it }, { completedDay++ }, { undone++ })
    } }

    @Test fun cardOpensTheReaderAndTheCircleOnlyMarks() {
        show(journal())
        compose.onRoot().captureRoboImage(filePath = "build/outputs/journal/calendar.png")
        compose.onNodeWithTag("journal_month").assertTextEquals("טבת תשפ״ז")
        compose.onNodeWithTag("journal_count").assertTextEquals("1 מתוך 3 נלמדו")
        compose.onNodeWithTag("journal_toggle_chumash").assertIsOff().performClick()
        assertEquals("chumash", toggled); assertNull(opened)
        compose.onNodeWithTag("journal_toggle_tanya").assertIsOn()
        compose.onNodeWithTag("journal_resume_chumash").performClick(); assertEquals("chumash", opened)
        opened = null; toggled = null
        compose.onNodeWithTag("journal_study_tanya").performTouchInput { click(center) }
        assertEquals("tanya", opened); assertNull(toggled)
        compose.onNodeWithTag("study_journal").performScrollToNode(hasTestTag("journal_complete_day"))
        compose.onNodeWithTag("journal_complete_day").performClick(); assertEquals(1, completedDay)
    }

    @Test fun calendarRunsRightToLeftAndIsDescribedInWords() {
        show(journal())
        val first = compose.onNodeWithTag("journal_day_2026-12-13").fetchSemanticsNode().boundsInRoot
        val last = compose.onNodeWithTag("journal_day_2026-12-19").fetchSemanticsNode().boundsInRoot
        assertTrue(first.left > last.right); assertEquals(first.top, last.top, 1f)
        compose.onNodeWithContentDescription("יום ראשון, ג׳ בטבת, נותר: חומש, היום יום").assertIsSelected()
        compose.onNodeWithContentDescription("יום שני, ד׳ בטבת, הכול נלמד").performClick()
        assertEquals(sunday.plusDays(1), selected)
        compose.onNodeWithContentDescription("יום חמישי, ז׳ בטבת, יום עתידי").assertExists()
        compose.onNodeWithTag("journal_previous_month").performClick(); assertEquals(false, forward)
        compose.onNodeWithTag("journal_today").performClick(); assertEquals(today, selected)
    }

    @Test fun largeFontKeepsSeparateTouchAreasAndUndo() {
        RuntimeEnvironment.setFontScale(1.6f)
        show(journal(JournalUndo(sunday, "כל השיעורים סומנו כנלמדו", emptyList()), "המשך מפרק כ״ג, פסוק ד׳"))
        compose.onNodeWithTag("journal_undo").performClick(); assertEquals(1, undone)
        compose.onNodeWithTag("study_journal").performScrollToNode(hasTestTag("journal_study_chumash"))
        compose.onRoot().captureRoboImage(filePath = "build/outputs/journal/large-font.png")
        val resume = compose.onNodeWithTag("journal_resume_chumash").fetchSemanticsNode().boundsInRoot
        val toggle = compose.onNodeWithTag("journal_toggle_chumash").fetchSemanticsNode().boundsInRoot
        assertFalse(resume.overlaps(toggle))
    }

    @Test fun homeOffersTheJournalAndTheUnfinishedLine() {
        var date: LocalDate? = today.plusDays(9)
        compose.setContent { DailyRambamTheme {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
            MainContentList(onOpenJournal = { date = it }, uiState = DailyRambamUiState(selectedStudyDate = today, effectiveToday = today,
                preferences = UserPreferences(visibleStudies = visible, showStudyCompletions = true),
                unfinishedStudies = UnfinishedStudies(2, today.minusDays(1), true)),
                onOpenChapter = {}, onOpenDailyLesson = {}, onResumeReading = {}, onOpenChumash = {}, onOpenTehillim = {},
                onOpenTanya = {}, onOpenMitzvah = {}, onOpenSettings = {})
            }
        } }
        compose.onRoot().captureRoboImage(filePath = "build/outputs/journal/home.png")
        compose.onNodeWithText("נותרו 2 שיעורים להשלמה מאתמול").performClick()
        assertEquals(today.minusDays(1), date)
        compose.onNodeWithTag("home_open_journal").performClick(); assertNull(date)
    }

    @Test fun theStopIsMarkedOnceAndStaysPutDuringTheVisit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val lesson = runBlocking { ChumashRepository(context).getDailyChumashLesson(sunday)!! }
        val store = StudyHistoryStore.get(context)
        var visit by mutableIntStateOf(1)
        compose.setContent { DailyRambamTheme { key(visit) { if (visit > 0) ChumashReaderScreen(
            chumashLesson = lesson, selectedAliyaIndex = lesson.currentAliyaIndex, preferences = UserPreferences(), isLoading = false,
            onSelectAliya = {}, onChangeFontSize = {}, onToggleAliyaCompletion = { _, _ -> }, onBack = {},
            onSavePosition = { verse, aliya -> store.savePosition(SavedReadingAnchor(false, "chumash", lesson.parashaName,
                "aliya", aliya.aliyaIndex, verse.positionId, aliya.verses.indexOf(verse), 0f, lesson.date, System.currentTimeMillis()), "פסוק ${verse.verseHebrew}") }) } } }
        fun settle() { compose.mainClock.advanceTimeBy(600); compose.waitForIdle() }
        fun scrollTo(index: Int) { compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index); settle() }
        settle()
        compose.onNodeWithTag("stopped_here", useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { visit = 2 }; settle()
        compose.onNodeWithTag("stopped_here", useUnmergedTree = true).assertDoesNotExist() // opened twice, never read
        assertNotEquals(true, store.record("chumash", "$sunday")?.isPartial)
        scrollTo(5)
        assertTrue(store.record("chumash", "$sunday")!!.isPartial)
        compose.runOnIdle { visit = 0 }; settle(); compose.runOnIdle { visit = 3 }; settle()
        compose.onAllNodesWithTag("stopped_here", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("כאן עצרת", useUnmergedTree = true).assertIsDisplayed()
        val top = compose.onNodeWithTag("stopped_here", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        assertTrue("below the fixed header", top >= 54 * compose.density.density)
        compose.onRoot().captureRoboImage(filePath = "build/outputs/journal/reader.png")
        scrollTo(8); scrollTo(5)
        compose.onAllNodesWithTag("stopped_here", useUnmergedTree = true).assertCountEquals(1)
        store.setCompleted("chumash", "$sunday", true)
        compose.runOnIdle { visit = 4 }; settle()
        compose.onNodeWithTag("stopped_here", useUnmergedTree = true).assertDoesNotExist()
    }
}
