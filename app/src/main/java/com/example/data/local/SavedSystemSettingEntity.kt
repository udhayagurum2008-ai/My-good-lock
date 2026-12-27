package com.example.data.local

import androidx.room.Entity

/**
 * Stores the original value of an Android system setting before any module modifies it.
 * Used by "Restore all" to revert changes safely.
 */
@Entity(
    tableName = "saved_system_settings",
    primaryKeys = ["settingNamespace", "settingKey"],
)
data class SavedSystemSettingEntity(
    val settingNamespace: String, // "system", "secure", or "global"
    val settingKey: String,
    val originalValue: String?,
    val isNullOriginal: Boolean,
    val savedByModule: String,
    val savedAt: Long = System.currentTimeMillis(),
)
