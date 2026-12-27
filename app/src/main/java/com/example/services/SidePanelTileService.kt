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
import com.example.core.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Native Quick Settings tile opening the slide-out Side Panel overlay.
 * Works independently via OverlayHostService (Display over other apps) OR Accessibility fallback.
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
            val canAttach = acc != null || OverlayHostService.safeCanDrawOverlays(this@SidePanelTileService)
            when {
                isPaused -> {
                    Toast.makeText(this@SidePanelTileService, "Resume Pause all first.", Toast.LENGTH_SHORT).show()
                    renderTile()
                }
                !canAttach -> {
                    Toast.makeText(
                        this@SidePanelTileService,
                        "Allow Display over other apps or Accessibility first.",
                        Toast.LENGTH_SHORT,
                    ).show()
                    TileServiceCompat.startActivityAndCollapseCompat(
                        this@SidePanelTileService,
                        Intent(this@SidePanelTileService, MainActivity::class.java),
                        requestCode = 203,
                    )
                    renderTile()
                }
                else -> {
                    if (acc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        try {
                            acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                        } catch (t: Throwable) {
                            AppLog.w("SidePanelTile", "Dismiss shade failed", t)
                        }
                    }
                    mainHandler.removeCallbacksAndMessages(null)
                    mainHandler.postDelayed({
                        if (!app.container.serviceRegistry.isPaused.value) {
                            app.container.openSidePanelNow(bypassEnabledCheck = true)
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
        val ready = app.container.appOverlayManager.canAttachAnyOverlay()
        tile.label = getString(R.string.side_panel_tile_label)
        when {
            isPaused -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Paused"
            }
            !ready -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Needs overlay"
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
