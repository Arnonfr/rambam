package com.example

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferencesRepository
import com.example.ui.HomeTab
import com.example.ui.screens.FloatingDarkNavBar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeUnavailableTabsTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun prayersOpenInTesterBuildsWhilePodcastsStayBlocked() {
        val selections = mutableListOf<HomeTab>()
        composeRule.setContent { FloatingDarkNavBar(HomeTab.STUDY, onSelectTab = { selections.add(it) }) }
        composeRule.onNodeWithText("תפילות").performClick()
        composeRule.onNodeWithText("פודקאסטים").performClick()
        composeRule.runOnIdle {
            assertEquals("בבניה", ShadowToast.getTextOfLatestToast())
            assertEquals(listOf(HomeTab.PRAYERS), selections)
        }
        composeRule.onNodeWithText("שיעורים").performClick()
        composeRule.runOnIdle { assertEquals(listOf(HomeTab.PRAYERS, HomeTab.STUDY), selections) }
    }

    @Test fun newPrayersBadgeDisappearsAfterThreeStoredVisits() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = UserPreferencesRepository(context)
        val showBadge = mutableStateOf(preferences.showNewPrayersBadge.first())
        composeRule.setContent { FloatingDarkNavBar(HomeTab.STUDY, {},
            showNewPrayersBadge = showBadge.value) }

        val badge = composeRule.onNodeWithTag("home_prayers_new_badge", useUnmergedTree = true)
        badge.assertExists()
        repeat(2) {
            preferences.recordPrayersTabVisit()
            assertTrue(preferences.showNewPrayersBadge.first())
        }
        preferences.recordPrayersTabVisit()
        val stillNew = UserPreferencesRepository(context).showNewPrayersBadge.first()
        assertFalse(stillNew)
        composeRule.runOnIdle { showBadge.value = stillNew }
        badge.assertDoesNotExist()
    }
}
