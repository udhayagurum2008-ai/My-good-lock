package com.example.services

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import android.view.Surface
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.example.MyGoodLockApp
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.EdgeTouchGuardConfig
import com.example.data.model.GestureBinding
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.ModuleCatalog
import com.example.data.model.SidePanelConfig
import com.example.data.model.SwipeType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Single shared Accessibility Service for all My Good Lock modules.
 * Strict privacy guarantees:
 * - canRetrieveWindowContent = false (configured in accessibility_service_config.xml)
 * - Never reads window text, passwords, OTPs, or PIN entry.
 * - Uses TYPE_WINDOW_STATE_CHANGED packageName ONLY to hide edge gestures in user-chosen apps/games.
 * - Removes all overlays immediately when Pause all is enabled or screen turns off. Zero wake locks.
 */
class MyGoodLockAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var edgeGesturesController: EdgeGesturesOverlayController? = null
    private var sidePanelController: SidePanelOverlayController? = null

    @Volatile
    private var isGloballyPaused: Boolean = true

    @Volatile
    private var isScreenOn: Boolean = false

    @Volatile
    private var currentForegroundPackage: String? = null

    private var lastEdgeEnabled: Boolean = false
    private var lastSidePanelEnabled: Boolean = false
    private var lastGuardEnabled: Boolean = false
    private var lastGestureConfig: GestureConfig = GestureConfig()
    private var lastSidePanelConfig: SidePanelConfig = SidePanelConfig()
    private var lastGuardConfig: EdgeTouchGuardConfig = EdgeTouchGuardConfig()
    private var lastBindings: Map<Pair<GestureSide, SwipeType>, GestureBinding> = emptyMap()
    private var lastHiddenPackages: Set<String> = emptySet()
    private var lastGuardExcludedPackages: Set<String> = emptySet()
    private var lastSidePanelItems: List<SidePanelItemEntity> = emptyList()

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val container = (application as? MyGoodLockApp)?.container
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    container?.volumePanelOverlayController?.hide()
                    container?.screenshotPreviewOverlayController?.hide()
                    container?.edgeGlowOverlayController?.removeGlow()
                    refreshOverlays()
                }
                Intent.ACTION_SCREEN_ON -> {
                    val keyguard = getSystemService(KeyguardManager::class.java)
                    if (keyguard?.isKeyguardLocked != true) {
                        isScreenOn = true
                        refreshOverlays()
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    isScreenOn = true
                    refreshOverlays()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val app = application as? MyGoodLockApp ?: return
        val container = app.container

        val powerManager = getSystemService(PowerManager::class.java)
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        isScreenOn = (powerManager?.isInteractive == true) && (keyguardManager?.isKeyguardLocked != true)

        edgeGesturesController = EdgeGesturesOverlayController(
            service = this,
            actionExecutor = container.systemActionExecutor,
            onFeedback = { msg -> showToast(msg) },
        )
        sidePanelController = SidePanelOverlayController(
            service = this,
            actionExecutor = container.systemActionExecutor,
            iconCache = container.appIconCache,
            scope = serviceScope,
            onFeedback = { msg -> showToast(msg) },
        )

        container.serviceRegistry.attachAccessibility(this)
        container.serviceRegistry.registerOverlayCleanup("edge_gestures") {
            edgeGesturesController?.removeAll()
        }
        container.serviceRegistry.registerOverlayCleanup("side_panel") {
            sidePanelController?.removeAll()
        }
        // Touch preview controller so its cleanup hook is registered immediately
        container.screenshotPreviewOverlayController
        container.permissionMonitor.refresh()

        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, filter)
            }
        }

        container.moduleFaultBoundary.launchGuarded(
            moduleId = ModuleCatalog.ID_ACCESSIBILITY_CORE,
            scope = serviceScope,
        ) {
            container.phase1Repository.ensureDefaultBindingsIfEmpty()
            container.phase1Repository.seedDefaultSidePanelToolsIfEmpty()

            val baseFlow = combine(
                container.preferencesRepository.preferences,
                container.database.moduleStateDao().observeAll(),
                container.phase1Repository.gestureBindings,
                container.phase1Repository.hiddenApps,
                container.phase1Repository.sidePanelItems,
            ) { prefs, moduleStates, bindings, hiddenApps, sidePanelItems ->
                val stateMap = moduleStates.associateBy { it.moduleId }
                Snapshot(
                    isPaused = prefs.isPaused,
                    edgeEnabled = stateMap[ModuleCatalog.ID_EDGE_GESTURES]?.enabled == true,
                    sidePanelEnabled = stateMap[ModuleCatalog.ID_SIDE_PANEL]?.enabled == true,
                    guardEnabled = stateMap[ModuleCatalog.ID_EDGE_TOUCH_GUARD]?.enabled == true,
                    gestureConfig = prefs.gestureConfig,
                    sidePanelConfig = prefs.sidePanelConfig,
                    guardConfig = prefs.edgeTouchGuardConfig,
                    bindings = bindings,
                    hiddenPackages = hiddenApps.map { it.packageName }.toSet(),
                    guardExcludedPackages = emptySet(),
                    sidePanelItems = sidePanelItems,
                )
            }

            combine(baseFlow, container.phase3Repository.guardExcludedApps) { snap, guardExcluded ->
                snap.copy(guardExcludedPackages = guardExcluded.map { it.packageName }.toSet())
            }.collect { snap ->
                isGloballyPaused = snap.isPaused
                lastEdgeEnabled = snap.edgeEnabled
                lastSidePanelEnabled = snap.sidePanelEnabled
                lastGuardEnabled = snap.guardEnabled
                lastGestureConfig = snap.gestureConfig
                lastSidePanelConfig = snap.sidePanelConfig
                lastGuardConfig = snap.guardConfig
                lastBindings = snap.bindings
                lastHiddenPackages = snap.hiddenPackages
                lastGuardExcludedPackages = snap.guardExcludedPackages
                lastSidePanelItems = snap.sidePanelItems
                refreshOverlays()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshOverlays()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (isGloballyPaused || event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            if (pkg != currentForegroundPackage) {
                currentForegroundPackage = pkg
                refreshOverlays()
            }
        }
    }

    override fun onInterrupt() {
        clearAllOverlays()
    }

    fun onGlobalPauseChanged(paused: Boolean) {
        isGloballyPaused = paused
        if (paused) {
            clearAllOverlays()
        } else {
            refreshOverlays()
        }
    }

    private fun clearAllOverlays() {
        val container = (application as? MyGoodLockApp)?.container
        runCatching { edgeGesturesController?.removeAll() }
        runCatching { sidePanelController?.removeAll() }
        runCatching { container?.edgeTouchGuardOverlayController?.removeAll() }
        runCatching { container?.volumePanelOverlayController?.hide() }
        runCatching { container?.screenshotPreviewOverlayController?.hide() }
    }

    private fun refreshOverlays() {
        val container = (application as? MyGoodLockApp)?.container ?: return
        val pkg = currentForegroundPackage
        val isLandscape = isDeviceLandscape()

        container.moduleFaultBoundary.runGuarded(ModuleCatalog.ID_EDGE_GESTURES) {
            val hiddenByUser = pkg != null && lastHiddenPackages.contains(pkg)
            val hiddenByGame = lastGestureConfig.hideInGames &&
                ((pkg != null && container.phase1Repository.isGamePackage(pkg)) || isLandscape)

            edgeGesturesController?.updateState(
                enabled = lastEdgeEnabled,
                isPaused = isGloballyPaused,
                isScreenOn = isScreenOn,
                isHiddenForForegroundApp = hiddenByUser || hiddenByGame,
                config = lastGestureConfig,
                bindings = lastBindings,
            )
        }

        container.moduleFaultBoundary.runGuarded(ModuleCatalog.ID_SIDE_PANEL) {
            sidePanelController?.updateState(
                enabled = lastSidePanelEnabled,
                isPaused = isGloballyPaused,
                isScreenOn = isScreenOn,
                config = lastSidePanelConfig,
                items = lastSidePanelItems,
            )
        }

        container.moduleFaultBoundary.runGuarded(ModuleCatalog.ID_EDGE_TOUCH_GUARD) {
            val guardExcluded = pkg != null && lastGuardExcludedPackages.contains(pkg)
            container.edgeTouchGuardOverlayController.updateState(
                enabled = lastGuardEnabled,
                isPaused = isGloballyPaused,
                isScreenOn = isScreenOn,
                isExcludedApp = guardExcluded,
                config = lastGuardConfig,
                useAccessibilityOverlay = true,
            )
        }
    }

    fun openSidePanelNow() {
        if (isGloballyPaused) return
        val container = (application as? MyGoodLockApp)?.container ?: return
        container.moduleFaultBoundary.runGuarded(ModuleCatalog.ID_SIDE_PANEL) {
            sidePanelController?.openPanel()
        }
    }

    /**
     * Captures a screenshot via AccessibilityService.takeScreenshot (API 30+),
     * immediately copies HardwareBuffer -> software ARGB_8888, closes the buffer in finally,
     * saves PNG to Pictures/MyGoodLock via MediaStore, recycles temp bitmaps, and shows
     * the 5-second translucent floating preview card with Share / Crop / Delete.
     */
    fun captureScreenshot(
        showFloatingPreview: Boolean = true,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (isGloballyPaused) {
            onError("My Good Lock is paused.")
            return
        }
        val app = application as? MyGoodLockApp ?: run {
            onError("Service is not ready yet.")
            return
        }

        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val hardwareBuffer = screenshot.hardwareBuffer
                    val colorSpace = screenshot.colorSpace
                    val softwareBitmap = try {
                        var hwBitmap: Bitmap? = null
                        try {
                            hwBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                            hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        } finally {
                            hwBitmap?.recycle()
                        }
                    } catch (_: Throwable) {
                        null
                    } finally {
                        runCatching { hardwareBuffer.close() }
                    }

                    if (softwareBitmap == null) {
                        onError("Could not read screenshot image.")
                        return
                    }

                    app.container.moduleFaultBoundary.launchGuarded(
                        moduleId = ModuleCatalog.ID_SCREENSHOT_TOOL,
                        scope = serviceScope,
                        dispatcher = Dispatchers.IO,
                    ) {
                        var thumb: Bitmap? = null
                        val saved = try {
                            if (showFloatingPreview) {
                                val maxSide = 220f
                                val ratio = (maxSide / maxOf(softwareBitmap.width, softwareBitmap.height).coerceAtLeast(1))
                                    .coerceAtMost(1f)
                                val tw = (softwareBitmap.width * ratio).roundToInt().coerceAtLeast(1)
                                val th = (softwareBitmap.height * ratio).roundToInt().coerceAtLeast(1)
                                thumb = runCatching {
                                    Bitmap.createScaledBitmap(softwareBitmap, tw, th, true)
                                }.getOrNull()
                            }
                            app.container.screenshotHelper.saveBitmap(softwareBitmap)
                        } finally {
                            softwareBitmap.recycle()
                        }

                        withContext(Dispatchers.Main.immediate) {
                            if (saved != null) {
                                if (showFloatingPreview && !isGloballyPaused && isScreenOn) {
                                    app.container.screenshotPreviewOverlayController.show(
                                        saved = saved,
                                        thumbnail = thumb,
                                        useAccessibilityOverlay = true,
                                    )
                                } else {
                                    thumb?.recycle()
                                }
                                onSuccess(saved.displayName)
                            } else {
                                thumb?.recycle()
                                onError("Could not save screenshot to Pictures/MyGoodLock.")
                            }
                        }
                    }
                }

                override fun onFailure(errorCode: Int) {
                    val reason = when (errorCode) {
                        ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "Please wait a moment between screenshots."
                        ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "Accessibility service needs to be turned on."
                        ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> "Display is not available for capture."
                        ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> "This screen blocks screenshots (secure window)."
                        else -> "Screenshot failed (code $errorCode)."
                    }
                    onError(reason)
                }
            },
        )
    }

    private fun isDeviceLandscape(): Boolean {
        val dm = getSystemService(DisplayManager::class.java)
        val rotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        return rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
    }

    private fun showToast(message: String) {
        runCatching {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        clearAllOverlays()
        val app = application as? MyGoodLockApp
        app?.container?.serviceRegistry?.unregisterOverlayCleanup("edge_gestures")
        app?.container?.serviceRegistry?.unregisterOverlayCleanup("side_panel")
        app?.container?.serviceRegistry?.detachAccessibility()
        app?.container?.systemActionExecutor?.release()
        app?.container?.appIconCache?.clear()
        app?.container?.permissionMonitor?.refresh()
        serviceScope.cancel()
        super.onDestroy()
    }

    private data class Snapshot(
        val isPaused: Boolean,
        val edgeEnabled: Boolean,
        val sidePanelEnabled: Boolean,
        val guardEnabled: Boolean,
        val gestureConfig: GestureConfig,
        val sidePanelConfig: SidePanelConfig,
        val guardConfig: EdgeTouchGuardConfig,
        val bindings: Map<Pair<GestureSide, SwipeType>, GestureBinding>,
        val hiddenPackages: Set<String>,
        val guardExcludedPackages: Set<String>,
        val sidePanelItems: List<SidePanelItemEntity>,
    )
}
