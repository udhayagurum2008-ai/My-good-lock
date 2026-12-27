package com.example.core

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.data.model.PermissionId
import com.example.services.MyGoodLockAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PermissionStatusItem(
    val id: PermissionId,
    val isGranted: Boolean,
    val statusText: String,
    val usedBySummary: String,
    val requiresRuntimePrompt: Boolean,
    val actionLabel: String,
    val isOptional: Boolean,
    val isSystemConfigurable: Boolean = true,
)

class PermissionMonitor(
    private val context: Context,
    private val deviceCapabilities: DeviceCapabilities,
) {
    private val _statuses = MutableStateFlow<Map<PermissionId, Boolean>>(emptyMap())
    val statuses: StateFlow<Map<PermissionId, Boolean>> = _statuses.asStateFlow()

    init {
        refresh()
    }

    fun refresh(): Map<PermissionId, Boolean> {
        val (bioReady, _) = deviceCapabilities.checkBiometrics()
        val updated = mapOf(
            PermissionId.ACCESSIBILITY to isAccessibilityEnabled(),
            PermissionId.NOTIFICATION_LISTENER to isNotificationListenerEnabled(),
            PermissionId.OVERLAY to isOverlayGranted(),
            PermissionId.POST_NOTIFICATIONS to isPostNotificationsGranted(),
            PermissionId.DND_POLICY to isDndPolicyGranted(),
            PermissionId.MEDIA_ACCESS to true, // SAF & Photo Picker work zero-permission; MediaStore scan asks just-in-time
            PermissionId.LOCAL_NETWORK to isLocalNetworkGranted(),
            PermissionId.BIOMETRICS to bioReady,
            PermissionId.BATTERY_UNRESTRICTED to isIgnoringBatteryOptimizations(),
        )
        _statuses.value = updated
        return updated
    }

    fun isGranted(id: PermissionId): Boolean = _statuses.value[id] ?: false

    fun buildStatusList(): List<PermissionStatusItem> {
        val current = _statuses.value
        val (bioReady, bioLabel) = deviceCapabilities.checkBiometrics()
        val localNetRequired = requiresLocalNetworkRuntimePermission()

        return listOf(
            PermissionStatusItem(
                id = PermissionId.ACCESSIBILITY,
                isGranted = current[PermissionId.ACCESSIBILITY] == true,
                statusText = if (current[PermissionId.ACCESSIBILITY] == true) "Granted" else "Missing",
                usedBySummary = "Used by: Edge gestures, Side panel, Screenshot tool, Lock Screen action",
                requiresRuntimePrompt = false,
                actionLabel = if (current[PermissionId.ACCESSIBILITY] == true) "Manage" else "Fix",
                isOptional = false,
            ),
            PermissionStatusItem(
                id = PermissionId.NOTIFICATION_LISTENER,
                isGranted = current[PermissionId.NOTIFICATION_LISTENER] == true,
                statusText = if (current[PermissionId.NOTIFICATION_LISTENER] == true) "Granted" else "Missing",
                usedBySummary = "Used by: Notification history, Edge glow, Phone log",
                requiresRuntimePrompt = false,
                actionLabel = if (current[PermissionId.NOTIFICATION_LISTENER] == true) "Manage" else "Fix",
                isOptional = true,
            ),
            PermissionStatusItem(
                id = PermissionId.OVERLAY,
                isGranted = current[PermissionId.OVERLAY] == true,
                statusText = if (current[PermissionId.OVERLAY] == true) "Granted" else "Missing",
                usedBySummary = "Used by: Edge glow, Volume panel & Edge touch guard (optional fallback)",
                requiresRuntimePrompt = false,
                actionLabel = if (current[PermissionId.OVERLAY] == true) "Manage" else "Fix",
                isOptional = true,
            ),
            PermissionStatusItem(
                id = PermissionId.POST_NOTIFICATIONS,
                isGranted = current[PermissionId.POST_NOTIFICATIONS] == true,
                statusText = if (current[PermissionId.POST_NOTIFICATIONS] == true) "Granted" else "Optional",
                usedBySummary = "Used by: Pause all notification button",
                requiresRuntimePrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                actionLabel = if (current[PermissionId.POST_NOTIFICATIONS] == true) "Manage" else "Allow",
                isOptional = true,
            ),
            PermissionStatusItem(
                id = PermissionId.DND_POLICY,
                isGranted = current[PermissionId.DND_POLICY] == true,
                statusText = if (current[PermissionId.DND_POLICY] == true) "Granted" else "Optional",
                usedBySummary = "Used by: Sound modes (Class, Home, Sleep) for Silent mode",
                requiresRuntimePrompt = false,
                actionLabel = if (current[PermissionId.DND_POLICY] == true) "Manage" else "Allow",
                isOptional = true,
            ),
            PermissionStatusItem(
                id = PermissionId.LOCAL_NETWORK,
                isGranted = current[PermissionId.LOCAL_NETWORK] == true,
                statusText = when {
                    !localNetRequired -> "Not needed (API 36)"
                    current[PermissionId.LOCAL_NETWORK] == true -> "Granted"
                    else -> "Optional"
                },
                usedBySummary = if (localNetRequired) {
                    "Android 17+ runtime permission for Local Wi-Fi QR Share LAN server (zero external calls)."
                } else {
                    "Not declared or requested on targetSdk 36. Local Wi-Fi QR Share uses LAN sockets only (zero external calls)."
                },
                requiresRuntimePrompt = localNetRequired,
                actionLabel = when {
                    !localNetRequired -> "Info"
                    current[PermissionId.LOCAL_NETWORK] == true -> "Manage"
                    else -> "Allow"
                },
                isOptional = true,
                isSystemConfigurable = localNetRequired,
            ),
            PermissionStatusItem(
                id = PermissionId.BIOMETRICS,
                isGranted = bioReady,
                statusText = bioLabel,
                usedBySummary = "Used by: Optional Notification History fingerprint lock",
                requiresRuntimePrompt = false,
                actionLabel = "Security",
                isOptional = true,
            ),
            PermissionStatusItem(
                id = PermissionId.BATTERY_UNRESTRICTED,
                isGranted = current[PermissionId.BATTERY_UNRESTRICTED] == true,
                statusText = if (current[PermissionId.BATTERY_UNRESTRICTED] == true) "Granted" else "Optional",
                usedBySummary = "Helps One UI 'Never sleeping apps' keep active helpers running",
                requiresRuntimePrompt = false,
                actionLabel = "Fix",
                isOptional = true,
            ),
            PermissionStatusItem(
                id = PermissionId.MEDIA_ACCESS,
                isGranted = true,
                statusText = "Just-in-time",
                usedBySummary = "Screenshots, SAF folder scan & Photo Picker need zero permissions. MediaStore Gallery scan asks only when tapped.",
                requiresRuntimePrompt = false,
                actionLabel = "Info",
                isOptional = true,
                isSystemConfigurable = false,
            ),
        )
    }

    fun isPostNotificationsGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun requiresLocalNetworkRuntimePermission(): Boolean {
        return Build.VERSION.SDK_INT >= ANDROID_17_API_LEVEL &&
            context.applicationInfo.targetSdkVersion >= ANDROID_17_API_LEVEL
    }

    fun isLocalNetworkGranted(): Boolean {
        if (!requiresLocalNetworkRuntimePermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            LOCAL_NETWORK_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isMediaStoreReadGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_IMAGES,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isAccessibilityEnabled(): Boolean {
        return try {
            val expected = ComponentName(context, MyGoodLockAccessibilityService::class.java)
            val enabledList = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            enabledList.split(':').any { raw ->
                ComponentName.unflattenFromString(raw) == expected
            }
        } catch (t: Throwable) {
            AppLog.w("PermissionMonitor", "isAccessibilityEnabled failed", t)
            false
        }
    }

    fun isNotificationListenerEnabled(): Boolean {
        return try {
            NotificationManagerCompat
                .getEnabledListenerPackages(context)
                .contains(context.packageName)
        } catch (t: Throwable) {
            AppLog.w("PermissionMonitor", "isNotificationListenerEnabled failed", t)
            false
        }
    }

    fun isOverlayGranted(): Boolean = try {
        Settings.canDrawOverlays(context)
    } catch (t: Throwable) {
        AppLog.w("PermissionMonitor", "isOverlayGranted failed", t)
        false
    }

    fun isDndPolicyGranted(): Boolean {
        return try {
            context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
        } catch (t: Throwable) {
            AppLog.w("PermissionMonitor", "isDndPolicyGranted failed", t)
            false
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return try {
            context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (t: Throwable) {
            AppLog.w("PermissionMonitor", "isIgnoringBatteryOptimizations failed", t)
            false
        }
    }

    fun openSettingsFor(permissionId: PermissionId): Boolean {
        val packageUri = Uri.fromParts("package", context.packageName, null)
        val candidates: List<Intent> = when (permissionId) {
            PermissionId.POST_NOTIFICATIONS -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
            )
            PermissionId.ACCESSIBILITY -> listOf(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            PermissionId.NOTIFICATION_LISTENER -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            PermissionId.OVERLAY -> listOf(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri),
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            )
            PermissionId.DND_POLICY -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            PermissionId.BIOMETRICS -> listOf(
                Intent(Settings.ACTION_SECURITY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            PermissionId.BATTERY_UNRESTRICTED -> listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
            PermissionId.LOCAL_NETWORK, PermissionId.MEDIA_ACCESS -> listOf(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
            )
        }

        for (intent in candidates) {
            val started = runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    fun openAppDetails(): Boolean {
        val packageUri = Uri.fromParts("package", context.packageName, null)
        return runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openSecuritySettings(): Boolean {
        return runCatching {
            val intent = Intent(Settings.ACTION_SECURITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val ANDROID_17_API_LEVEL = 37
        const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}
