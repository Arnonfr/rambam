package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.HomeTab
import com.example.ui.screens.FloatingDarkNavBar
import org.junit.Assert.assertEquals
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
}
