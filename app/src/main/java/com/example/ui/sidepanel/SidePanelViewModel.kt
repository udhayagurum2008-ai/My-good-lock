package com.example.ui.sidepanel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.InstalledAppInfo
import com.example.data.model.ModuleCatalog
import com.example.data.model.QuickActionType
import com.example.data.model.SidePanelConfig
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
    val config: SidePanelConfig = SidePanelConfig(),
    val items: List<SidePanelItemEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
)

class SidePanelViewModel(private val container: AppContainer) : ViewModel() {

    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            container.phase1Repository.seedDefaultSidePanelToolsIfEmpty()
        }
    }

    val uiState: StateFlow<SidePanelUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.phase1Repository.sidePanelItems,
        container.serviceRegistry.accessibilityConnected,
    ) { moduleStates, prefs, items, accessibilityConnected ->
        val enabled = moduleStates.firstOrNull {
            it.moduleId == ModuleCatalog.ID_SIDE_PANEL
        }?.enabled == true
        SidePanelUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            accessibilityReady = accessibilityConnected,
            config = prefs.sidePanelConfig,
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
        }
    }

    fun updateConfig(transform: (SidePanelConfig) -> SidePanelConfig) {
        viewModelScope.launch {
            container.preferencesRepository.updateSidePanelConfig(transform(uiState.value.config))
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
