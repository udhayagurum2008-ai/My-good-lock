package com.example.core

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import com.example.BuildConfig
import com.example.data.local.AppDatabase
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
import com.example.data.model.SidePanelConfig
import com.example.data.model.VolumePanelConfig
import com.example.data.preferences.AppPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupPreview(
    val exportedAt: Long,
    val appVersion: String,
    val gestureBindingCount: Int,
    val sidePanelItemCount: Int,
    val excludedNotificationAppCount: Int,
    val soundModeCount: Int,
    val rawJson: String,
)

/**
 * Validated local JSON backup & restore over SAF.
 * Intentionally excludes notification_history and phone_log_events so exported files
 * never contain sensitive personal alerts.
 */
class BackupRestoreManager(
    private val context: Context,
    private val database: AppDatabase,
    private val preferencesRepository: AppPreferencesRepository,
) {
    suspend fun exportToUri(targetUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = preferencesRepository.preferences.first()
            val gestureBindings = database.gestureBindingDao().getAll()
            val hiddenGestureApps = database.hiddenGestureAppDao().getAll()
            val sidePanelItems = database.sidePanelItemDao().getAll()
            val excludedNotifs = database.excludedNotificationAppDao().getAll()
            val glowApps = database.edgeGlowAppDao().getAll()
            val soundModes = database.soundModeProfileDao().getAll()
            val guardApps = database.edgeTouchGuardAppDao().getAll()

            val root = JSONObject().apply {
                put("schemaVersion", SCHEMA_VERSION)
                put("appId", BuildConfig.APPLICATION_ID)
                put("appVersion", BuildConfig.VERSION_NAME)
                put("exportedAt", System.currentTimeMillis())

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
                        put("hideInGames", prefs.gestureConfig.hideInGames)
                        put("showFeedbackPill", prefs.gestureConfig.showFeedbackPill)
                    })
                    put("sidePanelConfig", JSONObject().apply {
                        put("side", prefs.sidePanelConfig.side.name)
                        put("verticalPositionPercent", prefs.sidePanelConfig.verticalPositionPercent.toDouble())
                        put("tabHeightDp", prefs.sidePanelConfig.tabHeightDp.toDouble())
                        put("transparencyPercent", prefs.sidePanelConfig.transparencyPercent.toDouble())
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
                        put(JSONObject().apply { put("packageName", a.packageName); put("appLabel", a.appLabel) })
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
                        put(JSONObject().apply { put("packageName", a.packageName); put("appLabel", a.appLabel) })
                    }
                })
                put("edgeGlowApps", JSONArray().apply {
                    glowApps.forEach { a ->
                        put(JSONObject().apply { put("packageName", a.packageName); put("appLabel", a.appLabel) })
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
                        put(JSONObject().apply { put("packageName", a.packageName); put("appLabel", a.appLabel) })
                    }
                })
            }

            val bytes = root.toString(2).toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: error("Could not open backup file for writing.")
            bytes.size
        }
    }

    suspend fun parseAndValidate(sourceUri: Uri): Result<BackupPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                val raw = stream.readBytes()
                require(raw.size <= MAX_BACKUP_BYTES) { "Backup file is too large." }
                String(raw, Charsets.UTF_8)
            } ?: error("Could not read selected file.")

            val json = JSONObject(text)
            val version = json.optInt("schemaVersion", -1)
            require(version == SCHEMA_VERSION) { "Unsupported backup format (schema v$version)." }
            val appId = json.optString("appId")
            require(appId == BuildConfig.APPLICATION_ID) { "This file is not a My Good Lock backup." }

            BackupPreview(
                exportedAt = json.optLong("exportedAt", 0L),
                appVersion = json.optString("appVersion", "unknown"),
                gestureBindingCount = json.optJSONArray("gestureBindings")?.length() ?: 0,
                sidePanelItemCount = json.optJSONArray("sidePanelItems")?.length() ?: 0,
                excludedNotificationAppCount = json.optJSONArray("excludedNotificationApps")?.length() ?: 0,
                soundModeCount = json.optJSONArray("soundModeProfiles")?.length() ?: 0,
                rawJson = text,
            )
        }
    }

    suspend fun applyBackup(preview: BackupPreview): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(preview.rawJson)
            root.optJSONObject("preferences")?.let { p ->
                preferencesRepository.setFollowWallpaperAccent(p.optBoolean("followWallpaperAccent", false))
                preferencesRepository.setNotificationRetentionDays(p.optInt("notificationRetentionDays", 30))

                p.optJSONObject("gestureConfig")?.let { g ->
                    preferencesRepository.updateGestureConfig(
                        GestureConfig(
                            leftEnabled = g.optBoolean("leftEnabled", true),
                            rightEnabled = g.optBoolean("rightEnabled", true),
                            verticalPositionPercent = g.optDouble("verticalPositionPercent", 0.55).toFloat(),
                            heightDp = g.optDouble("heightDp", 180.0).toFloat(),
                            widthDp = g.optDouble("widthDp", 18.0).toFloat(),
                            transparencyPercent = g.optDouble("transparencyPercent", 0.65).toFloat(),
                            hideInGames = g.optBoolean("hideInGames", true),
                            showFeedbackPill = g.optBoolean("showFeedbackPill", true),
                        ),
                    )
                }
                p.optJSONObject("sidePanelConfig")?.let { sp ->
                    preferencesRepository.updateSidePanelConfig(
                        SidePanelConfig(
                            side = runCatching { GestureSide.valueOf(sp.optString("side")) }.getOrDefault(GestureSide.RIGHT),
                            verticalPositionPercent = sp.optDouble("verticalPositionPercent", 0.45).toFloat(),
                            tabHeightDp = sp.optDouble("tabHeightDp", 110.0).toFloat(),
                            transparencyPercent = sp.optDouble("transparencyPercent", 0.35).toFloat(),
                        ),
                    )
                }
                p.optJSONObject("edgeGlowConfig")?.let { eg ->
                    preferencesRepository.updateEdgeGlowConfig(
                        EdgeGlowConfig(
                            colorHex = eg.optLong("colorHex", 0xFF4FD1C5L),
                            autoMatchAppIcon = eg.optBoolean("autoMatchAppIcon", false),
                            thicknessDp = eg.optDouble("thicknessDp", 6.0).toFloat(),
                            speed = runCatching { EdgeGlowSpeed.valueOf(eg.optString("speed")) }.getOrDefault(EdgeGlowSpeed.NORMAL),
                            onlySelectedApps = eg.optBoolean("onlySelectedApps", false),
                        ),
                    )
                }
                p.optJSONObject("volumePanelConfig")?.let { vp ->
                    preferencesRepository.updateVolumePanelConfig(
                        VolumePanelConfig(
                            side = runCatching { GestureSide.valueOf(vp.optString("side")) }.getOrDefault(GestureSide.RIGHT),
                            autoDismissMs = vp.optLong("autoDismissMs", 5_000L),
                            showStreamLabels = vp.optBoolean("showStreamLabels", true),
                            showRingerToggle = vp.optBoolean("showRingerToggle", true),
                            showQuickMuteButton = vp.optBoolean("showQuickMuteButton", true),
                        ),
                    )
                }
                p.optJSONObject("edgeTouchGuardConfig")?.let { tg ->
                    preferencesRepository.updateEdgeTouchGuardConfig(
                        EdgeTouchGuardConfig(
                            leftEnabled = tg.optBoolean("leftEnabled", true),
                            rightEnabled = tg.optBoolean("rightEnabled", true),
                            stripWidthDp = tg.optDouble("stripWidthDp", 10.0).toFloat(),
                            verticalPositionPercent = tg.optDouble("verticalPositionPercent", 0.55).toFloat(),
                            heightPercent = tg.optDouble("heightPercent", 0.65).toFloat(),
                            showDebugTint = tg.optBoolean("showDebugTint", false),
                            hideInLandscape = tg.optBoolean("hideInLandscape", true),
                        ),
                    )
                }
            }

            root.optJSONArray("gestureBindings")?.let { arr ->
                val rows = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    GestureBindingEntity(
                        side = o.optString("side"),
                        swipeType = o.optString("swipeType"),
                        actionType = o.optString("actionType"),
                        targetPackage = if (o.has("targetPackage")) o.optString("targetPackage") else null,
                        targetLabel = if (o.has("targetLabel")) o.optString("targetLabel") else null,
                    )
                }
                if (rows.isNotEmpty()) database.gestureBindingDao().upsertAll(rows)
            }

            root.optJSONArray("hiddenGestureApps")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pkg = o.optString("packageName")
                    if (pkg.isNotBlank()) {
                        database.hiddenGestureAppDao().insert(HiddenGestureAppEntity(pkg, o.optString("appLabel", pkg)))
                    }
                }
            }

            root.optJSONArray("sidePanelItems")?.let { arr ->
                val dao = database.sidePanelItemDao()
                dao.clearAll()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    dao.insert(
                        SidePanelItemEntity(
                            kind = o.optString("kind"),
                            actionType = if (o.has("actionType")) o.optString("actionType") else null,
                            packageName = if (o.has("packageName")) o.optString("packageName") else null,
                            label = o.optString("label"),
                            sortOrder = o.optInt("sortOrder", i),
                        ),
                    )
                }
            }

            root.optJSONArray("excludedNotificationApps")?.let { arr ->
                val list = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val pkg = o.optString("packageName")
                    if (pkg.isBlank()) null else ExcludedNotificationAppEntity(pkg, o.optString("appLabel", pkg))
                }
                if (list.isNotEmpty()) database.excludedNotificationAppDao().insertAll(list)
            }

            root.optJSONArray("edgeGlowApps")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pkg = o.optString("packageName")
                    if (pkg.isNotBlank()) {
                        database.edgeGlowAppDao().insert(EdgeGlowAppEntity(pkg, o.optString("appLabel", pkg)))
                    }
                }
            }

            root.optJSONArray("soundModeProfiles")?.let { arr ->
                val list = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("id")
                    if (id.isBlank()) return@mapNotNull null
                    SoundModeProfileEntity(
                        id = id,
                        name = o.optString("name", "Custom"),
                        iconKey = o.optString("iconKey", "custom"),
                        mediaPercent = o.optInt("mediaPercent", 50).coerceIn(0, 100),
                        ringPercent = o.optInt("ringPercent", 50).coerceIn(0, 100),
                        notificationPercent = o.optInt("notificationPercent", 50).coerceIn(0, 100),
                        alarmPercent = o.optInt("alarmPercent", 80).coerceIn(0, 100),
                        ringerMode = o.optInt("ringerMode", AudioManager.RINGER_MODE_NORMAL),
                        isBuiltIn = o.optBoolean("isBuiltIn", false),
                        sortOrder = o.optInt("sortOrder", i),
                    )
                }
                if (list.isNotEmpty()) database.soundModeProfileDao().upsertAll(list)
            }

            root.optJSONArray("edgeTouchGuardApps")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pkg = o.optString("packageName")
                    if (pkg.isNotBlank()) {
                        database.edgeTouchGuardAppDao().insert(EdgeTouchGuardAppEntity(pkg, o.optString("appLabel", pkg)))
                    }
                }
            }
            Unit
        }
    }

    companion object {
        const val SCHEMA_VERSION = 1
        private const val MAX_BACKUP_BYTES = 2 * 1024 * 1024 // 2 MB safety cap
    }
}
