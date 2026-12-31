package com.opendroid.ai.data.db.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "task_history",
    indices = [
        Index(value = ["planId", "timestamp"])
    ]
)
data class TaskHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stepId: String,
    val planId: String,
    val description: String,
    val actionType: String,
    val paramsJson: String,
    val success: Boolean,
    val resultData: String?,
    val errorMessage: String?,
    val timestamp: Long = System.currentTimeMillis()
)
