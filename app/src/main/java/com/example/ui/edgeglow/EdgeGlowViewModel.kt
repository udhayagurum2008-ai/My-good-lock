package com.example.ui.edgeglow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.EdgeGlowAppEntity
import com.example.data.model.EdgeGlowConfig
import com.example.data.model.InstalledAppInfo
import com.example.data.model.ModuleCatalog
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

data class EdgeGlowUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val listenerReady: Boolean = false,
    val accessibilityReady: Boolean = false,
    val overlayReady: Boolean = false,
    val config: EdgeGlowConfig = EdgeGlowConfig(),
    val selectedApps: List<EdgeGlowAppEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
) {
    val canDrawGlow: Boolean
        get() = accessibilityReady || overlayReady
}

class EdgeGlowViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<EdgeGlowUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.permissionMonitor.statuses,
        container.phase2Repository.edgeGlowApps,
        combine(installedApps, isLoadingApps) { a, l -> a to l },
    ) { states, prefs, perms, selectedApps, appPair ->
        val enabled = states.firstOrNull { it.moduleId == ModuleCatalog.ID_EDGE_GLOW }?.enabled == true
        val accAttached = container.serviceRegistry.currentAccessibilityService() != null
        EdgeGlowUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            listenerReady = perms[PermissionId.NOTIFICATION_LISTENER] == true,
            accessibilityReady = perms[PermissionId.ACCESSIBILITY] == true || accAttached,
            overlayReady = perms[PermissionId.OVERLAY] == true,
            config = prefs.edgeGlowConfig,
            selectedApps = selectedApps,
            installedApps = appPair.first,
            isLoadingApps = appPair.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = EdgeGlowUiState(),
    )

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_EDGE_GLOW, enabled)
            if (!enabled) {
                container.edgeGlowOverlayController.removeGlow()
            }
        }
    }

    fun updateConfig(transform: (EdgeGlowConfig) -> EdgeGlowConfig) {
        viewModelScope.launch {
            val updated = transform(uiState.value.config)
            container.preferencesRepository.updateEdgeGlowConfig(updated)
        }
    }

    fun testGlow() {
        val state = uiState.value
        val accAttached = container.serviceRegistry.currentAccessibilityService() != null
        val overlayGranted = container.permissionMonitor.isOverlayGranted()
        if (!accAttached && !overlayGranted) {
            _events.tryEmit("Turn on Accessibility service or Draw over other apps to preview Edge glow.")
            return
        }
        container.edgeGlowOverlayController.triggerGlow(
            config = state.config,
            colorInt = state.config.colorHex.toInt(),
            useAccessibilityOverlay = accAttached,
            ignoreScreenCheckForPreview = true,
        )
    }

    fun loadAppsIfNeeded() {
        if (installedApps.value.isNotEmpty() || isLoadingApps.value) return
        viewModelScope.launch {
            isLoadingApps.value = true
            installedApps.value = container.phase1Repository.loadLaunchableApps(includeIcons = true)
            isLoadingApps.value = false
        }
    }

    fun toggleSelectedApp(app: InstalledAppInfo, include: Boolean) {
        viewModelScope.launch {
            container.phase2Repository.toggleEdgeGlowApp(app, include)
        }
    }

    fun removeSelectedApp(packageName: String) {
        viewModelScope.launch {
            container.phase2Repository.removeEdgeGlowApp(packageName)
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EdgeGlowViewModel(container) as T
        }
    }
}
