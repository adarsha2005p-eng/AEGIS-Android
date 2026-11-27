package com.pocketai.app.orchestrator

import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MemoryFactEntity
import com.pocketai.app.data.database.entities.MessageRole
import com.pocketai.app.tools.PocketTool

data class ContextBudget(
    val maxTotalTokens: Int,
    val reservedGenerationTokens: Int,
    val availablePromptTokens: Int
)

data class FormattedPromptBundle(
    val systemPrompt: String,
    val prunedHistory: List<ChatMessageEntity>,
    val selectedMemories: List<MemoryFactEntity>,
    val estimatedTokens: Int
)

class ContextBudgetManager {

    companion object {
        private const val APPROX_CHARS_PER_TOKEN = 3.8f
    }

    fun calculateBudget(maxContextTokens: Int, lowRamMode: Boolean): ContextBudget {
        val total = if (lowRamMode) minOf(maxContextTokens, 2048) else maxContextTokens
        val generationReserve = if (lowRamMode) 256 else 512
        return ContextBudget(
            maxTotalTokens = total,
            reservedGenerationTokens = generationReserve,
            availablePromptTokens = (total - generationReserve).coerceAtLeast(128)
        )
    }

    fun optimizePrompt(
        systemBase: String,
        history: List<ChatMessageEntity>,
        memories: List<MemoryFactEntity>,
        tools: List<PocketTool>,
        budget: ContextBudget
    ): FormattedPromptBundle {
        var remainingTokens = budget.availablePromptTokens

        // 1. Account for Base System Prompt
        val systemTokens = estimateTokens(systemBase)
        remainingTokens = (remainingTokens - systemTokens).coerceAtLeast(64)

        // 2. Account for Tool Descriptions (only when tools are explicitly enabled for this turn)
        val toolsDescription = if (tools.isNotEmpty()) buildToolsDescription(tools) else ""
        val toolsTokens = estimateTokens(toolsDescription)
        remainingTokens = (remainingTokens - toolsTokens).coerceAtLeast(32)

        // 3. Select top relevant memories that fit within memory budget (~200 tokens)
        val memoryBudgetTokens = minOf(200, (remainingTokens / 4).coerceAtLeast(0))
        val selectedMemories = mutableListOf<MemoryFactEntity>()
        var memoryTokensUsed = 0

        for (fact in memories) {
            val factTokens = estimateTokens("- ${fact.key}: ${fact.content}\n")
            if (memoryTokensUsed + factTokens <= memoryBudgetTokens) {
                selectedMemories.add(fact)
                memoryTokensUsed += factTokens
            }
        }
        remainingTokens = (remainingTokens - memoryTokensUsed).coerceAtLeast(0)

        // 4. Filter non-chat system/tool rows when tools are disabled, then fit newest-to-oldest
        val eligibleHistory = history.filter { msg ->
            msg.role != MessageRole.SYSTEM && (tools.isNotEmpty() || msg.role != MessageRole.TOOL)
        }
        val prunedHistory = mutableListOf<ChatMessageEntity>()
        var historyTokensUsed = 0

        for ((idx, msg) in eligibleHistory.reversed().withIndex()) {
            val msgTokens = estimateTokens(msg.content) + 8 // +8 for role framing tokens
            if (historyTokensUsed + msgTokens <= remainingTokens || idx == 0) {
                prunedHistory.add(msg)
                historyTokensUsed += msgTokens
            } else {
                break
            }
        }
        val finalHistory = prunedHistory.reversed()

        val fullSystemPrompt = buildString {
            append(systemBase).append("\n\n")
            if (toolsDescription.isNotBlank()) {
                append("ON-DEVICE TOOLS:\n").append(toolsDescription).append("\n\n")
            }
            if (selectedMemories.isNotEmpty()) {
                append("ON-DEVICE MEMORY:\n")
                selectedMemories.forEach { append("- ").append(it.content).append("\n") }
                append("\n")
            }
        }

        val totalEstimated = systemTokens + toolsTokens + memoryTokensUsed + historyTokensUsed
        return FormattedPromptBundle(
            systemPrompt = fullSystemPrompt,
            prunedHistory = finalHistory,
            selectedMemories = selectedMemories,
            estimatedTokens = totalEstimated
        )
    }

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return (text.length / APPROX_CHARS_PER_TOKEN).toInt().coerceAtLeast(1)
    }

    private fun buildToolsDescription(tools: List<PocketTool>): String {
        return tools.joinToString("\n") { tool ->
            "- ${tool.name}: ${tool.description} (params: ${tool.parameters.joinToString { it.name }})"
        }
    }
}
