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

/**
 * Native Quick Settings tile capturing a screenshot to Pictures/MyGoodLock
 * after collapsing the notification shade. Uses API 34+ startActivityAndCollapse(PendingIntent)
 * when Accessibility permission needs to be opened.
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
        if (app.container.serviceRegistry.isPaused.value) {
            Toast.makeText(this, "Resume Pause all first.", Toast.LENGTH_SHORT).show()
            renderTile()
            return
        }
        val acc = app.container.serviceRegistry.currentAccessibilityService()
        if (acc == null) {
            Toast.makeText(this, "Turn on Accessibility service first.", Toast.LENGTH_SHORT).show()
            TileServiceCompat.startActivityAndCollapseCompat(
                this,
                Intent(this, MainActivity::class.java),
                requestCode = 202,
            )
            renderTile()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE) }
        }
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (app.container.serviceRegistry.isPaused.value) return@postDelayed
            acc.captureScreenshot(
                showFloatingPreview = true,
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
        val paused = app?.container?.serviceRegistry?.isPaused?.value == true
        val ready = app?.container?.serviceRegistry?.currentAccessibilityService() != null
        tile.label = getString(R.string.screenshot_tile_label)
        when {
            paused -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Paused"
            }
            ready -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Ready"
            }
            else -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Needs Accessibility"
            }
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
