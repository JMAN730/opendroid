package com.opendroid.ai.actions

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.opendroid.ai.actions.base.ActionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SummarizeUrlActionTest {
    private val context = RecordingContext(ApplicationProvider.getApplicationContext())
    private val action = InformationActions().getActions().first { it.name == "SUMMARIZE_URL" }

    private fun summarize(url: String): ActionResult = runBlocking {
        action.execute(mapOf("url" to url), context)
    }

    @Test
    fun `upi scheme fails and starts no activity`() {
        val result = summarize("upi://pay?pa=a@b&am=1")
        assertFalse(result.success)
        assertTrue(context.started.isEmpty())
    }

    @Test
    fun `tel scheme fails and starts no activity`() {
        val result = summarize("tel:123")
        assertFalse(result.success)
        assertTrue(context.started.isEmpty())
    }

    @Test
    fun `https URL starts ACTION_VIEW`() {
        val result = summarize("https://example.com")
        assertTrue(result.success)
        assertEquals(1, context.started.size)
        val started = context.started.single()
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals("https://example.com", started.dataString)
    }

    private class RecordingContext(base: Context) : ContextWrapper(base) {
        val started = mutableListOf<Intent>()

        override fun startActivity(intent: Intent) {
            started += intent
        }
    }
}
