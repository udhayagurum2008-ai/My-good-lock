package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface GestureBindingDao {
    @Query("SELECT * FROM gesture_bindings")
    fun observeAll(): Flow<List<GestureBindingEntity>>

    @Query("SELECT * FROM gesture_bindings")
    suspend fun getAll(): List<GestureBindingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(binding: GestureBindingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(bindings: List<GestureBindingEntity>)

    @Query("DELETE FROM gesture_bindings")
    suspend fun clearAll()
}

@Dao
interface HiddenGestureAppDao {
    @Query("SELECT * FROM hidden_gesture_apps ORDER BY appLabel COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<HiddenGestureAppEntity>>

    @Query("SELECT * FROM hidden_gesture_apps")
    suspend fun getAll(): List<HiddenGestureAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(app: HiddenGestureAppEntity)

    @Query("DELETE FROM hidden_gesture_apps WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM hidden_gesture_apps")
    suspend fun clearAll()
}

@Dao
interface SidePanelItemDao {
    @Query("SELECT * FROM side_panel_items ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<SidePanelItemEntity>>

    @Query("SELECT * FROM side_panel_items ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<SidePanelItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: SidePanelItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateAll(items: List<SidePanelItemEntity>)

    @Query("DELETE FROM side_panel_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM side_panel_items")
    suspend fun clearAll()

    @Transaction
    suspend fun reorder(orderedItems: List<SidePanelItemEntity>) {
        val updated = orderedItems.mapIndexed { index, item ->
            item.copy(sortOrder = index)
        }
        updateAll(updated)
    }
}
