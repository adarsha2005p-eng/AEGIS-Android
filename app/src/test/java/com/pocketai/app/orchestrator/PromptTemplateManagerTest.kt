package com.pocketai.app.orchestrator

import android.content.Context
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MessageRole
import com.pocketai.app.data.repository.ChatRepository
import com.pocketai.app.tools.PocketTool
import com.pocketai.app.tools.ToolResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTemplateManagerTest {

    private val manager = PromptTemplateManager()

    private val dummyHapticTool = object : PocketTool {
        override val name = "trigger_haptic"
        override val displayName = "Haptic Feedback"
        override val description = "Triggers a vibration pulse"
        override val requiredPermissions = emptyList<String>()
        override val isSensitiveAction = false
        override suspend fun execute(context: Context, params: Map<String, String>) =
            ToolResult.Success("Haptic pulse delivered.")
    }

    @Test
    fun testNormalUserAssistantConversation() {
        val history = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Hello!"),
            ChatMessageEntity(id = 2, role = MessageRole.ASSISTANT, content = "Hi there! How can I help?"),
            ChatMessageEntity(id = 3, role = MessageRole.USER, content = "Explain binary search.")
        )

        val prompt = manager.buildPrompt(
            history = history,
            memories = emptyList(),
            availableTools = emptyList(),
            format = PromptFormat.CHAT_ML
        )

        assertTrue(prompt.contains("<|im_start|>user\nHello!<|im_end|>"))
        assertTrue(prompt.contains("<|im_start|>assistant\nHi there! How can I help?<|im_end|>"))
        assertTrue(prompt.contains("<|im_start|>user\nExplain binary search.<|im_end|>"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
        assertFalse(prompt.contains("ON-DEVICE TOOLS:"))
        assertFalse(prompt.contains("<tool_call>"))
    }

    @Test
    fun testConversationContainingToolCall() {
        val history = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Check battery status"),
            ChatMessageEntity(id = 2, role = MessageRole.ASSISTANT, content = "<tool_call><name>get_battery_status</name></tool_call>")
        )

        val prompt = manager.buildPrompt(
            history = history,
            memories = emptyList(),
            availableTools = listOf(dummyHapticTool),
            format = PromptFormat.CHAT_ML
        )

        assertTrue(prompt.contains("ON-DEVICE TOOLS:"))
        assertTrue(prompt.contains("<tool_call><name>get_battery_status</name></tool_call>"))
    }

    @Test
    fun testConversationContainingToolResult() {
        val history = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Trigger haptic"),
            ChatMessageEntity(
                id = 2,
                role = MessageRole.TOOL,
                content = "Tool executed: trigger_haptic",
                toolName = "trigger_haptic",
                toolOutputJson = "Haptic pulse (120ms) delivered."
            )
        )

        val prompt = manager.buildPrompt(
            history = history,
            memories = emptyList(),
            availableTools = listOf(dummyHapticTool),
            format = PromptFormat.CHAT_ML
        )

        assertTrue(prompt.contains("<|im_start|>tool\ntrigger_haptic: Haptic pulse (120ms) delivered.<|im_end|>"))
        assertFalse(prompt.contains("Tool executed: trigger_haptic"))
    }

    @Test
    fun testMixedConversationIsolatesToolsFromOrdinaryChat() {
        val rawHistory = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Trigger haptic pulse"),
            ChatMessageEntity(
                id = 2,
                role = MessageRole.TOOL,
                content = "Tool executed: trigger_haptic",
                toolName = "trigger_haptic",
                toolOutputJson = "Haptic pulse (120ms) delivered."
            ),
            ChatMessageEntity(id = 3, role = MessageRole.ASSISTANT, content = "Haptic pulse (120ms) delivered.", modelTag = "native_tool"),
            ChatMessageEntity(id = 4, role = MessageRole.USER, content = "Explain artificial intelligence.")
        )

        val filtered = ChatRepository.filterForInference(rawHistory, includeToolHistory = false)
        val prompt = manager.buildPrompt(
            history = filtered,
            memories = emptyList(),
            availableTools = emptyList(),
            format = PromptFormat.CHAT_ML
        )

        assertFalse(prompt.contains("trigger_haptic"))
        assertFalse(prompt.contains("<|im_start|>tool"))
        assertFalse(prompt.contains("Haptic pulse"))
        assertTrue(prompt.contains("Trigger haptic pulse"))
        assertTrue(prompt.contains("Explain artificial intelligence."))
    }

    @Test
    fun testFreshConversationAfterPreviousToolExecution() {
        val rawHistory = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Check storage"),
            ChatMessageEntity(id = 2, role = MessageRole.TOOL, content = "Tool executed: get_storage_status", toolName = "get_storage_status"),
            ChatMessageEntity(id = 3, role = MessageRole.ASSISTANT, content = "Internal Storage: 84 GB free", modelTag = "native_tool"),
            ChatMessageEntity(id = 4, role = MessageRole.ASSISTANT, content = "No local GGUF model is loaded.", modelTag = "SYSTEM_OFFLINE"),
            ChatMessageEntity(id = 5, role = MessageRole.USER, content = "What is the capital of Japan?")
        )

        val filtered = ChatRepository.filterForInference(rawHistory, includeToolHistory = false)
        val prompt = manager.buildPrompt(
            history = filtered,
            memories = emptyList(),
            availableTools = emptyList(),
            format = PromptFormat.CHAT_ML
        )

        assertFalse(prompt.contains("get_storage_status"))
        assertFalse(prompt.contains("SYSTEM_OFFLINE"))
        assertFalse(prompt.contains("No local GGUF model"))
        assertTrue(prompt.contains("What is the capital of Japan?"))
    }

    @Test
    fun testContextTruncationRespectsTokenLimits() {
        val longHistory = listOf(
            ChatMessageEntity(id = 1, role = MessageRole.USER, content = "Oldest long context ".repeat(80)),
            ChatMessageEntity(id = 2, role = MessageRole.ASSISTANT, content = "Oldest long reply ".repeat(80)),
            ChatMessageEntity(id = 3, role = MessageRole.USER, content = "Latest binary search question")
        )

        val prompt = manager.buildPrompt(
            history = longHistory,
            memories = emptyList(),
            availableTools = emptyList(),
            maxTokens = 512,
            lowRamMode = true,
            format = PromptFormat.CHAT_ML
        )

        assertFalse(prompt.contains("Oldest long context"))
        assertTrue(prompt.contains("Latest binary search question"))
    }
}
