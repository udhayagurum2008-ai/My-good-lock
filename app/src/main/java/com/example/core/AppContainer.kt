package com.example.core

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.widget.Toast
import com.example.data.local.AppDatabase
import com.example.data.local.ModuleFaultLogEntity
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.EdgeTouchGuardConfig
import com.example.data.model.ModuleCatalog
import com.example.data.model.SidePanelConfig
import com.example.data.model.VolumePanelConfig
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.ModuleRepository
import com.example.data.repository.Phase1Repository
import com.example.data.repository.Phase2Repository
import com.example.data.repository.Phase3Repository
import com.example.services.EdgeGlowOverlayController
import com.example.services.EdgeTouchGuardOverlayController
import com.example.services.OverlayHostService
import com.example.services.OverlayWindowManager
import com.example.services.ScreenshotPreviewOverlayController
import com.example.services.SidePanelOverlayController
import com.example.services.VolumePanelOverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Lightweight manual dependency container (zero heavy reflection frameworks for budget-phone startup).
 * Owns the single shared [SidePanelOverlayController], [VolumePanelOverlayController],
 * [EdgeTouchGuardOverlayController], and [EdgeGlowOverlayController] so overlays run
 * independently inside [OverlayHostService] even if Accessibility unbinds after an APK update.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var cachedPaused: Boolean = false

    @Volatile
    private var cachedSidePanelEnabled: Boolean = false

    @Volatile
    private var cachedSidePanelConfig: SidePanelConfig = SidePanelConfig()

    @Volatile
    private var cachedSidePanelItems: List<SidePanelItemEntity> = emptyList()

    @Volatile
    private var cachedGuardEnabled: Boolean = false

    @Volatile
    private var cachedGuardConfig: EdgeTouchGuardConfig = EdgeTouchGuardConfig()

    @Volatile
    private var cachedGuardExcludedPackages: Set<String> = emptySet()

    @Volatile
    private var cachedVolumeConfig: VolumePanelConfig = VolumePanelConfig()

    @Volatile
    private var cachedForegroundPackage: String? = null

    @Volatile
    private var cachedIsLandscape: Boolean = false

    @Volatile
    private var cachedScreenOn: Boolean = true

    @Volatile
    private var isSidePanelOpenOrOpening: Boolean = false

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
                if (tag == SidePanelOverlayController.TAG_TAB || tag == SidePanelOverlayController.TAG_PANEL) {
                    sidePanelOverlayController.reportHostError(err.message ?: "Overlay error on $tag")
                }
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
                    ModuleCatalog.ID_SIDE_PANEL -> sidePanelOverlayController.removeAll()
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
            onFeedback = { msg -> showToast(msg) },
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
            onPauseStateChanged = { paused ->
                cachedPaused = paused
                if (paused) {
                    sidePanelOverlayController.removeAll()
                    edgeTouchGuardOverlayController.removeAll()
                } else {
                    syncIndependentOverlays()
                }
                OverlayHostService.syncHostService(appContext, this, isPaused = paused)
            },
        )
    }
    val systemActionExecutor: SystemActionExecutor by lazy {
        SystemActionExecutor(
            context = appContext,
            serviceRegistry = serviceRegistry,
            pauseAllManager = pauseAllManager,
            onOpenCustomVolumePanel = { openCustomVolumePanelIfReady() },
            onOpenSidePanel = { openSidePanelNow(bypassEnabledCheck = false) },
        )
    }
    val sidePanelOverlayController: SidePanelOverlayController by lazy {
        SidePanelOverlayController(
            context = appContext,
            overlayManager = appOverlayManager,
            actionExecutor = systemActionExecutor,
            iconCache = appIconCache,
            scope = appScope,
            onFeedback = { msg -> showToast(msg) },
            onPanelVisibilityChanged = { open ->
                isSidePanelOpenOrOpening = open
                syncEdgeTouchGuardOnly()
                serviceRegistry.currentAccessibilityService()?.onSidePanelVisibilityChanged(open)
            },
        ).also { controller ->
            serviceRegistry.registerOverlayCleanup("side_panel") { controller.removeAll() }
        }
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

    fun needsOverlayHostService(): Boolean = cachedSidePanelEnabled || cachedGuardEnabled

    fun isSidePanelOpen(): Boolean = isSidePanelOpenOrOpening

    fun warmUpStateObservers() {
        cachedScreenOn = readInteractiveScreenOn()
        // Touch singleton so cleanup hooks are registered immediately on process start.
        sidePanelOverlayController

        appScope.launch {
            try {
                phase1Repository.seedDefaultSidePanelToolsIfEmpty()
                phase1Repository.ensureDefaultBindingsIfEmpty()
            } catch (t: Throwable) {
                AppLog.w("AppContainer", "Initial seed failed", t)
            }
        }

        appScope.launch {
            try {
                combine(
                    preferencesRepository.preferences,
                    database.moduleStateDao().observeAll(),
                    phase1Repository.sidePanelItems,
                    phase3Repository.guardExcludedApps,
                ) { prefs, states, panelItems, guardExcluded ->
                    val map = states.associateBy { it.moduleId }
                    ObservedState(
                        isPaused = prefs.isPaused,
                        sidePanelEnabled = map[ModuleCatalog.ID_SIDE_PANEL]?.enabled == true,
                        sidePanelConfig = prefs.sidePanelConfig,
                        sidePanelItems = panelItems,
                        guardEnabled = map[ModuleCatalog.ID_EDGE_TOUCH_GUARD]?.enabled == true,
                        guardConfig = prefs.edgeTouchGuardConfig,
                        guardExcluded = guardExcluded.map { it.packageName }.toSet(),
                        volumeConfig = prefs.volumePanelConfig,
                    )
                }.collect { obs ->
                    cachedPaused = obs.isPaused
                    cachedSidePanelEnabled = obs.sidePanelEnabled
                    cachedSidePanelConfig = obs.sidePanelConfig
                    cachedSidePanelItems = obs.sidePanelItems
                    cachedGuardEnabled = obs.guardEnabled
                    cachedGuardConfig = obs.guardConfig
                    cachedGuardExcludedPackages = obs.guardExcluded
                    cachedVolumeConfig = obs.volumeConfig

                    OverlayHostService.syncHostService(appContext, this@AppContainer, isPaused = obs.isPaused)
                    syncIndependentOverlays()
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

    fun syncAfterResume() {
        permissionMonitor.refresh()
        cachedScreenOn = readInteractiveScreenOn()
        OverlayHostService.syncHostService(appContext, this, isPaused = cachedPaused)
        syncIndependentOverlays()
    }

    fun onScreenStateChanged(isScreenOn: Boolean) {
        cachedScreenOn = isScreenOn
        if (!isScreenOn) {
            volumePanelOverlayController.hide()
            screenshotPreviewOverlayController.hide()
            edgeGlowOverlayController.removeGlow()
        }
        syncIndependentOverlays()
    }

    fun onForegroundAppChanged(packageName: String?, isLandscape: Boolean) {
        cachedForegroundPackage = packageName
        cachedIsLandscape = isLandscape
        syncEdgeTouchGuardOnly()
    }

    fun syncIndependentOverlays() {
        val screenOn = readInteractiveScreenOn() && cachedScreenOn
        moduleFaultBoundary.runGuarded(ModuleCatalog.ID_SIDE_PANEL) {
            sidePanelOverlayController.updateState(
                enabled = cachedSidePanelEnabled,
                isPaused = cachedPaused,
                isScreenOn = screenOn,
                config = cachedSidePanelConfig,
                items = cachedSidePanelItems,
            )
        }
        syncEdgeTouchGuardOnly()
    }

    private fun syncEdgeTouchGuardOnly() {
        val screenOn = readInteractiveScreenOn() && cachedScreenOn
        val accAttached = serviceRegistry.currentAccessibilityService() != null
        val pkg = cachedForegroundPackage
        val excluded = pkg != null && cachedGuardExcludedPackages.contains(pkg)
        val useAcc = !OverlayHostService.safeCanDrawOverlays(appContext) && accAttached
        moduleFaultBoundary.runGuarded(ModuleCatalog.ID_EDGE_TOUCH_GUARD) {
            edgeTouchGuardOverlayController.updateState(
                enabled = cachedGuardEnabled,
                isPaused = cachedPaused,
                isScreenOn = screenOn,
                isExcludedApp = excluded,
                isSuppressedBySidePanel = isSidePanelOpenOrOpening,
                config = cachedGuardConfig,
                useAccessibilityOverlay = useAcc,
            )
        }
    }

    fun openSidePanelNow(bypassEnabledCheck: Boolean = false): Boolean {
        val canAttach = appOverlayManager.canAttachAnyOverlay()
        if (!canAttach) {
            sidePanelOverlayController.reportHostError("Missing Display over other apps / Accessibility permission.")
            showToast("Grant Display over other apps or Accessibility first.")
            return false
        }
        if (cachedPaused) {
            showToast("Resume Pause all first.")
            return false
        }
        moduleFaultBoundary.runGuarded(ModuleCatalog.ID_SIDE_PANEL) {
            sidePanelOverlayController.openPanel(bypassEnabledCheck = bypassEnabledCheck)
        }
        return true
    }

    private fun openCustomVolumePanelIfReady(): Boolean {
        val canAttach = appOverlayManager.canAttachAnyOverlay()
        if (!canAttach) {
            AppLog.w("AppContainer", "openCustomVolumePanelIfReady denied: no overlay permission")
            return false
        }
        if (cachedPaused) {
            AppLog.d("AppContainer", "openCustomVolumePanelIfReady skipped: paused")
            return false
        }
        val useAcc = !OverlayHostService.safeCanDrawOverlays(appContext) &&
            serviceRegistry.currentAccessibilityService() != null
        volumePanelOverlayController.show(
            config = cachedVolumeConfig,
            useAccessibilityOverlay = useAcc,
        )
        return true
    }

    private fun readInteractiveScreenOn(): Boolean {
        return try {
            val pm = appContext.getSystemService(PowerManager::class.java)
            val km = appContext.getSystemService(KeyguardManager::class.java)
            (pm?.isInteractive == true) && (km?.isKeyguardLocked != true)
        } catch (t: Throwable) {
            AppLog.w("AppContainer", "readInteractiveScreenOn failed", t)
            true
        }
    }

    private fun showToast(message: String) {
        appScope.launch(Dispatchers.Main.immediate) {
            try {
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                AppLog.w("AppContainer", "Toast failed: $message", t)
            }
        }
    }

    private data class ObservedState(
        val isPaused: Boolean,
        val sidePanelEnabled: Boolean,
        val sidePanelConfig: SidePanelConfig,
        val sidePanelItems: List<SidePanelItemEntity>,
        val guardEnabled: Boolean,
        val guardConfig: EdgeTouchGuardConfig,
        val guardExcluded: Set<String>,
        val volumeConfig: VolumePanelConfig,
    )
}
