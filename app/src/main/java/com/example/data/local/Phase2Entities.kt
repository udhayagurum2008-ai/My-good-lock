package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notification_history",
    indices = [
        Index(value = ["postedAt"]),
        Index(value = ["packageName"]),
    ],
)
data class NotificationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val notificationKey: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val removedAt: Long? = null,
    val wasDismissed: Boolean = false,
)

@Entity(tableName = "excluded_notification_apps")
data class ExcludedNotificationAppEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "edge_glow_apps")
data class EdgeGlowAppEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
)

@Entity(
    tableName = "phone_log_events",
    indices = [Index(value = ["timestamp"])],
)
data class PhoneLogEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: String, // SCREEN_ON, SCREEN_OFF, USER_PRESENT, CHARGER_CONNECTED, CHARGER_DISCONNECTED, RINGER_CHANGED, NOTIFICATION
    val summary: String,
    val packageName: String? = null,
    val appLabel: String? = null,
    val likelyCause: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)
