package com.example.core

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import com.example.data.preferences.AppPreferencesRepository
import com.example.services.LockScreenTileService
import com.example.services.PauseAllTileService
import com.example.services.ScreenshotTileService
import com.example.services.SidePanelTileService
import com.example.services.SoundModeTileService
import com.example.services.TorchTileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

class PauseAllManager(
    private val context: Context?,
    private val preferencesRepository: AppPreferencesRepository?,
    private val serviceRegistry: ActiveServiceRegistry,
    private val safetyNotificationHelper: SafetyNotificationHelper?,
    private val permissionMonitor: PermissionMonitor?,
    private val onPersistPaused: (suspend (Boolean) -> Unit)? = null,
    private val onReadPaused: (suspend () -> Boolean)? = null,
    private val onRefreshTiles: (() -> Unit)? = null,
    private val onPauseStateChanged: ((Boolean) -> Unit)? = null,
) {
    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    suspend fun syncFromStore(): Boolean {
        val paused = onReadPaused?.invoke()
            ?: preferencesRepository?.preferences?.first()?.isPaused
            ?: false
        _isPaused.value = paused
        if (paused) {
            serviceRegistry.pauseAndClearAll()
        }
        return paused
    }

    suspend fun setPaused(paused: Boolean) {
        _isPaused.value = paused
        // Detach overlays synchronously FIRST so screen clears instantaneously
        if (paused) {
            serviceRegistry.pauseAndClearAll()
        }
        if (onPersistPaused != null) {
            onPersistPaused.invoke(paused)
        } else {
            preferencesRepository?.setPaused(paused)
        }
        if (!paused) {
            serviceRegistry.notifyResumed()
        }
        onPauseStateChanged?.invoke(paused)
        syncSafetyNotification(isPaused = paused)
        requestTileRefresh()
    }

    suspend fun togglePaused(): Boolean {
        val current = onReadPaused?.invoke()
            ?: preferencesRepository?.preferences?.first()?.isPaused
            ?: _isPaused.value
        val next = !current
        setPaused(next)
        return next
    }

    suspend fun setSafetyNotificationEnabled(enabled: Boolean): Boolean {
        if (enabled && permissionMonitor?.isPostNotificationsGranted() != true) {
            return false
        }
        preferencesRepository?.setSafetyNotificationEnabled(enabled)
        val paused = preferencesRepository?.preferences?.first()?.isPaused ?: _isPaused.value
        if (enabled) {
            safetyNotificationHelper?.showOrUpdate(isPaused = paused)
        } else {
            safetyNotificationHelper?.cancel()
        }
        return true
    }

    suspend fun syncSafetyNotification(isPaused: Boolean? = null) {
        val prefs = preferencesRepository?.preferences?.first() ?: return
        if (!prefs.safetyNotificationEnabled) {
            safetyNotificationHelper?.cancel()
            return
        }
        if (permissionMonitor?.isPostNotificationsGranted() == true) {
            safetyNotificationHelper?.showOrUpdate(isPaused = isPaused ?: prefs.isPaused)
        }
    }

    fun requestTileRefresh() {
        if (onRefreshTiles != null) {
            onRefreshTiles.invoke()
            return
        }
        val ctx = context ?: return
        val tileClasses = listOf(
            PauseAllTileService::class.java,
            TorchTileService::class.java,
            SidePanelTileService::class.java,
            SoundModeTileService::class.java,
            ScreenshotTileService::class.java,
            LockScreenTileService::class.java,
        )
        tileClasses.forEach { cls ->
            try {
                TileService.requestListeningState(ctx, ComponentName(ctx, cls))
            } catch (t: Throwable) {
                AppLog.w("PauseAllManager", "requestListeningState failed for ${cls.simpleName}", t)
            }
        }
    }
}
