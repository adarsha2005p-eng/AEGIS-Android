package com.pocketai.app

import com.pocketai.app.device.Arm64Profile
import com.pocketai.app.device.CpuFeatures
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.device.ModelCompatibilityStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatibilityAuditTest {

    @Test
    fun `arm64-v8a detection rejects 32-bit only devices`() {
        assertTrue(DeviceCapabilityManager.isArm64Supported(arrayOf("arm64-v8a", "armeabi-v7a")))
        assertFalse(DeviceCapabilityManager.isArm64Supported(arrayOf("armeabi-v7a", "armeabi")))
        assertFalse(DeviceCapabilityManager.isArm64Supported(arrayOf("x86")))
    }

    @Test
    fun `cpu feature bitmask and ARM64 profile classification map accurately`() {
        val basic = DeviceCapabilityManager.decodeCpuFeatureBitmask(1 shl 0) // NEON only
        assertTrue(basic.hasNeon)
        assertFalse(basic.hasDotProd)
        assertEquals(Arm64Profile.BASIC_ARM64, DeviceCapabilityManager.classifyArm64Profile(true, basic))

        val optimized = DeviceCapabilityManager.decodeCpuFeatureBitmask((1 shl 0) or (1 shl 1) or (1 shl 2))
        assertTrue(optimized.hasFp16)
        assertTrue(optimized.hasDotProd)
        assertEquals(Arm64Profile.ARM64_OPTIMIZED, DeviceCapabilityManager.classifyArm64Profile(true, optimized))

        val advanced = CpuFeatures(hasNeon = true, hasFp16 = true, hasDotProd = true, hasI8mm = true)
        assertEquals(Arm64Profile.ARM64_ADVANCED, DeviceCapabilityManager.classifyArm64Profile(true, advanced))

        assertEquals(Arm64Profile.UNSUPPORTED_ABI, DeviceCapabilityManager.classifyArm64Profile(false, advanced))
    }

    @Test
    fun `cpu feature summary formats detected flags independently of model recommendations`() {
        assertEquals("None detected", CpuFeatures().toSummaryString())
        assertEquals("NEON", DeviceCapabilityManager.decodeCpuFeatureBitmask(1).toSummaryString())
        assertEquals(
            "NEON · FP16 · DOTPROD",
            DeviceCapabilityManager.decodeCpuFeatureBitmask(0x7).toSummaryString()
        )
        assertEquals(
            "NEON · FP16 · DOTPROD · I8MM · SVE",
            DeviceCapabilityManager.decodeCpuFeatureBitmask(0x1F).toSummaryString()
        )
    }

    @Test
    fun `kernel selection guards SDOT I8MM FP16 and SVE across simulated CPU profiles`() {
        val basic = CpuFeatures(hasNeon = true)
        assertTrue(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_K_M", basic))
        assertTrue(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0", basic))
        assertFalse(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_4_4", basic))
        assertFalse(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_4_8", basic))
        assertFalse(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_8_8", basic))
        assertFalse(DeviceCapabilityManager.isKernelSupportedForCpu("FP16_VA", basic))

        val optimized = CpuFeatures(hasNeon = true, hasFp16 = true, hasDotProd = true)
        assertTrue(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_4_4", optimized))
        assertFalse(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_4_8", optimized))
        assertFalse(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_8_8", optimized))

        val advanced = CpuFeatures(hasNeon = true, hasFp16 = true, hasDotProd = true, hasI8mm = true)
        assertTrue(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_4_8", advanced))
        assertFalse(DeviceCapabilityManager.isKernelSupportedForCpu("Q4_0_8_8", advanced))
    }

    @Test
    fun `3GB and 4GB devices recommend compact 500M-0_5B models and flag 1_7B when RAM is tight`() {
        assertEquals(
            ModelCompatibilityStatus.RECOMMENDED,
            DeviceCapabilityManager.assessModelCompatibility(580, 1100L, 3072L, true)
        )
        assertEquals(
            ModelCompatibilityStatus.INSUFFICIENT_RAM,
            DeviceCapabilityManager.assessModelCompatibility(1380, 1100L, 3072L, true)
        )

        assertEquals(
            ModelCompatibilityStatus.RECOMMENDED,
            DeviceCapabilityManager.assessModelCompatibility(680, 1500L, 4096L, true)
        )
        assertEquals(
            ModelCompatibilityStatus.TIGHT_RAM,
            DeviceCapabilityManager.assessModelCompatibility(1380, 1500L, 4096L, true)
        )
    }

    @Test
    fun `6GB 8GB and 12GB devices support catalog models and factor in context length`() {
        assertEquals(
            ModelCompatibilityStatus.RECOMMENDED,
            DeviceCapabilityManager.assessModelCompatibility(1450, 2400L, 6144L, true, 2048)
        )
        assertEquals(
            ModelCompatibilityStatus.RECOMMENDED,
            DeviceCapabilityManager.assessModelCompatibility(1450, 6000L, 12288L, true, 4096)
        )
        // Larger 8192 context adds ~576 MB overhead
        assertEquals(
            ModelCompatibilityStatus.TIGHT_RAM,
            DeviceCapabilityManager.assessModelCompatibility(1450, 2200L, 6144L, true, 8192)
        )
    }

    @Test
    fun `unsupported ABI returns UNSUPPORTED_ABI regardless of RAM`() {
        assertEquals(
            ModelCompatibilityStatus.UNSUPPORTED_ABI,
            DeviceCapabilityManager.assessModelCompatibility(580, 4000L, 8192L, false)
        )
    }
}
