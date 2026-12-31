package com.opendroid.ai.accessibility

import android.app.Application
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.opendroid.ai.R
import com.opendroid.ai.core.agent.AgentState
import com.opendroid.ai.data.models.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxxhdpi", application = Application::class)
class OverlayRenderingTest {
    @Test
    fun `the shared logo decodes at source resolution even on high density screens`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val logo = BitmapFactory.decodeResource(app.resources, R.drawable.bot)
        assertEquals(512, logo.width)
        assertEquals(341, logo.height)
    }

    @Test
    fun `only states drawing the glow schedule pulse frames`() {
        assertNull(AgentState.Idle.overlayPulseMillis())
        assertNull(AgentState.Error("offline").overlayPulseMillis())
        assertNull(AgentState.ExecutingPlan("step").overlayPulseMillis())
        assertNull(AgentState.PlanProposed(Plan(goal = "test", estimatedDuration = "", estimatedSteps = 0,
            steps = emptyList())).overlayPulseMillis())
        assertEquals(600L, AgentState.Thinking.overlayPulseMillis())
        assertEquals(1000L, AgentState.Listening.overlayPulseMillis())
        assertEquals(800L, AgentState.Speaking("hello").overlayPulseMillis())
    }
}
