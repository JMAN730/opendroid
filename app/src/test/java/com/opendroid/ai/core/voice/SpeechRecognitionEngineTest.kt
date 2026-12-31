package com.opendroid.ai.core.voice

import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.speech.RecognitionService
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SpeechRecognitionEngineTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun installRecognizer() {
        val manager = shadowOf(app.packageManager)
        val service = ComponentName(app, "test.RecognitionService")
        manager.addServiceIfNotPresent(service)
        manager.addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    @Test
    fun `idle chat creates no recognizer and a destroyed engine cannot reopen one`() {
        installRecognizer()
        val engine = SpeechRecognitionEngine(app)
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.startListening({}, onError = { error(it) })
        val recognizer = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        assertNotNull(recognizer)
        engine.cancel()
        engine.startListening({}, onError = { error(it) })
        assertSame(recognizer, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.destroy()
        assertTrue(shadowOf(recognizer).isDestroyed)
        val errors = mutableListOf<String>()
        engine.startListening({}, onError = { errors += it })
        assertEquals(1, errors.size)
        assertSame(recognizer, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    }

    @Test
    fun `a provider installed after an unavailable request works without recreating chat`() {
        val engine = SpeechRecognitionEngine(app)
        val errors = mutableListOf<String>()
        engine.startListening({}, onError = { errors += it })
        assertEquals(1, errors.size)
        installRecognizer()
        engine.startListening({}, onError = { errors += it })
        assertEquals(1, errors.size)
        assertNotNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.destroy()
    }
}
