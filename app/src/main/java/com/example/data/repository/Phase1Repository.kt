package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.ScreenshotHelper
import com.example.data.local.GestureBindingDao
import com.example.data.local.GestureBindingEntity
import com.example.data.local.HiddenGestureAppDao
import com.example.data.local.HiddenGestureAppEntity
import com.example.data.local.SidePanelItemDao
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.GestureBinding
import com.example.data.model.GestureSide
import com.example.data.model.InstalledAppInfo
import com.example.data.model.QuickActionType
import com.example.data.model.SavedScreenshot
import com.example.data.model.SidePanelKinds
import com.example.data.model.SwipeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class Phase1Repository(
    private val context: Context,
    private val gestureBindingDao: GestureBindingDao,
    private val hiddenGestureAppDao: HiddenGestureAppDao,
    private val sidePanelItemDao: SidePanelItemDao,
    val screenshotHelper: ScreenshotHelper,
) {
    val gestureBindings: Flow<Map<Pair<GestureSide, SwipeType>, GestureBinding>> =
        gestureBindingDao.observeAll().map { rows ->
            rows.mapNotNull { row ->
                val side = runCatching { GestureSide.valueOf(row.side) }.getOrNull() ?: return@mapNotNull null
                val swipe = runCatching { SwipeType.valueOf(row.swipeType) }.getOrNull() ?: return@mapNotNull null
                val action = QuickActionType.fromName(row.actionType)
                (side to swipe) to GestureBinding(
                    side = side,
                    swipeType = swipe,
                    action = action,
                    targetPackage = row.targetPackage,
                    targetLabel = row.targetLabel,
                )
            }.toMap()
        }

    val hiddenApps: Flow<List<HiddenGestureAppEntity>> = hiddenGestureAppDao.observeAll()

    val sidePanelItems: Flow<List<SidePanelItemEntity>> = sidePanelItemDao.observeAll()

    suspend fun saveGestureBinding(binding: GestureBinding) {
        gestureBindingDao.upsert(
            GestureBindingEntity(
                side = binding.side.name,
                swipeType = binding.swipeType.name,
                actionType = binding.action.name,
                targetPackage = binding.targetPackage,
                targetLabel = binding.targetLabel,
            ),
        )
    }

    suspend fun ensureDefaultBindingsIfEmpty() {
        if (gestureBindingDao.getAll().isNotEmpty()) return
        val defaults = listOf(
            // Sensible starting defaults matching common edge-swipe habits
            GestureSide.LEFT to SwipeType.STRAIGHT_SHORT to QuickActionType.BACK,
            GestureSide.LEFT to SwipeType.STRAIGHT_LONG to QuickActionType.HOME,
            GestureSide.LEFT to SwipeType.UP_SHORT to QuickActionType.RECENTS,
            GestureSide.LEFT to SwipeType.UP_LONG to QuickActionType.NONE,
            GestureSide.LEFT to SwipeType.DOWN_SHORT to QuickActionType.NOTIFICATIONS,
            GestureSide.LEFT to SwipeType.DOWN_LONG to QuickActionType.QUICK_PANEL,
            GestureSide.RIGHT to SwipeType.STRAIGHT_SHORT to QuickActionType.BACK,
            GestureSide.RIGHT to SwipeType.STRAIGHT_LONG to QuickActionType.HOME,
            GestureSide.RIGHT to SwipeType.UP_SHORT to QuickActionType.RECENTS,
            GestureSide.RIGHT to SwipeType.UP_LONG to QuickActionType.NONE,
            GestureSide.RIGHT to SwipeType.DOWN_SHORT to QuickActionType.NOTIFICATIONS,
            GestureSide.RIGHT to SwipeType.DOWN_LONG to QuickActionType.QUICK_PANEL,
        ).map { (pair, action) ->
            GestureBindingEntity(
                side = pair.first.name,
                swipeType = pair.second.name,
                actionType = action.name,
            )
        }
        gestureBindingDao.upsertAll(defaults)
    }

    suspend fun mirrorLeftToRight() {
        val current = gestureBindingDao.getAll()
        val leftRows = current.filter { it.side == GestureSide.LEFT.name }
        if (leftRows.isEmpty()) return
        val mirrored = leftRows.map { it.copy(side = GestureSide.RIGHT.name) }
        gestureBindingDao.upsertAll(mirrored)
    }

    suspend fun toggleHiddenApp(app: InstalledAppInfo, hide: Boolean) {
        if (hide) {
            hiddenGestureAppDao.insert(HiddenGestureAppEntity(app.packageName, app.label))
        } else {
            hiddenGestureAppDao.delete(app.packageName)
        }
    }

    suspend fun removeHiddenApp(packageName: String) {
        hiddenGestureAppDao.delete(packageName)
    }

    suspend fun addSidePanelTool(action: QuickActionType) {
        val existing = sidePanelItemDao.getAll()
        if (existing.any { it.kind == SidePanelKinds.TOOL && it.actionType == action.name }) return
        sidePanelItemDao.insert(
            SidePanelItemEntity(
                kind = SidePanelKinds.TOOL,
                actionType = action.name,
                packageName = null,
                label = action.label,
                sortOrder = existing.size,
            ),
        )
    }

    suspend fun addSidePanelApp(app: InstalledAppInfo) {
        val existing = sidePanelItemDao.getAll()
        if (existing.any { it.kind == SidePanelKinds.APP && it.packageName == app.packageName }) return
        sidePanelItemDao.insert(
            SidePanelItemEntity(
                kind = SidePanelKinds.APP,
                actionType = null,
                packageName = app.packageName,
                label = app.label,
                sortOrder = existing.size,
            ),
        )
    }

    suspend fun removeSidePanelItem(id: Long) {
        sidePanelItemDao.deleteById(id)
    }

    suspend fun reorderSidePanel(orderedItems: List<SidePanelItemEntity>) {
        sidePanelItemDao.reorder(orderedItems)
    }

    suspend fun seedDefaultSidePanelToolsIfEmpty() {
        if (sidePanelItemDao.getAll().isNotEmpty()) return
        val tools = listOf(
            QuickActionType.TORCH,
            QuickActionType.SCREENSHOT,
            QuickActionType.LOCK_SCREEN,
            QuickActionType.VOLUME_PANEL,
            QuickActionType.CALCULATOR,
            QuickActionType.PAUSE_ALL,
        )
        tools.forEachIndexed { index, tool ->
            sidePanelItemDao.insert(
                SidePanelItemEntity(
                    kind = SidePanelKinds.TOOL,
                    actionType = tool.name,
                    packageName = null,
                    label = tool.label,
                    sortOrder = index,
                ),
            )
        }
    }

    suspend fun loadLaunchableApps(includeIcons: Boolean = true): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(intent, 0)
                }
            }.getOrDefault(emptyList())

            resolved
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                    val appInfo = info.activityInfo?.applicationInfo
                    val isGame = appInfo?.category == ApplicationInfo.CATEGORY_GAME
                    val icon = if (includeIcons) runCatching { info.loadIcon(pm) }.getOrNull() else null
                    InstalledAppInfo(
                        packageName = pkg,
                        label = label,
                        isGame = isGame,
                        icon = icon,
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }

    fun isGamePackage(packageName: String): Boolean {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(packageName, 0)
            }
            info.category == ApplicationInfo.CATEGORY_GAME
        }.getOrDefault(false)
    }

    suspend fun loadScreenshots(): List<SavedScreenshot> = screenshotHelper.listSavedScreenshots()
}
