package com.pocketai.app.data.repository

import com.pocketai.app.data.database.dao.MemoryDao
import com.pocketai.app.data.database.entities.MemoryFactEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class MemoryRepository(
    private val memoryDao: MemoryDao,
    private val memoryScorer: MemoryScorer = MemoryScorer()
) {

    val allFacts: Flow<List<MemoryFactEntity>> = memoryDao.getAllFactsFlow()

    suspend fun saveFact(
        key: String,
        content: String,
        category: String = "general",
        confidence: Float = 1.0f
    ): Long {
        val fact = MemoryFactEntity(
            key = key,
            content = content,
            category = category,
            confidence = confidence,
            lastAccessedAt = System.currentTimeMillis()
        )
        return memoryDao.insertFact(fact)
    }

    suspend fun searchMemories(query: String, limit: Int = 6): List<MemoryFactEntity> {
        val all = memoryDao.getAllFactsFlow().first()
        if (all.isEmpty()) return emptyList()

        val ranked = memoryScorer.rankMemories(query, all, limit)

        // Increment access telemetry for retrieved memories
        ranked.forEach { fact ->
            val updated = fact.copy(
                lastAccessedAt = System.currentTimeMillis(),
                accessCount = fact.accessCount + 1
            )
            memoryDao.updateFact(updated)
        }

        return ranked
    }

    suspend fun processConversationTurn(userMessage: String): List<MemoryFactEntity> {
        val candidates = EpisodicFactExtractor.extract(userMessage)
        val saved = mutableListOf<MemoryFactEntity>()

        for (candidate in candidates) {
            val id = saveFact(
                key = candidate.key,
                content = candidate.content,
                category = candidate.category,
                confidence = candidate.confidence
            )
            saved.add(
                MemoryFactEntity(
                    id = id,
                    key = candidate.key,
                    content = candidate.content,
                    category = candidate.category,
                    confidence = candidate.confidence
                )
            )
        }
        return saved
    }

    suspend fun deleteMemory(fact: MemoryFactEntity) {
        memoryDao.deleteFact(fact)
    }

    suspend fun clearAll() {
        memoryDao.clearAllFacts()
    }
}
