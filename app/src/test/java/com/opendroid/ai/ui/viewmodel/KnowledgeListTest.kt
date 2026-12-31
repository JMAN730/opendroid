package com.opendroid.ai.ui.viewmodel

import com.opendroid.ai.core.memory.graph.KnowledgeCategory
import com.opendroid.ai.core.memory.graph.KnowledgeNode
import com.opendroid.ai.core.memory.graph.MemoryTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class KnowledgeListTest {
    @Test
    fun `search keeps tier confidence and recency order and counts the full snapshot`() {
        val note = KnowledgeNode(
            "a", "Note", KnowledgeCategory.NOTE_FACT, MemoryTier.LONG_TERM, "Travel",
            properties = mapOf("place" to "Tokyo"), lastUpdated = 10
        )
        val older = note.copy(id = "b", lastUpdated = 5)
        val weaker = note.copy(id = "c", confidence = 0.5f, lastUpdated = 20)
        val temporary = note.copy(id = "d", tier = MemoryTier.TEMPORARY)
        val project = note.copy(id = "e", category = KnowledgeCategory.PROJECT, tier = MemoryTier.LEARNED_PATTERN)
        val list = KnowledgeList(listOf(temporary, weaker, older, project, note))

        assertSame(list.nodes, list.filter(null, null, "  "))
        assertEquals(listOf(note, older, weaker, project, temporary), list.nodes)
        assertEquals(3, list.tierCounts[MemoryTier.LONG_TERM])
        assertEquals(
            listOf(note, older, weaker),
            list.filter(MemoryTier.LONG_TERM, KnowledgeCategory.NOTE_FACT, "TOKYO")
        )
        assertEquals(listOf(project), list.filter(null, KnowledgeCategory.PROJECT, "travel"))
        assertEquals(emptyList<KnowledgeNode>(), list.filter(null, null, "unknown"))
    }
}
