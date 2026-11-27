package com.pocketai.app.ui.screens.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pocketai.app.data.datastore.PocketPreferences
import com.pocketai.app.data.repository.LocalGgufModel
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.device.DeviceMetrics
import com.pocketai.app.inference.InferenceEngine
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.inference.ModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState
    data class Importing(val progress: Float = 0f) : ImportState
    data class Success(val modelName: String) : ImportState
    data class Error(val message: String) : ImportState
}

class ModelsViewModel(
    private val modelRepository: ModelRepository,
    private val preferences: PocketPreferences,
    private val deviceCapabilityManager: DeviceCapabilityManager,
    private val inferenceEngine: InferenceEngine
) : ViewModel() {

    val models: StateFlow<List<LocalGgufModel>> = modelRepository.models
    val metrics: StateFlow<DeviceMetrics> = deviceCapabilityManager.metrics
    val inferenceStatus: StateFlow<InferenceStatus> = inferenceEngine.status

    private val _selectedModelId = MutableStateFlow(ModelRepository.AEGIS_CORE_ID)
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    fun selectModel(model: LocalGgufModel) {
        if (model.id != ModelRepository.AEGIS_CORE_ID) return
        _selectedModelId.value = ModelRepository.AEGIS_CORE_ID
        viewModelScope.launch(Dispatchers.IO) {
            preferences.setSelectedModel(ModelRepository.AEGIS_CORE_ID)
            if (model.isInstalled && model.localPath != null) {
                val prefs = preferences.userPreferencesFlow.first()
                inferenceEngine.loadModel(
                    ModelConfig(
                        modelPath = model.localPath,
                        contextLength = prefs.contextLength,
                        threadCount = prefs.inferenceThreads
                    )
                )
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch(Dispatchers.IO) {
            inferenceEngine.unloadModel()
        }
    }

    fun removeModel(model: LocalGgufModel) {
        viewModelScope.launch(Dispatchers.IO) {
            val status = inferenceStatus.value
            if (status is InferenceStatus.Ready &&
                status.modelName.equals(model.fileName, ignoreCase = true)
            ) {
                inferenceEngine.unloadModel()
            }
            modelRepository.deleteInstalledCore()
        }
    }

    fun reinstallCore() {
        viewModelScope.launch(Dispatchers.IO) {
            _importState.value = ImportState.Importing(0f)
            val result = modelRepository.ensureBundledCoreInstalled { progress ->
                _importState.value = ImportState.Importing(progress)
            }
            result.fold(
                onSuccess = { model ->
                    _importState.value = ImportState.Success(model.name)
                    selectModel(model)
                },
                onFailure = { error ->
                    _importState.value = ImportState.Error(
                        error.localizedMessage ?: "Failed to install built-in AEGIS Core"
                    )
                }
            )
        }
    }

    fun resetImportState() {
        _importState.value = ImportState.Idle
    }

    companion object {
        fun provideFactory(
            modelRepository: ModelRepository,
            preferences: PocketPreferences,
            deviceCapabilityManager: DeviceCapabilityManager,
            inferenceEngine: InferenceEngine
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ModelsViewModel(
                    modelRepository = modelRepository,
                    preferences = preferences,
                    deviceCapabilityManager = deviceCapabilityManager,
                    inferenceEngine = inferenceEngine
                ) as T
            }
        }
    }
}
