package com.example

import com.example.core.EdgeGestureRecognizer
import com.example.data.model.GestureSide
import com.example.data.model.SwipeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeGestureRecognizerTest {

    @Test
    fun `classifies straight diagonal up and diagonal down for short and long`() {
        assertEquals(SwipeType.STRAIGHT_SHORT, EdgeGestureRecognizer.classify(100f, 10f, isLong = false))
        assertEquals(SwipeType.STRAIGHT_LONG, EdgeGestureRecognizer.classify(150f, -15f, isLong = true))
        assertEquals(SwipeType.UP_SHORT, EdgeGestureRecognizer.classify(100f, -60f, isLong = false))
        assertEquals(SwipeType.UP_LONG, EdgeGestureRecognizer.classify(100f, -100f, isLong = true))
        assertEquals(SwipeType.DOWN_SHORT, EdgeGestureRecognizer.classify(100f, 60f, isLong = false))
        assertEquals(SwipeType.DOWN_LONG, EdgeGestureRecognizer.classify(100f, 100f, isLong = true))
    }

    @Test
    fun `respects inward direction for left and right handles`() {
        val leftInward = EdgeGestureRecognizer.sample(
            side = GestureSide.LEFT,
            rawDxPx = 120f,
            rawDyPx = 0f,
            shortThresholdPx = 40f,
            longThresholdPx = 110f,
        )
        assertTrue(leftInward.crossedShort)
        assertTrue(leftInward.crossedLong)

        val rightOutward = EdgeGestureRecognizer.sample(
            side = GestureSide.RIGHT,
            rawDxPx = 120f, // outward for RIGHT edge
            rawDyPx = 0f,
            shortThresholdPx = 40f,
            longThresholdPx = 110f,
        )
        assertFalse(rightOutward.crossedShort)
        assertFalse(rightOutward.crossedLong)

        val rightShort = EdgeGestureRecognizer.sample(
            side = GestureSide.RIGHT,
            rawDxPx = -60f, // inward for RIGHT edge
            rawDyPx = 0f,
            shortThresholdPx = 40f,
            longThresholdPx = 110f,
        )
        assertTrue(rightShort.crossedShort)
        assertFalse(rightShort.crossedLong)
    }

    @Test
    fun `uses 26 degree diagonal boundary and 108dp long swipe constant`() {
        assertEquals(108f, EdgeGestureRecognizer.LONG_THRESHOLD_DP, 0.001f)
        assertEquals(26.0, EdgeGestureRecognizer.DIAGONAL_ANGLE_DEG, 0.001)
        // tan(27 deg) ~= 0.5095 -> clearly diagonal
        assertEquals(SwipeType.UP_SHORT, EdgeGestureRecognizer.classify(100f, -51f, isLong = false))
        assertEquals(SwipeType.DOWN_LONG, EdgeGestureRecognizer.classify(100f, 51f, isLong = true))
        // tan(25 deg) ~= 0.4663 -> clearly straight
        assertEquals(SwipeType.STRAIGHT_SHORT, EdgeGestureRecognizer.classify(100f, -46f, isLong = false))
        assertEquals(SwipeType.STRAIGHT_LONG, EdgeGestureRecognizer.classify(100f, 46f, isLong = true))
    }
}
