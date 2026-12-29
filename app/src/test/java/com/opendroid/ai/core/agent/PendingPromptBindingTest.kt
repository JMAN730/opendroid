package com.opendroid.ai.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingPromptBindingTest {

    @Test
    fun `a sessionless utterance inside the window answers the pending prompt`() {
        assertTrue(
            PendingPromptBinding.answersPendingPrompt(
                waitingSession = "chat-a",
                explicitSessionId = null,
                raisedAtMs = 1_000L,
                nowMs = 1_000L + PendingPromptBinding.SESSIONLESS_WINDOW_MS
            )
        )
    }

    @Test
    fun `a sessionless utterance after the window is a new request`() {
        assertFalse(
            PendingPromptBinding.answersPendingPrompt(
                waitingSession = "chat-a",
                explicitSessionId = null,
                raisedAtMs = 1_000L,
                nowMs = 1_000L + PendingPromptBinding.SESSIONLESS_WINDOW_MS + 1
            )
        )
    }

    @Test
    fun `a sessionless utterance does not answer when the prompt has no raise time`() {
        assertFalse(
            PendingPromptBinding.answersPendingPrompt(
                waitingSession = "chat-a",
                explicitSessionId = null,
                raisedAtMs = null,
                nowMs = 2_000L
            )
        )
    }

    @Test
    fun `a typed reply in the waiting chat still answers after the window`() {
        assertTrue(
            PendingPromptBinding.answersPendingPrompt(
                waitingSession = "chat-a",
                explicitSessionId = "chat-a",
                raisedAtMs = 1_000L,
                nowMs = 1_000L + PendingPromptBinding.SESSIONLESS_WINDOW_MS + 60_000L
            )
        )
    }

    @Test
    fun `a typed reply in another chat never answers the pending prompt`() {
        assertFalse(
            PendingPromptBinding.answersPendingPrompt(
                waitingSession = "chat-a",
                explicitSessionId = "chat-b",
                raisedAtMs = 1_000L,
                nowMs = 1_500L
            )
        )
    }

    @Test
    fun `nothing answers when no prompt is waiting`() {
        assertFalse(
            PendingPromptBinding.answersPendingPrompt(
                waitingSession = null,
                explicitSessionId = null,
                raisedAtMs = 1_000L,
                nowMs = 1_500L
            )
        )
    }
}
