package com.opendroid.ai.core.agent

import android.content.Context
import android.content.ContextWrapper
import com.opendroid.ai.actions.MacroActions
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.data.db.dao.MacroDao
import com.opendroid.ai.data.db.entities.MacroEntity
import com.opendroid.ai.data.models.AutoMode
import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #100: granting RUN_MACRO must not auto-run neverAutoApprove steps the
 * macro stores, and the approval card must list those steps.
 */
class RunMacroApprovalTest {
    private val context: Context = ContextWrapper(null)

    private val deleteFileMacro = MacroEntity(
        id = "macro-cleanup",
        name = "cleanup",
        trigger = "manual",
        stepsJson = """[{"stepId":"del","order":1,"description":"Remove tax file","action":"DELETE_FILE","params":{"filePath":"/sdcard/Documents/taxes.pdf"}}]""",
        isSystem = false,
        isEnabled = true
    )

    @Test
    fun `AUTO with RUN_MACRO granted does not auto-approve a macro that deletes a file`() = runBlocking {
        val dao = InMemoryMacroDao(deleteFileMacro)
        val plan = planOf("RUN_MACRO", params = mapOf("macroName" to "cleanup"))

        assertFalse(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, setOf("RUN_MACRO"), plan)
        )

        val expanded = MacroPlanExpander(dao).expand(plan)
        assertEquals(listOf("DELETE_FILE"), expanded.steps.map { it.action })
        assertFalse(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, setOf("RUN_MACRO"), expanded)
        )
        assertEquals(
            listOf("Delete file /sdcard/Documents/taxes.pdf"),
            PlanApprovalSummary.stepLines(expanded)
        )
    }

    @Test
    fun `a missing macro fails closed and is not auto-approved`() = runBlocking {
        val plan = planOf("RUN_MACRO", params = mapOf("macroName" to "missing"))
        val expanded = MacroPlanExpander(InMemoryMacroDao()).expand(plan)

        assertEquals(listOf("RUN_MACRO"), expanded.steps.map { it.action })
        assertFalse(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, setOf("RUN_MACRO"), expanded)
        )
    }

    @Test
    fun `executing RUN_MACRO does not dispatch DELETE_FILE unless that action was approved`() = runBlocking {
        val calls = mutableListOf<String>()
        val executor = ActionSequenceExecutor(
            executeAction = { action, _, _ ->
                calls += action
                ActionResult.Success()
            },
            hasAction = { true }
        )
        val runMacro = MacroActions(InMemoryMacroDao(deleteFileMacro), executor)
            .getActions()
            .first { it.name == "RUN_MACRO" }

        val refused = runMacro.execute(mapOf("macroName" to "cleanup"), context)
        assertFalse(refused.success)
        assertTrue(calls.isEmpty())

        val approved = withContext(ApprovedMacroActions(setOf("DELETE_FILE"))) {
            runMacro.execute(mapOf("macroName" to "cleanup"), context)
        }
        assertTrue(approved.success)
        assertEquals(listOf("DELETE_FILE"), calls)
    }

    @Test
    fun `AUTO still approves an expanded macro whose stored actions are granted`() = runBlocking {
        val dao = InMemoryMacroDao(
            MacroEntity(
                id = "macro-weather",
                name = "weather",
                trigger = "manual",
                stepsJson = """[{"stepId":"w","order":1,"description":"Weather","action":"GET_WEATHER"}]""",
                isSystem = false,
                isEnabled = true
            )
        )
        val expanded = MacroPlanExpander(dao).expand(
            planOf("RUN_MACRO", params = mapOf("macroName" to "weather"))
        )
        assertEquals(listOf("GET_WEATHER"), expanded.steps.map { it.action })
        assertTrue(
            AutoApprovalPolicy.shouldAutoApprove(
                AutoMode.AUTO,
                setOf("RUN_MACRO", "GET_WEATHER"),
                expanded
            )
        )
    }

    private fun planOf(action: String, params: Map<String, String> = emptyMap()) = Plan(
        planId = "p1",
        goal = "run cleanup",
        estimatedDuration = "1m",
        estimatedSteps = 1,
        steps = listOf(
            PlanStep(
                stepId = "s1",
                order = 1,
                description = "Run macro",
                action = action,
                params = params
            )
        )
    )

    private class InMemoryMacroDao(
        vararg initial: MacroEntity
    ) : MacroDao {
        private val macros = initial.toMutableList()
        private val flow = MutableStateFlow(macros.toList())

        override fun getAllMacrosFlow(): Flow<List<MacroEntity>> = flow
        override suspend fun getAllMacros(): List<MacroEntity> = macros.toList()
        override suspend fun getMacroById(id: String): MacroEntity? = macros.firstOrNull { it.id == id }
        override suspend fun getMacroByName(name: String): MacroEntity? = macros.firstOrNull { it.name == name }
        override suspend fun insertMacro(macro: MacroEntity) {
            macros.removeAll { it.id == macro.id }
            macros += macro
        }
        override suspend fun deleteMacro(id: String) {
            macros.removeAll { it.id == id }
        }
        override suspend fun clearAllMacros() {
            macros.clear()
        }
    }
}
