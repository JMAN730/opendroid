package com.opendroid.ai.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ExecutionHistoryPrivacyTest {

    @Test
    fun `plan generation failure description never keeps the chat message`() {
        val message = "Securely remember my locker combination is 4589"

        val description = ExecutionHistoryPrivacy.sanitizeDescription("PLAN_GENERATION", message)

        assertFalse(description, description.contains("4589"))
        assertFalse(description, description.contains("locker"))
    }

    @Test
    fun `sensitive action description is not free text`() {
        val description = ExecutionHistoryPrivacy.sanitizeDescription(
            "SAVE_SENSITIVE_INFO",
            "Save locker combination 45-89"
        )

        assertFalse(description, description.contains("45-89"))
    }

    @Test
    fun `other descriptions pass through`() {
        assertEquals(
            "Set an alarm",
            ExecutionHistoryPrivacy.sanitizeDescription("SET_ALARM", "Set an alarm")
        )
    }

    @Test
    fun `reader action results are stored as summaries`() {
        val clipboardText = "Clipboard contains: \"Tr0ub4dor&3\""
        val screenText = "Inbox password is hunter2"
        val clipboard = ExecutionHistoryPrivacy.sanitizeResult("GET_CLIPBOARD", clipboardText)
        val screen = ExecutionHistoryPrivacy.sanitizeResult("GET_SCREEN_TEXT", screenText)
        val notifications = ExecutionHistoryPrivacy.sanitizeResult(
            "READ_NOTIFICATIONS",
            "Here are your recent notifications:\n\nFrom: Bank\n  OTP 123456"
        )

        assertEquals("Read ${clipboardText.length} characters from the clipboard", clipboard)
        assertFalse(clipboard!!.contains("Tr0ub4dor"))
        assertEquals("Read ${screenText.length} characters from the screen", screen)
        assertFalse(screen!!.contains("hunter2"))
        assertEquals("Read notifications", notifications)
        assertFalse(notifications!!.contains("123456"))
    }

    @Test
    fun `unknown action goals redact credential shapes`() {
        val goal = ExecutionHistoryPrivacy.sanitizeGoal(
            "use api_key=sk-abcdefghijklmnopqrstuvwxyz123456 to continue"
        )
        assertFalse(goal.contains("sk-abcdefghijklmnopqrstuvwxyz123456"))
    }
}
