package com.example.services

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.MainActivity
import com.example.MyGoodLockApp
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Native Quick Settings tile opening the slide-out Side Panel overlay after dismissing the shade.
 */
class SidePanelTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        tileScope.launch { renderTile() }
    }

    override fun onClick() {
        super.onClick()
        val app = application as? MyGoodLockApp ?: return
        tileScope.launch {
            val isPaused = app.container.preferencesRepository.preferences.first().isPaused
            val acc = app.container.serviceRegistry.currentAccessibilityService()
            when {
                isPaused -> {
                    Toast.makeText(this@SidePanelTileService, "Resume Pause all first.", Toast.LENGTH_SHORT).show()
                    renderTile()
                }
                acc == null -> {
                    Toast.makeText(this@SidePanelTileService, "Turn on Accessibility service first.", Toast.LENGTH_SHORT).show()
                    TileServiceCompat.startActivityAndCollapseCompat(
                        this@SidePanelTileService,
                        Intent(this@SidePanelTileService, MainActivity::class.java),
                        requestCode = 203,
                    )
                    renderTile()
                }
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        runCatching {
                            acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                        }
                    }
                    mainHandler.removeCallbacksAndMessages(null)
                    mainHandler.postDelayed({
                        if (!app.container.serviceRegistry.isPaused.value) {
                            acc.openSidePanelNow()
                        }
                    }, 300L)
                }
            }
        }
    }

    private suspend fun renderTile() {
        val tile = qsTile ?: return
        val app = application as? MyGoodLockApp ?: return
        val isPaused = app.container.preferencesRepository.preferences.first().isPaused
        val accReady = app.container.serviceRegistry.currentAccessibilityService() != null
        tile.label = getString(R.string.side_panel_tile_label)
        when {
            isPaused -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Paused"
            }
            !accReady -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Needs Accessibility"
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Open"
            }
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        tileScope.cancel()
        super.onDestroy()
    }
}
