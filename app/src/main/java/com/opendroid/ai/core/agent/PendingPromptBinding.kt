package com.opendroid.ai.core.agent

/**
 * Whether an incoming message is the answer to a prompt the agent is waiting on.
 *
 * A typed or tapped reply names its chat, so it answers only that chat's prompt.
 * Voice input has no chat id. It answers a pending prompt only inside
 * [SESSIONLESS_WINDOW_MS] of when the prompt was raised; a later utterance is a
 * new request, not the missing SMS body.
 */
internal object PendingPromptBinding {
    const val SESSIONLESS_WINDOW_MS = 60_000L

    fun answersPendingPrompt(
        waitingSession: String?,
        explicitSessionId: String?,
        raisedAtMs: Long?,
        nowMs: Long,
        windowMs: Long = SESSIONLESS_WINDOW_MS
    ): Boolean {
        if (waitingSession == null) return false
        if (explicitSessionId != null) return explicitSessionId == waitingSession
        if (raisedAtMs == null) return false
        return nowMs - raisedAtMs <= windowMs
    }
}
