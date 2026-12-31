package com.opendroid.ai.core.voice

import android.os.Build
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.opendroid.ai.data.models.LLMConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WakeWordOptInTest {

    @Test
    fun `service failures back off but silence and results reset the delay`() {
        val retry = WakeWordRetry()
        assertEquals(
            listOf(1000L, 2000L, 4000L, 8000L, 16000L, 30000L, 30000L),
            List(7) { retry.delayAfter(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
        )
        for (normal in listOf(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH, null)) {
            assertEquals(1000L, retry.delayAfter(normal))
            assertEquals(1000L, retry.delayAfter(SpeechRecognizer.ERROR_CLIENT))
            assertEquals(2000L, retry.delayAfter(SpeechRecognizer.ERROR_AUDIO))
        }
        retry.reset()
        assertEquals(1000L, retry.delayAfter(SpeechRecognizer.ERROR_CLIENT))
    }

    @Test
    fun `turning the floating button off does not start wake word listening`() {
        val config = LLMConfig(showFloatingButton = false)
        assertFalse(shouldListenForWakeWord(config))
    }

    @Test
    fun `wake word listening starts only after the explicit opt-in`() {
        assertFalse(shouldListenForWakeWord(LLMConfig()))
        assertTrue(shouldListenForWakeWord(LLMConfig(wakeWordEnabled = true)))
    }

    @Test
    fun `recognizer intent prefers offline recognition`() {
        val intent = wakeWordRecognizerIntent()
        assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
    }

    @Test
    fun `api 31 and newer refuse continuous listening without an on-device recognizer`() {
        assertEquals(
            WakeWordRecognizerKind.ON_DEVICE,
            wakeWordRecognizerKind(
                sdkInt = Build.VERSION_CODES.S,
                onDeviceAvailable = true,
                recognitionAvailable = true
            )
        )
        assertEquals(
            WakeWordRecognizerKind.UNAVAILABLE,
            wakeWordRecognizerKind(
                sdkInt = Build.VERSION_CODES.S,
                onDeviceAvailable = false,
                recognitionAvailable = true
            )
        )
    }

    @Test
    fun `older apis use offline-preferred recognition when a recognizer exists`() {
        assertEquals(
            WakeWordRecognizerKind.OFFLINE_PREFERRED,
            wakeWordRecognizerKind(
                sdkInt = Build.VERSION_CODES.R,
                onDeviceAvailable = false,
                recognitionAvailable = true
            )
        )
        assertEquals(
            WakeWordRecognizerKind.UNAVAILABLE,
            wakeWordRecognizerKind(
                sdkInt = Build.VERSION_CODES.R,
                onDeviceAvailable = false,
                recognitionAvailable = false
            )
        )
    }
}
