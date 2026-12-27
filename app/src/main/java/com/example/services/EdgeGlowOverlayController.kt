package com.example.services

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import com.example.data.model.EdgeGlowConfig
import kotlin.math.roundToInt

/**
 * Draws a non-focusable, non-touchable animated perimeter glow around screen edges.
 * Strictly screen-on only — never wakes the screen and immediately tears down on Pause all.
 */
class EdgeGlowOverlayController(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private var glowView: EdgeGlowView? = null
    private var animator: ValueAnimator? = null

    fun triggerGlow(
        config: EdgeGlowConfig,
        colorInt: Int,
        useAccessibilityOverlay: Boolean,
        ignoreScreenCheckForPreview: Boolean = false,
    ) {
        if (!ignoreScreenCheckForPreview && !powerManager.isInteractive) return

        removeGlow()

        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            config.thicknessDp.coerceIn(3f, 14f),
            context.resources.displayMetrics,
        )
        val cornerPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            28f,
            context.resources.displayMetrics,
        )

        val view = EdgeGlowView(
            context = context,
            baseColor = colorInt,
            strokePx = strokePx,
            cornerPx = cornerPx,
        )

        val overlayType = if (useAccessibilityOverlay) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )

        val added = runCatching {
            windowManager.addView(view, params)
            true
        }.getOrDefault(false)
        if (!added) return
        glowView = view

        val reduceMotion = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)

        if (reduceMotion) {
            view.glowAlpha = 0.8f
            view.invalidate()
            view.postDelayed({ removeGlow() }, 1_000L)
            return
        }

        animator = ValueAnimator.ofFloat(0f, 1f, 0.25f, 1f, 0f).apply {
            duration = config.speed.durationMs
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                glowView?.glowAlpha = v
                glowView?.invalidate()
            }
            addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        removeGlow()
                    }
                },
            )
            start()
        }
    }

    fun removeGlow() {
        runCatching { animator?.cancel() }
        animator = null
        val view = glowView ?: return
        runCatching { windowManager.removeViewImmediate(view) }
        glowView = null
    }

    private class EdgeGlowView(
        context: Context,
        private val baseColor: Int,
        private val strokePx: Float,
        private val cornerPx: Float,
    ) : View(context) {

        var glowAlpha: Float = 0f

        private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx * 2.2f
        }
        private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
        }
        private val rect = RectF()

        override fun onDraw(canvas: Canvas) {
            if (glowAlpha <= 0.01f) return
            val inset = strokePx * 0.5f
            rect.set(inset, inset, width - inset, height - inset)

            outerPaint.color = baseColor
            outerPaint.alpha = (glowAlpha * 95).roundToInt().coerceIn(0, 255)
            canvas.drawRoundRect(rect, cornerPx, cornerPx, outerPaint)

            innerPaint.color = baseColor
            innerPaint.alpha = (glowAlpha * 240).roundToInt().coerceIn(0, 255)
            canvas.drawRoundRect(rect, cornerPx, cornerPx, innerPaint)
        }
    }
}
