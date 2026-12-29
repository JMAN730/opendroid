package com.opendroid.ai.actions

import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.test.core.app.ApplicationProvider
import com.opendroid.ai.core.agent.AgentLoop
import com.opendroid.ai.core.agent.VisionEngine
import dagger.Lazy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GetClipboardPrivacyTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `sensitive clipboard contents are withheld`() = runBlocking {
        setClip("Tr0ub4dor&3", sensitive = true)

        val result = clipboardAction().execute(emptyMap(), context)

        assertFalse(result.success)
        assertEquals("The clipboard is marked sensitive, so I didn't read it.", result.error)
        assertFalse(result.data?.contains("Tr0ub4dor") == true)
        assertFalse(result.error?.contains("Tr0ub4dor") == true)
    }

    @Test
    fun `ordinary clipboard contents are still returned`() = runBlocking {
        setClip("hello there", sensitive = false)

        val result = clipboardAction().execute(emptyMap(), context)

        assertTrue(result.success)
        assertEquals("Clipboard contains: \"hello there\"", result.data)
    }

    private fun clipboardAction() = SystemActions(unusedLazy(), unusedLazy())
        .getActions()
        .single { it.name == "GET_CLIPBOARD" }

    private fun setClip(text: String, sensitive: Boolean) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val description = ClipDescription("clip", arrayOf(ClipDescription.MIMETYPE_TEXT_PLAIN))
        if (sensitive) {
            description.extras = PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        clipboard.setPrimaryClip(ClipData(description, ClipData.Item(text)))
    }

    private fun <T> unusedLazy(): Lazy<T> = Lazy { error("Not used by clipboard tests") }
}
