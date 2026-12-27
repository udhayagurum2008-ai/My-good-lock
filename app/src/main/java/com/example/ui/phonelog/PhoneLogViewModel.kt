package com.example.ui.phonelog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.PhoneLogEventEntity
import com.example.data.model.ModuleCatalog
import com.example.data.model.PermissionId
import com.example.data.model.PhoneLogEventTypes
import com.example.data.model.PhoneLogFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PhoneLogUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val listenerReady: Boolean = false,
    val selectedFilter: PhoneLogFilter = PhoneLogFilter.ALL,
    val events: List<PhoneLogEventEntity> = emptyList(),
    val filteredEvents: List<PhoneLogEventEntity> = emptyList(),
)

class PhoneLogViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(PhoneLogFilter.ALL)

    val uiState: StateFlow<PhoneLogUiState> = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.permissionMonitor.statuses,
        container.phase2Repository.phoneLogEvents,
        selectedFilter,
    ) { states, prefs, perms, events, filter ->
        val enabled = states.firstOrNull { it.moduleId == ModuleCatalog.ID_PHONE_LOG }?.enabled == true
        val filtered = when (filter) {
            PhoneLogFilter.ALL -> events
            PhoneLogFilter.WAKES -> events.filter {
                it.eventType == PhoneLogEventTypes.SCREEN_ON ||
                    it.eventType == PhoneLogEventTypes.SCREEN_OFF ||
                    it.eventType == PhoneLogEventTypes.USER_PRESENT
            }
            PhoneLogFilter.POWER -> events.filter {
                it.eventType == PhoneLogEventTypes.CHARGER_CONNECTED ||
                    it.eventType == PhoneLogEventTypes.CHARGER_DISCONNECTED
            }
            PhoneLogFilter.RINGER -> events.filter { it.eventType == PhoneLogEventTypes.RINGER_CHANGED }
            PhoneLogFilter.NOTIFICATIONS -> events.filter { it.eventType == PhoneLogEventTypes.NOTIFICATION }
        }
        PhoneLogUiState(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            listenerReady = perms[PermissionId.NOTIFICATION_LISTENER] == true,
            selectedFilter = filter,
            events = events,
            filteredEvents = filtered,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PhoneLogUiState(),
    )

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_PHONE_LOG, enabled)
        }
    }

    fun selectFilter(filter: PhoneLogFilter) {
        selectedFilter.value = filter
    }

    fun clearLog() {
        viewModelScope.launch {
            container.phase2Repository.clearPhoneLog()
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PhoneLogViewModel(container) as T
        }
    }
}
