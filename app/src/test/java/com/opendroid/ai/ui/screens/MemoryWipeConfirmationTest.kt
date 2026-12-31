package com.opendroid.ai.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryWipeConfirmationTest {

    @Test
    fun `episodic wipe confirmation names every chat`() {
        val copy = wipeConfirmationCopy(MemoryScreenTab.EPISODIC, 4)

        assertTrue(copy.canConfirm)
        assertEquals("Wipe every chat?", copy.title)
        assertTrue(copy.message.contains("all 4 chats"))
        assertTrue(copy.message.contains("current chat"))
        assertTrue(copy.message.contains("can't be undone"))
    }

    @Test
    fun `an unloaded count never enables confirmation or claims there are zero chats`() {
        val loading = wipeConfirmationCopy(MemoryScreenTab.EPISODIC, null)
        assertFalse(loading.canConfirm)
        assertFalse(loading.message.contains("0 chats"))
        val empty = wipeConfirmationCopy(MemoryScreenTab.EPISODIC, 0)
        assertTrue(empty.message.contains("0 chats"))
    }

    @Test
    fun `macro and long-term wipes also name their scope`() {
        val macros = wipeConfirmationCopy(MemoryScreenTab.PROCEDURAL, 7)
        val memories = wipeConfirmationCopy(MemoryScreenTab.SEMANTIC, 3)

        assertTrue(macros.message.contains("all 7 macros"))
        assertTrue(memories.message.contains("all 3 long-term memories"))
    }

    @Test
    fun `counted wipes wait for data and uncounted wipes stay available`() {
        for (tab in listOf(MemoryScreenTab.PROCEDURAL, MemoryScreenTab.SEMANTIC, MemoryScreenTab.EPISODIC)) {
            val pending = wipeConfirmationCopy(tab, null)
            assertFalse(pending.canConfirm)
            assertFalse(pending.message.contains("0"))
            assertTrue(wipeConfirmationCopy(tab, 0).message.contains("all 0"))
            assertTrue(wipeConfirmationCopy(tab, 3).canConfirm)
        }
        assertTrue(wipeConfirmationCopy(MemoryScreenTab.WORKING, null).canConfirm)
        assertTrue(wipeConfirmationCopy(MemoryScreenTab.GROWTH_GRAPH, null).canConfirm)
    }
}
