package com.example.core

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.example.MainActivity
import com.example.data.model.QuickActionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Executes phone actions safely from edge gestures or the Side Panel.
 * Every action is wrapped in runCatching so one failing feature never crashes the app.
 */
class SystemActionExecutor(
    private val context: Context,
    private val serviceRegistry: ActiveServiceRegistry,
    private val pauseAllManager: PauseAllManager,
    private val onOpenCustomVolumePanel: (() -> Boolean)? = null,
) {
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
        // Keep id referenced to avoid unused warning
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
                runCatching {
                    val intent = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
            }
            QuickActionType.PAUSE_ALL -> {
                CoroutineScope(Dispatchers.Main.immediate).launch {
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
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun release() {
        if (callbackRegistered) {
            runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
            callbackRegistered = false
        }
    }
}
