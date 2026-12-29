package com.opendroid.ai.actions

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.agent.ActionRisk
import com.opendroid.ai.core.agent.ActionSchema
import com.opendroid.ai.core.agent.isUserFacingStepError
import com.opendroid.ai.core.agent.stopsPlanAfterUserHandOff
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SmartHomeActionsTest {

    private val baseContext = ApplicationProvider.getApplicationContext<Context>()
    private val actions = SmartHomeActions().getActions().associateBy { it.name }

    @Test
    fun `smart home actions are all registered`() {
        assertEquals(
            setOf("SMART_HOME", "TOGGLE_LIGHT", "SET_THERMOSTAT", "LOCK_DOOR"),
            actions.keys
        )
    }

    @Test
    fun `general smart home opens Google Home when installed`() = runBlocking {
        installGoogleHomeLauncher()
        val context = RecordingContext(baseContext)

        val result = execute(
            "SMART_HOME",
            mapOf("device" to "living room fan", "action" to "toggle", "value" to "on"),
            context
        )

        assertHandOff(
            result,
            "I can't control smart home devices directly. I opened Google Home. " +
                "Please control the living room fan there and check that it changed.",
            falseClaim = "telling Google Home"
        )
        assertEquals(
            GOOGLE_HOME_PACKAGE,
            context.lastStartedIntent?.component?.packageName
        )
    }

    @Test
    fun `general smart home searches when Google Home is not installed`() = runBlocking {
        val context = RecordingContext(baseContext)

        val result = execute(
            "SMART_HOME",
            mapOf("device" to "kitchen light", "action" to "off", "value" to "now"),
            context
        )

        assertHandOff(
            result,
            "I can't control smart home devices directly. " +
                "I opened a search for 'turn off kitchen light now'. " +
                "Please control the kitchen light in its own app and check that it changed.",
            falseClaim = "telling Google Home"
        )
        assertEquals(Intent.ACTION_WEB_SEARCH, context.lastStartedIntent?.action)
        assertEquals(
            "turn off kitchen light now",
            context.lastStartedIntent?.getStringExtra("query")
        )
    }

    @Test
    fun `toggle light includes optional details and hands the change back to the user`() = runBlocking {
        val context = RecordingContext(baseContext)

        val onResult = execute(
            "TOGGLE_LIGHT",
            mapOf(
                "room" to "bedroom",
                "on" to "true",
                "brightness" to "40",
                "color" to "blue"
            ),
            context
        )

        assertHandOff(
            onResult,
            "I can't control lights directly. " +
                "I opened a search for 'turn light on in bedroom to 40 percent color blue'. " +
                "Please turn the bedroom light on in your light's app and check that it changed.",
            falseClaim = "Turning the"
        )
        assertEquals(
            "turn light on in bedroom to 40 percent color blue",
            context.lastStartedIntent?.getStringExtra("query")
        )

        val offResult = execute(
            "TOGGLE_LIGHT",
            mapOf("room" to "hallway", "on" to "false"),
            context
        )

        assertHandOff(
            offResult,
            "I can't control lights directly. " +
                "I opened a search for 'turn light off in hallway'. " +
                "Please turn the hallway light off in your light's app and check that it changed.",
            falseClaim = "Turning the"
        )
        assertEquals(
            "turn light off in hallway ",
            context.lastStartedIntent?.getStringExtra("query")
        )
    }

    @Test
    fun `toggle light reads the on and off words the schema documents`() = runBlocking {
        val context = RecordingContext(baseContext)
        val expected = mapOf(
            "on" to "on",
            "ON" to "on",
            "yes" to "on",
            "true" to "on",
            "off" to "off",
            "OFF" to "off",
            "no" to "off",
            "false" to "off"
        )

        expected.forEach { (word, state) ->
            val result = execute("TOGGLE_LIGHT", mapOf("room" to "bedroom", "on" to word), context)

            assertHandOff(
                result,
                "I can't control lights directly. " +
                    "I opened a search for 'turn light $state in bedroom'. " +
                    "Please turn the bedroom light $state in your light's app and check that it changed.",
                falseClaim = "Turning the"
            )
            assertEquals(
                "turn light $state in bedroom ",
                context.lastStartedIntent?.getStringExtra("query")
            )
        }
    }

    @Test
    fun `set thermostat reports missing temperature without launching`() = runBlocking {
        val context = RecordingContext(baseContext)

        val result = execute("SET_THERMOSTAT", emptyMap(), context)

        assertTrue(result is ActionResult.Failure)
        assertFalse(result.success)
        assertEquals("temperature parameter is missing", result.error)
        assertNull(context.lastStartedIntent)
    }

    @Test
    fun `set thermostat dispatches the requested temperature`() = runBlocking {
        val context = RecordingContext(baseContext)

        val result = execute("SET_THERMOSTAT", mapOf("temperature" to "22"), context)

        assertHandOff(
            result,
            "I can't control thermostats directly. " +
                "I opened a search for 'set thermostat temperature to 22'. " +
                "Please set it to 22 in your thermostat's app and check the temperature.",
            falseClaim = "Setting thermostat"
        )
        assertEquals(
            "set thermostat temperature to 22",
            context.lastStartedIntent?.getStringExtra("query")
        )
    }

    @Test
    fun `lock door defaults to the front door and accepts an explicit location`() = runBlocking {
        val context = RecordingContext(baseContext)

        val defaultResult = execute("LOCK_DOOR", emptyMap(), context)

        assertHandOff(
            defaultResult,
            "I can't control smart locks directly. I opened a search for 'lock front door'. " +
                "Please lock it in your lock's app and check it's locked.",
            falseClaim = "Locking"
        )
        assertEquals("lock front door", context.lastStartedIntent?.getStringExtra("query"))

        val explicitResult = execute(
            "LOCK_DOOR",
            mapOf("location" to "garage door"),
            context
        )

        assertHandOff(
            explicitResult,
            "I can't control smart locks directly. I opened a search for 'lock garage door'. " +
                "Please lock it in your lock's app and check it's locked.",
            falseClaim = "Locking"
        )
        assertEquals("lock garage door", context.lastStartedIntent?.getStringExtra("query"))
    }

    @Test
    fun `lock door reports a truthful failure when launching fails`() = runBlocking {
        val context = RecordingContext(
            baseContext,
            IllegalStateException("launcher unavailable")
        )

        val result = execute("LOCK_DOOR", mapOf("location" to "front door"), context)

        assertTrue(result is ActionResult.Failure)
        assertFalse(result.success)
        assertEquals("Couldn't lock the door right now.", result.error)
        assertNull(context.lastStartedIntent)
    }

    @Test
    fun `lock door remains behind the irreversible approval boundary`() {
        val definition = ActionSchema.getAction("LOCK_DOOR")

        assertNotNull(definition)
        assertTrue(definition!!.neverAutoApprove)
        assertEquals(ActionRisk.IRREVERSIBLE, ActionSchema.riskForAction("LOCK_DOOR"))
        assertTrue(stopsPlanAfterUserHandOff("LOCK_DOOR"))
        assertFalse(stopsPlanAfterUserHandOff("TOGGLE_LIGHT"))
    }

    @Test
    fun `smart home schema descriptions do not claim the device was controlled`() {
        assertEquals(
            "Hands a smart home command to Google Home or a search; the device is not controlled directly",
            ActionSchema.getAction("SMART_HOME")!!.description
        )
        assertEquals(
            "Opens a search for a light command; the light is not toggled directly",
            ActionSchema.getAction("TOGGLE_LIGHT")!!.description
        )
        assertEquals(
            "Opens a search for a thermostat command; the thermostat is not set directly",
            ActionSchema.getAction("SET_THERMOSTAT")!!.description
        )
        assertEquals(
            "Opens a search for locking a door; the lock is not contacted",
            ActionSchema.getAction("LOCK_DOOR")!!.description
        )
    }

    private fun assertHandOff(result: ActionResult, expectedMessage: String, falseClaim: String) {
        assertTrue(result is ActionResult.UserActionRequired)
        assertFalse(result.success)
        val message = result.error.orEmpty()
        assertFalse(message.contains(falseClaim, ignoreCase = true))
        assertEquals(expectedMessage, message)
        assertTrue(isUserFacingStepError(message))
    }

    private suspend fun execute(
        actionName: String,
        params: Map<String, String>,
        context: Context
    ): ActionResult = actions.getValue(actionName).execute(params, context)

    @Suppress("DEPRECATION")
    private fun installGoogleHomeLauncher() {
        val component = ComponentName(GOOGLE_HOME_PACKAGE, "$GOOGLE_HOME_PACKAGE.MainActivity")
        val packageManager = shadowOf(baseContext.packageManager)
        packageManager.addActivityIfNotPresent(component)
        packageManager.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
        )
    }

    private class RecordingContext(
        base: Context,
        private val startActivityFailure: Exception? = null
    ) : ContextWrapper(base) {
        val startedIntents = mutableListOf<Intent>()
        val lastStartedIntent: Intent?
            get() = startedIntents.lastOrNull()

        override fun startActivity(intent: Intent) {
            startActivityFailure?.let { throw it }
            startedIntents += intent
        }
    }

    private companion object {
        const val GOOGLE_HOME_PACKAGE = "com.google.android.apps.chromecast.app"
    }
}
