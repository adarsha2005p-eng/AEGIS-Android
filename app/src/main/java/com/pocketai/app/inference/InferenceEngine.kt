package com.pocketai.app.inference

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class ResponseLengthProfile(
    val label: String,
    val maxTokens: Int,
    val description: String
) {
    FAST("Surface", 96, "Short and direct responses (~96 tokens max)"),
    BALANCED("Analytical", 160, "Balanced explanations and examples (~160 tokens max)"),
    DETAILED("Critical", 256, "More comprehensive answers (~256 tokens max)")
}

data class SamplingParameters(
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val repeatPenalty: Float = 1.1f,
    val maxNewTokens: Int = ResponseLengthProfile.BALANCED.maxTokens,
    val stopSequences: List<String> = listOf("<|im_end|>", "<|endoftext|>", "</s>")
)

data class ModelConfig(
    val modelPath: String,
    val contextLength: Int = 2048,
    val threadCount: Int = 4,
    val threadCountBatch: Int = 4,
    val batchSize: Int = 256,
    val ubatchSize: Int = 256,
    val useMmap: Boolean = true,
    val useGpu: Boolean = false,
    val usePerformanceHint: Boolean = true,
    val sampling: SamplingParameters = SamplingParameters()
)

data class GenerationMetrics(
    val promptTokens: Int,
    val completionTokens: Int,
    val tokensPerSecond: Float,
    val durationMs: Long,
    val memoryUsedMb: Long
)

sealed interface TokenGenerationEvent {
    data class Token(val text: String, val index: Int) : TokenGenerationEvent
    data class Metrics(val data: GenerationMetrics) : TokenGenerationEvent
    data object Complete : TokenGenerationEvent
    data class Error(val reason: String) : TokenGenerationEvent
}

sealed interface InferenceStatus {
    data object Unloaded : InferenceStatus
    data class Loading(val progress: Float, val detail: String = "") : InferenceStatus
    data class Ready(
        val modelName: String,
        val architecture: String,
        val memoryFootprintMb: Long,
        val contextLength: Int,
        val mmapEnabled: Boolean
    ) : InferenceStatus
    data class Inferring(val currentOutput: String) : InferenceStatus
    data class Error(val message: String) : InferenceStatus
    data class NoModelLoaded(val message: String) : InferenceStatus
}

interface InferenceEngine {
    val status: StateFlow<InferenceStatus>
    val isNativeOperational: Boolean
    suspend fun loadModel(config: ModelConfig): Result<Unit>
    suspend fun unloadModel()
    fun stopInference()
    fun streamInference(prompt: String): Flow<String>
    fun streamTokens(prompt: String): Flow<TokenGenerationEvent>
    suspend fun executeInference(prompt: String): Result<String>
    fun estimateRamUsageMb(modelSizeBytes: Long, contextLength: Int, useMmap: Boolean = true): Long
}
