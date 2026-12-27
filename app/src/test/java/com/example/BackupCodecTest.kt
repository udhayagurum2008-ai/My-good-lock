package com.example

import android.media.AudioManager
import com.example.core.BackupCodec
import com.example.data.local.EdgeGlowAppEntity
import com.example.data.local.EdgeTouchGuardAppEntity
import com.example.data.local.ExcludedNotificationAppEntity
import com.example.data.local.GestureBindingEntity
import com.example.data.local.HiddenGestureAppEntity
import com.example.data.local.SidePanelItemEntity
import com.example.data.local.SoundModeProfileEntity
import com.example.data.model.EdgeGlowConfig
import com.example.data.model.EdgeGlowSpeed
import com.example.data.model.EdgeTouchGuardConfig
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.QuickActionType
import com.example.data.model.SidePanelConfig
import com.example.data.model.SidePanelKinds
import com.example.data.model.SwipeType
import com.example.data.model.VolumePanelConfig
import com.example.data.preferences.AppPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupCodecTest {

    private val appId = "com.personal.mygoodlock"

    @Test
    fun roundTripPreservesPreferencesAndEntities() {
        val prefs = AppPreferences(
            followWallpaperAccent = true,
            notificationRetentionDays = 14,
            gestureConfig = GestureConfig(
                leftEnabled = true,
                rightEnabled = false,
                verticalPositionPercent = 0.42f,
                heightDp = 210f,
                widthDp = 22f,
                transparencyPercent = 1.0f,
                handleColorHex = 0xFF818CF8L,
                hideInGames = false,
                showFeedbackPill = true,
            ),
            sidePanelConfig = SidePanelConfig(
                side = GestureSide.LEFT,
                verticalPositionPercent = 0.6f,
                tabHeightDp = 120f,
                tabWidthDp = 6f,
                transparencyPercent = 0.65f,
                tabColorHex = 0xFFFFFFFFL,
                showTab = false,
            ),
            edgeGlowConfig = EdgeGlowConfig(
                colorHex = 0xFF818CF8L,
                autoMatchAppIcon = true,
                thicknessDp = 8f,
                speed = EdgeGlowSpeed.FAST,
                onlySelectedApps = true,
            ),
            volumePanelConfig = VolumePanelConfig(
                side = GestureSide.LEFT,
                autoDismissMs = 7_000L,
                showStreamLabels = false,
                showRingerToggle = true,
                showQuickMuteButton = false,
            ),
            edgeTouchGuardConfig = EdgeTouchGuardConfig(
                leftEnabled = false,
                rightEnabled = true,
                stripWidthDp = 14f,
                verticalPositionPercent = 0.5f,
                heightPercent = 0.8f,
                showDebugTint = true,
                hideInLandscape = false,
            ),
        )

        val bindings = listOf(
            GestureBindingEntity(
                side = GestureSide.LEFT.name,
                swipeType = SwipeType.UP_LONG.name,
                actionType = QuickActionType.OPEN_APP.name,
                targetPackage = "com.example.calc",
                targetLabel = "Calc",
            ),
        )
        val hiddenApps = listOf(HiddenGestureAppEntity("com.example.game", "Game"))
        val sideItems = listOf(
            SidePanelItemEntity(
                id = 10,
                kind = SidePanelKinds.TOOL,
                actionType = QuickActionType.TORCH.name,
                packageName = null,
                label = "Torch",
                sortOrder = 0,
            ),
            SidePanelItemEntity(
                id = 11,
                kind = SidePanelKinds.APP,
                actionType = null,
                packageName = "com.example.browser",
                label = "Browser",
                sortOrder = 1,
            ),
        )
        val excluded = listOf(ExcludedNotificationAppEntity("com.bank.upi", "Bank UPI"))
        val glowApps = listOf(EdgeGlowAppEntity("com.chat.app", "Chat"))
        val soundModes = listOf(
            SoundModeProfileEntity(
                id = "sleep",
                name = "Sleep",
                iconKey = "bed",
                mediaPercent = 10,
                ringPercent = 0,
                notificationPercent = 0,
                alarmPercent = 90,
                ringerMode = AudioManager.RINGER_MODE_SILENT,
                isBuiltIn = true,
                sortOrder = 2,
            ),
        )
        val guardApps = listOf(EdgeTouchGuardAppEntity("com.reader.app", "Reader"))

        val json = BackupCodec.encode(
            appId = appId,
            appVersion = "1.0.1",
            exportedAt = 1_700_000_000_000L,
            prefs = prefs,
            gestureBindings = bindings,
            hiddenGestureApps = hiddenApps,
            sidePanelItems = sideItems,
            excludedNotifs = excluded,
            glowApps = glowApps,
            soundModes = soundModes,
            guardApps = guardApps,
        )

        val decoded = BackupCodec.decodeAndValidate(json, expectedAppId = appId)
        assertEquals(BackupCodec.SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(appId, decoded.appId)
        assertEquals("1.0.1", decoded.appVersion)
        assertEquals(1_700_000_000_000L, decoded.exportedAt)
        assertTrue(decoded.followWallpaperAccent)
        assertEquals(14, decoded.notificationRetentionDays)
        assertEquals(prefs.gestureConfig, decoded.gestureConfig)
        assertEquals(prefs.sidePanelConfig, decoded.sidePanelConfig)
        assertEquals(prefs.edgeGlowConfig, decoded.edgeGlowConfig)
        assertEquals(prefs.volumePanelConfig, decoded.volumePanelConfig)
        assertEquals(prefs.edgeTouchGuardConfig, decoded.edgeTouchGuardConfig)
        assertEquals(bindings, decoded.gestureBindings)
        assertEquals(hiddenApps, decoded.hiddenGestureApps)
        assertEquals(2, decoded.sidePanelItems.size)
        assertEquals("Torch", decoded.sidePanelItems[0].label)
        assertEquals("com.example.browser", decoded.sidePanelItems[1].packageName)
        assertEquals(
            excluded.map { it.packageName to it.appLabel },
            decoded.excludedNotificationApps.map { it.packageName to it.appLabel },
        )
        assertEquals(glowApps, decoded.edgeGlowApps)
        assertEquals(soundModes, decoded.soundModeProfiles)
        assertEquals(guardApps, decoded.edgeTouchGuardApps)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectUnsupportedSchemaVersion() {
        val raw = JSONObject()
            .put("schemaVersion", 99)
            .put("appId", appId)
            .toString()
        BackupCodec.decodeAndValidate(raw, expectedAppId = appId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectWrongAppId() {
        val raw = JSONObject()
            .put("schemaVersion", BackupCodec.SCHEMA_VERSION)
            .put("appId", "com.other.app")
            .toString()
        BackupCodec.decodeAndValidate(raw, expectedAppId = appId)
    }

    @Test
    fun clampsOutOfRangeValuesAndDropsInvalidEntries() {
        val raw = JSONObject().apply {
            put("schemaVersion", BackupCodec.SCHEMA_VERSION)
            put("appId", appId)
            put("preferences", JSONObject().apply {
                put("notificationRetentionDays", 999)
                put("gestureConfig", JSONObject().apply {
                    put("verticalPositionPercent", 5.0)
                    put("heightDp", 10.0)
                    put("widthDp", 999.0)
                    put("transparencyPercent", -2.0)
                })
                put("edgeGlowConfig", JSONObject().apply {
                    put("thicknessDp", 99.0)
                    put("speed", "WARP_SPEED")
                })
            })
            put("gestureBindings", JSONArray().apply {
                put(JSONObject().put("side", "TOP").put("swipeType", "STRAIGHT_SHORT").put("actionType", "BACK"))
                put(JSONObject().put("side", "LEFT").put("swipeType", "STRAIGHT_SHORT").put("actionType", "HOME"))
            })
            put("sidePanelItems", JSONArray().apply {
                put(JSONObject().put("kind", "INVALID").put("label", "Bad"))
                put(JSONObject().put("kind", SidePanelKinds.TOOL).put("label", "Good"))
            })
            put("soundModeProfiles", JSONArray().apply {
                put(
                    JSONObject()
                        .put("id", "bad-ringer")
                        .put("mediaPercent", 150)
                        .put("ringPercent", -5)
                        .put("ringerMode", 999),
                )
            })
        }.toString()

        val decoded = BackupCodec.decodeAndValidate(raw, expectedAppId = appId)
        val gestureConfig = requireNotNull(decoded.gestureConfig)
        val edgeGlowConfig = requireNotNull(decoded.edgeGlowConfig)
        assertEquals(60, decoded.notificationRetentionDays)
        assertEquals(0.85f, gestureConfig.verticalPositionPercent, 0.001f)
        assertEquals(60f, gestureConfig.heightDp, 0.001f)
        assertEquals(36f, gestureConfig.widthDp, 0.001f)
        assertEquals(0f, gestureConfig.transparencyPercent, 0.001f)
        assertEquals(14f, edgeGlowConfig.thicknessDp, 0.001f)
        assertEquals(EdgeGlowSpeed.NORMAL, edgeGlowConfig.speed)
        assertEquals(1, decoded.gestureBindings.size)
        assertEquals(1, decoded.sidePanelItems.size)
        assertEquals("Good", decoded.sidePanelItems[0].label)
        assertEquals(100, decoded.soundModeProfiles[0].mediaPercent)
        assertEquals(0, decoded.soundModeProfiles[0].ringPercent)
        assertEquals(AudioManager.RINGER_MODE_NORMAL, decoded.soundModeProfiles[0].ringerMode)
        assertFalse(decoded.followWallpaperAccent)
        // Legacy v1 backups without new fields default safely to visible teal tab/handles
        assertEquals(0xFF4FD1C5L, gestureConfig.handleColorHex)
    }

    @Test
    fun legacySidePanelBackupDefaultsToVisibleTealTab() {
        val raw = JSONObject().apply {
            put("schemaVersion", BackupCodec.SCHEMA_VERSION)
            put("appId", appId)
            put("preferences", JSONObject().apply {
                put("sidePanelConfig", JSONObject().apply {
                    put("side", "RIGHT")
                    put("transparencyPercent", 1.5) // clamped to 0.65 (min 35% visible alpha)
                })
            })
        }.toString()
        val decoded = BackupCodec.decodeAndValidate(raw, expectedAppId = appId)
        val sp = requireNotNull(decoded.sidePanelConfig)
        assertTrue(sp.showTab)
        assertEquals(0xFF4FD1C5L, sp.tabColorHex)
        assertEquals(96f, sp.tabHeightDp, 0.001f)
        assertEquals(5f, sp.tabWidthDp, 0.001f)
        assertEquals(SidePanelConfig.MAX_TRANSPARENCY, sp.transparencyPercent, 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectOversizedBackup() {
        val huge = "x".repeat(BackupCodec.MAX_BACKUP_BYTES + 1)
        BackupCodec.decodeAndValidate(huge, expectedAppId = appId)
    }
}
