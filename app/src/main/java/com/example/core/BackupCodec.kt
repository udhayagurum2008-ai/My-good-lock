package com.example.core

import android.media.AudioManager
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

data class BackupPayload(
    val schemaVersion: Int,
    val appId: String,
    val appVersion: String,
    val exportedAt: Long,
    val followWallpaperAccent: Boolean,
    val notificationRetentionDays: Int,
    val gestureConfig: GestureConfig?,
    val sidePanelConfig: SidePanelConfig?,
    val edgeGlowConfig: EdgeGlowConfig?,
    val volumePanelConfig: VolumePanelConfig?,
    val edgeTouchGuardConfig: EdgeTouchGuardConfig?,
    val gestureBindings: List<GestureBindingEntity>,
    val hiddenGestureApps: List<HiddenGestureAppEntity>,
    val sidePanelItems: List<SidePanelItemEntity>,
    val excludedNotificationApps: List<ExcludedNotificationAppEntity>,
    val edgeGlowApps: List<EdgeGlowAppEntity>,
    val soundModeProfiles: List<SoundModeProfileEntity>,
    val edgeTouchGuardApps: List<EdgeTouchGuardAppEntity>,
)

/**
 * Pure versioned JSON serializer and strict schema validator for Backup & Restore.
 * Excludes notification history and phone logs by design.
 */
object BackupCodec {
    const val SCHEMA_VERSION = 1
    const val MAX_BACKUP_BYTES = 2 * 1024 * 1024 // 2 MB cap

    fun encode(
        appId: String,
        appVersion: String,
        exportedAt: Long,
        prefs: AppPreferences,
        gestureBindings: List<GestureBindingEntity>,
        hiddenGestureApps: List<HiddenGestureAppEntity>,
        sidePanelItems: List<SidePanelItemEntity>,
        excludedNotifs: List<ExcludedNotificationAppEntity>,
        glowApps: List<EdgeGlowAppEntity>,
        soundModes: List<SoundModeProfileEntity>,
        guardApps: List<EdgeTouchGuardAppEntity>,
    ): String {
        val root = JSONObject().apply {
            put("schemaVersion", SCHEMA_VERSION)
            put("appId", appId)
            put("appVersion", appVersion)
            put("exportedAt", exportedAt)

            put("preferences", JSONObject().apply {
                put("followWallpaperAccent", prefs.followWallpaperAccent)
                put("notificationRetentionDays", prefs.notificationRetentionDays)
                put("gestureConfig", JSONObject().apply {
                    put("leftEnabled", prefs.gestureConfig.leftEnabled)
                    put("rightEnabled", prefs.gestureConfig.rightEnabled)
                    put("verticalPositionPercent", prefs.gestureConfig.verticalPositionPercent.toDouble())
                    put("heightDp", prefs.gestureConfig.heightDp.toDouble())
                    put("widthDp", prefs.gestureConfig.widthDp.toDouble())
                    put("transparencyPercent", prefs.gestureConfig.transparencyPercent.toDouble())
                    put("handleColorHex", prefs.gestureConfig.handleColorHex)
                    put("hideInGames", prefs.gestureConfig.hideInGames)
                    put("showFeedbackPill", prefs.gestureConfig.showFeedbackPill)
                })
                put("sidePanelConfig", JSONObject().apply {
                    put("side", prefs.sidePanelConfig.side.name)
                    put("verticalPositionPercent", prefs.sidePanelConfig.verticalPositionPercent.toDouble())
                    put("tabHeightDp", prefs.sidePanelConfig.tabHeightDp.toDouble())
                    put("tabWidthDp", prefs.sidePanelConfig.tabWidthDp.toDouble())
                    put("transparencyPercent", prefs.sidePanelConfig.transparencyPercent.toDouble())
                    put("tabColorHex", prefs.sidePanelConfig.tabColorHex)
                    put("showTab", prefs.sidePanelConfig.showTab)
                })
                put("edgeGlowConfig", JSONObject().apply {
                    put("colorHex", prefs.edgeGlowConfig.colorHex)
                    put("autoMatchAppIcon", prefs.edgeGlowConfig.autoMatchAppIcon)
                    put("thicknessDp", prefs.edgeGlowConfig.thicknessDp.toDouble())
                    put("speed", prefs.edgeGlowConfig.speed.name)
                    put("onlySelectedApps", prefs.edgeGlowConfig.onlySelectedApps)
                })
                put("volumePanelConfig", JSONObject().apply {
                    put("side", prefs.volumePanelConfig.side.name)
                    put("autoDismissMs", prefs.volumePanelConfig.autoDismissMs)
                    put("showStreamLabels", prefs.volumePanelConfig.showStreamLabels)
                    put("showRingerToggle", prefs.volumePanelConfig.showRingerToggle)
                    put("showQuickMuteButton", prefs.volumePanelConfig.showQuickMuteButton)
                })
                put("edgeTouchGuardConfig", JSONObject().apply {
                    put("leftEnabled", prefs.edgeTouchGuardConfig.leftEnabled)
                    put("rightEnabled", prefs.edgeTouchGuardConfig.rightEnabled)
                    put("stripWidthDp", prefs.edgeTouchGuardConfig.stripWidthDp.toDouble())
                    put("verticalPositionPercent", prefs.edgeTouchGuardConfig.verticalPositionPercent.toDouble())
                    put("heightPercent", prefs.edgeTouchGuardConfig.heightPercent.toDouble())
                    put("showDebugTint", prefs.edgeTouchGuardConfig.showDebugTint)
                    put("hideInLandscape", prefs.edgeTouchGuardConfig.hideInLandscape)
                })
            })

            put("gestureBindings", JSONArray().apply {
                gestureBindings.forEach { b ->
                    put(JSONObject().apply {
                        put("side", b.side)
                        put("swipeType", b.swipeType)
                        put("actionType", b.actionType)
                        if (b.targetPackage != null) put("targetPackage", b.targetPackage)
                        if (b.targetLabel != null) put("targetLabel", b.targetLabel)
                    })
                }
            })
            put("hiddenGestureApps", JSONArray().apply {
                hiddenGestureApps.forEach { a ->
                    put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("appLabel", a.appLabel)
                    })
                }
            })
            put("sidePanelItems", JSONArray().apply {
                sidePanelItems.forEach { item ->
                    put(JSONObject().apply {
                        put("kind", item.kind)
                        if (item.actionType != null) put("actionType", item.actionType)
                        if (item.packageName != null) put("packageName", item.packageName)
                        put("label", item.label)
                        put("sortOrder", item.sortOrder)
                    })
                }
            })
            put("excludedNotificationApps", JSONArray().apply {
                excludedNotifs.forEach { a ->
                    put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("appLabel", a.appLabel)
                    })
                }
            })
            put("edgeGlowApps", JSONArray().apply {
                glowApps.forEach { a ->
                    put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("appLabel", a.appLabel)
                    })
                }
            })
            put("soundModeProfiles", JSONArray().apply {
                soundModes.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("iconKey", p.iconKey)
                        put("mediaPercent", p.mediaPercent)
                        put("ringPercent", p.ringPercent)
                        put("notificationPercent", p.notificationPercent)
                        put("alarmPercent", p.alarmPercent)
                        put("ringerMode", p.ringerMode)
                        put("isBuiltIn", p.isBuiltIn)
                        put("sortOrder", p.sortOrder)
                    })
                }
            })
            put("edgeTouchGuardApps", JSONArray().apply {
                guardApps.forEach { a ->
                    put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("appLabel", a.appLabel)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun decodeAndValidate(rawJson: String, expectedAppId: String): BackupPayload {
        require(rawJson.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "Backup file exceeds the 2 MB safety limit."
        }
        val json = JSONObject(rawJson)
        val version = json.optInt("schemaVersion", -1)
        require(version == SCHEMA_VERSION) { "Unsupported backup format (schema v$version)." }
        val appId = json.optString("appId")
        require(appId == expectedAppId) { "This file is not a My Good Lock backup." }

        val p = json.optJSONObject("preferences")
        val followAccent = p?.optBoolean("followWallpaperAccent", false) ?: false
        val retentionDays = (p?.optInt("notificationRetentionDays", 30) ?: 30).let {
            if (it in setOf(7, 14, 30, 60)) it else it.coerceIn(7, 60)
        }

        val gestureConfig = p?.optJSONObject("gestureConfig")?.let { g ->
            GestureConfig(
                leftEnabled = g.optBoolean("leftEnabled", true),
                rightEnabled = g.optBoolean("rightEnabled", true),
                verticalPositionPercent = g.optDouble("verticalPositionPercent", 0.55).toFloat().coerceIn(0.15f, 0.85f),
                heightDp = g.optDouble("heightDp", 180.0).toFloat().coerceIn(60f, 340f),
                widthDp = g.optDouble("widthDp", 18.0).toFloat().coerceIn(8f, 36f),
                transparencyPercent = g.optDouble("transparencyPercent", 0.65).toFloat().coerceIn(0f, 1f),
                handleColorHex = g.optLong("handleColorHex", 0xFF4FD1C5L),
                hideInGames = g.optBoolean("hideInGames", true),
                showFeedbackPill = g.optBoolean("showFeedbackPill", true),
            )
        }

        val sidePanelConfig = p?.optJSONObject("sidePanelConfig")?.let { sp ->
            SidePanelConfig(
                side = runCatching { GestureSide.valueOf(sp.optString("side")) }.getOrDefault(GestureSide.RIGHT),
                verticalPositionPercent = sp.optDouble("verticalPositionPercent", 0.45).toFloat().coerceIn(0.15f, 0.85f),
                tabHeightDp = sp.optDouble("tabHeightDp", 96.0).toFloat().coerceIn(60f, 200f),
                tabWidthDp = sp.optDouble("tabWidthDp", 5.0).toFloat().coerceIn(4f, 12f),
                transparencyPercent = sp.optDouble("transparencyPercent", 0.20).toFloat()
                    .coerceIn(0f, SidePanelConfig.MAX_TRANSPARENCY),
                tabColorHex = sp.optLong("tabColorHex", 0xFF4FD1C5L),
                showTab = sp.optBoolean("showTab", true),
            )
        }

        val edgeGlowConfig = p?.optJSONObject("edgeGlowConfig")?.let { eg ->
            EdgeGlowConfig(
                colorHex = eg.optLong("colorHex", 0xFF4FD1C5L),
                autoMatchAppIcon = eg.optBoolean("autoMatchAppIcon", false),
                thicknessDp = eg.optDouble("thicknessDp", 6.0).toFloat().coerceIn(3f, 14f),
                speed = runCatching { EdgeGlowSpeed.valueOf(eg.optString("speed")) }.getOrDefault(EdgeGlowSpeed.NORMAL),
                onlySelectedApps = eg.optBoolean("onlySelectedApps", false),
            )
        }

        val volumePanelConfig = p?.optJSONObject("volumePanelConfig")?.let { vp ->
            VolumePanelConfig(
                side = runCatching { GestureSide.valueOf(vp.optString("side")) }.getOrDefault(GestureSide.RIGHT),
                autoDismissMs = vp.optLong("autoDismissMs", 4_000L).coerceIn(2_000L, 12_000L),
                showStreamLabels = vp.optBoolean("showStreamLabels", true),
                showRingerToggle = vp.optBoolean("showRingerToggle", true),
                showQuickMuteButton = vp.optBoolean("showQuickMuteButton", true),
            )
        }

        val edgeTouchGuardConfig = p?.optJSONObject("edgeTouchGuardConfig")?.let { tg ->
            EdgeTouchGuardConfig(
                leftEnabled = tg.optBoolean("leftEnabled", true),
                rightEnabled = tg.optBoolean("rightEnabled", true),
                stripWidthDp = tg.optDouble("stripWidthDp", 10.0).toFloat().coerceIn(4f, 28f),
                verticalPositionPercent = tg.optDouble("verticalPositionPercent", 0.55).toFloat().coerceIn(0.15f, 0.85f),
                heightPercent = tg.optDouble("heightPercent", 0.65).toFloat().coerceIn(0.25f, 1.0f),
                showDebugTint = tg.optBoolean("showDebugTint", false),
                hideInLandscape = tg.optBoolean("hideInLandscape", true),
            )
        }

        val bindings = buildList {
            val arr = json.optJSONArray("gestureBindings") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val side = runCatching { GestureSide.valueOf(o.optString("side")) }.getOrNull() ?: continue
                val swipe = runCatching { SwipeType.valueOf(o.optString("swipeType")) }.getOrNull() ?: continue
                val action = QuickActionType.fromName(o.optString("actionType"))
                add(
                    GestureBindingEntity(
                        side = side.name,
                        swipeType = swipe.name,
                        actionType = action.name,
                        targetPackage = o.optString("targetPackage").takeIf { o.has("targetPackage") && it.isNotBlank() },
                        targetLabel = o.optString("targetLabel").takeIf { o.has("targetLabel") && it.isNotBlank() },
                    ),
                )
            }
        }

        val hiddenApps = parsePkgLabelArray(json.optJSONArray("hiddenGestureApps")) { pkg, label ->
            HiddenGestureAppEntity(pkg, label)
        }
        val excludedApps = parsePkgLabelArray(json.optJSONArray("excludedNotificationApps")) { pkg, label ->
            ExcludedNotificationAppEntity(pkg, label)
        }
        val glowApps = parsePkgLabelArray(json.optJSONArray("edgeGlowApps")) { pkg, label ->
            EdgeGlowAppEntity(pkg, label)
        }
        val guardApps = parsePkgLabelArray(json.optJSONArray("edgeTouchGuardApps")) { pkg, label ->
            EdgeTouchGuardAppEntity(pkg, label)
        }

        val sidePanelItems = buildList {
            val arr = json.optJSONArray("sidePanelItems") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val kind = o.optString("kind")
                if (kind != SidePanelKinds.APP && kind != SidePanelKinds.TOOL) continue
                add(
                    SidePanelItemEntity(
                        kind = kind,
                        actionType = o.optString("actionType").takeIf { o.has("actionType") && it.isNotBlank() },
                        packageName = o.optString("packageName").takeIf { o.has("packageName") && it.isNotBlank() },
                        label = o.optString("label", "Item").ifBlank { "Item" },
                        sortOrder = o.optInt("sortOrder", i),
                    ),
                )
            }
        }

        val soundModes = buildList {
            val arr = json.optJSONArray("soundModeProfiles") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                val rawRinger = o.optInt("ringerMode", AudioManager.RINGER_MODE_NORMAL)
                val safeRinger = if (rawRinger in setOf(
                        AudioManager.RINGER_MODE_NORMAL,
                        AudioManager.RINGER_MODE_VIBRATE,
                        AudioManager.RINGER_MODE_SILENT,
                    )
                ) rawRinger else AudioManager.RINGER_MODE_NORMAL
                add(
                    SoundModeProfileEntity(
                        id = id,
                        name = o.optString("name", "Custom").ifBlank { "Custom" },
                        iconKey = o.optString("iconKey", "custom").ifBlank { "custom" },
                        mediaPercent = o.optInt("mediaPercent", 50).coerceIn(0, 100),
                        ringPercent = o.optInt("ringPercent", 50).coerceIn(0, 100),
                        notificationPercent = o.optInt("notificationPercent", 50).coerceIn(0, 100),
                        alarmPercent = o.optInt("alarmPercent", 80).coerceIn(0, 100),
                        ringerMode = safeRinger,
                        isBuiltIn = o.optBoolean("isBuiltIn", false),
                        sortOrder = o.optInt("sortOrder", i),
                    ),
                )
            }
        }

        return BackupPayload(
            schemaVersion = version,
            appId = appId,
            appVersion = json.optString("appVersion", "unknown"),
            exportedAt = json.optLong("exportedAt", 0L),
            followWallpaperAccent = followAccent,
            notificationRetentionDays = retentionDays,
            gestureConfig = gestureConfig,
            sidePanelConfig = sidePanelConfig,
            edgeGlowConfig = edgeGlowConfig,
            volumePanelConfig = volumePanelConfig,
            edgeTouchGuardConfig = edgeTouchGuardConfig,
            gestureBindings = bindings,
            hiddenGestureApps = hiddenApps,
            sidePanelItems = sidePanelItems,
            excludedNotificationApps = excludedApps,
            edgeGlowApps = glowApps,
            soundModeProfiles = soundModes,
            edgeTouchGuardApps = guardApps,
        )
    }

    private fun <T> parsePkgLabelArray(
        arr: JSONArray?,
        factory: (packageName: String, appLabel: String) -> T,
    ): List<T> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pkg = o.optString("packageName")
                if (pkg.isBlank()) continue
                add(factory(pkg, o.optString("appLabel", pkg).ifBlank { pkg }))
            }
        }
    }
}
