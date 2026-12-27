package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.EdgeGlowConfig
import com.example.data.model.EdgeGlowSpeed
import com.example.data.model.EdgeTouchGuardConfig
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.SidePanelConfig
import com.example.data.model.VolumePanelConfig
import com.example.data.model.VolumePanelDismissDelay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.myGoodLockDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "my_good_lock_prefs",
)

data class AppPreferences(
    val isPaused: Boolean = false,
    val safetyNotificationEnabled: Boolean = false,
    val lastPausedAt: Long = 0L,
    val lastRestoredAt: Long = 0L,
    val gestureConfig: GestureConfig = GestureConfig(),
    val sidePanelConfig: SidePanelConfig = SidePanelConfig(),
    val followWallpaperAccent: Boolean = false,
    // Phase 2 preferences
    val notificationRetentionDays: Int = 30,
    val notificationBiometricLock: Boolean = false,
    val bankingExclusionPromptShown: Boolean = false,
    val edgeGlowConfig: EdgeGlowConfig = EdgeGlowConfig(),
    // Phase 3 preferences
    val volumePanelConfig: VolumePanelConfig = VolumePanelConfig(),
    val edgeTouchGuardConfig: EdgeTouchGuardConfig = EdgeTouchGuardConfig(),
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val IS_PAUSED = booleanPreferencesKey("is_paused")
        val SAFETY_NOTIFICATION_ENABLED = booleanPreferencesKey("safety_notification_enabled")
        val LAST_PAUSED_AT = longPreferencesKey("last_paused_at")
        val LAST_RESTORED_AT = longPreferencesKey("last_restored_at")
        val FOLLOW_WALLPAPER_ACCENT = booleanPreferencesKey("follow_wallpaper_accent")

        // Phase 1: Edge Gestures
        val GESTURE_LEFT_ENABLED = booleanPreferencesKey("gesture_left_enabled")
        val GESTURE_RIGHT_ENABLED = booleanPreferencesKey("gesture_right_enabled")
        val GESTURE_VERTICAL_POS = floatPreferencesKey("gesture_vertical_pos")
        val GESTURE_HEIGHT_DP = floatPreferencesKey("gesture_height_dp")
        val GESTURE_WIDTH_DP = floatPreferencesKey("gesture_width_dp")
        val GESTURE_TRANSPARENCY = floatPreferencesKey("gesture_transparency")
        val GESTURE_HANDLE_COLOR_HEX = longPreferencesKey("gesture_handle_color_hex")
        val GESTURE_HIDE_IN_GAMES = booleanPreferencesKey("gesture_hide_in_games")
        val GESTURE_FEEDBACK_PILL = booleanPreferencesKey("gesture_feedback_pill")

        // Phase 1: Side Panel
        val SIDE_PANEL_SIDE = stringPreferencesKey("side_panel_side")
        val SIDE_PANEL_VERTICAL_POS = floatPreferencesKey("side_panel_vertical_pos")
        val SIDE_PANEL_TAB_HEIGHT_DP = floatPreferencesKey("side_panel_tab_height_dp")
        val SIDE_PANEL_TAB_WIDTH_DP = floatPreferencesKey("side_panel_tab_width_dp")
        val SIDE_PANEL_TRANSPARENCY = floatPreferencesKey("side_panel_transparency")
        val SIDE_PANEL_TAB_COLOR_HEX = longPreferencesKey("side_panel_tab_color_hex")
        val SIDE_PANEL_SHOW_TAB = booleanPreferencesKey("side_panel_show_tab")

        // Phase 2: Notification History & Edge Glow
        val NOTIF_RETENTION_DAYS = intPreferencesKey("notif_retention_days")
        val NOTIF_BIOMETRIC_LOCK = booleanPreferencesKey("notif_biometric_lock")
        val BANKING_PROMPT_SHOWN = booleanPreferencesKey("banking_exclusion_prompt_shown")
        val GLOW_COLOR_HEX = longPreferencesKey("edge_glow_color_hex")
        val GLOW_AUTO_COLOR = booleanPreferencesKey("edge_glow_auto_color")
        val GLOW_THICKNESS_DP = floatPreferencesKey("edge_glow_thickness_dp")
        val GLOW_SPEED = stringPreferencesKey("edge_glow_speed")
        val GLOW_ONLY_SELECTED_APPS = booleanPreferencesKey("edge_glow_only_selected_apps")

        // Phase 3: Custom Volume Panel & Edge Touch Guard
        val VOL_PANEL_SIDE = stringPreferencesKey("vol_panel_side")
        val VOL_PANEL_DISMISS_MS = longPreferencesKey("vol_panel_dismiss_ms")
        val VOL_PANEL_SHOW_LABELS = booleanPreferencesKey("vol_panel_show_labels")
        val VOL_PANEL_SHOW_RINGER = booleanPreferencesKey("vol_panel_show_ringer")
        val VOL_PANEL_SHOW_MUTE = booleanPreferencesKey("vol_panel_show_mute")
        val GUARD_LEFT_ENABLED = booleanPreferencesKey("guard_left_enabled")
        val GUARD_RIGHT_ENABLED = booleanPreferencesKey("guard_right_enabled")
        val GUARD_WIDTH_DP = floatPreferencesKey("guard_width_dp")
        val GUARD_VERTICAL_POS = floatPreferencesKey("guard_vertical_pos")
        val GUARD_HEIGHT_PERCENT = floatPreferencesKey("guard_height_percent")
        val GUARD_DEBUG_TINT = booleanPreferencesKey("guard_debug_tint")
        val GUARD_HIDE_LANDSCAPE = booleanPreferencesKey("guard_hide_landscape")
    }

    val preferences: Flow<AppPreferences> = context.myGoodLockDataStore.data.map { prefs ->
        AppPreferences(
            isPaused = prefs[Keys.IS_PAUSED] ?: false,
            safetyNotificationEnabled = prefs[Keys.SAFETY_NOTIFICATION_ENABLED] ?: false,
            lastPausedAt = prefs[Keys.LAST_PAUSED_AT] ?: 0L,
            lastRestoredAt = prefs[Keys.LAST_RESTORED_AT] ?: 0L,
            gestureConfig = GestureConfig(
                leftEnabled = prefs[Keys.GESTURE_LEFT_ENABLED] ?: true,
                rightEnabled = prefs[Keys.GESTURE_RIGHT_ENABLED] ?: true,
                verticalPositionPercent = prefs[Keys.GESTURE_VERTICAL_POS] ?: 0.55f,
                heightDp = prefs[Keys.GESTURE_HEIGHT_DP] ?: 180f,
                widthDp = prefs[Keys.GESTURE_WIDTH_DP] ?: 18f,
                transparencyPercent = prefs[Keys.GESTURE_TRANSPARENCY] ?: 0.65f,
                handleColorHex = prefs[Keys.GESTURE_HANDLE_COLOR_HEX] ?: 0xFF4FD1C5L,
                hideInGames = prefs[Keys.GESTURE_HIDE_IN_GAMES] ?: true,
                showFeedbackPill = prefs[Keys.GESTURE_FEEDBACK_PILL] ?: true,
            ),
            sidePanelConfig = SidePanelConfig(
                side = try {
                    GestureSide.valueOf(prefs[Keys.SIDE_PANEL_SIDE] ?: GestureSide.RIGHT.name)
                } catch (t: Throwable) {
                    com.example.core.AppLog.w("AppPrefs", "Invalid SIDE_PANEL_SIDE", t)
                    GestureSide.RIGHT
                },
                verticalPositionPercent = (prefs[Keys.SIDE_PANEL_VERTICAL_POS] ?: 0.45f).coerceIn(0.15f, 0.85f),
                tabHeightDp = (prefs[Keys.SIDE_PANEL_TAB_HEIGHT_DP] ?: 96f).coerceIn(60f, 200f),
                tabWidthDp = (prefs[Keys.SIDE_PANEL_TAB_WIDTH_DP] ?: 5f).coerceIn(4f, 12f),
                transparencyPercent = (prefs[Keys.SIDE_PANEL_TRANSPARENCY] ?: 0.20f)
                    .coerceIn(0f, SidePanelConfig.MAX_TRANSPARENCY),
                tabColorHex = prefs[Keys.SIDE_PANEL_TAB_COLOR_HEX] ?: 0xFF4FD1C5L,
                showTab = prefs[Keys.SIDE_PANEL_SHOW_TAB] ?: true,
            ),
            followWallpaperAccent = prefs[Keys.FOLLOW_WALLPAPER_ACCENT] ?: false,
            notificationRetentionDays = prefs[Keys.NOTIF_RETENTION_DAYS] ?: 30,
            notificationBiometricLock = prefs[Keys.NOTIF_BIOMETRIC_LOCK] ?: false,
            bankingExclusionPromptShown = prefs[Keys.BANKING_PROMPT_SHOWN] ?: false,
            edgeGlowConfig = EdgeGlowConfig(
                colorHex = prefs[Keys.GLOW_COLOR_HEX] ?: 0xFF4FD1C5L,
                autoMatchAppIcon = prefs[Keys.GLOW_AUTO_COLOR] ?: false,
                thicknessDp = prefs[Keys.GLOW_THICKNESS_DP] ?: 6f,
                speed = runCatching {
                    EdgeGlowSpeed.valueOf(prefs[Keys.GLOW_SPEED] ?: EdgeGlowSpeed.NORMAL.name)
                }.getOrDefault(EdgeGlowSpeed.NORMAL),
                onlySelectedApps = prefs[Keys.GLOW_ONLY_SELECTED_APPS] ?: false,
            ),
            volumePanelConfig = VolumePanelConfig(
                side = runCatching {
                    GestureSide.valueOf(prefs[Keys.VOL_PANEL_SIDE] ?: GestureSide.RIGHT.name)
                }.getOrDefault(GestureSide.RIGHT),
                autoDismissMs = prefs[Keys.VOL_PANEL_DISMISS_MS] ?: VolumePanelDismissDelay.MEDIUM.durationMs,
                showStreamLabels = prefs[Keys.VOL_PANEL_SHOW_LABELS] ?: true,
                showRingerToggle = prefs[Keys.VOL_PANEL_SHOW_RINGER] ?: true,
                showQuickMuteButton = prefs[Keys.VOL_PANEL_SHOW_MUTE] ?: true,
            ),
            edgeTouchGuardConfig = EdgeTouchGuardConfig(
                leftEnabled = prefs[Keys.GUARD_LEFT_ENABLED] ?: true,
                rightEnabled = prefs[Keys.GUARD_RIGHT_ENABLED] ?: true,
                stripWidthDp = prefs[Keys.GUARD_WIDTH_DP] ?: 10f,
                verticalPositionPercent = prefs[Keys.GUARD_VERTICAL_POS] ?: 0.55f,
                heightPercent = prefs[Keys.GUARD_HEIGHT_PERCENT] ?: 0.65f,
                showDebugTint = prefs[Keys.GUARD_DEBUG_TINT] ?: false,
                hideInLandscape = prefs[Keys.GUARD_HIDE_LANDSCAPE] ?: true,
            ),
        )
    }

    suspend fun setPaused(paused: Boolean) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.IS_PAUSED] = paused
            if (paused) {
                prefs[Keys.LAST_PAUSED_AT] = System.currentTimeMillis()
            }
        }
    }

    suspend fun setSafetyNotificationEnabled(enabled: Boolean) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.SAFETY_NOTIFICATION_ENABLED] = enabled
        }
    }

    suspend fun recordRestoreTimestamp() {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.LAST_RESTORED_AT] = System.currentTimeMillis()
            prefs[Keys.IS_PAUSED] = false
            prefs[Keys.FOLLOW_WALLPAPER_ACCENT] = false
        }
    }

    suspend fun setFollowWallpaperAccent(enabled: Boolean) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.FOLLOW_WALLPAPER_ACCENT] = enabled
        }
    }

    suspend fun updateGestureConfig(config: GestureConfig) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.GESTURE_LEFT_ENABLED] = config.leftEnabled
            prefs[Keys.GESTURE_RIGHT_ENABLED] = config.rightEnabled
            prefs[Keys.GESTURE_VERTICAL_POS] = config.verticalPositionPercent.coerceIn(0.15f, 0.85f)
            prefs[Keys.GESTURE_HEIGHT_DP] = config.heightDp.coerceIn(60f, 340f)
            prefs[Keys.GESTURE_WIDTH_DP] = config.widthDp.coerceIn(8f, 36f)
            prefs[Keys.GESTURE_TRANSPARENCY] = config.transparencyPercent.coerceIn(0f, 1f)
            prefs[Keys.GESTURE_HANDLE_COLOR_HEX] = config.handleColorHex
            prefs[Keys.GESTURE_HIDE_IN_GAMES] = config.hideInGames
            prefs[Keys.GESTURE_FEEDBACK_PILL] = config.showFeedbackPill
        }
    }

    suspend fun updateSidePanelConfig(config: SidePanelConfig) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.SIDE_PANEL_SIDE] = config.side.name
            prefs[Keys.SIDE_PANEL_VERTICAL_POS] = config.verticalPositionPercent.coerceIn(0.15f, 0.85f)
            prefs[Keys.SIDE_PANEL_TAB_HEIGHT_DP] = config.tabHeightDp.coerceIn(60f, 200f)
            prefs[Keys.SIDE_PANEL_TAB_WIDTH_DP] = config.tabWidthDp.coerceIn(4f, 12f)
            prefs[Keys.SIDE_PANEL_TRANSPARENCY] = config.transparencyPercent.coerceIn(0f, SidePanelConfig.MAX_TRANSPARENCY)
            prefs[Keys.SIDE_PANEL_TAB_COLOR_HEX] = config.tabColorHex
            prefs[Keys.SIDE_PANEL_SHOW_TAB] = config.showTab
        }
    }

    suspend fun setNotificationRetentionDays(days: Int) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.NOTIF_RETENTION_DAYS] = days.coerceIn(7, 60)
        }
    }

    suspend fun setNotificationBiometricLock(enabled: Boolean) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.NOTIF_BIOMETRIC_LOCK] = enabled
        }
    }

    suspend fun setBankingExclusionPromptShown(shown: Boolean) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.BANKING_PROMPT_SHOWN] = shown
        }
    }

    suspend fun updateEdgeGlowConfig(config: EdgeGlowConfig) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.GLOW_COLOR_HEX] = config.colorHex
            prefs[Keys.GLOW_AUTO_COLOR] = config.autoMatchAppIcon
            prefs[Keys.GLOW_THICKNESS_DP] = config.thicknessDp.coerceIn(3f, 14f)
            prefs[Keys.GLOW_SPEED] = config.speed.name
            prefs[Keys.GLOW_ONLY_SELECTED_APPS] = config.onlySelectedApps
        }
    }

    suspend fun updateVolumePanelConfig(config: VolumePanelConfig) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.VOL_PANEL_SIDE] = config.side.name
            prefs[Keys.VOL_PANEL_DISMISS_MS] = config.autoDismissMs.coerceIn(2_000L, 12_000L)
            prefs[Keys.VOL_PANEL_SHOW_LABELS] = config.showStreamLabels
            prefs[Keys.VOL_PANEL_SHOW_RINGER] = config.showRingerToggle
            prefs[Keys.VOL_PANEL_SHOW_MUTE] = config.showQuickMuteButton
        }
    }

    suspend fun updateEdgeTouchGuardConfig(config: EdgeTouchGuardConfig) {
        context.myGoodLockDataStore.edit { prefs ->
            prefs[Keys.GUARD_LEFT_ENABLED] = config.leftEnabled
            prefs[Keys.GUARD_RIGHT_ENABLED] = config.rightEnabled
            prefs[Keys.GUARD_WIDTH_DP] = config.stripWidthDp.coerceIn(4f, 28f)
            prefs[Keys.GUARD_VERTICAL_POS] = config.verticalPositionPercent.coerceIn(0.15f, 0.85f)
            prefs[Keys.GUARD_HEIGHT_PERCENT] = config.heightPercent.coerceIn(0.25f, 1.0f)
            prefs[Keys.GUARD_DEBUG_TINT] = config.showDebugTint
            prefs[Keys.GUARD_HIDE_LANDSCAPE] = config.hideInLandscape
        }
    }
}
