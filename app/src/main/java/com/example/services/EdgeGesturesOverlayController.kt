package com.example.services

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.example.core.SystemActionExecutor
import com.example.data.model.GestureBinding
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.QuickActionType
import com.example.data.model.SwipeType
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Lightweight WindowManager overlay controller for left and right edge gesture handles.
 * Uses TYPE_ACCESSIBILITY_OVERLAY when attached to the shared AccessibilityService.
 * Zero wake locks, zero polling; immediately removed on Pause all, screen off, or hidden apps.
 */
class EdgeGesturesOverlayController(
    private val service: AccessibilityService,
    private val actionExecutor: SystemActionExecutor,
    private val onFeedback: (String) -> Unit,
) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var leftView: View? = null
    private var rightView: View? = null

    private var config: GestureConfig = GestureConfig()
    private var bindings: Map<Pair<GestureSide, SwipeType>, GestureBinding> = emptyMap()
    private var shouldShow: Boolean = false

    fun updateState(
        enabled: Boolean,
        isPaused: Boolean,
        isScreenOn: Boolean,
        isHiddenForForegroundApp: Boolean,
        config: GestureConfig,
        bindings: Map<Pair<GestureSide, SwipeType>, GestureBinding>,
    ) {
        this.config = config
        this.bindings = bindings
        this.shouldShow = enabled && !isPaused && isScreenOn && !isHiddenForForegroundApp

        if (!shouldShow) {
            removeAll()
            return
        }

        if (config.leftEnabled) {
            attachOrUpdateHandle(GestureSide.LEFT)
        } else {
            removeHandle(GestureSide.LEFT)
        }

        if (config.rightEnabled) {
            attachOrUpdateHandle(GestureSide.RIGHT)
        } else {
            removeHandle(GestureSide.RIGHT)
        }
    }

    private fun attachOrUpdateHandle(side: GestureSide) {
        val params = buildLayoutParams(side)
        val existing = if (side == GestureSide.LEFT) leftView else rightView

        if (existing != null && existing.isAttachedToWindow) {
            applyHandleVisuals(existing, side)
            runCatching { windowManager.updateViewLayout(existing, params) }
            return
        }

        val handleView = createHandleView(side)
        val added = runCatching {
            windowManager.addView(handleView, params)
            true
        }.getOrDefault(false)

        if (added) {
            if (side == GestureSide.LEFT) leftView = handleView else rightView = handleView
        }
    }

    private fun buildLayoutParams(side: GestureSide): WindowManager.LayoutParams {
        val screenHeight = currentScreenHeightPx()
        val heightPx = dpToPx(config.heightDp).coerceAtLeast(dpToPx(48f))
        val widthPx = dpToPx(config.widthDp).coerceAtLeast(dpToPx(8f))
        val centerY = (screenHeight * config.verticalPositionPercent).roundToInt()
        val topY = (centerY - heightPx / 2).coerceIn(0, (screenHeight - heightPx).coerceAtLeast(0))

        return WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = if (side == GestureSide.LEFT) {
                Gravity.TOP or Gravity.START
            } else {
                Gravity.TOP or Gravity.END
            }
            x = 0
            y = topY
        }
    }

    private fun createHandleView(side: GestureSide): View {
        val container = FrameLayout(service).apply {
            contentDescription = "${side.label} gesture handle"
        }
        val pill = View(service)
        val pillParams = FrameLayout.LayoutParams(
            dpToPx(4f),
            FrameLayout.LayoutParams.MATCH_PARENT,
            if (side == GestureSide.LEFT) Gravity.START else Gravity.END,
        ).apply {
            topMargin = dpToPx(8f)
            bottomMargin = dpToPx(8f)
        }
        container.addView(pill, pillParams)
        applyHandleVisuals(container, side)
        container.setOnTouchListener(createSwipeListener(side, pill))
        return container
    }

    private fun applyHandleVisuals(container: View, side: GestureSide) {
        val pill = (container as? FrameLayout)?.getChildAt(0) ?: return
        val alphaInt = ((1f - config.transparencyPercent.coerceIn(0f, 0.95f)) * 255).roundToInt()
        val fillColor = Color.argb(alphaInt, 0x4C, 0xC9, 0xF0)
        val drawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(4f).toFloat()
            setColor(fillColor)
        }
        pill.background = drawable
        val lp = pill.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.gravity = if (side == GestureSide.LEFT) Gravity.START else Gravity.END
        pill.layoutParams = lp
    }

    private fun createSwipeListener(side: GestureSide, pill: View): View.OnTouchListener {
        val shortThresholdPx = dpToPx(36f).toFloat()
        val longThresholdPx = dpToPx(112f).toFloat()
        var startX = 0f
        var startY = 0f
        var triggered = false

        return View.OnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    triggered = false
                    if (config.showFeedbackPill) {
                        pill.animate().scaleX(1.8f).setDuration(90).start()
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (triggered) return@OnTouchListener true
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    val inwardDx = if (side == GestureSide.LEFT) dx else -dx
                    val dist = hypot(inwardDx.toDouble(), dy.toDouble()).toFloat()
                    if (dist >= longThresholdPx && inwardDx > shortThresholdPx * 0.45f) {
                        triggered = true
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        dispatchSwipe(side, inwardDx, dy, isLong = true)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (config.showFeedbackPill) {
                        pill.animate().scaleX(1f).setDuration(120).start()
                    }
                    if (!triggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        val dx = event.rawX - startX
                        val dy = event.rawY - startY
                        val inwardDx = if (side == GestureSide.LEFT) dx else -dx
                        val dist = hypot(inwardDx.toDouble(), dy.toDouble()).toFloat()
                        if (dist >= shortThresholdPx && inwardDx > shortThresholdPx * 0.4f) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            dispatchSwipe(side, inwardDx, dy, isLong = false)
                        }
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun dispatchSwipe(side: GestureSide, inwardDx: Float, dy: Float, isLong: Boolean) {
        val angleDeg = Math.toDegrees(atan2(abs(dy).toDouble(), inwardDx.coerceAtLeast(1f).toDouble()))
        val swipeType = when {
            angleDeg < 28.0 -> if (isLong) SwipeType.STRAIGHT_LONG else SwipeType.STRAIGHT_SHORT
            dy < 0 -> if (isLong) SwipeType.UP_LONG else SwipeType.UP_SHORT
            else -> if (isLong) SwipeType.DOWN_LONG else SwipeType.DOWN_SHORT
        }
        val binding = bindings[side to swipeType] ?: return
        if (binding.action == QuickActionType.NONE) return
        actionExecutor.execute(
            action = binding.action,
            targetPackage = binding.targetPackage,
            onFeedback = onFeedback,
        )
    }

    private fun removeHandle(side: GestureSide) {
        val view = if (side == GestureSide.LEFT) leftView else rightView
        if (view != null) {
            runCatching { windowManager.removeViewImmediate(view) }
            if (side == GestureSide.LEFT) leftView = null else rightView = null
        }
    }

    fun removeAll() {
        removeHandle(GestureSide.LEFT)
        removeHandle(GestureSide.RIGHT)
    }

    private fun currentScreenHeightPx(): Int {
        return runCatching {
            windowManager.currentWindowMetrics.bounds.height()
        }.getOrElse {
            val metrics: DisplayMetrics = service.resources.displayMetrics
            metrics.heightPixels
        }
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            service.resources.displayMetrics,
        ).roundToInt()
    }
}
