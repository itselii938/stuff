package com.eli.sms

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eli.sms.ui.SmsTestTags
import com.eli.sms.ui.ThreadScreen
import com.eli.sms.ui.theme.SmsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThreadScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersMergedSmsAndMmsAndRetryOnFailedMessage() {
        var retriedId = -1L
        val messages = listOf(
            SmsMmsMessage(
                id = 10L,
                threadId = 1L,
                isMms = false,
                address = "+15550101",
                body = "Incoming SMS",
                timestampMs = 1_700_000_000_000L,
                isOutgoing = false,
                status = MessageDeliveryStatus.RECEIVED
            ),
            SmsMmsMessage(
                id = 11L,
                threadId = 1L,
                isMms = true,
                address = "+15550101",
                body = "Outgoing MMS caption",
                timestampMs = 1_700_000_050_000L,
                isOutgoing = true,
                status = MessageDeliveryStatus.SENT,
                attachments = listOf(
                    MmsAttachmentPart(
                        partId = 99L,
                        contentUri = "content://mms/part/99",
                        mimeType = "application/pdf",
                        fileName = "ticket.pdf"
                    )
                )
            ),
            SmsMmsMessage(
                id = 12L,
                threadId = 1L,
                isMms = false,
                address = "+15550101",
                body = "Failed text",
                timestampMs = 1_700_000_100_000L,
                isOutgoing = true,
                status = MessageDeliveryStatus.FAILED
            )
        )

        composeRule.setContent {
            SmsTheme(darkTheme = false, dynamicColor = false) {
                ThreadScreen(
                    title = "Alice",
                    subtitle = "+15550101",
                    photoUri = null,
                    messages = messages,
                    composerText = "",
                    composerAttachments = emptyList(),
                    activeSubscriptions = emptyList(),
                    selectedSubscriptionId = -1,
                    isSending = false,
                    isDefaultSmsApp = true,
                    defaultSmsAttempted = false,
                    snackbarMessage = null,
                    onBack = {},
                    onDial = {},
                    onDeleteThread = {},
                    onRequestDefaultSms = {},
                    onComposerTextChange = {},
                    onCycleSim = {},
                    onPickPhotoVideo = {},
                    onPickFile = {},
                    onRemoveAttachment = {},
                    onSend = {},
                    onRetryMessage = { retriedId = it.id },
                    onDeleteMessage = {}
                )
            }
        }

        composeRule.onNodeWithText("Incoming SMS").assertIsDisplayed()
        composeRule.onNodeWithText("Outgoing MMS caption").assertIsDisplayed()
        composeRule.onNodeWithText("ticket.pdf").assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.retryMessageButton(12L)).assertIsDisplayed().performClick()
        assertEquals(12L, retriedId)
    }

    @Test
    fun sendButtonDisabledOnBlankInputAndEnabledWithText() {
        var sentBody = ""
        composeRule.setContent {
            var text by remember { mutableStateOf("") }
            SmsTheme(darkTheme = false, dynamicColor = false) {
                ThreadScreen(
                    title = "Bob",
                    subtitle = "+15550102",
                    photoUri = null,
                    messages = emptyList(),
                    composerText = text,
                    composerAttachments = emptyList(),
                    activeSubscriptions = emptyList(),
                    selectedSubscriptionId = -1,
                    isSending = false,
                    isDefaultSmsApp = true,
                    defaultSmsAttempted = false,
                    snackbarMessage = null,
                    onBack = {},
                    onDial = {},
                    onDeleteThread = {},
                    onRequestDefaultSms = {},
                    onComposerTextChange = { text = it },
                    onCycleSim = {},
                    onPickPhotoVideo = {},
                    onPickFile = {},
                    onRemoveAttachment = {},
                    onSend = {
                        sentBody = text
                        text = ""
                    },
                    onRetryMessage = {},
                    onDeleteMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag(SmsTestTags.BTN_SEND_MESSAGE).assertIsNotEnabled()
        composeRule.onNodeWithTag(SmsTestTags.COMPOSER_TEXT_FIELD).performTextInput("   ")
        composeRule.onNodeWithTag(SmsTestTags.BTN_SEND_MESSAGE).assertIsNotEnabled()

        composeRule.onNodeWithTag(SmsTestTags.COMPOSER_TEXT_FIELD).performTextClearance()
        composeRule.onNodeWithTag(SmsTestTags.COMPOSER_TEXT_FIELD).performTextInput("Hello Bob")
        composeRule.onNodeWithTag(SmsTestTags.BTN_SEND_MESSAGE).assertIsEnabled().performClick()
        assertEquals("Hello Bob", sentBody)
    }

    @Test
    fun dualSimChipCyclesSelectionAndAttachmentChipRemovable() {
        val sims = listOf(
            SimSubscriptionInfo(10, 0, "Personal", "Carrier A"),
            SimSubscriptionInfo(20, 1, "Work", "Carrier B")
        )
        val initialAtt = DraftAttachment(
            uriString = "content://media/1",
            displayName = "photo.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 1024L,
            isImage = true
        )

        composeRule.setContent {
            var selectedSub by remember { mutableStateOf(10) }
            val atts = remember { mutableStateListOf(initialAtt) }
            SmsTheme(darkTheme = false, dynamicColor = false) {
                ThreadScreen(
                    title = "Bob",
                    subtitle = "+15550102",
                    photoUri = null,
                    messages = emptyList(),
                    composerText = "",
                    composerAttachments = atts,
                    activeSubscriptions = sims,
                    selectedSubscriptionId = selectedSub,
                    isSending = false,
                    isDefaultSmsApp = true,
                    defaultSmsAttempted = false,
                    snackbarMessage = null,
                    onBack = {},
                    onDial = {},
                    onDeleteThread = {},
                    onRequestDefaultSms = {},
                    onComposerTextChange = {},
                    onCycleSim = { selectedSub = if (selectedSub == 10) 20 else 10 },
                    onPickPhotoVideo = {},
                    onPickFile = {},
                    onRemoveAttachment = { atts.remove(it) },
                    onSend = {},
                    onRetryMessage = {},
                    onDeleteMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag(SmsTestTags.BTN_SIM_SELECTOR).assertIsDisplayed()
        composeRule.onNodeWithText("SIM 1").assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.BTN_SIM_SELECTOR).performClick()
        composeRule.onNodeWithText("SIM 2").assertIsDisplayed()

        composeRule.onNodeWithTag(SmsTestTags.COMPOSER_ATTACHMENTS).assertIsDisplayed()
        composeRule.onNodeWithTag(SmsTestTags.removeAttachmentButton(initialAtt.uriString)).performClick()
        composeRule.onNodeWithTag(SmsTestTags.COMPOSER_ATTACHMENTS).assertDoesNotExist()
    }
}
