package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ModuleStateDao {
    @Query("SELECT * FROM module_states")
    fun observeAll(): Flow<List<ModuleStateEntity>>

    @Query("SELECT * FROM module_states WHERE moduleId = :moduleId LIMIT 1")
    suspend fun getById(moduleId: String): ModuleStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: ModuleStateEntity)

    @Query("UPDATE module_states SET enabled = 0, lastError = NULL, updatedAt = :timestamp")
    suspend fun disableAll(timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM module_states")
    suspend fun clearAll()
}

@Dao
interface SavedSystemSettingDao {
    @Query("SELECT * FROM saved_system_settings ORDER BY savedAt ASC")
    fun observeAll(): Flow<List<SavedSystemSettingEntity>>

    @Query("SELECT COUNT(*) FROM saved_system_settings")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM saved_system_settings ORDER BY savedAt ASC")
    suspend fun getAll(): List<SavedSystemSettingEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entry: SavedSystemSettingEntity): Long

    @Query("DELETE FROM saved_system_settings WHERE settingNamespace = :namespace AND settingKey = :key")
    suspend fun deleteEntry(namespace: String, key: String)

    @Query("DELETE FROM saved_system_settings")
    suspend fun clearAll()
}
