package com.example.core

import com.example.services.MyGoodLockAccessibilityService
import com.example.services.MyGoodLockNotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Weak-reference registry connecting PauseAllManager to the single shared
 * Accessibility Service and Notification Listener Service.
 * Ensures one module failing never crashes another and Pause all stops hooks instantly.
 */
class ActiveServiceRegistry {

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    private val _notificationListenerConnected = MutableStateFlow(false)
    val notificationListenerConnected: StateFlow<Boolean> = _notificationListenerConnected.asStateFlow()

    private var accessibilityRef: WeakReference<MyGoodLockAccessibilityService>? = null
    private var notificationListenerRef: WeakReference<MyGoodLockNotificationListenerService>? = null

    private val overlayCleanups = mutableMapOf<String, () -> Unit>()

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
        overlayCleanups.values.forEach { cleanup ->
            runCatching { cleanup() }
        }
        runCatching { accessibilityRef?.get()?.onGlobalPauseChanged(paused = true) }
        runCatching { notificationListenerRef?.get()?.onGlobalPauseChanged(paused = true) }
    }

    fun notifyResumed() {
        runCatching { accessibilityRef?.get()?.onGlobalPauseChanged(paused = false) }
        runCatching { notificationListenerRef?.get()?.onGlobalPauseChanged(paused = false) }
    }
}
