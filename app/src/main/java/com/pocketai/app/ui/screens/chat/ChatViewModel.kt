package com.pocketai.app.ui.screens.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MessageRole
import com.pocketai.app.data.datastore.PocketPreferences
import com.pocketai.app.data.repository.ChatRepository
import com.pocketai.app.data.repository.LocalGgufModel
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.device.ModelCompatibilityStatus
import com.pocketai.app.inference.InferenceEngine
import com.pocketai.app.inference.InferenceStatus
import com.pocketai.app.inference.ModelConfig
import com.pocketai.app.inference.ResponseLengthProfile
import com.pocketai.app.orchestrator.AgentOrchestrator
import com.pocketai.app.orchestrator.AgentState
import com.pocketai.app.tools.PocketTool
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val agentOrchestrator: AgentOrchestrator,
    private val inferenceEngine: InferenceEngine? = null,
    private val modelRepository: ModelRepository? = null,
    private val preferences: PocketPreferences? = null,
    private val deviceCapabilityManager: DeviceCapabilityManager? = null
) : ViewModel() {

    val messages: StateFlow<List<ChatMessageEntity>> = chatRepository.messages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val agentState: StateFlow<AgentState> = agentOrchestrator.agentState
    val inferenceStatus: StateFlow<InferenceStatus>? = inferenceEngine?.status

    val models: StateFlow<List<LocalGgufModel>> = modelRepository?.models
        ?: MutableStateFlow(emptyList())

    val responseLengthProfile: StateFlow<ResponseLengthProfile> = preferences?.userPreferencesFlow
        ?.map { it.responseLengthProfile }
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ResponseLengthProfile.BALANCED)
        ?: MutableStateFlow(ResponseLengthProfile.BALANCED)

    init {
        if (preferences != null) {
            viewModelScope.launch(Dispatchers.IO) {
                restoreAegisCoreIfAvailable()
            }
        }
    }

    private suspend fun restoreAegisCoreIfAvailable() {
        val engine = inferenceEngine ?: return
        val repo = modelRepository ?: return
        val prefs = preferences?.userPreferencesFlow?.first() ?: return

        if (prefs.selectedModelId != ModelRepository.AEGIS_CORE_ID) {
            preferences.setSelectedModel(ModelRepository.AEGIS_CORE_ID)
        }

        val currentStatus = engine.status.value
        if (currentStatus is InferenceStatus.Unloaded || currentStatus is InferenceStatus.NoModelLoaded) {
            repo.refreshInstalledModels()
            val coreModel = repo.getCoreModel()
            if (coreModel.isInstalled && coreModel.localPath != null && File(coreModel.localPath).exists()) {
                val metrics = deviceCapabilityManager?.refreshMetrics()
                if (metrics != null) {
                    val compat = DeviceCapabilityManager.assessModelCompatibility(
                        modelRamMb = coreModel.ramRequirementMb,
                        availableRamMb = metrics.availableRamMb,
                        totalRamMb = metrics.totalRamMb,
                        isArm64Device = metrics.isArm64Device,
                        contextLength = prefs.contextLength
                    )
                    if (compat == ModelCompatibilityStatus.INSUFFICIENT_RAM ||
                        compat == ModelCompatibilityStatus.UNSUPPORTED_ABI
                    ) {
                        return
                    }
                }
                engine.loadModel(
                    ModelConfig(
                        modelPath = coreModel.localPath,
                        contextLength = prefs.contextLength,
                        threadCount = prefs.inferenceThreads
                    )
                )
            }
        }
    }

    fun setResponseLengthProfile(profile: ResponseLengthProfile) {
        viewModelScope.launch(Dispatchers.IO) {
            preferences?.setResponseLengthProfile(profile)
        }
    }

    fun sendMessage(text: String) {
        viewModelScope.launch {
            agentOrchestrator.handleUserMessage(text)
        }
    }

    fun stopGeneration() {
        inferenceEngine?.stopInference()
    }

    fun regenerateLastResponse() {
        val lastUserMsg = messages.value.lastOrNull { it.role == MessageRole.USER }?.content ?: return
        sendMessage(lastUserMsg)
    }

    fun confirmSensitiveTool(tool: PocketTool, params: Map<String, String>) {
        viewModelScope.launch {
            agentOrchestrator.confirmAndExecuteSensitiveTool(tool, params)
        }
    }

    fun dismissToolConfirmation() {
        agentOrchestrator.dismissToolConfirmation()
    }

    fun clearChat() {
        viewModelScope.launch {
            chatRepository.clearHistory()
        }
    }

    companion object {
        fun provideFactory(
            chatRepository: ChatRepository,
            agentOrchestrator: AgentOrchestrator,
            inferenceEngine: InferenceEngine? = null,
            modelRepository: ModelRepository? = null,
            preferences: PocketPreferences? = null,
            deviceCapabilityManager: DeviceCapabilityManager? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(
                    chatRepository = chatRepository,
                    agentOrchestrator = agentOrchestrator,
                    inferenceEngine = inferenceEngine,
                    modelRepository = modelRepository,
                    preferences = preferences,
                    deviceCapabilityManager = deviceCapabilityManager
                ) as T
            }
        }
    }
}
