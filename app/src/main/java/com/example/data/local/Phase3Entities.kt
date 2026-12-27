package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sound_mode_profiles")
data class SoundModeProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val iconKey: String,
    val mediaPercent: Int,
    val ringPercent: Int,
    val notificationPercent: Int,
    val alarmPercent: Int,
    val ringerMode: Int, // AudioManager.RINGER_MODE_*
    val isBuiltIn: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(tableName = "sound_snapshot")
data class SoundSnapshotEntity(
    @PrimaryKey val id: Int = 1,
    val mediaVolume: Int,
    val ringVolume: Int,
    val notificationVolume: Int,
    val alarmVolume: Int,
    val ringerMode: Int,
    val appliedModeId: String,
    val capturedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "edge_touch_guard_apps")
data class EdgeTouchGuardAppEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
)
