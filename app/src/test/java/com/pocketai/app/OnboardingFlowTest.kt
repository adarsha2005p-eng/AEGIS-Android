package com.pocketai.app

import com.pocketai.app.data.repository.LocalGgufModel
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.device.Arm64Profile
import com.pocketai.app.device.CpuFeatures
import com.pocketai.app.device.DeviceMetrics
import com.pocketai.app.device.DeviceTier
import com.pocketai.app.ui.screens.onboarding.CompatibilityVerdict
import com.pocketai.app.ui.screens.onboarding.OnboardingViewModel
import com.pocketai.app.ui.screens.onboarding.PreparationStage
import com.pocketai.app.ui.screens.onboarding.SetupStep
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingFlowTest {

    private fun coreModel(installed: Boolean = false) = LocalGgufModel(
        id = ModelRepository.AEGIS_CORE_ID,
        name = ModelRepository.AEGIS_CORE_DISPLAY_NAME,
        parameterSize = "0.5B",
        quantization = "Q4_K_M",
        fileSizeMb = 468,
        ramRequirementMb = 680,
        description = "AEGIS Core",
        fileName = ModelRepository.AEGIS_CORE_FILE_NAME,
        isInstalled = installed,
        localPath = if (installed) "/data/user/0/com.pocketai.app/files/models/${ModelRepository.AEGIS_CORE_FILE_NAME}" else null,
        isRecommendedFor4GB = true,
        originalModelName = ModelRepository.AEGIS_CORE_DISPLAY_NAME
    )

    private fun metrics(
        totalRamMb: Long = 8192,
        availableRamMb: Long = 3600,
        availableStorageMb: Long = 4096,
        isArm64Device: Boolean = true,
        supportedAbis: List<String> = listOf("arm64-v8a")
    ) = DeviceMetrics(
        totalRamMb = totalRamMb,
        availableRamMb = availableRamMb,
        ramUsagePercent = 50,
        isLowMemory = false,
        batteryPercent = 85,
        isCharging = false,
        isPowerSaveMode = false,
        cpuCores = 8,
        tier = DeviceTier.MID_TIER_6_8GB,
        recommendedThreads = 4,
        recommendedContextLength = 2048,
        recommendedQuantization = "Q4_K_M",
        isArm64Device = isArm64Device,
        androidVersion = "13",
        apiLevel = 33,
        supportedAbis = supportedAbis,
        cpuArchitecture = if (isArm64Device) "aarch64" else "x86_64",
        cpuFeatures = CpuFeatures(hasNeon = true, hasFp16 = true, hasDotProd = true),
        arm64Profile = if (isArm64Device) Arm64Profile.ARM64_OPTIMIZED else Arm64Profile.UNSUPPORTED_ABI,
        availableStorageMb = availableStorageMb
    )

    @Test
    fun `fresh install starts at welcome step`() {
        val (show, step) = OnboardingViewModel.shouldShowOnboarding(
            onboardingCompletedFlag = null,
            isCoreModelInstalled = false
        )
        assertTrue(show)
        assertEquals(SetupStep.WELCOME, step)
    }

    @Test
    fun `compatible device passes compatibility check`() {
        val (verdict, _) = OnboardingViewModel.evaluateCompatibility(
            metrics = metrics(totalRamMb = 8192, availableRamMb = 3600, availableStorageMb = 4096),
            coreModel = coreModel(installed = false)
        )
        assertEquals(CompatibilityVerdict.COMPATIBLE, verdict)
        assertTrue(verdict.canContinue)
    }

    @Test
    fun `tight ram device reports compatible with limitations`() {
        val (verdict, _) = OnboardingViewModel.evaluateCompatibility(
            metrics = metrics(totalRamMb = 4096, availableRamMb = 760, availableStorageMb = 2000),
            coreModel = coreModel(installed = false)
        )
        assertEquals(CompatibilityVerdict.COMPATIBLE_WITH_LIMITATIONS, verdict)
        assertTrue(verdict.canContinue)
    }

    @Test
    fun `insufficient ram or storage blocks setup`() {
        val (lowRamVerdict, _) = OnboardingViewModel.evaluateCompatibility(
            metrics = metrics(totalRamMb = 2048, availableRamMb = 300, availableStorageMb = 2000),
            coreModel = coreModel(installed = false)
        )
        assertEquals(CompatibilityVerdict.INSUFFICIENT_RESOURCES, lowRamVerdict)
        assertFalse(lowRamVerdict.canContinue)

        val (lowStorageVerdict, _) = OnboardingViewModel.evaluateCompatibility(
            metrics = metrics(totalRamMb = 8192, availableRamMb = 3600, availableStorageMb = 200),
            coreModel = coreModel(installed = false)
        )
        assertEquals(CompatibilityVerdict.INSUFFICIENT_RESOURCES, lowStorageVerdict)
        assertFalse(lowStorageVerdict.canContinue)
    }

    @Test
    fun `unsupported processor architecture blocks setup`() {
        val (verdict, _) = OnboardingViewModel.evaluateCompatibility(
            metrics = metrics(isArm64Device = false, supportedAbis = listOf("armeabi-v7a")),
            coreModel = coreModel(installed = false)
        )
        assertEquals(CompatibilityVerdict.UNSUPPORTED_ARCHITECTURE, verdict)
        assertFalse(verdict.canContinue)
    }

    @Test
    fun `storage and core file validation reject missing or corrupted files`() {
        assertTrue(ModelRepository.hasSufficientStorageForCore(ModelRepository.REQUIRED_STORAGE_MB))
        assertFalse(ModelRepository.hasSufficientStorageForCore(ModelRepository.REQUIRED_STORAGE_MB - 1))

        val missing = File("non_existent_aegis_core.gguf")
        assertFalse(ModelRepository.isValidCoreFile(missing))

        val tempCorrupt = File.createTempFile("corrupt_core", ".gguf").apply {
            writeText("CORRUPTED_DATA")
            deleteOnExit()
        }
        assertFalse(ModelRepository.isValidCoreFile(tempCorrupt))
    }

    @Test
    fun `interrupted onboarding resumes automatic preparation`() {
        val (show, step) = OnboardingViewModel.shouldShowOnboarding(
            onboardingCompletedFlag = false,
            isCoreModelInstalled = true
        )
        assertTrue(show)
        assertEquals(SetupStep.PREPARING, step)

        val (showMissing, stepMissing) = OnboardingViewModel.shouldShowOnboarding(
            onboardingCompletedFlag = false,
            isCoreModelInstalled = false
        )
        assertTrue(showMissing)
        assertEquals(SetupStep.PREPARING, stepMissing)
    }

    @Test
    fun `completed onboarding with installed model skips directly to chat`() {
        val (show, step) = OnboardingViewModel.shouldShowOnboarding(
            onboardingCompletedFlag = true,
            isCoreModelInstalled = true
        )
        assertFalse(show)
        assertEquals(SetupStep.READY, step)
    }

    @Test
    fun `existing user upgrade with installed model skips onboarding`() {
        val (show, step) = OnboardingViewModel.shouldShowOnboarding(
            onboardingCompletedFlag = null,
            isCoreModelInstalled = true
        )
        assertFalse(show)
        assertEquals(SetupStep.READY, step)
    }

    @Test
    fun `missing or corrupted core after completed onboarding triggers automatic repair`() {
        val (show, step) = OnboardingViewModel.shouldShowOnboarding(
            onboardingCompletedFlag = true,
            isCoreModelInstalled = false
        )
        assertTrue(show)
        assertEquals(SetupStep.PREPARING, step)
        assertEquals(5, PreparationStage.entries.size)
    }
}
