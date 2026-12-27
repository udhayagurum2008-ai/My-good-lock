package com.example.services

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/**
 * API 34+ compliant TileService activity launch helper.
 * Uses startActivityAndCollapse(PendingIntent) on API 34+ and legacy Intent overload only on API 30-33.
 */
object TileServiceCompat {
    @SuppressLint("StartActivityAndCollapseDeprecated")
    fun startActivityAndCollapseCompat(
        tileService: TileService,
        intent: Intent,
        requestCode: Int = 100,
    ) {
        val launchIntent = Intent(intent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    tileService,
                    requestCode,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                tileService.startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                tileService.startActivityAndCollapse(launchIntent)
            }
        }
    }
}
