package com.example.ui.gestures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.EdgeHandleLayoutMath
import com.example.data.local.HiddenGestureAppEntity
import com.example.data.model.GestureBinding
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.InstalledAppInfo
import com.example.data.model.ModuleCatalog
import com.example.data.model.QuickActionType
import com.example.data.model.SidePanelConfig
import com.example.data.model.SwipeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EdgeGesturesUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val accessibilityReady: Boolean = false,
    val overlapsSidePanel: Boolean = false,
    val sidePanelConfig: SidePanelConfig = SidePanelConfig(),
    val config: GestureConfig = GestureConfig(),
    val bindings: Map<Pair<GestureSide, SwipeType>, GestureBinding> = emptyMap(),
    val hiddenApps: List<HiddenGestureAppEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
)

class EdgeGesturesViewModel(private val container: AppContainer) : ViewModel() {

    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            container.phase1Repository.ensureDefaultBindingsIfEmpty()
        }
    }

    val uiState: StateFlow<EdgeGesturesUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.phase1Repository.gestureBindings,
        container.phase1Repository.hiddenApps,
        container.serviceRegistry.accessibilityConnected,
    ) { moduleStates, prefs, bindings, hiddenApps, accessibilityConnected ->
        val enabled = moduleStates.firstOrNull {
            it.moduleId == ModuleCatalog.ID_EDGE_GESTURES
        }?.enabled == true
        val sidePanelEnabled = moduleStates.firstOrNull {
            it.moduleId == ModuleCatalog.ID_SIDE_PANEL
        }?.enabled == true
        val overlaps = EdgeHandleLayoutMath.handlesOverlap(
            sidePanelEnabled = sidePanelEnabled,
            sidePanelConfig = prefs.sidePanelConfig,
            edgeGesturesEnabled = enabled,
            gestureConfig = prefs.gestureConfig,
        )
        EdgeGesturesUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            accessibilityReady = accessibilityConnected,
            overlapsSidePanel = overlaps,
            sidePanelConfig = prefs.sidePanelConfig,
            config = prefs.gestureConfig,
            bindings = bindings,
            hiddenApps = hiddenApps,
        )
    }.combine(combine(installedApps, isLoadingApps) { a, l -> a to l }) { state, (apps, loading) ->
        state.copy(installedApps = apps, isLoadingApps = loading)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = EdgeGesturesUiState(),
    )

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = uiState.value
            if (enabled && EdgeHandleLayoutMath.handlesOverlap(
                    sidePanelEnabled = true,
                    sidePanelConfig = current.sidePanelConfig,
                    edgeGesturesEnabled = true,
                    gestureConfig = current.config,
                )
            ) {
                val safeY = EdgeHandleLayoutMath.suggestNonOverlappingGestureY(
                    sidePanelConfig = current.sidePanelConfig,
                    gestureConfig = current.config,
                )
                container.preferencesRepository.updateGestureConfig(
                    current.config.copy(verticalPositionPercent = safeY),
                )
            }
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_EDGE_GESTURES, enabled)
        }
    }

    fun autoOffsetFromSidePanel() {
        val current = uiState.value
        val safeY = EdgeHandleLayoutMath.suggestNonOverlappingGestureY(
            sidePanelConfig = current.sidePanelConfig,
            gestureConfig = current.config,
        )
        updateConfig { it.copy(verticalPositionPercent = safeY) }
    }

    fun updateConfig(transform: (GestureConfig) -> GestureConfig) {
        viewModelScope.launch {
            val next = transform(uiState.value.config)
            container.preferencesRepository.updateGestureConfig(next)
        }
    }

    fun saveBinding(
        side: GestureSide,
        swipeType: SwipeType,
        action: QuickActionType,
        targetApp: InstalledAppInfo? = null,
    ) {
        viewModelScope.launch {
            container.phase1Repository.saveGestureBinding(
                GestureBinding(
                    side = side,
                    swipeType = swipeType,
                    action = action,
                    targetPackage = targetApp?.packageName,
                    targetLabel = targetApp?.label,
                ),
            )
        }
    }

    fun mirrorLeftToRight() {
        viewModelScope.launch {
            container.phase1Repository.mirrorLeftToRight()
        }
    }

    fun loadAppsIfNeeded() {
        if (installedApps.value.isNotEmpty() || isLoadingApps.value) return
        isLoadingApps.value = true
        viewModelScope.launch {
            installedApps.value = container.phase1Repository.loadLaunchableApps(includeIcons = true)
            isLoadingApps.value = false
        }
    }

    fun toggleHiddenApp(app: InstalledAppInfo) {
        val currentlyHidden = uiState.value.hiddenApps.any { it.packageName == app.packageName }
        viewModelScope.launch {
            container.phase1Repository.toggleHiddenApp(app, hide = !currentlyHidden)
        }
    }

    fun removeHiddenApp(packageName: String) {
        viewModelScope.launch {
            container.phase1Repository.removeHiddenApp(packageName)
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EdgeGesturesViewModel(container) as T
        }
    }
}
