package com.pocketai.app.orchestrator

import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextBudgetManagerTest {

    private val budgetManager = ContextBudgetManager()

    @Test
    fun testLowRamModeClampsTo2048Tokens() {
        val budget = budgetManager.calculateBudget(maxContextTokens = 8192, lowRamMode = true)
        assertEquals(2048, budget.maxTotalTokens)
        assertEquals(256, budget.reservedGenerationTokens)
        assertEquals(2048 - 256, budget.availablePromptTokens)
    }

    @Test
    fun testStandardBudgetWhenLowRamDisabled() {
        val budget = budgetManager.calculateBudget(maxContextTokens = 4096, lowRamMode = false)
        assertEquals(4096, budget.maxTotalTokens)
        assertEquals(512, budget.reservedGenerationTokens)
        assertEquals(4096 - 512, budget.availablePromptTokens)
    }

    @Test
    fun testPrunesOldestMessagesFirst() {
        val budget = budgetManager.calculateBudget(maxContextTokens = 512, lowRamMode = true)

        val messages = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Very old message 1 ".repeat(40)),
            ChatMessageEntity(id = 2, role = MessageRole.ASSISTANT, content = "Very old reply 2 ".repeat(40)),
            ChatMessageEntity(id = 3, role = MessageRole.USER, content = "Recent message 3"),
            ChatMessageEntity(id = 4, role = MessageRole.ASSISTANT, content = "Recent reply 4"),
            ChatMessageEntity(id = 5, role = MessageRole.USER, content = "Latest command 5")
        )

        val result = budgetManager.optimizePrompt(
            systemBase = "You are PocketAI.",
            history = messages,
            memories = emptyList(),
            tools = emptyList(),
            budget = budget
        )

        // Oldest messages (id 1, 2) should be dropped to fit inside the 512 token budget
        assertTrue(result.prunedHistory.size < messages.size)
        assertTrue(result.prunedHistory.none { it.id == 1L })
        // Latest message (id 5) must always be preserved
        assertEquals(5L, result.prunedHistory.last().id)
    }

    @Test
    fun testPreservesAllMessagesWhenUnderBudget() {
        val budget = budgetManager.calculateBudget(maxContextTokens = 2048, lowRamMode = true)

        val messages = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Brief message 1"),
            ChatMessageEntity(id = 2, role = MessageRole.ASSISTANT, content = "Brief reply 2"),
            ChatMessageEntity(id = 3, role = MessageRole.USER, content = "Brief message 3")
        )

        val result = budgetManager.optimizePrompt(
            systemBase = "You are PocketAI.",
            history = messages,
            memories = emptyList(),
            tools = emptyList(),
            budget = budget
        )

        assertEquals(messages.size, result.prunedHistory.size)
        assertEquals(3L, result.prunedHistory.last().id)
    }
}
