package com.pocketai.app.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.pocketai.app.data.database.entities.MemoryFactEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {

    @Query("SELECT * FROM memory_facts ORDER BY lastAccessedAt DESC")
    fun getAllFactsFlow(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts WHERE content LIKE '%' || :query || '%' OR `key` LIKE '%' || :query || '%'")
    suspend fun searchFacts(query: String): List<MemoryFactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFact(fact: MemoryFactEntity): Long

    @Update
    suspend fun updateFact(fact: MemoryFactEntity)

    @Delete
    suspend fun deleteFact(fact: MemoryFactEntity)

    @Query("DELETE FROM memory_facts")
    suspend fun clearAllFacts()
}
