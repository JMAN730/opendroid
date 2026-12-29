package com.opendroid.ai.core.agent

import com.opendroid.ai.actions.ConfirmationReply
import com.opendroid.ai.actions.base.ActionResult
import java.util.Locale

private val MESSAGE_SEND_RECIPIENT_PARAMS = mapOf(
    "SEND_SMS" to "contact",
    "SEND_WHATSAPP" to "contact",
    "SEND_WHATSAPP_GROUP" to "groupName",
    "SEND_TELEGRAM" to "contact"
)

/**
 * Re-dispatches an action with the answer to a NeedsInput prompt. A message body collected
 * this way was never part of the approved plan, so it is read back and only an explicit
 * "yes" sends it. A body that is nothing but a refusal cancels without a read-back.
 */
internal suspend fun dispatchNeedsInputAnswer(
    canonicalActionName: String,
    paramKey: String,
    params: Map<String, String>,
    ask: suspend (String) -> String,
    dispatch: suspend (Map<String, String>) -> ActionResult
): ActionResult {
    val recipientParam = MESSAGE_SEND_RECIPIENT_PARAMS[canonicalActionName]
    if (recipientParam != null && paramKey == "message") {
        val body = params[paramKey].orEmpty()
        if (ConfirmationReply.isCancellation(body)) {
            return ActionResult.Declined("Action cancelled by user response: $body")
        }

        val recipient = params[recipientParam]?.takeIf { it.isNotBlank() }
        val target = if (recipient != null) " to $recipient" else ""
        val reply = ask("Send '$body'$target? Say yes to send.").trim()
        if (!isExplicitYes(reply)) {
            return ActionResult.Declined("Action cancelled by user response: $reply")
        }
    }
    return dispatch(params)
}

private fun isExplicitYes(reply: String): Boolean =
    reply.trimEnd('.', '!').trim().lowercase(Locale.ROOT) == "yes"
