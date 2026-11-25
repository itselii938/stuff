package com.eli.sms

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eli.sms.ui.ConversationListScreen
import com.eli.sms.ui.SmsTestTags
import com.eli.sms.ui.theme.SmsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConversationListScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleConversations(): List<ConversationSummary> = listOf(
        ConversationSummary(
            threadId = 1L,
            addresses = listOf("+15550101"),
            displayName = "Alice [Work]",
            snippet = "See you at 5",
            timestampMs = 1_700_000_100_000L,
            unreadCount = 3,
            isPinned = true
        ),
        ConversationSummary(
            threadId = 2L,
            addresses = listOf("+15550102"),
            displayName = "Bob",
            snippet = "Older msg %_'[test]",
            timestampMs = 1_700_000_200_000L,
            unreadCount = 0,
            draftText = "On my way"
        ),
        ConversationSummary(
            threadId = 3L,
            addresses = listOf("+15550103"),
            displayName = "Archived Thread",
            snippet = "Old archive",
            timestampMs = 1_700_000_050_000L,
            unreadCount = 0,
            isArchived = true
        )
    )

    @Test
    fun rendersConversationsWithUnreadBadgeAndDraftIndicator() {
        val convos = sampleConversations()
        val initialVisible = SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.ALL, "")
        val uiState = SmsUiState(
            isDefaultSmsApp = true,
            hasReadContactsPermission = true,
            hasPostNotificationsPermission = true,
            conversations = convos,
            visibleConversations = initialVisible
        )

        composeRule.setContent {
            SmsTheme(darkTheme = false, dynamicColor = false) {
                ConversationListScreen(
                    state = uiState,
                    onConversationClick = {},
                    onNewMessageClick = {},
                    onRequestDefaultSms = {},
                    onDismissNonDefaultBanner = {},
                    onRequestOptionalPermissions = {},
                    onDismissOptionalBanner = {},
                    onFilterSelected = {},
                    onSearchQueryChange = {},
                    onTogglePin = {},
                    onToggleArchive = { _, _ -> },
                    onMarkRead = { _, _ -> },
                    onDeleteThread = {}
                )
            }
        }

        composeRule.onNodeWithTag(SmsTestTags.conversationRow(1L)).assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.conversationRow(2L)).assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.onNodeWithText("Draft: On my way").assertIsDisplayed()
    }

    @Test
    fun nonDefaultSmsBannerShowsSetDefaultAndRetryCta() {
        var clickedCount = 0
        composeRule.setContent {
            var attempted by remember { mutableStateOf(false) }
            SmsTheme(darkTheme = false, dynamicColor = false) {
                ConversationListScreen(
                    state = SmsUiState(
                        isDefaultSmsApp = false,
                        defaultSmsAttempted = attempted
                    ),
                    onConversationClick = {},
                    onNewMessageClick = {},
                    onRequestDefaultSms = {
                        clickedCount++
                        attempted = true
                    },
                    onDismissNonDefaultBanner = {},
                    onRequestOptionalPermissions = {},
                    onDismissOptionalBanner = {},
                    onFilterSelected = {},
                    onSearchQueryChange = {},
                    onTogglePin = {},
                    onToggleArchive = { _, _ -> },
                    onMarkRead = { _, _ -> },
                    onDeleteThread = {}
                )
            }
        }

        composeRule.onNodeWithTag(SmsTestTags.NON_DEFAULT_SMS_BANNER).assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.BTN_SET_DEFAULT_SMS).assertTextContains("Set as Default SMS")
        composeRule.onNodeWithTag(SmsTestTags.BTN_SET_DEFAULT_SMS).performClick()
        assertEquals(1, clickedCount)
        composeRule.onNodeWithTag(SmsTestTags.BTN_SET_DEFAULT_SMS).assertTextContains("Retry Default SMS")
    }

    @Test
    fun searchHandlesSpecialCharactersAndEmptyWhitespace() {
        val convos = sampleConversations()
        composeRule.setContent {
            var query by remember { mutableStateOf("") }
            val visible = SmsStateLogic.filterAndSortConversations(convos, ConversationFilter.ALL, query)
            SmsTheme(darkTheme = false, dynamicColor = false) {
                ConversationListScreen(
                    state = SmsUiState(
                        isDefaultSmsApp = true,
                        hasReadContactsPermission = true,
                        hasPostNotificationsPermission = true,
                        searchQuery = query,
                        conversations = convos,
                        visibleConversations = visible
                    ),
                    onConversationClick = {},
                    onNewMessageClick = {},
                    onRequestDefaultSms = {},
                    onDismissNonDefaultBanner = {},
                    onRequestOptionalPermissions = {},
                    onDismissOptionalBanner = {},
                    onFilterSelected = {},
                    onSearchQueryChange = { query = it },
                    onTogglePin = {},
                    onToggleArchive = { _, _ -> },
                    onMarkRead = { _, _ -> },
                    onDeleteThread = {}
                )
            }
        }

        composeRule.onNodeWithTag(SmsTestTags.INBOX_SEARCH_FIELD).performTextInput("%_'[test]")
        composeRule.onNodeWithTag(SmsTestTags.conversationRow(2L)).assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.conversationRow(1L)).assertDoesNotExist()

        composeRule.onNodeWithTag(SmsTestTags.BTN_CLEAR_SEARCH).performClick()
        composeRule.onNodeWithTag(SmsTestTags.INBOX_SEARCH_FIELD).performTextInput("   ")
        composeRule.onNodeWithTag(SmsTestTags.conversationRow(1L)).assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.conversationRow(2L)).assertIsDisplayed()
    }

    @Test
    fun filterTabsAndDualSimBadgeAndDeleteConfirmationWork() {
        val convos = sampleConversations()
        var deletedThreadId = -1L
        composeRule.setContent {
            var filter by remember { mutableStateOf(ConversationFilter.ALL) }
            val visible = SmsStateLogic.filterAndSortConversations(convos, filter, "")
            SmsTheme(darkTheme = false, dynamicColor = false) {
                ConversationListScreen(
                    state = SmsUiState(
                        isDefaultSmsApp = true,
                        hasReadContactsPermission = true,
                        hasPostNotificationsPermission = true,
                        activeFilter = filter,
                        conversations = convos,
                        visibleConversations = visible,
                        activeSubscriptions = listOf(
                            SimSubscriptionInfo(1, 0, "SIM 1", "Carrier A"),
                            SimSubscriptionInfo(2, 1, "SIM 2", "Carrier B")
                        )
                    ),
                    onConversationClick = {},
                    onNewMessageClick = {},
                    onRequestDefaultSms = {},
                    onDismissNonDefaultBanner = {},
                    onRequestOptionalPermissions = {},
                    onDismissOptionalBanner = {},
                    onFilterSelected = { filter = it },
                    onSearchQueryChange = {},
                    onTogglePin = {},
                    onToggleArchive = { _, _ -> },
                    onMarkRead = { _, _ -> },
                    onDeleteThread = { deletedThreadId = it }
                )
            }
        }

        composeRule.onNodeWithTag(SmsTestTags.MULTI_SIM_BADGE).assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.FILTER_ARCHIVED).performClick()
        composeRule.onNodeWithTag(SmsTestTags.conversationRow(3L)).assertIsDisplayed()

        composeRule.onNodeWithTag(SmsTestTags.conversationMenu(3L)).performClick()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.onNodeWithText("Delete conversation?").assertIsDisplayed()
        composeRule.onNodeWithText("Delete").performClick()
        assertTrue(deletedThreadId == 3L)
    }
}
