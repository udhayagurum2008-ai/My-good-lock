package com.example.services

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.example.core.EdgeGestureRecognizer
import com.example.core.MotionUtils
import com.example.core.SystemActionExecutor
import com.example.data.model.GestureBinding
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.QuickActionType
import com.example.data.model.SwipeType
import kotlin.math.roundToInt

/**
 * Lightweight native-View WindowManager overlay controller for left & right edge gesture handles,
 * routed strictly through [OverlayWindowManager].
 * Supports independent handle color, 0..100% transparency (invisible swipe strip),
 * distinct short/long haptics, and automatic suppression while Side Panel is open.
 */
class EdgeGesturesOverlayController(
    private val service: AccessibilityService,
    private val overlayManager: OverlayWindowManager,
    private val actionExecutor: SystemActionExecutor,
    private val onFeedback: (String) -> Unit,
) {
    private var config: GestureConfig = GestureConfig()
    private var bindings: Map<Pair<GestureSide, SwipeType>, GestureBinding> = emptyMap()
    private var shouldShow: Boolean = false

    fun updateState(
        enabled: Boolean,
        isPaused: Boolean,
        isScreenOn: Boolean,
        isHiddenForForegroundApp: Boolean,
        isSuppressedBySidePanel: Boolean = false,
        config: GestureConfig,
        bindings: Map<Pair<GestureSide, SwipeType>, GestureBinding>,
    ) {
        overlayManager.runOnMain {
            this.config = config
            this.bindings = bindings
            this.shouldShow = enabled && !isPaused && isScreenOn &&
                !isHiddenForForegroundApp && !isSuppressedBySidePanel

            if (!shouldShow) {
                overlayManager.remove(TAG_LEFT)
                overlayManager.remove(TAG_RIGHT)
                return@runOnMain
            }

            if (config.leftEnabled) {
                attachOrUpdateHandle(GestureSide.LEFT)
            } else {
                overlayManager.remove(TAG_LEFT)
            }

            if (config.rightEnabled) {
                attachOrUpdateHandle(GestureSide.RIGHT)
            } else {
                overlayManager.remove(TAG_RIGHT)
            }
        }
    }

    private fun attachOrUpdateHandle(side: GestureSide) {
        val tag = if (side == GestureSide.LEFT) TAG_LEFT else TAG_RIGHT
        val params = buildLayoutParams(side)
        val existing = overlayManager.currentView(tag)
        if (existing != null) {
            applyHandleVisuals(existing, side)
            overlayManager.update(tag, params)
            return
        }
        val handleView = createHandleView(side)
        overlayManager.add(tag, handleView, params)
    }

    private fun buildLayoutParams(side: GestureSide): WindowManager.LayoutParams {
        val screenHeight = overlayManager.currentScreenHeightPx(service.resources.displayMetrics.heightPixels)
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
        val container = object : FrameLayout(service) {
            override fun performClick(): Boolean {
                super.performClick()
                return true
            }
        }.apply {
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
        val alphaInt = ((1f - config.transparencyPercent.coerceIn(0f, 1f)) * 255).roundToInt()
        if (alphaInt <= 0) {
            pill.background = null
        } else {
            val baseColor = config.handleColorHex.toInt()
            val fillColor = Color.argb(
                alphaInt,
                Color.red(baseColor),
                Color.green(baseColor),
                Color.blue(baseColor),
            )
            pill.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(4f).toFloat()
                setColor(fillColor)
            }
        }
        val lp = pill.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.gravity = if (side == GestureSide.LEFT) Gravity.START else Gravity.END
        pill.layoutParams = lp
    }

    private fun createSwipeListener(side: GestureSide, pill: View): View.OnTouchListener {
        val shortThresholdPx = dpToPx(EdgeGestureRecognizer.SHORT_THRESHOLD_DP).toFloat()
        val longThresholdPx = dpToPx(EdgeGestureRecognizer.LONG_THRESHOLD_DP).toFloat()
        var startX = 0f
        var startY = 0f
        var triggered = false
        var crossedShortTicked = false

        return View.OnTouchListener { view, event ->
            val reduceMotion = MotionUtils.shouldReduceMotion(service)
            val showPill = config.showFeedbackPill && !reduceMotion && config.transparencyPercent < 0.995f
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    triggered = false
                    crossedShortTicked = false
                    if (showPill) {
                        pill.animate().cancel()
                        pill.animate().scaleX(1.8f).setDuration(90).start()
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (triggered) return@OnTouchListener true
                    val sample = EdgeGestureRecognizer.sample(
                        side = side,
                        rawDxPx = event.rawX - startX,
                        rawDyPx = event.rawY - startY,
                        shortThresholdPx = shortThresholdPx,
                        longThresholdPx = longThresholdPx,
                    )
                    if (sample.crossedShort && !crossedShortTicked) {
                        crossedShortTicked = true
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        if (showPill) {
                            pill.animate().cancel()
                            pill.animate().scaleX(2.4f).setDuration(70).start()
                        }
                    }
                    if (sample.crossedLong) {
                        triggered = true
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        if (showPill) {
                            pill.animate().cancel()
                            pill.animate().scaleX(1f).setDuration(120).start()
                        }
                        dispatchSwipe(side, sample.inwardDxPx, sample.dyPx, isLong = true)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (showPill) {
                        pill.animate().cancel()
                        pill.animate().scaleX(1f).setDuration(120).start()
                    }
                    if (!triggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        val sample = EdgeGestureRecognizer.sample(
                            side = side,
                            rawDxPx = event.rawX - startX,
                            rawDyPx = event.rawY - startY,
                            shortThresholdPx = shortThresholdPx,
                            longThresholdPx = longThresholdPx,
                        )
                        if (sample.crossedShort) {
                            if (!crossedShortTicked) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            dispatchSwipe(side, sample.inwardDxPx, sample.dyPx, isLong = false)
                        } else {
                            view.performClick()
                        }
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun dispatchSwipe(side: GestureSide, inwardDx: Float, dy: Float, isLong: Boolean) {
        val swipeType = EdgeGestureRecognizer.classify(inwardDx, dy, isLong)
        val binding = bindings[side to swipeType] ?: return
        if (binding.action == QuickActionType.NONE) return
        actionExecutor.execute(
            action = binding.action,
            targetPackage = binding.targetPackage,
            onFeedback = onFeedback,
        )
    }

    fun removeAll() {
        overlayManager.runOnMain {
            overlayManager.remove(TAG_LEFT)
            overlayManager.remove(TAG_RIGHT)
        }
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            service.resources.displayMetrics,
        ).roundToInt()
    }

    companion object {
        const val TAG_LEFT = "edge_gesture_left"
        const val TAG_RIGHT = "edge_gesture_right"
    }
}
