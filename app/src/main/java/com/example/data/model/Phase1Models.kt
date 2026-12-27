package com.example.data.model

import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.ui.graphics.vector.ImageVector

enum class GestureSide(val label: String) {
    LEFT("Left edge"),
    RIGHT("Right edge"),
}

enum class SwipeType(val label: String, val directionLabel: String, val isLong: Boolean) {
    STRAIGHT_SHORT("Straight (short)", "Inward", false),
    STRAIGHT_LONG("Straight (long)", "Inward", true),
    UP_SHORT("Up (short)", "Diagonal up", false),
    UP_LONG("Up (long)", "Diagonal up", true),
    DOWN_SHORT("Down (short)", "Diagonal down", false),
    DOWN_LONG("Down (long)", "Diagonal down", true),
}

enum class QuickActionType(
    val label: String,
    val icon: ImageVector,
    val availableForSidePanel: Boolean = true,
) {
    NONE("No action", Icons.Rounded.Block, availableForSidePanel = false),
    BACK("Back", Icons.AutoMirrored.Rounded.ArrowBack),
    HOME("Home", Icons.Rounded.Home),
    RECENTS("Recents", Icons.Rounded.ViewAgenda),
    NOTIFICATIONS("Notifications", Icons.Rounded.Notifications),
    QUICK_PANEL("Quick panel", Icons.Rounded.Tune),
    SCREENSHOT("Screenshot", Icons.Rounded.Screenshot),
    LOCK_SCREEN("Lock screen", Icons.Rounded.Lock),
    TORCH("Torch", Icons.Rounded.FlashlightOn),
    VOLUME_UP("Volume up", Icons.AutoMirrored.Rounded.VolumeUp),
    VOLUME_DOWN("Volume down", Icons.AutoMirrored.Rounded.VolumeDown),
    VOLUME_PANEL("Volume panel", Icons.Rounded.Settings),
    SIDE_PANEL("Side panel", Icons.Rounded.ViewSidebar, availableForSidePanel = false),
    CALCULATOR("Calculator", Icons.Rounded.Calculate, availableForSidePanel = true),
    OPEN_APP("Open an app", Icons.Rounded.Apps, availableForSidePanel = false),
    OPEN_MY_GOOD_LOCK("Open My Good Lock", Icons.Rounded.Apps, availableForSidePanel = true),
    PAUSE_ALL("Pause all", Icons.Rounded.PauseCircle, availableForSidePanel = true);

    companion object {
        fun fromName(name: String?): QuickActionType {
            return entries.firstOrNull { it.name == name } ?: NONE
        }

        val sidePanelTools: List<QuickActionType>
            get() = entries.filter { it.availableForSidePanel }
    }
}

object EdgeHandlePalette {
    val swatches: List<Pair<String, Long>> = listOf(
        "Teal" to 0xFF4FD1C5L,
        "Indigo" to 0xFF818CF8L,
        "White" to 0xFFFFFFFFL,
        "Silver" to 0xFF94A3B8L,
        "Dark" to 0xFF1E222EL,
        "Emerald" to 0xFF34D399L,
        "Amber" to 0xFFFBBF24L,
        "Coral" to 0xFFF87171L,
    )
}

data class GestureConfig(
    val leftEnabled: Boolean = true,
    val rightEnabled: Boolean = true,
    val verticalPositionPercent: Float = 0.55f, // 0.15 .. 0.85
    val heightDp: Float = 180f,                 // 60 .. 340
    val widthDp: Float = 18f,                   // 8 .. 36
    val transparencyPercent: Float = 0.65f,     // 0.0 (solid) .. 1.0 (completely invisible)
    val handleColorHex: Long = 0xFF4FD1C5L,
    val hideInGames: Boolean = true,
    val showFeedbackPill: Boolean = true,
)

data class SidePanelConfig(
    val side: GestureSide = GestureSide.RIGHT,
    val verticalPositionPercent: Float = 0.45f, // 0.15 .. 0.85
    val tabHeightDp: Float = 96f,               // 60 .. 200
    val tabWidthDp: Float = 5f,                 // 4 .. 12 (rendered inside a 24dp hit-zone)
    val transparencyPercent: Float = 0.20f,     // 0.0 (solid) .. 0.65 (alpha clamped >= 0.35f so never invisible)
    val tabColorHex: Long = 0xFF4FD1C5L,
    val showTab: Boolean = true,
) {
    companion object {
        const val MIN_VISIBLE_ALPHA = 0.35f
        const val MAX_TRANSPARENCY = 1f - MIN_VISIBLE_ALPHA
        const val HIT_ZONE_WIDTH_DP = 24f
    }
}

data class GestureBinding(
    val side: GestureSide,
    val swipeType: SwipeType,
    val action: QuickActionType,
    val targetPackage: String? = null,
    val targetLabel: String? = null,
) {
    fun displayLabel(): String {
        return if (action == QuickActionType.OPEN_APP && !targetLabel.isNullOrBlank()) {
            "Open $targetLabel"
        } else {
            action.label
        }
    }
}

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isGame: Boolean,
    val icon: Drawable? = null,
)

data class SavedScreenshot(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val dateAddedSeconds: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
)

object SidePanelKinds {
    const val APP = "APP"
    const val TOOL = "TOOL"
}
