package com.example.services

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.MyGoodLockApp
import com.example.R

/**
 * Native Quick Settings tile locking the screen cleanly via AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
 * (keeps fingerprint unlock working without Device Admin).
 */
class LockScreenTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        renderTile()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? MyGoodLockApp ?: return
        val acc = app.container.serviceRegistry.currentAccessibilityService()
        if (acc == null) {
            Toast.makeText(this, "Turn on Accessibility service first.", Toast.LENGTH_SHORT).show()
            renderTile()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        }
        runCatching { acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }
    }

    private fun renderTile() {
        val tile = qsTile ?: return
        val app = application as? MyGoodLockApp
        val ready = app?.container?.serviceRegistry?.currentAccessibilityService() != null
        tile.label = getString(R.string.lock_tile_label)
        tile.state = if (ready) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
        tile.subtitle = if (ready) "Ready" else "Needs Accessibility"
        tile.updateTile()
    }
}
