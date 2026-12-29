package com.opendroid.ai.core.agent

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Actions the current plan approval covers. [MacroActions] reads this when
 * [RUN_MACRO] still runs, so [ActionSequenceExecutor.execute] can allow a
 * neverAutoApprove step the user already approved.
 */
class ApprovedMacroActions(
    val actions: Set<String>
) : AbstractCoroutineContextElement(ApprovedMacroActions) {
    companion object Key : CoroutineContext.Key<ApprovedMacroActions>
}
