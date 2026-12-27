package com.example.services

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat
import com.example.MyGoodLockApp
import com.example.data.model.EdgeGlowConfig
import com.example.data.model.ModuleCatalog
import com.example.data.model.PhoneLogEventTypes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Single shared Notification Listener Service for Phase 2 modules
 * (Notification History, Edge Glow, Phone Log).
 * Zero polling, zero wake locks, respects Pause all and per-module switches.
 */
class MyGoodLockNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var isGloballyPaused: Boolean = true

    @Volatile
    private var historyEnabled: Boolean = false

    @Volatile
    private var edgeGlowEnabled: Boolean = false

    @Volatile
    private var phoneLogEnabled: Boolean = false

    @Volatile
    private var retentionDays: Int = 30

    @Volatile
    private var edgeGlowConfig: EdgeGlowConfig = EdgeGlowConfig()

    @Volatile
    private var excludedPackages: Set<String> = emptySet()

    @Volatile
    private var edgeGlowAllowedPackages: Set<String> = emptySet()

    private var receiverRegistered: Boolean = false

    private val phoneLogReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val app = application as? MyGoodLockApp ?: return
            if (isGloballyPaused) return

            if (action == Intent.ACTION_SCREEN_OFF) {
                app.container.edgeGlowOverlayController.removeGlow()
            }

            if (!phoneLogEnabled) return

            val (eventType, summary) = when (action) {
                Intent.ACTION_SCREEN_ON -> PhoneLogEventTypes.SCREEN_ON to "Screen turned on"
                Intent.ACTION_SCREEN_OFF -> PhoneLogEventTypes.SCREEN_OFF to "Screen turned off"
                Intent.ACTION_USER_PRESENT -> PhoneLogEventTypes.USER_PRESENT to "Device unlocked"
                Intent.ACTION_POWER_CONNECTED -> PhoneLogEventTypes.CHARGER_CONNECTED to "Charger plugged in"
                Intent.ACTION_POWER_DISCONNECTED -> PhoneLogEventTypes.CHARGER_DISCONNECTED to "Charger unplugged"
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)
                    val label = when (mode) {
                        AudioManager.RINGER_MODE_SILENT -> "Silent"
                        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                        AudioManager.RINGER_MODE_NORMAL -> "Sound"
                        else -> "Updated"
                    }
                    PhoneLogEventTypes.RINGER_CHANGED to "Ringer set to $label"
                }
                else -> return
            }

            serviceScope.launch {
                runCatching {
                    app.container.phase2Repository.recordPhoneEvent(
                        eventType = eventType,
                        summary = summary,
                    )
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val app = application as? MyGoodLockApp ?: return
        app.container.serviceRegistry.attachNotificationListener(this)
        app.container.permissionMonitor.refresh()
        // Touch lazy controller so its Pause all cleanup hook is registered immediately
        app.container.edgeGlowOverlayController

        serviceScope.launch {
            combine(
                app.container.preferencesRepository.preferences,
                app.container.database.moduleStateDao().observeAll(),
                app.container.phase2Repository.excludedApps,
                app.container.phase2Repository.edgeGlowApps,
            ) { prefs, moduleStates, excluded, glowApps ->
                val enabledMap = moduleStates.associate { it.moduleId to it.enabled }
                Snapshot(
                    isPaused = prefs.isPaused,
                    retentionDays = prefs.notificationRetentionDays,
                    edgeGlowConfig = prefs.edgeGlowConfig,
                    historyEnabled = enabledMap[ModuleCatalog.ID_NOTIFICATION_HISTORY] == true,
                    edgeGlowEnabled = enabledMap[ModuleCatalog.ID_EDGE_GLOW] == true,
                    phoneLogEnabled = enabledMap[ModuleCatalog.ID_PHONE_LOG] == true,
                    excluded = excluded.map { it.packageName }.toSet(),
                    glowApps = glowApps.map { it.packageName }.toSet(),
                )
            }.collect { snap ->
                isGloballyPaused = snap.isPaused
                retentionDays = snap.retentionDays
                edgeGlowConfig = snap.edgeGlowConfig
                historyEnabled = snap.historyEnabled
                edgeGlowEnabled = snap.edgeGlowEnabled
                phoneLogEnabled = snap.phoneLogEnabled
                excludedPackages = snap.excluded
                edgeGlowAllowedPackages = snap.glowApps

                if (snap.isPaused || !snap.edgeGlowEnabled) {
                    app.container.edgeGlowOverlayController.removeGlow()
                }
                syncPhoneLogReceiver(shouldRegister = !snap.isPaused && snap.phoneLogEnabled)
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (isGloballyPaused || sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val notification = sbn.notification ?: return

        // Skip ongoing status/progress spam and group summary shells
        if (sbn.isOngoing) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val app = application as? MyGoodLockApp ?: return
        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val plainText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = bigText.ifEmpty { plainText }
        if (title.isEmpty() && body.isEmpty()) return

        val isExcluded = excludedPackages.contains(pkg)
        val postTime = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val key = sbn.key ?: "$pkg:${sbn.id}:$postTime"

        // 1. Notification History (skip excluded apps strictly)
        if (historyEnabled && !isExcluded) {
            serviceScope.launch {
                runCatching {
                    app.container.phase2Repository.recordNotification(
                        notificationKey = key,
                        packageName = pkg,
                        title = title.ifEmpty { app.container.phase2Repository.resolveAppLabel(pkg) },
                        text = body,
                        postedAt = postTime,
                        retentionDays = retentionDays,
                    )
                }.onFailure { err ->
                    runCatching {
                        app.container.moduleRepository.recordModuleError(
                            ModuleCatalog.ID_NOTIFICATION_HISTORY,
                            err.message ?: "Notification capture failed",
                        )
                    }
                }
            }
        }

        // 2. Phone Log (stores app name only — never logs message body)
        if (phoneLogEnabled) {
            serviceScope.launch {
                runCatching {
                    val label = app.container.phase2Repository.resolveAppLabel(pkg)
                    app.container.phase2Repository.recordPhoneEvent(
                        eventType = PhoneLogEventTypes.NOTIFICATION,
                        summary = "Notification from $label",
                        packageName = pkg,
                        appLabel = label,
                    )
                }
            }
        }

        // 3. Edge Glow (screen-on only; never wakes screen)
        if (edgeGlowEnabled && !isExcluded) {
            val powerManager = getSystemService(PowerManager::class.java)
            if (powerManager?.isInteractive != true) return

            val config = edgeGlowConfig
            if (config.onlySelectedApps && !edgeGlowAllowedPackages.contains(pkg)) return

            val useAccessibilityOverlay = app.container.serviceRegistry.currentAccessibilityService() != null
            if (!useAccessibilityOverlay && !Settings.canDrawOverlays(this)) return

            serviceScope.launch {
                runCatching {
                    val resolvedColor = if (config.autoMatchAppIcon) {
                        app.container.phase2Repository.extractDominantIconColor(pkg)
                            ?: config.colorHex.toInt()
                    } else {
                        config.colorHex.toInt()
                    }
                    if (!isGloballyPaused && edgeGlowEnabled) {
                        app.container.edgeGlowOverlayController.triggerGlow(
                            config = config,
                            colorInt = resolvedColor,
                            useAccessibilityOverlay = useAccessibilityOverlay,
                        )
                    }
                }
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (isGloballyPaused || !historyEnabled || sbn == null) return
        val key = sbn.key ?: return
        val app = application as? MyGoodLockApp ?: return
        serviceScope.launch {
            runCatching {
                app.container.phase2Repository.markNotificationDismissed(key)
            }
        }
    }

    fun onGlobalPauseChanged(paused: Boolean) {
        isGloballyPaused = paused
        val app = application as? MyGoodLockApp
        if (paused) {
            app?.container?.edgeGlowOverlayController?.removeGlow()
            syncPhoneLogReceiver(shouldRegister = false)
        } else {
            syncPhoneLogReceiver(shouldRegister = phoneLogEnabled)
        }
    }

    private fun syncPhoneLogReceiver(shouldRegister: Boolean) {
        if (shouldRegister && !receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            }
            val registered = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.registerReceiver(
                        this,
                        phoneLogReceiver,
                        filter,
                        ContextCompat.RECEIVER_NOT_EXPORTED,
                    )
                } else {
                    registerReceiver(phoneLogReceiver, filter)
                }
                true
            }.getOrDefault(false)
            receiverRegistered = registered
        } else if (!shouldRegister && receiverRegistered) {
            runCatching { unregisterReceiver(phoneLogReceiver) }
            receiverRegistered = false
        }
    }

    override fun onListenerDisconnected() {
        syncPhoneLogReceiver(shouldRegister = false)
        val app = application as? MyGoodLockApp
        app?.container?.edgeGlowOverlayController?.removeGlow()
        app?.container?.serviceRegistry?.detachNotificationListener()
        app?.container?.permissionMonitor?.refresh()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        syncPhoneLogReceiver(shouldRegister = false)
        val app = application as? MyGoodLockApp
        app?.container?.edgeGlowOverlayController?.removeGlow()
        app?.container?.serviceRegistry?.detachNotificationListener()
        serviceScope.cancel()
        super.onDestroy()
    }

    private data class Snapshot(
        val isPaused: Boolean,
        val retentionDays: Int,
        val edgeGlowConfig: EdgeGlowConfig,
        val historyEnabled: Boolean,
        val edgeGlowEnabled: Boolean,
        val phoneLogEnabled: Boolean,
        val excluded: Set<String>,
        val glowApps: Set<String>,
    )
}
