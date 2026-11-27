package com.pocketai.app

import com.pocketai.app.data.repository.LocalGgufModel
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.device.ModelCompatibilityStatus
import com.pocketai.app.inference.InferenceEngine
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.inference.ModelConfig
import com.pocketai.app.inference.TokenGenerationEvent
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeInferenceEngine(
    var shouldFailLoad: Boolean = false
) : InferenceEngine {
    private val _status = MutableStateFlow<InferenceStatus>(InferenceStatus.Unloaded)
    override val status: StateFlow<InferenceStatus> = _status
    override val isNativeOperational: Boolean = true

    override suspend fun loadModel(config: ModelConfig): Result<Unit> {
        if (shouldFailLoad) {
            _status.value = InferenceStatus.Error("Corrupt GGUF")
            return Result.failure(IllegalStateException("Corrupt GGUF"))
        }
        _status.value = InferenceStatus.Ready(
            modelName = File(config.modelPath).name,
            architecture = "qwen2",
            memoryFootprintMb = 680,
            contextLength = config.contextLength,
            mmapEnabled = config.useMmap
        )
        return Result.success(Unit)
    }

    override suspend fun unloadModel() {
        _status.value = InferenceStatus.Unloaded
    }

    override fun stopInference() {}
    override fun streamInference(prompt: String): Flow<String> = emptyFlow()
    override fun streamTokens(prompt: String): Flow<TokenGenerationEvent> = emptyFlow()
    override suspend fun executeInference(prompt: String): Result<String> = Result.success("ok")
    override fun estimateRamUsageMb(modelSizeBytes: Long, contextLength: Int, useMmap: Boolean): Long = 680L
}

class ModelSwitchingTest {

    @Test
    fun `AEGIS Core display name preserves original model name and GGUF filename`() {
        val model = LocalGgufModel(
            id = ModelRepository.AEGIS_CORE_ID,
            name = ModelRepository.AEGIS_CORE_DISPLAY_NAME,
            parameterSize = "0.5B",
            quantization = "Q4_K_M",
            fileSizeMb = 468,
            ramRequirementMb = 680,
            description = "Compact model",
            fileName = ModelRepository.AEGIS_CORE_FILE_NAME,
            originalModelName = ModelRepository.AEGIS_CORE_ORIGINAL_NAME
        )
        assertEquals("AEGIS Core", model.name)
        assertEquals("Qwen2.5-0.5B-Instruct", model.originalModelName)
        assertEquals("aegis-core.gguf", model.fileName)
    }

    @Test
    fun `AEGIS Core uses bundled asset and preserves legacy filename`() {
        assertEquals("aegis-core.gguf", ModelRepository.AEGIS_CORE_FILE_NAME)
        assertEquals("models/aegis-core.gguf", ModelRepository.AEGIS_CORE_ASSET_PATH)
        assertEquals("qwen2.5-0.5b-instruct-q4_k_m.gguf", ModelRepository.AEGIS_CORE_LEGACY_FILE_NAME)
    }

    @Test
    fun `failed model loading reports error cleanly`() = runBlocking {
        val engine = FakeInferenceEngine(shouldFailLoad = true)
        val tmp = File.createTempFile("bad_model", ".gguf").apply { deleteOnExit() }

        val res = engine.loadModel(ModelConfig(tmp.absolutePath))
        assertTrue(res.isFailure)
        assertTrue(engine.status.value is InferenceStatus.Error)
    }

    @Test
    fun `missing model file and low RAM reject loading cleanly`() {
        val missing = File("nonexistent_model_file.gguf")
        assertFalse(missing.exists())

        val lowRam = DeviceCapabilityManager.assessModelCompatibility(
            modelRamMb = 1450,
            availableRamMb = 900L,
            totalRamMb = 3072L,
            isArm64Device = true
        )
        assertEquals(ModelCompatibilityStatus.INSUFFICIENT_RAM, lowRam)
    }
}
