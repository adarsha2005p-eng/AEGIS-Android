package com.pocketai.app.device

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import com.pocketai.app.inference.LlamaNativeBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DeviceTier {
    LOW_END_4GB,      // <= 4 GB RAM (strictly optimized inference, Q2_K/Q4_K_M, 2048 ctx)
    MID_TIER_6_8GB,   // 4 GB - 8 GB RAM (Q4_K_M, 4096 ctx)
    FLAGSHIP_8GB_PLUS // > 8 GB RAM (Q8_0 / Q5_K_M, larger ctx)
}

enum class Arm64Profile(val label: String) {
    UNSUPPORTED_ABI("Unsupported ABI"),
    BASIC_ARM64("Basic ARM64"),
    ARM64_OPTIMIZED("ARM64 Optimized"),
    ARM64_ADVANCED("ARM64 Advanced")
}

data class CpuFeatures(
    val hasNeon: Boolean = false,
    val hasFp16: Boolean = false,
    val hasDotProd: Boolean = false,
    val hasI8mm: Boolean = false,
    val hasSve: Boolean = false
) {
    fun toSummaryString(): String {
        val flags = buildList {
            if (hasNeon) add("NEON")
            if (hasFp16) add("FP16")
            if (hasDotProd) add("DOTPROD")
            if (hasI8mm) add("I8MM")
            if (hasSve) add("SVE")
        }
        return if (flags.isEmpty()) "None detected" else flags.joinToString(" · ")
    }
}

enum class ModelCompatibilityStatus {
    RECOMMENDED,
    COMPATIBLE,
    TIGHT_RAM,
    INSUFFICIENT_RAM,
    UNSUPPORTED_ABI
}

data class DeviceMetrics(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val ramUsagePercent: Int,
    val isLowMemory: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isPowerSaveMode: Boolean,
    val cpuCores: Int,
    val tier: DeviceTier,
    val recommendedThreads: Int,
    val recommendedContextLength: Int,
    val recommendedQuantization: String,
    val isArm64Device: Boolean = true,
    val androidVersion: String = Build.VERSION.RELEASE ?: "Unknown",
    val apiLevel: Int = Build.VERSION.SDK_INT,
    val supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
    val cpuArchitecture: String = System.getProperty("os.arch") ?: "aarch64",
    val cpuFeatures: CpuFeatures = CpuFeatures(),
    val arm64Profile: Arm64Profile = Arm64Profile.BASIC_ARM64,
    val availableStorageMb: Long = 0L
)

class DeviceCapabilityManager(private val context: Context) {

    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager =
        context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val _metrics = MutableStateFlow(readCurrentMetrics())
    val metrics: StateFlow<DeviceMetrics> = _metrics.asStateFlow()

    fun refreshMetrics(): DeviceMetrics {
        val updated = readCurrentMetrics()
        _metrics.value = updated
        return updated
    }

    private fun readCurrentMetrics(): DeviceMetrics {
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)

        val totalMb = memoryInfo.totalMem / (1024 * 1024)
        val availMb = memoryInfo.availMem / (1024 * 1024)
        val usedMb = totalMb - availMb
        val usagePercent = if (totalMb > 0) ((usedMb * 100) / totalMb).toInt() else 0

        val batteryStatus: Intent? = IntentFilter(Intent.ACTION_BATTERY_CHANGED).let { filter ->
            context.registerReceiver(null, filter)
        }
        val level: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (scale > 0 && level >= 0) ((level * 100) / scale) else 100

        val status: Int = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val isPowerSave = powerManager.isPowerSaveMode
        val cpuCores = Runtime.getRuntime().availableProcessors()

        val tier = when {
            totalMb <= 4300 -> DeviceTier.LOW_END_4GB
            totalMb <= 8500 -> DeviceTier.MID_TIER_6_8GB
            else -> DeviceTier.FLAGSHIP_8GB_PLUS
        }

        val recommendedThreads = when (tier) {
            DeviceTier.LOW_END_4GB -> minOf(3, maxOf(2, cpuCores - 2))
            DeviceTier.MID_TIER_6_8GB -> minOf(4, maxOf(2, cpuCores - 2))
            DeviceTier.FLAGSHIP_8GB_PLUS -> minOf(6, maxOf(4, cpuCores - 2))
        }

        val recommendedContextLength = when (tier) {
            DeviceTier.LOW_END_4GB -> 2048
            DeviceTier.MID_TIER_6_8GB -> 4096
            DeviceTier.FLAGSHIP_8GB_PLUS -> 8192
        }

        val recommendedQuantization = when (tier) {
            DeviceTier.LOW_END_4GB -> "Q4_K_M (or Q2_K for extreme memory conservation)"
            DeviceTier.MID_TIER_6_8GB -> "Q4_K_M / Q5_K_M"
            DeviceTier.FLAGSHIP_8GB_PLUS -> "Q8_0 / Q5_K_M"
        }

        val abis = Build.SUPPORTED_ABIS
        val isArm64 = isArm64Supported(abis)
        val cpuFeatures = decodeCpuFeatureBitmask(LlamaNativeBridge.getCpuFeaturesBitmask())
        val arm64Profile = classifyArm64Profile(isArm64, cpuFeatures)
        val availableStorageMb = readAvailableStorageMb()

        return DeviceMetrics(
            totalRamMb = totalMb,
            availableRamMb = availMb,
            ramUsagePercent = usagePercent,
            isLowMemory = memoryInfo.lowMemory,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            isPowerSaveMode = isPowerSave,
            cpuCores = cpuCores,
            tier = tier,
            recommendedThreads = recommendedThreads,
            recommendedContextLength = recommendedContextLength,
            recommendedQuantization = recommendedQuantization,
            isArm64Device = isArm64,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            apiLevel = Build.VERSION.SDK_INT,
            supportedAbis = abis.toList(),
            cpuArchitecture = System.getProperty("os.arch") ?: "unknown",
            cpuFeatures = cpuFeatures,
            arm64Profile = arm64Profile,
            availableStorageMb = availableStorageMb
        )
    }

    private fun readAvailableStorageMb(): Long {
        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
        } catch (_: Exception) {
            0L
        }
    }

    companion object {
        fun isArm64Supported(supportedAbis: Array<String>): Boolean {
            return supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }
        }

        fun decodeCpuFeatureBitmask(bitmask: Int): CpuFeatures {
            return CpuFeatures(
                hasNeon = (bitmask and (1 shl 0)) != 0,
                hasFp16 = (bitmask and (1 shl 1)) != 0,
                hasDotProd = (bitmask and (1 shl 2)) != 0,
                hasI8mm = (bitmask and (1 shl 3)) != 0,
                hasSve = (bitmask and (1 shl 4)) != 0
            )
        }

        fun classifyArm64Profile(isArm64: Boolean, features: CpuFeatures): Arm64Profile {
            if (!isArm64) return Arm64Profile.UNSUPPORTED_ABI
            return when {
                features.hasI8mm || features.hasSve -> Arm64Profile.ARM64_ADVANCED
                features.hasDotProd || features.hasFp16 -> Arm64Profile.ARM64_OPTIMIZED
                else -> Arm64Profile.BASIC_ARM64
            }
        }

        fun isKernelSupportedForCpu(kernelType: String, features: CpuFeatures): Boolean {
            return when (kernelType.uppercase()) {
                "Q4_0_4_4" -> features.hasNeon && features.hasDotProd
                "Q4_0_4_8" -> features.hasNeon && features.hasI8mm
                "Q4_0_8_8" -> features.hasSve
                "FP16_VA" -> features.hasFp16
                "Q4_K_M", "Q4_0" -> features.hasNeon
                else -> features.hasNeon
            }
        }

        fun estimateInferenceRamMb(modelRamMb: Int, contextLength: Int = 2048): Int {
            val extraContextMb = ((contextLength - 2048).coerceAtLeast(0) / 1024) * 96
            return modelRamMb + extraContextMb
        }

        fun assessModelCompatibility(
            modelRamMb: Int,
            availableRamMb: Long,
            totalRamMb: Long,
            isArm64Device: Boolean = true,
            contextLength: Int = 2048
        ): ModelCompatibilityStatus {
            if (!isArm64Device) return ModelCompatibilityStatus.UNSUPPORTED_ABI
            val requiredRamMb = estimateInferenceRamMb(modelRamMb, contextLength)
            // Reserve 350 MB headroom for Android OS + UI
            val usableRamMb = (availableRamMb - 350L).coerceAtLeast(0L)
            return when {
                availableRamMb < requiredRamMb -> ModelCompatibilityStatus.INSUFFICIENT_RAM
                usableRamMb < requiredRamMb -> ModelCompatibilityStatus.TIGHT_RAM
                totalRamMb <= 4300 && requiredRamMb <= 750 -> ModelCompatibilityStatus.RECOMMENDED
                totalRamMb > 4300 && requiredRamMb <= (usableRamMb * 0.75).toLong() -> ModelCompatibilityStatus.RECOMMENDED
                else -> ModelCompatibilityStatus.COMPATIBLE
            }
        }
    }
}
