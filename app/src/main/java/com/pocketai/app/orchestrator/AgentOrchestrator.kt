package com.pocketai.app.orchestrator

import android.util.Log
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.datastore.PocketPreferences
import com.pocketai.app.data.repository.ChatRepository
import com.pocketai.app.data.repository.MemoryRepository
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.inference.InferenceEngine
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.inference.LlamaCppEngine
import com.pocketai.app.inference.ModelConfig
import com.pocketai.app.inference.ResponseLengthProfile
import com.pocketai.app.tools.PocketTool
import com.pocketai.app.tools.ToolRegistry
import com.pocketai.app.tools.ToolResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

sealed interface AgentState {
    data object Idle : AgentState
    data object Thinking : AgentState
    data class Generating(val partialText: String) : AgentState
    data class ExecutingTool(val toolName: String) : AgentState
    data class RequiresConfirmation(
        val tool: PocketTool,
        val explanation: String,
        val params: Map<String, String>
    ) : AgentState
    data class Error(val message: String) : AgentState
}

class AgentOrchestrator(
    private val chatRepository: ChatRepository,
    private val memoryRepository: MemoryRepository,
    private val toolRegistry: ToolRegistry,
    private val inferenceEngine: InferenceEngine,
    private val promptTemplateManager: PromptTemplateManager,
    private val preferences: PocketPreferences,
    private val modelRepository: ModelRepository? = null
) {
    private val _agentState = MutableStateFlow<AgentState>(AgentState.Idle)
    val agentState: StateFlow<AgentState> = _agentState.asStateFlow()

    suspend fun handleUserMessage(
        promptText: String,
        overrideThreads: Int? = null,
        overrideThreadsBatch: Int? = null,
        overrideBatch: Int? = null,
        overrideMaxTokens: Int? = null,
        overrideUseAdpf: Boolean? = null
    ) {
        val trimmed = promptText.trim()
        if (trimmed.isEmpty()) return
        Log.i("AgentOrchestrator", "handleUserMessage started for: $trimmed")

        // 1. Record user message in local DB
        chatRepository.addUserMessage(trimmed)
        _agentState.value = AgentState.Thinking

        // 2. Offline Intent & Tool Routing (fast-path for direct hardware controls)
        val directMatch = findDirectToolMatch(trimmed)
        if (directMatch != null) {
            val (tool, params) = directMatch
            executeToolWithSafety(tool, params)
            return
        }

        // 3. Check Local Inference Engine Readiness & Auto-Load If Installed
        val prefs = preferences.userPreferencesFlow.first()
        var status = inferenceEngine.status.value
        val effectiveThreads = overrideThreads ?: prefs.inferenceThreads
        val effectiveThreadsBatch = overrideThreadsBatch ?: maxOf(effectiveThreads, 4)
        val effectiveBatch = overrideBatch ?: 256
        val effectiveMaxTokens = overrideMaxTokens ?: resolveTargetMaxTokens(trimmed, prefs.responseLengthProfile)

        if (status is InferenceStatus.Unloaded && modelRepository != null) {
            val installedModel = modelRepository.models.value.firstOrNull { it.id == prefs.selectedModelId && it.isInstalled }
                ?: modelRepository.models.value.firstOrNull { it.isInstalled }
            if (installedModel?.localPath != null) {
                inferenceEngine.loadModel(
                    ModelConfig(
                        modelPath = installedModel.localPath,
                        contextLength = prefs.contextLength,
                        threadCount = effectiveThreads,
                        threadCountBatch = effectiveThreadsBatch,
                        batchSize = effectiveBatch,
                        ubatchSize = effectiveBatch,
                        usePerformanceHint = overrideUseAdpf ?: true
                    )
                )
                status = inferenceEngine.status.value
            }
        }

        if (inferenceEngine is LlamaCppEngine) {
            inferenceEngine.updateRuntimeConfig(
                nThreads = effectiveThreads,
                nThreadsBatch = effectiveThreadsBatch,
                maxNewTokens = effectiveMaxTokens,
                usePerformanceHint = overrideUseAdpf
            )
        }

        if (status is InferenceStatus.Unloaded || status is InferenceStatus.Error || status is InferenceStatus.NoModelLoaded) {
            // Rule: Never use fake AI responses. Clearly distinguish implemented features from placeholders.
            chatRepository.addAssistantMessage(
                content = "No local GGUF model is loaded in memory. Go to the 'Models' tab to inspect recommended models (SmolLM2 1.7B, Qwen 2.5 1.5B, Llama 3.2 1B) and import a .gguf file for offline inference.",
                modelTag = "SYSTEM_OFFLINE"
            )
            _agentState.value = AgentState.Idle
            return
        }

        // 4. Retrieve context & memory with token budget optimization
        val needsToolContext = isToolRelatedQuery(trimmed)
        val history = chatRepository.getRecentConversationContext(
            limit = if (prefs.lowRamMode) 6 else 14,
            includeToolHistory = needsToolContext
        )
        val memories = memoryRepository.searchMemories(trimmed)

        val format = when {
            prefs.selectedModelId.contains("llama", ignoreCase = true) -> PromptFormat.LLAMA_3
            prefs.selectedModelId.contains("danube", ignoreCase = true) -> PromptFormat.ALPACA_INSTRUCT
            else -> PromptFormat.CHAT_ML
        }

        val formattedPrompt = promptTemplateManager.buildPrompt(
            history = history,
            memories = memories,
            availableTools = if (needsToolContext) toolRegistry.availableTools else emptyList(),
            maxTokens = prefs.contextLength,
            lowRamMode = prefs.lowRamMode,
            format = format
        )

        // 5. Execute local inference stream
        try {
            Log.i("AgentOrchestrator", "Starting streamInference with prompt length ${formattedPrompt.length}")
            val outputBuffer = StringBuilder()
            inferenceEngine.streamInference(formattedPrompt).collect { chunk ->
                outputBuffer.append(chunk)
                Log.i("AgentOrchestrator", "Received chunk: [$chunk]")
                _agentState.value = AgentState.Generating(outputBuffer.toString())
            }

            val finalOutput = outputBuffer.toString()
            Log.i("AgentOrchestrator", "Stream ended. Final output length: ${finalOutput.length}")

            // 6. Check if generated output contains a tool invocation
            val parsedToolCalls = ToolCallParser.parse(finalOutput)
            if (parsedToolCalls.isNotEmpty()) {
                val toolCall = parsedToolCalls.first()
                val targetTool = toolRegistry.findTool(toolCall.toolName)
                if (targetTool != null) {
                    executeToolWithSafety(targetTool, toolCall.arguments)
                    return
                } else {
                    // Security requirement C: Reject and block execution of unregistered or arbitrary tools
                    chatRepository.addAssistantMessage(
                        content = "Security Notice: Attempted invocation of unregistered tool '${toolCall.toolName}' was blocked.",
                        modelTag = "security"
                    )
                    _agentState.value = AgentState.Idle
                    return
                }
            }

            chatRepository.addAssistantMessage(
                content = finalOutput,
                modelTag = "llama.cpp"
            )
        } catch (e: Exception) {
            Log.e("AgentOrchestrator", "Local inference exception: ${e.message}", e)
            _agentState.value = AgentState.Error(e.message ?: "Local inference error")
        } finally {
            _agentState.value = AgentState.Idle
        }
    }

    private suspend fun executeToolWithSafety(tool: PocketTool, params: Map<String, String>) {
        // Requirement D: Sensitive actions always require explicit user confirmation
        if (tool.isSensitiveAction && params["confirmed"] != "true") {
            _agentState.value = AgentState.RequiresConfirmation(
                tool = tool,
                explanation = "Security Notice: Tool '${tool.displayName}' modifies device state or settings. Explicit user confirmation is strictly required.",
                params = params
            )
            return
        }

        _agentState.value = AgentState.ExecutingTool(tool.displayName)
        when (val result = toolRegistry.executeTool(tool.name, params)) {
            is ToolResult.Success -> {
                chatRepository.addToolExecutionMessage(
                    toolName = tool.name,
                    inputJson = params.toString(),
                    outputJson = result.output
                )
                chatRepository.addAssistantMessage(
                    content = result.output,
                    modelTag = "native_tool"
                )
            }
            is ToolResult.Error -> {
                chatRepository.addAssistantMessage(
                    content = "Tool Error: ${result.error}",
                    modelTag = "native_tool"
                )
            }
            is ToolResult.NeedsConfirmation -> {
                _agentState.value = AgentState.RequiresConfirmation(
                    tool = tool,
                    explanation = result.explanation,
                    params = result.params
                )
                return
            }
            is ToolResult.NeedsPermission -> {
                chatRepository.addAssistantMessage(
                    content = "Permission Required: Tool '${tool.displayName}' needs permissions: ${result.permissions.joinToString()}",
                    modelTag = "permission"
                )
            }
        }
        _agentState.value = AgentState.Idle
    }

    suspend fun confirmAndExecuteSensitiveTool(tool: PocketTool, params: Map<String, String>) {
        val confirmedParams = params.toMutableMap().apply { put("confirmed", "true") }
        executeToolWithSafety(tool, confirmedParams)
    }

    fun dismissToolConfirmation() {
        _agentState.value = AgentState.Idle
    }

    private fun resolveTargetMaxTokens(query: String, profile: ResponseLengthProfile): Int {
        val lower = query.lowercase()
        val needsDetailed = DETAILED_KEYWORDS.any { lower.contains(it) }
        return if (needsDetailed && profile != ResponseLengthProfile.DETAILED) {
            ResponseLengthProfile.DETAILED.maxTokens
        } else {
            profile.maxTokens
        }
    }

    private fun isToolRelatedQuery(query: String): Boolean {
        val lower = query.lowercase()
        return TOOL_QUERY_KEYWORDS.any { lower.contains(it) }
    }

    companion object {
        private val DETAILED_KEYWORDS = listOf(
            "continue", "elaborate", "in detail", "step by step", "step-by-step",
            "algorithm", "binary search", "code", "example", "five ", "paragraphs", "explain how"
        )
        private val TOOL_QUERY_KEYWORDS = listOf(
            "battery", "storage", "disk", "space", "time", "date", "clock",
            "vibrat", "haptic", "volume", "network", "wifi", "airplane",
            "screen", "brightness", "device", "phone", "tool"
        )
    }

    private fun findDirectToolMatch(query: String): Pair<PocketTool, Map<String, String>>? {
        val lower = query.lowercase()
        return when {
            lower.contains("battery") -> {
                toolRegistry.findTool("get_battery_status")?.let { it to emptyMap() }
            }
            lower.contains("storage") || lower.contains("disk") || lower.contains("space") -> {
                toolRegistry.findTool("get_storage_status")?.let { it to emptyMap() }
            }
            lower.contains("time") || lower.contains("date") || lower.contains("clock") -> {
                toolRegistry.findTool("get_system_time")?.let { it to emptyMap() }
            }
            lower.contains("vibrat") || lower.contains("haptic") -> {
                toolRegistry.findTool("trigger_haptic")?.let { it to emptyMap() }
            }
            lower.contains("volume up") -> {
                toolRegistry.findTool("adjust_volume")?.let { it to mapOf("direction" to "up") }
            }
            lower.contains("volume down") -> {
                toolRegistry.findTool("adjust_volume")?.let { it to mapOf("direction" to "down") }
            }
            lower.contains("network") || lower.contains("wifi") || lower.contains("airplane") -> {
                toolRegistry.findTool("get_network_status")?.let { it to emptyMap() }
            }
            lower.contains("screen") || lower.contains("brightness") -> {
                toolRegistry.findTool("get_screen_brightness")?.let { it to emptyMap() }
            }
            else -> null
        }
    }
}
