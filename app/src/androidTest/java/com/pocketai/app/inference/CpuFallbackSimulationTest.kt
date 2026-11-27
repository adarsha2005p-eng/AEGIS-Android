package com.pocketai.app.inference

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pocketai.app.device.Arm64Profile
import com.pocketai.app.device.DeviceCapabilityManager
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CpuFallbackSimulationTest {

    @After
    fun tearDown() {
        LlamaNativeBridge.clearSimulatedCpuFeatures()
    }

    private fun runShortInferenceAndAssertWorks(modelFile: File) {
        val handleRes = LlamaNativeBridge.initModel(
            modelPath = modelFile.absolutePath,
            nCtx = 512,
            nThreads = 4,
            useMmap = true
        )
        assertTrue("initModel failed: ${handleRes.exceptionOrNull()}", handleRes.isSuccess)
        val handle = handleRes.getOrThrow()
        try {
            val latch = CountDownLatch(1)
            val tokens = StringBuilder()
            var errorMsg: String? = null
            LlamaNativeBridge.startInference(
                handle = handle,
                prompt = "<|im_start|>user\nSay hi.<|im_end|>\n<|im_start|>assistant\n",
                sampling = SamplingParameters(maxNewTokens = 8),
                callback = object : NativeInferenceCallback {
                    override fun onToken(token: String, tokenId: Int): Boolean {
                        tokens.append(token)
                        return true
                    }
                    override fun onComplete(promptTokens: Int, completionTokens: Int, tokensPerSecond: Float, durationMs: Long) {
                        latch.countDown()
                    }
                    override fun onError(errorMessage: String) {
                        errorMsg = errorMessage
                        latch.countDown()
                    }
                }
            )
            assertTrue("Inference timed out", latch.await(30, TimeUnit.SECONDS))
            assertTrue("Inference error: $errorMsg", errorMsg == null)
            assertTrue("Expected non-empty token output", tokens.isNotEmpty())
        } finally {
            LlamaNativeBridge.freeModel(handle)
        }
    }

    @Test
    fun simulatedCpuProfilesAndQ4KmFallbackVerification() {
        assertTrue("Native library must be loaded", LlamaNativeBridge.isNativeLoaded)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val modelFile = File(context.filesDir, "models/qwen2.5-0.5b-instruct-q4_k_m.gguf")
        assertTrue("Test GGUF model missing at ${modelFile.absolutePath}", modelFile.exists())

        // A. Basic ARMv8-A (NEON only: FP16=0, DOTPROD=0, I8MM=0, SVE=0)
        LlamaNativeBridge.setSimulatedCpuFeatures(LlamaNativeBridge.CPU_FEATURE_NEON)
        val basicFeatures = DeviceCapabilityManager.decodeCpuFeatureBitmask(LlamaNativeBridge.getCpuFeaturesBitmask())
        assertEquals(Arm64Profile.BASIC_ARM64, DeviceCapabilityManager.classifyArm64Profile(true, basicFeatures))
        assertFalse("Basic ARMv8-A must NOT allow SDOT Q4_0_4_4", LlamaNativeBridge.canExecuteKernelType("Q4_0_4_4"))
        assertFalse("Basic ARMv8-A must NOT allow FP16_VA", LlamaNativeBridge.canExecuteKernelType("FP16_VA"))
        assertFalse("Basic ARMv8-A must NOT allow I8MM Q4_0_4_8", LlamaNativeBridge.canExecuteKernelType("Q4_0_4_8"))
        assertFalse("Basic ARMv8-A must NOT allow SVE Q4_0_8_8", LlamaNativeBridge.canExecuteKernelType("Q4_0_8_8"))
        assertTrue("Portable Q4_K_M NEON must be allowed", LlamaNativeBridge.canExecuteKernelType("Q4_K_M"))
        assertTrue("Portable Q4_0 NEON must be allowed", LlamaNativeBridge.canExecuteKernelType("Q4_0"))
        runShortInferenceAndAssertWorks(modelFile)

        // B. ARM64 Optimized (NEON + FP16 + DOTPROD, no I8MM/SVE)
        LlamaNativeBridge.setSimulatedCpuFeatures(
            LlamaNativeBridge.CPU_FEATURE_NEON or
                LlamaNativeBridge.CPU_FEATURE_FP16 or
                LlamaNativeBridge.CPU_FEATURE_DOTPROD
        )
        val optFeatures = DeviceCapabilityManager.decodeCpuFeatureBitmask(LlamaNativeBridge.getCpuFeaturesBitmask())
        assertEquals(Arm64Profile.ARM64_OPTIMIZED, DeviceCapabilityManager.classifyArm64Profile(true, optFeatures))
        assertTrue("ARM64 Optimized allows SDOT Q4_0_4_4", LlamaNativeBridge.canExecuteKernelType("Q4_0_4_4"))
        assertFalse("I8MM Q4_0_4_8 remains blocked without I8MM", LlamaNativeBridge.canExecuteKernelType("Q4_0_4_8"))
        assertFalse("SVE Q4_0_8_8 remains blocked without SVE", LlamaNativeBridge.canExecuteKernelType("Q4_0_8_8"))
        runShortInferenceAndAssertWorks(modelFile)

        // C. ARM64 Advanced (NEON + FP16 + DOTPROD + I8MM)
        LlamaNativeBridge.setSimulatedCpuFeatures(
            LlamaNativeBridge.CPU_FEATURE_NEON or
                LlamaNativeBridge.CPU_FEATURE_FP16 or
                LlamaNativeBridge.CPU_FEATURE_DOTPROD or
                LlamaNativeBridge.CPU_FEATURE_I8MM
        )
        val advFeatures = DeviceCapabilityManager.decodeCpuFeatureBitmask(LlamaNativeBridge.getCpuFeaturesBitmask())
        assertEquals(Arm64Profile.ARM64_ADVANCED, DeviceCapabilityManager.classifyArm64Profile(true, advFeatures))
        assertTrue("ARM64 Advanced allows SDOT Q4_0_4_4", LlamaNativeBridge.canExecuteKernelType("Q4_0_4_4"))
        assertFalse("SVE Q4_0_8_8 remains blocked without SVE", LlamaNativeBridge.canExecuteKernelType("Q4_0_8_8"))
        runShortInferenceAndAssertWorks(modelFile)
    }
}
