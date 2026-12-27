package com.example.ui.edgetouch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.EdgeTouchGuardAppEntity
import com.example.data.model.EdgeTouchGuardConfig
import com.example.data.model.InstalledAppInfo
import com.example.data.model.ModuleCatalog
import com.example.data.model.PermissionId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EdgeTouchGuardUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val accessibilityReady: Boolean = false,
    val overlayReady: Boolean = false,
    val config: EdgeTouchGuardConfig = EdgeTouchGuardConfig(),
    val excludedApps: List<EdgeTouchGuardAppEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
) {
    val canDrawStrips: Boolean
        get() = accessibilityReady || overlayReady
}

class EdgeTouchGuardViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)

    val uiState: StateFlow<EdgeTouchGuardUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.permissionMonitor.statuses,
        container.phase3Repository.guardExcludedApps,
        combine(installedApps, isLoadingApps) { a, l -> a to l },
    ) { states, prefs, perms, excluded, appPair ->
        val enabled = states.firstOrNull { it.moduleId == ModuleCatalog.ID_EDGE_TOUCH_GUARD }?.enabled == true
        val accAttached = container.serviceRegistry.currentAccessibilityService() != null
        EdgeTouchGuardUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            accessibilityReady = perms[PermissionId.ACCESSIBILITY] == true || accAttached,
            overlayReady = perms[PermissionId.OVERLAY] == true,
            config = prefs.edgeTouchGuardConfig,
            excludedApps = excluded,
            installedApps = appPair.first,
            isLoadingApps = appPair.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = EdgeTouchGuardUiState(),
    )

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_EDGE_TOUCH_GUARD, enabled)
            syncStandaloneOverlayIfNeeded(enabledOverride = enabled)
        }
    }

    fun updateConfig(transform: (EdgeTouchGuardConfig) -> EdgeTouchGuardConfig) {
        viewModelScope.launch {
            val updated = transform(uiState.value.config)
            container.preferencesRepository.updateEdgeTouchGuardConfig(updated)
            syncStandaloneOverlayIfNeeded(configOverride = updated)
        }
    }

    fun loadAppsIfNeeded() {
        if (installedApps.value.isNotEmpty() || isLoadingApps.value) return
        viewModelScope.launch {
            isLoadingApps.value = true
            installedApps.value = container.phase1Repository.loadLaunchableApps(includeIcons = true)
            isLoadingApps.value = false
        }
    }

    fun toggleExcludedApp(app: InstalledAppInfo, exclude: Boolean) {
        viewModelScope.launch {
            container.phase3Repository.toggleGuardExcludedApp(app, exclude)
        }
    }

    fun removeExcludedApp(packageName: String) {
        viewModelScope.launch {
            container.phase3Repository.removeGuardExcludedApp(packageName)
        }
    }

    /**
     * When Accessibility Service is attached, it manages the strips automatically (with
     * foreground app exclusion & screen-off suspend). If only Draw over other apps is
     * granted, update the controller directly as a fallback.
     */
    private fun syncStandaloneOverlayIfNeeded(
        enabledOverride: Boolean? = null,
        configOverride: EdgeTouchGuardConfig? = null,
    ) {
        val accAttached = container.serviceRegistry.currentAccessibilityService() != null
        if (accAttached) return
        if (!container.permissionMonitor.isOverlayGranted()) {
            container.edgeTouchGuardOverlayController.removeAll()
            return
        }
        val state = uiState.value
        container.edgeTouchGuardOverlayController.updateState(
            enabled = enabledOverride ?: state.isEnabled,
            isPaused = state.isPaused,
            isScreenOn = true, // Controller checks live PowerManager.isInteractive
            isExcludedApp = false,
            config = configOverride ?: state.config,
            useAccessibilityOverlay = false,
        )
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EdgeTouchGuardViewModel(container) as T
        }
    }
}
