package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Local crash-isolation audit log recorded by ModuleFaultBoundary whenever a single
 * module throws an unexpected exception. Never leaves the device.
 */
@Entity(
    tableName = "module_fault_logs",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["moduleId"]),
    ],
)
data class ModuleFaultLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val moduleId: String,
    val errorType: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
)

@Dao
interface ModuleFaultLogDao {
    @Query("SELECT * FROM module_fault_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<ModuleFaultLogEntity>>

    @Query("SELECT * FROM module_fault_logs WHERE moduleId = :moduleId ORDER BY timestamp DESC LIMIT 20")
    suspend fun getForModule(moduleId: String): List<ModuleFaultLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ModuleFaultLogEntity): Long

    @Query("DELETE FROM module_fault_logs WHERE timestamp < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM module_fault_logs")
    suspend fun clearAll()
}
