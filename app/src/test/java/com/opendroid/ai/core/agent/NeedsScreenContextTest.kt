package com.opendroid.ai.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedsScreenContextTest {

    @Test
    fun `ordinary questions do not request a screenshot`() {
        listOf(
            "What am I doing tomorrow?",
            "What is this weekend's weather?",
            "What movies are showing tonight?",
            "Is this app free?"
        ).forEach { query ->
            assertFalse(query, needsScreenContext(query))
        }
    }

    @Test
    fun `explicit screen requests do request a screenshot`() {
        listOf(
            "What's on my screen?",
            "Look at my screen",
            "Read this screen",
            "Take a screenshot",
            "Remember this screen"
        ).forEach { query ->
            assertTrue(query, needsScreenContext(query))
        }
    }
}
