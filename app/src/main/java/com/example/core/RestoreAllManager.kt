package com.example.core

import android.content.Context
import android.provider.Settings
import com.example.data.local.ModuleStateDao
import com.example.data.local.SavedSystemSettingDao
import com.example.data.local.SavedSystemSettingEntity
import com.example.data.preferences.AppPreferencesRepository
import kotlinx.coroutines.flow.Flow

data class RestoreSummary(
    val restoredSystemSettings: Int,
    val failedSystemSettings: Int,
    val modulesTurnedOff: Boolean,
)

/**
 * Golden Rule 4: Before changing any system setting, save the old value.
 * Provides "Restore all" to revert every saved system setting and turn off all modules.
 */
class RestoreAllManager(
    private val context: Context,
    private val savedSystemSettingDao: SavedSystemSettingDao,
    private val moduleStateDao: ModuleStateDao,
    private val preferencesRepository: AppPreferencesRepository,
    private val serviceRegistry: ActiveServiceRegistry,
    private val safetyNotificationHelper: SafetyNotificationHelper,
    private val onRevertAudioSnapshot: (suspend () -> Boolean)? = null,
) {
    val savedSettingsCount: Flow<Int> = savedSystemSettingDao.observeCount()

    /**
     * Captures the original value of a Settings.{System,Secure,Global} key
     * if it has not already been backed up.
     */
    suspend fun saveOriginalIfAbsent(
        namespace: String,
        key: String,
        savedByModule: String,
    ) {
        val resolver = context.contentResolver
        val currentValue: String? = runCatching {
            when (namespace) {
                NAMESPACE_SYSTEM -> Settings.System.getString(resolver, key)
                NAMESPACE_SECURE -> Settings.Secure.getString(resolver, key)
                NAMESPACE_GLOBAL -> Settings.Global.getString(resolver, key)
                else -> null
            }
        }.getOrNull()

        savedSystemSettingDao.insertIfAbsent(
            SavedSystemSettingEntity(
                settingNamespace = namespace,
                settingKey = key,
                originalValue = currentValue,
                isNullOriginal = currentValue == null,
                savedByModule = savedByModule,
            ),
        )
    }

    suspend fun restoreAll(): RestoreSummary {
        val resolver = context.contentResolver
        val entries = savedSystemSettingDao.getAll()
        var restored = 0
        var failed = 0

        for (entry in entries) {
            val ok = runCatching {
                val targetValue = if (entry.isNullOriginal) null else entry.originalValue
                when (entry.settingNamespace) {
                    NAMESPACE_SYSTEM -> Settings.System.putString(resolver, entry.settingKey, targetValue)
                    NAMESPACE_SECURE -> Settings.Secure.putString(resolver, entry.settingKey, targetValue)
                    NAMESPACE_GLOBAL -> Settings.Global.putString(resolver, entry.settingKey, targetValue)
                    else -> false
                }
            }.getOrDefault(false)

            if (ok) {
                restored++
                savedSystemSettingDao.deleteEntry(entry.settingNamespace, entry.settingKey)
            } else {
                failed++
            }
        }

        // Revert saved Sound Modes audio snapshot if one is active
        val audioReverted = runCatching { onRevertAudioSnapshot?.invoke() ?: false }.getOrDefault(false)
        if (audioReverted) {
            restored++
        }

        // Stop overlays/hooks and turn off all modules
        serviceRegistry.pauseAndClearAll()
        moduleStateDao.disableAll()
        preferencesRepository.setSafetyNotificationEnabled(false)
        preferencesRepository.recordRestoreTimestamp()
        safetyNotificationHelper.cancel()

        return RestoreSummary(
            restoredSystemSettings = restored,
            failedSystemSettings = failed,
            modulesTurnedOff = true,
        )
    }

    companion object {
        const val NAMESPACE_SYSTEM = "system"
        const val NAMESPACE_SECURE = "secure"
        const val NAMESPACE_GLOBAL = "global"
    }
}
