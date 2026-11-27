package com.pocketai.app

import com.pocketai.app.inference.ResponseLengthProfile
import com.pocketai.app.inference.SamplingParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputProfileTest {

    @Test
    fun `output profile labels and token limits match specification`() {
        assertEquals("Surface", ResponseLengthProfile.FAST.label)
        assertEquals(96, ResponseLengthProfile.FAST.maxTokens)

        assertEquals("Analytical", ResponseLengthProfile.BALANCED.label)
        assertEquals(160, ResponseLengthProfile.BALANCED.maxTokens)

        assertEquals("Critical", ResponseLengthProfile.DETAILED.label)
        assertEquals(256, ResponseLengthProfile.DETAILED.maxTokens)
    }

    @Test
    fun `datastore enum persistence round-trips all three profiles`() {
        ResponseLengthProfile.entries.forEach { profile ->
            val restored = ResponseLengthProfile.valueOf(profile.name)
            assertEquals(profile, restored)
        }
    }

    @Test
    fun `sampling parameters preserve natural EOS stop sequences across profiles`() {
        ResponseLengthProfile.entries.forEach { profile ->
            val params = SamplingParameters(maxNewTokens = profile.maxTokens)
            assertEquals(profile.maxTokens, params.maxNewTokens)
            assertTrue(params.stopSequences.contains("<|im_end|>"))
            assertTrue(params.stopSequences.contains("<|endoftext|>"))
            assertTrue(params.stopSequences.contains("</s>"))
        }
    }
}
