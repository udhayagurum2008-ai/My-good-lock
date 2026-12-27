package com.example.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.services.PauseAllReceiver

class SafetyNotificationHelper(private val context: Context) {

    fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.safety_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.safety_channel_description)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    fun buildNotification(isPaused: Boolean): android.app.Notification {
        ensureChannel()
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            context,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val actionIntent = Intent(context, PauseAllReceiver::class.java).apply {
            action = if (isPaused) ACTION_RESUME_ALL else ACTION_PAUSE_ALL
        }
        val actionPending = PendingIntent.getBroadcast(
            context,
            if (isPaused) REQ_RESUME else REQ_PAUSE,
            actionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (isPaused) {
            context.getString(R.string.safety_notification_title_paused)
        } else {
            context.getString(R.string.safety_notification_title_active)
        }
        val body = if (isPaused) {
            context.getString(R.string.safety_notification_body_paused)
        } else {
            context.getString(R.string.safety_notification_body_active)
        }
        val actionLabel = if (isPaused) {
            context.getString(R.string.action_resume)
        } else {
            context.getString(R.string.action_pause_all)
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pause_tile)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openAppPending)
            .setOngoing(!isPaused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(R.drawable.ic_pause_tile, actionLabel, actionPending)
            .build()
    }

    fun showOrUpdate(isPaused: Boolean): Boolean {
        ensureChannel()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }

        val notification = buildNotification(isPaused)

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (t: Throwable) {
            AppLog.w("SafetyNotification", "notify() failed", t)
            false
        }
    }

    fun cancel() {
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        } catch (t: Throwable) {
            AppLog.w("SafetyNotification", "cancel() failed", t)
        }
    }

    companion object {
        const val CHANNEL_ID = "safety_controls_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_PAUSE_ALL = "com.personal.mygoodlock.ACTION_PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.personal.mygoodlock.ACTION_RESUME_ALL"
        private const val REQ_OPEN_APP = 10
        private const val REQ_PAUSE = 11
        private const val REQ_RESUME = 12
    }
}
