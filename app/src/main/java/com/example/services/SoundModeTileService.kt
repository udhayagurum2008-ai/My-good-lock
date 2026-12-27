package com.example.services

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.MyGoodLockApp
import com.example.R
import com.example.data.model.ModuleCatalog
import com.example.data.repository.SoundModeApplyResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Native Quick Settings tile cycling through saved Sound Modes (Class -> Home -> Sleep -> ... -> Default).
 * Uses Golden Rule 4 snapshots so cycling back to Default restores the user's exact prior volumes.
 */
class SoundModeTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        tileScope.launch { renderTile() }
    }

    override fun onClick() {
        super.onClick()
        val app = application as? MyGoodLockApp ?: return
        tileScope.launch {
            val isPaused = app.container.preferencesRepository.preferences.first().isPaused
            if (isPaused) {
                Toast.makeText(this@SoundModeTileService, "Resume Pause all first.", Toast.LENGTH_SHORT).show()
                renderTile()
                return@launch
            }
            val repo = app.container.phase3Repository
            repo.ensureDefaultProfilesIfEmpty()
            val profiles = repo.profiles.first()
            if (profiles.isEmpty()) {
                renderTile()
                return@launch
            }

            val currentId = repo.activeSnapshot.first()?.appliedModeId
            val currentIdx = profiles.indexOfFirst { it.id == currentId }
            val nextIdx = currentIdx + 1

            if (currentId != null && nextIdx >= profiles.size) {
                repo.revertSnapshotIfPresent()
                renderTile()
            } else {
                val target = profiles[nextIdx.coerceIn(0, profiles.lastIndex)]
                app.container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_SOUND_MODES, true)
                val result = repo.applySoundMode(target)
                if (result is SoundModeApplyResult.Applied && result.silentSkippedNoDnd) {
                    Toast.makeText(
                        this@SoundModeTileService,
                        "${result.profileName}: Vibrate used (allow DND access for Silent)",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                renderTile()
            }
        }
    }

    private suspend fun renderTile() {
        val tile = qsTile ?: return
        val app = application as? MyGoodLockApp ?: return
        val isPaused = app.container.preferencesRepository.preferences.first().isPaused
        tile.label = getString(R.string.sound_mode_tile_label)
        if (isPaused) {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = "Paused"
            tile.updateTile()
            return
        }
        val repo = app.container.phase3Repository
        val activeSnap = repo.activeSnapshot.first()
        val activeName = if (activeSnap != null) {
            repo.profiles.first().firstOrNull { it.id == activeSnap.appliedModeId }?.name
        } else {
            null
        }
        if (activeName != null) {
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = activeName
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = "Default"
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }
}
