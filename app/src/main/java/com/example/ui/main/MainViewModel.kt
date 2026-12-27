package com.example.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.DeviceCapabilitySnapshot
import com.example.core.PermissionStatusItem
import com.example.data.model.ModuleCatalog
import com.example.data.model.ModuleCategory
import com.example.data.model.ModuleUiItem
import com.example.data.model.PermissionId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingPermissionPrompt(
    val permissionId: PermissionId,
    val title: String,
    val explanation: String,
    val neverTouchesNote: String,
    val moduleIdToEnable: String? = null,
    val requestRuntimePostNotifications: Boolean = false,
)

data class MainUiState(
    val modules: List<ModuleUiItem> = emptyList(),
    val filteredModules: List<ModuleUiItem> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: ModuleCategory? = null,
    val isPaused: Boolean = false,
    val safetyNotificationEnabled: Boolean = false,
    val followWallpaperAccent: Boolean = false,
    val permissions: List<PermissionStatusItem> = emptyList(),
    val savedSystemSettingsCount: Int = 0,
    val deviceCapabilities: DeviceCapabilitySnapshot? = null,
    val accessibilityConnected: Boolean = false,
    val notificationListenerConnected: Boolean = false,
    val faultLogs: List<com.example.data.local.ModuleFaultLogEntity> = emptyList(),
    val pendingPermissionPrompt: PendingPermissionPrompt? = null,
    val selectedPlannedModule: ModuleUiItem? = null,
    val showRestoreAllDialog: Boolean = false,
) {
    val activeModuleCount: Int
        get() = modules.count { it.isEnabled && !isPaused }
    val anyModuleEnabledOrPaused: Boolean
        get() = isPaused || modules.any { it.isEnabled }
    val grantedPermissionCount: Int
        get() = permissions.count { it.isGranted }
    val totalPermissionCount: Int
        get() = permissions.size
}

class MainViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedCategory = MutableStateFlow<ModuleCategory?>(null)
    private val pendingPermissionPrompt = MutableStateFlow<PendingPermissionPrompt?>(null)
    private val selectedPlannedModule = MutableStateFlow<ModuleUiItem?>(null)
    private val showRestoreAllDialog = MutableStateFlow(false)
    private val deviceSnapshot = MutableStateFlow(container.deviceCapabilities.inspect())

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val baseDataFlow = combine(
        container.moduleRepository.modules,
        container.preferencesRepository.preferences,
        container.permissionMonitor.statuses,
        container.restoreAllManager.savedSettingsCount,
    ) { modules, prefs, _, savedCount ->
        BaseData(
            modules = modules,
            isPaused = prefs.isPaused,
            safetyNotificationEnabled = prefs.safetyNotificationEnabled,
            followWallpaperAccent = prefs.followWallpaperAccent,
            savedSettingsCount = savedCount,
        )
    }

    private val overlayUiFlow = combine(
        searchQuery,
        selectedCategory,
        pendingPermissionPrompt,
        selectedPlannedModule,
        showRestoreAllDialog,
    ) { query, category, prompt, planned, restoreDialog ->
        OverlayUi(query, category, prompt, planned, restoreDialog)
    }

    private val serviceConnectionFlow = combine(
        container.serviceRegistry.accessibilityConnected,
        container.serviceRegistry.notificationListenerConnected,
        deviceSnapshot,
        container.database.moduleFaultLogDao().observeRecent(),
    ) { acc, nl, caps, logs -> ServiceInfo(acc, nl, caps, logs) }

    val uiState: StateFlow<MainUiState> = combine(
        baseDataFlow,
        overlayUiFlow,
        serviceConnectionFlow,
    ) { base, overlay, serviceInfo ->
        val filtered = filterModules(base.modules, overlay.query, overlay.category)
        MainUiState(
            modules = base.modules,
            filteredModules = filtered,
            searchQuery = overlay.query,
            selectedCategory = overlay.category,
            isPaused = base.isPaused,
            safetyNotificationEnabled = base.safetyNotificationEnabled,
            followWallpaperAccent = base.followWallpaperAccent,
            permissions = container.permissionMonitor.buildStatusList(),
            savedSystemSettingsCount = base.savedSettingsCount,
            deviceCapabilities = serviceInfo.caps,
            accessibilityConnected = serviceInfo.acc,
            notificationListenerConnected = serviceInfo.nl,
            faultLogs = serviceInfo.logs,
            pendingPermissionPrompt = overlay.prompt,
            selectedPlannedModule = overlay.planned,
            showRestoreAllDialog = overlay.restoreDialog,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(
            permissions = container.permissionMonitor.buildStatusList(),
            deviceCapabilities = deviceSnapshot.value,
        ),
    )

    fun clearFaultLogs() {
        viewModelScope.launch {
            container.database.moduleFaultLogDao().clearAll()
            _events.tryEmit("Local fault log cleared.")
        }
    }

    fun refreshSystemState() {
        container.permissionMonitor.refresh()
        deviceSnapshot.value = container.deviceCapabilities.inspect()
        viewModelScope.launch {
            container.pauseAllManager.syncSafetyNotification()
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onSelectCategory(category: ModuleCategory?) {
        selectedCategory.value = category
    }

    fun setFollowWallpaperAccent(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setFollowWallpaperAccent(enabled)
        }
    }

    fun onTogglePauseAll() {
        viewModelScope.launch {
            val nowPaused = container.pauseAllManager.togglePaused()
            _events.tryEmit(
                if (nowPaused) "All overlays and helpers paused."
                else "Pause removed. Enabled helpers are active again.",
            )
        }
    }

    fun onModuleToggle(item: ModuleUiItem, enable: Boolean) {
        val definition = item.definition
        if (item.unsupportedReason != null) {
            _events.tryEmit(item.unsupportedReason)
            return
        }

        if (!definition.isImplemented) {
            selectedPlannedModule.value = item
            return
        }

        viewModelScope.launch {
            when (definition.id) {
                ModuleCatalog.ID_SAFETY_NOTIFICATION -> {
                    if (enable && !container.permissionMonitor.isPostNotificationsGranted()) {
                        pendingPermissionPrompt.value = PendingPermissionPrompt(
                            permissionId = PermissionId.POST_NOTIFICATIONS,
                            title = "Allow notifications?",
                            explanation = PermissionId.POST_NOTIFICATIONS.shortReason,
                            neverTouchesNote = PermissionId.POST_NOTIFICATIONS.neverTouchesNote,
                            moduleIdToEnable = definition.id,
                            requestRuntimePostNotifications = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU,
                        )
                    } else {
                        val applied = container.pauseAllManager.setSafetyNotificationEnabled(enable)
                        if (applied) {
                            _events.tryEmit(
                                if (enable) "Pause all notification turned on."
                                else "Pause all notification turned off.",
                            )
                        } else {
                            _events.tryEmit("Notification permission is needed first.")
                        }
                    }
                }

                ModuleCatalog.ID_ACCESSIBILITY_CORE,
                ModuleCatalog.ID_NOTIFICATION_CORE,
                ModuleCatalog.ID_EDGE_GESTURES,
                ModuleCatalog.ID_SCREENSHOT_TOOL,
                ModuleCatalog.ID_SIDE_PANEL,
                ModuleCatalog.ID_NOTIFICATION_HISTORY,
                ModuleCatalog.ID_EDGE_GLOW,
                ModuleCatalog.ID_PHONE_LOG,
                ModuleCatalog.ID_EDGE_TOUCH_GUARD,
                ModuleCatalog.ID_VOLUME_PANEL,
                ModuleCatalog.ID_SOUND_MODES,
                ModuleCatalog.ID_QUICK_TILES,
                ModuleCatalog.ID_QR_SHARE,
                ModuleCatalog.ID_MEDIA_CLEANER,
                ModuleCatalog.ID_BACKUP_RESTORE -> {
                    if (enable) {
                        val missing = container.moduleRepository.getMissingPermissionsFor(definition.id)
                        if (missing.isNotEmpty()) {
                            val first = missing.first()
                            container.moduleRepository.setModuleEnabled(definition.id, true)
                            pendingPermissionPrompt.value = PendingPermissionPrompt(
                                permissionId = first,
                                title = "Allow ${first.title}?",
                                explanation = first.shortReason,
                                neverTouchesNote = first.neverTouchesNote,
                                moduleIdToEnable = definition.id,
                            )
                        } else {
                            container.moduleRepository.setModuleEnabled(definition.id, true)
                            _events.tryEmit("${definition.name} turned on.")
                        }
                    } else {
                        container.moduleRepository.setModuleEnabled(definition.id, false)
                        _events.tryEmit("${definition.name} turned off.")
                    }
                }
            }
        }
    }

    fun onModuleCardTap(item: ModuleUiItem) {
        if (!item.definition.isImplemented || item.unsupportedReason != null) {
            selectedPlannedModule.value = item
            return
        }
        val missing = item.missingPermissions.firstOrNull()
        if (missing != null && item.isEnabled) {
            pendingPermissionPrompt.value = PendingPermissionPrompt(
                permissionId = missing,
                title = "Fix ${missing.title}",
                explanation = missing.shortReason,
                neverTouchesNote = missing.neverTouchesNote,
                moduleIdToEnable = item.definition.id,
                requestRuntimePostNotifications = missing == PermissionId.POST_NOTIFICATIONS &&
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU,
            )
        } else {
            selectedPlannedModule.value = item
        }
    }

    fun onPermissionActionClick(permissionItem: PermissionStatusItem) {
        if (!permissionItem.isSystemConfigurable) {
            _events.tryEmit("${permissionItem.id.title}: ${permissionItem.usedBySummary}")
            return
        }
        pendingPermissionPrompt.value = PendingPermissionPrompt(
            permissionId = permissionItem.id,
            title = "Why ${permissionItem.id.title} is needed",
            explanation = permissionItem.id.shortReason,
            neverTouchesNote = permissionItem.id.neverTouchesNote,
            requestRuntimePostNotifications = permissionItem.requiresRuntimePrompt && !permissionItem.isGranted,
        )
    }

    fun dismissPermissionPrompt() {
        pendingPermissionPrompt.value = null
    }

    fun onPermissionPromptConfirmed(
        prompt: PendingPermissionPrompt,
        launchRuntimeNotificationPermission: () -> Unit,
    ) {
        pendingPermissionPrompt.value = null
        if (prompt.requestRuntimePostNotifications) {
            launchRuntimeNotificationPermission()
            return
        }
        val opened = container.permissionMonitor.openSettingsFor(prompt.permissionId)
        if (!opened) {
            _events.tryEmit("Not supported on this phone: settings page could not be opened.")
        }
    }

    fun onRuntimeNotificationPermissionResult(granted: Boolean) {
        container.permissionMonitor.refresh()
        if (granted) {
            viewModelScope.launch {
                val applied = container.pauseAllManager.setSafetyNotificationEnabled(true)
                if (applied) {
                    _events.tryEmit("Pause all notification enabled.")
                }
            }
        } else {
            _events.tryEmit("Notifications denied. You can still use the Pause all quick tile.")
        }
    }

    fun dismissPlannedModuleSheet() {
        selectedPlannedModule.value = null
    }

    fun openRestoreAllDialog() {
        showRestoreAllDialog.value = true
    }

    fun dismissRestoreAllDialog() {
        showRestoreAllDialog.value = false
    }

    fun confirmRestoreAll() {
        showRestoreAllDialog.value = false
        viewModelScope.launch {
            val summary = container.restoreAllManager.restoreAll()
            container.pauseAllManager.requestTileRefresh()
            val message = when {
                summary.failedSystemSettings > 0 ->
                    "Modules turned off. Restored ${summary.restoredSystemSettings}; ${summary.failedSystemSettings} need manual check."
                summary.restoredSystemSettings > 0 ->
                    "Restored ${summary.restoredSystemSettings} saved system setting(s) and turned off all modules."
                else ->
                    "All modules turned off. No system settings had been changed."
            }
            _events.tryEmit(message)
        }
    }

    fun openAppDetails() {
        if (!container.permissionMonitor.openAppDetails()) {
            _events.tryEmit("Could not open App Info on this device.")
        }
    }

    fun openSecuritySettings() {
        if (!container.permissionMonitor.openSecuritySettings()) {
            _events.tryEmit("Could not open Security settings on this device.")
        }
    }

    private fun filterModules(
        modules: List<ModuleUiItem>,
        query: String,
        category: ModuleCategory?,
    ): List<ModuleUiItem> {
        val trimmed = query.trim().lowercase()
        return modules.filter { item ->
            val categoryMatch = category == null || item.definition.category == category
            if (!categoryMatch) return@filter false
            if (trimmed.isEmpty()) return@filter true

            item.definition.name.lowercase().contains(trimmed) ||
                item.definition.description.lowercase().contains(trimmed) ||
                item.definition.category.label.lowercase().contains(trimmed) ||
                item.status.label.lowercase().contains(trimmed) ||
                "phase ${item.definition.phase}".contains(trimmed) ||
                item.definition.searchableSettings.any { it.lowercase().contains(trimmed) }
        }
    }

    private data class BaseData(
        val modules: List<ModuleUiItem>,
        val isPaused: Boolean,
        val safetyNotificationEnabled: Boolean,
        val followWallpaperAccent: Boolean,
        val savedSettingsCount: Int,
    )

    private data class OverlayUi(
        val query: String,
        val category: ModuleCategory?,
        val prompt: PendingPermissionPrompt?,
        val planned: ModuleUiItem?,
        val restoreDialog: Boolean,
    )

    private data class ServiceInfo(
        val acc: Boolean,
        val nl: Boolean,
        val caps: DeviceCapabilitySnapshot?,
        val logs: List<com.example.data.local.ModuleFaultLogEntity>,
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(container) as T
        }
    }
}
