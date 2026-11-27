package com.pocketai.app.data.repository

import android.content.Context
import android.os.StatFs
import com.pocketai.app.inference.GgufParser
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocalGgufModel(
    val id: String,
    val name: String,
    val parameterSize: String,
    val quantization: String,
    val fileSizeMb: Int,
    val ramRequirementMb: Int,
    val description: String,
    val fileName: String,
    val isInstalled: Boolean = false,
    val localPath: String? = null,
    val isRecommendedFor4GB: Boolean = true,
    val originalModelName: String = name
)

class ModelRepository(private val context: Context) {

    companion object {
        const val AEGIS_CORE_ID = "qwen2.5_0.5b_q4_k_m"
        const val AEGIS_CORE_DISPLAY_NAME = "AEGIS Core"
        const val AEGIS_CORE_ORIGINAL_NAME = "Qwen2.5-0.5B-Instruct"
        const val AEGIS_CORE_FILE_NAME = "aegis-core.gguf"
        const val AEGIS_CORE_LEGACY_FILE_NAME = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
        const val AEGIS_CORE_ASSET_PATH = "models/aegis-core.gguf"
        const val REQUIRED_STORAGE_MB = 550L
        const val MIN_VALID_CORE_BYTES = 100_000_000L

        fun hasSufficientStorageForCore(availableStorageMb: Long): Boolean {
            return availableStorageMb >= REQUIRED_STORAGE_MB
        }

        fun isValidCoreFile(file: File, expectedBytes: Long = -1L): Boolean {
            if (!file.exists() || !file.isFile) return false
            val size = file.length()
            if (size < MIN_VALID_CORE_BYTES) return false
            if (expectedBytes > 0L && size != expectedBytes) return false
            return GgufParser.parseHeader(file).isSuccess
        }
    }

    private val modelsDirectory: File = File(context.filesDir, "models").apply {
        if (!exists()) mkdirs()
    }

    private val aegisCoreTemplate = LocalGgufModel(
        id = AEGIS_CORE_ID,
        name = AEGIS_CORE_DISPLAY_NAME,
        parameterSize = "0.5B",
        quantization = "Q4_K_M",
        fileSizeMb = 468,
        ramRequirementMb = 680,
        description = "Built-in on-device intelligence engine. Runs completely offline on this device.",
        fileName = AEGIS_CORE_FILE_NAME,
        isRecommendedFor4GB = true,
        originalModelName = AEGIS_CORE_DISPLAY_NAME
    )

    private val _modelsState = MutableStateFlow<List<LocalGgufModel>>(emptyList())
    val models: StateFlow<List<LocalGgufModel>> = _modelsState.asStateFlow()

    init {
        refreshInstalledModels()
    }

    fun getCoreModel(): LocalGgufModel {
        return _modelsState.value.firstOrNull() ?: aegisCoreTemplate
    }

    fun hasBundledCoreAsset(): Boolean {
        return try {
            context.assets.open(AEGIS_CORE_ASSET_PATH).use { true }
        } catch (_: Exception) {
            false
        }
    }

    fun findExistingCoreFile(): File? {
        val primary = File(modelsDirectory, AEGIS_CORE_FILE_NAME)
        if (primary.exists() && primary.isFile) return primary
        val legacy = File(modelsDirectory, AEGIS_CORE_LEGACY_FILE_NAME)
        if (legacy.exists() && legacy.isFile) return legacy
        return null
    }

    fun refreshInstalledModels() {
        val coreFile = findExistingCoreFile()
        val installed = if (coreFile != null && isValidCoreFile(coreFile)) {
            aegisCoreTemplate.copy(
                fileName = coreFile.name,
                isInstalled = true,
                localPath = coreFile.absolutePath,
                fileSizeMb = (coreFile.length() / (1024 * 1024)).toInt()
            )
        } else {
            aegisCoreTemplate.copy(isInstalled = false, localPath = null)
        }
        _modelsState.value = listOf(installed)
    }

    /**
     * Reuses an existing valid AEGIS Core installation (including legacy filename upgrades)
     * or extracts the bundled asset atomically into internal storage.
     */
    fun ensureBundledCoreInstalled(
        onProgress: (Float) -> Unit = {}
    ): Result<LocalGgufModel> {
        return try {
            val destFile = File(modelsDirectory, AEGIS_CORE_FILE_NAME)
            val legacyFile = File(modelsDirectory, AEGIS_CORE_LEGACY_FILE_NAME)
            val tempFile = File(modelsDirectory, "$AEGIS_CORE_FILE_NAME.tmp")
            if (tempFile.exists()) tempFile.delete()

            val expectedAssetBytes = readBundledAssetSize()

            // Reuse existing valid installation without duplicating
            if (isValidCoreFile(destFile, expectedAssetBytes)) {
                onProgress(1f)
                refreshInstalledModels()
                return Result.success(getCoreModel())
            }
            if (isValidCoreFile(legacyFile, expectedAssetBytes)) {
                if (!destFile.exists()) {
                    legacyFile.renameTo(destFile)
                }
                onProgress(1f)
                refreshInstalledModels()
                return Result.success(getCoreModel())
            }

            // Remove corrupted existing files before clean extraction
            if (destFile.exists()) destFile.delete()
            if (legacyFile.exists()) legacyFile.delete()

            val availMb = readAvailableStorageMb()
            if (!hasSufficientStorageForCore(availMb)) {
                return Result.failure(
                    IOException(
                        "Insufficient storage (${availMb} MB free). At least $REQUIRED_STORAGE_MB MB free is required for AEGIS Core."
                    )
                )
            }

            val inputStream = try {
                context.assets.open(AEGIS_CORE_ASSET_PATH)
            } catch (_: FileNotFoundException) {
                return Result.failure(
                    IOException("Bundled AEGIS Core asset is missing from this application package.")
                )
            }

            var copiedBytes = 0L
            inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        copiedBytes += read
                        if (expectedAssetBytes > 0L) {
                            onProgress((copiedBytes.toFloat() / expectedAssetBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }

            if (!isValidCoreFile(tempFile, expectedAssetBytes)) {
                tempFile.delete()
                return Result.failure(
                    IOException("Extracted AEGIS Core failed integrity or GGUF validation.")
                )
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(1f)
            refreshInstalledModels()
            Result.success(getCoreModel())
        } catch (e: Exception) {
            File(modelsDirectory, "$AEGIS_CORE_FILE_NAME.tmp").delete()
            Result.failure(e)
        }
    }

    fun deleteInstalledCore(): Boolean {
        var deleted = false
        listOf(
            File(modelsDirectory, AEGIS_CORE_FILE_NAME),
            File(modelsDirectory, AEGIS_CORE_LEGACY_FILE_NAME),
            File(modelsDirectory, "$AEGIS_CORE_FILE_NAME.tmp")
        ).forEach { file ->
            if (file.exists() && file.delete()) deleted = true
        }
        refreshInstalledModels()
        return deleted
    }

    private fun readBundledAssetSize(): Long {
        return try {
            context.assets.openFd(AEGIS_CORE_ASSET_PATH).use { it.length }
        } catch (_: Exception) {
            -1L
        }
    }

    private fun readAvailableStorageMb(): Long {
        return try {
            val stat = StatFs(modelsDirectory.absolutePath)
            (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }
}
