package com.pocketai.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.pocketai.app.data.database.PocketDatabase
import com.pocketai.app.data.datastore.PocketPreferences
import com.pocketai.app.data.repository.ChatRepository
import com.pocketai.app.data.repository.MemoryRepository
import com.pocketai.app.data.repository.ModelRepository
import com.pocketai.app.device.DeviceCapabilityManager
import com.pocketai.app.inference.LlamaCppEngine
import com.pocketai.app.orchestrator.AgentOrchestrator
import com.pocketai.app.orchestrator.PromptTemplateManager
import com.pocketai.app.tools.ToolRegistry

class PocketAIApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var database: PocketDatabase
        private set
    lateinit var preferences: PocketPreferences
        private set
    lateinit var deviceCapabilityManager: DeviceCapabilityManager
        private set
    lateinit var chatRepository: ChatRepository
        private set
    lateinit var memoryRepository: MemoryRepository
        private set
    lateinit var modelRepository: ModelRepository
        private set
    lateinit var toolRegistry: ToolRegistry
        private set
    lateinit var inferenceEngine: LlamaCppEngine
        private set
    lateinit var promptTemplateManager: PromptTemplateManager
        private set
    lateinit var agentOrchestrator: AgentOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()

        database = PocketDatabase.getInstance(this)
        preferences = PocketPreferences(this)
        deviceCapabilityManager = DeviceCapabilityManager(this)

        chatRepository = ChatRepository(database.chatDao())
        memoryRepository = MemoryRepository(database.memoryDao())
        modelRepository = ModelRepository(this)
        toolRegistry = ToolRegistry(this)

        inferenceEngine = LlamaCppEngine(deviceCapabilityManager, this)
        promptTemplateManager = PromptTemplateManager()

        agentOrchestrator = AgentOrchestrator(
            chatRepository = chatRepository,
            memoryRepository = memoryRepository,
            toolRegistry = toolRegistry,
            inferenceEngine = inferenceEngine,
            promptTemplateManager = promptTemplateManager,
            preferences = preferences,
            modelRepository = modelRepository
        )
    }
}
