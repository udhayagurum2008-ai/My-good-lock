package com.example.core

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.example.MainActivity
import com.example.data.model.QuickActionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Executes phone actions safely from edge gestures or the Side Panel.
 * Uses Android 16/17 compliant BAL ActivityOptions (MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
 * and guards every call against missing hardware or restricted permissions.
 */
class SystemActionExecutor(
    private val context: Context,
    private val serviceRegistry: ActiveServiceRegistry,
    private val pauseAllManager: PauseAllManager,
    private val onOpenCustomVolumePanel: (() -> Boolean)? = null,
) {
    private val executorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val cameraManager: CameraManager? =
        context.getSystemService(CameraManager::class.java)
    private val audioManager: AudioManager? =
        context.getSystemService(AudioManager::class.java)

    @Volatile
    private var torchEnabled: Boolean = false

    private val torchCameraId: String? by lazy {
        runCatching {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
    }

    private var callbackRegistered = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                torchEnabled = enabled
            }
        }
    }

    private fun ensureTorchCallback() {
        if (callbackRegistered) return
        val id = torchCameraId ?: return
        runCatching {
            cameraManager?.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
            callbackRegistered = true
        }
        if (id.isEmpty()) return
    }

    fun execute(
        action: QuickActionType,
        targetPackage: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val accessibility = serviceRegistry.currentAccessibilityService()
        return when (action) {
            QuickActionType.NONE -> false
            QuickActionType.BACK -> performGlobal(accessibility, AccessibilityService.GLOBAL_ACTION_BACK, onFeedback)
            QuickActionType.HOME -> performGlobal(accessibility, AccessibilityService.GLOBAL_ACTION_HOME, onFeedback)
            QuickActionType.RECENTS -> performGlobal(accessibility, AccessibilityService.GLOBAL_ACTION_RECENTS, onFeedback)
            QuickActionType.NOTIFICATIONS -> performGlobal(accessibility, AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, onFeedback)
            QuickActionType.QUICK_PANEL -> performGlobal(accessibility, AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, onFeedback)
            QuickActionType.LOCK_SCREEN -> performGlobal(accessibility, AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, onFeedback)
            QuickActionType.SIDE_PANEL -> {
                if (accessibility == null) {
                    onFeedback?.invoke("Turn on Accessibility service to open Side Panel.")
                    false
                } else {
                    accessibility.openSidePanelNow()
                    true
                }
            }
            QuickActionType.CALCULATOR -> launchCalculator(onFeedback)
            QuickActionType.SCREENSHOT -> {
                if (accessibility == null) {
                    onFeedback?.invoke("Turn on Accessibility service to take screenshots.")
                    false
                } else {
                    accessibility.captureScreenshot(
                        onSuccess = { onFeedback?.invoke("Saved to Pictures/MyGoodLock") },
                        onError = { msg -> onFeedback?.invoke(msg) },
                    )
                    true
                }
            }
            QuickActionType.TORCH -> toggleTorch(onFeedback)
            QuickActionType.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
            QuickActionType.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
            QuickActionType.VOLUME_PANEL -> {
                val handled = onOpenCustomVolumePanel?.invoke() == true
                if (handled) true else adjustVolume(AudioManager.ADJUST_SAME)
            }
            QuickActionType.OPEN_APP -> launchApp(targetPackage, onFeedback)
            QuickActionType.OPEN_MY_GOOD_LOCK -> {
                startActivityCompliant(
                    Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    },
                )
            }
            QuickActionType.PAUSE_ALL -> {
                executorScope.launch {
                    pauseAllManager.setPaused(true)
                }
                true
            }
        }
    }

    private fun performGlobal(
        service: com.example.services.MyGoodLockAccessibilityService?,
        globalAction: Int,
        onFeedback: ((String) -> Unit)?,
    ): Boolean {
        if (service == null) {
            onFeedback?.invoke("Turn on Accessibility service in Permission Center.")
            return false
        }
        return runCatching { service.performGlobalAction(globalAction) }.getOrDefault(false)
    }

    private fun toggleTorch(onFeedback: ((String) -> Unit)?): Boolean {
        ensureTorchCallback()
        val id = torchCameraId
        val mgr = cameraManager
        if (id == null || mgr == null) {
            onFeedback?.invoke("Not supported on this phone (no back flash found).")
            return false
        }
        return runCatching {
            val next = !torchEnabled
            mgr.setTorchMode(id, next)
            torchEnabled = next
            true
        }.getOrElse {
            onFeedback?.invoke("Torch is busy or not available right now.")
            false
        }
    }

    private fun adjustVolume(direction: Int): Boolean {
        return runCatching {
            audioManager?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI,
            )
            true
        }.getOrDefault(false)
    }

    private fun launchCalculator(onFeedback: ((String) -> Unit)?): Boolean {
        val calcIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_APP_CALCULATOR)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (startActivityCompliant(calcIntent)) return true
        val fallbackPkgs = listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator")
        for (pkg in fallbackPkgs) {
            if (launchApp(pkg, onFeedback = null)) return true
        }
        onFeedback?.invoke("No Calculator app found on this device.")
        return false
    }

    private fun launchApp(packageName: String?, onFeedback: ((String) -> Unit)?): Boolean {
        if (packageName.isNullOrBlank()) {
            onFeedback?.invoke("No app chosen for this shortcut.")
            return false
        }
        return runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent == null) {
                onFeedback?.invoke("App is no longer installed.")
                return false
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivityCompliant(intent)
        }.getOrDefault(false)
    }

    fun startActivityCompliant(intent: Intent): Boolean {
        return runCatching {
            val optionsBundle = buildBalOptionsBundle()
            if (optionsBundle != null) {
                context.startActivity(intent, optionsBundle)
            } else {
                context.startActivity(intent)
            }
            true
        }.getOrDefault(false)
    }

    fun buildBalOptionsBundle(): Bundle? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= 36) {
                ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE,
                    )
                    .toBundle()
            } else {
                null
            }
        }.getOrNull()
    }

    fun release() {
        if (callbackRegistered) {
            runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
            callbackRegistered = false
        }
        executorScope.cancel()
    }
}
