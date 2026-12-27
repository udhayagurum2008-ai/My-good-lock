package com.example

import com.example.core.ActiveServiceRegistry
import com.example.core.PauseAllManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseAllManagerTest {

    @Test
    fun `pause detaches all overlays even when one cleanup throws and updates state flow`() = runTest {
        var persistedPaused = false
        var tileRefreshes = 0
        val cleanupsInvoked = mutableListOf<String>()

        val registry = ActiveServiceRegistry().apply {
            registerOverlayCleanup("edge_gestures") { cleanupsInvoked += "edge_gestures" }
            registerOverlayCleanup("detached_view") {
                cleanupsInvoked += "detached_view"
                throw IllegalArgumentException("View not attached to window manager")
            }
            registerOverlayCleanup("side_panel") { cleanupsInvoked += "side_panel" }
        }

        val manager = PauseAllManager(
            context = null,
            preferencesRepository = null,
            serviceRegistry = registry,
            safetyNotificationHelper = null,
            permissionMonitor = null,
            onPersistPaused = { persistedPaused = it },
            onReadPaused = { persistedPaused },
            onRefreshTiles = { tileRefreshes++ },
        )

        val nowPaused = manager.togglePaused()
        assertTrue(nowPaused)
        assertTrue(manager.isPaused.value)
        assertTrue(registry.isPaused.value)
        assertTrue(persistedPaused)
        assertEquals(1, tileRefreshes)
        assertTrue(cleanupsInvoked.containsAll(listOf("edge_gestures", "detached_view", "side_panel")))

        val resumed = manager.togglePaused()
        assertFalse(resumed)
        assertFalse(manager.isPaused.value)
        assertFalse(registry.isPaused.value)
        assertFalse(persistedPaused)
        assertEquals(2, tileRefreshes)
    }
}
