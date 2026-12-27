package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.drawable.toBitmap
import com.example.core.NotificationDeduplicator
import com.example.core.WakeAttributionEngine
import com.example.data.local.EdgeGlowAppDao
import com.example.data.local.EdgeGlowAppEntity
import com.example.data.local.ExcludedNotificationAppDao
import com.example.data.local.ExcludedNotificationAppEntity
import com.example.data.local.NotificationHistoryDao
import com.example.data.local.NotificationHistoryEntity
import com.example.data.local.PhoneLogDao
import com.example.data.local.PhoneLogEventEntity
import com.example.data.model.InstalledAppInfo
import com.example.data.model.PhoneLogEventTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class Phase2Repository(
    private val context: Context,
    private val notificationHistoryDao: NotificationHistoryDao,
    private val excludedNotificationAppDao: ExcludedNotificationAppDao,
    private val edgeGlowAppDao: EdgeGlowAppDao,
    private val phoneLogDao: PhoneLogDao,
) {
    private val deduplicator = NotificationDeduplicator()

    val notificationHistory: Flow<List<NotificationHistoryEntity>> =
        notificationHistoryDao.observeRecent()

    val excludedApps: Flow<List<ExcludedNotificationAppEntity>> =
        excludedNotificationAppDao.observeAll()

    val edgeGlowApps: Flow<List<EdgeGlowAppEntity>> =
        edgeGlowAppDao.observeAll()

    val phoneLogEvents: Flow<List<PhoneLogEventEntity>> =
        phoneLogDao.observeRecent()

    suspend fun recordNotification(
        notificationKey: String,
        packageName: String,
        title: String,
        text: String,
        postedAt: Long,
        retentionDays: Int,
        hasProgress: Boolean = false,
    ): Boolean {
        if (packageName == context.packageName) return false
        if (!deduplicator.shouldRecord(
                notificationKey = notificationKey,
                packageName = packageName,
                title = title,
                text = text,
                postedAtMs = postedAt,
                hasProgress = hasProgress,
            )
        ) {
            return false
        }
        val label = resolveAppLabel(packageName)
        notificationHistoryDao.insert(
            NotificationHistoryEntity(
                notificationKey = notificationKey,
                packageName = packageName,
                appLabel = label,
                title = title,
                text = text,
                postedAt = postedAt,
            ),
        )
        pruneOldEntries(retentionDays)
        return true
    }

    suspend fun markNotificationDismissed(notificationKey: String) {
        notificationHistoryDao.markDismissed(
            key = notificationKey,
            removedAt = System.currentTimeMillis(),
        )
    }

    suspend fun deleteNotification(id: Long) {
        notificationHistoryDao.deleteById(id)
    }

    suspend fun clearAllNotifications() {
        deduplicator.clear()
        notificationHistoryDao.clearAll()
    }

    suspend fun pruneOldEntries(retentionDays: Int) {
        val cutoff = System.currentTimeMillis() - retentionDays.toLong() * 24L * 60L * 60L * 1000L
        notificationHistoryDao.deleteOlderThan(cutoff)
        phoneLogDao.deleteOlderThan(System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L)
    }

    suspend fun isExcluded(packageName: String): Boolean {
        return excludedNotificationAppDao.getAll().any { it.packageName == packageName }
    }

    suspend fun toggleExcludedApp(app: InstalledAppInfo, exclude: Boolean) {
        if (exclude) {
            excludedNotificationAppDao.insert(ExcludedNotificationAppEntity(app.packageName, app.label))
        } else {
            excludedNotificationAppDao.delete(app.packageName)
        }
    }

    suspend fun excludeAll(apps: List<InstalledAppInfo>) {
        excludedNotificationAppDao.insertAll(
            apps.map { ExcludedNotificationAppEntity(it.packageName, it.label) },
        )
    }

    suspend fun removeExcludedApp(packageName: String) {
        excludedNotificationAppDao.delete(packageName)
    }

    suspend fun toggleEdgeGlowApp(app: InstalledAppInfo, include: Boolean) {
        if (include) {
            edgeGlowAppDao.insert(EdgeGlowAppEntity(app.packageName, app.label))
        } else {
            edgeGlowAppDao.delete(app.packageName)
        }
    }

    suspend fun removeEdgeGlowApp(packageName: String) {
        edgeGlowAppDao.delete(packageName)
    }

    suspend fun isAppAllowedForGlow(packageName: String, onlySelected: Boolean): Boolean {
        if (!onlySelected) return true
        return edgeGlowAppDao.getAll().any { it.packageName == packageName }
    }

    suspend fun recordPhoneEvent(
        eventType: String,
        summary: String,
        packageName: String? = null,
        appLabel: String? = null,
    ) {
        val now = System.currentTimeMillis()
        val likelyCause = if (eventType == PhoneLogEventTypes.SCREEN_ON) {
            val recent = phoneLogDao.getRecentSince(now - WakeAttributionEngine.DEFAULT_LOOKBACK_MS)
            WakeAttributionEngine.attributeWake(
                screenOnTimestampMs = now,
                recentEvents = recent,
                lookbackMs = WakeAttributionEngine.DEFAULT_LOOKBACK_MS,
            )
        } else {
            null
        }
        phoneLogDao.insert(
            PhoneLogEventEntity(
                eventType = eventType,
                summary = summary,
                packageName = packageName,
                appLabel = appLabel,
                likelyCause = likelyCause,
                timestamp = now,
            ),
        )
    }

    suspend fun clearPhoneLog() {
        phoneLogDao.clearAll()
    }

    suspend fun detectSensitiveApps(installed: List<InstalledAppInfo>): List<InstalledAppInfo> =
        withContext(Dispatchers.Default) {
            installed.filter { app ->
                val text = "${app.label} ${app.packageName}".lowercase()
                SENSITIVE_KEYWORDS.any { kw -> text.contains(kw) }
            }
        }

    fun resolveAppLabel(packageName: String): String {
        return runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().ifBlank { packageName }
        }.getOrDefault(packageName)
    }

    suspend fun extractDominantIconColor(packageName: String): Int? = withContext(Dispatchers.IO) {
        var scaled: Bitmap? = null
        try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val bmp: Bitmap = if (drawable is BitmapDrawable && drawable.bitmap != null) {
                Bitmap.createScaledBitmap(drawable.bitmap, 16, 16, true).also {
                    if (it != drawable.bitmap) scaled = it
                }
            } else {
                drawable.toBitmap(16, 16).also { scaled = it }
            }
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0L
            for (y in 0 until bmp.height) {
                for (x in 0 until bmp.width) {
                    val pixel = bmp.getPixel(x, y)
                    if (Color.alpha(pixel) < 128) continue
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    val max = maxOf(r, g, b)
                    val min = minOf(r, g, b)
                    if (max < 35 || (min > 225 && max - min < 15)) continue
                    rSum += r
                    gSum += g
                    bSum += b
                    count++
                }
            }
            if (count == 0L) null
            else Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
        } catch (t: Throwable) {
            com.example.core.AppLog.w("Phase2Repo", "extractDominantColor failed for app icon", t)
            null
        } finally {
            scaled?.recycle()
        }
    }

    companion object {
        private val SENSITIVE_KEYWORDS = listOf(
            "bank", "upi", "gpay", "tez", "phonepe", "paytm", "bhim", "yono",
            "hdfc", "icici", "sbi", "axis", "kotak", "authenticator", "authy",
            "bitwarden", "keepass", "1password", "wallet", "cred", "mobikwik",
            "amazonpay", "paypal",
        )
    }
}
