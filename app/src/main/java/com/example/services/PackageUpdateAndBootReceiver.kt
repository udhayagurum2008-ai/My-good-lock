package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MyGoodLockApp
import com.example.core.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Auto-recovers Quick Settings tiles, Pause All state, and independent OverlayHostService
 * after sideloaded APK updates (MY_PACKAGE_REPLACED) and phone restarts (BOOT_COMPLETED).
 */
class PackageUpdateAndBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_MY_PACKAGE_REPLACED && action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val app = context.applicationContext as? MyGoodLockApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                val container = app.container
                container.permissionMonitor.refresh()
                val paused = container.pauseAllManager.syncFromStore()
                container.pauseAllManager.syncSafetyNotification(isPaused = paused)
                container.pauseAllManager.requestTileRefresh()
                OverlayHostService.syncHostService(context.applicationContext, container, isPaused = paused)
                container.syncIndependentOverlays()
            } catch (t: Throwable) {
                AppLog.e("BootUpdateReceiver", "Recovery failed for action=$action", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
