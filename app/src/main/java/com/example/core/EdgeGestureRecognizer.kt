package com.example.core

import com.example.data.model.GestureSide
import com.example.data.model.SwipeType
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Pure Kotlin gesture classifier distinguishing 6 edge-swipe actions per side:
 * Straight (within +/- 26 deg), Diagonal Up (<= -26 deg), Diagonal Down (>= 26 deg)
 * split into Short (36dp) vs. Long (108dp) distance thresholds.
 */
object EdgeGestureRecognizer {
    const val SHORT_THRESHOLD_DP = 36f
    const val LONG_THRESHOLD_DP = 108f
    const val DIAGONAL_ANGLE_DEG = 26.0
    const val MIN_INWARD_RATIO = 0.4f

    data class SwipeSample(
        val inwardDxPx: Float,
        val dyPx: Float,
        val distancePx: Float,
        val crossedShort: Boolean,
        val crossedLong: Boolean,
    )

    fun sample(
        side: GestureSide,
        rawDxPx: Float,
        rawDyPx: Float,
        shortThresholdPx: Float,
        longThresholdPx: Float,
    ): SwipeSample {
        val inwardDx = if (side == GestureSide.LEFT) rawDxPx else -rawDxPx
        val dist = hypot(inwardDx.toDouble(), rawDyPx.toDouble()).toFloat()
        val hasInwardProgress = inwardDx > shortThresholdPx * MIN_INWARD_RATIO
        return SwipeSample(
            inwardDxPx = inwardDx,
            dyPx = rawDyPx,
            distancePx = dist,
            crossedShort = hasInwardProgress && dist >= shortThresholdPx,
            crossedLong = hasInwardProgress && dist >= longThresholdPx,
        )
    }

    /**
     * Classifies gesture direction using signed angle relative to inward horizontal axis:
     * - angle <= -26 deg -> Diagonal Up
     * - angle >=  26 deg -> Diagonal Down
     * - |angle| <  26 deg -> Straight
     */
    fun classify(inwardDxPx: Float, dyPx: Float, isLong: Boolean): SwipeType {
        val signedAngleDeg = Math.toDegrees(
            atan2(dyPx.toDouble(), inwardDxPx.coerceAtLeast(1f).toDouble()),
        )
        return when {
            signedAngleDeg <= -DIAGONAL_ANGLE_DEG -> if (isLong) SwipeType.UP_LONG else SwipeType.UP_SHORT
            signedAngleDeg >= DIAGONAL_ANGLE_DEG -> if (isLong) SwipeType.DOWN_LONG else SwipeType.DOWN_SHORT
            abs(signedAngleDeg) < DIAGONAL_ANGLE_DEG -> if (isLong) SwipeType.STRAIGHT_LONG else SwipeType.STRAIGHT_SHORT
            else -> if (isLong) SwipeType.STRAIGHT_LONG else SwipeType.STRAIGHT_SHORT
        }
    }
}
