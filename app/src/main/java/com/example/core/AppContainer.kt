package com.example.core

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.ModuleRepository
import com.example.data.repository.Phase1Repository
import com.example.data.repository.Phase2Repository
import com.example.data.repository.Phase3Repository
import com.example.services.EdgeGlowOverlayController
import com.example.services.EdgeTouchGuardOverlayController
import com.example.services.VolumePanelOverlayController
import android.provider.Settings
import android.widget.Toast
import com.example.data.model.ModuleCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Lightweight manual dependency container (no Hilt overhead on budget phones).
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val preferencesRepository: AppPreferencesRepository by lazy {
        AppPreferencesRepository(appContext)
    }
    val deviceCapabilities: DeviceCapabilities by lazy { DeviceCapabilities(appContext) }
    val permissionMonitor: PermissionMonitor by lazy {
        PermissionMonitor(appContext, deviceCapabilities)
    }
    val serviceRegistry: ActiveServiceRegistry by lazy { ActiveServiceRegistry() }
    val safetyNotificationHelper: SafetyNotificationHelper by lazy {
        SafetyNotificationHelper(appContext)
    }
    val screenshotHelper: ScreenshotHelper by lazy { ScreenshotHelper(appContext) }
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
    val restoreAllManager: RestoreAllManager by lazy {
        RestoreAllManager(
            context = appContext,
            savedSystemSettingDao = database.savedSystemSettingDao(),
            moduleStateDao = database.moduleStateDao(),
            preferencesRepository = preferencesRepository,
            serviceRegistry = serviceRegistry,
            safetyNotificationHelper = safetyNotificationHelper,
            onRevertAudioSnapshot = { phase3Repository.revertSnapshotIfPresent() },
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

    private fun openCustomVolumePanelIfReady(): Boolean {
        val accAttached = serviceRegistry.currentAccessibilityService() != null
        val overlayGranted = runCatching { Settings.canDrawOverlays(appContext) }.getOrDefault(false)
        if (!accAttached && !overlayGranted) return false
        val ready = runCatching {
            runBlocking {
                val prefs = preferencesRepository.preferences.first()
                val mod = database.moduleStateDao().getById(ModuleCatalog.ID_VOLUME_PANEL)
                if (prefs.isPaused || mod?.enabled != true) return@runBlocking false
                volumePanelOverlayController.show(
                    config = prefs.volumePanelConfig,
                    useAccessibilityOverlay = accAttached,
                )
                true
            }
        }.getOrDefault(false)
        return ready
    }
}
