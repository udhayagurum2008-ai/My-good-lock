package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "module_states")
data class ModuleStateEntity(
    @PrimaryKey val moduleId: String,
    val enabled: Boolean = false,
    val lastError: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)
