package com.pocketai.app.ui.screens.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pocketai.app.data.datastore.PocketPreferences
import com.pocketai.app.data.repository.LocalGgufModel
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.device.DeviceMetrics
import com.pocketai.app.device.ModelCompatibilityStatus
import com.pocketai.app.inference.InferenceEngine
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.inference.ModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class SetupStep {
    WELCOME,
    PREPARING,
    READY
}

enum class PreparationStage(val label: String) {
    PREPARING_ASSETS("Preparing application assets"),
    INSTALLING_CORE("Installing AEGIS Core"),
    VERIFYING_COMPATIBILITY("Verifying system compatibility"),
    INITIALIZING_INTELLIGENCE("Initializing local intelligence"),
    FIRST_RESPONSE_TEST("Running first response test")
}

enum class CompatibilityVerdict(val title: String, val canContinue: Boolean) {
    COMPATIBLE("Device compatible", true),
    COMPATIBLE_WITH_LIMITATIONS("Device compatible with limitations", true),
    INSUFFICIENT_RESOURCES("Insufficient resources", false),
    UNSUPPORTED_ARCHITECTURE("Unsupported processor architecture", false)
}

data class OnboardingUiState(
    val step: SetupStep = SetupStep.WELCOME,
    val currentStage: PreparationStage = PreparationStage.PREPARING_ASSETS,
    val completedStages: Set<PreparationStage> = emptySet(),
    val extractionProgress: Float = 0f,
    val isPreparing: Boolean = false,
    val metrics: DeviceMetrics? = null,
    val compatibilityVerdict: CompatibilityVerdict = CompatibilityVerdict.COMPATIBLE,
    val compatibilityDetail: String = "",
    val coreModel: LocalGgufModel? = null,
    val verificationSampleResponse: String? = null,
    val errorMessage: String? = null
)

class OnboardingViewModel(
    private val modelRepository: ModelRepository,
    private val preferences: PocketPreferences,
    private val deviceCapabilityManager: DeviceCapabilityManager,
    private val inferenceEngine: InferenceEngine,
    initialStep: SetupStep = SetupStep.WELCOME
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OnboardingUiState(
            step = initialStep,
            coreModel = modelRepository.getCoreModel()
        )
    )
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        if (initialStep == SetupStep.PREPARING) {
            startAutomaticSetup()
        }
    }

    fun startAutomaticSetup() {
        if (_uiState.value.isPreparing) return
        viewModelScope.launch(Dispatchers.IO) {
            preferences.setOnboardingCompleted(false)
            val completed = mutableSetOf<PreparationStage>()

            // 1. Preparing application assets
            _uiState.value = _uiState.value.copy(
                step = SetupStep.PREPARING,
                currentStage = PreparationStage.PREPARING_ASSETS,
                completedStages = emptySet(),
                extractionProgress = 0f,
                isPreparing = true,
                errorMessage = null
            )
            modelRepository.refreshInstalledModels()
            val existingCore = modelRepository.getCoreModel()
            if (!existingCore.isInstalled && !modelRepository.hasBundledCoreAsset()) {
                _uiState.value = _uiState.value.copy(
                    isPreparing = false,
                    errorMessage = "Built-in AEGIS Core asset is missing from this application package."
                )
                return@launch
            }
            completed += PreparationStage.PREPARING_ASSETS

            // 2. Installing AEGIS Core (reuses valid existing installation or extracts atomically)
            _uiState.value = _uiState.value.copy(
                currentStage = PreparationStage.INSTALLING_CORE,
                completedStages = completed.toSet()
            )
            val installResult = modelRepository.ensureBundledCoreInstalled { progress ->
                _uiState.value = _uiState.value.copy(extractionProgress = progress)
            }
            val installedCore = installResult.getOrElse { err ->
                _uiState.value = _uiState.value.copy(
                    isPreparing = false,
                    errorMessage = err.localizedMessage ?: "Failed to install AEGIS Core on this device."
                )
                return@launch
            }
            val modelPath = installedCore.localPath
            if (!installedCore.isInstalled || modelPath.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    isPreparing = false,
                    errorMessage = "AEGIS Core installation could not be verified."
                )
                return@launch
            }
            completed += PreparationStage.INSTALLING_CORE

            // 3. Verifying system compatibility
            _uiState.value = _uiState.value.copy(
                currentStage = PreparationStage.VERIFYING_COMPATIBILITY,
                completedStages = completed.toSet(),
                coreModel = installedCore,
                extractionProgress = 1f
            )
            val metrics = deviceCapabilityManager.refreshMetrics()
            val (verdict, detail) = evaluateCompatibility(metrics, installedCore)
            if (!verdict.canContinue) {
                _uiState.value = _uiState.value.copy(
                    isPreparing = false,
                    metrics = metrics,
                    compatibilityVerdict = verdict,
                    compatibilityDetail = detail,
                    errorMessage = detail
                )
                return@launch
            }
            completed += PreparationStage.VERIFYING_COMPATIBILITY

            // 4. Initializing local intelligence
            _uiState.value = _uiState.value.copy(
                currentStage = PreparationStage.INITIALIZING_INTELLIGENCE,
                completedStages = completed.toSet(),
                metrics = metrics,
                compatibilityVerdict = verdict,
                compatibilityDetail = detail
            )
            val prefs = preferences.userPreferencesFlow.first()
            val currentStatus = inferenceEngine.status.value
            val alreadyLoaded = currentStatus is InferenceStatus.Ready &&
                currentStatus.modelName.equals(installedCore.fileName, ignoreCase = true)

            if (!alreadyLoaded) {
                if (currentStatus is InferenceStatus.Ready || currentStatus is InferenceStatus.Inferring) {
                    inferenceEngine.unloadModel()
                }
                val loadRes = inferenceEngine.loadModel(
                    ModelConfig(
                        modelPath = modelPath,
                        contextLength = prefs.contextLength,
                        threadCount = prefs.inferenceThreads
                    )
                )
                if (loadRes.isFailure) {
                    _uiState.value = _uiState.value.copy(
                        isPreparing = false,
                        errorMessage = loadRes.exceptionOrNull()?.localizedMessage
                            ?: "Failed to initialize AEGIS Core."
                    )
                    return@launch
                }
            }
            completed += PreparationStage.INITIALIZING_INTELLIGENCE

            // 5. Running first response test
            _uiState.value = _uiState.value.copy(
                currentStage = PreparationStage.FIRST_RESPONSE_TEST,
                completedStages = completed.toSet()
            )
            val prompt = "<|im_start|>user\nHello AEGIS. Introduce yourself in one sentence.<|im_end|>\n<|im_start|>assistant\n"
            val inferRes = inferenceEngine.executeInference(prompt)
            inferRes.fold(
                onSuccess = { output ->
                    if (output.isBlank()) {
                        _uiState.value = _uiState.value.copy(
                            isPreparing = false,
                            errorMessage = "AEGIS Core initialized, but produced an empty verification response. Please retry."
                        )
                    } else {
                        completed += PreparationStage.FIRST_RESPONSE_TEST
                        preferences.setModelImported(true)
                        _uiState.value = _uiState.value.copy(
                            step = SetupStep.READY,
                            completedStages = completed.toSet(),
                            isPreparing = false,
                            coreModel = installedCore,
                            verificationSampleResponse = output.trim(),
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(
                        isPreparing = false,
                        errorMessage = err.localizedMessage ?: "First local inference verification failed. Please retry."
                    )
                }
            )
        }
    }

    fun completeOnboarding(onComplete: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            preferences.setModelImported(true)
            preferences.setOnboardingCompleted(true)
            onComplete()
        }
    }

    companion object {
        fun evaluateCompatibility(
            metrics: DeviceMetrics,
            coreModel: LocalGgufModel
        ): Pair<CompatibilityVerdict, String> {
            val ramStatus = DeviceCapabilityManager.assessModelCompatibility(
                modelRamMb = coreModel.ramRequirementMb,
                availableRamMb = metrics.availableRamMb,
                totalRamMb = metrics.totalRamMb,
                isArm64Device = metrics.isArm64Device
            )
            val storageOk = coreModel.isInstalled ||
                ModelRepository.hasSufficientStorageForCore(metrics.availableStorageMb)

            return when {
                ramStatus == ModelCompatibilityStatus.UNSUPPORTED_ABI ->
                    CompatibilityVerdict.UNSUPPORTED_ARCHITECTURE to
                        "AEGIS Core requires a 64-bit ARM64 processor (detected: ${metrics.supportedAbis.joinToString()})."
                ramStatus == ModelCompatibilityStatus.INSUFFICIENT_RAM || !storageOk ->
                    CompatibilityVerdict.INSUFFICIENT_RESOURCES to
                        "Available memory (${metrics.availableRamMb} MB RAM) or storage (${metrics.availableStorageMb} MB free) is below the minimum needed for AEGIS Core."
                ramStatus == ModelCompatibilityStatus.TIGHT_RAM ->
                    CompatibilityVerdict.COMPATIBLE_WITH_LIMITATIONS to
                        "Your device can run AEGIS Core, though closing background apps is recommended (${metrics.availableRamMb} MB RAM free)."
                else ->
                    CompatibilityVerdict.COMPATIBLE to
                        "Your device meets all requirements for local AI inference (${metrics.arm64Profile.label}, ${metrics.availableRamMb} MB RAM free)."
            }
        }

        fun shouldShowOnboarding(
            onboardingCompletedFlag: Boolean?,
            isCoreModelInstalled: Boolean
        ): Pair<Boolean, SetupStep> {
            return when {
                // Existing user upgrade: valid core already present -> skip onboarding
                onboardingCompletedFlag == null && isCoreModelInstalled -> false to SetupStep.READY
                // Completed setup & valid core present -> go directly to Chat
                onboardingCompletedFlag == true && isCoreModelInstalled -> false to SetupStep.READY
                // Missing or corrupted core -> automatically repair/reinstall from bundled assets
                onboardingCompletedFlag == true && !isCoreModelInstalled -> true to SetupStep.PREPARING
                // Interrupted setup -> resume automatic preparation
                onboardingCompletedFlag == false -> true to SetupStep.PREPARING
                // Fresh install
                else -> true to SetupStep.WELCOME
            }
        }

        fun provideFactory(
            modelRepository: ModelRepository,
            preferences: PocketPreferences,
            deviceCapabilityManager: DeviceCapabilityManager,
            inferenceEngine: InferenceEngine,
            initialStep: SetupStep = SetupStep.WELCOME
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return OnboardingViewModel(
                    modelRepository = modelRepository,
                    preferences = preferences,
                    deviceCapabilityManager = deviceCapabilityManager,
                    inferenceEngine = inferenceEngine,
                    initialStep = initialStep
                ) as T
            }
        }
    }
}
