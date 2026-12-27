package com.example.services

/**
 * Pure Kotlin synchronized state machine preventing Side Panel open/close flicker loops.
 *
 * State transitions:
 *   CLOSED -> OPENING -> OPEN -> CLOSING -> CLOSED
 *
 * Guards:
 * - 250 ms transition debounce so rapid double-taps or duplicate callbacks cannot oscillate.
 * - 300 ms outside-touch/scrim dismiss cooldown after entering OPENING so the tap gesture
 *   that opened the panel (or residual One UI focus/touch events) can never immediately close it.
 */
class SidePanelStateMachine(
    private val clockMs: () -> Long,
    private val transitionCooldownMs: Long = DEFAULT_TRANSITION_COOLDOWN_MS,
    private val outsideDismissCooldownMs: Long = DEFAULT_OUTSIDE_DISMISS_COOLDOWN_MS,
) {
    enum class State {
        CLOSED,
        OPENING,
        OPEN,
        CLOSING,
    }

    private var _state: State = State.CLOSED
    private var lastTransitionAtMs: Long = -10_000L
    private var openedAtMs: Long = -10_000L
    private var activeGeneration: Long = 0L

    val state: State
        @Synchronized get() = _state

    val generation: Long
        @Synchronized get() = activeGeneration

    val isOpenOrOpening: Boolean
        @Synchronized get() = _state == State.OPEN || _state == State.OPENING

    /**
     * Attempts to begin opening the panel. Returns a positive generation ID if permitted,
     * or null if ignored due to current state or transition cooldown.
     */
    @Synchronized
    fun beginOpen(): Long? {
        val now = clockMs()
        if (_state != State.CLOSED) return null
        if (now - lastTransitionAtMs < transitionCooldownMs) return null
        _state = State.OPENING
        lastTransitionAtMs = now
        openedAtMs = now
        activeGeneration++
        return activeGeneration
    }

    /**
     * Marks an in-progress open transition as OPEN (only if generation still matches).
     */
    @Synchronized
    fun markOpen(gen: Long): Boolean {
        if (gen != activeGeneration || _state != State.OPENING) return false
        _state = State.OPEN
        return true
    }

    /**
     * Checks whether a scrim/outside touch is allowed to close the panel right now.
     * Strictly blocked during OPENING or within [outsideDismissCooldownMs] of opening.
     */
    @Synchronized
    fun canDismissFromOutsideTouch(): Boolean {
        if (_state != State.OPEN) return false
        return (clockMs() - openedAtMs) >= outsideDismissCooldownMs
    }

    /**
     * Attempts to begin closing the panel.
     * - [force] bypasses cooldown for safety paths (Pause all, Screen Off, Service destroy,
     *   or user tapping an item / explicit X / Back key).
     */
    @Synchronized
    fun beginClose(force: Boolean = false): Long? {
        val now = clockMs()
        if (_state == State.CLOSED) return null
        if (_state == State.CLOSING) return null
        if (!force && (_state != State.OPEN || now - lastTransitionAtMs < transitionCooldownMs)) {
            return null
        }
        _state = State.CLOSING
        lastTransitionAtMs = now
        activeGeneration++
        return activeGeneration
    }

    /**
     * Completes close transition (or cancels an aborted open attempt) back to CLOSED.
     */
    @Synchronized
    fun markClosed(gen: Long? = null) {
        if (gen != null && gen != activeGeneration) return
        _state = State.CLOSED
        lastTransitionAtMs = clockMs()
    }

    @Synchronized
    fun resetForShutdown() {
        _state = State.CLOSED
        lastTransitionAtMs = -10_000L
        openedAtMs = -10_000L
        activeGeneration++
    }

    companion object {
        const val DEFAULT_TRANSITION_COOLDOWN_MS = 300L
        const val DEFAULT_OUTSIDE_DISMISS_COOLDOWN_MS = 300L
    }
}
