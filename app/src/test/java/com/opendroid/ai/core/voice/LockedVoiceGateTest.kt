package com.opendroid.ai.core.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockedVoiceGateTest {

    @Test
    fun `locked phone refuses voice commands`() {
        assertFalse(shouldAcceptVoiceCommand(keyguardLocked = true))
        assertTrue(shouldAcceptVoiceCommand(keyguardLocked = false))
    }

    @Test
    fun `locked phone refuses spoken plan approval`() {
        assertFalse(shouldAcceptSpokenApproval(keyguardLocked = true))
        assertTrue(shouldAcceptSpokenApproval(keyguardLocked = false))
    }

    @Test
    fun `locked phone is told to unlock first`() {
        assertTrue(UNLOCK_PHONE_FIRST == "Unlock your phone first.")
    }
}
