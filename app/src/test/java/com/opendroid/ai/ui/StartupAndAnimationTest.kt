package com.opendroid.ai.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.opendroid.ai.core.agent.AgentState
import com.opendroid.ai.data.repository.ChatSession
import com.opendroid.ai.ui.screens.ChatPickerRows
import com.opendroid.ai.ui.screens.FloatingOrb
import com.opendroid.ai.ui.screens.ThinkingBubble
import com.opendroid.ai.ui.screens.VoiceWaveform
import com.opendroid.ai.ui.viewmodel.StartDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = NavigationTestApplication::class)
class StartupAndAnimationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `large chat menus only compose a window of rows on API 36`() {
        val sessions = List(12_000) { ChatSession("$it", "Chat $it", 0L, 0L, it == 0) }
        val composed = mutableSetOf<String>()
        compose.setContent {
            DropdownMenu(expanded = true, onDismissRequest = {}) {
                ChatPickerRows(sessions) { session ->
                    SideEffect { composed += session.id }
                    DropdownMenuItem(text = { Text(session.title) }, onClick = {})
                }
            }
        }
        compose.onNodeWithText("Chat 0").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue("Composed ${composed.size} rows", composed.size in 1..32)
        }
    }

    @Test
    fun `animated voice bars keep the transcript stationary when the orb switches states`() {
        compose.mainClock.autoAdvance = false
        var listening by mutableStateOf(false)
        compose.setContent {
            Column {
                FloatingOrb(listening, AgentState.Idle) {}
                VoiceWaveform("test transcript")
                ThinkingBubble()
            }
        }
        val transcript = compose.onNodeWithText("test transcript")
        val before = transcript.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { listening = true }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(before, transcript.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { listening = false }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(before, transcript.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun `startup only composes the selected destination after profile resolution`() {
        compose.mainClock.autoAdvance = false
        var destination by mutableStateOf<StartDestination?>(null)
        compose.setContent {
            StartupContent(destination) { Text("route ${it.route}") }
        }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("OPENDROID").assertIsDisplayed()
        compose.onNodeWithText("route main").assertDoesNotExist()
        compose.onNodeWithText("route onboarding").assertDoesNotExist()
        compose.runOnIdle { destination = StartDestination.ONBOARDING }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("route onboarding").assertIsDisplayed()
        compose.onNodeWithText("OPENDROID").assertDoesNotExist()
    }

    @Test
    fun `waits for the profile and routes once without waiting for an animation`() {
        compose.mainClock.autoAdvance = false
        var destination by mutableStateOf<StartDestination?>(null)
        val visits = mutableListOf<StartDestination>()
        compose.setContent { StartupRoute(destination) { visits += it } }
        compose.mainClock.advanceTimeBy(100)
        compose.runOnIdle {
            assertEquals(emptyList<StartDestination>(), visits)
            destination = StartDestination.ONBOARDING
        }
        compose.mainClock.advanceTimeBy(64)
        compose.runOnIdle { assertEquals(listOf(StartDestination.ONBOARDING), visits) }
        compose.mainClock.advanceTimeBy(3000)
        compose.runOnIdle { assertEquals(listOf(StartDestination.ONBOARDING), visits) }
    }
}
