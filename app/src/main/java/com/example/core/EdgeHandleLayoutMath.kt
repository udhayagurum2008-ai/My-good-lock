package com.example.core

import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.SidePanelConfig
import kotlin.math.abs

/**
 * Pure Kotlin helper detecting vertical overlap between Side Panel tab and Edge Gesture handles
 * on the same screen edge, and calculating a safe non-overlapping Y offset.
 */
object EdgeHandleLayoutMath {
    private const val REFERENCE_SCREEN_HEIGHT_DP = 800f
    private const val MIN_Y = 0.15f
    private const val MAX_Y = 0.85f
    private const val GAP_FRACTION = 0.04f

    fun handlesOverlap(
        sidePanelEnabled: Boolean,
        sidePanelConfig: SidePanelConfig,
        edgeGesturesEnabled: Boolean,
        gestureConfig: GestureConfig,
        screenHeightDp: Float = REFERENCE_SCREEN_HEIGHT_DP,
    ): Boolean {
        if (!sidePanelEnabled || !sidePanelConfig.showTab || !edgeGesturesEnabled) return false
        val sameSideEnabled = when (sidePanelConfig.side) {
            GestureSide.LEFT -> gestureConfig.leftEnabled
            GestureSide.RIGHT -> gestureConfig.rightEnabled
        }
        if (!sameSideEnabled) return false

        val safeScreenDp = screenHeightDp.coerceAtLeast(400f)
        val panelHalf = (sidePanelConfig.tabHeightDp / safeScreenDp) / 2f
        val gestureHalf = (gestureConfig.heightDp / safeScreenDp) / 2f
        val distance = abs(sidePanelConfig.verticalPositionPercent - gestureConfig.verticalPositionPercent)
        return distance < (panelHalf + gestureHalf + 0.01f)
    }

    /**
     * Suggests a safe verticalPositionPercent (0.15..0.85) for the Edge Gesture handle
     * so it sits cleanly above or below the Side Panel tab without colliding.
     */
    fun suggestNonOverlappingGestureY(
        sidePanelConfig: SidePanelConfig,
        gestureConfig: GestureConfig,
        screenHeightDp: Float = REFERENCE_SCREEN_HEIGHT_DP,
    ): Float {
        val safeScreenDp = screenHeightDp.coerceAtLeast(400f)
        val panelHalf = (sidePanelConfig.tabHeightDp / safeScreenDp) / 2f
        val gestureHalf = (gestureConfig.heightDp / safeScreenDp) / 2f
        val neededDelta = panelHalf + gestureHalf + GAP_FRACTION

        val candidateBelow = sidePanelConfig.verticalPositionPercent + neededDelta
        val candidateAbove = sidePanelConfig.verticalPositionPercent - neededDelta

        return when {
            sidePanelConfig.verticalPositionPercent <= 0.5f && candidateBelow <= MAX_Y -> candidateBelow
            candidateAbove >= MIN_Y -> candidateAbove
            candidateBelow <= MAX_Y -> candidateBelow
            else -> if (sidePanelConfig.verticalPositionPercent <= 0.5f) MAX_Y else MIN_Y
        }.coerceIn(MIN_Y, MAX_Y)
    }

    /**
     * Suggests a safe verticalPositionPercent (0.15..0.85) for the Side Panel tab
     * relative to the existing Edge Gesture handle.
     */
    fun suggestNonOverlappingSidePanelY(
        sidePanelConfig: SidePanelConfig,
        gestureConfig: GestureConfig,
        screenHeightDp: Float = REFERENCE_SCREEN_HEIGHT_DP,
    ): Float {
        val safeScreenDp = screenHeightDp.coerceAtLeast(400f)
        val panelHalf = (sidePanelConfig.tabHeightDp / safeScreenDp) / 2f
        val gestureHalf = (gestureConfig.heightDp / safeScreenDp) / 2f
        val neededDelta = panelHalf + gestureHalf + GAP_FRACTION

        val candidateAbove = gestureConfig.verticalPositionPercent - neededDelta
        val candidateBelow = gestureConfig.verticalPositionPercent + neededDelta

        return when {
            gestureConfig.verticalPositionPercent >= 0.5f && candidateAbove >= MIN_Y -> candidateAbove
            candidateBelow <= MAX_Y -> candidateBelow
            candidateAbove >= MIN_Y -> candidateAbove
            else -> if (gestureConfig.verticalPositionPercent >= 0.5f) MIN_Y else MAX_Y
        }.coerceIn(MIN_Y, MAX_Y)
    }
}
