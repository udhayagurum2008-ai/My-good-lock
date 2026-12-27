package com.example.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.ExcludedNotificationAppEntity
import com.example.data.local.NotificationHistoryEntity
import com.example.data.model.InstalledAppInfo
import com.example.data.model.ModuleCatalog
import com.example.data.model.PermissionId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NotificationHistoryUiState(
    val isEnabled: Boolean = false,
    val isPaused: Boolean = false,
    val listenerReady: Boolean = false,
    val retentionDays: Int = 30,
    val biometricLockEnabled: Boolean = false,
    val biometricAvailable: Boolean = false,
    val biometricStatusLabel: String = "",
    val bankingPromptShown: Boolean = true,
    val showBankingPrompt: Boolean = false,
    val detectedSensitiveApps: List<InstalledAppInfo> = emptyList(),
    val entries: List<NotificationHistoryEntity> = emptyList(),
    val filteredEntries: List<NotificationHistoryEntity> = emptyList(),
    val appFilterOptions: List<Pair<String, String>> = emptyList(),
    val selectedAppPackage: String? = null,
    val searchQuery: String = "",
    val excludedApps: List<ExcludedNotificationAppEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
)

class NotificationHistoryViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedAppPackage = MutableStateFlow<String?>(null)
    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)
    private val detectedSensitiveApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val promptDismissedThisSession = MutableStateFlow(false)

    private val baseFlow = combine(
        container.database.moduleStateDao().observeAll(),
        container.preferencesRepository.preferences,
        container.permissionMonitor.statuses,
        container.phase2Repository.notificationHistory,
        container.phase2Repository.excludedApps,
    ) { states, prefs, perms, history, excluded ->
        val enabled = states.firstOrNull { it.moduleId == ModuleCatalog.ID_NOTIFICATION_HISTORY }?.enabled == true
        val listenerReady = perms[PermissionId.NOTIFICATION_LISTENER] == true
        BaseSnapshot(
            isEnabled = enabled,
            isPaused = prefs.isPaused,
            listenerReady = listenerReady,
            retentionDays = prefs.notificationRetentionDays,
            biometricLockEnabled = prefs.notificationBiometricLock,
            bankingPromptShown = prefs.bankingExclusionPromptShown,
            entries = history,
            excludedApps = excluded,
        )
    }

    private val uiFilterFlow = combine(
        searchQuery,
        selectedAppPackage,
        installedApps,
        isLoadingApps,
        detectedSensitiveApps,
    ) { query, pkg, apps, loading, sensitive ->
        FilterSnapshot(query, pkg, apps, loading, sensitive)
    }

    val uiState: StateFlow<NotificationHistoryUiState> = combine(
        baseFlow,
        uiFilterFlow,
        promptDismissedThisSession,
    ) { base, filter, dismissed ->
        val (bioReady, bioLabel) = container.deviceCapabilities.checkBiometrics()
        val appOptions = base.entries
            .distinctBy { it.packageName }
            .map { it.packageName to it.appLabel }
            .sortedBy { it.second.lowercase() }

        val q = filter.query.trim().lowercase()
        val filtered = base.entries.filter { entry ->
            val pkgMatch = filter.selectedPkg == null || entry.packageName == filter.selectedPkg
            if (!pkgMatch) return@filter false
            if (q.isEmpty()) true
            else entry.title.lowercase().contains(q) ||
                entry.text.lowercase().contains(q) ||
                entry.appLabel.lowercase().contains(q)
        }

        val shouldShowPrompt = !base.bankingPromptShown && !dismissed

        NotificationHistoryUiState(
            isEnabled = base.isEnabled,
            isPaused = base.isPaused,
            listenerReady = base.listenerReady,
            retentionDays = base.retentionDays,
            biometricLockEnabled = base.biometricLockEnabled,
            biometricAvailable = bioReady,
            biometricStatusLabel = bioLabel,
            bankingPromptShown = base.bankingPromptShown,
            showBankingPrompt = shouldShowPrompt,
            detectedSensitiveApps = filter.sensitive,
            entries = base.entries,
            filteredEntries = filtered,
            appFilterOptions = appOptions,
            selectedAppPackage = filter.selectedPkg,
            searchQuery = filter.query,
            excludedApps = base.excludedApps,
            installedApps = filter.apps,
            isLoadingApps = filter.loading,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NotificationHistoryUiState(),
    )

    init {
        loadAppsIfNeeded()
        viewModelScope.launch {
            runCatching {
                val days = container.preferencesRepository.preferences.first().notificationRetentionDays
                container.phase2Repository.pruneOldEntries(days)
            }
        }
    }

    fun refreshPermissions() {
        container.permissionMonitor.refresh()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.moduleRepository.setModuleEnabled(ModuleCatalog.ID_NOTIFICATION_HISTORY, enabled)
            if (enabled) {
                promptDismissedThisSession.value = false
                loadAppsIfNeeded()
            }
        }
    }

    fun setRetentionDays(days: Int) {
        viewModelScope.launch {
            container.preferencesRepository.setNotificationRetentionDays(days)
            container.phase2Repository.pruneOldEntries(days)
        }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setNotificationBiometricLock(enabled)
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onSelectAppFilter(packageName: String?) {
        selectedAppPackage.value = packageName
    }

    fun deleteEntry(id: Long) {
        viewModelScope.launch {
            container.phase2Repository.deleteNotification(id)
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            container.phase2Repository.clearAllNotifications()
            selectedAppPackage.value = null
        }
    }

    fun loadAppsIfNeeded() {
        if (installedApps.value.isNotEmpty() || isLoadingApps.value) return
        viewModelScope.launch {
            isLoadingApps.value = true
            val apps = container.phase1Repository.loadLaunchableApps(includeIcons = true)
            installedApps.value = apps
            detectedSensitiveApps.value = container.phase2Repository.detectSensitiveApps(apps)
            isLoadingApps.value = false
        }
    }

    fun toggleExcludedApp(app: InstalledAppInfo, exclude: Boolean) {
        viewModelScope.launch {
            container.phase2Repository.toggleExcludedApp(app, exclude)
        }
    }

    fun removeExcludedApp(packageName: String) {
        viewModelScope.launch {
            container.phase2Repository.removeExcludedApp(packageName)
        }
    }

    fun acceptBankingExclusions(appsToExclude: List<InstalledAppInfo>) {
        promptDismissedThisSession.value = true
        viewModelScope.launch {
            if (appsToExclude.isNotEmpty()) {
                container.phase2Repository.excludeAll(appsToExclude)
            }
            container.preferencesRepository.setBankingExclusionPromptShown(true)
        }
    }

    fun skipBankingPrompt() {
        promptDismissedThisSession.value = true
        viewModelScope.launch {
            container.preferencesRepository.setBankingExclusionPromptShown(true)
        }
    }

    private data class BaseSnapshot(
        val isEnabled: Boolean,
        val isPaused: Boolean,
        val listenerReady: Boolean,
        val retentionDays: Int,
        val biometricLockEnabled: Boolean,
        val bankingPromptShown: Boolean,
        val entries: List<NotificationHistoryEntity>,
        val excludedApps: List<ExcludedNotificationAppEntity>,
    )

    private data class FilterSnapshot(
        val query: String,
        val selectedPkg: String?,
        val apps: List<InstalledAppInfo>,
        val loading: Boolean,
        val sensitive: List<InstalledAppInfo>,
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NotificationHistoryViewModel(container) as T
        }
    }
}
