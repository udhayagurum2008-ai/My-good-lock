package com.example.data.repository

import com.example.core.DeviceCapabilities
import com.example.core.PermissionMonitor
import com.example.data.local.ModuleStateDao
import com.example.data.local.ModuleStateEntity
import com.example.data.model.ModuleCatalog
import com.example.data.model.ModuleStatus
import com.example.data.model.ModuleUiItem
import com.example.data.model.PermissionId
import com.example.data.preferences.AppPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class ModuleRepository(
    private val moduleStateDao: ModuleStateDao,
    private val preferencesRepository: AppPreferencesRepository,
    private val permissionMonitor: PermissionMonitor,
    private val deviceCapabilities: DeviceCapabilities,
) {
    val modules: Flow<List<ModuleUiItem>> = combine(
        moduleStateDao.observeAll(),
        preferencesRepository.preferences,
        permissionMonitor.statuses,
    ) { savedStates, prefs, permissionMap ->
        val stateById = savedStates.associateBy { it.moduleId }

        ModuleCatalog.all.map { definition ->
            val saved = stateById[definition.id]
            val missingPermissions = definition.requiredPermissions.filter { perm ->
                permissionMap[perm] != true
            }

            val effectiveEnabled = when {
                definition.id == ModuleCatalog.ID_SAFETY_NOTIFICATION -> prefs.safetyNotificationEnabled
                definition.isImplemented -> (saved?.enabled ?: false)
                else -> false
            }

            val status = when {
                prefs.isPaused && effectiveEnabled -> ModuleStatus.PAUSED
                !effectiveEnabled -> ModuleStatus.OFF
                missingPermissions.isNotEmpty() -> ModuleStatus.NEEDS_PERMISSION
                else -> ModuleStatus.ON
            }

            ModuleUiItem(
                definition = definition,
                isEnabled = effectiveEnabled,
                status = status,
                missingPermissions = missingPermissions,
                unsupportedReason = null,
                lastError = saved?.lastError,
            )
        }
    }

    suspend fun setModuleEnabled(moduleId: String, enabled: Boolean) {
        val current = moduleStateDao.getById(moduleId)
        moduleStateDao.upsert(
            ModuleStateEntity(
                moduleId = moduleId,
                enabled = enabled,
                lastError = if (enabled) current?.lastError else null,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun recordModuleError(moduleId: String, message: String) {
        val current = moduleStateDao.getById(moduleId)
        moduleStateDao.upsert(
            ModuleStateEntity(
                moduleId = moduleId,
                enabled = false, // Fault isolation: disable only the failing module
                lastError = message,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun getMissingPermissionsFor(moduleId: String): List<PermissionId> {
        val definition = ModuleCatalog.byId(moduleId) ?: return emptyList()
        val current = permissionMonitor.refresh()
        return definition.requiredPermissions.filter { current[it] != true }
    }
}
