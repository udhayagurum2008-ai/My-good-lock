package com.example.services

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MyGoodLockApp
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Quick Settings tile named "Pause all" that works completely without Shizuku.
 * Immediately stops every overlay and hook when toggled ON (paused).
 */
class PauseAllTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        tileScope.launch {
            val app = application as? MyGoodLockApp ?: return@launch
            val isPaused = app.container.preferencesRepository.preferences.first().isPaused
            renderTile(isPaused)
        }
    }

    override fun onClick() {
        super.onClick()
        val app = application as? MyGoodLockApp ?: return
        tileScope.launch {
            val nowPaused = app.container.pauseAllManager.togglePaused()
            renderTile(nowPaused)
        }
    }

    private fun renderTile(isPaused: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.pause_all_tile_label)
        tile.subtitle = if (isPaused) {
            getString(R.string.pause_all_tile_active)
        } else {
            getString(R.string.pause_all_tile_ready)
        }
        tile.state = if (isPaused) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }
}
