package com.example.core

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import com.example.data.local.AppDatabase
import com.example.data.local.ModuleFaultLogEntity
import com.example.data.model.ModuleCatalog
import com.example.data.model.VolumePanelConfig
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.ModuleRepository
import com.example.data.repository.Phase1Repository
import com.example.data.repository.Phase2Repository
import com.example.data.repository.Phase3Repository
import com.example.services.EdgeGlowOverlayController
import com.example.services.EdgeTouchGuardOverlayController
import com.example.services.OverlayWindowManager
import com.example.services.ScreenshotPreviewOverlayController
import com.example.services.VolumePanelOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Lightweight manual dependency container (zero heavy reflection frameworks for budget-phone startup).
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var cachedPaused: Boolean = false

    @Volatile
    private var cachedVolumeEnabled: Boolean = false

    @Volatile
    private var cachedVolumeConfig: VolumePanelConfig = VolumePanelConfig()

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val preferencesRepository: AppPreferencesRepository by lazy {
        AppPreferencesRepository(appContext)
    }
    val deviceCapabilities: DeviceCapabilities by lazy { DeviceCapabilities(appContext) }
    val permissionMonitor: PermissionMonitor by lazy {
        PermissionMonitor(appContext, deviceCapabilities)
    }
    val serviceRegistry: ActiveServiceRegistry by lazy { ActiveServiceRegistry() }
    val appOverlayManager: OverlayWindowManager by lazy {
        OverlayWindowManager(
            context = appContext,
            accessibilityServiceProvider = { serviceRegistry.currentAccessibilityService() },
            onWindowError = { tag, err ->
                AppLog.w("AppOverlay", "Window error on $tag", err)
            },
        )
    }
    val appIconCache: AppIconCache by lazy { AppIconCache(appContext, maxEntries = 48) }
    val safetyNotificationHelper: SafetyNotificationHelper by lazy {
        SafetyNotificationHelper(appContext)
    }
    val screenshotHelper: ScreenshotHelper by lazy { ScreenshotHelper(appContext) }
    val moduleFaultBoundary: ModuleFaultBoundary by lazy {
        ModuleFaultBoundary(
            onRecordFault = { moduleId, errorType, message ->
                database.moduleFaultLogDao().insert(
                    ModuleFaultLogEntity(
                        moduleId = moduleId,
                        errorType = errorType,
                        message = message,
                    ),
                )
                moduleRepository.recordModuleError(moduleId, "$errorType: $message")
                val cutoff = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
                database.moduleFaultLogDao().pruneOlderThan(cutoff)
            },
            onModuleDisabled = { moduleId ->
                when (moduleId) {
                    ModuleCatalog.ID_EDGE_GLOW -> edgeGlowOverlayController.removeGlow()
                    ModuleCatalog.ID_VOLUME_PANEL -> volumePanelOverlayController.hide()
                    ModuleCatalog.ID_EDGE_TOUCH_GUARD -> edgeTouchGuardOverlayController.removeAll()
                    ModuleCatalog.ID_SCREENSHOT_TOOL -> screenshotPreviewOverlayController.hide()
                }
            },
        )
    }
    val edgeGlowOverlayController: EdgeGlowOverlayController by lazy {
        EdgeGlowOverlayController(appContext, appOverlayManager).also { controller ->
            serviceRegistry.registerOverlayCleanup("edge_glow") { controller.removeGlow() }
        }
    }
    val phase3Repository: Phase3Repository by lazy {
        Phase3Repository(
            context = appContext,
            soundModeProfileDao = database.soundModeProfileDao(),
            soundSnapshotDao = database.soundSnapshotDao(),
            edgeTouchGuardAppDao = database.edgeTouchGuardAppDao(),
        )
    }
    val volumePanelOverlayController: VolumePanelOverlayController by lazy {
        VolumePanelOverlayController(
            context = appContext,
            overlayManager = appOverlayManager,
            phase3Repository = phase3Repository,
            onFeedback = { msg ->
                try {
                    Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
                } catch (t: Throwable) {
                    AppLog.w("VolumePanel", "Toast failed: $msg", t)
                }
            },
        ).also { controller ->
            serviceRegistry.registerOverlayCleanup("volume_panel") { controller.hide() }
        }
    }
    val edgeTouchGuardOverlayController: EdgeTouchGuardOverlayController by lazy {
        EdgeTouchGuardOverlayController(appContext, appOverlayManager).also { controller ->
            serviceRegistry.registerOverlayCleanup("edge_touch_guard") { controller.removeAll() }
        }
    }
    val pauseAllManager: PauseAllManager by lazy {
        PauseAllManager(
            context = appContext,
            preferencesRepository = preferencesRepository,
            serviceRegistry = serviceRegistry,
            safetyNotificationHelper = safetyNotificationHelper,
            permissionMonitor = permissionMonitor,
        )
    }
    val systemActionExecutor: SystemActionExecutor by lazy {
        SystemActionExecutor(
            context = appContext,
            serviceRegistry = serviceRegistry,
            pauseAllManager = pauseAllManager,
            onOpenCustomVolumePanel = { openCustomVolumePanelIfReady() },
        )
    }
    val screenshotPreviewOverlayController: ScreenshotPreviewOverlayController by lazy {
        ScreenshotPreviewOverlayController(
            context = appContext,
            overlayManager = appOverlayManager,
            screenshotHelper = screenshotHelper,
            actionExecutor = systemActionExecutor,
        ).also { controller ->
            serviceRegistry.registerOverlayCleanup("screenshot_preview") { controller.hide() }
        }
    }
    val restoreAllManager: RestoreAllManager by lazy {
        RestoreAllManager(
            context = appContext,
            savedSystemSettingDao = database.savedSystemSettingDao(),
            moduleStateDao = database.moduleStateDao(),
            preferencesRepository = preferencesRepository,
            serviceRegistry = serviceRegistry,
            safetyNotificationHelper = safetyNotificationHelper,
            onRevertAudioSnapshot = { phase3Repository.revertSnapshotIfPresent() },
            onTilesNeedRefresh = { pauseAllManager.requestTileRefresh() },
        )
    }
    val moduleRepository: ModuleRepository by lazy {
        ModuleRepository(
            moduleStateDao = database.moduleStateDao(),
            preferencesRepository = preferencesRepository,
            permissionMonitor = permissionMonitor,
            deviceCapabilities = deviceCapabilities,
        )
    }
    val phase1Repository: Phase1Repository by lazy {
        Phase1Repository(
            context = appContext,
            gestureBindingDao = database.gestureBindingDao(),
            hiddenGestureAppDao = database.hiddenGestureAppDao(),
            sidePanelItemDao = database.sidePanelItemDao(),
            screenshotHelper = screenshotHelper,
        )
    }
    val phase2Repository: Phase2Repository by lazy {
        Phase2Repository(
            context = appContext,
            notificationHistoryDao = database.notificationHistoryDao(),
            excludedNotificationAppDao = database.excludedNotificationAppDao(),
            edgeGlowAppDao = database.edgeGlowAppDao(),
            phoneLogDao = database.phoneLogDao(),
        )
    }
    val localQrShareServer: LocalQrShareServer by lazy {
        LocalQrShareServer(appContext).also { server ->
            serviceRegistry.registerOverlayCleanup("qr_share") { server.stop() }
        }
    }
    val mediaCleanerEngine: MediaCleanerEngine by lazy {
        MediaCleanerEngine(appContext)
    }
    val backupRestoreManager: BackupRestoreManager by lazy {
        BackupRestoreManager(
            context = appContext,
            database = database,
            preferencesRepository = preferencesRepository,
        )
    }

    /**
     * Begins lightweight reactive caching of volume-panel readiness & pause state
     * so overlay triggers never call runBlocking on the main thread, and keeps standalone
     * Edge Touch Guard synced when Accessibility is off but SYSTEM_ALERT_WINDOW is granted.
     */
    fun warmUpStateObservers() {
        appScope.launch {
            try {
                combine(
                    preferencesRepository.preferences,
                    database.moduleStateDao().observeAll(),
                ) { prefs, states -> prefs to states }.collect { (prefs, states) ->
                    cachedPaused = prefs.isPaused
                    cachedVolumeConfig = prefs.volumePanelConfig
                    cachedVolumeEnabled = states.firstOrNull {
                        it.moduleId == ModuleCatalog.ID_VOLUME_PANEL
                    }?.enabled == true

                    // Standalone fallback for Edge Touch Guard when Accessibility isn't connected.
                    val guardEnabled = states.firstOrNull {
                        it.moduleId == ModuleCatalog.ID_EDGE_TOUCH_GUARD
                    }?.enabled == true
                    if (serviceRegistry.currentAccessibilityService() == null) {
                        val pm = appContext.getSystemService(PowerManager::class.java)
                        val isScreenOn = pm?.isInteractive == true
                        val overlayGranted = try {
                            Settings.canDrawOverlays(appContext)
                        } catch (t: Throwable) {
                            AppLog.w("AppContainer", "canDrawOverlays check failed", t)
                            false
                        }
                        if (overlayGranted) {
                            edgeTouchGuardOverlayController.updateState(
                                enabled = guardEnabled,
                                isPaused = prefs.isPaused,
                                isScreenOn = isScreenOn,
                                isExcludedApp = false,
                                config = prefs.edgeTouchGuardConfig,
                                useAccessibilityOverlay = false,
                            )
                        } else {
                            edgeTouchGuardOverlayController.removeAll()
                        }
                    }
                }
            } catch (t: Throwable) {
                AppLog.e("AppContainer", "State observer failed", t)
            }
        }
        appScope.launch {
            try {
                pauseAllManager.syncFromStore()
            } catch (t: Throwable) {
                AppLog.e("AppContainer", "syncFromStore failed", t)
            }
        }
    }

    private fun openCustomVolumePanelIfReady(): Boolean {
        val accAttached = serviceRegistry.currentAccessibilityService() != null
        val overlayGranted = try {
            Settings.canDrawOverlays(appContext)
        } catch (t: Throwable) {
            AppLog.w("AppContainer", "canDrawOverlays failed", t)
            false
        }
        if (!accAttached && !overlayGranted) {
            AppLog.w("AppContainer", "openCustomVolumePanelIfReady denied: no overlay permission")
            return false
        }
        if (cachedPaused) {
            AppLog.d("AppContainer", "openCustomVolumePanelIfReady skipped: paused")
            return false
        }
        // Allow explicit launch from Side Panel / Edge Gestures whenever overlay capability exists
        // and not globally paused (even if the user didn't separately flip the Volume Panel toggle).
        volumePanelOverlayController.show(
            config = cachedVolumeConfig,
            useAccessibilityOverlay = accAttached,
        )
        return true
    }
}
