package com.example.services

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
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
 * Places ultra-thin touch-consuming bezel strips along left and/or right screen edges.
 * Strictly non-focusable, suspended on screen off, landscape (optional), excluded apps,
 * or instantaneously upon Pause all.
 */
class EdgeTouchGuardOverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var leftStrip: View? = null
    private var rightStrip: View? = null
    private var lastConfig: EdgeTouchGuardConfig? = null
    private var lastOverlayType: Int = -1
    private var lastScreenHeightPx: Int = -1

    fun updateState(
        enabled: Boolean,
        isPaused: Boolean,
        isScreenOn: Boolean,
        isExcludedApp: Boolean,
        config: EdgeTouchGuardConfig,
        useAccessibilityOverlay: Boolean,
    ) {
        val isLandscape = isDeviceLandscape()
        val shouldShow = enabled && !isPaused && isScreenOn && !isExcludedApp &&
            !(config.hideInLandscape && isLandscape) &&
            (config.leftEnabled || config.rightEnabled)

        if (!shouldShow) {
            removeAll()
            return
        }

        val overlayType = if (useAccessibilityOverlay) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

        val screenHeightPx = currentScreenHeightPx()

        if (lastConfig == config && lastOverlayType == overlayType && lastScreenHeightPx == screenHeightPx &&
            (leftStrip != null || !config.leftEnabled) &&
            (rightStrip != null || !config.rightEnabled)
        ) {
            return
        }

        removeAll()
        lastConfig = config
        lastOverlayType = overlayType
        lastScreenHeightPx = screenHeightPx

        val stripWidthPx = dp(config.stripWidthDp.coerceIn(4f, 28f))
        val stripHeightPx = (screenHeightPx * config.heightPercent.coerceIn(0.25f, 1f)).roundToInt()
        val centerYOffset = ((config.verticalPositionPercent.coerceIn(0.15f, 0.85f) - 0.5f) *
            screenHeightPx).roundToInt()

        if (config.leftEnabled) {
            leftStrip = attachStrip(
                gravity = Gravity.START or Gravity.CENTER_VERTICAL,
                widthPx = stripWidthPx,
                heightPx = stripHeightPx,
                yOffset = centerYOffset,
                overlayType = overlayType,
                showTint = config.showDebugTint,
            )
        }
        if (config.rightEnabled) {
            rightStrip = attachStrip(
                gravity = Gravity.END or Gravity.CENTER_VERTICAL,
                widthPx = stripWidthPx,
                heightPx = stripHeightPx,
                yOffset = centerYOffset,
                overlayType = overlayType,
                showTint = config.showDebugTint,
            )
        }
    }

    fun removeAll() {
        leftStrip?.let { runCatching { windowManager.removeViewImmediate(it) } }
        rightStrip?.let { runCatching { windowManager.removeViewImmediate(it) } }
        leftStrip = null
        rightStrip = null
        lastConfig = null
        lastOverlayType = -1
        lastScreenHeightPx = -1
    }

    private fun attachStrip(
        gravity: Int,
        widthPx: Int,
        heightPx: Int,
        yOffset: Int,
        overlayType: Int,
        showTint: Boolean,
    ): View? {
        val view = object : View(context) {
            override fun onTouchEvent(event: MotionEvent?): Boolean = true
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

        val ok = runCatching {
            windowManager.addView(view, params)
            true
        }.getOrDefault(false)
        return if (ok) view else null
    }

    private fun currentScreenHeightPx(): Int {
        return runCatching {
            windowManager.currentWindowMetrics.bounds.height()
        }.getOrElse {
            context.resources.displayMetrics.heightPixels
        }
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
}
