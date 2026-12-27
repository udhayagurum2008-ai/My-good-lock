package com.example.core

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.data.preferences.AppPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

data class BackupPreview(
    val exportedAt: Long,
    val appVersion: String,
    val gestureBindingCount: Int,
    val sidePanelItemCount: Int,
    val excludedNotificationAppCount: Int,
    val edgeGlowAppCount: Int,
    val soundModeCount: Int,
    val guardAppCount: Int,
    val payload: BackupPayload,
)

data class BackupRestoreSummary(
    val gestureBindings: Int,
    val hiddenGestureApps: Int,
    val sidePanelItems: Int,
    val excludedNotificationApps: Int,
    val edgeGlowApps: Int,
    val soundModes: Int,
    val guardApps: Int,
    val preferencesUpdated: Boolean,
)

/**
 * Validated local JSON backup & restore over SAF.
 * Intentionally excludes notification_history and phone_log_events so exported files
 * never contain sensitive personal alerts. Uses a Room transaction for atomic restores.
 */
class BackupRestoreManager(
    private val context: Context,
    private val database: AppDatabase,
    private val preferencesRepository: AppPreferencesRepository,
) {
    suspend fun exportToUri(targetUri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = preferencesRepository.preferences.first()
            val encoded = BackupCodec.encode(
                appId = BuildConfig.APPLICATION_ID,
                appVersion = BuildConfig.VERSION_NAME,
                exportedAt = System.currentTimeMillis(),
                prefs = prefs,
                gestureBindings = database.gestureBindingDao().getAll(),
                hiddenGestureApps = database.hiddenGestureAppDao().getAll(),
                sidePanelItems = database.sidePanelItemDao().getAll(),
                excludedNotifs = database.excludedNotificationAppDao().getAll(),
                glowApps = database.edgeGlowAppDao().getAll(),
                soundModes = database.soundModeProfileDao().getAll(),
                guardApps = database.edgeTouchGuardAppDao().getAll(),
            )
            val bytes = encoded.toByteArray(Charsets.UTF_8)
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
                require(raw.size <= BackupCodec.MAX_BACKUP_BYTES) { "Backup file is too large." }
                String(raw, Charsets.UTF_8)
            } ?: error("Could not read selected file.")

            val payload = BackupCodec.decodeAndValidate(
                rawJson = text,
                expectedAppId = BuildConfig.APPLICATION_ID,
            )

            BackupPreview(
                exportedAt = payload.exportedAt,
                appVersion = payload.appVersion,
                gestureBindingCount = payload.gestureBindings.size,
                sidePanelItemCount = payload.sidePanelItems.size,
                excludedNotificationAppCount = payload.excludedNotificationApps.size,
                edgeGlowAppCount = payload.edgeGlowApps.size,
                soundModeCount = payload.soundModeProfiles.size,
                guardAppCount = payload.edgeTouchGuardApps.size,
                payload = payload,
            )
        }
    }

    suspend fun applyBackup(preview: BackupPreview): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val p = preview.payload
            preferencesRepository.setFollowWallpaperAccent(p.followWallpaperAccent)
            preferencesRepository.setNotificationRetentionDays(p.notificationRetentionDays)
            p.gestureConfig?.let { preferencesRepository.updateGestureConfig(it) }
            p.sidePanelConfig?.let { preferencesRepository.updateSidePanelConfig(it) }
            p.edgeGlowConfig?.let { preferencesRepository.updateEdgeGlowConfig(it) }
            p.volumePanelConfig?.let { preferencesRepository.updateVolumePanelConfig(it) }
            p.edgeTouchGuardConfig?.let { preferencesRepository.updateEdgeTouchGuardConfig(it) }

            database.withTransaction {
                if (p.gestureBindings.isNotEmpty()) {
                    database.gestureBindingDao().upsertAll(p.gestureBindings)
                }
                p.hiddenGestureApps.forEach { database.hiddenGestureAppDao().insert(it) }
                if (p.sidePanelItems.isNotEmpty()) {
                    val dao = database.sidePanelItemDao()
                    dao.clearAll()
                    p.sidePanelItems.forEach { dao.insert(it) }
                }
                if (p.excludedNotificationApps.isNotEmpty()) {
                    database.excludedNotificationAppDao().insertAll(p.excludedNotificationApps)
                }
                p.edgeGlowApps.forEach { database.edgeGlowAppDao().insert(it) }
                if (p.soundModeProfiles.isNotEmpty()) {
                    database.soundModeProfileDao().upsertAll(p.soundModeProfiles)
                }
                p.edgeTouchGuardApps.forEach { database.edgeTouchGuardAppDao().insert(it) }
            }

            BackupRestoreSummary(
                gestureBindings = p.gestureBindings.size,
                hiddenGestureApps = p.hiddenGestureApps.size,
                sidePanelItems = p.sidePanelItems.size,
                excludedNotificationApps = p.excludedNotificationApps.size,
                edgeGlowApps = p.edgeGlowApps.size,
                soundModes = p.soundModeProfiles.size,
                guardApps = p.edgeTouchGuardApps.size,
                preferencesUpdated = true,
            )
        }
    }

    companion object {
        const val SCHEMA_VERSION = BackupCodec.SCHEMA_VERSION
    }
}
