package com.pocketai.app.data.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
    TOOL
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val role: MessageRole,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val tokenCount: Int = 0,
    val toolName: String? = null,
    val toolInputJson: String? = null,
    val toolOutputJson: String? = null,
    val modelTag: String? = null
)
