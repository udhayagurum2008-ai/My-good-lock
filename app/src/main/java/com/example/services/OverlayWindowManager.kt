package com.example.services

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import com.example.core.AppLog
import java.util.concurrent.ConcurrentHashMap

/**
 * Centralized, main-thread-safe WindowManager overlay registry.
 *
 * CRITICAL REAL-DEVICE FIX:
 * TYPE_ACCESSIBILITY_OVERLAY (2032) MUST be added with the AccessibilityService's own
 * WindowManager token — calling appContext.getSystemService(WINDOW_SERVICE).addView(...)
 * with TYPE_ACCESSIBILITY_OVERLAY throws BadTokenException on Android 11-17!
 *
 * This manager resolves the exact WindowManager for each window type, tracks the
 * (View, WindowManager) pair per tag so update/remove always hit the same WindowManager,
 * and falls back safely to TYPE_APPLICATION_OVERLAY when allowed.
 */
class OverlayWindowManager(
    private val context: Context,
    private val accessibilityServiceProvider: (() -> AccessibilityService?)? = null,
    private val onWindowError: ((tag: String, error: Throwable) -> Unit)? = null,
) {
    private data class AttachedEntry(
        val view: View,
        val windowManager: WindowManager,
        val overlayType: Int,
    )

    private val appWindowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val attachedEntries = ConcurrentHashMap<String, AttachedEntry>()

    fun isAttached(tag: String): Boolean = attachedEntries[tag] != null

    fun currentView(tag: String): View? = attachedEntries[tag]?.view

    fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    /**
     * Attaches [view] under [tag] on the Main Looper, selecting the correct WindowManager
     * token for [params].type (or falling back to TYPE_APPLICATION_OVERLAY if granted).
     */
    fun add(tag: String, view: View, params: WindowManager.LayoutParams): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { add(tag, view, params) }
            return false
        }
        val existing = attachedEntries[tag]
        if (existing != null && existing.view === view && view.isAttachedToWindow) {
            return update(tag, params)
        }
        if (existing != null) {
            remove(tag)
        }

        val resolved = resolveWindowManager(params.type)
        if (resolved == null) {
            val err = IllegalStateException(
                "No valid overlay token for type=${params.type} (tag=$tag)",
            )
            AppLog.w("OverlayWindowManager", err.message ?: "No overlay token")
            onWindowError?.invoke(tag, err)
            return false
        }

        val (targetWm, effectiveType) = resolved
        params.type = effectiveType

        return try {
            targetWm.addView(view, params)
            attachedEntries[tag] = AttachedEntry(view, targetWm, effectiveType)
            true
        } catch (badToken: WindowManager.BadTokenException) {
            AppLog.w("OverlayWindowManager", "add($tag, type=$effectiveType) BadTokenException", badToken)
            onWindowError?.invoke(tag, badToken)
            false
        } catch (iae: IllegalArgumentException) {
            AppLog.w("OverlayWindowManager", "add($tag, type=$effectiveType) IllegalArgumentException", iae)
            onWindowError?.invoke(tag, iae)
            false
        } catch (sec: SecurityException) {
            AppLog.w("OverlayWindowManager", "add($tag, type=$effectiveType) SecurityException", sec)
            onWindowError?.invoke(tag, sec)
            false
        } catch (ise: IllegalStateException) {
            AppLog.w("OverlayWindowManager", "add($tag, type=$effectiveType) IllegalStateException", ise)
            onWindowError?.invoke(tag, ise)
            false
        } catch (t: Throwable) {
            AppLog.e("OverlayWindowManager", "add($tag, type=$effectiveType) failed", t)
            onWindowError?.invoke(tag, t)
            false
        }
    }

    fun canAttachAnyOverlay(): Boolean {
        if (canDrawOverlaysSafe()) return true
        return if (context is AccessibilityService) true
        else accessibilityServiceProvider?.invoke() != null
    }

    fun update(tag: String, params: WindowManager.LayoutParams): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { update(tag, params) }
            return false
        }
        val entry = attachedEntries[tag] ?: return false
        if (!entry.view.isAttachedToWindow) {
            attachedEntries.remove(tag)
            return false
        }
        params.type = entry.overlayType
        return try {
            entry.windowManager.updateViewLayout(entry.view, params)
            true
        } catch (iae: IllegalArgumentException) {
            AppLog.w("OverlayWindowManager", "update($tag) detached view", iae)
            attachedEntries.remove(tag)
            false
        } catch (t: Throwable) {
            AppLog.e("OverlayWindowManager", "update($tag) failed", t)
            onWindowError?.invoke(tag, t)
            false
        }
    }

    fun remove(tag: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { remove(tag) }
            return
        }
        val entry = attachedEntries.remove(tag) ?: return
        try {
            entry.view.animate().cancel()
        } catch (t: Throwable) {
            AppLog.w("OverlayWindowManager", "cancel animation($tag) failed", t)
        }
        try {
            if (entry.view.isAttachedToWindow || entry.view.windowToken != null) {
                entry.windowManager.removeViewImmediate(entry.view)
            }
        } catch (iae: IllegalArgumentException) {
            AppLog.d("OverlayWindowManager", "remove($tag) already detached: ${iae.message}")
        } catch (t: Throwable) {
            AppLog.e("OverlayWindowManager", "remove($tag) failed", t)
            onWindowError?.invoke(tag, t)
        }
    }

    fun removeAllWithPrefix(prefix: String) {
        val keys = attachedEntries.keys.filter { it.startsWith(prefix) }
        keys.forEach { remove(it) }
    }

    fun currentScreenHeightPx(fallbackHeightPx: Int): Int {
        val wm = accessibilityServiceProvider?.invoke()
            ?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: appWindowManager
        return try {
            wm.currentWindowMetrics.bounds.height().coerceAtLeast(1)
        } catch (t: Throwable) {
            AppLog.w("OverlayWindowManager", "currentWindowMetrics fallback", t)
            fallbackHeightPx.coerceAtLeast(1)
        }
    }

    private fun resolveWindowManager(requestedType: Int): Pair<WindowManager, Int>? {
        if (requestedType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
            val accService = if (context is AccessibilityService) {
                context
            } else {
                accessibilityServiceProvider?.invoke()
            }
            if (accService != null) {
                val accWm = accService.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                if (accWm != null) {
                    return accWm to WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                }
            }
            // Safe fallback if user granted Draw Over Other Apps instead.
            if (canDrawOverlaysSafe()) {
                return appWindowManager to WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            return null
        }

        if (requestedType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
            if (canDrawOverlaysSafe()) {
                return appWindowManager to WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            val accService = if (context is AccessibilityService) {
                context
            } else {
                accessibilityServiceProvider?.invoke()
            }
            if (accService != null) {
                val accWm = accService.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                if (accWm != null) {
                    return accWm to WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                }
            }
            return null
        }

        return appWindowManager to requestedType
    }

    private fun canDrawOverlaysSafe(): Boolean {
        return try {
            Settings.canDrawOverlays(context)
        } catch (t: Throwable) {
            AppLog.w("OverlayWindowManager", "canDrawOverlays check failed", t)
            false
        }
    }
}
