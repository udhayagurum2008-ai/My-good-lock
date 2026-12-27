package com.example

import com.example.core.EdgeHandleLayoutMath
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.SidePanelConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeHandleLayoutMathTest {

    @Test
    fun `detects overlap when both handles share same edge and vertical span`() {
        val sidePanel = SidePanelConfig(side = GestureSide.RIGHT, verticalPositionPercent = 0.45f, tabHeightDp = 96f, showTab = true)
        val gesture = GestureConfig(rightEnabled = true, verticalPositionPercent = 0.55f, heightDp = 180f)
        assertTrue(
            EdgeHandleLayoutMath.handlesOverlap(
                sidePanelEnabled = true,
                sidePanelConfig = sidePanel,
                edgeGesturesEnabled = true,
                gestureConfig = gesture,
            ),
        )
    }

    @Test
    fun `ignores overlap on opposite edges or when tab hidden`() {
        val sidePanel = SidePanelConfig(side = GestureSide.LEFT, verticalPositionPercent = 0.50f, tabHeightDp = 96f, showTab = true)
        val gesture = GestureConfig(leftEnabled = false, rightEnabled = true, verticalPositionPercent = 0.50f, heightDp = 180f)
        assertFalse(
            EdgeHandleLayoutMath.handlesOverlap(
                sidePanelEnabled = true,
                sidePanelConfig = sidePanel,
                edgeGesturesEnabled = true,
                gestureConfig = gesture,
            ),
        )
        assertFalse(
            EdgeHandleLayoutMath.handlesOverlap(
                sidePanelEnabled = true,
                sidePanelConfig = sidePanel.copy(showTab = false),
                edgeGesturesEnabled = true,
                gestureConfig = gesture.copy(leftEnabled = true),
            ),
        )
    }

    @Test
    fun `auto offset separates overlapping handles cleanly`() {
        val sidePanel = SidePanelConfig(side = GestureSide.RIGHT, verticalPositionPercent = 0.45f, tabHeightDp = 96f, showTab = true)
        val gesture = GestureConfig(rightEnabled = true, verticalPositionPercent = 0.50f, heightDp = 180f)

        val safeGestureY = EdgeHandleLayoutMath.suggestNonOverlappingGestureY(sidePanel, gesture)
        assertFalse(
            EdgeHandleLayoutMath.handlesOverlap(
                sidePanelEnabled = true,
                sidePanelConfig = sidePanel,
                edgeGesturesEnabled = true,
                gestureConfig = gesture.copy(verticalPositionPercent = safeGestureY),
            ),
        )

        val safePanelY = EdgeHandleLayoutMath.suggestNonOverlappingSidePanelY(sidePanel, gesture)
        assertFalse(
            EdgeHandleLayoutMath.handlesOverlap(
                sidePanelEnabled = true,
                sidePanelConfig = sidePanel.copy(verticalPositionPercent = safePanelY),
                edgeGesturesEnabled = true,
                gestureConfig = gesture,
            ),
        )
    }
}
