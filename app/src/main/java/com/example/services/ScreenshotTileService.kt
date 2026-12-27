package com.example.services

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.MyGoodLockApp
import com.example.R

/**
 * Native Quick Settings tile capturing a screenshot to Pictures/MyGoodLock
 * after dismissing the notification shade so the shade is not in the capture.
 */
class ScreenshotTileService : TileService() {

    private val mainHandler = Handler(Looper.getMainLooper())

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
        mainHandler.postDelayed({
            acc.captureScreenshot(
                onSuccess = { name ->
                    Toast.makeText(this, "Saved $name to Pictures/MyGoodLock", Toast.LENGTH_SHORT).show()
                },
                onError = { msg ->
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                },
            )
        }, 420L)
    }

    private fun renderTile() {
        val tile = qsTile ?: return
        val app = application as? MyGoodLockApp
        val ready = app?.container?.serviceRegistry?.currentAccessibilityService() != null
        tile.label = getString(R.string.screenshot_tile_label)
        tile.state = if (ready) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
        tile.subtitle = if (ready) "Ready" else "Needs Accessibility"
        tile.updateTile()
    }
}
