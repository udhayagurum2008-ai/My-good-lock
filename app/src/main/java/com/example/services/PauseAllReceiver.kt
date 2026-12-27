package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MyGoodLockApp
import com.example.core.AppLog
import com.example.core.SafetyNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PauseAllReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? MyGoodLockApp ?: return
        val pendingResult = goAsync()
        val shouldPause = when (intent?.action) {
            SafetyNotificationHelper.ACTION_PAUSE_ALL -> true
            SafetyNotificationHelper.ACTION_RESUME_ALL -> false
            else -> {
                pendingResult.finish()
                return
            }
        }
        // Run on Main.immediate so synchronous overlay detach calls stay on the Main Looper.
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                app.container.pauseAllManager.setPaused(shouldPause)
            } catch (t: Throwable) {
                AppLog.e("PauseAllReceiver", "Failed to toggle pause=$shouldPause", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
