package com.example.ui.soundmodes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.SoundModeProfileEntity
import com.example.data.local.SoundSnapshotEntity
import com.example.data.model.ModuleCatalog
import com.example.data.model.PermissionId
import com.example.data.repository.SoundModeApplyResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SoundModesUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val dndGranted: Boolean = false,
    val profiles: List<SoundModeProfileEntity> = emptyList(),
    val activeSnapshot: SoundSnapshotEntity? = null,
)

class SoundModesViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val uiState: StateFlow<SoundModesUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.permissionMonitor.statuses,
        container.phase3Repository.profiles,
        container.phase3Repository.activeSnapshot,
    ) { states, prefs, perms, profiles, snapshot ->
        val enabled = states.firstOrNull { it.moduleId == ModuleCatalog.ID_SOUND_MODES }?.enabled == true
        SoundModesUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            dndGranted = perms[PermissionId.DND_POLICY] == true || container.phase3Repository.isDndGranted(),
            profiles = profiles,
            activeSnapshot = snapshot,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SoundModesUiState(),
    )

    init {
        viewModelScope.launch {
            container.phase3Repository.ensureDefaultProfilesIfEmpty()
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_SOUND_MODES, enabled)
            if (!enabled) {
                val reverted = container.phase3Repository.revertSnapshotIfPresent()
                if (reverted) {
                    _events.tryEmit("Sound modes turned off and previous volumes restored.")
                }
            }
        }
    }

    fun applyProfile(profile: SoundModeProfileEntity) {
        if (uiState.value.isPaused) {
            _events.tryEmit("Resume Pause all first before applying a sound mode.")
            return
        }
        viewModelScope.launch {
            if (!uiState.value.isEnabled) {
                container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_SOUND_MODES, true)
            }
            when (val result = container.phase3Repository.applySoundMode(profile)) {
                is SoundModeApplyResult.Applied -> {
                    if (result.silentSkippedNoDnd) {
                        _events.tryEmit("${result.profileName} applied (Vibrate used; allow DND access for Silent).")
                    } else {
                        _events.tryEmit("${result.profileName} applied. Tap Revert anytime to restore previous volumes.")
                    }
                }
                is SoundModeApplyResult.Error -> _events.tryEmit(result.message)
            }
        }
    }

    fun revertPrevious() {
        viewModelScope.launch {
            val reverted = container.phase3Repository.revertSnapshotIfPresent()
            _events.tryEmit(
                if (reverted) "Previous volume levels and ringer mode restored."
                else "No saved snapshot to restore.",
            )
        }
    }

    fun saveProfile(
        existing: SoundModeProfileEntity?,
        name: String,
        iconKey: String,
        mediaPercent: Int,
        ringPercent: Int,
        notificationPercent: Int,
        alarmPercent: Int,
        ringerMode: Int,
    ) {
        viewModelScope.launch {
            container.phase3Repository.saveProfile(
                existingId = existing?.id,
                name = name,
                iconKey = iconKey,
                mediaPercent = mediaPercent,
                ringPercent = ringPercent,
                notificationPercent = notificationPercent,
                alarmPercent = alarmPercent,
                ringerMode = ringerMode,
                isBuiltIn = existing?.isBuiltIn ?: false,
                sortOrder = existing?.sortOrder ?: uiState.value.profiles.size,
            )
            _events.tryEmit(if (existing == null) "Profile created." else "Profile updated.")
        }
    }

    fun deleteCustomProfile(id: String) {
        viewModelScope.launch {
            container.phase3Repository.deleteCustomProfile(id)
            _events.tryEmit("Custom profile removed.")
        }
    }

    fun resetBuiltIns() {
        viewModelScope.launch {
            container.phase3Repository.resetBuiltInProfiles()
            _events.tryEmit("Class, Home & Sleep reset to defaults.")
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SoundModesViewModel(container) as T
        }
    }
}
