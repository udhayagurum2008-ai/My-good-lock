package com.example.services

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.PowerManager
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import com.example.core.AppLog
import com.example.core.MotionUtils
import com.example.data.model.EdgeGlowConfig
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws a non-focusable, non-touchable animated gradient perimeter glow via [OverlayWindowManager].
 * Strictly screen-on only (PowerManager.isInteractive == true), never wakes the screen,
 * honors ANIMATOR_DURATION_SCALE == 0f, and tears down cleanly on Pause all / screen off.
 */
class EdgeGlowOverlayController(
    private val context: Context,
    private val overlayManager: OverlayWindowManager,
) {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private var animator: ValueAnimator? = null
    private var reduceMotionDismissRunnable: Runnable? = null

    fun triggerGlow(
        config: EdgeGlowConfig,
        colorInt: Int,
        useAccessibilityOverlay: Boolean,
        ignoreScreenCheckForPreview: Boolean = false,
    ) {
        if (!ignoreScreenCheckForPreview && !powerManager.isInteractive) return

        overlayManager.runOnMain {
            removeGlowInternal()

            val strokePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                config.thicknessDp.coerceIn(3f, 14f),
                context.resources.displayMetrics,
            )
            val cornerPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                30f,
                context.resources.displayMetrics,
            )

            val secondaryColor = blendTowardsIndigo(colorInt)
            val view = EdgeGlowView(
                context = context,
                baseColor = colorInt,
                secondaryColor = secondaryColor,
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

            if (!overlayManager.add(TAG_GLOW, view, params)) return@runOnMain

            if (MotionUtils.shouldReduceMotion(context)) {
                view.glowAlpha = 0.85f
                view.invalidate()
                val runnable = Runnable { removeGlow() }
                reduceMotionDismissRunnable = runnable
                view.postDelayed(runnable, 1_100L)
                return@runOnMain
            }

            val activeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = config.speed.durationMs
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val progress = anim.animatedValue as Float
                    val envelope = sin(progress * Math.PI).toFloat().coerceIn(0f, 1f)
                    val pulse = (0.45f + 0.55f * kotlin.math.abs(sin(progress * Math.PI * 2.0)).toFloat())
                    val gv = overlayManager.currentView(TAG_GLOW) as? EdgeGlowView ?: return@addUpdateListener
                    gv.glowAlpha = (envelope * pulse).coerceIn(0f, 1f)
                    gv.rotationDegrees = progress * 360f
                    gv.invalidate()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (animator === animation) {
                                removeGlowInternal()
                            }
                        }
                    },
                )
                start()
            }
            animator = activeAnim
        }
    }

    fun removeGlow() {
        overlayManager.runOnMain { removeGlowInternal() }
    }

    private fun removeGlowInternal() {
        val prevAnim = animator
        animator = null
        try {
            prevAnim?.cancel()
        } catch (t: Throwable) {
            AppLog.w("EdgeGlow", "cancel animator failed", t)
        }
        val view = overlayManager.currentView(TAG_GLOW)
        if (view != null) {
            reduceMotionDismissRunnable?.let { view.removeCallbacks(it) }
        }
        reduceMotionDismissRunnable = null
        overlayManager.remove(TAG_GLOW)
    }

    private fun blendTowardsIndigo(colorInt: Int): Int {
        val r = (Color.red(colorInt) * 0.55f + 0x81 * 0.45f).roundToInt().coerceIn(0, 255)
        val g = (Color.green(colorInt) * 0.55f + 0x8C * 0.45f).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(colorInt) * 0.55f + 0xF8 * 0.45f).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private class EdgeGlowView(
        context: Context,
        private val baseColor: Int,
        private val secondaryColor: Int,
        private val strokePx: Float,
        private val cornerPx: Float,
    ) : View(context) {

        var glowAlpha: Float = 0f
        var rotationDegrees: Float = 0f

        private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx * 2.4f
        }
        private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
        }
        private val rect = RectF()
        private val shaderMatrix = Matrix()
        private var sweepShader: SweepGradient? = null
        private var cachedW = 0
        private var cachedH = 0

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w <= 0 || h <= 0) return
            cachedW = w
            cachedH = h
            val transparentBase = Color.argb(0, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            sweepShader = SweepGradient(
                w / 2f,
                h / 2f,
                intArrayOf(baseColor, secondaryColor, transparentBase, baseColor, secondaryColor, baseColor),
                floatArrayOf(0f, 0.22f, 0.45f, 0.65f, 0.85f, 1f),
            )
            innerPaint.shader = sweepShader
            outerPaint.shader = sweepShader
        }

        override fun onDraw(canvas: Canvas) {
            if (glowAlpha <= 0.01f || width <= 0 || height <= 0) return
            val inset = strokePx * 0.55f
            rect.set(inset, inset, width - inset, height - inset)

            sweepShader?.let { shader ->
                shaderMatrix.setRotate(rotationDegrees, cachedW / 2f, cachedH / 2f)
                shader.setLocalMatrix(shaderMatrix)
            }

            outerPaint.alpha = (glowAlpha * 110).roundToInt().coerceIn(0, 255)
            canvas.drawRoundRect(rect, cornerPx, cornerPx, outerPaint)

            innerPaint.alpha = (glowAlpha * 245).roundToInt().coerceIn(0, 255)
            canvas.drawRoundRect(rect, cornerPx, cornerPx, innerPaint)
        }
    }

    companion object {
        const val TAG_GLOW = "edge_glow_perimeter"
    }
}
