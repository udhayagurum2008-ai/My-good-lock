package com.example.data.repository

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.example.data.local.EdgeTouchGuardAppDao
import com.example.data.local.EdgeTouchGuardAppEntity
import com.example.data.local.SoundModeProfileDao
import com.example.data.local.SoundModeProfileEntity
import com.example.data.local.SoundSnapshotDao
import com.example.data.local.SoundSnapshotEntity
import com.example.data.model.InstalledAppInfo
import com.example.data.model.LiveAudioLevels
import com.example.data.model.SoundModeIconKeys
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import kotlin.math.roundToInt

sealed class SoundModeApplyResult {
    data class Applied(val profileName: String, val silentSkippedNoDnd: Boolean = false) : SoundModeApplyResult()
    data class Error(val message: String) : SoundModeApplyResult()
}

class Phase3Repository(
    private val context: Context,
    private val soundModeProfileDao: SoundModeProfileDao,
    private val soundSnapshotDao: SoundSnapshotDao,
    private val edgeTouchGuardAppDao: EdgeTouchGuardAppDao,
) {
    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val notificationManager: NotificationManager? =
        context.getSystemService(NotificationManager::class.java)

    val profiles: Flow<List<SoundModeProfileEntity>> = soundModeProfileDao.observeAll()
    val activeSnapshot: Flow<SoundSnapshotEntity?> = soundSnapshotDao.observeSnapshot()
    val guardExcludedApps: Flow<List<EdgeTouchGuardAppEntity>> = edgeTouchGuardAppDao.observeAll()

    fun readLiveAudioLevels(): LiveAudioLevels {
        val am = audioManager ?: return LiveAudioLevels()
        return runCatching {
            LiveAudioLevels(
                media = am.getStreamVolume(AudioManager.STREAM_MUSIC),
                mediaMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
                ring = am.getStreamVolume(AudioManager.STREAM_RING),
                ringMax = am.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1),
                notification = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION),
                notificationMax = am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION).coerceAtLeast(1),
                alarm = am.getStreamVolume(AudioManager.STREAM_ALARM),
                alarmMax = am.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1),
                ringerMode = am.ringerMode,
            )
        }.getOrDefault(LiveAudioLevels())
    }

    /**
     * Checks NotificationManager.isNotificationPolicyAccessGranted BEFORE adjusting
     * DND-protected Ring/Notification streams to/from 0 or Silent mode.
     * Returns false if DND policy access is required but missing.
     */
    fun setStreamVolume(streamType: Int, value: Int): Boolean {
        val am = audioManager ?: return false
        val max = runCatching { am.getStreamMaxVolume(streamType) }.getOrDefault(15)
        val clamped = value.coerceIn(0, max)
        val isDndProtectedStream = streamType == AudioManager.STREAM_RING ||
            streamType == AudioManager.STREAM_NOTIFICATION
        if (isDndProtectedStream && !isDndGranted()) {
            val currentRinger = runCatching { am.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)
            if (clamped == 0 || currentRinger == AudioManager.RINGER_MODE_SILENT) {
                return false
            }
        }
        return runCatching {
            am.setStreamVolume(streamType, clamped, 0)
            true
        }.getOrDefault(false)
    }

    fun isDndGranted(): Boolean {
        return runCatching { notificationManager?.isNotificationPolicyAccessGranted == true }
            .getOrDefault(false)
    }

    fun setRingerModeSafe(mode: Int): Boolean {
        val am = audioManager ?: return false
        if (mode == AudioManager.RINGER_MODE_SILENT && !isDndGranted()) {
            return false
        }
        return runCatching {
            am.ringerMode = mode
            true
        }.getOrDefault(false)
    }

    suspend fun ensureDefaultProfilesIfEmpty() {
        if (soundModeProfileDao.getAll().isNotEmpty()) return
        soundModeProfileDao.upsertAll(defaultProfiles())
    }

    suspend fun resetBuiltInProfiles() {
        soundModeProfileDao.upsertAll(defaultProfiles())
    }

    suspend fun saveProfile(
        existingId: String?,
        name: String,
        iconKey: String,
        mediaPercent: Int,
        ringPercent: Int,
        notificationPercent: Int,
        alarmPercent: Int,
        ringerMode: Int,
        isBuiltIn: Boolean,
        sortOrder: Int,
    ) {
        val id = existingId ?: "custom_${UUID.randomUUID().toString().take(8)}"
        soundModeProfileDao.upsert(
            SoundModeProfileEntity(
                id = id,
                name = name.trim().ifBlank { "Custom" },
                iconKey = iconKey,
                mediaPercent = mediaPercent.coerceIn(0, 100),
                ringPercent = ringPercent.coerceIn(0, 100),
                notificationPercent = notificationPercent.coerceIn(0, 100),
                alarmPercent = alarmPercent.coerceIn(0, 100),
                ringerMode = ringerMode,
                isBuiltIn = isBuiltIn,
                sortOrder = sortOrder,
            ),
        )
    }

    suspend fun deleteCustomProfile(id: String) {
        soundModeProfileDao.deleteCustom(id)
        val snap = soundSnapshotDao.getSnapshot()
        if (snap?.appliedModeId == id) {
            soundSnapshotDao.clear()
        }
    }

    suspend fun applySoundMode(profile: SoundModeProfileEntity): SoundModeApplyResult {
        val am = audioManager ?: return SoundModeApplyResult.Error("Audio service unavailable on this phone.")

        // Snapshot original levels before first profile switch
        val existing = soundSnapshotDao.getSnapshot()
        if (existing == null) {
            val current = readLiveAudioLevels()
            soundSnapshotDao.save(
                SoundSnapshotEntity(
                    id = 1,
                    mediaVolume = current.media,
                    ringVolume = current.ring,
                    notificationVolume = current.notification,
                    alarmVolume = current.alarm,
                    ringerMode = current.ringerMode,
                    appliedModeId = profile.id,
                ),
            )
        } else {
            soundSnapshotDao.save(existing.copy(appliedModeId = profile.id))
        }

        val dndGranted = isDndGranted()
        var silentSkipped = false
        val targetRinger = profile.ringerMode
        if (targetRinger == AudioManager.RINGER_MODE_SILENT && !dndGranted) {
            silentSkipped = true
            runCatching { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
        } else {
            runCatching { am.ringerMode = targetRinger }
        }

        runCatching {
            setStreamPercent(am, AudioManager.STREAM_MUSIC, profile.mediaPercent)
            setStreamPercent(am, AudioManager.STREAM_ALARM, profile.alarmPercent)
            if (dndGranted || (targetRinger == AudioManager.RINGER_MODE_NORMAL &&
                    profile.ringPercent > 0 && profile.notificationPercent > 0)
            ) {
                setStreamPercent(am, AudioManager.STREAM_RING, profile.ringPercent)
                setStreamPercent(am, AudioManager.STREAM_NOTIFICATION, profile.notificationPercent)
            } else if (!dndGranted && (profile.ringPercent == 0 || profile.notificationPercent == 0)) {
                silentSkipped = true
            }
        }.onFailure { err ->
            return SoundModeApplyResult.Error(err.message ?: "Could not update volume levels.")
        }

        return SoundModeApplyResult.Applied(
            profileName = profile.name,
            silentSkippedNoDnd = silentSkipped,
        )
    }

    suspend fun revertSnapshotIfPresent(): Boolean {
        val snap = soundSnapshotDao.getSnapshot() ?: return false
        val am = audioManager ?: return false
        val dndGranted = isDndGranted()
        runCatching {
            if (snap.ringerMode != AudioManager.RINGER_MODE_SILENT || dndGranted) {
                am.ringerMode = snap.ringerMode
            } else {
                am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            }
            am.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                snap.mediaVolume.coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)),
                0,
            )
            am.setStreamVolume(
                AudioManager.STREAM_ALARM,
                snap.alarmVolume.coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_ALARM)),
                0,
            )
            if (dndGranted || snap.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                if (snap.ringVolume > 0 || dndGranted) {
                    am.setStreamVolume(
                        AudioManager.STREAM_RING,
                        snap.ringVolume.coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_RING)),
                        0,
                    )
                }
                if (snap.notificationVolume > 0 || dndGranted) {
                    am.setStreamVolume(
                        AudioManager.STREAM_NOTIFICATION,
                        snap.notificationVolume.coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)),
                        0,
                    )
                }
            }
        }
        soundSnapshotDao.clear()
        return true
    }

    suspend fun toggleGuardExcludedApp(app: InstalledAppInfo, exclude: Boolean) {
        if (exclude) {
            edgeTouchGuardAppDao.insert(EdgeTouchGuardAppEntity(app.packageName, app.label))
        } else {
            edgeTouchGuardAppDao.delete(app.packageName)
        }
    }

    suspend fun removeGuardExcludedApp(packageName: String) {
        edgeTouchGuardAppDao.delete(packageName)
    }

    private fun setStreamPercent(am: AudioManager, streamType: Int, percent: Int) {
        val max = am.getStreamMaxVolume(streamType)
        val target = ((max * percent.coerceIn(0, 100)) / 100f).roundToInt().coerceIn(0, max)
        am.setStreamVolume(streamType, target, 0)
    }

    private fun defaultProfiles(): List<SoundModeProfileEntity> = listOf(
        SoundModeProfileEntity(
            id = "class",
            name = "Class",
            iconKey = SoundModeIconKeys.CLASS,
            mediaPercent = 0,
            ringPercent = 0,
            notificationPercent = 0,
            alarmPercent = 60,
            ringerMode = AudioManager.RINGER_MODE_VIBRATE,
            isBuiltIn = true,
            sortOrder = 0,
        ),
        SoundModeProfileEntity(
            id = "home",
            name = "Home",
            iconKey = SoundModeIconKeys.HOME,
            mediaPercent = 60,
            ringPercent = 75,
            notificationPercent = 65,
            alarmPercent = 85,
            ringerMode = AudioManager.RINGER_MODE_NORMAL,
            isBuiltIn = true,
            sortOrder = 1,
        ),
        SoundModeProfileEntity(
            id = "sleep",
            name = "Sleep",
            iconKey = SoundModeIconKeys.SLEEP,
            mediaPercent = 0,
            ringPercent = 0,
            notificationPercent = 0,
            alarmPercent = 90,
            ringerMode = AudioManager.RINGER_MODE_SILENT,
            isBuiltIn = true,
            sortOrder = 2,
        ),
    )
}
