package com.example.services

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.MyGoodLockApp
import com.example.core.AppContainer
import com.example.core.AppLog
import com.example.core.SafetyNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Lightweight independent overlay host service (foregroundServiceType="specialUse").
 *
 * Keeps user-enabled Quick-Access Side Panel and Edge Touch Guard overlays alive even when
 * a sideloaded APK update unbinds AccessibilityService on One UI / Android 17.
 * Reuses the single low-importance SafetyNotificationHelper ("Pause all") notification.
 */
class OverlayHostService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val container = (application as? MyGoodLockApp)?.container ?: return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    container.onScreenStateChanged(isScreenOn = false)
                }
                Intent.ACTION_SCREEN_ON -> {
                    val keyguard = getSystemService(KeyguardManager::class.java)
                    if (keyguard?.isKeyguardLocked != true) {
                        container.onScreenStateChanged(isScreenOn = true)
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    container.onScreenStateChanged(isScreenOn = true)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as? MyGoodLockApp ?: run {
            stopSelf()
            return
        }
        registerScreenReceiver()
        promoteToForeground(app.container, isPaused = app.container.pauseAllManager.isPaused.value)
        updateScreenInteractiveState(app.container)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? MyGoodLockApp ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        val container = app.container

        serviceScope.launch {
            val prefs = container.preferencesRepository.preferences.first()
            val needsHost = container.needsOverlayHostService()
            val overlayGranted = safeCanDrawOverlays(this@OverlayHostService)

            if (prefs.isPaused || !overlayGranted || !needsHost) {
                container.syncIndependentOverlays()
                stopSelfCleanly(container, keepSafetyNotification = prefs.safetyNotificationEnabled)
                return@launch
            }

            promoteToForeground(container, isPaused = false)
            updateScreenInteractiveState(container)
            container.syncIndependentOverlays()
        }

        return START_STICKY
    }

    private fun promoteToForeground(container: AppContainer, isPaused: Boolean) {
        val notification = container.safetyNotificationHelper.buildNotification(isPaused)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    SafetyNotificationHelper.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(SafetyNotificationHelper.NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            AppLog.w("OverlayHostService", "startForeground failed", t)
            container.sidePanelOverlayController.reportHostError(
                t.message ?: "Foreground overlay host could not start.",
            )
            stopSelf()
        }
    }

    private fun stopSelfCleanly(container: AppContainer, keepSafetyNotification: Boolean) {
        try {
            if (keepSafetyNotification) {
                stopForeground(STOP_FOREGROUND_DETACH)
                container.safetyNotificationHelper.showOrUpdate(
                    isPaused = container.pauseAllManager.isPaused.value,
                )
            } else {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        } catch (t: Throwable) {
            AppLog.w("OverlayHostService", "stopForeground failed", t)
        }
        stopSelf()
    }

    private fun updateScreenInteractiveState(container: AppContainer) {
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        val screenOn = (pm?.isInteractive == true) && (km?.isKeyguardLocked != true)
        container.onScreenStateChanged(screenOn)
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        screenReceiverRegistered = try {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            true
        } catch (t: Throwable) {
            AppLog.w("OverlayHostService", "registerScreenReceiver failed", t)
            false
        }
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        try {
            unregisterReceiver(screenReceiver)
        } catch (t: Throwable) {
            AppLog.w("OverlayHostService", "unregisterScreenReceiver failed", t)
        }
        screenReceiverRegistered = false
    }

    override fun onDestroy() {
        unregisterScreenReceiver()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun safeCanDrawOverlays(context: Context): Boolean {
            return try {
                Settings.canDrawOverlays(context)
            } catch (t: Throwable) {
                AppLog.w("OverlayHostService", "canDrawOverlays check failed", t)
                false
            }
        }

        /**
         * Starts or stops OverlayHostService based on live pause state, overlay permission,
         * and whether any independent overlay module (Side Panel / Edge Touch Guard) is enabled.
         */
        fun syncHostService(context: Context, container: AppContainer, isPaused: Boolean) {
            val shouldRun = !isPaused && safeCanDrawOverlays(context) && container.needsOverlayHostService()
            val intent = Intent(context, OverlayHostService::class.java)
            if (shouldRun) {
                try {
                    ContextCompat.startForegroundService(context, intent)
                } catch (t: Throwable) {
                    AppLog.w("OverlayHostService", "startForegroundService blocked/failed", t)
                }
            } else {
                try {
                    context.stopService(intent)
                } catch (t: Throwable) {
                    AppLog.w("OverlayHostService", "stopService failed", t)
                }
            }
        }
    }
}
