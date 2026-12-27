package com.example

import com.example.core.ModuleFaultBoundary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModuleFaultBoundaryTest {

    @Test
    fun `runGuarded isolates failing module and keeps sibling alive`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val recorded = mutableListOf<Triple<String, String, String>>()
        val disabled = mutableListOf<String>()

        val boundary = ModuleFaultBoundary(
            onRecordFault = { modId, type, msg -> recorded += Triple(modId, type, msg) },
            onModuleDisabled = { modId -> disabled += modId },
            ioDispatcher = dispatcher,
        )

        val failedResult = boundary.runGuarded("edge_glow") {
            throw IllegalStateException("Simulated overlay failure")
        }
        val siblingResult = boundary.runGuarded("edge_gestures") {
            "healthy"
        }
        advanceUntilIdle()

        assertNull(failedResult)
        assertEquals("healthy", siblingResult)
        assertEquals(listOf("edge_glow"), disabled)
        assertEquals(1, recorded.size)
        assertEquals("edge_glow", recorded.first().first)
        assertEquals("IllegalStateException", recorded.first().second)
        assertTrue(recorded.first().third.contains("Simulated"))
        boundary.close()
    }

    @Test
    fun `launchGuarded catches async crash without crashing sibling coroutine`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val recorded = mutableListOf<String>()
        val disabled = mutableListOf<String>()
        var siblingCompleted = false

        val boundary = ModuleFaultBoundary(
            onRecordFault = { modId, _, _ -> recorded += modId },
            onModuleDisabled = { modId -> disabled += modId },
            ioDispatcher = dispatcher,
        )

        boundary.launchGuarded("notification_history", this, dispatcher) {
            delay(10)
            error("Room insert boom")
        }
        boundary.launchGuarded("phone_log", this, dispatcher) {
            delay(25)
            siblingCompleted = true
        }
        advanceUntilIdle()

        assertTrue(siblingCompleted)
        assertEquals(listOf("notification_history"), disabled)
        assertEquals(listOf("notification_history"), recorded)
        boundary.close()
    }
}
