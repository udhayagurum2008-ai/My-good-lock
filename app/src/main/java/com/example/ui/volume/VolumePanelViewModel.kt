package com.example.ui.volume

import android.media.AudioManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.model.LiveAudioLevels
import com.example.data.model.ModuleCatalog
import com.example.data.model.PermissionId
import com.example.data.model.VolumePanelConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class VolumePanelUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val accessibilityReady: Boolean = false,
    val overlayReady: Boolean = false,
    val dndGranted: Boolean = false,
    val config: VolumePanelConfig = VolumePanelConfig(),
    val levels: LiveAudioLevels = LiveAudioLevels(),
) {
    val canShowOverlay: Boolean
        get() = accessibilityReady || overlayReady
}

class VolumePanelViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val levelsFlow = MutableStateFlow(container.phase3Repository.readLiveAudioLevels())
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<VolumePanelUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.permissionMonitor.statuses,
        levelsFlow,
    ) { states, prefs, perms, levels ->
        val enabled = states.firstOrNull { it.moduleId == ModuleCatalog.ID_VOLUME_PANEL }?.enabled == true
        val accAttached = container.serviceRegistry.currentAccessibilityService() != null
        VolumePanelUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            accessibilityReady = perms[PermissionId.ACCESSIBILITY] == true || accAttached,
            overlayReady = perms[PermissionId.OVERLAY] == true,
            dndGranted = container.phase3Repository.isDndGranted(),
            config = prefs.volumePanelConfig,
            levels = levels,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VolumePanelUiState(levels = levelsFlow.value),
    )

    fun refreshLevels() {
        levelsFlow.value = container.phase3Repository.readLiveAudioLevels()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_VOLUME_PANEL, enabled)
            if (!enabled) {
                container.volumePanelOverlayController.hide()
            }
        }
    }

    fun updateConfig(transform: (VolumePanelConfig) -> VolumePanelConfig) {
        viewModelScope.launch {
            val updated = transform(uiState.value.config)
            container.preferencesRepository.updateVolumePanelConfig(updated)
        }
    }

    fun setStreamVolume(streamType: Int, value: Int) {
        val applied = container.phase3Repository.setStreamVolume(streamType, value)
        if (!applied) {
            _events.tryEmit("Allow Do Not Disturb access to silence Ring/Notifications.")
        }
        refreshLevels()
    }

    fun setRingerMode(mode: Int) {
        val ok = container.phase3Repository.setRingerModeSafe(mode)
        if (!ok && mode == AudioManager.RINGER_MODE_SILENT) {
            _events.tryEmit("Allow Do Not Disturb access to switch directly to Silent mode.")
        }
        refreshLevels()
    }

    fun previewPanel() {
        val accAttached = container.serviceRegistry.currentAccessibilityService() != null
        val overlayGranted = container.permissionMonitor.isOverlayGranted()
        if (!accAttached && !overlayGranted) {
            _events.tryEmit("Allow Accessibility service or Draw over other apps to show the floating panel.")
            return
        }
        container.volumePanelOverlayController.show(
            config = uiState.value.config,
            useAccessibilityOverlay = accAttached,
        )
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VolumePanelViewModel(container) as T
        }
    }
}
