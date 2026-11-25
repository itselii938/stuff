package com.eli.che1

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eli.che1.ui.Che1TestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Che1MainActivitySmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivity_rendersAndSwitchesAcrossAllThreeTabs() {
        composeRule.onNodeWithTag(Che1TestTags.TAB_PARKING).assertIsDisplayed()
        composeRule.onNodeWithTag(Che1TestTags.TAB_OBD).assertIsDisplayed()
        composeRule.onNodeWithTag(Che1TestTags.TAB_TRIPS_EV).assertIsDisplayed()

        composeRule.onNodeWithTag(Che1TestTags.TAB_OBD).performClick()
        composeRule.onNodeWithTag(Che1TestTags.OBD_STATUS_CARD).assertIsDisplayed()

        composeRule.onNodeWithTag(Che1TestTags.TAB_TRIPS_EV).performClick()
        composeRule.onNodeWithTag(Che1TestTags.TRIPS_SUMMARY_CARD).assertIsDisplayed()

        composeRule.onNodeWithTag(Che1TestTags.TAB_PARKING).performClick()
        composeRule.onNodeWithTag(Che1TestTags.PARKING_SAVE_GPS_BTN).assertIsDisplayed()
    }
}
