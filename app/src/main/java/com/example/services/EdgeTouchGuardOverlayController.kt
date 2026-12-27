package com.example.services

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import com.example.data.model.EdgeTouchGuardConfig
import kotlin.math.roundToInt

/**
 * Places ultra-thin touch-consuming bezel strips via [OverlayWindowManager].
 * Strictly non-focusable, suspended on screen off, landscape (optional), excluded apps,
 * open Side Panel, or instantaneously upon Pause all.
 */
class EdgeTouchGuardOverlayController(
    private val context: Context,
    private val overlayManager: OverlayWindowManager,
) {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var lastConfig: EdgeTouchGuardConfig? = null
    private var lastOverlayType: Int = -1
    private var lastScreenHeightPx: Int = -1

    fun updateState(
        enabled: Boolean,
        isPaused: Boolean,
        isScreenOn: Boolean,
        isExcludedApp: Boolean,
        isSuppressedBySidePanel: Boolean = false,
        config: EdgeTouchGuardConfig,
        useAccessibilityOverlay: Boolean,
    ) {
        overlayManager.runOnMain {
            val isLandscape = isDeviceLandscape()
            val screenInteractive = isScreenOn && powerManager.isInteractive
            val shouldShow = enabled && !isPaused && screenInteractive && !isExcludedApp &&
                !isSuppressedBySidePanel &&
                !(config.hideInLandscape && isLandscape) &&
                (config.leftEnabled || config.rightEnabled)

            if (!shouldShow) {
                removeAllInternal()
                return@runOnMain
            }

            val overlayType = if (useAccessibilityOverlay) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }

            val screenHeightPx = overlayManager.currentScreenHeightPx(context.resources.displayMetrics.heightPixels)

            if (lastConfig == config && lastOverlayType == overlayType && lastScreenHeightPx == screenHeightPx &&
                (overlayManager.isAttached(TAG_LEFT) || !config.leftEnabled) &&
                (overlayManager.isAttached(TAG_RIGHT) || !config.rightEnabled)
            ) {
                return@runOnMain
            }

            removeAllInternal()
            lastConfig = config
            lastOverlayType = overlayType
            lastScreenHeightPx = screenHeightPx

            val stripWidthPx = dp(config.stripWidthDp.coerceIn(4f, 28f))
            val stripHeightPx = (screenHeightPx * config.heightPercent.coerceIn(0.25f, 1f)).roundToInt()
            val centerYOffset = ((config.verticalPositionPercent.coerceIn(0.15f, 0.85f) - 0.5f) *
                screenHeightPx).roundToInt()

            if (config.leftEnabled) {
                attachStrip(
                    tag = TAG_LEFT,
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL,
                    widthPx = stripWidthPx,
                    heightPx = stripHeightPx,
                    yOffset = centerYOffset,
                    overlayType = overlayType,
                    showTint = config.showDebugTint,
                )
            }
            if (config.rightEnabled) {
                attachStrip(
                    tag = TAG_RIGHT,
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL,
                    widthPx = stripWidthPx,
                    heightPx = stripHeightPx,
                    yOffset = centerYOffset,
                    overlayType = overlayType,
                    showTint = config.showDebugTint,
                )
            }
        }
    }

    fun removeAll() {
        overlayManager.runOnMain { removeAllInternal() }
    }

    private fun removeAllInternal() {
        overlayManager.remove(TAG_LEFT)
        overlayManager.remove(TAG_RIGHT)
        lastConfig = null
        lastOverlayType = -1
        lastScreenHeightPx = -1
    }

    private fun attachStrip(
        tag: String,
        gravity: Int,
        widthPx: Int,
        heightPx: Int,
        yOffset: Int,
        overlayType: Int,
        showTint: Boolean,
    ) {
        val view = object : View(context) {
            override fun performClick(): Boolean {
                super.performClick()
                return true
            }

            override fun onTouchEvent(event: MotionEvent?): Boolean {
                if (event?.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                }
                return true
            }
        }.apply {
            background = if (showTint) {
                GradientDrawable().apply {
                    setColor(Color.parseColor("#334FD1C5"))
                    setStroke(dp(1f), Color.parseColor("#AA4FD1C5"))
                }
            } else {
                null
            }
        }

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.gravity = gravity
            this.y = yOffset
        }

        overlayManager.add(tag, view, params)
    }

    private fun isDeviceLandscape(): Boolean {
        val dm = context.getSystemService(DisplayManager::class.java)
        val rotation = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        return rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
    }

    private fun dp(value: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        context.resources.displayMetrics,
    ).roundToInt()

    companion object {
        const val TAG_LEFT = "edge_touch_guard_left"
        const val TAG_RIGHT = "edge_touch_guard_right"
    }
}
