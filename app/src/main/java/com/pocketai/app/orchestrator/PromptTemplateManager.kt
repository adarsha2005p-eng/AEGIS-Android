package com.pocketai.app.orchestrator

import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MemoryFactEntity
import com.pocketai.app.data.database.entities.MessageRole
import com.pocketai.app.tools.PocketTool

enum class PromptFormat {
    CHAT_ML,       // SmolLM2, Qwen 2.5
    LLAMA_3,       // Llama 3.2
    ALPACA_INSTRUCT // Danube3 / Minimal
}

class PromptTemplateManager(
    private val budgetManager: ContextBudgetManager = ContextBudgetManager()
) {

    companion object {
        const val BASE_SYSTEM_PROMPT = """You are PocketAI, a 100% offline personal AI assistant operating on Android.
You execute strictly on the local hardware via llama.cpp with zero cloud access.
Rules:
1. Provide clear, helpful, accurate answers directly in natural language.
2. Respect user privacy. Never simulate fake web search or cloud services."""

        const val TOOL_CALL_RULE = """
3. When the user requests phone actions (battery, storage, volume, haptics), output a tool call: <tool_call><name>tool_name</name></tool_call>."""
    }

    fun buildPrompt(
        history: List<ChatMessageEntity>,
        memories: List<MemoryFactEntity>,
        availableTools: List<PocketTool>,
        maxTokens: Int = 2048,
        lowRamMode: Boolean = true,
        format: PromptFormat = PromptFormat.CHAT_ML
    ): String {
        val budget = budgetManager.calculateBudget(maxTokens, lowRamMode)
        val systemBase = if (availableTools.isNotEmpty()) {
            BASE_SYSTEM_PROMPT + TOOL_CALL_RULE
        } else {
            BASE_SYSTEM_PROMPT
        }
        val bundle = budgetManager.optimizePrompt(
            systemBase = systemBase,
            history = history,
            memories = memories,
            tools = availableTools,
            budget = budget
        )

        return when (format) {
            PromptFormat.CHAT_ML -> formatChatMl(bundle.systemPrompt, bundle.prunedHistory)
            PromptFormat.LLAMA_3 -> formatLlama3(bundle.systemPrompt, bundle.prunedHistory)
            PromptFormat.ALPACA_INSTRUCT -> formatAlpaca(bundle.systemPrompt, bundle.prunedHistory)
        }
    }

    private fun formatToolContent(message: ChatMessageEntity): String {
        return if (!message.toolName.isNullOrBlank() && !message.toolOutputJson.isNullOrBlank()) {
            "${message.toolName}: ${message.toolOutputJson}"
        } else {
            message.content
        }
    }

    private fun formatChatMl(systemPrompt: String, history: List<ChatMessageEntity>): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n").append(systemPrompt).append("<|im_end|>\n")

        history.forEach { message ->
            when (message.role) {
                MessageRole.USER -> sb.append("<|im_start|>user\n").append(message.content).append("<|im_end|>\n")
                MessageRole.ASSISTANT -> sb.append("<|im_start|>assistant\n").append(message.content).append("<|im_end|>\n")
                MessageRole.TOOL -> sb.append("<|im_start|>tool\n").append(formatToolContent(message)).append("<|im_end|>\n")
                MessageRole.SYSTEM -> {}
            }
        }
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }

    private fun formatLlama3(systemPrompt: String, history: List<ChatMessageEntity>): String {
        val sb = StringBuilder()
        sb.append("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n")
        sb.append(systemPrompt).append("<|eot_id|>")

        history.forEach { message ->
            when (message.role) {
                MessageRole.USER -> sb.append("<|start_header_id|>user<|end_header_id|>\n\n").append(message.content).append("<|eot_id|>")
                MessageRole.ASSISTANT -> sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n").append(message.content).append("<|eot_id|>")
                MessageRole.TOOL -> sb.append("<|start_header_id|>tool<|end_header_id|>\n\n").append(formatToolContent(message)).append("<|eot_id|>")
                MessageRole.SYSTEM -> {}
            }
        }
        sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
        return sb.toString()
    }

    private fun formatAlpaca(systemPrompt: String, history: List<ChatMessageEntity>): String {
        val sb = StringBuilder()
        sb.append("### Instruction:\n").append(systemPrompt).append("\n\n")

        history.forEach { message ->
            when (message.role) {
                MessageRole.USER -> sb.append("User: ").append(message.content).append("\n")
                MessageRole.ASSISTANT -> sb.append("PocketAI: ").append(message.content).append("\n")
                MessageRole.TOOL -> sb.append("Tool: ").append(formatToolContent(message)).append("\n")
                MessageRole.SYSTEM -> {}
            }
        }
        sb.append("### Response:\nPocketAI: ")
        return sb.toString()
    }
}
