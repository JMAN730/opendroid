package com.opendroid.ai.data.db.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "conversations",
    // SQLite appends rowid to each index. Tail deletes need it immediately after sessionId.
    indices = [Index(value = ["sessionId"]), Index(value = ["sessionId", "timestamp"])]
)
data class ConversationEntity(
    @PrimaryKey val id: String,
    val text: String,
    val sender: String, // "USER" or "AGENT"
    val timestamp: Long,
    val modelBadge: String? = null,
    val contactPickerData: String? = null,
    // Which chat history this message belongs to. See ChatSessionEntity.
    val sessionId: String
)
