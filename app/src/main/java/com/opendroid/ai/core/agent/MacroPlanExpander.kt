package com.opendroid.ai.core.agent

import com.opendroid.ai.data.db.dao.MacroDao
import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Replaces each [RUN_MACRO] step with the macro's stored actions so the approval
 * gate and the approval card see what will actually run. A macro that cannot be
 * loaded is left as [RUN_MACRO]: AUTO then refuses to auto-approve it.
 */
@Singleton
class MacroPlanExpander @Inject constructor(
    private val macroDao: MacroDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun expand(plan: Plan): Plan {
        val expanded = expandSteps(plan.steps, visiting = emptySet(), depth = 0)
        if (expanded == plan.steps) return plan
        val renumbered = expanded.mapIndexed { index, step -> step.copy(order = index + 1) }
        return plan.copy(steps = renumbered, estimatedSteps = renumbered.size)
    }

    private suspend fun expandSteps(
        steps: List<PlanStep>,
        visiting: Set<String>,
        depth: Int
    ): List<PlanStep> {
        if (depth > MAX_DEPTH) return steps
        val usedIds = steps.mapTo(mutableSetOf()) { it.stepId }
        val idRemap = mutableMapOf<String, String>()
        val out = mutableListOf<PlanStep>()
        var changed = false

        for (step in steps) {
            if (!isRunMacro(step.action)) {
                out += step
                continue
            }
            if (depth >= MAX_DEPTH || macroKey(step) in visiting) {
                out += step
                continue
            }
            val loaded = loadMacroSteps(step) ?: run {
                out += step
                continue
            }
            val nested = expandSteps(loaded, visiting + macroKey(step), depth + 1)
            val renamed = renameSteps(nested, prefix = step.stepId, usedIds)
            if (renamed.isEmpty()) {
                out += step
                continue
            }
            out += renamed
            idRemap[step.stepId] = renamed.last().stepId
            changed = true
        }

        if (!changed) return steps
        return out.map { remapReferences(it, idRemap) }
    }

    private suspend fun loadMacroSteps(step: PlanStep): List<PlanStep>? {
        val macroName = step.params["macroName"]?.takeIf { it.isNotBlank() } ?: return null
        val macro = try {
            macroDao.getMacroByName(macroName)
        } catch (_: Exception) {
            return null
        } ?: return null
        if (!macro.isEnabled) return null
        if (macro.stepsJson.isBlank()) return null
        return try {
            json.decodeFromString<List<PlanStep>>(macro.stepsJson)
        } catch (_: SerializationException) {
            null
        }
    }

    private fun renameSteps(
        steps: List<PlanStep>,
        prefix: String,
        usedIds: MutableSet<String>
    ): List<PlanStep> {
        val localRemap = mutableMapOf<String, String>()
        val renamed = steps.map { inner ->
            val newId = uniqueId("${prefix}_${inner.stepId}", usedIds)
            localRemap[inner.stepId] = newId
            inner.copy(stepId = newId, status = inner.status)
        }
        return renamed.map { remapReferences(it, localRemap) }
    }

    private fun uniqueId(candidate: String, usedIds: MutableSet<String>): String {
        if (usedIds.add(candidate)) return candidate
        var n = 1
        while (!usedIds.add("${candidate}_$n")) n++
        return "${candidate}_$n"
    }

    private fun remapReferences(step: PlanStep, idRemap: Map<String, String>): PlanStep {
        if (idRemap.isEmpty()) return step
        return step.copy(
            dependsOn = step.dependsOn.map { idRemap[it] ?: it }.distinct(),
            params = step.params.mapValues { (_, value) -> remapValue(value, idRemap) }
        )
    }

    private fun remapValue(value: String, idRemap: Map<String, String>): String {
        val ids = idRemap.keys.sortedByDescending { it.length }
        if (ids.isEmpty()) return value
        val pattern = Regex("(\\$\\$?)(${ids.joinToString("|") { Regex.escape(it) }})")
        return pattern.replace(value) { match ->
            val mapped = idRemap[match.groupValues[2]] ?: match.groupValues[2]
            match.groupValues[1] + mapped
        }
    }

    private fun isRunMacro(action: String): Boolean = action.equals(RUN_MACRO, ignoreCase = true)

    private fun macroKey(step: PlanStep): String = step.params["macroName"].orEmpty()

    companion object {
        const val RUN_MACRO = "RUN_MACRO"
        private const val MAX_DEPTH = 8
    }
}
