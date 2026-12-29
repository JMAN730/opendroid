package com.opendroid.ai.core.agent

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Macro names already running on this coroutine. [RUN_MACRO] refuses a name
 * already in the chain, or a chain that has reached [MAX_DEPTH].
 */
class MacroCallChain(
    val names: List<String>
) : AbstractCoroutineContextElement(MacroCallChain) {
    companion object Key : CoroutineContext.Key<MacroCallChain> {
        const val MAX_DEPTH = 4
    }

    fun plus(name: String): MacroCallChain = MacroCallChain(names + name)
}
