package com.pocketai.app.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.pocketai.app.data.database.dao.ChatDao
import com.pocketai.app.data.database.dao.MemoryDao
import com.pocketai.app.data.database.entities.ChatMessageEntity
import com.pocketai.app.data.database.entities.MemoryFactEntity
import com.pocketai.app.data.database.entities.MessageRole

class Converters {
    @TypeConverter
    fun fromRole(role: MessageRole): String = role.name

    @TypeConverter
    fun toRole(value: String): MessageRole = try {
        MessageRole.valueOf(value)
    } catch (e: Exception) {
        MessageRole.USER
    }
}

@Database(
    entities = [
        ChatMessageEntity::class,
        MemoryFactEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class PocketDatabase : RoomDatabase() {

    abstract fun chatDao(): ChatDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        @Volatile
        private var INSTANCE: PocketDatabase? = null

        fun getInstance(context: Context): PocketDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PocketDatabase::class.java,
                    "pocketai_offline.db"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
