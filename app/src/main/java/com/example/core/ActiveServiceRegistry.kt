package com.example.core

import com.example.services.MyGoodLockAccessibilityService
import com.example.services.MyGoodLockNotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe weak-reference registry connecting PauseAllManager to the single shared
 * Accessibility Service and Notification Listener Service.
 * Ensures one module failing never crashes another and Pause all stops hooks instantly.
 */
class ActiveServiceRegistry {

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    private val _notificationListenerConnected = MutableStateFlow(false)
    val notificationListenerConnected: StateFlow<Boolean> = _notificationListenerConnected.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    @Volatile
    private var accessibilityRef: WeakReference<MyGoodLockAccessibilityService>? = null

    @Volatile
    private var notificationListenerRef: WeakReference<MyGoodLockNotificationListenerService>? = null

    private val overlayCleanups = ConcurrentHashMap<String, () -> Unit>()

    fun attachAccessibility(service: MyGoodLockAccessibilityService) {
        accessibilityRef = WeakReference(service)
        _accessibilityConnected.value = true
    }

    fun detachAccessibility() {
        accessibilityRef = null
        _accessibilityConnected.value = false
    }

    fun currentAccessibilityService(): MyGoodLockAccessibilityService? = accessibilityRef?.get()

    fun attachNotificationListener(service: MyGoodLockNotificationListenerService) {
        notificationListenerRef = WeakReference(service)
        _notificationListenerConnected.value = true
    }

    fun detachNotificationListener() {
        notificationListenerRef = null
        _notificationListenerConnected.value = false
    }

    fun registerOverlayCleanup(moduleId: String, cleanup: () -> Unit) {
        overlayCleanups[moduleId] = cleanup
    }

    fun unregisterOverlayCleanup(moduleId: String) {
        overlayCleanups.remove(moduleId)
    }

    /**
     * Immediately removes every registered overlay and tells shared services to stand down.
     */
    fun pauseAndClearAll() {
        _isPaused.value = true
        overlayCleanups.forEach { (id, cleanup) ->
            try {
                cleanup()
            } catch (t: Throwable) {
                AppLog.w("ActiveServiceRegistry", "cleanup($id) failed", t)
            }
        }
        try {
            accessibilityRef?.get()?.onGlobalPauseChanged(paused = true)
        } catch (t: Throwable) {
            AppLog.w("ActiveServiceRegistry", "accessibility pause notify failed", t)
        }
        try {
            notificationListenerRef?.get()?.onGlobalPauseChanged(paused = true)
        } catch (t: Throwable) {
            AppLog.w("ActiveServiceRegistry", "notificationListener pause notify failed", t)
        }
    }

    fun notifyResumed() {
        _isPaused.value = false
        try {
            accessibilityRef?.get()?.onGlobalPauseChanged(paused = false)
        } catch (t: Throwable) {
            AppLog.w("ActiveServiceRegistry", "accessibility resume notify failed", t)
        }
        try {
            notificationListenerRef?.get()?.onGlobalPauseChanged(paused = false)
        } catch (t: Throwable) {
            AppLog.w("ActiveServiceRegistry", "notificationListener resume notify failed", t)
        }
    }

    fun registeredCleanupCount(): Int = overlayCleanups.size
}
