package com.pocketai.app.data.repository

import com.pocketai.app.data.database.dao.ChatDao
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MessageRole
import kotlinx.coroutines.flow.Flow

class ChatRepository(private val chatDao: ChatDao) {

    val messages: Flow<List<ChatMessageEntity>> = chatDao.getAllMessagesFlow()

    suspend fun getRecentMessages(limit: Int = 10): List<ChatMessageEntity> {
        return chatDao.getRecentMessages(limit).reversed()
    }

    suspend fun getRecentConversationContext(
        limit: Int = 10,
        includeToolHistory: Boolean = false
    ): List<ChatMessageEntity> {
        val fetchLimit = if (includeToolHistory) limit else (limit * 2).coerceAtLeast(12)
        val chronological = chatDao.getRecentMessages(fetchLimit).reversed()
        return filterForInference(chronological, includeToolHistory).takeLast(limit)
    }

    companion object {
        private val INTERNAL_SYSTEM_TAGS = setOf("SYSTEM_OFFLINE", "security", "permission")

        fun filterForInference(
            messages: List<ChatMessageEntity>,
            includeToolHistory: Boolean = false
        ): List<ChatMessageEntity> {
            return messages.filter { msg ->
                when (msg.role) {
                    MessageRole.USER -> true
                    MessageRole.SYSTEM -> false
                    MessageRole.TOOL -> includeToolHistory
                    MessageRole.ASSISTANT -> {
                        if (msg.modelTag in INTERNAL_SYSTEM_TAGS) {
                            false
                        } else if (!includeToolHistory && msg.modelTag == "native_tool") {
                            false
                        } else {
                            true
                        }
                    }
                }
            }
        }
    }

    suspend fun addUserMessage(content: String): Long {
        return chatDao.insertMessage(
            ChatMessageEntity(
                role = MessageRole.USER,
                content = content
            )
        )
    }

    suspend fun addAssistantMessage(
        content: String,
        tokenCount: Int = 0,
        modelTag: String? = null
    ): Long {
        return chatDao.insertMessage(
            ChatMessageEntity(
                role = MessageRole.ASSISTANT,
                content = content,
                tokenCount = tokenCount,
                modelTag = modelTag
            )
        )
    }

    suspend fun addToolExecutionMessage(
        toolName: String,
        inputJson: String,
        outputJson: String
    ): Long {
        return chatDao.insertMessage(
            ChatMessageEntity(
                role = MessageRole.TOOL,
                content = "Tool executed: $toolName",
                toolName = toolName,
                toolInputJson = inputJson,
                toolOutputJson = outputJson
            )
        )
    }

    suspend fun clearHistory() {
        chatDao.clearAllMessages()
    }
}
