package com.opendroid.ai.actions

import android.content.Context
import android.util.Log
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.agent.ActionSequenceExecutor
import com.opendroid.ai.core.agent.ApprovedMacroActions
import com.opendroid.ai.core.agent.MacroCallChain
import com.opendroid.ai.data.db.dao.MacroDao
import com.opendroid.ai.data.db.entities.MacroEntity
import com.opendroid.ai.data.models.PlanStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@Singleton
class MacroActions @Inject constructor(
    private val macroDao: MacroDao,
    private val actionSequenceExecutor: ActionSequenceExecutor
) {

    fun getActions(): List<Action> = listOf(
        RunMacroAction(macroDao, actionSequenceExecutor),
        CreateMacroAction(macroDao),
        ScheduleMacroAction(macroDao),
        DeleteMacroAction(macroDao),
        ListMacrosAction(macroDao)
    )

    private class RunMacroAction(
        private val macroDao: MacroDao,
        private val actionSequenceExecutor: ActionSequenceExecutor
    ) : Action {
        override val name: String = "RUN_MACRO"
        private val json = Json { ignoreUnknownKeys = true }

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val macroName = params["macroName"] ?: return ActionResult(false, null, "macroName parameter missing")
            return try {
                val macro = macroDao.getMacroByName(macroName)
                    ?: return ActionResult(false, null, "Macro with name '$macroName' not found.")
                if (!macro.isEnabled) {
                    return ActionResult(false, null, "Macro '$macroName' is turned off. Turn it on in Macros to run it.")
                }
                val chain = coroutineContext[MacroCallChain] ?: MacroCallChain(emptyList())
                if (macroName in chain.names || chain.names.size >= MacroCallChain.MAX_DEPTH) {
                    return ActionResult(false, null, "Macro '$macroName' calls itself; not running it.")
                }
                if (macro.stepsJson.isBlank()) {
                    return ActionResult(false, null, "Macro '$macroName' has no step data.")
                }
                val steps = try {
                    json.decodeFromString<List<PlanStep>>(macro.stepsJson)
                } catch (e: SerializationException) {
                    Log.e("RunMacro", "Invalid steps for '$macroName': ${e.localizedMessage}")
                    return ActionResult(false, null, "Macro '$macroName' has invalid step data.")
                }
                val approved = coroutineContext[ApprovedMacroActions]?.actions
                withContext(chain.plus(macroName)) {
                    actionSequenceExecutor.execute(steps, context, approved)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("RunMacro", "Macro failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't run macro '$macroName' right now.")
            }
        }
    }

    private class CreateMacroAction(private val macroDao: MacroDao) : Action {
        override val name: String = "CREATE_MACRO"
        private val json = Json { ignoreUnknownKeys = true }

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val name = params["name"] ?: return ActionResult(false, null, "name parameter missing")
            val steps = params["steps"] ?: return ActionResult(false, null, "steps parameter missing")
            val parsed = try {
                json.decodeFromString<List<PlanStep>>(steps)
            } catch (e: SerializationException) {
                return ActionResult(false, null, "Macro '$name' needs a non-empty list of steps.")
            }
            if (parsed.isEmpty()) {
                return ActionResult(false, null, "Macro '$name' needs a non-empty list of steps.")
            }
            return try {
                val existing = macroDao.getMacroByName(name)
                if (existing?.isSystem == true) {
                    return ActionResult(false, null, "System macro '$name' cannot be replaced.")
                }
                val entity = MacroEntity(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    name = name,
                    trigger = existing?.trigger ?: "manual",
                    stepsJson = steps,
                    isSystem = existing?.isSystem ?: false,
                    isEnabled = existing?.isEnabled ?: true
                )
                macroDao.insertMacro(entity)
                val message = if (existing != null) {
                    "Macro '$name' was replaced."
                } else {
                    "Macro '$name' is ready to go!"
                }
                ActionResult(true, message, null)
            } catch (e: Exception) {
                Log.e("CreateMacro", "Create failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't create that macro.")
            }
        }
    }

    private class ScheduleMacroAction(private val macroDao: MacroDao) : Action {
        override val name: String = "SCHEDULE_MACRO"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val macroName = params["macroName"] ?: return ActionResult(false, null, "macroName parameter missing")
            val cronExpression = params["cronExpression"] ?: return ActionResult(false, null, "cronExpression parameter missing")
            return try {
                val macro = macroDao.getMacroByName(macroName)
                if (macro != null) {
                    val updated = macro.copy(trigger = "cron:$cronExpression")
                    macroDao.insertMacro(updated)
                    ActionResult(true, "Macro '$macroName' is scheduled!", null)
                } else {
                    // Try creating a new empty macro with schedule
                    val entity = MacroEntity(
                        id = UUID.randomUUID().toString(),
                        name = macroName,
                        trigger = "cron:$cronExpression",
                        stepsJson = "[]",
                        isSystem = false,
                        isEnabled = true
                    )
                    macroDao.insertMacro(entity)
                    ActionResult(true, "Created and scheduled macro '$macroName'!", null, true)
                }
            } catch (e: Exception) {
                Log.e("ScheduleMacro", "Schedule failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't schedule that macro.")
            }
        }
    }

    private class DeleteMacroAction(private val macroDao: MacroDao) : Action {
        override val name: String = "DELETE_MACRO"

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val macroName = params["macroName"] ?: return ActionResult(false, null, "macroName parameter missing")
            return try {
                val macro = macroDao.getMacroByName(macroName)
                    ?: return ActionResult(false, null, "Macro with name '$macroName' not found.")
                if (macro.isSystem) {
                    return ActionResult(false, null, "System macro '$macroName' cannot be deleted.")
                }

                macroDao.deleteMacro(macro.id)
                if (macroDao.getMacroById(macro.id) != null) {
                    return ActionResult(false, null, "Couldn't delete macro '$macroName'.")
                }
                ActionResult(true, "Macro '$macroName' deleted.", null)
            } catch (e: Exception) {
                Log.e("DeleteMacro", "Delete failed", e)
                ActionResult(false, null, "Couldn't delete macro '$macroName'.")
            }
        }
    }

    private class ListMacrosAction(private val macroDao: MacroDao) : Action {
        override val name: String = "LIST_MACROS"

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            return try {
                val macroNames = macroDao.getAllMacros()
                    .map { it.name }
                    .sorted()
                val message = if (macroNames.isEmpty()) {
                    "No macros found."
                } else {
                    "Saved macros:\n${macroNames.joinToString("\n") { "- $it" }}"
                }
                ActionResult(true, message, null)
            } catch (e: Exception) {
                Log.e("ListMacros", "List failed", e)
                ActionResult(false, null, "Couldn't list your macros.")
            }
        }
    }
}
