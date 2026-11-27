package com.pocketai.app.inference

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log
import com.pocketai.app.device.DeviceCapabilityManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/**
 * Local llama.cpp inference engine implementation.
 *
 * Implements complete native resource lifecycle:
 * - Create: GGUF validation, memory mapping (use_mmap) to save resident memory on 4GB RAM devices
 * - Generate: Streaming token callbacks from C++ to Kotlin via NativeInferenceCallback
 * - Stop / Cancel: Atomic cancellation flag and coroutine awaitClose teardown
 * - Destroy: Clean native deallocation of sampler, context, and model weights
 * - Strict offline safety: Zero fake AI text; gates all execution behind verified native libraries
 */
class LlamaCppEngine(
    private val deviceCapabilityManager: DeviceCapabilityManager,
    private val appContext: Context? = null
) : InferenceEngine {

    companion object {
        private const val TAG = "LlamaCppEngine"
        private const val KV_CACHE_BYTES_PER_TOKEN = 1024L // Approximate KV cache bytes per context token
    }

    private val _status = MutableStateFlow<InferenceStatus>(InferenceStatus.Unloaded)
    override val status: StateFlow<InferenceStatus> = _status.asStateFlow()

    override val isNativeOperational: Boolean
        get() = LlamaNativeBridge.isNativeLoaded

    private var activeConfig: ModelConfig? = null
    private var nativeHandle: Long = 0L

    override suspend fun loadModel(config: ModelConfig): Result<Unit> = withContext(Dispatchers.IO) {
        val file = File(config.modelPath)
        if (!file.exists()) {
            val err = "GGUF model file not found at: ${config.modelPath}. Please verify model path."
            _status.value = InferenceStatus.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }

        _status.value = InferenceStatus.Loading(0.2f, "Inspecting GGUF binary header...")

        // 1. Inspect GGUF header directly from storage without loading weights
        val headerResult = GgufParser.parseHeader(file)
        val architecture = headerResult.getOrNull()?.architecture ?: "transformer"
        val modelContextLimit = headerResult.getOrNull()?.contextLength ?: config.contextLength

        // 2. Compute RAM budget (Weight size + KV cache + Android OS headroom)
        val effectiveContext = minOf(config.contextLength, modelContextLimit)
        val estimatedRamMb = estimateRamUsageMb(file.length(), effectiveContext, config.useMmap)

        val metrics = deviceCapabilityManager.refreshMetrics()
        val safetyBufferMb = 350 // Leave 350 MB free for Android system UI and background processes

        if (metrics.availableRamMb < (estimatedRamMb + safetyBufferMb)) {
            val err = "Insufficient RAM for safe execution on this device. Available: ${metrics.availableRamMb} MB, Required: ${estimatedRamMb + safetyBufferMb} MB. Aborting to prevent OS low-memory termination."
            _status.value = InferenceStatus.Error(err)
            return@withContext Result.failure(IllegalStateException(err))
        }

        _status.value = InferenceStatus.Loading(0.6f, "Initializing native engine...")

        // 3. Native JNI Bridge Invocation
        if (LlamaNativeBridge.isNativeLoaded) {
            val initResult = LlamaNativeBridge.initModelWithConfig(
                modelPath = file.absolutePath,
                nCtx = effectiveContext,
                nThreads = config.threadCount,
                nThreadsBatch = config.threadCountBatch,
                nBatch = config.batchSize,
                nUbatch = config.ubatchSize,
                useMmap = config.useMmap,
                useGpu = config.useGpu
            )

            initResult.fold(
                onSuccess = { handle ->
                    nativeHandle = handle
                    activeConfig = config
                    _status.value = InferenceStatus.Ready(
                        modelName = file.name,
                        architecture = architecture,
                        memoryFootprintMb = estimatedRamMb,
                        contextLength = effectiveContext,
                        mmapEnabled = config.useMmap
                    )
                    Log.i(TAG, "Native llama.cpp model loaded successfully. Handle: $handle, mmap: ${config.useMmap}")
                    Result.success(Unit)
                },
                onFailure = { error ->
                    activeConfig = null
                    nativeHandle = 0L
                    _status.value = InferenceStatus.Error(error.message ?: "Failed to initialize native model")
                    Result.failure(error)
                }
            )
        } else {
            val err = "Cannot load model: llama.cpp native library (libpocketai_llama.so) is not operational. Compilation is pending."
            activeConfig = null
            nativeHandle = 0L
            _status.value = InferenceStatus.Error(err)
            Result.failure(IllegalStateException(err))
        }
    }

    override suspend fun unloadModel() {
        withContext(Dispatchers.IO) {
            stopInference()
            if (nativeHandle != 0L) {
                LlamaNativeBridge.freeModel(nativeHandle)
                nativeHandle = 0L
            }
            activeConfig = null
            _status.value = InferenceStatus.Unloaded
            Log.i(TAG, "Model unloaded and native memory successfully freed.")
        }
    }

    override fun stopInference() {
        if (nativeHandle != 0L && LlamaNativeBridge.isNativeLoaded) {
            LlamaNativeBridge.stopInference(nativeHandle)
        }
    }

    fun updateRuntimeConfig(
        nThreads: Int? = null,
        nThreadsBatch: Int? = null,
        maxNewTokens: Int? = null,
        usePerformanceHint: Boolean? = null
    ) {
        val current = activeConfig ?: return
        val newThreads = nThreads ?: current.threadCount
        val newThreadsBatch = nThreadsBatch ?: current.threadCountBatch
        val newMaxTokens = maxNewTokens ?: current.sampling.maxNewTokens
        val newPerfHint = usePerformanceHint ?: current.usePerformanceHint

        activeConfig = current.copy(
            threadCount = newThreads,
            threadCountBatch = newThreadsBatch,
            usePerformanceHint = newPerfHint,
            sampling = current.sampling.copy(maxNewTokens = newMaxTokens)
        )
        if (nativeHandle != 0L && (nThreads != null || nThreadsBatch != null)) {
            LlamaNativeBridge.setThreads(nativeHandle, newThreads, newThreadsBatch)
        }
    }

    override fun streamInference(prompt: String): Flow<String> = flow {
        val config = activeConfig
        if (config == null) {
            emit("Error: No GGUF model loaded. Please select or import a model in the Models tab.")
            return@flow
        }

        if (!LlamaNativeBridge.isNativeLoaded || nativeHandle == 0L) {
            emit("Error: Native llama.cpp library is not loaded. Cannot execute inference without native backend.")
            return@flow
        }

        // Collect tokens from the native callback stream
        streamTokens(prompt).collect { event ->
            when (event) {
                is TokenGenerationEvent.Token -> emit(event.text)
                is TokenGenerationEvent.Error -> emit("Error: ${event.reason}")
                else -> {}
            }
        }
    }

    override fun streamTokens(prompt: String): Flow<TokenGenerationEvent> = channelFlow {
        val config = activeConfig
        if (config == null) {
            send(TokenGenerationEvent.Error("No GGUF model loaded."))
            return@channelFlow
        }

        if (!LlamaNativeBridge.isNativeLoaded || nativeHandle == 0L) {
            send(TokenGenerationEvent.Error("Native llama.cpp library is not operational."))
            return@channelFlow
        }

        _status.value = InferenceStatus.Inferring("")

        var tokenIndex = 0
        val nativeCallback = object : NativeInferenceCallback {
            override fun onToken(token: String, tokenId: Int): Boolean {
                val sent = trySend(TokenGenerationEvent.Token(token, tokenIndex++))
                return sent.isSuccess
            }

            override fun onComplete(
                promptTokens: Int,
                completionTokens: Int,
                tokensPerSecond: Float,
                durationMs: Long
            ) {
                Log.i(TAG, "onComplete: $promptTokens prompt, $completionTokens completion, $tokensPerSecond tps, $durationMs ms")
                val mem = try {
                    LlamaNativeBridge.getAllocatedBytes(nativeHandle) / (1024 * 1024)
                } catch (e: Throwable) {
                    0L
                }
                trySend(
                    TokenGenerationEvent.Metrics(
                        GenerationMetrics(
                            promptTokens = promptTokens,
                            completionTokens = completionTokens,
                            tokensPerSecond = tokensPerSecond,
                            durationMs = durationMs,
                            memoryUsedMb = mem
                        )
                    )
                )
                trySend(TokenGenerationEvent.Complete)
                close()
            }

            override fun onError(errorMessage: String) {
                trySend(TokenGenerationEvent.Error(errorMessage))
                close()
            }
        }

        try {
            withContext(Dispatchers.IO) {
                var hintSession: PerformanceHintManager.Session? = null
                if (config.usePerformanceHint && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appContext != null) {
                    try {
                        val hintMgr = appContext.getSystemService(PerformanceHintManager::class.java)
                        hintSession = hintMgr?.createHintSession(
                            intArrayOf(Process.myTid()),
                            16_666_666L
                        )
                        if (hintSession != null) {
                            Log.i(TAG, "ADPF PerformanceHintManager session acquired for tid=${Process.myTid()}")
                        }
                    } catch (e: Throwable) {
                        Log.w(TAG, "ADPF PerformanceHintManager unavailable: ${e.message}")
                    }
                }
                try {
                    LlamaNativeBridge.startInference(
                        handle = nativeHandle,
                        prompt = prompt,
                        sampling = config.sampling,
                        callback = nativeCallback
                    )
                } finally {
                    try {
                        hintSession?.close()
                    } catch (_: Throwable) {}
                }
            }
        } finally {
            close()
            stopInference()
            if (_status.value is InferenceStatus.Inferring) {
                _status.value = InferenceStatus.Ready(
                    modelName = File(config.modelPath).name,
                    architecture = "llama",
                    memoryFootprintMb = estimateRamUsageMb(File(config.modelPath).length(), config.contextLength, config.useMmap),
                    contextLength = config.contextLength,
                    mmapEnabled = config.useMmap
                )
            }
        }
    }

    override suspend fun executeInference(prompt: String): Result<String> {
        val config = activeConfig
            ?: return Result.failure(IllegalStateException("No GGUF model loaded. Select or import a model in the Models tab."))

        if (!LlamaNativeBridge.isNativeLoaded || nativeHandle == 0L) {
            return Result.failure(IllegalStateException("Native llama.cpp library is not operational."))
        }

        val sb = StringBuilder()
        var errorMsg: String? = null

        streamTokens(prompt).collect { event ->
            when (event) {
                is TokenGenerationEvent.Token -> sb.append(event.text)
                is TokenGenerationEvent.Error -> errorMsg = event.reason
                else -> {}
            }
        }

        return if (errorMsg != null) {
            Result.failure(IllegalStateException(errorMsg))
        } else {
            Result.success(sb.toString())
        }
    }

    override fun estimateRamUsageMb(modelSizeBytes: Long, contextLength: Int, useMmap: Boolean): Long {
        val weightsMb = if (useMmap) {
            // With memory mapping, weights are mapped into virtual address space and paged on-demand by Linux kernel
            (modelSizeBytes / (1024 * 1024)) / 3 // Approximate resident memory footprint with mmap
        } else {
            modelSizeBytes / (1024 * 1024) // Fully loaded into resident anonymous memory
        }
        val kvCacheMb = (contextLength * KV_CACHE_BYTES_PER_TOKEN) / (1024 * 1024)
        val workingBufferMb = 64L
        return weightsMb + kvCacheMb + workingBufferMb
    }
}
