package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferences
import com.example.data.local.CompletionText
import com.example.data.local.SavedStudyCompletion
import com.example.data.prayers.PrayerSection
import com.example.data.prayers.PrayerService
import com.example.data.siddur.CHANUKAH_LIGHTING_ID
import com.example.data.siddur.SiddurService
import com.example.data.siddur.siddurAgenda
import com.example.domain.zmanim.CandleLightingEvent
import com.example.domain.zmanim.ZmanId
import com.example.domain.zmanim.ZmanResult
import com.example.domain.zmanim.ZmanimDay
import com.example.domain.zmanim.ZmanimPreferences
import com.example.domain.journal.UnfinishedStudies
import com.example.ui.siddur.SiddurPrayerList
import com.example.ui.siddur.sectionPreferenceKey
import com.example.ui.siddur.siddurPrefs
import com.example.ui.DailyRambamUiState
import com.example.ui.screens.MainContentList
import com.example.ui.theme.DailyRambamTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp")
class HomeResumeActionsTest {
    val compose = createComposeRule()
    @get:Rule val hostAndCompose = withComposeHost(compose)
    private var opened = 0
    private var resumed: String? = null
    private var settingsOpened = false
    private var personalOpened = false

    private fun show(
        savedDate: String? = null,
        completed: Boolean = false,
        personalCount: Int = 0,
        completionsAvailable: Boolean = false
    ): androidx.compose.runtime.MutableState<DailyRambamUiState> {
        val state = androidx.compose.runtime.mutableStateOf(DailyRambamUiState(
            selectedStudyDate = LocalDate.parse("2026-10-01"),
            preferences = UserPreferences(visibleStudies = setOf("tehillim")),
            bookmarkDates = savedDate?.let { mapOf("tehillim" to it) }.orEmpty(),
            completedBookmarks = if (completed) setOf("tehillim") else emptySet(),
            unfinishedStudies = if (completionsAvailable) UnfinishedStudies(1, LocalDate.parse("2026-09-30"), true) else null,
            savedCompletions = if (completionsAvailable) listOf(
                SavedStudyCompletion("tehillim", "2026-09-30", "י״ט בתשרי", "תהילים", "פסוק א׳",
                    listOf(CompletionText("1", "פסוק א׳", "טקסט", "טקסט")))
            ) else emptyList()
        ))
        compose.setContent {
            DailyRambamTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MainContentList(personalPsalmCount = personalCount, onOpenPersonalPsalms = { personalOpened = true }, uiState = state.value, onOpenChapter = {}, onOpenDailyLesson = {},
                        onResumeReading = {}, onOpenChumash = {}, onOpenTehillim = { opened++ },
                        onOpenTanya = {}, onOpenMitzvah = {}, onOpenSettings = { settingsOpened = true },
                        onResumeStudy = { resumed = it })
                }
            }
        }
        return state
    }

    @Test fun completionsOnlyAppearAfterOptIn() {
        val state = show(completionsAvailable = true)
        val summary = compose.onNodeWithTag("home_unfinished_studies")
        val saved = compose.onNodeWithContentDescription("פתח שיעורים להשלים")
        summary.assertDoesNotExist()
        saved.assertDoesNotExist()
        compose.runOnIdle {
            state.value = state.value.copy(preferences = state.value.preferences.copy(showStudyCompletions = true))
        }
        summary.assertExists()
        saved.assertExists()
    }

    @Test fun journalAndPreferencesButtonsHaveSeparateTouchAreas() {
        show()
        val journal = compose.onNodeWithTag("home_open_journal").fetchSemanticsNode().boundsInRoot
        val preferences = compose.onNodeWithTag("home_study_preferences").fetchSemanticsNode().boundsInRoot
        assertEquals(journal.center.y, preferences.center.y, 1f)
        org.junit.Assert.assertTrue(journal.left > preferences.right)
    }

    @Test fun fridayChanukahLightingLeadsOnePrayerListWithNoDuplicateShacharit() {
        val date = LocalDate.of(2026, 12, 4)
        val zone = ZoneId.of("Asia/Jerusalem")
        fun at(hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant()
        val times = ZmanimDay(
            date, ZmanimPreferences.defaultLocation,
            listOf(ZmanResult(ZmanId.DAWN, at(5)), ZmanResult(ZmanId.NOON, at(12)),
                ZmanResult(ZmanId.PLAG, at(15)), ZmanResult(ZmanId.SUNSET, at(17))),
            CandleLightingEvent(ZmanResult(ZmanId.CANDLES, at(16)), "כניסת שבת", false, 18)
        )
        val morning = siddurAgenda(date, at(10), times)
        assertEquals(listOf(SiddurService.SHACHARIT.id, SiddurService.MINCHA.id, CHANUKAH_LIGHTING_ID),
            morning.map { it.id })
        val afternoon = siddurAgenda(date, at(15), times)
        assertEquals(listOf(CHANUKAH_LIGHTING_ID, SiddurService.MINCHA.id), afternoon.map { it.id })
        assertEquals(emptyList<String>(), siddurAgenda(date, at(16), times).map { it.id })

        val ordinaryDate = date.minusWeeks(1)
        assertEquals(listOf(SiddurService.SHACHARIT.id, SiddurService.MINCHA.id),
            siddurAgenda(ordinaryDate, at(10), null).map { it.id })

        var destination: String? = null
        val legacy = PrayerSection("morning", "מודה אני", "", listOf("מודה אני"))
        compose.setContent {
            DailyRambamTheme {
                SiddurPrayerList(morning, listOf(PrayerService("shacharit", "שחרית", listOf(legacy))),
                    onOpen = { destination = it })
            }
        }
        compose.onNodeWithText("התפילה הבאה").assertExists()
        compose.onNodeWithText("כל התפילות").assertExists()
        compose.onNodeWithTag("home_next_prayer").assertExists()
        compose.onNodeWithTag("home_prayer_${SiddurService.MAARIV.id}").assertExists()
        compose.onNodeWithText("שחרית").assertDoesNotExist()
        compose.onAllNodesWithTag("home_prayer_${SiddurService.SHACHARIT.id}").assertCountEquals(1)
        val lighting = "home_prayer_$CHANUKAH_LIGHTING_ID"
        compose.onNodeWithTag("home_prayer_list").performScrollToNode(hasTestTag(lighting))
        compose.onNodeWithTag(lighting).performClick()
        assertEquals(CHANUKAH_LIGHTING_ID, destination)
    }

    @Test fun prayerRowsResumeOrOpenASelectedSectionDirectly() {
        val mincha = SiddurService.MINCHA
        val prefs = ApplicationProvider.getApplicationContext<android.content.Context>().siddurPrefs()
        val previous = prefs.getString(mincha.sectionPreferenceKey, null)
        prefs.edit().putString(mincha.sectionPreferenceKey, "tachanun-minchah").apply()
        var prayer: String? = null
        var section: Pair<String, String>? = null
        try {
            compose.setContent {
                DailyRambamTheme {
                    SiddurPrayerList(emptyList(), emptyList(), onOpen = { prayer = it },
                        onOpenSection = { id, anchor -> section = id to anchor })
                }
            }
            // By default a prayer opens at its beginning and the list offers no resume point.
            compose.onNodeWithTag("home_prayer_${mincha.id}_resume", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithTag("home_prayer_${mincha.id}").performClick()
            compose.runOnIdle { assertEquals(mincha.id, prayer) }
            compose.runOnIdle { prefs.edit().putBoolean(com.example.ui.siddur.REMEMBER_POSITION_KEY, true).commit() }
            compose.onNodeWithTag("home_prayer_${SiddurService.SHACHARIT.id}_resume", useUnmergedTree = true).assertTextContains("הודו", substring = true)
            compose.onNodeWithTag("home_prayer_${mincha.id}_resume", useUnmergedTree = true).assertTextContains("תחנון", substring = true)
            compose.onNodeWithTag("home_prayer_${mincha.id}_sections").performClick()
            compose.onNodeWithText("קטעי התפילה").assertExists()
            compose.onNodeWithTag("siddur_section_minchah-ashrei").performClick()
            compose.runOnIdle { assertEquals(mincha.id to "minchah-ashrei", section) }
        } finally {
            prefs.edit().putString(mincha.sectionPreferenceKey, previous).remove(com.example.ui.siddur.REMEMBER_POSITION_KEY).apply()
        }
    }

    @Test fun `personal chapters appear alongside daily only after adding an entry`() {
        show("2026-10-01", personalCount = 2)
        val daily = compose.onNodeWithTag("open_tehillim").fetchSemanticsNode().boundsInRoot
        val personal = compose.onNodeWithTag("home_personal_psalms").fetchSemanticsNode().boundsInRoot
        val resume = compose.onNodeWithTag("resume_tehillim").fetchSemanticsNode().boundsInRoot
        assertEquals(daily.center.y, personal.center.y, 1f)
        org.junit.Assert.assertTrue(personal.left > resume.right)
        org.junit.Assert.assertTrue(resume.left > daily.right)
        compose.onNodeWithTag("home_personal_psalms").performClick()
        org.junit.Assert.assertTrue(personalOpened)
        assertEquals(0, opened)
        compose.onNodeWithTag("study_metric_tehillim_0").assertDoesNotExist()
    }

    @Test fun `personal stays on the right when resume is absent`() {
        show(personalCount = 2)
        compose.onNodeWithTag("resume_tehillim").assertDoesNotExist()
        val personal = compose.onNodeWithTag("home_personal_psalms").fetchSemanticsNode().boundsInRoot
        val daily = compose.onNodeWithTag("open_tehillim").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(personal.left > daily.right)
        compose.onNodeWithTag("home_personal_psalms").performClick()
        org.junit.Assert.assertTrue(personalOpened)
    }

    @Test fun `completed bookmark hides only resume and preserves the personal entry`() {
        show("2026-10-01", completed = true, personalCount = 2)
        compose.onNodeWithTag("resume_tehillim").assertDoesNotExist()
        compose.onNodeWithTag("home_personal_psalms").assertExists()
        compose.onNodeWithTag("open_tehillim").assertExists()
    }

    @Test fun `empty personal list has no home action and title aligns to icon`() {
        show()
        compose.onNodeWithTag("home_personal_psalms").assertDoesNotExist()
        val title = compose.onNodeWithTag("study_title_tehillim", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val icon = compose.onNodeWithTag("study_icon_tehillim", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(title.center.y, icon.center.y, 1f)
    }

    @Test fun `unfinished today keeps daily lesson and resume independently available`() {
        show("2026-10-01")
        compose.onNodeWithTag("open_tehillim").assertExists()
        compose.onNodeWithTag("resume_tehillim").performClick()
        assertEquals("tehillim", resumed)
        assertEquals(0, opened)
        compose.onNodeWithTag("open_tehillim").performClick()
        assertEquals(1, opened)
    }

    @Test fun `previous lesson offers two independent actions with resume to the right`() {
        show("2026-09-29")
        val arrow = compose.onNodeWithTag("open_tehillim")
        val resume = compose.onNodeWithTag("resume_tehillim")
        org.junit.Assert.assertTrue(resume.fetchSemanticsNode().boundsInRoot.left > arrow.fetchSemanticsNode().boundsInRoot.right)
        resume.performClick()
        assertEquals("tehillim", resumed)
        assertEquals(0, opened)
        arrow.performClick()
        assertEquals(1, opened)
    }

    @Test fun `fresh lesson shows daily lesson and preferences opens existing settings`() {
        show()
        compose.onNodeWithTag("resume_tehillim").assertDoesNotExist()
        compose.onNodeWithTag("open_tehillim").performClick()
        assertEquals(1, opened)
        compose.onNodeWithTag("home_study_preferences").performClick()
        org.junit.Assert.assertTrue(settingsOpened)
    }

    @Test fun `completed lesson does not offer unfinished resume`() {
        show("2026-10-01", completed = true)
        compose.onNodeWithTag("resume_tehillim").assertDoesNotExist()
        compose.onNodeWithTag("open_tehillim").assertExists()
    }
}
