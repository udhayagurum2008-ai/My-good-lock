package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(
    tableName = "gesture_bindings",
    primaryKeys = ["side", "swipeType"],
)
data class GestureBindingEntity(
    val side: String,        // "LEFT" or "RIGHT"
    val swipeType: String,   // e.g. "STRAIGHT_SHORT", "UP_LONG", etc.
    val actionType: String,  // QuickActionType name
    val targetPackage: String? = null,
    val targetLabel: String? = null,
)

@Entity(tableName = "hidden_gesture_apps")
data class HiddenGestureAppEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
)

@Entity(tableName = "side_panel_items")
data class SidePanelItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,        // "APP" or "TOOL"
    val actionType: String?, // QuickActionType name when kind == "TOOL"
    val packageName: String?, // App package name when kind == "APP"
    val label: String,
    val sortOrder: Int,
)
