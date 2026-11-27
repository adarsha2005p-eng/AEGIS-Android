package com.pocketai.app.data.repository

import com.pocketai.app.data.database.entities.MemoryFactEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryScorerTest {

    private val scorer = MemoryScorer()

    @Test
    fun testRanksMostRelevantFactFirst() {
        val facts = listOf(
            MemoryFactEntity(id = 1, key = "beverage", content = "User prefers cold brew coffee with almond milk"),
            MemoryFactEntity(id = 2, key = "commute", content = "User rides a bicycle to the office on Tuesdays"),
            MemoryFactEntity(id = 3, key = "coffee_shop", content = "User likes the corner espresso coffee cafe")
        )

        val ranked = scorer.rankMemories("coffee", facts, limit = 2)

        assertEquals(2, ranked.size)
        // Both returned facts contain coffee
        assertTrue(ranked[0].content.contains("coffee"))
        assertTrue(ranked[1].content.contains("coffee"))
    }

    @Test
    fun testRecencyBoostsScore() {
        val now = System.currentTimeMillis()
        val oldTimestamp = now - (1000L * 60 * 60 * 24 * 30) // 30 days old

        val oldFact = MemoryFactEntity(
            id = 1,
            key = "note",
            content = "User prefers dark cyber navy theme",
            lastAccessedAt = oldTimestamp,
            accessCount = 1
        )

        val recentFact = MemoryFactEntity(
            id = 2,
            key = "note",
            content = "User prefers violet accent theme",
            lastAccessedAt = now,
            accessCount = 1
        )

        val ranked = scorer.rankMemories("theme", listOf(oldFact, recentFact), limit = 2)

        assertEquals(2, ranked.size)
        // The recent fact should score higher than the 30-day-old fact due to recency multiplier
        assertEquals(recentFact.id, ranked[0].id)
    }

    @Test
    fun testReturnsEmptyWhenNoTermsMatch() {
        val facts = listOf(
            MemoryFactEntity(id = 1, key = "hobby", content = "Enjoys reading science fiction novels")
        )

        val ranked = scorer.rankMemories("quantum physics", facts)
        assertTrue(ranked.isEmpty())
    }
}
