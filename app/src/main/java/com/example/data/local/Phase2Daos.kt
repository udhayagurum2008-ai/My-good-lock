package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationHistoryDao {
    @Query("SELECT * FROM notification_history ORDER BY postedAt DESC LIMIT 500")
    fun observeRecent(): Flow<List<NotificationHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: NotificationHistoryEntity): Long

    @Query(
        "UPDATE notification_history SET wasDismissed = 1, removedAt = :removedAt " +
            "WHERE notificationKey = :key AND wasDismissed = 0",
    )
    suspend fun markDismissed(key: String, removedAt: Long)

    @Query("DELETE FROM notification_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notification_history WHERE postedAt < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM notification_history")
    suspend fun clearAll()
}

@Dao
interface ExcludedNotificationAppDao {
    @Query("SELECT * FROM excluded_notification_apps ORDER BY appLabel COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<ExcludedNotificationAppEntity>>

    @Query("SELECT * FROM excluded_notification_apps")
    suspend fun getAll(): List<ExcludedNotificationAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(app: ExcludedNotificationAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(apps: List<ExcludedNotificationAppEntity>)

    @Query("DELETE FROM excluded_notification_apps WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM excluded_notification_apps")
    suspend fun clearAll()
}

@Dao
interface EdgeGlowAppDao {
    @Query("SELECT * FROM edge_glow_apps ORDER BY appLabel COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<EdgeGlowAppEntity>>

    @Query("SELECT * FROM edge_glow_apps")
    suspend fun getAll(): List<EdgeGlowAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(app: EdgeGlowAppEntity)

    @Query("DELETE FROM edge_glow_apps WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM edge_glow_apps")
    suspend fun clearAll()
}

@Dao
interface PhoneLogDao {
    @Query("SELECT * FROM phone_log_events ORDER BY timestamp DESC LIMIT 400")
    fun observeRecent(): Flow<List<PhoneLogEventEntity>>

    @Query("SELECT * FROM phone_log_events WHERE timestamp >= :sinceMs ORDER BY timestamp DESC LIMIT 20")
    suspend fun getRecentSince(sinceMs: Long): List<PhoneLogEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: PhoneLogEventEntity): Long

    @Query("DELETE FROM phone_log_events WHERE timestamp < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM phone_log_events")
    suspend fun clearAll()
}
