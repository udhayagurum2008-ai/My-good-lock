package com.example.core

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import com.example.data.preferences.AppPreferencesRepository
import com.example.services.PauseAllTileService
import kotlinx.coroutines.flow.first

class PauseAllManager(
    private val context: Context,
    private val preferencesRepository: AppPreferencesRepository,
    private val serviceRegistry: ActiveServiceRegistry,
    private val safetyNotificationHelper: SafetyNotificationHelper,
    private val permissionMonitor: PermissionMonitor,
) {

    suspend fun setPaused(paused: Boolean) {
        preferencesRepository.setPaused(paused)
        if (paused) {
            serviceRegistry.pauseAndClearAll()
        } else {
            serviceRegistry.notifyResumed()
        }
        syncSafetyNotification(isPaused = paused)
        requestTileRefresh()
    }

    suspend fun togglePaused(): Boolean {
        val current = preferencesRepository.preferences.first().isPaused
        val next = !current
        setPaused(next)
        return next
    }

    suspend fun setSafetyNotificationEnabled(enabled: Boolean): Boolean {
        if (enabled && !permissionMonitor.isPostNotificationsGranted()) {
            return false
        }
        preferencesRepository.setSafetyNotificationEnabled(enabled)
        val isPaused = preferencesRepository.preferences.first().isPaused
        if (enabled) {
            safetyNotificationHelper.showOrUpdate(isPaused = isPaused)
        } else {
            safetyNotificationHelper.cancel()
        }
        return true
    }

    suspend fun syncSafetyNotification(isPaused: Boolean? = null) {
        val prefs = preferencesRepository.preferences.first()
        if (!prefs.safetyNotificationEnabled) {
            safetyNotificationHelper.cancel()
            return
        }
        if (permissionMonitor.isPostNotificationsGranted()) {
            safetyNotificationHelper.showOrUpdate(isPaused = isPaused ?: prefs.isPaused)
        }
    }

    fun requestTileRefresh() {
        val tileClasses = listOf(
            PauseAllTileService::class.java,
            com.example.services.SidePanelTileService::class.java,
            com.example.services.SoundModeTileService::class.java,
            com.example.services.ScreenshotTileService::class.java,
            com.example.services.LockScreenTileService::class.java,
        )
        tileClasses.forEach { cls ->
            runCatching {
                TileService.requestListeningState(context, ComponentName(context, cls))
            }
        }
    }
}
