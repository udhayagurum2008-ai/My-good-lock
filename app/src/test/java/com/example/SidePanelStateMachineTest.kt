package com.example

import com.example.services.SidePanelStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidePanelStateMachineTest {

    private var nowMs = 1_000L

    private fun newMachine() = SidePanelStateMachine(
        clockMs = { nowMs },
        transitionCooldownMs = SidePanelStateMachine.DEFAULT_TRANSITION_COOLDOWN_MS,
        outsideDismissCooldownMs = SidePanelStateMachine.DEFAULT_OUTSIDE_DISMISS_COOLDOWN_MS,
    )

    @Test
    fun `defaults enforce 300ms transition and outside dismiss cooldown`() {
        assertEquals(300L, SidePanelStateMachine.DEFAULT_TRANSITION_COOLDOWN_MS)
        assertEquals(300L, SidePanelStateMachine.DEFAULT_OUTSIDE_DISMISS_COOLDOWN_MS)
    }

    @Test
    fun `rapid double tap cannot open twice or immediately close`() {
        val sm = newMachine()
        assertEquals(SidePanelStateMachine.State.CLOSED, sm.state)

        val gen1 = sm.beginOpen()
        assertNotNull(gen1)
        assertEquals(SidePanelStateMachine.State.OPENING, sm.state)
        assertTrue(sm.isOpenOrOpening)

        // Rapid second tap 40 ms later while OPENING must be ignored
        nowMs += 40L
        assertNull(sm.beginOpen())
        assertNull(sm.beginClose(force = false))
        assertFalse(sm.canDismissFromOutsideTouch())
        assertEquals(SidePanelStateMachine.State.OPENING, sm.state)
    }

    @Test
    fun `outside touch blocked during OPENING and within 300ms of opening`() {
        val sm = newMachine()
        val gen = requireNotNull(sm.beginOpen())

        // Still OPENING
        nowMs += 100L
        assertFalse(sm.canDismissFromOutsideTouch())

        // Transitions to OPEN at t = +180ms (< 300ms outside cooldown)
        nowMs += 80L
        assertTrue(sm.markOpen(gen))
        assertEquals(SidePanelStateMachine.State.OPEN, sm.state)
        assertFalse(sm.canDismissFromOutsideTouch())

        // Still blocked at t = +299ms
        nowMs += 119L
        assertFalse(sm.canDismissFromOutsideTouch())

        // Allowed at t = +300ms
        nowMs += 1L
        assertTrue(sm.canDismissFromOutsideTouch())
    }

    @Test
    fun `non-forced close respects 300ms transition cooldown while forced close bypasses it`() {
        val sm = newMachine()
        val gen = requireNotNull(sm.beginOpen())
        assertTrue(sm.markOpen(gen))

        // Immediately after opening (299ms), non-forced close is ignored
        nowMs += 299L
        assertNull(sm.beginClose(force = false))
        assertEquals(SidePanelStateMachine.State.OPEN, sm.state)

        // Forced close (Pause All / Screen Off / explicit button / item click) succeeds immediately
        val closeGen = sm.beginClose(force = true)
        assertNotNull(closeGen)
        assertEquals(SidePanelStateMachine.State.CLOSING, sm.state)
        assertFalse(sm.isOpenOrOpening)

        // Duplicate close while CLOSING is ignored
        assertNull(sm.beginClose(force = true))

        // Complete close -> rapid re-open within 300ms is blocked
        sm.markClosed(closeGen)
        assertEquals(SidePanelStateMachine.State.CLOSED, sm.state)
        nowMs += 299L
        assertNull(sm.beginOpen())

        // After 300ms cooldown expires, opening works again
        nowMs += 1L
        assertNotNull(sm.beginOpen())
    }

    @Test
    fun `stale animation generation cannot clobber a newer state`() {
        val sm = newMachine()
        val openGen1 = requireNotNull(sm.beginOpen())
        assertTrue(sm.markOpen(openGen1))

        nowMs += 400L
        val closeGen1 = requireNotNull(sm.beginClose(force = true))
        sm.markClosed(closeGen1)

        // Stale markOpen from openGen1 must be ignored
        assertFalse(sm.markOpen(openGen1))
        assertEquals(SidePanelStateMachine.State.CLOSED, sm.state)

        // Re-open after cooldown
        nowMs += 300L
        val openGen2 = requireNotNull(sm.beginOpen())
        assertTrue(sm.markOpen(openGen2))

        // Stale markClosed from cancelled closeGen1 must NOT close the newly opened panel
        sm.markClosed(closeGen1)
        assertEquals(SidePanelStateMachine.State.OPEN, sm.state)
        assertTrue(sm.isOpenOrOpening)
    }

    @Test
    fun `resetForShutdown returns to CLOSED and invalidates pending generations`() {
        val sm = newMachine()
        val openGen = requireNotNull(sm.beginOpen())
        sm.resetForShutdown()

        assertEquals(SidePanelStateMachine.State.CLOSED, sm.state)
        assertFalse(sm.isOpenOrOpening)
        assertFalse(sm.markOpen(openGen))
        assertNotNull(sm.beginOpen())
    }
}
