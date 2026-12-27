package com.example.ui.sidepanel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.EdgeHandleLayoutMath
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.GestureConfig
import com.example.data.model.InstalledAppInfo
import com.example.data.model.ModuleCatalog
import com.example.data.model.PermissionId
import com.example.data.model.QuickActionType
import com.example.data.model.SidePanelConfig
import com.example.services.OverlayDiagnostic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SidePanelUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val accessibilityReady: Boolean = false,
    val overlayReady: Boolean = false,
    val diagnostic: OverlayDiagnostic = OverlayDiagnostic.Disabled,
    val overlapsEdgeGestures: Boolean = false,
    val config: SidePanelConfig = SidePanelConfig(),
    val gestureConfig: GestureConfig = GestureConfig(),
    val items: List<SidePanelItemEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
) {
    val canShowOverlay: Boolean
        get() = overlayReady || accessibilityReady
}

class SidePanelViewModel(private val container: AppContainer) : ViewModel() {

    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            container.phase1Repository.seedDefaultSidePanelToolsIfEmpty()
        }
    }

    private val serviceStatusFlow = combine(
        container.serviceRegistry.accessibilityConnected,
        container.permissionMonitor.statuses,
        container.sidePanelOverlayController.diagnostic,
    ) { accConnected, perms, diag ->
        Triple(accConnected, perms[PermissionId.OVERLAY] == true, diag)
    }

    val uiState: StateFlow<SidePanelUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.phase1Repository.sidePanelItems,
        serviceStatusFlow,
    ) { moduleStates, prefs, items, (accConnected, overlayGranted, diagnostic) ->
        val enabled = moduleStates.firstOrNull {
            it.moduleId == ModuleCatalog.ID_SIDE_PANEL
        }?.enabled == true
        val edgeEnabled = moduleStates.firstOrNull {
            it.moduleId == ModuleCatalog.ID_EDGE_GESTURES
        }?.enabled == true
        val overlaps = EdgeHandleLayoutMath.handlesOverlap(
            sidePanelEnabled = enabled,
            sidePanelConfig = prefs.sidePanelConfig,
            edgeGesturesEnabled = edgeEnabled,
            gestureConfig = prefs.gestureConfig,
        )
        SidePanelUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            accessibilityReady = accConnected,
            overlayReady = overlayGranted,
            diagnostic = diagnostic,
            overlapsEdgeGestures = overlaps,
            config = prefs.sidePanelConfig,
            gestureConfig = prefs.gestureConfig,
            items = items,
        )
    }.combine(combine(installedApps, isLoadingApps) { a, l -> a to l }) { state, (apps, loading) ->
        state.copy(installedApps = apps, isLoadingApps = loading)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SidePanelUiState(),
    )

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_SIDE_PANEL, enabled)
            container.syncAfterResume()
        }
    }

    fun updateConfig(transform: (SidePanelConfig) -> SidePanelConfig) {
        viewModelScope.launch {
            container.preferencesRepository.updateSidePanelConfig(transform(uiState.value.config))
        }
    }

    fun autoOffsetSidePanel() {
        val state = uiState.value
        val suggestedY = EdgeHandleLayoutMath.suggestNonOverlappingSidePanelY(
            sidePanelConfig = state.config,
            gestureConfig = state.gestureConfig,
        )
        updateConfig { it.copy(verticalPositionPercent = suggestedY) }
    }

    fun testOpenPanelNow() {
        container.openSidePanelNow(bypassEnabledCheck = true)
    }

    fun loadAppsIfNeeded() {
        if (installedApps.value.isNotEmpty() || isLoadingApps.value) return
        isLoadingApps.value = true
        viewModelScope.launch {
            installedApps.value = container.phase1Repository.loadLaunchableApps(includeIcons = true)
            isLoadingApps.value = false
        }
    }

    fun addApp(app: InstalledAppInfo) {
        viewModelScope.launch {
            container.phase1Repository.addSidePanelApp(app)
        }
    }

    fun addTool(tool: QuickActionType) {
        viewModelScope.launch {
            container.phase1Repository.addSidePanelTool(tool)
        }
    }

    fun removeItem(id: Long) {
        viewModelScope.launch {
            container.phase1Repository.removeSidePanelItem(id)
        }
    }

    fun moveItem(fromIndex: Int, toIndex: Int) {
        val current = uiState.value.items.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        viewModelScope.launch {
            container.phase1Repository.reorderSidePanel(current)
        }
    }

    fun commitOrder(ordered: List<SidePanelItemEntity>) {
        viewModelScope.launch {
            container.phase1Repository.reorderSidePanel(ordered)
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SidePanelViewModel(container) as T
        }
    }
}
