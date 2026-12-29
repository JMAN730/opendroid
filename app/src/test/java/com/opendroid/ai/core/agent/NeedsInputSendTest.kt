package com.opendroid.ai.core.agent

import com.opendroid.ai.actions.base.ActionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedsInputSendTest {

    private class FakeDispatcher {
        val calls = mutableListOf<Map<String, String>>()

        fun dispatch(params: Map<String, String>): ActionResult {
            calls += params
            return if ("message" in params) {
                ActionResult(true, "sent")
            } else {
                ActionResult.NeedsInput(
                    question = "I need the message to complete this.",
                    metadata = mapOf("param" to "message")
                )
            }
        }
    }

    private class Run(
        val dispatcher: FakeDispatcher,
        val prompts: List<String>,
        val result: ActionResult
    )

    private fun send(
        body: String,
        confirmation: String? = null,
        action: String = "SEND_SMS",
        initialParams: Map<String, String> = mapOf("contact" to "Mom")
    ): Run = runBlocking {
        val dispatcher = FakeDispatcher()
        val needsInput = dispatcher.dispatch(initialParams) as ActionResult.NeedsInput
        val paramKey = paramKeyForNeedsInput(needsInput, action)
        val prompts = mutableListOf<String>()
        val result = dispatchNeedsInputAnswer(
            canonicalActionName = action,
            paramKey = paramKey,
            params = initialParams + (paramKey to body),
            ask = { prompt ->
                prompts += prompt
                confirmation ?: error("Unexpected prompt: $prompt")
            },
            dispatch = { dispatcher.dispatch(it) }
        )
        Run(dispatcher, prompts, result)
    }

    @Test
    fun `cancel words decline without dispatching or reading back`() {
        listOf("cancel", "no", "stop", "never mind", "Cancel.", "no, stop").forEach { word ->
            val run = send(word)

            assertTrue(word, run.result is ActionResult.Declined)
            assertEquals(word, 1, run.dispatcher.calls.size)
            assertTrue(word, run.dispatcher.calls.none { it["message"] == word })
            assertTrue(word, run.prompts.isEmpty())
        }
    }

    @Test
    fun `real body is read back and sent after yes`() {
        val run = send("I'm on my way", confirmation = "yes")

        assertEquals(listOf("Send 'I'm on my way' to Mom? Say yes to send."), run.prompts)
        assertTrue(run.result.success)
        assertEquals(mapOf("contact" to "Mom", "message" to "I'm on my way"), run.dispatcher.calls.last())
    }

    @Test
    fun `bodies containing cancel words are read back as messages`() {
        listOf("stop by later", "I know").forEach { body ->
            val run = send(body, confirmation = "Yes.")

            assertEquals(listOf("Send '$body' to Mom? Say yes to send."), run.prompts)
            assertTrue(body, run.result.success)
            assertEquals(body, run.dispatcher.calls.last()["message"])
        }
    }

    @Test
    fun `anything but yes at read-back declines`() {
        listOf("no", "", "maybe", "yesterday", "yes but later", "send it tomorrow").forEach { reply ->
            val run = send("hello", confirmation = reply)

            assertTrue(reply, run.result is ActionResult.Declined)
            assertEquals(reply, 1, run.dispatcher.calls.size)
        }
    }

    @Test
    fun `whatsapp and telegram sends use the same read-back`() {
        mapOf(
            "SEND_WHATSAPP" to "contact",
            "SEND_WHATSAPP_GROUP" to "groupName",
            "SEND_TELEGRAM" to "contact"
        ).forEach { (action, recipientParam) ->
            val initial = mapOf(recipientParam to "Family")

            val cancelled = send("cancel", action = action, initialParams = initial)
            assertTrue(action, cancelled.result is ActionResult.Declined)
            assertEquals(action, 1, cancelled.dispatcher.calls.size)

            val declined = send("hello", confirmation = "no", action = action, initialParams = initial)
            assertEquals(listOf("Send 'hello' to Family? Say yes to send."), declined.prompts)
            assertEquals(action, 1, declined.dispatcher.calls.size)
        }
    }

    @Test
    fun `other params and actions dispatch without read-back`() = runBlocking {
        val dispatched = mutableListOf<Map<String, String>>()
        val contact = mapOf("contact" to "Mom")
        val note = mapOf("message" to "cancel")

        dispatchNeedsInputAnswer("SEND_SMS", "contact", contact, { error("Unexpected prompt") }) {
            dispatched += it
            ActionResult(true)
        }
        dispatchNeedsInputAnswer("DISPLAY_INFO", "message", note, { error("Unexpected prompt") }) {
            dispatched += it
            ActionResult(true)
        }

        assertEquals(listOf(contact, note), dispatched)
    }
}
