package com.example.data.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DoNotTouch
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.ui.graphics.vector.ImageVector

enum class PermissionId(
    val title: String,
    val shortReason: String,
    val neverTouchesNote: String,
    val isOptional: Boolean = false,
) {
    ACCESSIBILITY(
        title = "Accessibility service",
        shortReason = "One shared helper powering Edge Gestures, Screenshot Tool, Side Panel, and the Lock Screen quick action.",
        neverTouchesNote = "Never inspects screen text, input fields, passwords, OTPs, or PINs (canRetrieveWindowContent=false).",
    ),
    NOTIFICATION_LISTENER(
        title = "Notification access",
        shortReason = "Used only for Notification History, Edge Glow, and Phone Log when you turn them on.",
        neverTouchesNote = "Never uploads anything off your phone. You will be asked to exclude banking, UPI, and authenticator apps.",
    ),
    OVERLAY(
        title = "Draw over other apps",
        shortReason = "Lets Side Panel, Volume Panel, Edge Glow, Screenshot preview, and Edge Touch Guard appear cleanly on screen.",
        neverTouchesNote = "Instantly removed whenever Pause all is toggled or the screen turns off.",
    ),
    POST_NOTIFICATIONS(
        title = "Notifications",
        shortReason = "Shows the silent Pause all safety button in your notification shade.",
        neverTouchesNote = "Never sends ads, promos, or background alerts.",
        isOptional = true,
    ),
    DND_POLICY(
        title = "Do Not Disturb access",
        shortReason = "Lets Sound Modes (Class, Home, Sleep) switch ringer and mute levels cleanly.",
        neverTouchesNote = "Saves your previous sound levels first so Restore all reverts them.",
        isOptional = true,
    ),
    MEDIA_ACCESS(
        title = "Media access",
        shortReason = "Duplicate Media Cleaner and Screenshots use zero-permission SAF folder selection, Android Photo Picker, and MediaStore.",
        neverTouchesNote = "No broad storage permission is requested. Folder deletes always ask for confirmation first.",
        isOptional = true,
    ),
    LOCAL_NETWORK(
        title = "Local Network (Wi-Fi)",
        shortReason = "Used for QR Share over your local Wi-Fi. Android requires INTERNET solely to open a local LAN ServerSocket.",
        neverTouchesNote = "Zero external internet calls, no cloud servers, auto-stops after download or 10 minutes.",
        isOptional = true,
    ),
    BIOMETRICS(
        title = "Biometrics (fingerprint)",
        shortReason = "Optional lock for Notification History using Android's native BiometricPrompt.",
        neverTouchesNote = "Handled strictly by Android's secure biometric system; no data is read by the app.",
        isOptional = true,
    ),
    BATTERY_UNRESTRICTED(
        title = "Battery unrestricted",
        shortReason = "Optional One UI 'Never sleeping apps' setup so active helpers are not killed while you use them.",
        neverTouchesNote = "Zero wake locks and zero background polling loops.",
        isOptional = true,
    ),
}

enum class ModuleCategory(val label: String) {
    NAVIGATION_TOUCH("Navigation & Touch"),
    NOTIFICATIONS_LOGS("Notifications & Logs"),
    SOUND_QUICK_ACTIONS("Sound & Quick Actions"),
    UTILITIES("Utilities"),
}

enum class ModuleStatus(val label: String) {
    ON("On"),
    OFF("Off"),
    NEEDS_PERMISSION("Needs permission"),
    NOT_SUPPORTED("Not supported"),
    PAUSED("Paused"),
}

data class ModuleDefinition(
    val id: String,
    val name: String,
    val description: String,
    val phase: Int,
    val category: ModuleCategory,
    val icon: ImageVector,
    val requiredPermissions: List<PermissionId> = emptyList(),
    val isImplemented: Boolean = false,
    val searchableSettings: List<String> = emptyList(),
)

data class ModuleUiItem(
    val definition: ModuleDefinition,
    val isEnabled: Boolean,
    val status: ModuleStatus,
    val missingPermissions: List<PermissionId>,
    val unsupportedReason: String?,
    val lastError: String?,
)

object ModuleCatalog {
    const val ID_SAFETY_NOTIFICATION = "safety_notification"
    const val ID_ACCESSIBILITY_CORE = "accessibility_core"
    const val ID_NOTIFICATION_CORE = "notification_core"
    const val ID_EDGE_GESTURES = "edge_gestures"
    const val ID_SCREENSHOT_TOOL = "screenshot_tool"
    const val ID_SIDE_PANEL = "side_panel"
    const val ID_NOTIFICATION_HISTORY = "notification_history"
    const val ID_EDGE_GLOW = "edge_glow"
    const val ID_PHONE_LOG = "phone_log"
    const val ID_EDGE_TOUCH_GUARD = "edge_touch_guard"
    const val ID_VOLUME_PANEL = "volume_panel"
    const val ID_SOUND_MODES = "sound_modes"
    const val ID_QUICK_TILES = "quick_tiles"
    const val ID_QR_SHARE = "qr_share"
    const val ID_MEDIA_CLEANER = "media_cleaner"
    const val ID_BACKUP_RESTORE = "backup_restore"

    val all: List<ModuleDefinition> = listOf(
        // Navigation & Touch (Phase 1 active + Phase 3 Edge Touch Guard)
        ModuleDefinition(
            id = ID_EDGE_GESTURES,
            name = "Edge gestures",
            description = "Left/right edge handles with short & long swipe actions.",
            phase = 1,
            category = ModuleCategory.NAVIGATION_TOUCH,
            icon = Icons.Rounded.Swipe,
            requiredPermissions = listOf(PermissionId.ACCESSIBILITY),
            isImplemented = true,
            searchableSettings = listOf("left handle", "right handle", "short swipe", "long swipe", "hide in games", "haptics"),
        ),
        ModuleDefinition(
            id = ID_SIDE_PANEL,
            name = "Side panel",
            description = "Translucent slide-out drawer with favorite apps & tools.",
            phase = 1,
            category = ModuleCategory.NAVIGATION_TOUCH,
            icon = Icons.Rounded.ViewSidebar,
            requiredPermissions = emptyList(), // Uses Display over other apps (preferred) OR Accessibility
            isImplemented = true,
            searchableSettings = listOf("favorite apps", "quick tools", "drag reorder", "drawer", "diagnostics"),
        ),
        ModuleDefinition(
            id = ID_SCREENSHOT_TOOL,
            name = "Screenshot tool",
            description = "Capture via Accessibility, save to Pictures/MyGoodLock, crop & share.",
            phase = 1,
            category = ModuleCategory.NAVIGATION_TOUCH,
            icon = Icons.Rounded.Screenshot,
            requiredPermissions = listOf(PermissionId.ACCESSIBILITY),
            isImplemented = true,
            searchableSettings = listOf("Pictures/MyGoodLock", "takeScreenshot", "crop", "share", "delete"),
        ),
        ModuleDefinition(
            id = ID_EDGE_TOUCH_GUARD,
            name = "Edge touch guard",
            description = "Thin bezel strips that block accidental palm & grip touches.",
            phase = 3,
            category = ModuleCategory.NAVIGATION_TOUCH,
            icon = Icons.Rounded.DoNotTouch,
            requiredPermissions = emptyList(), // Uses Accessibility OR Draw over other apps
            isImplemented = true,
            searchableSettings = listOf("palm rejection", "bezel strips", "strip width", "pause all", "landscape"),
        ),

        // Notifications & Logs (Phase 2)
        ModuleDefinition(
            id = ID_NOTIFICATION_HISTORY,
            name = "Notification history",
            description = "Keep posted & swiped notifications with search and app lock.",
            phase = 2,
            category = ModuleCategory.NOTIFICATIONS_LOGS,
            icon = Icons.Rounded.History,
            requiredPermissions = listOf(PermissionId.NOTIFICATION_LISTENER),
            isImplemented = true,
            searchableSettings = listOf("auto delete 30 days", "exclude banking", "UPI", "fingerprint lock", "FLAG_SECURE"),
        ),
        ModuleDefinition(
            id = ID_EDGE_GLOW,
            name = "Edge glow",
            description = "Animated screen-edge glow on notifications (screen-on only).",
            phase = 2,
            category = ModuleCategory.NOTIFICATIONS_LOGS,
            icon = Icons.Rounded.AutoAwesome,
            requiredPermissions = listOf(PermissionId.NOTIFICATION_LISTENER),
            isImplemented = true,
            searchableSettings = listOf("auto color", "thickness", "animation speed", "screen-on only"),
        ),
        ModuleDefinition(
            id = ID_PHONE_LOG,
            name = "Phone log",
            description = "Timeline of screen wakes, charging, ringer shifts & likely causes.",
            phase = 2,
            category = ModuleCategory.NOTIFICATIONS_LOGS,
            icon = Icons.Rounded.Security,
            requiredPermissions = listOf(PermissionId.NOTIFICATION_LISTENER),
            isImplemented = true,
            searchableSettings = listOf("likely cause", "screen on/off", "charger", "ringer"),
        ),

        // Sound & Quick Actions (Phase 0 safety + Phase 3 + Phase 4)
        ModuleDefinition(
            id = ID_SAFETY_NOTIFICATION,
            name = "Pause all notification",
            description = "Silent notification switch to halt every overlay in one tap.",
            phase = 0,
            category = ModuleCategory.SOUND_QUICK_ACTIONS,
            icon = Icons.Rounded.PauseCircle,
            requiredPermissions = listOf(PermissionId.POST_NOTIFICATIONS),
            isImplemented = true,
            searchableSettings = listOf("safety switch", "pause all", "quick tile", "stop overlays"),
        ),
        ModuleDefinition(
            id = ID_ACCESSIBILITY_CORE,
            name = "Shared accessibility helper",
            description = "Single privacy-locked service (canRetrieveWindowContent=false).",
            phase = 0,
            category = ModuleCategory.SOUND_QUICK_ACTIONS,
            icon = Icons.Rounded.AccessibilityNew,
            requiredPermissions = listOf(PermissionId.ACCESSIBILITY),
            isImplemented = true,
            searchableSettings = listOf("shared service", "no password reading", "restricted settings"),
        ),
        ModuleDefinition(
            id = ID_NOTIFICATION_CORE,
            name = "Shared notification helper",
            description = "Single listener powering History, Edge glow, and Phone log.",
            phase = 0,
            category = ModuleCategory.SOUND_QUICK_ACTIONS,
            icon = Icons.Rounded.NotificationsActive,
            requiredPermissions = listOf(PermissionId.NOTIFICATION_LISTENER),
            isImplemented = true,
            searchableSettings = listOf("shared listener", "banking app privacy"),
        ),
        ModuleDefinition(
            id = ID_VOLUME_PANEL,
            name = "Custom volume panel",
            description = "Floating dark sliders for media, ring, notification & alarm.",
            phase = 3,
            category = ModuleCategory.SOUND_QUICK_ACTIONS,
            icon = Icons.Rounded.GraphicEq,
            requiredPermissions = emptyList(), // Uses Accessibility OR Draw over other apps
            isImplemented = true,
            searchableSettings = listOf("media", "ring", "alarm", "mute vibrate cycle", "auto dismiss"),
        ),
        ModuleDefinition(
            id = ID_SOUND_MODES,
            name = "Sound modes",
            description = "Editable Class, Home & Sleep profiles with automatic revert.",
            phase = 3,
            category = ModuleCategory.SOUND_QUICK_ACTIONS,
            icon = Icons.Rounded.Tune,
            requiredPermissions = listOf(PermissionId.DND_POLICY),
            isImplemented = true,
            searchableSettings = listOf("Class", "Home", "Sleep", "restore previous volume", "custom profile"),
        ),
        ModuleDefinition(
            id = ID_QUICK_TILES,
            name = "Quick Settings tiles",
            description = "Native Torch, Screenshot, Lock, Side Panel & Sound Mode tiles.",
            phase = 4,
            category = ModuleCategory.SOUND_QUICK_ACTIONS,
            icon = Icons.Rounded.GridView,
            isImplemented = true,
            searchableSettings = listOf("Pause All tile", "Torch tile", "Screenshot tile", "Lock Screen tile", "Sound mode tile"),
        ),

        // Utilities (Phase 5)
        ModuleDefinition(
            id = ID_QR_SHARE,
            name = "Local Wi-Fi QR share",
            description = "One-time token LAN server with QR code (auto-stops in 10 min).",
            phase = 5,
            category = ModuleCategory.UTILITIES,
            icon = Icons.Rounded.QrCode2,
            isImplemented = true,
            searchableSettings = listOf("local Wi-Fi", "one-time token", "10 minute timer", "no cloud"),
        ),
        ModuleDefinition(
            id = ID_MEDIA_CLEANER,
            name = "Duplicate media cleaner",
            description = "Size + SHA-256 duplicate finder and safe media compression.",
            phase = 5,
            category = ModuleCategory.UTILITIES,
            icon = Icons.Rounded.CleaningServices,
            isImplemented = true,
            searchableSettings = listOf("SHA-256", "compress", "SAF folder", "keep originals"),
        ),
        ModuleDefinition(
            id = ID_BACKUP_RESTORE,
            name = "Backup & restore",
            description = "Export or import all settings as one validated JSON file.",
            phase = 5,
            category = ModuleCategory.UTILITIES,
            icon = Icons.Rounded.Restore,
            isImplemented = true,
            searchableSettings = listOf("SAF", "CreateDocument", "OpenDocument", "JSON schema"),
        ),
    )

    fun byId(id: String): ModuleDefinition? = all.firstOrNull { it.id == id }
}
