package com.example.services

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.R

/**
 * Native Quick Settings tile toggling the rear flashlight with live CameraManager callback sync.
 */
class TorchTileService : TileService() {

    private var cameraManager: CameraManager? = null
    private var torchCameraId: String? = null
    private var isTorchOn: Boolean = false
    private var callbackRegistered: Boolean = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                isTorchOn = enabled
                renderTile()
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchCameraId) {
                renderTile(unavailable = true)
            }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        val mgr = getSystemService(CameraManager::class.java)
        cameraManager = mgr
        torchCameraId = resolveBackFlashCameraId(mgr)
        if (torchCameraId == null || mgr == null) {
            renderTile(unavailable = true)
            return
        }
        if (!callbackRegistered) {
            runCatching {
                mgr.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
                callbackRegistered = true
            }
        }
        renderTile()
    }

    override fun onClick() {
        super.onClick()
        val mgr = cameraManager ?: getSystemService(CameraManager::class.java)
        val id = torchCameraId ?: resolveBackFlashCameraId(mgr)
        if (mgr == null || id == null) {
            renderTile(unavailable = true)
            return
        }
        runCatching {
            val next = !isTorchOn
            mgr.setTorchMode(id, next)
            isTorchOn = next
            renderTile()
        }.onFailure {
            renderTile(unavailable = true)
        }
    }

    override fun onStopListening() {
        if (callbackRegistered) {
            runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
            callbackRegistered = false
        }
        super.onStopListening()
    }

    private fun resolveBackFlashCameraId(mgr: CameraManager?): String? {
        if (mgr == null) return null
        return runCatching {
            mgr.cameraIdList.firstOrNull { id ->
                val chars = mgr.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
    }

    private fun renderTile(unavailable: Boolean = false) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.torch_tile_label)
        when {
            unavailable -> {
                tile.state = Tile.STATE_UNAVAILABLE
                tile.subtitle = "Unavailable"
            }
            isTorchOn -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = "On"
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Off"
            }
        }
        tile.updateTile()
    }
}
