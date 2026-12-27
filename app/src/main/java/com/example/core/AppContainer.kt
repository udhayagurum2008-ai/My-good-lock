package com.example.core

import android.content.Context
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
import com.example.services.ScreenshotPreviewOverlayController
import com.example.services.VolumePanelOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
                // Keep log table bounded (30 days)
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
        EdgeGlowOverlayController(appContext).also { controller ->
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
            phase3Repository = phase3Repository,
            onFeedback = { msg ->
                runCatching { Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show() }
            },
        ).also { controller ->
            serviceRegistry.registerOverlayCleanup("volume_panel") { controller.hide() }
        }
    }
    val edgeTouchGuardOverlayController: EdgeTouchGuardOverlayController by lazy {
        EdgeTouchGuardOverlayController(appContext).also { controller ->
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
     * so overlay triggers never call runBlocking on the main thread.
     */
    fun warmUpStateObservers() {
        appScope.launch {
            runCatching {
                preferencesRepository.preferences.collect { prefs ->
                    cachedPaused = prefs.isPaused
                    cachedVolumeConfig = prefs.volumePanelConfig
                }
            }
        }
        appScope.launch {
            runCatching {
                database.moduleStateDao().observeAll().collect { states ->
                    cachedVolumeEnabled = states.firstOrNull {
                        it.moduleId == ModuleCatalog.ID_VOLUME_PANEL
                    }?.enabled == true
                }
            }
        }
        appScope.launch {
            runCatching { pauseAllManager.syncFromStore() }
        }
    }

    private fun openCustomVolumePanelIfReady(): Boolean {
        val accAttached = serviceRegistry.currentAccessibilityService() != null
        val overlayGranted = runCatching { Settings.canDrawOverlays(appContext) }.getOrDefault(false)
        if (!accAttached && !overlayGranted) return false
        if (cachedPaused || !cachedVolumeEnabled) {
            // Double-check asynchronously only if cache might be cold
            appScope.launch {
                val prefs = preferencesRepository.preferences.first()
                val mod = database.moduleStateDao().getById(ModuleCatalog.ID_VOLUME_PANEL)
                cachedPaused = prefs.isPaused
                cachedVolumeConfig = prefs.volumePanelConfig
                cachedVolumeEnabled = mod?.enabled == true
                if (!prefs.isPaused && mod?.enabled == true) {
                    volumePanelOverlayController.show(
                        config = prefs.volumePanelConfig,
                        useAccessibilityOverlay = accAttached,
                    )
                }
            }
            return false
        }
        volumePanelOverlayController.show(
            config = cachedVolumeConfig,
            useAccessibilityOverlay = accAttached,
        )
        return true
    }
}
