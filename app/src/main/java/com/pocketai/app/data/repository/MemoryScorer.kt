package com.pocketai.app.data.repository

import com.pocketai.app.data.database.entities.MemoryFactEntity
import kotlin.math.ln

/**
 * Platform-independent on-device ranking system for episodic and semantic memories.
 *
 * Implements a lightweight variant of the BM25 algorithm combined with recency
 * decay and access frequency weighting. Runs entirely on CPU with zero dependencies.
 */
class MemoryScorer {

    companion object {
        private const val K1 = 1.2f
        private const val B = 0.75f
        private const val RECENCY_HALF_LIFE_DAYS = 7.0f
        private val STOP_WORDS = setOf(
            "a", "an", "the", "in", "on", "at", "to", "for", "of", "and", "or",
            "is", "are", "was", "were", "it", "my", "i", "you", "me", "that", "this"
        )
    }

    data class ScoredFact(
        val fact: MemoryFactEntity,
        val score: Float
    )

    fun rankMemories(query: String, facts: List<MemoryFactEntity>, limit: Int = 5): List<MemoryFactEntity> {
        if (facts.isEmpty() || query.isBlank()) return facts.take(limit)

        val queryTerms = tokenize(query).toSet() // De-duplicate query terms
        if (queryTerms.isEmpty()) return facts.take(limit)

        // Average document length in tokens
        val docLengths = facts.map { tokenize("${it.key} ${it.content}").size }
        val avgDocLength = docLengths.average().toFloat().coerceAtLeast(1.0f)

        // Document frequencies
        val df = mutableMapOf<String, Int>()
        facts.forEach { fact ->
            val uniqueTerms = tokenize("${fact.key} ${fact.content}").toSet()
            uniqueTerms.forEach { term -> df[term] = (df[term] ?: 0) + 1 }
        }

        val totalDocs = facts.size.toFloat()
        val now = System.currentTimeMillis()

        val scored = facts.mapIndexed { index, fact ->
            val docTerms = tokenize("${fact.key} ${fact.content}")
            val docLength = docLengths[index]

            var bm25Score = 0.0f
            val termFreqs = mutableMapOf<String, Int>()
            docTerms.forEach { term -> termFreqs[term] = (termFreqs[term] ?: 0) + 1 }

            queryTerms.forEach { term ->
                val tf = termFreqs[term]?.toFloat() ?: 0.0f
                if (tf > 0) {
                    val n = df[term]?.toFloat() ?: 0.0f
                    // BM25 IDF calculation
                    val idf = ln((totalDocs - n + 0.5f) / (n + 0.5f) + 1.0f).toFloat().coerceAtLeast(0.1f)
                    // BM25 TF component
                    val num = tf * (K1 + 1.0f)
                    val denom = tf + K1 * (1.0f - B + B * (docLength / avgDocLength))
                    bm25Score += idf * (num / denom)
                }
            }

            // Recency boost: exponential decay
            val ageDays = ((now - fact.lastAccessedAt) / (1000.0f * 60 * 60 * 24)).coerceAtLeast(0.0f)
            val recencyMultiplier = (1.0f / (1.0f + (ageDays / RECENCY_HALF_LIFE_DAYS)))

            // Frequency boost
            val frequencyMultiplier = 1.0f + (ln(fact.accessCount.toFloat()).coerceAtLeast(0.0f) * 0.1f)

            val finalScore = bm25Score * recencyMultiplier * frequencyMultiplier * fact.confidence
            ScoredFact(fact, finalScore)
        }

        return scored
            .filter { it.score > 0.0f } // Include any fact that matched at least one query term
            .sortedByDescending { it.score }
            .take(limit)
            .map { it.fact }
    }

    private fun tokenize(text: String): List<String> {
        return text.lowercase()
            .split(Regex("[^a-zA-Z0-9]+"))
            .filter { it.length > 1 && !STOP_WORDS.contains(it) }
    }
}
