package com.pocketai.app.inference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InferenceConfigTest {

    @Test
    fun testResponseLengthProfiles() {
        assertEquals(96, ResponseLengthProfile.FAST.maxTokens)
        assertEquals(160, ResponseLengthProfile.BALANCED.maxTokens)
        assertEquals(256, ResponseLengthProfile.DETAILED.maxTokens)
    }

    @Test
    fun testDefaultModelConfigBalancedSettings() {
        val config = ModelConfig(modelPath = "/tmp/model.gguf")
        assertEquals(2048, config.contextLength)
        assertEquals(4, config.threadCount)
        assertEquals(4, config.threadCountBatch)
        assertEquals(256, config.batchSize)
        assertEquals(256, config.ubatchSize)
        assertTrue(config.useMmap)
        assertTrue(config.usePerformanceHint)
        assertEquals(ResponseLengthProfile.BALANCED.maxTokens, config.sampling.maxNewTokens)
    }
}
