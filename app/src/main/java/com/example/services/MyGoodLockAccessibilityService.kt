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
import android.os.PowerManager
import android.view.Display
import android.view.Surface
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.MyGoodLockApp
import com.example.core.AppLog
import com.example.data.model.GestureBinding
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.ModuleCatalog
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
 * Single shared Accessibility Service (canRetrieveWindowContent = false).
 *
 * Powers Edge Gestures, Accessibility Screenshot capture (HardwareBuffer copy+close on IO),
 * global actions (Back/Home/Recents/Notifications/Quick Settings/Lock Screen), and
 * foreground-app / screen-off awareness.
 *
 * Side Panel and Edge Touch Guard are owned by AppContainer + OverlayHostService so they
 * never vanish when a sideloaded APK update unbinds AccessibilityService.
 */
class MyGoodLockAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var serviceOverlayManager: OverlayWindowManager? = null
    private var edgeGesturesController: EdgeGesturesOverlayController? = null
    private var screenReceiverRegistered: Boolean = false
    private var isShutDown: Boolean = false

    @Volatile
    private var isGloballyPaused: Boolean = true

    @Volatile
    private var isScreenOn: Boolean = false

    @Volatile
    private var currentForegroundPackage: String? = null

    private var lastEdgeEnabled: Boolean = false
    private var lastGestureConfig: GestureConfig = GestureConfig()
    private var lastBindings: Map<Pair<GestureSide, SwipeType>, GestureBinding> = emptyMap()
    private var lastHiddenPackages: Set<String> = emptySet()

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val container = (application as? MyGoodLockApp)?.container
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    container?.onScreenStateChanged(isScreenOn = false)
                    refreshEdgeGestures()
                }
                Intent.ACTION_SCREEN_ON -> {
                    val keyguard = getSystemService(KeyguardManager::class.java)
                    if (keyguard?.isKeyguardLocked != true) {
                        isScreenOn = true
                        container?.onScreenStateChanged(isScreenOn = true)
                        refreshEdgeGestures()
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    isScreenOn = true
                    container?.onScreenStateChanged(isScreenOn = true)
                    refreshEdgeGestures()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isShutDown = false
        val app = application as? MyGoodLockApp ?: return
        val container = app.container

        val powerManager = getSystemService(PowerManager::class.java)
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        isScreenOn = (powerManager?.isInteractive == true) && (keyguardManager?.isKeyguardLocked != true)

        val overlayMgr = OverlayWindowManager(
            context = this,
            onWindowError = { tag, error ->
                AppLog.w("AccessibilityOverlay", "Overlay error on $tag", error)
            },
        )
        serviceOverlayManager = overlayMgr

        edgeGesturesController = EdgeGesturesOverlayController(
            service = this,
            overlayManager = overlayMgr,
            actionExecutor = container.systemActionExecutor,
            onFeedback = { msg -> showToast(msg) },
        )

        container.serviceRegistry.attachAccessibility(this)
        container.serviceRegistry.registerOverlayCleanup("edge_gestures") {
            edgeGesturesController?.removeAll()
        }
        // Touch preview & independent overlays so cleanup hooks stay registered.
        container.screenshotPreviewOverlayController
        container.permissionMonitor.refresh()
        container.onScreenStateChanged(isScreenOn)

        registerScreenReceiverIfNeeded()

        container.moduleFaultBoundary.launchGuarded(
            moduleId = ModuleCatalog.ID_ACCESSIBILITY_CORE,
            scope = serviceScope,
        ) {
            container.phase1Repository.ensureDefaultBindingsIfEmpty()

            combine(
                container.preferencesRepository.preferences,
                container.database.moduleStateDao().observeAll(),
                container.phase1Repository.gestureBindings,
                container.phase1Repository.hiddenApps,
            ) { prefs, moduleStates, bindings, hiddenApps ->
                val stateMap = moduleStates.associateBy { it.moduleId }
                Snapshot(
                    isPaused = prefs.isPaused,
                    edgeEnabled = stateMap[ModuleCatalog.ID_EDGE_GESTURES]?.enabled == true,
                    gestureConfig = prefs.gestureConfig,
                    bindings = bindings,
                    hiddenPackages = hiddenApps.map { it.packageName }.toSet(),
                )
            }.collect { snap ->
                isGloballyPaused = snap.isPaused
                lastEdgeEnabled = snap.edgeEnabled
                lastGestureConfig = snap.gestureConfig
                lastBindings = snap.bindings
                lastHiddenPackages = snap.hiddenPackages
                refreshEdgeGestures()
            }
        }
    }

    private fun registerScreenReceiverIfNeeded() {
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
            AppLog.e("AccessibilityService", "Failed to register screenReceiver", t)
            false
        }
    }

    private fun unregisterScreenReceiverIfNeeded() {
        if (!screenReceiverRegistered) return
        try {
            unregisterReceiver(screenReceiver)
        } catch (t: Throwable) {
            AppLog.w("AccessibilityService", "unregister screenReceiver failed", t)
        }
        screenReceiverRegistered = false
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val container = (application as? MyGoodLockApp)?.container
        container?.onForegroundAppChanged(currentForegroundPackage, isDeviceLandscape())
        refreshEdgeGestures()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (isGloballyPaused || event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            if (pkg == packageName || pkg == "com.android.systemui" || pkg == "android") {
                return
            }
            if (pkg != currentForegroundPackage) {
                currentForegroundPackage = pkg
                val container = (application as? MyGoodLockApp)?.container
                container?.onForegroundAppChanged(pkg, isDeviceLandscape())
                refreshEdgeGestures()
            }
        }
    }

    override fun onInterrupt() {
        edgeGesturesController?.removeAll()
        val container = (application as? MyGoodLockApp)?.container
        container?.volumePanelOverlayController?.hide()
        container?.screenshotPreviewOverlayController?.hide()
    }

    fun onGlobalPauseChanged(paused: Boolean) {
        isGloballyPaused = paused
        if (paused) {
            edgeGesturesController?.removeAll()
        } else {
            refreshEdgeGestures()
        }
    }

    fun onSidePanelVisibilityChanged(open: Boolean) {
        if (open) {
            edgeGesturesController?.removeAll()
        } else {
            refreshEdgeGestures()
        }
    }

    private fun refreshEdgeGestures() {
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
                isSuppressedBySidePanel = container.isSidePanelOpen(),
                config = lastGestureConfig,
                bindings = lastBindings,
            )
        }
    }

    fun openSidePanelNow() {
        val container = (application as? MyGoodLockApp)?.container ?: return
        container.openSidePanelNow(bypassEnabledCheck = false)
    }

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

                    app.container.moduleFaultBoundary.launchGuarded(
                        moduleId = ModuleCatalog.ID_SCREENSHOT_TOOL,
                        scope = serviceScope,
                        dispatcher = Dispatchers.IO,
                    ) {
                        val softwareBitmap = try {
                            var hwBitmap: Bitmap? = null
                            try {
                                hwBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                                hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            } finally {
                                hwBitmap?.recycle()
                            }
                        } catch (t: Throwable) {
                            AppLog.e("Screenshot", "Failed wrapping/copying HardwareBuffer", t)
                            null
                        } finally {
                            try {
                                hardwareBuffer.close()
                            } catch (t: Throwable) {
                                AppLog.w("Screenshot", "hardwareBuffer.close() failed", t)
                            }
                        }

                        if (softwareBitmap == null) {
                            withContext(Dispatchers.Main.immediate) {
                                onError("Could not read screenshot image.")
                            }
                            return@launchGuarded
                        }

                        var thumb: Bitmap? = null
                        val saved = try {
                            if (showFloatingPreview) {
                                val maxSide = 220f
                                val ratio = (maxSide / maxOf(softwareBitmap.width, softwareBitmap.height).coerceAtLeast(1))
                                    .coerceAtMost(1f)
                                val tw = (softwareBitmap.width * ratio).roundToInt().coerceAtLeast(1)
                                val th = (softwareBitmap.height * ratio).roundToInt().coerceAtLeast(1)
                                thumb = try {
                                    Bitmap.createScaledBitmap(softwareBitmap, tw, th, true)
                                } catch (t: Throwable) {
                                    AppLog.w("Screenshot", "Thumbnail scaling failed", t)
                                    null
                                }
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
                                        useAccessibilityOverlay = !OverlayHostService.safeCanDrawOverlays(this@MyGoodLockAccessibilityService),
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
                    AppLog.w("Screenshot", "takeScreenshot failed code=$errorCode ($reason)")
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
        serviceScope.launch(Dispatchers.Main.immediate) {
            try {
                Toast.makeText(this@MyGoodLockAccessibilityService, message, Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                AppLog.w("AccessibilityService", "Toast failed: $message", t)
            }
        }
    }

    private fun shutDownResources() {
        if (isShutDown) return
        isShutDown = true
        unregisterScreenReceiverIfNeeded()
        edgeGesturesController?.removeAll()
        serviceOverlayManager?.removeAllWithPrefix("")
        val app = application as? MyGoodLockApp
        app?.container?.serviceRegistry?.unregisterOverlayCleanup("edge_gestures")
        app?.container?.serviceRegistry?.detachAccessibility()
        app?.container?.systemActionExecutor?.release()
        app?.container?.appIconCache?.clear()
        app?.container?.permissionMonitor?.refresh()
        app?.container?.syncIndependentOverlays()
        serviceScope.cancel()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutDownResources()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutDownResources()
        super.onDestroy()
    }

    private data class Snapshot(
        val isPaused: Boolean,
        val edgeEnabled: Boolean,
        val gestureConfig: GestureConfig,
        val bindings: Map<Pair<GestureSide, SwipeType>, GestureBinding>,
        val hiddenPackages: Set<String>,
    )
}
