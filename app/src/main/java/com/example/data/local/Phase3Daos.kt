package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SoundModeProfileDao {
    @Query("SELECT * FROM sound_mode_profiles ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SoundModeProfileEntity>>

    @Query("SELECT * FROM sound_mode_profiles ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    suspend fun getAll(): List<SoundModeProfileEntity>

    @Query("SELECT * FROM sound_mode_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SoundModeProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: SoundModeProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(profiles: List<SoundModeProfileEntity>)

    @Query("DELETE FROM sound_mode_profiles WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustom(id: String)
}

@Dao
interface SoundSnapshotDao {
    @Query("SELECT * FROM sound_snapshot WHERE id = 1 LIMIT 1")
    fun observeSnapshot(): Flow<SoundSnapshotEntity?>

    @Query("SELECT * FROM sound_snapshot WHERE id = 1 LIMIT 1")
    suspend fun getSnapshot(): SoundSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(snapshot: SoundSnapshotEntity)

    @Query("DELETE FROM sound_snapshot WHERE id = 1")
    suspend fun clear()
}

@Dao
interface EdgeTouchGuardAppDao {
    @Query("SELECT * FROM edge_touch_guard_apps ORDER BY appLabel COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<EdgeTouchGuardAppEntity>>

    @Query("SELECT * FROM edge_touch_guard_apps")
    suspend fun getAll(): List<EdgeTouchGuardAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(app: EdgeTouchGuardAppEntity)

    @Query("DELETE FROM edge_touch_guard_apps WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM edge_touch_guard_apps")
    suspend fun clearAll()
}
