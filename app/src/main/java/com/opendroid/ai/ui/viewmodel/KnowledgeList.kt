package com.opendroid.ai.ui.viewmodel

import com.opendroid.ai.core.memory.graph.KnowledgeCategory
import com.opendroid.ai.core.memory.graph.KnowledgeNode
import com.opendroid.ai.core.memory.graph.MemoryTier

private val knowledgeOrder = compareBy<KnowledgeNode> {
    when (it.tier) {
        MemoryTier.LONG_TERM -> 0
        MemoryTier.LEARNED_PATTERN -> 1
        MemoryTier.SENSITIVE -> 2
        MemoryTier.TEMPORARY -> 3
    }
}.thenByDescending { it.confidence }.thenByDescending { it.lastUpdated }

internal class KnowledgeList(snapshot: Collection<KnowledgeNode>) {
    val nodes = snapshot.sortedWith(knowledgeOrder)
    val tierCounts = nodes.groupingBy { it.tier }.eachCount()

    fun filter(tier: MemoryTier?, category: KnowledgeCategory?, query: String): List<KnowledgeNode> {
        val noSearch = query.isBlank()
        if (noSearch && tier == null && category == null) return nodes
        return nodes.filter { node ->
            (tier == null || node.tier == tier) &&
                (category == null || node.category == category) &&
                (noSearch || node.label.contains(query, ignoreCase = true) ||
                    node.summary.contains(query, ignoreCase = true) ||
                    node.properties.values.any { it.contains(query, ignoreCase = true) })
        }
    }
}
