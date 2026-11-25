package com.eli.sms

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eli.sms.ui.NewMessageSheet
import com.eli.sms.ui.SmsTestTags
import com.eli.sms.ui.theme.SmsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NewMessageSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun recipientEntryAcceptsCommaSeparatedNumbersAndRejectsBlank() {
        var sentRecipients: List<String> = emptyList()
        composeRule.setContent {
            var body by remember { mutableStateOf("Hello") }
            SmsTheme(darkTheme = false, dynamicColor = false) {
                NewMessageSheet(
                    initialRecipients = emptyList(),
                    composerText = body,
                    composerAttachments = emptyList(),
                    contactSuggestions = emptyList(),
                    hasContactsPermission = true,
                    activeSubscriptions = emptyList(),
                    selectedSubscriptionId = -1,
                    isSending = false,
                    onBack = {},
                    onRecipientQueryChange = {},
                    onComposerTextChange = { body = it },
                    onCycleSim = {},
                    onPickPhotoVideo = {},
                    onPickFile = {},
                    onRemoveAttachment = {},
                    onSendToRecipients = { sentRecipients = it }
                )
            }
        }

        // Send with no recipient shows error
        composeRule.onNodeWithTag(SmsTestTags.BTN_SEND_MESSAGE).performClick()
        composeRule.onNodeWithTag(SmsTestTags.COMPOSE_RECIPIENT_ERROR).assertIsDisplayed()

        // Enter comma-separated recipient
        composeRule.onNodeWithTag(SmsTestTags.COMPOSE_RECIPIENT_FIELD).performTextInput("5550101,")
        composeRule.onNodeWithText("5550101").assertIsDisplayed()

        composeRule.onNodeWithTag(SmsTestTags.BTN_SEND_MESSAGE).performClick()
        assertEquals(listOf("5550101"), sentRecipients)
    }

    @Test
    fun contactSuggestionsFilterAndSelect() {
        val suggestions = listOf(
            ContactSuggestion(1L, "Alice Johnson", "+15550111", "5550111"),
            ContactSuggestion(2L, "Bob Smith", "+15550222", "5550222")
        )
        var sentRecipients: List<String> = emptyList()

        composeRule.setContent {
            var body by remember { mutableStateOf("Hi Alice") }
            SmsTheme(darkTheme = false, dynamicColor = false) {
                NewMessageSheet(
                    initialRecipients = emptyList(),
                    composerText = body,
                    composerAttachments = emptyList(),
                    contactSuggestions = suggestions,
                    hasContactsPermission = true,
                    activeSubscriptions = emptyList(),
                    selectedSubscriptionId = -1,
                    isSending = false,
                    onBack = {},
                    onRecipientQueryChange = {},
                    onComposerTextChange = { body = it },
                    onCycleSim = {},
                    onPickPhotoVideo = {},
                    onPickFile = {},
                    onRemoveAttachment = {},
                    onSendToRecipients = { sentRecipients = it }
                )
            }
        }

        composeRule.onNodeWithTag(SmsTestTags.COMPOSE_RECIPIENT_FIELD).performTextInput("Alice")
        composeRule.onNodeWithText("Alice Johnson").assertIsDisplayed().performClick()
        composeRule.onAllNodesWithText("+15550111").onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.BTN_SEND_MESSAGE).performClick()
        assertEquals(listOf("+15550111"), sentRecipients)
    }

    @Test
    fun prefilledDeepLinkBodyAndAttachmentRender() {
        val att = DraftAttachment(
            uriString = "content://media/99",
            displayName = "shared_pic.png",
            mimeType = "image/png",
            sizeBytes = 2048L,
            isImage = true
        )

        composeRule.setContent {
            SmsTheme(darkTheme = false, dynamicColor = false) {
                NewMessageSheet(
                    initialRecipients = listOf("+15550199"),
                    composerText = "Prefilled body",
                    composerAttachments = listOf(att),
                    contactSuggestions = emptyList(),
                    hasContactsPermission = false,
                    activeSubscriptions = emptyList(),
                    selectedSubscriptionId = -1,
                    isSending = false,
                    onBack = {},
                    onRecipientQueryChange = {},
                    onComposerTextChange = {},
                    onCycleSim = {},
                    onPickPhotoVideo = {},
                    onPickFile = {},
                    onRemoveAttachment = {},
                    onSendToRecipients = {}
                )
            }
        }

        composeRule.onNodeWithText("+15550199").assertIsDisplayed()
        composeRule.onNodeWithText("Prefilled body").assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.COMPOSER_ATTACHMENTS).assertIsDisplayed()
        composeRule.onNodeWithText("shared_pic.png (2 KB)").assertIsDisplayed()
    }
}
