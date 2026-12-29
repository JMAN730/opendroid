package com.opendroid.ai.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryWipeConfirmationTest {

    @Test
    fun `episodic wipe confirmation names every chat`() {
        val copy = wipeConfirmationCopy(
            tab = MemoryScreenTab.EPISODIC,
            sessionCount = 4,
            macroCount = 0,
            memoryCount = 0
        )

        assertEquals("Wipe every chat?", copy.first)
        assertTrue(copy.second.contains("all 4 chats"))
        assertTrue(copy.second.contains("current chat"))
        assertTrue(copy.second.contains("can't be undone"))
    }

    @Test
    fun `macro and long-term wipes also name their scope`() {
        val macros = wipeConfirmationCopy(MemoryScreenTab.PROCEDURAL, 0, 7, 0)
        val memories = wipeConfirmationCopy(MemoryScreenTab.SEMANTIC, 0, 0, 3)

        assertTrue(macros.second.contains("all 7 macros"))
        assertTrue(memories.second.contains("all 3 long-term memories"))
    }
}
